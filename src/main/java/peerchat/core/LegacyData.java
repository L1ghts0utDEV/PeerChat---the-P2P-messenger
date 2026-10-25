package peerchat.core;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Brings the data of the old name of this app (HomeHub) over to PeerChat, so chats, keys and paired devices
 * survive the rename:
 * <ul>
 *   <li>the default folder {@code ~/.homehub} becomes {@code ~/.peerchat}</li>
 *   <li>the database file {@code HomeHub.db} (with its -wal and -shm files) becomes {@code PeerChat.db}</li>
 * </ul>
 * Nothing is ever overwritten: if the new folder or file already exists, the old one is left alone.
 */
public final class LegacyData {
    private LegacyData() {}

    static final String OLD_FOLDER = ".homehub";
    static final String OLD_DATABASE = "HomeHub.db";
    static final String NEW_DATABASE = "PeerChat.db";
    private static final String[] DATABASE_SUFFIXES = {"", "-wal", "-shm"};

    /** Call once at start-up, before anything is read from the data folder. */
    public static void migrate(AppConfig config) throws IOException {
        migrate(Path.of(System.getProperty("user.home")), config);
    }

    static void migrate(Path home, AppConfig config) throws IOException {
        Path oldFolder = home.resolve(OLD_FOLDER).toAbsolutePath().normalize();
        Path defaultFolder = home.resolve(".peerchat").toAbsolutePath().normalize();
        boolean usesDefaultFolder = config.dataDir().equals(defaultFolder);

        if (usesDefaultFolder && Files.isDirectory(oldFolder) && !Files.exists(defaultFolder)) {
            if (portInUse(config.port())) {
                throw new IOException("Found the data of the old HomeHub app in " + oldFolder + ", but port " + config.port()
                        + " is in use. Close HomeHub first, then start PeerChat again (your chats will be moved over).");
            }
            try {
                Files.move(oldFolder, defaultFolder, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                throw new IOException("Could not move " + oldFolder + " to " + defaultFolder + " (" + e.getMessage()
                        + "). Move it by hand, then start PeerChat again.", e);
            }
        }
        renameDatabase(config.dataDir());
    }

    /** HomeHub.db becomes PeerChat.db, together with the -wal and -shm files that may belong to it. */
    static void renameDatabase(Path dataDir) throws IOException {
        Path oldDatabase = dataDir.resolve(OLD_DATABASE);
        Path newDatabase = dataDir.resolve(NEW_DATABASE);
        if (!Files.exists(oldDatabase) || Files.exists(newDatabase)) return;
        for (String suffix : DATABASE_SUFFIXES) {
            Path from = dataDir.resolve(OLD_DATABASE + suffix);
            if (Files.exists(from)) {
                Files.move(from, dataDir.resolve(NEW_DATABASE + suffix), StandardCopyOption.ATOMIC_MOVE);
            }
        }
    }

    private static boolean portInUse(int port) {
        try (ServerSocket probe = new ServerSocket(port)) {
            probe.setReuseAddress(true);
            return false;
        } catch (IOException e) {
            return true;
        }
    }
}
