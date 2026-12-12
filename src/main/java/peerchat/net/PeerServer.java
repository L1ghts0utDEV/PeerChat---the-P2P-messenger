package peerchat.net;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Listens for other PeerChat devices. Every connection carries one request line and gets one reply line.
 * Commands are added with register(); this class only deals with sockets, limits and errors.
 */
public final class PeerServer implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger("peerchat.server");
    private static final int MAX_CONNECTIONS = 64;
    private static final int DRAIN_LIMIT_BYTES = 64 * 1024;
    private static final int DRAIN_TIMEOUT_MS = 500;

    private final int requestedPort;
    private final int readTimeoutMs;
    private final Map<String, RequestHandler> handlers = new ConcurrentHashMap<>();
    private final Semaphore freeSlots = new Semaphore(MAX_CONNECTIONS);
    private final ConnectionLimiter limiter;

    private volatile ServerSocket serverSocket;
    private ExecutorService workers;
    private Thread acceptThread;

    /** @param port TCP port to listen on, or 0 to let the system pick a free one (used by tests) */
    public PeerServer(int port) {
        this(port, Protocol.READ_TIMEOUT_MS);
    }

    public PeerServer(int port, int readTimeoutMs) {
        this(port, readTimeoutMs, new ConnectionLimiter());
    }

    /** @param limiter limits per remote address; replaced in tests to try the limits with a few connections */
    public PeerServer(int port, int readTimeoutMs, ConnectionLimiter limiter) {
        this.requestedPort = port;
        this.readTimeoutMs = readTimeoutMs;
        this.limiter = limiter;
    }

    public void register(String command, RequestHandler handler) {
        handlers.put(command, handler);
    }

    /** Starts listening. Throws IOException with a readable message if the port cannot be used. */
    public synchronized void start() throws IOException {
        if (serverSocket != null) throw new IllegalStateException("Already started");
        ServerSocket socket = new ServerSocket();
        try {
            socket.bind(new InetSocketAddress(requestedPort));
        } catch (IOException e) {
            socket.close();
            throw new IOException("Cannot listen on port " + requestedPort + ": " + e.getMessage()
                    + " (is another PeerChat already running on this port?)", e);
        }
        serverSocket = socket;
        workers = Executors.newVirtualThreadPerTaskExecutor();
        acceptThread = new Thread(this::acceptLoop, "peerchat-accept");
        acceptThread.start();
        LOG.log(System.Logger.Level.DEBUG, "Listening on port " + socket.getLocalPort());
    }

    /** The port actually in use (useful when 0 was requested). */
    public int port() {
        ServerSocket socket = serverSocket;
        if (socket == null) throw new IllegalStateException("Not started");
        return socket.getLocalPort();
    }

    private void acceptLoop() {
        ServerSocket socket = serverSocket;
        while (!socket.isClosed()) {
            try {
                Socket client = socket.accept();
                String address = client.getInetAddress().getHostAddress();
                if (!limiter.tryEnter(address)) {
                    rejectBusy(client);
                    continue;
                }
                if (!freeSlots.tryAcquire()) {
                    limiter.leave(address);
                    rejectBusy(client);
                    continue;
                }
                workers.execute(() -> {
                    try {
                        serve(client);
                    } finally {
                        freeSlots.release();
                        limiter.leave(address);
                    }
                });
            } catch (IOException e) {
                if (socket.isClosed()) return;
                LOG.log(System.Logger.Level.WARNING, "Accept failed: {0}", e.getMessage());
                try {
                    Thread.sleep(100); // avoid a busy loop if the error repeats
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
    }

    private void rejectBusy(Socket client) {
        try (client) {
            client.setSoTimeout(1000);
            Wire.writeLine(client.getOutputStream(), Frame.error(Protocol.ERR_BUSY, "Too many connections").format());
        } catch (IOException ignored) {
            // the client is gone, nothing to do
        }
    }

    private void serve(Socket client) {
        try (client) {
            client.setSoTimeout(readTimeoutMs);
            client.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(client.getInputStream());
            OutputStream out = client.getOutputStream();

            Frame reply = respond(in, client.getInetAddress());
            if (reply != null) {
                Wire.writeLine(out, reply.format());
                // Tell the client we are done, then read away whatever it still sends. Closing with unread
                // data would make the system reset the connection and the client could lose our reply.
                client.shutdownOutput();
                drain(client, in);
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.DEBUG, "Connection failed: {0}", e.getMessage());
        }
    }

    /** Reads and answers one request. Returns null if there is nothing to answer (silent or broken client). */
    private Frame respond(InputStream in, InetAddress remote) {
        String line;
        try {
            line = Wire.readLine(in, Protocol.MAX_LINE_BYTES);
        } catch (ProtocolException e) {
            return Frame.error(Protocol.ERR_BAD_REQUEST, e.getMessage());
        } catch (IOException e) {
            return null; // timeout or reset
        }
        if (line == null) return null; // connected and left without sending anything

        Frame request;
        try {
            request = Frame.parse(line);
        } catch (ProtocolException e) {
            return Frame.error(Protocol.ERR_BAD_REQUEST, e.getMessage());
        }

        RequestHandler handler = handlers.get(request.command());
        if (handler == null) {
            return Frame.error(Protocol.ERR_UNKNOWN_COMMAND, request.command());
        }
        try {
            return handler.handle(request, remote);
        } catch (ProtocolException e) {
            return Frame.error(Protocol.ERR_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            LOG.log(System.Logger.Level.ERROR, "Handler for " + request.command() + " failed", e);
            return Frame.error(Protocol.ERR_INTERNAL, "Internal error");
        }
    }

    private void drain(Socket client, InputStream in) {
        try {
            client.setSoTimeout(DRAIN_TIMEOUT_MS);
            byte[] sink = new byte[4096];
            int total = 0;
            int read;
            while (total < DRAIN_LIMIT_BYTES && (read = in.read(sink)) != -1) {
                total += read;
            }
        } catch (IOException ignored) {
            // timeout or reset: we are closing anyway
        }
    }

    @Override
    public synchronized void close() {
        ServerSocket socket = serverSocket;
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
            // nothing useful to do
        }
        workers.shutdownNow();
        try {
            acceptThread.join(1000);
            // a request that is just being answered may still touch the database: wait for it, so that nothing runs
            // any more once close() has returned
            workers.awaitTermination(1000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
