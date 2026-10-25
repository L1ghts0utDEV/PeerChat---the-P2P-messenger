package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.core.AppConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class MainWindowTest {
    @TempDir
    Path dir;

    @Test
    void opensWithoutDevicesAndClosesWithoutEndingTheTest() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        AppRuntime runtime = AppRuntime.start(AppConfig.parse(
                new String[] {"--port", String.valueOf(freePort()), "--data-dir", dir.toString(), "--name", "Test"}));
        try {
            AtomicReference<MainWindow> ref = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                MainWindow window = new MainWindow(runtime);
                window.setExitOnClose(false);
                window.open();
                ref.set(window);
            });
            assertTrue(ref.get().frame().isVisible());
            assertEquals("PeerChat", ref.get().frame().getTitle());
            assertNull(ref.get().frame().getJMenuBar(), "the window frame already shows the name, so no menu bar");
            SwingUtilities.invokeAndWait(() -> ref.get().frame().dispatchEvent(
                    new java.awt.event.WindowEvent(ref.get().frame(), java.awt.event.WindowEvent.WINDOW_CLOSING)));
            assertFalse(ref.get().frame().isDisplayable());
        } finally {
            runtime.close();
        }
    }

    @Test
    void opensWhereItWasClosedLastTime() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        int port = freePort();
        String[] args = {"--port", String.valueOf(port), "--data-dir", dir.toString(), "--name", "Test"};
        java.awt.Rectangle wanted = new java.awt.Rectangle(60, 70, 900, 620);

        AppRuntime first = AppRuntime.start(AppConfig.parse(args));
        try {
            AtomicReference<MainWindow> ref = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                MainWindow window = new MainWindow(first);
                window.setExitOnClose(false);
                window.open();
                window.frame().setBounds(wanted);
                ref.set(window);
            });
            SwingUtilities.invokeAndWait(() -> ref.get().frame().dispatchEvent(
                    new java.awt.event.WindowEvent(ref.get().frame(), java.awt.event.WindowEvent.WINDOW_CLOSING)));
        } finally {
            first.close();
        }

        AppRuntime second = AppRuntime.start(AppConfig.parse(args));
        try {
            AtomicReference<MainWindow> ref = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                MainWindow window = new MainWindow(second);
                window.setExitOnClose(false);
                window.open();
                ref.set(window);
            });
            assertEquals(wanted, ref.get().frame().getBounds());
            SwingUtilities.invokeAndWait(() -> ref.get().frame().dispatchEvent(
                    new java.awt.event.WindowEvent(ref.get().frame(), java.awt.event.WindowEvent.WINDOW_CLOSING)));
        } finally {
            second.close();
        }
    }

    private static int freePort() throws java.io.IOException {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
