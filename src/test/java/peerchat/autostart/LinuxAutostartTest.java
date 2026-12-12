package peerchat.autostart;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinuxAutostartTest {
    @TempDir
    Path dir;

    private static LaunchCommand command() {
        return new LaunchCommand(List.of("/usr/lib/jvm/java-21/bin/java", "--enable-native-access=ALL-UNNAMED", "-jar",
                "/home/ann/.local/share/peerchat/peerchat.jar", "--hidden"));
    }

    @Test
    void enablingWritesTheEntryAndDisablingRemovesIt() throws Exception {
        Path autostartDir = dir.resolve("config").resolve("autostart"); // does not exist yet
        LinuxAutostart autostart = new LinuxAutostart(command(), autostartDir);
        assertFalse(autostart.isEnabled());

        autostart.setEnabled(true);
        assertTrue(autostart.isEnabled());
        String text = Files.readString(autostartDir.resolve("peerchat.desktop"));
        assertTrue(text.startsWith("[Desktop Entry]\n"));
        assertTrue(text.contains("Exec=/usr/lib/jvm/java-21/bin/java --enable-native-access=ALL-UNNAMED -jar "
                + "/home/ann/.local/share/peerchat/peerchat.jar --hidden\n"), text);
        assertTrue(text.contains("Icon=peerchat\n"));
        assertTrue(text.contains("Terminal=false\n"));
        try (var files = Files.list(autostartDir)) {
            assertEquals(1, files.count(), "no temporary file is left behind");
        }

        autostart.setEnabled(true); // again: replaces the file
        assertTrue(autostart.isEnabled());

        autostart.setEnabled(false);
        assertFalse(autostart.isEnabled());
        autostart.setEnabled(false); // nothing to remove: no error
    }

    @Test
    void argumentsAreQuotedTheWayTheDesktopEntrySpecificationWantsIt() {
        assertEquals("plain-arg_1.0/x", LinuxAutostart.quoteArgument("plain-arg_1.0/x"));
        assertEquals("\"/home/ann lee/peerchat.jar\"", LinuxAutostart.quoteArgument("/home/ann lee/peerchat.jar"));
        assertEquals("100%%", LinuxAutostart.quoteArgument("100%"));
        assertEquals("\"x\\\\\"y\"", LinuxAutostart.quoteArgument("x\"y"));
        assertEquals("\"a\\\\\\\\b\"", LinuxAutostart.quoteArgument("a\\b"));
        assertEquals("\"\\\\$HOME\"", LinuxAutostart.quoteArgument("$HOME"));
        assertEquals("\"\"", LinuxAutostart.quoteArgument(""));
    }
}
