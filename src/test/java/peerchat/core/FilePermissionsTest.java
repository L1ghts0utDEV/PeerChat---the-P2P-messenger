package peerchat.core;

import peerchat.app.AppRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FilePermissionsTest {

    @TempDir
    Path temp;

    private static void assumePosix() {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
    }

    private static String mode(Path path) throws IOException {
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(path));
    }

    @Test
    void aNewFolderIsPrivate() throws Exception {
        assumePosix();
        Path folder = temp.resolve("data");
        FilePermissions.protectDataDir(folder);
        assertEquals("rwx------", mode(folder));
    }

    @Test
    void filesBecomePrivateAndOtherFilesAreLeftAlone() throws Exception {
        assumePosix();
        Files.writeString(temp.resolve("identity"), "x");
        Files.writeString(temp.resolve("settings.properties"), "x");
        Files.writeString(temp.resolve("PeerChat.db"), "x");
        Files.writeString(temp.resolve("PeerChat.db-wal"), "x");
        Files.writeString(temp.resolve("PeerChat.db-shm"), "x");
        Files.writeString(temp.resolve("notes.txt"), "x");
        for (String name : new String[] {"identity", "settings.properties", "PeerChat.db", "PeerChat.db-wal", "PeerChat.db-shm", "notes.txt"}) {
            Files.setPosixFilePermissions(temp.resolve(name), PosixFilePermissions.fromString("rw-r--r--"));
        }
        FilePermissions.protectFiles(temp);
        for (String name : new String[] {"identity", "settings.properties", "PeerChat.db", "PeerChat.db-wal", "PeerChat.db-shm"}) {
            assertEquals("rw-------", mode(temp.resolve(name)), name);
        }
        assertEquals("rw-r--r--", mode(temp.resolve("notes.txt")));
    }

    @Test
    void anOldPeerChatFolderIsTightenedButAnUnrelatedFolderIsNot() throws Exception {
        assumePosix();
        Path old = Files.createDirectory(temp.resolve("old"));
        Files.writeString(old.resolve("identity"), "x");
        Files.setPosixFilePermissions(old, PosixFilePermissions.fromString("rwxr-xr-x"));
        FilePermissions.protectDataDir(old);
        assertEquals("rwx------", mode(old));

        Path other = Files.createDirectory(temp.resolve("other"));
        Files.writeString(other.resolve("holiday-photos.zip"), "x");
        Files.setPosixFilePermissions(other, PosixFilePermissions.fromString("rwxr-xr-x"));
        FilePermissions.protectDataDir(other);
        assertEquals("rwxr-xr-x", mode(other));
    }

    @Test
    void aStartedDeviceHasPrivateFolderAndFiles() throws Exception {
        assumePosix();
        int port;
        try (ServerSocket probe = new ServerSocket(0)) {
            port = probe.getLocalPort();
        }
        Path folder = temp.resolve("device");
        try (AppRuntime runtime = AppRuntime.start(AppConfig.parse(new String[] {
                "--port", String.valueOf(port), "--data-dir", folder.toString(), "--name", "Perm"}))) {
            assertEquals("Perm", runtime.me().deviceName());
            assertEquals("rwx------", mode(folder));
            assertEquals("rw-------", mode(folder.resolve("identity")));
            assertEquals("rw-------", mode(folder.resolve("PeerChat.db")));
        }
    }
}
