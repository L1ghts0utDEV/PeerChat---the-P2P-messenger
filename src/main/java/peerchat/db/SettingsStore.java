package peerchat.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** A small key/value store for settings of this device (such as Ghost Mode), kept in the database. */
public final class SettingsStore {
    private final Database database;

    public SettingsStore(Database database) {
        this.database = database;
    }

    public Optional<String> get(String key) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement("SELECT value FROM settings WHERE key = ?")) {
            statement.setString(1, key);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(rows.getString(1)) : Optional.empty();
            }
        }
    }

    public void put(String key, String value) throws SQLException {
        String sql = "INSERT INTO settings (key, value) VALUES (?, ?) "
                + "ON CONFLICT(key) DO UPDATE SET value = excluded.value";
        try (Connection connection = database.open(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    /** Removes a setting. Nothing happens if it does not exist. */
    public void remove(String key) throws SQLException {
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM settings WHERE key = ?")) {
            statement.setString(1, key);
            statement.executeUpdate();
        }
    }

    /** All settings whose key starts with the prefix, as key to value (the key still has the prefix). */
    public Map<String, String> withPrefix(String prefix) throws SQLException {
        Map<String, String> found = new LinkedHashMap<>();
        try (Connection connection = database.open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT key, value FROM settings WHERE substr(key, 1, ?) = ? ORDER BY key")) {
            statement.setInt(1, prefix.length());
            statement.setString(2, prefix);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    found.put(rows.getString(1), rows.getString(2));
                }
            }
        }
        return found;
    }

    public boolean getBoolean(String key, boolean fallback) throws SQLException {
        return get(key).map(value -> value.equals("1")).orElse(fallback);
    }

    public void putBoolean(String key, boolean value) throws SQLException {
        put(key, value ? "1" : "0");
    }
}
