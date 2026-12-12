package peerchat.net;

/** Constants of the PeerChat wire protocol. The written description is in PROTOCOL.md. */
public final class Protocol {
    private Protocol() {}

    public static final int VERSION = 1;

    /** Longest accepted line, in bytes, without the line break. */
    public static final int MAX_LINE_BYTES = 64 * 1024;

    // Commands
    public static final String WHOAMI = "WHOAMI";
    public static final String HELLO = "HELLO";
    public static final String ERROR = "ERROR";

    // Pairing commands (see PROTOCOL.md)
    public static final String PAIR_REQ = "PAIR_REQ";
    public static final String PAIR_WAIT = "PAIR_WAIT";
    public static final String PAIR_CONFIRM = "PAIR_CONFIRM";
    public static final String PAIR_OK = "PAIR_OK";
    public static final String PAIR_DENIED = "PAIR_DENIED";
    public static final String PAIR_CANCEL = "PAIR_CANCEL";
    public static final String PAIR_CANCELLED = "PAIR_CANCELLED";

    // Chat, presence, locate and unpairing: all signed with the pairing key; CHATE is also encrypted (see PROTOCOL.md)
    public static final String PRESENCE = "PRESENCE";
    public static final String PRESENCE_OK = "PRESENCE_OK";
    public static final String PRESENCE_QUERY = "PRESENCE_QUERY";
    public static final String LOCATE = "LOCATE";
    public static final String LOCATE_OK = "LOCATE_OK";
    /** A chat message with encrypted text. (The old plain CHAT command no longer exists.) */
    public static final String CHATE = "CHATE";
    public static final String CHAT_ACK = "CHAT_ACK";
    public static final String UNPAIR = "UNPAIR";
    public static final String UNPAIR_OK = "UNPAIR_OK";

    // Reasons given in PAIR_DENIED
    public static final String DENY_NO_SESSION = "NO_SESSION";
    public static final String DENY_BAD_PROOF = "BAD_PROOF";
    public static final String DENY_LOCKED = "LOCKED";

    // Error codes (first argument of an ERROR reply)
    /** Local commands: only answered to requests that come from this same computer (see PROTOCOL.md). */
    public static final String LOCAL_PING = "LOCAL_PING";
    public static final String LOCAL_SHOW = "LOCAL_SHOW";
    public static final String LOCAL_OK = "LOCAL_OK";

    public static final String ERR_BAD_REQUEST = "BAD_REQUEST";
    public static final String ERR_UNKNOWN_COMMAND = "UNKNOWN_COMMAND";
    public static final String ERR_BUSY = "BUSY";
    public static final String ERR_INTERNAL = "INTERNAL";
    /** The sender is unknown here, or its signature is wrong. Both look the same on purpose. */
    public static final String ERR_NOT_PAIRED = "NOT_PAIRED";

    // Timeouts in milliseconds
    public static final int CONNECT_TIMEOUT_MS = 2000;
    public static final int READ_TIMEOUT_MS = 5000;
    public static final int SCAN_CONNECT_TIMEOUT_MS = 400;
    public static final int SCAN_READ_TIMEOUT_MS = 1500;
}
