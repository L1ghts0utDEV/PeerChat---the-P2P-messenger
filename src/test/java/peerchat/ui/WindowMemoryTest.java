package peerchat.ui;

import peerchat.db.Database;
import peerchat.db.SettingsStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowMemoryTest {
    @TempDir
    Path dir;

    private static final List<Rectangle> ONE_SCREEN = List.of(new Rectangle(0, 0, 1920, 1080));
    private static final List<Rectangle> TWO_SCREENS = List.of(new Rectangle(0, 0, 1920, 1080), new Rectangle(1920, 0, 1280, 1024));

    @Test
    void formatAndParseAreInverse() {
        WindowMemory.Saved saved = new WindowMemory.Saved(new Rectangle(-30, 45, 1040, 700), true);
        assertEquals("-30,45,1040,700,1", WindowMemory.format(saved));
        assertEquals(saved, WindowMemory.parse(WindowMemory.format(saved)).orElseThrow());
        assertEquals(new WindowMemory.Saved(new Rectangle(1, 2, 3, 4), false), WindowMemory.parse(" 1, 2 ,3,4,0 ").orElseThrow());
    }

    @Test
    void damagedTextGivesNothing() {
        for (String bad : new String[] {null, "", "1,2,3", "1,2,3,4", "a,b,c,d,e", "1,2,0,100,0", "1,2,100,-5,0", "1,2,100,100,2",
                "1,2,100,100,0,0", "1,2,99999,100,0", "1.5,2,100,100,0"}) {
            assertTrue(WindowMemory.parse(bad).isEmpty(), String.valueOf(bad));
        }
    }

    @Test
    void aWindowThatIsMostlyOffScreenIsNotRestored() {
        assertTrue(WindowMemory.visible(new Rectangle(100, 100, 1040, 700), ONE_SCREEN));
        assertTrue(WindowMemory.visible(new Rectangle(1500, 300, 1040, 700), ONE_SCREEN), "partly off the edge but usable");
        assertFalse(WindowMemory.visible(new Rectangle(1850, 300, 1040, 700), ONE_SCREEN), "only 70 px left on the screen");
        assertFalse(WindowMemory.visible(new Rectangle(100, 1050, 1040, 700), ONE_SCREEN));
        assertFalse(WindowMemory.visible(new Rectangle(-2000, 0, 1040, 700), ONE_SCREEN));
        // the same window is fine while the second monitor is there, and is dropped when it was unplugged
        Rectangle onSecond = new Rectangle(2100, 100, 1040, 700);
        assertTrue(WindowMemory.visible(onSecond, TWO_SCREENS));
        assertFalse(WindowMemory.visible(onSecond, ONE_SCREEN));
    }

    @Test
    void savedStateIsLoadedOnlyWhenItIsVisible() throws Exception {
        SettingsStore store = new SettingsStore(new Database(dir.resolve("w.db")));
        assertTrue(WindowMemory.load(store, ONE_SCREEN).isEmpty(), "nothing saved yet");

        WindowMemory.Saved onSecond = new WindowMemory.Saved(new Rectangle(2100, 100, 1040, 700), false);
        WindowMemory.save(store, onSecond);
        assertEquals(onSecond, WindowMemory.load(store, TWO_SCREENS).orElseThrow());
        assertTrue(WindowMemory.load(store, ONE_SCREEN).isEmpty());

        store.put(WindowMemory.KEY, "garbage");
        assertTrue(WindowMemory.load(store, TWO_SCREENS).isEmpty());
    }
}
