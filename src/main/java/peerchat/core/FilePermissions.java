package peerchat.core;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/**
 * Keeps the data folder private: the folder itself is readable only by its owner (700), and so are the identity
 * file, the database (with its WAL files) and the settings (600). The database holds every message and the keys
 * of all paired devices, so other accounts on the same computer must not be able to read it.
 *
 * This only works on systems with POSIX permissions (Linux, macOS). Everywhere else, and whenever a change is not
 * allowed, it quietly does nothing.
 */
public final class FilePermissions {
    private FilePermissions() {}

    private static final Set<PosixFilePermission> FOLDER = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE = PosixFilePermissions.fromString("rw-------");

    /**
     * Creates the data folder if it is missing and makes it private. A folder that already exists is only changed
     * if it clearly is a PeerChat folder (it holds the identity, database or settings file), so pointing
     * {@code --data-dir} at some other folder never changes that folder's permissions.
     */
    public static void protectDataDir(Path dir) {
        Path folder = dir.toAbsolutePath().normalize();
        try {
            if (!Files.isDirectory(folder)) {
                Files.createDirectories(folder);
            } else if (!holdsPeerChatFiles(folder)) {
                return;
            }
            Files.setPosixFilePermissions(folder, FOLDER);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            // not possible here (for example Windows): nothing to do
        }
    }

    /** Makes the identity file, the settings file and the database files (including -wal and -shm) private. */
    public static void protectFiles(Path dir) {
        Path folder = dir.toAbsolutePath().normalize();
        restrict(folder.resolve("identity"));
        restrict(folder.resolve(Settings.FILE_NAME));
        try (DirectoryStream<Path> databaseFiles = Files.newDirectoryStream(folder, "PeerChat.db*")) {
            for (Path file : databaseFiles) {
                restrict(file);
            }
        } catch (IOException | SecurityException e) {
            // folder missing or not readable: nothing to do
        }
    }

    private static boolean holdsPeerChatFiles(Path folder) {
        return Files.exists(folder.resolve("identity")) || Files.exists(folder.resolve("PeerChat.db"))
                || Files.exists(folder.resolve(Settings.FILE_NAME));
    }

    private static void restrict(Path file) {
        try {
            if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                Files.setPosixFilePermissions(file, FILE);
            }
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            // not possible here: nothing to do
        }
    }
}
