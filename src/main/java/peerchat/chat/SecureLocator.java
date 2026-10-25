package peerchat.chat;

import peerchat.core.LocalIdentity;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.net.Frame;
import peerchat.net.NetworkScanner;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import peerchat.net.ProtocolException;
import peerchat.net.Signing;

import java.io.IOException;
import java.net.InetAddress;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Finds a paired device again after its address has changed (the router hands out new ones). It asks every address
 * in the home network "are you this device?" with a message signed by the pairing key, so only that device can answer
 * and nobody else learns anything. It answers the same question from other devices, also in Ghost Mode, which is why
 * a hidden device can still be found by the devices it is paired with.
 *
 * <p>{@code LOCATE sender nonce sig} is answered with {@code LOCATE_OK id name os version sig}, signed over the nonce so
 * an old answer cannot be replayed. Unknown senders and wrong signatures get {@code ERROR NOT_PAIRED}.
 */
public final class SecureLocator implements PeerLocator {
    private static final long CACHE_MILLIS = 10_000;
    private static final int MAX_NONCE_LENGTH = 64;

    private record Cached(long at, Optional<PeerInfo> result) { }

    private final LocalIdentity me;
    private final PeerStore peers;
    private final Supplier<List<String>> hosts;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final LongSupplier clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Cached> cache = new HashMap<>();

    public SecureLocator(LocalIdentity me, PeerStore peers) {
        this(me, peers, () -> me.lanIp() == null ? List.of() : NetworkScanner.hostsToScan(me.lanIp()),
                Protocol.SCAN_CONNECT_TIMEOUT_MS, Protocol.SCAN_READ_TIMEOUT_MS, System::currentTimeMillis);
    }

    /** Which addresses to ask and how long to wait (the other constructor asks the whole home network). */
    public SecureLocator(LocalIdentity me, PeerStore peers, Supplier<List<String>> hosts, int connectTimeoutMs,
                  int readTimeoutMs, LongSupplier clock) {
        this.me = me;
        this.peers = peers;
        this.hosts = hosts;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.clock = clock;
    }

    public void register(PeerServer server) {
        server.register(Protocol.LOCATE, this::onLocate);
    }

    // ------------------------------------------------------------------ looking for a device

    @Override
    public Optional<PeerInfo> locate(String deviceId) {
        String id = deviceId.toLowerCase();
        synchronized (cache) {
            Cached cached = cache.get(id);
            if (cached != null && clock.getAsLong() - cached.at() <= CACHE_MILLIS) return cached.result();
        }
        Optional<Peer> peer;
        try {
            peer = peers.find(id);
        } catch (SQLException e) {
            return Optional.empty();
        }
        if (peer.isEmpty()) return Optional.empty();

        AtomicReference<PeerInfo> found = new AtomicReference<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String host : hosts.get()) {
                pool.execute(() -> probe(host, peer.get()).ifPresent(info -> found.compareAndSet(null, info)));
            }
        } // closing the pool waits for all probes
        Optional<PeerInfo> result = Optional.ofNullable(found.get());
        synchronized (cache) {
            cache.put(id, new Cached(clock.getAsLong(), result));
        }
        return result;
    }

    private Optional<PeerInfo> probe(String host, Peer peer) {
        String nonce = newNonce();
        Frame request = Frame.of(Protocol.LOCATE, me.deviceId(), nonce,
                Signing.sign(peer.secret(), Protocol.LOCATE, me.deviceId(), nonce));
        try {
            Frame reply = PeerClient.request(host, peer.port(), request, connectTimeoutMs, readTimeoutMs);
            if (!reply.command().equals(Protocol.LOCATE_OK) || reply.argCount() < 5) return Optional.empty();
            String id = reply.arg(0);
            if (!id.equalsIgnoreCase(peer.deviceId())) return Optional.empty();
            if (!Signing.verify(peer.secret(), Protocol.LOCATE_OK,
                    List.of(id, nonce, reply.arg(1), reply.arg(2), reply.arg(3)), reply.arg(4))) {
                return Optional.empty();
            }
            return Optional.of(PeerInfo.fromHello(
                    Frame.of(Protocol.HELLO, id, reply.arg(1), reply.arg(2), reply.arg(3)), host));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private String newNonce() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // ------------------------------------------------------------------ being found

    private Frame onLocate(Frame request, InetAddress remote) throws Exception {
        if (request.argCount() < 3) throw new ProtocolException("LOCATE needs 3 arguments");
        String senderId = request.arg(0);
        String nonce = request.arg(1);
        if (!PeerInfo.isUuid(senderId)) throw new ProtocolException("Invalid sender ID");
        if (nonce.isEmpty() || nonce.length() > MAX_NONCE_LENGTH) throw new ProtocolException("Invalid nonce");
        Optional<Peer> peer = peers.find(senderId.toLowerCase());
        if (peer.isEmpty() || !Signing.verify(peer.get().secret(), Protocol.LOCATE, List.of(senderId, nonce),
                request.arg(2))) {
            return Frame.error(Protocol.ERR_NOT_PAIRED, "Not paired");
        }
        String os = me.os().name();
        String version = String.valueOf(Protocol.VERSION);
        return Frame.of(Protocol.LOCATE_OK, me.deviceId(), me.deviceName(), os, version,
                Signing.sign(peer.get().secret(), Protocol.LOCATE_OK, me.deviceId(), nonce, me.deviceName(), os, version));
    }
}
