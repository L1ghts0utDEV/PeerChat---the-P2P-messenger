package peerchat.chat;

/** What happened when a message was sent to one device. */
public enum DeliveryResult {
    /** The device confirmed it has the message. */
    DELIVERED,
    /** The device could not be reached. */
    UNREACHABLE,
    /** The device does not recognise this pairing (it was removed there, or paired again since). */
    NOT_PAIRED,
    /** The device answered with something unexpected. */
    ERROR
}
