package peerchat.net;

import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeerServerTest {

    static final String ID = "11111111-2222-3333-4444-555555555555";
    private PeerServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = new PeerServer(0, 400);
        CoreHandlers.register(server, new LocalIdentity(ID, "Test Device", OsType.LINUX, "127.0.0.1"));
        server.register("BOOM", (request, remote) -> {
            throw new IllegalStateException("handler bug");
        });
        server.register("PICKY", (request, remote) -> {
            if (request.argCount() < 1) throw new ProtocolException("Needs one argument");
            return Frame.of("OK", request.arg(0));
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.close();
    }

    /** Sends raw bytes, then reads the reply line (null if the server closes without answering). */
    private String raw(byte[] data) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", server.port())) {
            socket.setSoTimeout(3000);
            OutputStream out = socket.getOutputStream();
            out.write(data);
            out.flush();
            return Wire.readLine(new BufferedInputStream(socket.getInputStream()), Protocol.MAX_LINE_BYTES);
        }
    }

    private String raw(String text) throws IOException {
        return raw(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void answersWhoAmIWithHello() throws IOException {
        PeerInfo info = PeerClient.whoAmI("127.0.0.1", server.port(), 1000, 2000);
        assertEquals(ID, info.deviceId());
        assertEquals("Test Device", info.name());
        assertEquals(OsType.LINUX, info.os());
        assertEquals(Protocol.VERSION, info.protocolVersion());
    }

    @Test
    void acceptsWindowsStyleLineEndings() throws IOException {
        assertTrue(raw("WHOAMI\r\n").startsWith("HELLO " + ID));
    }

    @Test
    void unknownCommandGetsError() throws IOException {
        assertEquals("ERROR UNKNOWN_COMMAND NOPE", raw("NOPE\n"));
    }

    @Test
    void garbageGetsBadRequest() throws IOException {
        assertTrue(raw("this is not a command\n").startsWith("ERROR BAD_REQUEST"));
        assertTrue(raw("PICKY %zz\n").startsWith("ERROR BAD_REQUEST"));
    }

    @Test
    void handlerCanRejectARequest() throws IOException {
        assertEquals("OK hi", raw("PICKY hi\n"));
        assertTrue(raw("PICKY\n").startsWith("ERROR BAD_REQUEST"));
    }

    @Test
    void handlerCrashGetsInternalErrorAndServerKeepsWorking() throws IOException {
        assertTrue(raw("BOOM\n").startsWith("ERROR INTERNAL"));
        assertEquals(ID, PeerClient.whoAmI("127.0.0.1", server.port(), 1000, 2000).deviceId());
    }

    @Test
    void tooLongLineIsAnsweredAndNotBuffered() throws IOException {
        byte[] huge = ("WHOAMI " + "A".repeat(70_000) + "\n").getBytes(StandardCharsets.UTF_8);
        String reply = raw(huge);
        assertTrue(reply != null && reply.startsWith("ERROR BAD_REQUEST"), String.valueOf(reply));
    }

    @Test
    void unfinishedLineGetsBadRequest() throws IOException {
        try (Socket socket = new Socket("127.0.0.1", server.port())) {
            socket.setSoTimeout(3000);
            socket.getOutputStream().write("WHOAMI".getBytes(StandardCharsets.UTF_8));
            socket.shutdownOutput();
            String reply = Wire.readLine(new BufferedInputStream(socket.getInputStream()), 1000);
            assertTrue(reply != null && reply.startsWith("ERROR BAD_REQUEST"), String.valueOf(reply));
        }
    }

    @Test
    void silentClientIsDroppedAfterTheTimeout() throws IOException {
        try (Socket socket = new Socket("127.0.0.1", server.port())) {
            socket.setSoTimeout(3000);
            long start = System.nanoTime();
            InputStream in = socket.getInputStream();
            assertEquals(-1, in.read()); // server closes without sending anything
            long millis = (System.nanoTime() - start) / 1_000_000;
            assertTrue(millis < 2500, "took " + millis + " ms");
        }
    }

    @Test
    void clientThatConnectsAndLeavesDoesNotHarmTheServer() throws IOException {
        new Socket("127.0.0.1", server.port()).close();
        assertEquals(ID, PeerClient.whoAmI("127.0.0.1", server.port(), 1000, 2000).deviceId());
    }

    /** The server as a whole copes with many clients at once. (The limit per address is tested further down.) */
    @Test
    void manyClientsAtTheSameTime() throws Exception {
        int clients = 60;
        ConnectionLimiter noPerAddressLimit = new ConnectionLimiter(1000, 100_000, 10_000, System::nanoTime);
        try (PeerServer open = new PeerServer(0, 400, noPerAddressLimit);
             ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            CoreHandlers.register(open, new LocalIdentity(ID, "Test Device", OsType.LINUX, "127.0.0.1"));
            open.start();
            List<Future<PeerInfo>> results = new ArrayList<>();
            for (int i = 0; i < clients; i++) {
                results.add(pool.submit(() -> PeerClient.whoAmI("127.0.0.1", open.port(), 2000, 4000)));
            }
            for (Future<PeerInfo> result : results) {
                assertEquals(ID, result.get().deviceId());
            }
        }
    }

    @Test
    void secondServerOnSamePortFailsWithReadableMessage() {
        try (PeerServer second = new PeerServer(server.port())) {
            IOException e = assertThrows(IOException.class, second::start);
            assertTrue(e.getMessage().contains("port " + server.port()), e.getMessage());
        }
    }

    @Test
    void closingFreesThePortAndStopsAnswering() throws IOException {
        int port = server.port();
        server.close();
        assertThrows(IOException.class, () -> PeerClient.whoAmI("127.0.0.1", port, 500, 500));
        try (PeerServer again = new PeerServer(port)) {
            again.start();
            assertEquals(port, again.port());
        }
    }

    @Test
    void clientFailsCleanlyWhenNobodyListens() throws IOException {
        int port = server.port();
        server.close();
        assertThrows(IOException.class, () -> PeerClient.request("127.0.0.1", port, Frame.of("WHOAMI"), 300, 300));
    }

    // ------------------------------------------------------------------ limits per remote address

    @Test
    void oneAddressCannotHoldAllTheConnections() throws Exception {
        try (PeerServer limited = new PeerServer(0, 3000, new ConnectionLimiter(2, 1000, 10_000, System::nanoTime))) {
            CoreHandlers.register(limited, new LocalIdentity(ID, "Limited", OsType.LINUX, "127.0.0.1"));
            limited.start();
            // two connections that say nothing and stay open
            try (Socket one = new Socket("127.0.0.1", limited.port());
                 Socket two = new Socket("127.0.0.1", limited.port())) {
                assertTrue(one.isConnected() && two.isConnected());
                Thread.sleep(200); // let the server accept both
                try (Socket third = new Socket("127.0.0.1", limited.port())) {
                    third.setSoTimeout(3000);
                    String reply = Wire.readLine(new BufferedInputStream(third.getInputStream()), Protocol.MAX_LINE_BYTES);
                    assertTrue(reply.startsWith("ERROR BUSY"), reply);
                }
            }
            // after they are gone the address may connect again
            Thread.sleep(300);
            try (Socket again = new Socket("127.0.0.1", limited.port())) {
                again.setSoTimeout(3000);
                again.getOutputStream().write("WHOAMI\n".getBytes(StandardCharsets.UTF_8));
                String reply = Wire.readLine(new BufferedInputStream(again.getInputStream()), Protocol.MAX_LINE_BYTES);
                assertTrue(reply.startsWith("HELLO "), reply);
            }
        }
    }

    @Test
    void tooManyNewConnectionsInAShortTimeAreTurnedAway() throws Exception {
        try (PeerServer limited = new PeerServer(0, 3000, new ConnectionLimiter(16, 5, 10_000, System::nanoTime))) {
            CoreHandlers.register(limited, new LocalIdentity(ID, "Limited", OsType.LINUX, "127.0.0.1"));
            limited.start();
            int answered = 0;
            int turnedAway = 0;
            for (int i = 0; i < 8; i++) {
                try (Socket socket = new Socket("127.0.0.1", limited.port())) {
                    socket.setSoTimeout(3000);
                    socket.getOutputStream().write("WHOAMI\n".getBytes(StandardCharsets.UTF_8));
                    String reply = Wire.readLine(new BufferedInputStream(socket.getInputStream()), Protocol.MAX_LINE_BYTES);
                    if (reply.startsWith("HELLO ")) answered++;
                    else if (reply.startsWith("ERROR BUSY")) turnedAway++;
                }
            }
            assertEquals(5, answered);
            assertEquals(3, turnedAway);
        }
    }
}
