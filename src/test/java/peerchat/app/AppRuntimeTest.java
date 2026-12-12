package peerchat.app;

import peerchat.core.AppConfig;
import peerchat.db.StoredMessage;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.chat.MessageListener;
import peerchat.pairing.PairRequest;
import peerchat.pairing.PairResult;
import peerchat.pairing.PairingAttempt;
import peerchat.pairing.PairingListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppRuntimeTest {
    @TempDir
    Path dir;
    private final List<AppRuntime> started = new ArrayList<>();

    @AfterEach
    void tearDown() {
        started.forEach(AppRuntime::close);
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private AppRuntime start(String name) throws Exception {
        AppRuntime runtime = AppRuntime.start(AppConfig.parse(new String[] {
                "--port", String.valueOf(freePort()), "--data-dir", dir.resolve(name).toString(), "--name", name}));
        started.add(runtime);
        return runtime;
    }

    @Test
    void startsOnTheRequestedPortAndAnswersWhoAmI() throws Exception {
        AppRuntime runtime = start("Alpha");
        PeerInfo info = PeerClient.whoAmI("127.0.0.1", runtime.port());
        assertEquals(runtime.me().deviceId(), info.deviceId());
        assertEquals("Alpha", info.name());
        assertEquals(0, runtime.interruptedMessages());
    }

    @Test
    void theSecondRuntimeOnTheSamePortFailsInsteadOfHanging() throws Exception {
        AppRuntime first = start("Alpha");
        AppConfig same = AppConfig.parse(new String[] {
                "--port", String.valueOf(first.port()), "--data-dir", dir.resolve("other").toString(), "--name", "Beta"});
        assertThrows(IOException.class, () -> AppRuntime.start(same));
    }

    @Test
    void eventsFromTheNetworkReachTheListeners() throws Exception {
        AppRuntime a = start("Alpha");
        AppRuntime b = start("Beta");
        BlockingQueue<PairRequest> requests = new LinkedBlockingQueue<>();
        BlockingQueue<StoredMessage> received = new LinkedBlockingQueue<>();
        b.events().addPairingListener(new PairingListener() {
            @Override
            public void onPairRequest(PairRequest request) {
                requests.add(request);
            }
        });
        b.events().addMessageListener(new MessageListener() {
            @Override
            public void onMessageReceived(StoredMessage message) {
                received.add(message);
            }
        });

        PairingAttempt attempt = a.pairing().begin("127.0.0.1", b.port());
        PairRequest request = requests.poll(5, TimeUnit.SECONDS);
        assertNotNull(request, "the pairing request reaches the listener");
        assertTrue(attempt.checkCode(request.code()));
        assertEquals(PairResult.PAIRED, attempt.complete());

        a.messaging().send(b.me().deviceId(), "hello Beta");
        StoredMessage message = received.poll(10, TimeUnit.SECONDS);
        assertNotNull(message, "the message reaches the listener");
        assertEquals("hello Beta", message.content());
        assertEquals(a.me().deviceId(), message.roomId());
    }

    @Test
    void closingStopsEveryPeerChatThread() throws Exception {
        // Threads that already exist belong to somebody else (for example another test in the same JVM),
        // so only the ones this runtime adds are counted.
        java.util.List<String> before = peerChatThreads();
        int port;
        try (java.net.ServerSocket probe = new java.net.ServerSocket(0)) {
            port = probe.getLocalPort();
        }
        peerchat.core.AppConfig config = peerchat.core.AppConfig.parse(new String[] {
                "--port", String.valueOf(port), "--data-dir", dir.resolve("threads").toString(), "--name", "Threads"});
        AppRuntime runtime = AppRuntime.start(config);
        assertTrue(threadsSince(before).size() >= 2,
                "the accept and timer threads are running: " + threadsSince(before));
        runtime.close();

        long end = System.currentTimeMillis() + 3000;
        while (!threadsSince(before).isEmpty() && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
        assertEquals(java.util.List.of(), threadsSince(before), "threads still running after close");
    }

    /** The PeerChat threads that are alive now and were not in {@code before}. */
    private static java.util.List<String> threadsSince(java.util.List<String> before) {
        java.util.List<String> now = new java.util.ArrayList<>(peerChatThreads());
        before.forEach(now::remove); // removes one entry per name, so duplicates are handled
        return now;
    }

    private static java.util.List<String> peerChatThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .map(Thread::getName)
                .filter(name -> name.startsWith("peerchat-"))
                .sorted()
                .toList();
    }
}
