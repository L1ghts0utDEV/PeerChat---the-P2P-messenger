package peerchat.ui;

import java.awt.AWTException;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * The real tray icon (Java's own {@link SystemTray}). Click or double-click opens the window; the menu has Open and
 * Quit. The icon is added the first time it is needed and removed when PeerChat quits.
 */
final class SystemTrayIcon implements Tray {
    private final Image image;
    private final Runnable onOpen;
    private final Runnable onQuit;
    private TrayIcon icon;
    private String toolTip = "PeerChat";

    SystemTrayIcon(Image image, Runnable onOpen, Runnable onQuit) {
        this.image = image;
        this.onOpen = onOpen;
        this.onQuit = onQuit;
    }

    static boolean supported() {
        try {
            return SystemTray.isSupported();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public boolean available() {
        return supported();
    }

    @Override
    public synchronized boolean ensure() {
        if (icon != null) return true;
        if (!supported()) return false;
        try {
            MenuItem open = new MenuItem("Open PeerChat");
            open.addActionListener(e -> onOpen.run());
            MenuItem quit = new MenuItem("Quit");
            quit.addActionListener(e -> onQuit.run());
            PopupMenu menu = new PopupMenu();
            menu.add(open);
            menu.addSeparator();
            menu.add(quit);

            TrayIcon created = new TrayIcon(image, toolTip, menu);
            created.setImageAutoSize(true);
            created.addActionListener(e -> onOpen.run());
            created.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) onOpen.run();
                }
            });
            SystemTray.getSystemTray().add(created);
            icon = created;
            return true;
        } catch (AWTException | RuntimeException e) {
            return false;
        }
    }

    @Override
    public synchronized void setToolTip(String text) {
        toolTip = text;
        if (icon != null) icon.setToolTip(text);
    }

    @Override
    public synchronized void showMessage(String title, String body) {
        if (icon != null) icon.displayMessage(title, body, TrayIcon.MessageType.NONE);
    }

    @Override
    public synchronized void close() {
        if (icon != null) {
            try {
                SystemTray.getSystemTray().remove(icon);
            } catch (RuntimeException ignored) {
                // nothing to clean up
            }
            icon = null;
        }
    }
}
