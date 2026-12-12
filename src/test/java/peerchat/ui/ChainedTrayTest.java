package peerchat.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChainedTrayTest {
    private static final class Fake implements Tray {
        boolean usable;
        int ensures;
        int messages;
        boolean closed;
        String toolTip = "";

        Fake(boolean usable) {
            this.usable = usable;
        }

        @Override
        public boolean available() {
            return usable;
        }

        @Override
        public boolean ensure() {
            ensures++;
            return usable;
        }

        @Override
        public void setToolTip(String text) {
            toolTip = text;
        }

        @Override
        public void showMessage(String title, String body) {
            messages++;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    void theDesktopsOwnTrayComesFirst() {
        Fake primary = new Fake(true);
        Fake fallback = new Fake(true);
        ChainedTray tray = new ChainedTray(primary, fallback);
        assertTrue(tray.ensure());
        tray.showMessage("a", "b");
        assertEquals(1, primary.messages);
        assertEquals(0, fallback.ensures, "the second choice is never even started");
        tray.setToolTip("x");
        assertEquals("x", primary.toolTip);
        assertEquals("x", fallback.toolTip);
        tray.close();
        assertTrue(primary.closed);
        assertTrue(fallback.closed);
    }

    @Test
    void javasTrayIsUsedWhenTheDesktopHasNone() {
        Fake primary = new Fake(false);
        Fake fallback = new Fake(true);
        ChainedTray tray = new ChainedTray(primary, fallback);
        assertTrue(tray.available());
        assertTrue(tray.ensure());
        tray.showMessage("a", "b");
        assertEquals(0, primary.messages);
        assertEquals(1, fallback.messages);
    }

    @Test
    void noTrayAtAllMeansNothingIsAvailable() {
        ChainedTray withFallback = new ChainedTray(new Fake(false), new Fake(false));
        assertFalse(withFallback.available());
        assertFalse(withFallback.ensure());
        ChainedTray alone = new ChainedTray(new Fake(false), null);
        assertFalse(alone.available());
        assertFalse(alone.ensure());
        alone.showMessage("a", "b"); // nothing to show it with: no error
    }
}
