package peerchat.dbus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** A throwaway D-Bus session bus for tests. Empty where dbus-daemon is not installed. */
public final class TestBus implements AutoCloseable {
    private final Process daemon;
    private final Path socket;

    private TestBus(Process daemon, Path socket) {
        this.daemon = daemon;
        this.socket = socket;
    }

    public Path socket() {
        return socket;
    }

    public Connection connect() throws IOException {
        return Connection.connect(socket);
    }

    public static Optional<TestBus> start(Path dir) {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (!os.startsWith("linux")) return Optional.empty();
        Path socket = dir.resolve("bus");
        try {
            Process daemon = new ProcessBuilder("dbus-daemon", "--session", "--nofork", "--address=unix:path=" + socket)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            for (int i = 0; i < 50 && !Files.exists(socket); i++) Thread.sleep(100);
            // the socket file appears a moment before the daemon listens on it, so wait until it accepts a connection
            boolean listening = false;
            for (int i = 0; i < 100 && !listening && Files.exists(socket); i++) {
                try (java.nio.channels.SocketChannel probe = java.nio.channels.SocketChannel.open(java.net.StandardProtocolFamily.UNIX)) {
                    probe.connect(java.net.UnixDomainSocketAddress.of(socket));
                    listening = true;
                } catch (IOException notYet) {
                    Thread.sleep(50);
                }
            }
            if (!listening) {
                daemon.destroyForcibly();
                return Optional.empty();
            }
            return Optional.of(new TestBus(daemon, socket));
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    @Override
    public void close() {
        daemon.destroyForcibly();
    }
}
