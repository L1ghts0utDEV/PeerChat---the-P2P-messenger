package peerchat.db;

/** Where a message stands. Messages from others are always RECEIVED; your own messages go through the rest. */
public enum MessageStatus {
    /** Being sent right now. */
    PENDING,
    /** Reached every device it was meant for (or is a note to yourself). */
    DELIVERED,
    /** A broadcast that reached some devices but not all. */
    PARTIAL,
    /** Reached nobody. */
    FAILED,
    /** Arrived from another device. */
    RECEIVED;

    public static MessageStatus parse(String text) {
        try {
            return valueOf(text);
        } catch (IllegalArgumentException | NullPointerException e) {
            return FAILED;
        }
    }
}
