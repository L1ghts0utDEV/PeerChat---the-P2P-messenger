package peerchat.pairing;

import peerchat.core.LocalIdentity;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.Protocol;
import peerchat.net.ProtocolException;

import java.io.IOException;
import java.sql.SQLException;

/**
 * The requesting side of a pairing. Created by PairingService.begin() once the other device has answered
 * and is showing a code. The user types that code; checkCode() compares it on this device (nothing is sent),
 * and only after it matched does complete() send the proof and save the pairing.
 */
public final class PairingAttempt {

    /** How many times the user may type a wrong code. */
    public static final int MAX_CODE_TRIES = 3;

    private final LocalIdentity me;
    private final PeerStore store;
    private final String host;
    private final int port;
    private final PeerInfo remote;
    private final byte[] pairingKey;
    private final String code;

    private int wrongTries;
    private boolean codeVerified;
    private boolean finished;

    PairingAttempt(LocalIdentity me, PeerStore store, String host, int port, PeerInfo remote,
                   byte[] pairingKey, String code) {
        this.me = me;
        this.store = store;
        this.host = host;
        this.port = port;
        this.remote = remote;
        this.pairingKey = pairingKey;
        this.code = code;
    }

    /** The device that answered and is now showing the code. */
    public PeerInfo remote() {
        return remote;
    }

    public int triesLeft() {
        return MAX_CODE_TRIES - wrongTries;
    }

    /**
     * Compares the code the user typed with the one this device worked out itself. Spaces and dashes are ignored.
     * After MAX_CODE_TRIES wrong codes this always returns false: the user has to start over.
     */
    public synchronized boolean checkCode(String typed) {
        if (finished || wrongTries >= MAX_CODE_TRIES) return false;
        String cleaned = typed.replaceAll("[\\s-]", "");
        if (PairingCrypto.constantTimeEquals(cleaned, code)) {
            codeVerified = true;
            return true;
        }
        wrongTries++;
        return false;
    }

    /**
     * Sends the proof, and if the other device accepts it, saves it as a paired device.
     * Only allowed after checkCode() returned true. Throws IOException if the device cannot be reached.
     */
    public synchronized PairResult complete() throws IOException {
        if (!codeVerified) throw new IllegalStateException("The code has not been verified yet");
        if (finished) throw new IllegalStateException("This pairing is already finished");
        finished = true;

        String myId = me.deviceId();
        String theirId = remote.deviceId();
        String proof = PairingCrypto.proof(pairingKey, "confirm", code, myId, theirId);
        Frame reply = PeerClient.request(host, port, Frame.of(Protocol.PAIR_CONFIRM, myId, proof));

        switch (reply.command()) {
            case Protocol.PAIR_OK -> {
                String expected = PairingCrypto.proof(pairingKey, "accepted", code, myId, theirId);
                if (reply.argCount() < 1 || !PairingCrypto.constantTimeEquals(expected, reply.arg(0))) {
                    throw new ProtocolException("The other device could not prove that it holds the pairing key");
                }
                try {
                    store.save(new Peer(theirId, remote.name(), remote.os(), host, port, System.currentTimeMillis(), pairingKey));
                } catch (SQLException e) {
                    throw new IOException("Could not save the paired device: " + e.getMessage(), e);
                }
                return PairResult.PAIRED;
            }
            case Protocol.PAIR_DENIED -> {
                String reason = reply.argCount() > 0 ? reply.arg(0) : "";
                return switch (reason) {
                    case Protocol.DENY_BAD_PROOF -> PairResult.BAD_PROOF;
                    case Protocol.DENY_LOCKED -> PairResult.LOCKED;
                    default -> PairResult.NO_SESSION;
                };
            }
            case Protocol.ERROR -> throw reply.isError(Protocol.ERR_UNKNOWN_COMMAND)
                    ? PairingException.needsUpdate()
                    : new PairingException("The other device reported an error: " + String.join(" ", reply.args()));
            default -> throw new ProtocolException("Unexpected reply: " + reply.command());
        }
    }

    /** Tells the other device to stop showing the code. Best effort: errors are ignored. */
    public synchronized void cancel() {
        if (finished) return;
        finished = true;
        sendCancel(host, port, me.deviceId());
    }

    static void sendCancel(String host, int port, String myId) {
        try {
            PeerClient.request(host, port, Frame.of(Protocol.PAIR_CANCEL, myId));
        } catch (IOException ignored) {
            // the other device will drop the request by itself when it expires
        }
    }
}
