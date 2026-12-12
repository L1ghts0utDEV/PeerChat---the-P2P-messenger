package peerchat.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsBackgroundTest {
    @TempDir
    Path dir;

    @Test
    void keepingRunningIsOnByDefault() {
        assertTrue(Settings.defaults().runInBackground());
        assertTrue(new Settings(130).runInBackground());
        assertTrue(Settings.load(dir).runInBackground());
    }

    @Test
    void bothSettingsAreSavedAndKeptApart() throws Exception {
        new Settings(140, false).save(dir);
        Settings loaded = Settings.load(dir);
        assertEquals(140, loaded.uiScalePercent());
        assertFalse(loaded.runInBackground());

        loaded.withUiScalePercent(90).save(dir);
        assertFalse(Settings.load(dir).runInBackground(), "changing the size keeps the other choice");
        assertEquals(90, Settings.load(dir).uiScalePercent());

        Settings.load(dir).withRunInBackground(true).save(dir);
        assertTrue(Settings.load(dir).runInBackground());
        assertEquals(90, Settings.load(dir).uiScalePercent());
    }

    @Test
    void aDamagedValueOnlyAffectsItself() throws Exception {
        Files.writeString(dir.resolve(Settings.FILE_NAME), "uiScalePercent=big\nrunInBackground=false\n");
        assertEquals(100, Settings.load(dir).uiScalePercent());
        assertFalse(Settings.load(dir).runInBackground());

        Files.writeString(dir.resolve(Settings.FILE_NAME), "uiScalePercent=120\nrunInBackground=maybe\n");
        assertEquals(120, Settings.load(dir).uiScalePercent());
        assertTrue(Settings.load(dir).runInBackground());
    }

    @Test
    void anOldSettingsFileWithoutTheNewKeyStillWorks() throws Exception {
        Files.writeString(dir.resolve(Settings.FILE_NAME), "uiScalePercent=150\n");
        assertEquals(150, Settings.load(dir).uiScalePercent());
        assertTrue(Settings.load(dir).runInBackground());
    }
}
