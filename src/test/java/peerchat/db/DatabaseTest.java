package peerchat.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseTest {

    @TempDir
    Path tempDir;

    private static void insertMessage(Connection c, String msgId, String room) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO messages (msg_id, room_id, sender_id, recipient_id, content, timestamp, status) "
                        + "VALUES (?, ?, 'a', 'b', 'hello', 1, 'DELIVERED')")) {
            ps.setString(1, msgId);
            ps.setString(2, room);
            ps.executeUpdate();
        }
    }

    private static int count(Connection c, String table) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Test
    void createsFileAndSchemaInMissingFolder() throws Exception {
        Path file = tempDir.resolve("deep/er/PeerChat.db");
        Database db = new Database(file);
        assertTrue(Files.exists(file));
        assertEquals(Database.LATEST_VERSION, db.schemaVersion());
        try (Connection c = db.open()) {
            assertEquals(0, count(c, "settings"));
            assertEquals(0, count(c, "peers"));
            assertEquals(0, count(c, "messages"));
        }
    }

    @Test
    void usesWriteAheadLogging() throws Exception {
        assertEquals("wal", new Database(tempDir.resolve("PeerChat.db")).journalMode());
    }

    @Test
    void reopeningKeepsDataAndDoesNotMigrateTwice() throws Exception {
        Path file = tempDir.resolve("PeerChat.db");
        Database first = new Database(file);
        try (Connection c = first.open()) {
            insertMessage(c, "m1", "EVERYONE");
        }
        Database second = new Database(file);
        assertEquals(Database.LATEST_VERSION, second.schemaVersion());
        try (Connection c = second.open()) {
            assertEquals(1, count(c, "messages"));
        }
    }

    @Test
    void sameMessageIdCannotBeSavedTwice() throws Exception {
        Database db = new Database(tempDir.resolve("PeerChat.db"));
        try (Connection c = db.open()) {
            insertMessage(c, "m1", "EVERYONE");
            assertThrows(SQLException.class, () -> insertMessage(c, "m1", "EVERYONE"));
            assertEquals(1, count(c, "messages"));
        }
    }

    @Test
    void refusesDatabaseFromNewerVersion() throws Exception {
        Path file = tempDir.resolve("PeerChat.db");
        Database db = new Database(file);
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.execute("PRAGMA user_version = " + (Database.LATEST_VERSION + 1));
        }
        assertThrows(SQLException.class, () -> new Database(file));
    }

    @Test
    void manyThreadsCanWriteAtTheSameTime() throws Exception {
        Database db = new Database(tempDir.resolve("PeerChat.db"));
        int threads = 8;
        int perThread = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int thread = t;
            futures.add(pool.submit(() -> {
                try {
                    for (int i = 0; i < perThread; i++) {
                        try (Connection c = db.open()) {
                            insertMessage(c, "t" + thread + "-" + i, "EVERYONE");
                        }
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            }));
        }
        for (Future<?> f : futures) f.get();
        pool.shutdown();
        try (Connection c = db.open()) {
            assertEquals(threads * perThread, count(c, "messages"));
        }
    }
}
