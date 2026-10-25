package peerchat.app;

import peerchat.db.Database;
import peerchat.db.SettingsStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnreadCountsTest {
    @TempDir
    Path dir;

    @Test
    void countsSurviveARestart() throws Exception {
        Path file = dir.resolve("a.db");
        UnreadCounts first = UnreadCounts.load(new SettingsStore(new Database(file)), room -> true);
        first.increment("room-1");
        first.increment("room-1");
        first.increment("EVERYONE");
        assertEquals(3, first.total());

        UnreadCounts second = UnreadCounts.load(new SettingsStore(new Database(file)), room -> true);
        assertEquals(Map.of("room-1", 2, "EVERYONE", 1), second.view());
        assertEquals(3, second.total());
    }

    @Test
    void readingAChatRemovesItsCountForGood() throws Exception {
        Path file = dir.resolve("b.db");
        UnreadCounts counts = UnreadCounts.load(new SettingsStore(new Database(file)), room -> true);
        counts.increment("room-1");
        assertTrue(counts.remove("room-1"));
        assertFalse(counts.remove("room-1"), "nothing left to clear");
        assertFalse(counts.remove("never-had-any"));
        assertEquals(0, counts.total());

        assertTrue(UnreadCounts.load(new SettingsStore(new Database(file)), room -> true).view().isEmpty());
    }

    @Test
    void countsOfChatsThatNoLongerExistAreDroppedAndBadValuesIgnored() throws Exception {
        Path file = dir.resolve("c.db");
        SettingsStore store = new SettingsStore(new Database(file));
        store.put("unread.gone", "4");
        store.put("unread.kept", "2");
        store.put("unread.broken", "lots");
        store.put("unread.zero", "0");
        store.put("unread.negative", "-3");
        store.put("ghost_mode", "1");

        UnreadCounts counts = UnreadCounts.load(store, room -> !room.equals("gone"));
        assertEquals(Map.of("kept", 2), counts.view());
        // the unusable entries were cleaned out of the database, other settings are untouched
        assertEquals(Map.of("unread.kept", "2"), store.withPrefix("unread."));
        assertEquals("1", store.get("ghost_mode").orElseThrow());
    }
}
