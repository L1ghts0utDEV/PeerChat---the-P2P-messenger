package peerchat.chat;

/** What happened when a message was sent to one device. */
public enum DeliveryResult {
    /** The device confirmed it has the message. */
    DELIVERED,
    /** The device could not be reached. */
    UNREACHABLE,
    /** The device does not recognise this pairing (it was removed there, or paired again since). */
    NOT_PAIRED,
    /** The device does not know the command: it runs an older PeerChat and needs an update. */
    NEEDS_UPDATE,
    /** The device answered with something unexpected. */
    ERROR
}
