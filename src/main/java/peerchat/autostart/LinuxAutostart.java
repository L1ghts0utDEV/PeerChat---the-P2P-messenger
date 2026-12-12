package peerchat.autostart;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Collectors;

/** Autostart on Linux desktops (KDE, GNOME and others): a .desktop file in {@code ~/.config/autostart}. */
public final class LinuxAutostart implements Autostart {
    static final String FILE_NAME = "peerchat.desktop";

    private final LaunchCommand command;
    private final Path directory;

    public LinuxAutostart(LaunchCommand command, Path directory) {
        this.command = command;
        this.directory = directory;
    }

    public static Path defaultDirectory() {
        String xdg = System.getenv("XDG_CONFIG_HOME");
        Path base = xdg != null && !xdg.isBlank() && Path.of(xdg).isAbsolute()
                ? Path.of(xdg)
                : Path.of(System.getProperty("user.home"), ".config");
        return base.resolve("autostart");
    }

    private Path file() {
        return directory.resolve(FILE_NAME);
    }

    @Override
    public boolean isEnabled() {
        return Files.isRegularFile(file());
    }

    @Override
    public void setEnabled(boolean on) throws IOException {
        if (!on) {
            Files.deleteIfExists(file());
            return;
        }
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "peerchat", ".tmp");
        try {
            Files.writeString(temp, desktopFile(command), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static String desktopFile(LaunchCommand command) {
        return "[Desktop Entry]\n"
                + "Type=Application\n"
                + "Name=PeerChat\n"
                + "Comment=Starts PeerChat in the background when you log in\n"
                + "Exec=" + exec(command.parts()) + "\n"
                + "Icon=peerchat\n"
                + "Terminal=false\n"
                + "X-GNOME-Autostart-enabled=true\n";
    }

    static String exec(List<String> parts) {
        return parts.stream().map(LinuxAutostart::quoteArgument).collect(Collectors.joining(" "));
    }

    /**
     * Quoting as the Desktop Entry specification wants it: a percent sign is doubled, an argument with anything
     * unusual in it goes in double quotes (with backslash, quote, backtick and dollar escaped), and because the whole
     * value is a "string" in the file format, every backslash is doubled once more.
     */
    static String quoteArgument(String arg) {
        String escaped = arg.replace("%", "%%");
        boolean plain = !escaped.isEmpty() && escaped.chars().allMatch(c -> Character.isLetterOrDigit(c)
                || "-_./=:,+@%".indexOf(c) >= 0);
        if (plain) return escaped;
        String quoted = escaped.replace("\\", "\\\\").replace("\"", "\\\"").replace("`", "\\`").replace("$", "\\$");
        return "\"" + quoted.replace("\\", "\\\\") + "\"";
    }
}
