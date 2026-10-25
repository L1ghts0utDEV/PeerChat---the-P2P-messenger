package peerchat.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SettingsTest {
    @TempDir
    Path dir;

    @Test
    void missingFileGivesDefaults() {
        assertEquals(Settings.defaults(), Settings.load(dir));
        assertEquals(100, Settings.defaults().uiScalePercent());
        assertEquals(1.0, Settings.defaults().uiScale());
    }

    @Test
    void whatIsSavedIsLoadedAgain() throws Exception {
        new Settings(130).save(dir);
        assertEquals(130, Settings.load(dir).uiScalePercent());
        assertEquals(1.3, Settings.load(dir).uiScale(), 1e-9);
    }

    @Test
    void savingTwiceReplacesTheOldValueAndLeavesNoTempFiles() throws Exception {
        new Settings(150).save(dir);
        new Settings(90).save(dir);
        assertEquals(90, Settings.load(dir).uiScalePercent());
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "only settings.properties should be there");
        }
    }

    @Test
    void valuesOutsideTheRangeAreCutToIt() {
        assertEquals(Settings.MIN_PERCENT, new Settings(5).uiScalePercent());
        assertEquals(Settings.MAX_PERCENT, new Settings(900).uiScalePercent());
        assertEquals(Settings.MAX_PERCENT, new Settings(-1).withUiScalePercent(5000).uiScalePercent());
    }

    @Test
    void aDamagedFileGivesDefaultsInsteadOfAnError() throws Exception {
        Files.writeString(dir.resolve(Settings.FILE_NAME), "uiScalePercent=big\n");
        assertEquals(Settings.defaults(), Settings.load(dir));
        Files.writeString(dir.resolve(Settings.FILE_NAME), "\\uZZZZ garbage");
        assertEquals(Settings.defaults(), Settings.load(dir));
        Files.writeString(dir.resolve(Settings.FILE_NAME), "something=else\n");
        assertEquals(Settings.defaults(), Settings.load(dir));
    }

    @Test
    void savingCreatesTheFolderIfNeeded() throws Exception {
        Path nested = dir.resolve("a").resolve("b");
        new Settings(120).save(nested);
        assertFalse(!Files.exists(nested.resolve(Settings.FILE_NAME)));
        assertEquals(120, Settings.load(nested).uiScalePercent());
    }
}
