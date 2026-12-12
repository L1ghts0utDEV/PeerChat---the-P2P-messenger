package peerchat.ui;

import peerchat.db.SettingsStore;

import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Private names for other devices. A nickname is only stored on this device (in the settings table, key
 * {@code nickname.<deviceId>}) and is never sent to anybody; it is shown instead of the device's own name.
 */
final class Nicknames {
    static final String PREFIX = "nickname.";
    /** Longest nickname, in code points. */
    static final int MAX = 32;

    private final SettingsStore store;
    private final Map<String, String> byId = new ConcurrentHashMap<>();

    Nicknames(SettingsStore store) {
        this.store = store;
        try {
            for (Map.Entry<String, String> row : store.withPrefix(PREFIX).entrySet()) {
                String nickname = clean(row.getValue());
                if (!nickname.isEmpty()) byId.put(row.getKey().substring(PREFIX.length()), nickname);
            }
        } catch (SQLException e) {
            // no nicknames until the database can be read again
        }
    }

    /** The nickname of the device, or null when it has none. */
    String get(String deviceId) {
        return byId.get(deviceId);
    }

    /** The nickname if there is one, otherwise the device's own name. */
    String display(String deviceId, String deviceName) {
        String nickname = byId.get(deviceId);
        return nickname != null ? nickname : deviceName;
    }

    /** Saves the nickname; an empty one (after cleaning) removes it. */
    void set(String deviceId, String raw) throws SQLException {
        String nickname = clean(raw);
        if (nickname.isEmpty()) {
            store.remove(PREFIX + deviceId);
            byId.remove(deviceId);
        } else {
            store.put(PREFIX + deviceId, nickname);
            byId.put(deviceId, nickname);
        }
    }

    /** One line, no control characters, no double spaces, at most {@link #MAX} code points (never cut inside an emoji). */
    static String clean(String raw) {
        if (raw == null) return "";
        String text = raw.replaceAll("[\\p{Cc}\\s]+", " ").strip();
        if (text.codePointCount(0, text.length()) > MAX) {
            text = text.substring(0, RichText.cutPoint(text, MAX)).stripTrailing();
        }
        return text;
    }
}
