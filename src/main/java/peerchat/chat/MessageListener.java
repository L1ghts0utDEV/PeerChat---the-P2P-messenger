package peerchat.chat;

import peerchat.db.Peer;
import peerchat.db.StoredMessage;

/**
 * Lets the user interface react to chat events.
 * Methods are called from background threads: a window must hand the work over to its own thread first.
 */
public interface MessageListener {

    /** A new message from a paired device arrived and was saved. Never called twice for the same message. */
    default void onMessageReceived(StoredMessage message) {
    }

    /** A message this device sent got its final status (DELIVERED, PARTIAL or FAILED). */
    default void onStatusChanged(StoredMessage message) {
    }

    /** A paired device told us it removed the pairing; it is already gone from the paired devices here. */
    default void onPeerUnpaired(Peer peer) {
    }
}
