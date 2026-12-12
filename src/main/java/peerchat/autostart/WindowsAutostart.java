package peerchat.autostart;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Autostart on Windows: a value in {@code HKCU\Software\Microsoft\Windows\CurrentVersion\Run} (no admin needed).
 * It is written by importing a small .reg file with reg.exe, because quotes inside a command line given to reg.exe
 * are easy to get wrong, and a .reg file has one clear escaping rule.
 */
public final class WindowsAutostart implements Autostart {
    static final String KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    static final String VALUE = "PeerChat";

    private final LaunchCommand command;
    private final CommandRunner runner;
    private final Path tempDir;

    public WindowsAutostart(LaunchCommand command, CommandRunner runner, Path tempDir) {
        this.command = command;
        this.runner = runner;
        this.tempDir = tempDir;
    }

    @Override
    public boolean isEnabled() {
        try {
            return runner.run(List.of("reg", "query", KEY, "/v", VALUE)) == 0;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public void setEnabled(boolean on) throws IOException {
        if (!on) {
            int code = runner.run(List.of("reg", "delete", KEY, "/v", VALUE, "/f"));
            if (code != 0 && isEnabled()) {
                throw new IOException("Windows did not remove the start-up entry (reg delete exit code " + code + ")");
            }
            return;
        }
        Path file = Files.createTempFile(tempDir, "peerchat-autostart", ".reg");
        try {
            byte[] text = regFile(commandLine(command.parts())).getBytes(StandardCharsets.UTF_16LE);
            byte[] data = new byte[text.length + 2];
            data[0] = (byte) 0xFF; // byte order mark: .reg files with non-ASCII user names must be UTF-16
            data[1] = (byte) 0xFE;
            System.arraycopy(text, 0, data, 2, text.length);
            Files.write(file, data);
            int code = runner.run(List.of("reg", "import", file.toString()));
            if (code != 0) {
                throw new IOException("Windows did not accept the start-up entry (reg import exit code " + code + ")");
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    static String commandLine(List<String> parts) {
        return parts.stream()
                .map(part -> part.isEmpty() || part.contains(" ") || part.contains("\t") ? "\"" + part + "\"" : part)
                .collect(Collectors.joining(" "));
    }

    static String regFile(String commandLine) {
        String value = commandLine.replace("\\", "\\\\").replace("\"", "\\\"");
        return "Windows Registry Editor Version 5.00\r\n\r\n"
                + "[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run]\r\n"
                + "\"" + VALUE + "\"=\"" + value + "\"\r\n";
    }
}
