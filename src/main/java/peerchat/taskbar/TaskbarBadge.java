package peerchat.taskbar;

import peerchat.core.OsType;

import javax.swing.SwingUtilities;
import java.awt.Taskbar;
import java.awt.Window;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Shows the number of unread messages on the taskbar icon: an overlay on Windows, the dock badge on macOS and the
 * Unity launcher signal on Linux (KDE Plasma and other docks that listen for it). Calls return at once; the work
 * happens on a background thread, and a system that has no way to show a badge simply shows nothing.
 */
public final class TaskbarBadge {
    private static final System.Logger LOG = System.getLogger(TaskbarBadge.class.getName());
    static final String DESKTOP_ID = "peerchat.desktop";

    /** Where the number finally goes. */
    interface Backend {
        void show(int count) throws Exception;

        void close();
    }

    private final Backend backend;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "peerchat-badge");
        thread.setDaemon(true);
        return thread;
    });
    private int last = -1;
    private boolean closed;
    private boolean warned;

    TaskbarBadge(Backend backend) {
        this.backend = backend;
    }

    /** A badge for the window of this program, using what the operating system on this computer offers. */
    public static TaskbarBadge create(Window window) {
        return new TaskbarBadge(backendFor(OsType.detect(), window));
    }

    static Backend backendFor(OsType os, Window window) {
        return switch (os) {
            case LINUX -> new LauncherEntryBackend(DESKTOP_ID);
            case WINDOWS -> new WindowOverlayBackend(window);
            case MACOS -> new DockBadgeBackend();
            default -> new Backend() {
                @Override
                public void show(int count) {
                }

                @Override
                public void close() {
                }
            };
        };
    }

    /** Sets the number on the icon; 0 or less hides it. Asking for the same number again does nothing. */
    public synchronized void update(int count) {
        int shown = Math.max(count, 0);
        if (closed || shown == last) return;
        last = shown;
        worker.execute(() -> show(shown));
    }

    /** Removes the badge and lets go of the connection. Waits a moment so the removal really goes out. */
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }
        worker.execute(() -> {
            show(0);
            backend.close();
        });
        worker.shutdown();
        try {
            worker.awaitTermination(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void show(int count) {
        try {
            backend.show(count);
        } catch (Exception e) {
            warnOnce(e);
        }
    }

    private synchronized void warnOnce(Exception e) {
        if (warned) return;
        warned = true;
        LOG.log(System.Logger.Level.INFO, "The unread badge on the taskbar icon is not available: {0}", e.getMessage());
    }

    // ------------------------------------------------------------------ the three systems

    /** Linux: the Unity launcher signal over a connection that stays open as long as the program runs. */
    private static final class LauncherEntryBackend implements Backend {
        private static final long RETRY_NANOS = TimeUnit.SECONDS.toNanos(60);

        private final String desktopId;
        private SessionBus bus;
        private boolean waiting;
        private long retryAt;
        private int serial = 2;

        LauncherEntryBackend(String desktopId) {
            this.desktopId = desktopId;
        }

        @Override
        public void show(int count) throws IOException {
            if (bus == null || !bus.isOpen()) {
                if (waiting && System.nanoTime() - retryAt < 0) return;
                try {
                    bus = SessionBus.connectToSession();
                    waiting = false;
                } catch (IOException | RuntimeException e) {
                    bus = null;
                    waiting = true;
                    retryAt = System.nanoTime() + RETRY_NANOS;
                    throw new IOException(e.getMessage(), e);
                }
            }
            try {
                bus.send(LauncherEntrySignal.update(serial++, desktopId, count));
            } catch (IOException e) {
                bus.close();
                bus = null;
                throw e;
            }
        }

        @Override
        public void close() {
            if (bus != null) bus.close();
            bus = null;
        }
    }

    /** Windows: a small red circle with the number, drawn over the taskbar icon of the window. */
    private static final class WindowOverlayBackend implements Backend {
        private final Window window;

        WindowOverlayBackend(Window window) {
            this.window = window;
        }

        @Override
        public void show(int count) {
            java.awt.Image image = count > 0 ? BadgeImage.overlay(count) : null;
            SwingUtilities.invokeLater(() -> {
                try {
                    Taskbar taskbar = Taskbar.getTaskbar();
                    if (taskbar.isSupported(Taskbar.Feature.ICON_BADGE_IMAGE_WINDOW)) {
                        taskbar.setWindowIconBadge(window, image);
                    }
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.DEBUG, "No taskbar badge: {0}", e.getMessage());
                }
            });
        }

        @Override
        public void close() {
        }
    }

    /** macOS: the number on the dock icon. */
    private static final class DockBadgeBackend implements Backend {
        @Override
        public void show(int count) {
            String text = count > 0 ? BadgeImage.label(count) : null;
            SwingUtilities.invokeLater(() -> {
                try {
                    Taskbar taskbar = Taskbar.getTaskbar();
                    if (taskbar.isSupported(Taskbar.Feature.ICON_BADGE_NUMBER)) taskbar.setIconBadge(text);
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.DEBUG, "No dock badge: {0}", e.getMessage());
                }
            });
        }

        @Override
        public void close() {
        }
    }
}
