package peerchat.dbus;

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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * A connection to the D-Bus session bus (Linux). It can call methods, wait for answers, send and receive signals and
 * offer objects that other programs call. That is enough for the tray icon. Incoming calls and signals are handled on
 * one separate thread, so a handler may itself call the bus.
 */
public final class Connection implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(Connection.class.getName());
    private static final int MAX_FRAME = 1 << 20;
    private static final String BUS = "org.freedesktop.DBus";

    /** Answers a method call. Throw a {@link DBusException} to send a D-Bus error back. */
    @FunctionalInterface
    public interface Handler {
        Reply handle(Message call) throws Exception;
    }

    /** The values a method returns, with their signature (empty for a method that returns nothing). */
    public record Reply(String signature, List<Object> values) {
        public static final Reply EMPTY = new Reply("", List.of());

        public static Reply of(String signature, Object... values) {
            return new Reply(signature, List.of(values));
        }
    }

    private final SocketChannel channel;
    private final OutputStream out;
    private final AtomicLong serials = new AtomicLong(1);
    private final Map<Long, CompletableFuture<Message>> pending = new ConcurrentHashMap<>();
    private final Map<String, Handler> objects = new ConcurrentHashMap<>();
    private final List<Consumer<Message>> signalListeners = new CopyOnWriteArrayList<>();
    private final ExecutorService incoming = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "peerchat-dbus-calls");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean open = true;
    private volatile String uniqueName = "";

    private Connection(SocketChannel channel) {
        this.channel = channel;
        this.out = Channels.newOutputStream(channel);
    }

    // ------------------------------------------------------------------ connecting

    /** True if a session bus socket can be found in the environment. */
    public static boolean sessionBusPresent() {
        return socketPath(System.getenv("DBUS_SESSION_BUS_ADDRESS"), System.getenv("XDG_RUNTIME_DIR")) != null;
    }

    public static Connection connectToSession() throws IOException {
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

    public static Connection connect(Path socket) throws IOException {
        SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        Connection connection = null;
        try {
            channel.connect(UnixDomainSocketAddress.of(socket));
            authenticate(channel);
            connection = new Connection(channel);
            connection.startReader();
            Message hello = connection.call(Message.methodCall(BUS, "/org/freedesktop/DBus", BUS, "Hello", "", List.of()), 3000);
            connection.uniqueName = (String) hello.args().get(0);
            return connection;
        } catch (IOException | RuntimeException e) {
            if (connection != null) connection.close();
            else {
                try {
                    channel.close();
                } catch (IOException ignored) {
                    // the original problem is the interesting one
                }
            }
            throw e;
        }
    }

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

    // ------------------------------------------------------------------ using it

    public boolean isOpen() {
        return open && channel.isOpen();
    }

    /** The name the bus gave this connection (such as ":1.42"). */
    public String uniqueName() {
        return uniqueName;
    }

    /** Offers an object at {@code path}; every call to it goes to the handler. */
    public void export(String path, Handler handler) {
        objects.put(path, handler);
    }

    /** Listens to signals. Remember to ask for them with {@link #addMatch}. */
    public void onSignal(Consumer<Message> listener) {
        signalListeners.add(listener);
    }

    /** Sends a method call and waits for the answer; an error answer becomes a {@link DBusException}. */
    public Message call(Message message, long timeoutMillis) throws IOException {
        long serial = serials.getAndIncrement();
        CompletableFuture<Message> future = new CompletableFuture<>();
        pending.put(serial, future);
        try {
            if (!isOpen()) throw new IOException("the bus connection is closed");
            send(message.encode(serial));
            Message reply = future.get(timeoutMillis, TimeUnit.MILLISECONDS);
            if (reply.type() == Message.ERROR) {
                throw new DBusException(reply.errorName(), reply.args().isEmpty() ? "" : String.valueOf(reply.args().get(0)));
            }
            return reply;
        } catch (TimeoutException e) {
            throw new IOException("the bus did not answer in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while waiting for the bus");
        } catch (ExecutionException e) {
            throw new IOException("the bus connection ended: " + e.getCause().getMessage());
        } finally {
            pending.remove(serial);
        }
    }

    /** Sends a signal to whoever listens. */
    public void emit(String path, String iface, String member, String signature, List<Object> args) throws IOException {
        send(Message.signal(path, iface, member, signature, args).encode(serials.getAndIncrement()));
    }

    /** Asks for a well-known name. Returns true if this connection now owns it (nobody else had it). */
    public boolean requestName(String name) throws IOException {
        Message reply = call(Message.methodCall(BUS, "/org/freedesktop/DBus", BUS, "RequestName", "su",
                List.of(name, 4L)), 3000); // 4 = do not queue
        return ((Long) reply.args().get(0)) == 1L;
    }

    public boolean nameHasOwner(String name) throws IOException {
        Message reply = call(Message.methodCall(BUS, "/org/freedesktop/DBus", BUS, "NameHasOwner", "s",
                List.of(name)), 3000);
        return (Boolean) reply.args().get(0);
    }

    public void addMatch(String rule) throws IOException {
        call(Message.methodCall(BUS, "/org/freedesktop/DBus", BUS, "AddMatch", "s", List.of(rule)), 3000);
    }

    private synchronized void send(byte[] message) throws IOException {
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
        incoming.shutdownNow();
        failPending(new IOException("the bus connection was closed"));
    }

    private void failPending(IOException reason) {
        for (CompletableFuture<Message> future : pending.values()) future.completeExceptionally(reason);
    }

    // ------------------------------------------------------------------ receiving

    private void startReader() {
        Thread reader = new Thread(() -> {
            try {
                while (true) {
                    byte[] frame = readFrame(channel);
                    Message message;
                    try {
                        message = Message.decode(frame);
                    } catch (RuntimeException e) {
                        LOG.log(System.Logger.Level.DEBUG, "Ignoring a malformed bus message: {0}", e.getMessage());
                        continue;
                    }
                    dispatch(message);
                }
            } catch (IOException e) {
                if (open) LOG.log(System.Logger.Level.DEBUG, "Session bus connection ended: {0}", e.getMessage());
            } finally {
                open = false;
                failPending(new IOException("the bus connection ended"));
            }
        }, "peerchat-dbus-reader");
        reader.setDaemon(true);
        reader.start();
    }

    private void dispatch(Message message) {
        switch (message.type()) {
            case Message.METHOD_RETURN, Message.ERROR -> {
                CompletableFuture<Message> future = pending.get(message.replySerial());
                if (future != null) future.complete(message);
            }
            case Message.SIGNAL -> {
                for (Consumer<Message> listener : signalListeners) execute(() -> listener.accept(message));
            }
            case Message.METHOD_CALL -> execute(() -> handleCall(message));
            default -> { }
        }
    }

    private void execute(Runnable task) {
        try {
            incoming.execute(task);
        } catch (RuntimeException e) {
            // closing: the executor refuses new work
        }
    }

    private void handleCall(Message call) {
        try {
            Handler handler = objects.get(call.path());
            if (handler == null) throw new DBusException("org.freedesktop.DBus.Error.UnknownObject", "No such object " + call.path());
            Reply reply = handler.handle(call);
            if (call.expectsReply()) {
                send(Message.reply(call, reply.signature(), reply.values()).encode(serials.getAndIncrement()));
            }
        } catch (DBusException e) {
            sendError(call, e.name(), e.getMessage());
        } catch (Exception e) {
            LOG.log(System.Logger.Level.DEBUG, "A bus call failed: {0}", e.toString());
            sendError(call, "org.freedesktop.DBus.Error.Failed", e.toString());
        }
    }

    private void sendError(Message call, String name, String text) {
        if (!call.expectsReply()) return;
        try {
            send(Message.error(call, name, text).encode(serials.getAndIncrement()));
        } catch (IOException e) {
            // the other side is gone
        }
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
