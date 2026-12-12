package peerchat.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppConfigHiddenTest {
    @Test
    void hiddenIsOffUnlessAsked() {
        assertFalse(AppConfig.parse(new String[0]).hidden());
        assertTrue(AppConfig.parse(new String[] {"--hidden"}).hidden());
        assertTrue(AppConfig.parse(new String[] {"--port", "8889", "--hidden", "--name", "X"}).hidden());
    }

    @Test
    void hiddenTakesNoValueAndIsInTheUsageText() {
        assertThrows(IllegalArgumentException.class, () -> AppConfig.parse(new String[] {"--hidden=yes"}));
        assertTrue(AppConfig.USAGE.contains("--hidden"));
    }
}
