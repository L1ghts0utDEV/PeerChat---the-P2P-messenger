package peerchat.dbus;

import java.io.IOException;

/** An error answer from the bus or from another program (name such as org.freedesktop.DBus.Error.UnknownMethod). */
public final class DBusException extends IOException {
    private static final long serialVersionUID = 1L;

    private final String name;

    public DBusException(String name, String text) {
        super(name + (text == null || text.isEmpty() ? "" : ": " + text));
        this.name = name;
    }

    public String name() {
        return name;
    }
}
