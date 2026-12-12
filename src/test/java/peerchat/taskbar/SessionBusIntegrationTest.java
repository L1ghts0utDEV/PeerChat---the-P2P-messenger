package peerchat.taskbar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.core.OsType;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Talks to a real throwaway D-Bus daemon and listens in with dbus-monitor; skipped where those tools are missing. */
class SessionBusIntegrationTest {
    @TempDir
    Path dir;

    private static boolean onPath(String tool) {
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String entry : path.split(java.io.File.pathSeparator)) {
            if (Files.isExecutable(Path.of(entry, tool))) return true;
        }
        return false;
    }

    @Test
    void theBadgeSignalReachesARealBus() throws Exception {
        assumeTrue(OsType.detect() == OsType.LINUX);
        assumeTrue(onPath("dbus-daemon") && onPath("dbus-monitor"));
        Path socket = dir.resolve("bus");
        Process daemon = new ProcessBuilder("dbus-daemon", "--session", "--nofork", "--address=unix:path=" + socket)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Process monitor = null;
        try {
            for (int i = 0; i < 50 && !Files.exists(socket); i++) Thread.sleep(100);
            assumeTrue(Files.exists(socket), "the test bus did not start");
            // the socket file appears a moment before the daemon listens on it
            for (int i = 0; i < 100; i++) {
                try (java.nio.channels.SocketChannel probe = java.nio.channels.SocketChannel.open(java.net.StandardProtocolFamily.UNIX)) {
                    probe.connect(java.net.UnixDomainSocketAddress.of(socket));
                    break;
                } catch (java.io.IOException notYet) {
                    Thread.sleep(50);
                }
            }

            monitor = new ProcessBuilder("dbus-monitor", "--address", "unix:path=" + socket,
                    "type='signal',interface='com.canonical.Unity.LauncherEntry'")
                    .redirectErrorStream(true).start();
            StringBuffer seen = new StringBuffer();
            BufferedReader reader = new BufferedReader(new InputStreamReader(monitor.getInputStream()));
            Thread collector = new Thread(() -> {
                try {
                    for (String line; (line = reader.readLine()) != null; ) seen.append(line).append('\n');
                } catch (java.io.IOException ignored) {
                    // the monitor was stopped
                }
            });
            collector.setDaemon(true);
            collector.start();

            try (SessionBus bus = SessionBus.connect(socket)) {
                int serial = 2;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
                while (System.nanoTime() < deadline
                        && !(seen.toString().contains("int64 7") && seen.toString().contains("boolean true"))) {
                    bus.send(LauncherEntrySignal.update(serial++, "peerchat.desktop", 7));
                    Thread.sleep(200);
                }
                String output = seen.toString();
                assertTrue(output.contains("application://peerchat.desktop"), output);
                assertTrue(output.contains("count-visible"), output);
                assertTrue(output.contains("int64 7"), output);
                assertTrue(output.contains("boolean true"), output);
                assertTrue(bus.isOpen(), "the bus must not drop a well-formed connection");
            }
        } finally {
            if (monitor != null) monitor.destroyForcibly();
            daemon.destroyForcibly();
        }
    }
}
