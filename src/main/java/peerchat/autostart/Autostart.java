package peerchat.autostart;

import peerchat.core.AppConfig;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/** "Start PeerChat when I log in". The operating system is the source of truth, so nothing is stored in the settings. */
public interface Autostart {
    boolean isEnabled();

    void setEnabled(boolean on) throws IOException;

    /** The start-up entry for this system, or empty where PeerChat cannot manage one (macOS, or running from the IDE). */
    static Optional<Autostart> forThisSystem(AppConfig config) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean windows = os.startsWith("windows");
        boolean linux = os.startsWith("linux");
        if (!windows && !linux) return Optional.empty();
        Optional<LaunchCommand> command = LaunchCommand.forRunningApp(config, windows);
        if (command.isEmpty()) return Optional.empty();
        if (windows) {
            return Optional.of(new WindowsAutostart(command.get(), CommandRunner.system(),
                    Path.of(System.getProperty("java.io.tmpdir"))));
        }
        return Optional.of(new LinuxAutostart(command.get(), LinuxAutostart.defaultDirectory()));
    }
}
