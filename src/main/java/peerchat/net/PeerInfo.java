package peerchat.net;

import peerchat.core.OsType;

import java.util.regex.Pattern;

/**
 * What another device says about itself in its HELLO reply.
 *
 * @param deviceId        its permanent ID (lower-case UUID)
 * @param name            display name, cleaned up
 * @param os              operating system
 * @param host            the address we reached it at
 * @param protocolVersion protocol version it speaks
 */
public record PeerInfo(String deviceId, String name, OsType os, String host, int protocolVersion) {

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final int MAX_NAME_CODE_POINTS = 64;

    public static boolean isValidDeviceId(String id) {
        return isUuid(id);
    }

    /** True for the canonical text form of a UUID (device IDs and message IDs use it). */
    public static boolean isUuid(String text) {
        return UUID_PATTERN.matcher(text).matches();
    }

    /** Builds a PeerInfo from a HELLO reply. Throws ProtocolException if the reply is not a valid HELLO. */
    public static PeerInfo fromHello(Frame reply, String host) throws ProtocolException {
        if (reply.command().equals(Protocol.ERROR)) {
            throw new ProtocolException("Device answered with an error: " + String.join(" ", reply.args()));
        }
        if (!reply.command().equals(Protocol.HELLO) || reply.argCount() < 4) {
            throw new ProtocolException("Unexpected reply: " + reply.command());
        }
        String id = reply.arg(0);
        if (!UUID_PATTERN.matcher(id).matches()) {
            throw new ProtocolException("Device sent an invalid ID");
        }
        int version;
        try {
            version = Integer.parseInt(reply.arg(3));
        } catch (NumberFormatException e) {
            throw new ProtocolException("Device sent an invalid protocol version");
        }
        return new PeerInfo(id.toLowerCase(), cleanName(reply.arg(1)), OsType.parse(reply.arg(2)), host, version);
    }

    /** Removes control characters, trims, and caps the length. Never returns an empty name. */
    public static String cleanName(String raw) {
        StringBuilder cleaned = new StringBuilder();
        raw.codePoints().filter(cp -> !Character.isISOControl(cp)).limit(MAX_NAME_CODE_POINTS)
                .forEach(cleaned::appendCodePoint);
        String name = cleaned.toString().trim();
        return name.isEmpty() ? "Unknown device" : name;
    }
}
