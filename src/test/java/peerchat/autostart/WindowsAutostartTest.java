package peerchat.autostart;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The registry itself cannot be tested here (no Windows); these tests check the commands and the .reg file. */
class WindowsAutostartTest {
    @TempDir
    Path dir;

    private static LaunchCommand command() {
        return new LaunchCommand(List.of("C:\\Program Files\\Java\\jdk-21.0.12\\bin\\javaw.exe",
                "--enable-native-access=ALL-UNNAMED", "-jar", "C:\\Users\\Ann Lee\\AppData\\Local\\PeerChat\\peerchat.jar",
                "--hidden"));
    }

    private static final class FakeRunner implements CommandRunner {
        final List<List<String>> calls = new ArrayList<>();
        final List<Integer> answers = new ArrayList<>();
        String importedFile;

        @Override
        public int run(List<String> command) throws IOException {
            calls.add(command);
            if (command.get(1).equals("import")) {
                byte[] bytes = Files.readAllBytes(Path.of(command.get(2)));
                assertEquals((byte) 0xFF, bytes[0]);
                assertEquals((byte) 0xFE, bytes[1]);
                importedFile = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
            }
            return answers.isEmpty() ? 0 : answers.remove(0);
        }
    }

    @Test
    void enablingImportsOneRegFileAndCleansUp() throws Exception {
        FakeRunner runner = new FakeRunner();
        new WindowsAutostart(command(), runner, dir).setEnabled(true);

        assertEquals(1, runner.calls.size());
        assertEquals(List.of("reg", "import"), runner.calls.get(0).subList(0, 2));
        assertEquals("Windows Registry Editor Version 5.00\r\n\r\n"
                + "[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run]\r\n"
                + "\"PeerChat\"=\"\\\"C:\\\\Program Files\\\\Java\\\\jdk-21.0.12\\\\bin\\\\javaw.exe\\\" "
                + "--enable-native-access=ALL-UNNAMED -jar "
                + "\\\"C:\\\\Users\\\\Ann Lee\\\\AppData\\\\Local\\\\PeerChat\\\\peerchat.jar\\\" --hidden\"\r\n",
                runner.importedFile);
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count(), "the temporary .reg file is deleted");
        }
    }

    @Test
    void aRefusedImportIsReported() throws Exception {
        FakeRunner runner = new FakeRunner();
        runner.answers.add(1);
        assertThrows(IOException.class, () -> new WindowsAutostart(command(), runner, dir).setEnabled(true));
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void disablingDeletesTheValueAndAMissingValueIsFine() throws Exception {
        FakeRunner runner = new FakeRunner();
        runner.answers.add(1); // reg delete: the value was not there
        runner.answers.add(1); // reg query: still not there
        new WindowsAutostart(command(), runner, dir).setEnabled(false);
        assertEquals(List.of("reg", "delete", WindowsAutostart.KEY, "/v", "PeerChat", "/f"), runner.calls.get(0));

        FakeRunner stuck = new FakeRunner();
        stuck.answers.add(1); // reg delete failed
        stuck.answers.add(0); // and the value is still there
        assertThrows(IOException.class, () -> new WindowsAutostart(command(), stuck, dir).setEnabled(false));
    }

    @Test
    void enabledMeansTheValueExists() {
        FakeRunner runner = new FakeRunner();
        runner.answers.add(0);
        runner.answers.add(1);
        WindowsAutostart autostart = new WindowsAutostart(command(), runner, dir);
        assertTrue(autostart.isEnabled());
        assertFalse(autostart.isEnabled());
        assertEquals(List.of("reg", "query", WindowsAutostart.KEY, "/v", "PeerChat"), runner.calls.get(0));
    }
}
