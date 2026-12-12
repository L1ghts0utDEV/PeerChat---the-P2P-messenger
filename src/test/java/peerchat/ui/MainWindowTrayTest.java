package peerchat.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.app.AppRuntime;
import peerchat.core.AppConfig;
import peerchat.core.Settings;
import peerchat.presence.PresenceService;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowEvent;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class MainWindowTrayTest {
    @TempDir
    Path dir;

    private static final class FakeTray implements Tray {
        boolean usable = true;
        int ensures;
        String toolTip = "";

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
        public void showMessage(String title, String body) {}

        @Override
        public void close() {}
    }

    private AppRuntime start() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        return AppRuntime.start(AppConfig.parse(new String[] {"--port", String.valueOf(port),
                "--data-dir", dir.toString(), "--name", "Test"}));
    }

    private static MainWindow build(AppRuntime runtime, FakeTray tray) throws Exception {
        AtomicReference<MainWindow> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            MainWindow window = new MainWindow(runtime);
            window.setExitOnClose(false);
            window.useTrayForTests(tray);
            ref.set(window);
        });
        return ref.get();
    }

    private static void closeButton(MainWindow window) throws Exception {
        SwingUtilities.invokeAndWait(() -> window.frame().dispatchEvent(
                new WindowEvent(window.frame(), WindowEvent.WINDOW_CLOSING)));
    }

    private static void flush() throws Exception {
        SwingUtilities.invokeAndWait(() -> {});
    }

    @Test
    void closingHidesTheWindowInTheTrayAndShowBringsItBack() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        AppRuntime runtime = start();
        try {
            FakeTray tray = new FakeTray();
            MainWindow window = build(runtime, tray);
            SwingUtilities.invokeAndWait(window::open);
            assertTrue(window.frame().isVisible());

            runtime.presence().setWindowActive(false); // as if it had been minimized
            assertEquals(PresenceService.OFFLINE, runtime.presence().ownState());

            closeButton(window);
            assertFalse(window.frame().isVisible());
            assertTrue(window.frame().isDisplayable(), "hidden, not destroyed");
            assertTrue(window.isHiddenInTray());
            assertEquals(PresenceService.ONLINE, runtime.presence().ownState(), "reachable in the tray counts as online");
            assertTrue(tray.ensures > 0);
            assertEquals("PeerChat", tray.toolTip);

            window.showWindow();
            flush();
            assertTrue(window.frame().isVisible());
            assertFalse(window.isHiddenInTray());

            // with "keep running" turned off, the close button quits (here: the window is closed for good)
            new Settings(100, false).save(dir);
            closeButton(window);
            assertFalse(window.frame().isDisplayable());
        } finally {
            runtime.close();
        }
    }

    @Test
    void withoutAUsableTrayClosingQuitsAsBefore() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        AppRuntime runtime = start();
        try {
            FakeTray tray = new FakeTray();
            tray.usable = false;
            MainWindow window = build(runtime, tray);
            SwingUtilities.invokeAndWait(window::open);
            closeButton(window);
            assertFalse(window.frame().isDisplayable());
            assertFalse(window.isHiddenInTray());
        } finally {
            runtime.close();
        }
    }

    @Test
    void aHiddenStartWaitsInTheTrayWithoutShowingTheWindow() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        AppRuntime runtime = start();
        try {
            MainWindow window = build(runtime, new FakeTray());
            SwingUtilities.invokeAndWait(window::openHidden);
            assertFalse(window.frame().isVisible());
            assertTrue(window.isHiddenInTray());
            assertEquals(PresenceService.ONLINE, runtime.presence().ownState());

            window.showWindow();
            flush();
            assertTrue(window.frame().isVisible());
            SwingUtilities.invokeAndWait(() -> window.frame().dispose());
        } finally {
            runtime.close();
        }
    }

    @Test
    void aHiddenStartShowsTheWindowWhenThereIsNoTray() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        AppRuntime runtime = start();
        try {
            FakeTray tray = new FakeTray();
            tray.usable = false;
            MainWindow window = build(runtime, tray);
            SwingUtilities.invokeAndWait(window::openHidden);
            assertTrue(window.frame().isVisible(), "an invisible program nobody can reach would be worse");
            assertFalse(window.isHiddenInTray());
            SwingUtilities.invokeAndWait(() -> window.frame().dispose());
        } finally {
            runtime.close();
        }
    }
}
