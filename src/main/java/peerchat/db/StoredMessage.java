package peerchat.db;

/**
 * A message as saved in the database.
 *
 * @param id          row number, grows with every message
 * @param msgId       the message's global ID (a UUID), the same on both devices
 * @param roomId      the chat it belongs to: a paired device's ID, "EVERYONE" or "SELF"
 * @param senderId    device ID of the sender
 * @param recipientId device ID of the receiver, or "EVERYONE"
 * @param content     the text
 * @param timestamp   milliseconds since 1970 on this device (when it was sent here, or arrived here)
 * @param status      delivery state
 */
public record StoredMessage(long id, String msgId, String roomId, String senderId, String recipientId,
                            String content, long timestamp, MessageStatus status) {

    public StoredMessage withStatus(MessageStatus newStatus) {
        return new StoredMessage(id, msgId, roomId, senderId, recipientId, content, timestamp, newStatus);
    }
}
