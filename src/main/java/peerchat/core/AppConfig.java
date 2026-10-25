package peerchat.core;

import java.nio.file.Path;

/**
 * Start-up settings, read from the command line.
 *
 * @param port         TCP port this device listens on
 * @param dataDir      folder holding this device's identity file and database
 * @param nameOverride device name to show to others, or null to use the computer name
 * @param console      true to use the text console instead of the window
 */
public record AppConfig(int port, Path dataDir, String nameOverride, boolean console) {

    public static final int DEFAULT_PORT = 8888;

    public static final String USAGE = """
            Usage: peerchat [--port N] [--data-dir PATH] [--name NAME] [--console]
              --port N         TCP port to listen on (default 8888)
              --data-dir PATH  folder for identity and database (default ~/.peerchat)
              --name NAME      device name shown to others (default: computer name)
              --console        use the text console instead of the window
            """;

    public AppConfig {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid port: " + port + " (use 1-65535)");
        }
        dataDir = dataDir.toAbsolutePath().normalize();
        if (nameOverride != null && nameOverride.isBlank()) {
            nameOverride = null;
        }
    }

    public Path databaseFile() {
        return dataDir.resolve("PeerChat.db");
    }

    public Path identityFile() {
        return dataDir.resolve("identity");
    }

    public static Path defaultDataDir() {
        return Path.of(System.getProperty("user.home"), ".peerchat");
    }

    /** Parses command line arguments. Throws IllegalArgumentException with a readable message on bad input. */
    public static AppConfig parse(String[] args) {
        int port = DEFAULT_PORT;
        Path dataDir = defaultDataDir();
        String name = null;
        boolean console = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            String key = arg;
            String value = null;
            int eq = arg.indexOf('=');
            if (arg.startsWith("--") && eq > 0) {
                key = arg.substring(0, eq);
                value = arg.substring(eq + 1);
            }

            switch (key) {
                case "--console" -> {
                    if (value != null) throw new IllegalArgumentException("--console does not take a value");
                    console = true;
                }
                case "--port", "--data-dir", "--name" -> {
                    if (value == null) {
                        if (i + 1 >= args.length) {
                            throw new IllegalArgumentException("Missing value for " + key);
                        }
                        value = args[++i];
                    }
                    switch (key) {
                        case "--port" -> port = parsePort(value);
                        case "--data-dir" -> dataDir = expandHome(value);
                        default -> name = value;
                    }
                }
                default -> throw new IllegalArgumentException("Unknown argument: " + arg);
            }
        }
        return new AppConfig(port, dataDir, name, console);
    }

    private static int parsePort(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid port: " + text + " (use 1-65535)");
        }
    }

    /** Turns "~" and "~/x" into the user's home folder, since only a shell does that by itself. */
    private static Path expandHome(String text) {
        String home = System.getProperty("user.home");
        if (text.equals("~")) return Path.of(home);
        if (text.startsWith("~/") || text.startsWith("~\\")) return Path.of(home).resolve(text.substring(2));
        return Path.of(text);
    }
}
