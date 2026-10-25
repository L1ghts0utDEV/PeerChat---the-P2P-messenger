package peerchat.app;

import peerchat.db.SettingsStore;

import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * How many unread messages each chat has. The counts are kept in the settings table as they change, so they are
 * still there after a restart. Not thread safe: the window uses it from the Swing thread only.
 */
public final class UnreadCounts {
    private static final System.Logger LOG = System.getLogger(UnreadCounts.class.getName());
    static final String PREFIX = "unread.";

    private final SettingsStore store;
    private final Map<String, Integer> counts = new HashMap<>();

    private UnreadCounts(SettingsStore store) {
        this.store = store;
    }

    /**
     * Loads the saved counts. Counts for chats that are no longer valid (for example a device that was unpaired
     * meanwhile) are dropped, and so is anything that is not a positive number.
     */
    public static UnreadCounts load(SettingsStore store, Predicate<String> validRoom) {
        UnreadCounts unread = new UnreadCounts(store);
        try {
            for (Map.Entry<String, String> saved : store.withPrefix(PREFIX).entrySet()) {
                String room = saved.getKey().substring(PREFIX.length());
                int count = parse(saved.getValue());
                if (count > 0 && validRoom.test(room)) {
                    unread.counts.put(room, count);
                } else {
                    store.remove(saved.getKey());
                }
            }
        } catch (SQLException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not read the unread counts: {0}", e.getMessage());
        }
        return unread;
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A live, read-only view of the counts (chat id to count), for building the chat list. */
    public Map<String, Integer> view() {
        return Collections.unmodifiableMap(counts);
    }

    public int total() {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }

    public void increment(String room) {
        int count = counts.merge(room, 1, Integer::sum);
        save(room, count);
    }

    /** Sets the chat to read. Returns true if it had unread messages. */
    public boolean remove(String room) {
        if (counts.remove(room) == null) return false;
        save(room, 0);
        return true;
    }

    private void save(String room, int count) {
        try {
            if (count > 0) {
                store.put(PREFIX + room, String.valueOf(count));
            } else {
                store.remove(PREFIX + room);
            }
        } catch (SQLException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not save the unread count: {0}", e.getMessage());
        }
    }
}
