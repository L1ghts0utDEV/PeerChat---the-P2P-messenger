package peerchat.core;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AppConfigTest {

    @Test
    void defaults() {
        AppConfig config = AppConfig.parse(new String[] {});
        assertEquals(8888, config.port());
        assertEquals(AppConfig.defaultDataDir().toAbsolutePath().normalize(), config.dataDir());
        assertNull(config.nameOverride());
        assertFalse(config.console());
    }

    @Test
    void consoleFlagSwitchesToTheTextInterface() {
        assertTrue(AppConfig.parse(new String[] {"--console"}).console());
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--console=yes"}));
    }

    @Test
    void readsAllFlagsInBothStyles() {
        AppConfig a = AppConfig.parse(new String[] {"--port", "8889", "--data-dir", "/tmp/hh-a", "--name", "Test A"});
        assertEquals(8889, a.port());
        assertEquals(Path.of("/tmp/hh-a"), a.dataDir());
        assertEquals("Test A", a.nameOverride());

        AppConfig b = AppConfig.parse(new String[] {"--port=9000", "--data-dir=/tmp/hh-b", "--name=B"});
        assertEquals(9000, b.port());
        assertEquals(Path.of("/tmp/hh-b"), b.dataDir());
        assertEquals("B", b.nameOverride());
    }

    @Test
    void expandsTildeInDataDir() {
        AppConfig config = AppConfig.parse(new String[] {"--data-dir", "~/.peerchat-b"});
        assertEquals(Path.of(System.getProperty("user.home"), ".peerchat-b").toAbsolutePath().normalize(), config.dataDir());
    }

    @Test
    void derivesFilePaths() {
        AppConfig config = AppConfig.parse(new String[] {"--data-dir", "/tmp/hh"});
        assertEquals(Path.of("/tmp/hh/PeerChat.db"), config.databaseFile());
        assertEquals(Path.of("/tmp/hh/identity"), config.identityFile());
    }

    @Test
    void rejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--port", "abc"}));
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--port", "0"}));
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--port", "70000"}));
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--port"}));
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--nope"}));
    }
}
