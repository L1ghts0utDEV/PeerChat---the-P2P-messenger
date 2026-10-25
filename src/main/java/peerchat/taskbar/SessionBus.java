package peerchat.taskbar;

import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;

/**
 * A small, long-lived connection to the D-Bus session bus (Linux). It stays open on purpose: KDE removes a badge
 * again when the connection that set it goes away, so a badge sent from a short-lived tool would vanish at once.
 * The program only ever sends; everything the bus sends back is read and thrown away.
 */
final class SessionBus implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(SessionBus.class.getName());
    private static final int MAX_FRAME = 1 << 20;

    private final SocketChannel channel;
    private final OutputStream out;
    private volatile boolean open = true;

    private SessionBus(SocketChannel channel) {
        this.channel = channel;
        this.out = Channels.newOutputStream(channel);
    }

    static SessionBus connectToSession() throws IOException {
        Path socket = socketPath(System.getenv("DBUS_SESSION_BUS_ADDRESS"), System.getenv("XDG_RUNTIME_DIR"));
        if (socket == null) throw new IOException("no session bus found");
        return connect(socket);
    }

    /** Finds the socket file in an address such as {@code unix:path=/run/user/1000/bus,guid=...}. */
    static Path socketPath(String address, String runtimeDir) {
        if (address != null) {
            for (String candidate : address.split(";")) {
                if (!candidate.startsWith("unix:")) continue;
                for (String option : candidate.substring(5).split(",")) {
                    if (option.startsWith("path=")) return Path.of(option.substring(5));
                }
            }
        }
        if (runtimeDir != null && !runtimeDir.isBlank()) {
            Path fallback = Path.of(runtimeDir, "bus");
            if (Files.exists(fallback)) return fallback;
        }
        return null;
    }

    static SessionBus connect(Path socket) throws IOException {
        SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            channel.connect(UnixDomainSocketAddress.of(socket));
            authenticate(channel);
            SessionBus bus = new SessionBus(channel);
            bus.hello();
            bus.startReader();
            return bus;
        } catch (IOException | RuntimeException e) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // the original problem is the interesting one
            }
            throw e;
        }
    }

    boolean isOpen() {
        return open && channel.isOpen();
    }

    synchronized void send(byte[] message) throws IOException {
        try {
            out.write(message);
        } catch (IOException e) {
            open = false;
            throw e;
        }
    }

    @Override
    public void close() {
        open = false;
        try {
            channel.close();
        } catch (IOException ignored) {
            // closing is best effort
        }
    }

    // ------------------------------------------------------------------ connecting

    private static void authenticate(SocketChannel channel) throws IOException {
        Object uid = Files.getAttribute(Path.of("/proc/self"), "unix:uid");
        String hex = HexFormat.of().formatHex(uid.toString().getBytes(StandardCharsets.US_ASCII));
        write(channel, "\0AUTH EXTERNAL " + hex + "\r\n");
        String reply = readLine(channel);
        if (!reply.startsWith("OK")) throw new IOException("the bus did not accept the login: " + reply);
        write(channel, "BEGIN\r\n");
    }

    private static void write(SocketChannel channel, String text) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(text.getBytes(StandardCharsets.ISO_8859_1));
        while (buffer.hasRemaining()) channel.write(buffer);
    }

    private static String readLine(SocketChannel channel) throws IOException {
        StringBuilder line = new StringBuilder();
        ByteBuffer one = ByteBuffer.allocate(1);
        while (line.length() < 512) {
            one.clear();
            if (channel.read(one) < 0) throw new EOFException("the bus closed the connection");
            char c = (char) (one.get(0) & 0xFF);
            if (c == '\n') return line.toString().strip();
            line.append(c);
        }
        throw new IOException("the bus sent a login reply that is too long");
    }

    private void hello() throws IOException {
        send(LauncherEntrySignal.hello(1));
        while (true) {
            byte[] frame = readFrame(channel);
            if (frame[1] == 2) return;
            if (frame[1] == 3) throw new IOException("the bus refused the greeting");
        }
    }

    private void startReader() {
        Thread reader = new Thread(() -> {
            try {
                while (true) readFrame(channel);
            } catch (IOException e) {
                if (open) LOG.log(System.Logger.Level.DEBUG, "Session bus connection ended: {0}", e.getMessage());
            } finally {
                open = false;
            }
        }, "peerchat-badge-bus");
        reader.setDaemon(true);
        reader.start();
    }

    /** Reads one whole message from the bus. */
    static byte[] readFrame(ReadableByteChannel in) throws IOException {
        ByteBuffer head = ByteBuffer.allocate(16);
        readFully(in, head);
        head.flip();
        head.order(head.get(0) == 'B' ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        long bodyLength = head.getInt(4) & 0xFFFFFFFFL;
        long fieldsLength = head.getInt(12) & 0xFFFFFFFFL;
        long total = ((16 + fieldsLength + 7) & ~7L) + bodyLength;
        if (total > MAX_FRAME) throw new IOException("the bus sent a message that is too large");
        ByteBuffer all = ByteBuffer.allocate((int) total);
        all.put(head);
        readFully(in, all);
        return all.array();
    }

    private static void readFully(ReadableByteChannel in, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            if (in.read(buffer) < 0) throw new EOFException("the bus closed the connection");
        }
    }
}
