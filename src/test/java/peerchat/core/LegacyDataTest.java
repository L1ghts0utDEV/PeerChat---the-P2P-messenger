package peerchat.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.app.AppRuntime;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rename from HomeHub to PeerChat must not lose anybody's chats, keys or paired devices. */
class LegacyDataTest {
    @TempDir
    Path home;

    private static int freePort() throws IOException {
        try (ServerSocket probe = new ServerSocket(0)) {
            return probe.getLocalPort();
        }
    }

    private AppConfig defaultConfig() throws IOException {
        return new AppConfig(freePort(), home.resolve(".peerchat"), null, false);
    }

    private void oldInstall() throws IOException {
        Path old = Files.createDirectory(home.resolve(".homehub"));
        Files.writeString(old.resolve("identity"), "the-device-id");
        Files.writeString(old.resolve("settings.properties"), "scale=120");
        Files.writeString(old.resolve("HomeHub.db"), "database");
        Files.writeString(old.resolve("HomeHub.db-wal"), "wal");
        Files.writeString(old.resolve("HomeHub.db-shm"), "shm");
    }

    @Test
    void theOldFolderAndDatabaseMoveOverWithAllTheirContent() throws Exception {
        oldInstall();
        LegacyData.migrate(home, defaultConfig());

        Path now = home.resolve(".peerchat");
        assertFalse(Files.exists(home.resolve(".homehub")));
        assertEquals("the-device-id", Files.readString(now.resolve("identity")));
        assertEquals("scale=120", Files.readString(now.resolve("settings.properties")));
        assertEquals("database", Files.readString(now.resolve("PeerChat.db")));
        assertEquals("wal", Files.readString(now.resolve("PeerChat.db-wal")));
        assertEquals("shm", Files.readString(now.resolve("PeerChat.db-shm")));
        assertFalse(Files.exists(now.resolve("HomeHub.db")));
    }

    @Test
    void anExistingNewFolderIsNeverOverwrittenAndTheOldOneStaysWhereItIs() throws Exception {
        oldInstall();
        Path now = Files.createDirectory(home.resolve(".peerchat"));
        Files.writeString(now.resolve("identity"), "new-id");

        LegacyData.migrate(home, defaultConfig());

        assertEquals("new-id", Files.readString(now.resolve("identity")));
        assertTrue(Files.exists(home.resolve(".homehub/HomeHub.db")));
        assertFalse(Files.exists(now.resolve("PeerChat.db")));
    }

    @Test
    void aCustomDataFolderOnlyGetsItsDatabaseRenamed() throws Exception {
        oldInstall();
        Path custom = Files.createDirectory(home.resolve("custom"));
        Files.writeString(custom.resolve("HomeHub.db"), "custom database");
        AppConfig config = new AppConfig(freePort(), custom, null, false);

        LegacyData.migrate(home, config);

        assertEquals("custom database", Files.readString(custom.resolve("PeerChat.db")));
        assertTrue(Files.exists(home.resolve(".homehub/HomeHub.db")), "the default old folder is not touched");
        assertFalse(Files.exists(home.resolve(".peerchat")));
    }

    @Test
    void aDatabaseThatAlreadyHasTheNewNameIsNotReplaced() throws Exception {
        Path folder = Files.createDirectory(home.resolve(".peerchat"));
        Files.writeString(folder.resolve("HomeHub.db"), "old");
        Files.writeString(folder.resolve("PeerChat.db"), "new");
        LegacyData.migrate(home, defaultConfig());
        assertEquals("new", Files.readString(folder.resolve("PeerChat.db")));
        assertEquals("old", Files.readString(folder.resolve("HomeHub.db")));
    }

    @Test
    void nothingHappensOnAFreshComputer() throws Exception {
        LegacyData.migrate(home, defaultConfig());
        assertFalse(Files.exists(home.resolve(".peerchat")));
        assertFalse(Files.exists(home.resolve(".homehub")));
    }

    @Test
    void ifTheOldAppStillRunsNothingIsMovedAndTheMessageSaysWhy() throws Exception {
        oldInstall();
        try (ServerSocket busy = new ServerSocket(0)) {
            AppConfig config = new AppConfig(busy.getLocalPort(), home.resolve(".peerchat"), null, false);
            IOException e = assertThrows(IOException.class, () -> LegacyData.migrate(home, config));
            assertTrue(e.getMessage().contains("Close HomeHub"), e.getMessage());
        }
        assertTrue(Files.exists(home.resolve(".homehub/HomeHub.db")));
        assertFalse(Files.exists(home.resolve(".peerchat")));
    }

    @Test
    void aRealStartAfterTheRenameKeepsTheSameDeviceIdentity() throws Exception {
        Path folder = home.resolve("device");
        String[] args = {"--port", String.valueOf(freePort()), "--data-dir", folder.toString(), "--name", "Legacy"};
        String idBefore;
        try (AppRuntime first = AppRuntime.start(AppConfig.parse(args))) {
            idBefore = first.me().deviceId();
        }
        // what an installation of the old app looks like: the database has the old name
        Files.move(folder.resolve("PeerChat.db"), folder.resolve("HomeHub.db"));

        try (AppRuntime second = AppRuntime.start(AppConfig.parse(args))) {
            assertEquals(idBefore, second.me().deviceId());
        }
        assertTrue(Files.exists(folder.resolve("PeerChat.db")));
        assertFalse(Files.exists(folder.resolve("HomeHub.db")));
    }
}
