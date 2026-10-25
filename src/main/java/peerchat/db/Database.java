package peerchat.db;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;

/**
 * This device's own SQLite database. Opens connections and keeps the schema up to date.
 *
 * Schema changes are added as a NEW entry at the end of MIGRATIONS and never edited afterwards.
 * The version the file is at is stored inside the database itself (PRAGMA user_version).
 */
public final class Database {

    /** One entry per schema version. Each entry is a list of single SQL statements. */
    private static final List<List<String>> MIGRATIONS = List.of(
            // Version 1
            List.of(
                    // small key/value store, e.g. ghost_mode
                    """
                    CREATE TABLE settings (
                        key   TEXT PRIMARY KEY,
                        value TEXT NOT NULL
                    )""",
                    // devices this device has been paired with
                    """
                    CREATE TABLE peers (
                        device_id     TEXT PRIMARY KEY,
                        name          TEXT NOT NULL,
                        os            TEXT NOT NULL,
                        last_ip       TEXT,
                        paired_at     INTEGER NOT NULL,
                        shared_secret TEXT
                    )""",
                    // room_id is the peer's device ID for direct chats, or the fixed values EVERYONE / SELF
                    """
                    CREATE TABLE messages (
                        id           INTEGER PRIMARY KEY AUTOINCREMENT,
                        msg_id       TEXT NOT NULL UNIQUE,
                        room_id      TEXT NOT NULL,
                        sender_id    TEXT NOT NULL,
                        recipient_id TEXT NOT NULL,
                        content      TEXT NOT NULL,
                        timestamp    INTEGER NOT NULL,
                        status       TEXT NOT NULL
                    )""",
                    "CREATE INDEX idx_messages_room ON messages (room_id, timestamp, id)"
            ),
            // Version 2: each peer listens on its own port (8888 for every pairing made before this version)
            List.of(
                    "ALTER TABLE peers ADD COLUMN port INTEGER NOT NULL DEFAULT 8888"
            )
    );

    public static final int LATEST_VERSION = MIGRATIONS.size();

    private final Path file;
    private final String url;
    private final Properties properties;

    /** Opens the database file (creating it if needed) and migrates it to the latest schema. */
    public Database(Path file) throws IOException, SQLException {
        this.file = file.toAbsolutePath().normalize();
        Files.createDirectories(this.file.getParent());

        SQLiteConfig config = new SQLiteConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);   // readers do not block the writer
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
        config.setBusyTimeout(5000);                           // wait up to 5 s instead of failing with "locked"
        config.enforceForeignKeys(true);
        this.properties = config.toProperties();
        this.url = "jdbc:sqlite:" + this.file;

        migrate();
    }

    public Path file() {
        return file;
    }

    /** Opens a new connection. Callers close it with try-with-resources. Connections are cheap in SQLite. */
    public Connection open() throws SQLException {
        return DriverManager.getConnection(url, properties);
    }

    public int schemaVersion() throws SQLException {
        try (Connection connection = open()) {
            return readUserVersion(connection);
        }
    }

    public String journalMode() throws SQLException {
        try (Connection connection = open();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA journal_mode")) {
            return rs.next() ? rs.getString(1) : "unknown";
        }
    }

    private void migrate() throws SQLException {
        try (Connection connection = open()) {
            int current = readUserVersion(connection);
            if (current > LATEST_VERSION) {
                throw new SQLException("This database was created by a newer PeerChat (schema version "
                        + current + ", this app only knows up to " + LATEST_VERSION + ")");
            }
            for (int version = current + 1; version <= LATEST_VERSION; version++) {
                connection.setAutoCommit(false);
                try (Statement statement = connection.createStatement()) {
                    for (String sql : MIGRATIONS.get(version - 1)) {
                        statement.execute(sql);
                    }
                    statement.execute("PRAGMA user_version = " + version);
                    connection.commit();
                } catch (SQLException e) {
                    connection.rollback();
                    throw e;
                }
            }
        }
    }

    private static int readUserVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA user_version")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }
}
