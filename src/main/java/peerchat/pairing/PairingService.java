package peerchat.pairing;

import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import peerchat.net.ProtocolException;

import java.io.IOException;
import java.net.InetAddress;
import java.security.KeyPair;
import java.security.PublicKey;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Pairing for both roles. As the receiving device it answers PAIR_REQ / PAIR_CONFIRM / PAIR_CANCEL, shows the
 * code through the listener and saves the new peer. As the requesting device, begin() starts a pairing.
 *
 * Only one request can wait for its code at a time. A second device asking meanwhile is told "busy".
 */
public final class PairingService implements AutoCloseable {

    public static final Duration DEFAULT_TTL = Duration.ofMinutes(2);
    /** Wrong proofs allowed per request before it is cancelled. */
    public static final int MAX_WRONG_PROOFS = 3;

    private static final System.Logger LOG = System.getLogger("peerchat.pairing");

    private final LocalIdentity me;
    private final PeerStore store;
    private final PairingListener listener;
    private final IntSupplier listenPort;
    private final Duration ttl;
    private final Clock clock = Clock.systemUTC();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "peerchat-pairing-timer");
        thread.setDaemon(true);
        return thread;
    });

    private final Object lock = new Object();
    private Session pending; // guarded by lock

    /** A request waiting for its code. */
    private static final class Session {
        final PeerInfo requester;
        final int requesterPort;
        final byte[] pairingKey;
        final String code;
        final Instant expiresAt;
        int wrongProofs;
        volatile ScheduledFuture<?> expiry;

        Session(PeerInfo requester, int requesterPort, byte[] pairingKey, String code, Instant expiresAt) {
            this.requester = requester;
            this.requesterPort = requesterPort;
            this.pairingKey = pairingKey;
            this.code = code;
            this.expiresAt = expiresAt;
        }

        void cancelTimer() {
            ScheduledFuture<?> future = expiry;
            if (future != null) future.cancel(false);
        }
    }

    /** @param listenPort the port this device's server listens on (asked when needed, so it may start later) */
    public PairingService(LocalIdentity me, PeerStore store, PairingListener listener, IntSupplier listenPort) {
        this(me, store, listener, listenPort, DEFAULT_TTL);
    }

    public PairingService(LocalIdentity me, PeerStore store, PairingListener listener, IntSupplier listenPort,
                          Duration ttl) {
        this.me = me;
        this.store = store;
        this.listener = listener;
        this.listenPort = listenPort;
        this.ttl = ttl;
    }

    /** Makes the server answer the pairing commands. */
    public void register(PeerServer server) {
        server.register(Protocol.PAIR_REQ, this::onPairRequest);
        server.register(Protocol.PAIR_CONFIRM, this::onPairConfirm);
        server.register(Protocol.PAIR_CANCEL, this::onPairCancel);
    }

    // ------------------------------------------------------------------ requesting side

    public PairingAttempt begin(String host, int port) throws IOException {
        return begin(host, port, null);
    }

    /**
     * Asks the device at host:port to pair. It then shows a code which the user has to type here.
     *
     * @param expectedDeviceId if not null, the device that answers must have exactly this ID (for example the one
     *                         found by a scan); otherwise the request is cancelled
     * @throws PairingException if the other device refuses or is busy
     */
    public PairingAttempt begin(String host, int port, String expectedDeviceId) throws IOException {
        KeyPair mine = PairingCrypto.generateKeyPair();
        String myKeyText = PairingCrypto.encodePublicKey(mine.getPublic());

        int myPort = listenPort.getAsInt();
        Frame reply = PeerClient.request(host, port, Frame.of(Protocol.PAIR_REQ, me.deviceId(), me.deviceName(),
                me.os().name(), myKeyText, String.valueOf(myPort)));

        if (reply.isError(Protocol.ERR_UNKNOWN_COMMAND)) throw PairingException.needsUpdate();
        if (reply.command().equals(Protocol.ERROR)) {
            String code = reply.argCount() > 0 ? reply.arg(0) : "";
            if (code.equals(Protocol.ERR_BUSY)) {
                throw new PairingException("The other device is busy with another pairing request. Try again in a moment.");
            }
            throw new PairingException("The other device refused the request: "
                    + (reply.argCount() > 1 ? reply.arg(1) : code));
        }
        if (!reply.command().equals(Protocol.PAIR_WAIT) || reply.argCount() < 4) {
            throw new ProtocolException("Unexpected reply: " + reply.command());
        }

        String theirId = reply.arg(0);
        String theirKeyText = reply.arg(3);
        try {
            if (!PeerInfo.isValidDeviceId(theirId)) throw new ProtocolException("The other device sent an invalid ID");
            theirId = theirId.toLowerCase();
            if (theirId.equals(me.deviceId())) throw new PairingException("A device cannot pair with itself");
            if (expectedDeviceId != null && !theirId.equals(expectedDeviceId.toLowerCase())) {
                throw new PairingException("A different device than expected answered at " + host);
            }
            PublicKey theirKey = PairingCrypto.decodePublicKey(theirKeyText);

            byte[] secret = PairingCrypto.sharedSecret(mine.getPrivate(), theirKey);
            byte[] transcript = PairingCrypto.transcript(me.deviceId(), theirId, myKeyText, theirKeyText, myPort);
            PeerInfo remote = new PeerInfo(theirId, PeerInfo.cleanName(reply.arg(1)), OsType.parse(reply.arg(2)),
                    host, Protocol.VERSION);
            return new PairingAttempt(me, store, host, port, remote,
                    PairingCrypto.pairingKey(secret, transcript), PairingCrypto.code(secret, transcript));
        } catch (IOException e) {
            PairingAttempt.sendCancel(host, port, me.deviceId()); // do not leave a code showing over there
            throw e;
        }
    }

    // ------------------------------------------------------------------ receiving side

    /** The request that is currently waiting for its code, if any. */
    public Optional<PairRequest> pendingRequest() {
        synchronized (lock) {
            if (pending == null || clock.instant().isAfter(pending.expiresAt)) return Optional.empty();
            return Optional.of(new PairRequest(pending.requester, pending.code, pending.expiresAt));
        }
    }

    /** The user pressed Reject. Returns true if a request was waiting. */
    public boolean rejectPending() {
        Session rejected;
        synchronized (lock) {
            rejected = pending;
            pending = null;
        }
        if (rejected == null) return false;
        rejected.cancelTimer();
        notifyEnded(rejected, PairingEnd.REJECTED);
        return true;
    }

    private Frame onPairRequest(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 5) throw new ProtocolException("PAIR_REQ needs 5 arguments");
        String id = request.arg(0);
        if (!PeerInfo.isValidDeviceId(id)) throw new ProtocolException("Invalid device ID");
        id = id.toLowerCase();
        if (id.equals(me.deviceId())) throw new ProtocolException("A device cannot pair with itself");
        String requesterKeyText = request.arg(3);
        PublicKey requesterKey = PairingCrypto.decodePublicKey(requesterKeyText);
        int requesterPort = parsePort(request.arg(4));

        KeyPair mine = PairingCrypto.generateKeyPair();
        String myKeyText = PairingCrypto.encodePublicKey(mine.getPublic());
        byte[] secret = PairingCrypto.sharedSecret(mine.getPrivate(), requesterKey);
        byte[] transcript = PairingCrypto.transcript(id, me.deviceId(), requesterKeyText, myKeyText, requesterPort);

        PeerInfo requester = new PeerInfo(id, PeerInfo.cleanName(request.arg(1)), OsType.parse(request.arg(2)),
                remote.getHostAddress(), Protocol.VERSION);
        Instant expiresAt = clock.instant().plus(ttl);
        Session session = new Session(requester, requesterPort, PairingCrypto.pairingKey(secret, transcript),
                PairingCrypto.code(secret, transcript), expiresAt);

        Session expired = null;
        Session replaced = null;
        synchronized (lock) {
            if (pending != null && clock.instant().isAfter(pending.expiresAt)) {
                expired = pending;
                pending = null;
            }
            if (pending != null && !pending.requester.deviceId().equals(id)) {
                return Frame.error(Protocol.ERR_BUSY, "Another pairing is in progress");
            }
            replaced = pending;
            pending = session;
        }
        if (expired != null) {
            expired.cancelTimer();
            notifyEnded(expired, PairingEnd.EXPIRED);
        }
        if (replaced != null) {
            replaced.cancelTimer();
            notifyEnded(replaced, PairingEnd.REPLACED);
        }

        session.expiry = timer.schedule(() -> expire(session), ttl.toMillis(), TimeUnit.MILLISECONDS);
        try {
            listener.onPairRequest(new PairRequest(requester, session.code, expiresAt));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Pairing listener failed", e);
        }
        return Frame.of(Protocol.PAIR_WAIT, me.deviceId(), me.deviceName(), me.os().name(), myKeyText);
    }

    private Frame onPairConfirm(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 2) throw new ProtocolException("PAIR_CONFIRM needs 2 arguments");
        String id = request.arg(0).toLowerCase();
        String proof = request.arg(1);

        Session expired = null;
        Session ended = null;
        PairingEnd endReason = null;
        Session accepted = null;
        Frame denial = null;

        synchronized (lock) {
            Session session = pending;
            if (session != null && clock.instant().isAfter(session.expiresAt)) {
                expired = session;
                pending = null;
                session = null;
            }
            if (session == null || !session.requester.deviceId().equals(id)) {
                denial = Frame.of(Protocol.PAIR_DENIED, Protocol.DENY_NO_SESSION);
            } else {
                String expected = PairingCrypto.proof(session.pairingKey, "confirm", session.code, id, me.deviceId());
                if (PairingCrypto.constantTimeEquals(expected, proof)) {
                    pending = null;
                    accepted = session;
                } else {
                    session.wrongProofs++;
                    if (session.wrongProofs >= MAX_WRONG_PROOFS) {
                        pending = null;
                        ended = session;
                        endReason = PairingEnd.LOCKED;
                        denial = Frame.of(Protocol.PAIR_DENIED, Protocol.DENY_LOCKED);
                    } else {
                        denial = Frame.of(Protocol.PAIR_DENIED, Protocol.DENY_BAD_PROOF);
                    }
                }
            }
        }

        if (expired != null) {
            expired.cancelTimer();
            notifyEnded(expired, PairingEnd.EXPIRED);
        }
        if (ended != null) {
            ended.cancelTimer();
            notifyEnded(ended, endReason);
        }
        if (denial != null) return denial;

        accepted.cancelTimer();
        try {
            store.save(new Peer(id, accepted.requester.name(), accepted.requester.os(), remote.getHostAddress(),
                    accepted.requesterPort, System.currentTimeMillis(), accepted.pairingKey));
        } catch (SQLException e) {
            notifyEnded(accepted, PairingEnd.FAILED);
            throw e;
        }
        notifyEnded(accepted, PairingEnd.PAIRED);
        String answer = PairingCrypto.proof(accepted.pairingKey, "accepted", accepted.code, id, me.deviceId());
        return Frame.of(Protocol.PAIR_OK, answer);
    }

    private Frame onPairCancel(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 1) throw new ProtocolException("PAIR_CANCEL needs 1 argument");
        String id = request.arg(0).toLowerCase();
        Session cancelled = null;
        synchronized (lock) {
            if (pending != null && pending.requester.deviceId().equals(id)) {
                cancelled = pending;
                pending = null;
            }
        }
        if (cancelled != null) {
            cancelled.cancelTimer();
            notifyEnded(cancelled, PairingEnd.CANCELLED);
        }
        return Frame.of(Protocol.PAIR_CANCELLED);
    }

    private void expire(Session session) {
        synchronized (lock) {
            if (pending != session) return;
            pending = null;
        }
        notifyEnded(session, PairingEnd.EXPIRED);
    }

    /** Accepts only a plain decimal port from 1 to 65535, so that both sides hash exactly the same text. */
    private static int parsePort(String text) throws ProtocolException {
        try {
            int port = Integer.parseInt(text);
            if (port >= 1 && port <= 65535 && String.valueOf(port).equals(text)) return port;
        } catch (NumberFormatException ignored) {
            // fall through
        }
        throw new ProtocolException("Invalid port");
    }

    private void notifyEnded(Session session, PairingEnd end) {
        try {
            listener.onPairingEnded(session.requester.deviceId(), end);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Pairing listener failed", e);
        }
    }

    @Override
    public void close() {
        timer.shutdownNow();
    }
}
