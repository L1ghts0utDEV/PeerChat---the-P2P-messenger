package peerchat.ui;

import javax.swing.SwingUtilities;
import java.awt.Image;
import java.util.Locale;

/** Picks the tray icon that suits this system. */
final class Trays {
    private Trays() {}

    /** Null if this system has no way to show a tray icon. */
    static Tray create(Image image, Runnable onOpen, Runnable onQuit) {
        if (image == null) return null;
        Tray java = SystemTrayIcon.supported() ? new SystemTrayIcon(image, onOpen, onQuit) : null;
        boolean linux = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("linux");
        if (linux && StatusNotifierTray.possible()) {
            return new ChainedTray(new StatusNotifierTray(image, onOpen, onQuit), java);
        }
        return java;
    }
}
