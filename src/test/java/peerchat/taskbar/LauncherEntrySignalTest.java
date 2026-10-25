package peerchat.taskbar;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LauncherEntrySignalTest {
    private static ByteBuffer wrap(byte[] message) {
        return ByteBuffer.wrap(message).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void assertWellFormed(byte[] message, int type) {
        ByteBuffer m = wrap(message);
        assertEquals('l', m.get(0));
        assertEquals(type, m.get(1));
        assertEquals(1, m.get(3), "protocol version");
        long bodyLength = m.getInt(4);
        long fieldsLength = m.getInt(12);
        long headerEnd = (16 + fieldsLength + 7) & ~7L;
        assertEquals(message.length, headerEnd + bodyLength, "the lengths in the header add up");
    }

    private static boolean contains(byte[] message, String text) {
        return new String(message, StandardCharsets.ISO_8859_1).contains(text);
    }

    @Test
    void helloIsAMethodCallWithoutBody() {
        byte[] hello = LauncherEntrySignal.hello(1);
        assertWellFormed(hello, 1);
        assertEquals(0, wrap(hello).getInt(4));
        assertTrue(contains(hello, "org.freedesktop.DBus"));
        assertTrue(contains(hello, "Hello"));
    }

    @Test
    void updateIsASignalForTheLauncher() {
        byte[] update = LauncherEntrySignal.update(7, "peerchat.desktop", 3);
        assertWellFormed(update, 4);
        assertEquals(7, wrap(update).getInt(8), "serial");
        assertTrue(contains(update, "com.canonical.Unity.LauncherEntry"));
        assertTrue(contains(update, "application://peerchat.desktop"));
        assertTrue(contains(update, "count-visible"));
        assertTrue(contains(update, "sa{sv}"));
    }

    @Test
    void zeroAndNegativeCountsAreBothHidden() {
        assertWellFormed(LauncherEntrySignal.update(2, "peerchat.desktop", 0), 4);
        assertEquals(LauncherEntrySignal.update(2, "peerchat.desktop", 0).length,
                LauncherEntrySignal.update(2, "peerchat.desktop", -5).length);
    }

    @Test
    void socketPathIsTakenFromTheBusAddress() {
        assertEquals(Path.of("/run/user/1000/bus"),
                SessionBus.socketPath("unix:path=/run/user/1000/bus,guid=abc", null));
        assertEquals(Path.of("/tmp/x"), SessionBus.socketPath("tcp:host=a;unix:guid=1,path=/tmp/x", null));
        assertNull(SessionBus.socketPath("unix:abstract=/tmp/dbus-x,guid=1", null));
        assertNull(SessionBus.socketPath(null, null));
    }
}
