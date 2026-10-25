package peerchat.ui;

import java.awt.AWTException;
import java.awt.Image;
import java.awt.SystemTray;
import java.awt.TrayIcon;

/**
 * Notifications through a system tray icon (Windows, macOS and desktops without notify-send). The icon is added the
 * first time something is shown, and removed again when PeerChat quits.
 */
final class TrayNotifier implements Notifier {
    private final Image icon;
    private TrayIcon trayIcon;

    TrayNotifier(Image icon) {
        this.icon = icon;
    }

    static boolean supported() {
        try {
            return SystemTray.isSupported();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public synchronized void show(String title, String body) {
        try {
            if (trayIcon == null) {
                trayIcon = new TrayIcon(icon, "PeerChat");
                trayIcon.setImageAutoSize(true);
                SystemTray.getSystemTray().add(trayIcon);
            }
            trayIcon.displayMessage(title, body, TrayIcon.MessageType.NONE);
        } catch (AWTException | RuntimeException e) {
            trayIcon = null; // try again next time
        }
    }

    @Override
    public String name() {
        return "tray";
    }

    @Override
    public synchronized void close() {
        if (trayIcon != null) {
            try {
                SystemTray.getSystemTray().remove(trayIcon);
            } catch (RuntimeException ignored) {
                // nothing to clean up
            }
            trayIcon = null;
        }
    }
}
