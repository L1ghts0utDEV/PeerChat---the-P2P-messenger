package peerchat.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsStoreTest {
    @TempDir
    Path dir;

    @Test
    void missingKeysGiveTheFallback() throws Exception {
        SettingsStore store = new SettingsStore(new Database(dir.resolve("a.db")));
        assertTrue(store.get("nothing").isEmpty());
        assertFalse(store.getBoolean("ghost_mode", false));
        assertTrue(store.getBoolean("ghost_mode", true));
    }

    @Test
    void valuesAreSavedReplacedAndKeptAcrossConnections() throws Exception {
        Path file = dir.resolve("b.db");
        SettingsStore store = new SettingsStore(new Database(file));
        store.put("key", "one");
        store.put("key", "two");
        assertEquals("two", new SettingsStore(new Database(file)).get("key").orElseThrow());
        store.putBoolean("ghost_mode", true);
        assertTrue(new SettingsStore(new Database(file)).getBoolean("ghost_mode", false));
        store.putBoolean("ghost_mode", false);
        assertFalse(store.getBoolean("ghost_mode", true));
    }

    @Test
    void settingsCanBeRemovedAndFoundByPrefix() throws Exception {
        SettingsStore store = new SettingsStore(new Database(dir.resolve("c.db")));
        store.put("unread.a", "2");
        store.put("unread.b", "5");
        store.put("unreadable", "x");
        store.put("ghost_mode", "1");
        assertEquals(java.util.Map.of("unread.a", "2", "unread.b", "5"), store.withPrefix("unread."));
        store.remove("unread.a");
        store.remove("never-existed");
        assertEquals(java.util.Map.of("unread.b", "5"), store.withPrefix("unread."));
        assertEquals("1", store.get("ghost_mode").orElseThrow());
    }
}
