package peerchat.autostart;

import peerchat.core.AppConfig;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The command that starts this same PeerChat again, hidden in the tray. It uses the Java that is running right now
 * (not whatever "java" happens to be first on the PATH) and the jar that is running right now.
 */
public record LaunchCommand(List<String> parts) {

    public LaunchCommand {
        parts = List.copyOf(parts);
    }

    public static LaunchCommand of(Path java, Path jar, AppConfig config) {
        List<String> parts = new ArrayList<>();
        parts.add(java.toString());
        parts.add("--enable-native-access=ALL-UNNAMED");
        parts.add("-jar");
        parts.add(jar.toString());
        if (config.port() != AppConfig.DEFAULT_PORT) {
            parts.add("--port");
            parts.add(String.valueOf(config.port()));
        }
        if (!config.dataDir().equals(AppConfig.defaultDataDir().toAbsolutePath().normalize())) {
            parts.add("--data-dir");
            parts.add(config.dataDir().toString());
        }
        if (config.nameOverride() != null) {
            parts.add("--name");
            parts.add(config.nameOverride());
        }
        parts.add("--hidden");
        return new LaunchCommand(parts);
    }

    /** Empty when PeerChat is not running from a jar (for example from the IDE), because then there is nothing to start. */
    public static Optional<LaunchCommand> forRunningApp(AppConfig config, boolean windows) {
        Optional<Path> jar = runningJar();
        Path bin = Path.of(System.getProperty("java.home")).resolve("bin");
        Path java = bin.resolve(windows ? "javaw.exe" : "java");
        if (windows && !Files.isRegularFile(java)) java = bin.resolve("java.exe");
        if (jar.isEmpty() || !Files.isRegularFile(java)) return Optional.empty();
        return Optional.of(of(java, jar.get(), config));
    }

    static Optional<Path> runningJar() {
        try {
            var source = LaunchCommand.class.getProtectionDomain().getCodeSource();
            if (source == null) return Optional.empty();
            Path path = Path.of(source.getLocation().toURI());
            if (path.toString().endsWith(".jar") && Files.isRegularFile(path)) return Optional.of(path.toAbsolutePath());
            return Optional.empty();
        } catch (URISyntaxException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
