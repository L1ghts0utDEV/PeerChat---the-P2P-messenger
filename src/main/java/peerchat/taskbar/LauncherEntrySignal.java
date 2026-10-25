package peerchat.taskbar;

/**
 * The two D-Bus messages PeerChat sends: the greeting every connection starts with, and the "Update" signal of the
 * Unity launcher API that KDE (and other docks) turn into a count badge on the taskbar icon.
 */
final class LauncherEntrySignal {
    static final String INTERFACE = "com.canonical.Unity.LauncherEntry";

    private static final int METHOD_CALL = 1;
    private static final int SIGNAL = 4;

    private LauncherEntrySignal() {
    }

    /** The first message on every connection; the bus answers with the name of this connection. */
    static byte[] hello(int serial) {
        return frame(METHOD_CALL, 0, serial, new byte[0], null,
                "/org/freedesktop/DBus", "org.freedesktop.DBus", "org.freedesktop.DBus", "Hello");
    }

    /** Tells the dock that the launcher {@code desktopId} has {@code count} unread items (0 hides the badge). */
    static byte[] update(int serial, String desktopId, int count) {
        int shown = Math.max(count, 0);
        DBusBuffer body = new DBusBuffer();
        body.string("application://" + desktopId);
        body.u32(0);
        int lengthPosition = body.size() - 4;
        body.align(8);
        int start = body.size();
        body.align(8);
        body.string("count");
        body.signature("x");
        body.i64(shown);
        body.align(8);
        body.string("count-visible");
        body.signature("b");
        body.u32(shown > 0 ? 1 : 0);
        body.patchU32(lengthPosition, body.size() - start);
        return frame(SIGNAL, 1, serial, body.toByteArray(), "sa{sv}", "/", null, INTERFACE, "Update");
    }

    private static byte[] frame(int type, int flags, int serial, byte[] body, String signature,
                                String path, String destination, String iface, String member) {
        DBusBuffer m = new DBusBuffer();
        m.put('l');
        m.put(type);
        m.put(flags);
        m.put(1);
        m.u32(body.length);
        m.u32(serial);
        m.u32(0);
        int lengthPosition = m.size() - 4;
        int start = m.size();
        field(m, 1, "o", path);
        if (destination != null) field(m, 6, "s", destination);
        field(m, 2, "s", iface);
        field(m, 3, "s", member);
        if (signature != null) {
            m.align(8);
            m.put(8);
            m.signature("g");
            m.signature(signature);
        }
        m.patchU32(lengthPosition, m.size() - start);
        m.align(8);
        m.bytes(body);
        return m.toByteArray();
    }

    private static void field(DBusBuffer m, int code, String type, String value) {
        m.align(8);
        m.put(code);
        m.signature(type);
        m.string(value);
    }
}
