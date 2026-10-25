package peerchat.app;

import peerchat.chat.MessageListener;
import peerchat.db.Peer;
import peerchat.db.StoredMessage;
import peerchat.pairing.PairRequest;
import peerchat.pairing.PairingEnd;
import peerchat.pairing.PairingListener;
import peerchat.presence.PresenceListener;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Passes events from the services on to everyone who wants them (the window, the console, tests).
 * A listener that throws does not stop the others. Events arrive on background threads.
 */
public final class EventHub implements MessageListener, PairingListener, PresenceListener {

    private static final System.Logger LOG = System.getLogger("peerchat.events");

    private final List<MessageListener> messageListeners = new CopyOnWriteArrayList<>();
    private final List<PairingListener> pairingListeners = new CopyOnWriteArrayList<>();
    private final List<PresenceListener> presenceListeners = new CopyOnWriteArrayList<>();

    public void addMessageListener(MessageListener listener) {
        messageListeners.add(listener);
    }

    public void addPairingListener(PairingListener listener) {
        pairingListeners.add(listener);
    }

    public void addPresenceListener(PresenceListener listener) {
        presenceListeners.add(listener);
    }

    @Override
    public void onPresenceChanged(String deviceId, boolean online) {
        for (PresenceListener listener : presenceListeners) {
            try {
                listener.onPresenceChanged(deviceId, online);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Listener failed", e);
            }
        }
    }

    @Override
    public void onMessageReceived(StoredMessage message) {
        for (MessageListener listener : messageListeners) {
            try {
                listener.onMessageReceived(message);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Listener failed", e);
            }
        }
    }

    @Override
    public void onStatusChanged(StoredMessage message) {
        for (MessageListener listener : messageListeners) {
            try {
                listener.onStatusChanged(message);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Listener failed", e);
            }
        }
    }

    @Override
    public void onPeerUnpaired(Peer peer) {
        for (MessageListener listener : messageListeners) {
            try {
                listener.onPeerUnpaired(peer);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Listener failed", e);
            }
        }
    }

    @Override
    public void onPairRequest(PairRequest request) {
        for (PairingListener listener : pairingListeners) {
            try {
                listener.onPairRequest(request);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Listener failed", e);
            }
        }
    }

    @Override
    public void onPairingEnded(String requesterDeviceId, PairingEnd end) {
        for (PairingListener listener : pairingListeners) {
            try {
                listener.onPairingEnded(requesterDeviceId, end);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "Listener failed", e);
            }
        }
    }
}
