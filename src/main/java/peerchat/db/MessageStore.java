package peerchat.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;

/** Reads and writes chat messages. */
public final class MessageStore {

    private static final String COLUMNS = "id, msg_id, room_id, sender_id, recipient_id, content, timestamp, status";

    private final Database database;

    public MessageStore(Database database) {
        this.database = database;
    }

    /** Saves a message this device sends. Throws SQLException if the message ID exists already. */
    public StoredMessage saveSent(String msgId, String roomId, String senderId, String recipientId, String content,
                                  long timestamp, MessageStatus status) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO messages (msg_id, room_id, sender_id, recipient_id, content, timestamp, status) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            bind(statement, msgId, roomId, senderId, recipientId, content, timestamp, status);
            statement.executeUpdate();
            return new StoredMessage(lastInsertedRow(connection), msgId, roomId, senderId, recipientId, content,
                    timestamp, status);
        }
    }

    /**
     * Saves a message that arrived. Returns empty if this message ID is already stored (a repeated delivery),
     * so the caller knows not to show it twice.
     */
    public Optional<StoredMessage> saveReceived(String msgId, String roomId, String senderId, String recipientId,
                                                String content, long timestamp) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO messages (msg_id, room_id, sender_id, recipient_id, content, timestamp, status) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(msg_id) DO NOTHING")) {
            bind(statement, msgId, roomId, senderId, recipientId, content, timestamp, MessageStatus.RECEIVED);
            if (statement.executeUpdate() == 0) return Optional.empty();
            return Optional.of(new StoredMessage(lastInsertedRow(connection), msgId, roomId, senderId, recipientId,
                    content, timestamp, MessageStatus.RECEIVED));
        }
    }

    /** The row number of the insert just made on this connection (the SQLite driver has no generated-keys flag). */
    private static long lastInsertedRow(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT last_insert_rowid()")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    public Optional<StoredMessage> find(String msgId) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " + COLUMNS + " FROM messages WHERE msg_id = ?")) {
            statement.setString(1, msgId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        }
    }

    public void updateStatus(String msgId, MessageStatus status) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement("UPDATE messages SET status = ? WHERE msg_id = ?")) {
            statement.setString(1, status.name());
            statement.setString(2, msgId);
            statement.executeUpdate();
        }
    }

    /** The newest messages of a chat, oldest first. */
    public List<StoredMessage> history(String roomId, int limit) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM (SELECT " + COLUMNS + " FROM messages WHERE room_id = ? "
                + "ORDER BY timestamp DESC, id DESC LIMIT ?) ORDER BY timestamp ASC, id ASC";
        List<StoredMessage> messages = new ArrayList<>();
        try (Connection connection = database.open(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, roomId);
            statement.setInt(2, limit);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    messages.add(read(rs));
                }
            }
        }
        return Collections.unmodifiableList(messages);
    }

    /** The newest message of every chat that has any, by chat. Used for the chat list. */
    public Map<String, StoredMessage> lastMessages() throws SQLException {
        Map<String, StoredMessage> latest = new LinkedHashMap<>();
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " + COLUMNS + " FROM messages WHERE id IN (SELECT MAX(id) FROM messages GROUP BY room_id)");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                StoredMessage message = read(rs);
                latest.put(message.roomId(), message);
            }
        }
        return Collections.unmodifiableMap(latest);
    }

    /** Messages this device sent that did not reach everyone (FAILED or PARTIAL), oldest first. */
    public List<StoredMessage> undelivered(String senderId) throws SQLException {
        List<StoredMessage> messages = new ArrayList<>();
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " + COLUMNS + " FROM messages WHERE sender_id = ? AND room_id <> 'SELF' "
                             + "AND status IN ('FAILED', 'PARTIAL') ORDER BY id")) {
            statement.setString(1, senderId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    messages.add(read(rs));
                }
            }
        }
        return Collections.unmodifiableList(messages);
    }

    /** Marks messages left in PENDING (the app was closed while sending) as FAILED. Returns how many. */
    public int failPending() throws SQLException {
        try (Connection connection = database.open(); Statement statement = connection.createStatement()) {
            return statement.executeUpdate("UPDATE messages SET status = 'FAILED' WHERE status = 'PENDING'");
        }
    }

    private static void bind(PreparedStatement statement, String msgId, String roomId, String senderId,
                             String recipientId, String content, long timestamp, MessageStatus status)
            throws SQLException {
        statement.setString(1, msgId);
        statement.setString(2, roomId);
        statement.setString(3, senderId);
        statement.setString(4, recipientId);
        statement.setString(5, content);
        statement.setLong(6, timestamp);
        statement.setString(7, status.name());
    }

    private static StoredMessage read(ResultSet rs) throws SQLException {
        return new StoredMessage(rs.getLong("id"), rs.getString("msg_id"), rs.getString("room_id"),
                rs.getString("sender_id"), rs.getString("recipient_id"), rs.getString("content"),
                rs.getLong("timestamp"), MessageStatus.parse(rs.getString("status")));
    }
}
