package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.core.AppConfig;
import peerchat.core.OsType;
import peerchat.net.PeerInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Window tests: they are skipped on a machine without a screen (for example a build server). */
class AddDeviceDialogTest {
    @TempDir
    Path dir;
    private AppRuntime runtime;
    private final java.util.concurrent.atomic.AtomicBoolean scanStarted = new java.util.concurrent.atomic.AtomicBoolean();

    @BeforeEach
    void setUp() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
        runtime = AppRuntime.start(AppConfig.parse(new String[] {"--port", String.valueOf(freePort()), "--data-dir", dir.toString(), "--name", "Test"}));
    }

    @AfterEach
    void tearDown() {
        if (runtime != null) runtime.close();
    }

    private static PeerInfo info(String id, String name, String host) {
        return new PeerInfo(id, name, OsType.LINUX, host, 1);
    }

    private AddDeviceDialog open(java.util.function.Function<java.util.function.Consumer<PeerInfo>, List<PeerInfo>> scanner) throws Exception {
        AtomicReference<AddDeviceDialog> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            ref.set(new AddDeviceDialog(null, runtime, receiver -> {
                scanStarted.set(true);
                return scanner.apply(receiver);
            }, id -> { }));
            SwingUtilities.invokeLater(ref.get()::open);
        });
        return ref.get();
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) throws Exception {
        long end = System.currentTimeMillis() + 5000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) Thread.sleep(20);
        assertTrue(condition.getAsBoolean(), "condition was not met in time");
    }

    @Test
    void listsWhatTheScanFindsAndSaysSo() throws Exception {
        AddDeviceDialog dialog = open(found -> {
            found.accept(info("b", "Beta", "192.168.1.20"));
            return List.of(info("b", "Beta", "192.168.1.20"), info("a", "Alpha", "192.168.1.10"));
        });
        try {
            waitUntil(() -> scanStarted.get() && !dialog.isScanning());
            assertEquals(2, dialog.foundCount(), "a device reported twice is listed once");
            assertEquals("Found 2 devices.", dialog.statusText());
        } finally {
            SwingUtilities.invokeAndWait(dialog::close);
        }
    }

    @Test
    void saysSoWhenNothingIsFound() throws Exception {
        AddDeviceDialog dialog = open(found -> List.of());
        try {
            waitUntil(() -> scanStarted.get() && !dialog.isScanning());
            assertEquals(0, dialog.foundCount());
            assertTrue(dialog.statusText().startsWith("No "), dialog.statusText());
        } finally {
            SwingUtilities.invokeAndWait(dialog::close);
        }
    }

    @Test
    void aFailingScanDoesNotLeaveTheDialogStuck() throws Exception {
        AddDeviceDialog dialog = open(found -> {
            throw new IllegalStateException("boom");
        });
        try {
            waitUntil(() -> scanStarted.get() && !dialog.isScanning());
            assertTrue(dialog.statusText().contains("failed"), dialog.statusText());
        } finally {
            SwingUtilities.invokeAndWait(dialog::close);
        }
    }

    private static int freePort() throws java.io.IOException {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
