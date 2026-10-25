package peerchat.db;

import peerchat.core.OsType;

/**
 * A device this device has been paired with.
 *
 * @param deviceId the other device's permanent ID (lower-case UUID)
 * @param name     its display name
 * @param os       its operating system
 * @param lastIp   the address it was last reached at (can change, the ID is what counts)
 * @param port     the TCP port it listens on
 * @param pairedAt time of pairing, milliseconds since 1970
 * @param secret   the 32-byte key both devices derived while pairing, used later to sign messages
 */
public record Peer(String deviceId, String name, OsType os, String lastIp, int port, long pairedAt, byte[] secret) {

    /** Like the default, but never prints the secret. */
    @Override
    public String toString() {
        return "Peer[" + name + " (" + os + "), id=" + deviceId + ", at " + lastIp + ":" + port + "]";
    }
}
