package peerchat.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Protects the databases that already exist on real devices: they must survive every upgrade. */
class DatabaseMigrationTest {

    @TempDir
    Path tempDir;

    @Test
    void versionOneDatabaseWithDataIsUpgraded() throws Exception {
        Path file = tempDir.resolve("PeerChat.db");
        // exactly what version 1 of the app created, plus a pairing and a message made with it
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
            statement.execute("CREATE TABLE peers (device_id TEXT PRIMARY KEY, name TEXT NOT NULL, os TEXT NOT NULL, "
                    + "last_ip TEXT, paired_at INTEGER NOT NULL, shared_secret TEXT)");
            statement.execute("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, msg_id TEXT NOT NULL UNIQUE, "
                    + "room_id TEXT NOT NULL, sender_id TEXT NOT NULL, recipient_id TEXT NOT NULL, content TEXT NOT NULL, "
                    + "timestamp INTEGER NOT NULL, status TEXT NOT NULL)");
            statement.execute("CREATE INDEX idx_messages_room ON messages (room_id, timestamp, id)");
            statement.execute("INSERT INTO peers VALUES ('dev-1', 'Desktop', 'LINUX', '192.168.178.58', 5000, 'c2VjcmV0')");
            statement.execute("INSERT INTO messages (msg_id, room_id, sender_id, recipient_id, content, timestamp, status) "
                    + "VALUES ('m1', 'EVERYONE', 'x', 'EVERYONE', 'old message', 1, 'RECEIVED')");
            statement.execute("PRAGMA user_version = 1");
        }

        Database database = new Database(file);

        assertEquals(Database.LATEST_VERSION, database.schemaVersion());
        Peer peer = new PeerStore(database).find("dev-1").orElseThrow();
        assertEquals("Desktop", peer.name());
        assertEquals("192.168.178.58", peer.lastIp());
        assertEquals(8888, peer.port(), "pairings from before ports were stored get the default port");
        assertEquals(5000L, peer.pairedAt());
        assertEquals("old message", new MessageStore(database).find("m1").orElseThrow().content());
    }
}
