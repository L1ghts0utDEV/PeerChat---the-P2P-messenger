package peerchat.chat;

/** The two fixed chats. Every other chat is named by the device ID of the paired device. */
public final class Rooms {
    private Rooms() {}

    /** Messages to all paired devices. */
    public static final String EVERYONE = "EVERYONE";

    /** Notes to yourself. These never leave this device. */
    public static final String SELF = "SELF";
}
