package peerchat.chat;

import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import peerchat.db.Database;
import peerchat.db.MessageStatus;
import peerchat.db.MessageStore;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.db.StoredMessage;
import peerchat.net.ChatCipher;
import peerchat.net.ConnectionLimiter;
import peerchat.net.CoreHandlers;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerInfo;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import peerchat.net.Signing;
import peerchat.pairing.PairRequest;
import peerchat.pairing.PairResult;
import peerchat.pairing.PairingAttempt;
import peerchat.pairing.PairingListener;
import peerchat.pairing.PairingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagingServiceTest {

    @TempDir
    Path tempDir;

    private final List<TestDevice> devices = new ArrayList<>();
    private final List<PeerServer> oldServers = new ArrayList<>();

    /** A complete device: identity, database, server, pairing and messaging. */
    private final class TestDevice {
        final LocalIdentity identity;
        final PeerStore peers;
        final MessageStore messages;
        final PairingService pairing;
        final MessagingService messaging;
        volatile PeerServer server;
        volatile PeerLocator locator = PeerLocator.NONE;
        final BlockingQueue<PairRequest> pairRequests = new LinkedBlockingQueue<>();
        final BlockingQueue<StoredMessage> received = new LinkedBlockingQueue<>();
        final BlockingQueue<StoredMessage> statuses = new LinkedBlockingQueue<>();
        final BlockingQueue<Peer> unpairedBy = new LinkedBlockingQueue<>();

        TestDevice(String name) throws Exception {
            this(name, new ConnectionLimiter());
        }

        TestDevice(String name, ConnectionLimiter limiter) throws Exception {
            identity = new LocalIdentity(UUID.randomUUID().toString(), name, OsType.LINUX, "127.0.0.1");
            Database database = new Database(tempDir.resolve(name + ".db"));
            peers = new PeerStore(database);
            messages = new MessageStore(database);
            server = new PeerServer(0, 1000, limiter);
            pairing = new PairingService(identity, peers, new PairingListener() {
                @Override
                public void onPairRequest(PairRequest request) {
                    pairRequests.add(request);
                }
            }, () -> server.port());
            messaging = new MessagingService(identity, peers, messages, new MessageListener() {
                @Override
                public void onMessageReceived(StoredMessage message) {
                    received.add(message);
                }

                @Override
                public void onStatusChanged(StoredMessage message) {
                    statuses.add(message);
                }

                @Override
                public void onPeerUnpaired(Peer peer) {
                    unpairedBy.add(peer);
                }
            }, deviceId -> locator.locate(deviceId));
            wire(server);
            server.start();
            devices.add(this);
        }

        private void wire(PeerServer target) {
            CoreHandlers.register(target, identity);
            pairing.register(target);
            messaging.register(target);
        }

        String id() {
            return identity.deviceId();
        }

        int port() {
            return server.port();
        }

        /** Stops the server, as if the device were switched off. */
        void goOffline() {
            server.close();
        }

        /** Starts the server again on the same port. */
        void comeBackOnline(int port) throws Exception {
            PeerServer again = new PeerServer(port, 1000);
            wire(again);
            again.start();
            server = again;
        }

        StoredMessage nextReceived() throws InterruptedException {
            StoredMessage message = received.poll(3, TimeUnit.SECONDS);
            assertNotNull(message, "no message arrived");
            return message;
        }
    }

    @AfterEach
    void shutDown() {
        for (PeerServer old : oldServers) old.close();
        for (TestDevice device : devices) {
            device.server.close();
            device.pairing.close();
            device.messaging.close();
        }
    }

    private TestDevice device(String name) throws Exception {
        return new TestDevice(name);
    }

    private void pair(TestDevice requester, TestDevice responder) throws Exception {
        PairingAttempt attempt = requester.pairing.begin("127.0.0.1", responder.port());
        PairRequest request = responder.pairRequests.poll(3, TimeUnit.SECONDS);
        assertNotNull(request);
        assertTrue(attempt.checkCode(request.code()));
        assertEquals(PairResult.PAIRED, attempt.complete());
    }

    private static DeliveryReport finish(SendHandle handle) throws Exception {
        return handle.report().get(15, TimeUnit.SECONDS);
    }

    /** A correctly encrypted and signed CHATE frame, made the way another paired device would make it. */
    private static Frame signedChat(byte[] secret, String msgId, String senderId, String scope, String text) {
        ChatCipher.Sealed sealed = ChatCipher.seal(secret, msgId, senderId, scope, text);
        return chatFrame(secret, msgId, senderId, scope, sealed.nonce(), sealed.ciphertext());
    }

    /** A CHATE frame with the given nonce and ciphertext, correctly signed over exactly those. */
    private static Frame chatFrame(byte[] secret, String msgId, String senderId, String scope, String nonce, String ciphertext) {
        return Frame.of(Protocol.CHATE, msgId, senderId, scope, nonce, ciphertext,
                Signing.sign(secret, Protocol.CHATE, msgId, senderId, scope, nonce, ciphertext));
    }

    // ------------------------------------------------------------------ direct messages

    @Test
    void directMessageArrivesAndBothSidesSaveIt() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);

        SendHandle handle = a.messaging.send(b.id(), "Hello B");
        assertEquals(MessageStatus.PENDING, handle.message().status());
        assertEquals(b.id(), handle.message().roomId());
        DeliveryReport report = finish(handle);
        assertEquals(MessageStatus.DELIVERED, report.status());
        assertEquals(DeliveryResult.DELIVERED, report.results().get(b.id()));

        StoredMessage atB = b.nextReceived();
        assertEquals("Hello B", atB.content());
        assertEquals(a.id(), atB.roomId(), "a direct message belongs to the chat with the sender");
        assertEquals(a.id(), atB.senderId());
        assertEquals(b.id(), atB.recipientId());
        assertEquals(MessageStatus.RECEIVED, atB.status());
        assertEquals(handle.message().msgId(), atB.msgId());

        StoredMessage atA = a.messages.find(handle.message().msgId()).orElseThrow();
        assertEquals(MessageStatus.DELIVERED, atA.status());
        assertEquals(b.id(), atA.roomId());
        assertEquals(MessageStatus.DELIVERED, a.statuses.poll(3, TimeUnit.SECONDS).status());
        assertEquals(1, b.messages.history(a.id(), 10).size());
    }

    @Test
    void conversationWorksInBothDirections() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        finish(a.messaging.send(b.id(), "ping"));
        assertEquals("ping", b.nextReceived().content());
        finish(b.messaging.send(a.id(), "pong"));
        assertEquals("pong", a.nextReceived().content());
        assertEquals(List.of("ping", "pong"), a.messages.history(b.id(), 10).stream().map(StoredMessage::content).toList());
        assertEquals(List.of("ping", "pong"), b.messages.history(a.id(), 10).stream().map(StoredMessage::content).toList());
    }

    @Test
    void difficultTextArrivesExactly() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        String text = "Grüße 😀 100% a+b %41 & x=y\nsecond line\ttab \"quotes\" 'single' \\ backslash";
        finish(a.messaging.send(b.id(), text));
        assertEquals(text, b.nextReceived().content());
    }

    @Test
    void controlCharactersAreRemovedOnBothSides() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        SendHandle handle = a.messaging.send(b.id(), "he\u0007llo\u001b");
        finish(handle);
        assertEquals("hello", handle.message().content());
        assertEquals("hello", b.nextReceived().content());
    }

    @Test
    void longestAllowedMessageOfEmojiFitsOnTheWire() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        String text = "😀".repeat(TextRules.MAX_CODE_POINTS);
        assertEquals(MessageStatus.DELIVERED, finish(a.messaging.send(b.id(), text)).status());
        assertEquals(text, b.nextReceived().content());
    }

    @Test
    void manyMessagesAtOnceAllArrive() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        List<SendHandle> handles = new ArrayList<>();
        for (int i = 0; i < 40; i++) handles.add(a.messaging.send(b.id(), "message " + i));
        for (SendHandle handle : handles) assertEquals(MessageStatus.DELIVERED, finish(handle).status());
        assertEquals(40, b.messages.history(a.id(), 100).size());
    }

    @Test
    void aBusyReceiverIsAskedAgainInsteadOfFailingTheMessage() throws Exception {
        TestDevice a = device("A");
        TestDevice b = new TestDevice("B", new ConnectionLimiter(2, 100, 10_000, System::nanoTime));
        pair(a, b);
        List<SendHandle> handles = new ArrayList<>();
        for (int i = 0; i < 6; i++) handles.add(a.messaging.send(b.id(), "message " + i));
        for (SendHandle handle : handles) assertEquals(MessageStatus.DELIVERED, finish(handle).status());
        assertEquals(6, b.messages.history(a.id(), 100).size());
    }

    // ------------------------------------------------------------------ everyone and notes to self

    @Test
    void broadcastReachesAllPairedDevices() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        TestDevice c = device("C");
        pair(a, b);
        pair(a, c);

        DeliveryReport report = finish(a.messaging.send(Rooms.EVERYONE, "Hi everyone"));
        assertEquals(MessageStatus.DELIVERED, report.status());
        assertEquals(2, report.results().size());

        for (TestDevice receiver : List.of(b, c)) {
            StoredMessage message = receiver.nextReceived();
            assertEquals("Hi everyone", message.content());
            assertEquals(Rooms.EVERYONE, message.roomId());
            assertEquals(Rooms.EVERYONE, message.recipientId());
            assertEquals(a.id(), message.senderId());
        }
        StoredMessage atSender = a.messages.history(Rooms.EVERYONE, 10).get(0);
        assertEquals(MessageStatus.DELIVERED, atSender.status());
        assertEquals(a.id(), atSender.senderId());
    }

    @Test
    void broadcastIsSavedEvenWithoutAnyPairedDeviceButMarkedFailed() throws Exception {
        TestDevice a = device("A");
        DeliveryReport report = finish(a.messaging.send(Rooms.EVERYONE, "anyone there?"));
        assertEquals(MessageStatus.FAILED, report.status());
        assertTrue(report.results().isEmpty());
        List<StoredMessage> saved = a.messages.history(Rooms.EVERYONE, 10);
        assertEquals(1, saved.size());
        assertEquals(MessageStatus.FAILED, saved.get(0).status());
    }

    @Test
    void noteToSelfIsSavedAndNeverSent() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        SendHandle handle = a.messaging.send(Rooms.SELF, "buy milk");
        assertEquals(MessageStatus.DELIVERED, handle.message().status());
        assertEquals(MessageStatus.DELIVERED, finish(handle).status());
        assertEquals(a.id(), handle.message().recipientId());
        assertEquals(List.of("buy milk"), a.messages.history(Rooms.SELF, 10).stream().map(StoredMessage::content).toList());
        assertNull(b.received.poll(300, TimeUnit.MILLISECONDS));
        assertTrue(b.messages.history(Rooms.SELF, 10).isEmpty());
        assertTrue(a.received.isEmpty());
    }

    @Test
    void partialBroadcastCanBeRetriedWithoutDuplicates() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        TestDevice c = device("C");
        pair(a, b);
        pair(a, c);
        int cPort = c.port();
        c.goOffline();

        SendHandle handle = a.messaging.send(Rooms.EVERYONE, "news");
        DeliveryReport report = finish(handle);
        assertEquals(MessageStatus.PARTIAL, report.status());
        assertEquals(DeliveryResult.DELIVERED, report.results().get(b.id()));
        assertEquals(DeliveryResult.UNREACHABLE, report.results().get(c.id()));
        assertEquals(MessageStatus.PARTIAL, a.messages.find(handle.message().msgId()).orElseThrow().status());
        assertEquals(List.of(handle.message().msgId()),
                a.messages.undelivered(a.id()).stream().map(StoredMessage::msgId).toList());

        c.comeBackOnline(cPort);
        DeliveryReport second = finish(a.messaging.retry(handle.message().msgId()));
        assertEquals(MessageStatus.DELIVERED, second.status());
        assertTrue(a.messages.undelivered(a.id()).isEmpty());

        assertEquals("news", c.nextReceived().content());
        assertEquals("news", b.nextReceived().content());
        assertNull(b.received.poll(300, TimeUnit.MILLISECONDS), "B already had it and must not get it twice");
        assertEquals(1, b.messages.history(Rooms.EVERYONE, 10).size());
    }

    // ------------------------------------------------------------------ honest delivery

    @Test
    void messageToAnOfflineDeviceIsSavedAndMarkedFailed() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        b.goOffline();

        SendHandle handle = a.messaging.send(b.id(), "are you there?");
        DeliveryReport report = finish(handle);
        assertEquals(MessageStatus.FAILED, report.status());
        assertEquals(DeliveryResult.UNREACHABLE, report.results().get(b.id()));
        assertEquals(MessageStatus.FAILED, a.messages.find(handle.message().msgId()).orElseThrow().status());
        assertEquals(MessageStatus.FAILED, a.statuses.poll(3, TimeUnit.SECONDS).status());
    }

    @Test
    void failedMessageCanBeRetriedWhenTheDeviceIsBack() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        int bPort = b.port();
        b.goOffline();
        SendHandle handle = a.messaging.send(b.id(), "later");
        assertEquals(MessageStatus.FAILED, finish(handle).status());

        b.comeBackOnline(bPort);
        assertEquals(MessageStatus.DELIVERED, finish(a.messaging.retry(handle.message().msgId())).status());
        assertEquals("later", b.nextReceived().content());
        assertEquals(MessageStatus.DELIVERED, a.messages.find(handle.message().msgId()).orElseThrow().status());
    }

    @Test
    void deviceWhichForgotUsReportsNotPaired() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        b.peers.delete(a.id());

        DeliveryReport report = finish(a.messaging.send(b.id(), "hello?"));
        assertEquals(MessageStatus.FAILED, report.status());
        assertEquals(DeliveryResult.NOT_PAIRED, report.results().get(b.id()));
        assertTrue(b.messages.history(a.id(), 10).isEmpty());
        assertTrue(b.received.isEmpty());
        assertTrue(a.peers.isPaired(b.id()), "an unsigned complaint must not remove the pairing by itself");
    }

    /** Replaces the server of a device by one of an older PeerChat: it says who it is but does not know CHATE. */
    private PeerServer turnIntoOldDevice(TestDevice device) throws Exception {
        int port = device.port();
        device.goOffline();
        PeerServer old = new PeerServer(port, 1000);
        CoreHandlers.register(old, device.identity);
        old.start();
        oldServers.add(old);
        return old;
    }

    @Test
    void aDeviceWhichDoesNotKnowChateIsReportedAsNeedingAnUpdate() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        AtomicInteger lookups = new AtomicInteger();
        a.locator = deviceId -> {
            lookups.incrementAndGet();
            return Optional.empty();
        };
        turnIntoOldDevice(b);

        SendHandle handle = a.messaging.send(b.id(), "hello old friend");
        DeliveryReport report = finish(handle);
        assertEquals(MessageStatus.FAILED, report.status());
        assertEquals(DeliveryResult.NEEDS_UPDATE, report.results().get(b.id()));
        assertEquals(0, lookups.get(), "an answer from the device is no reason to look for a new address");
        assertEquals(MessageStatus.FAILED, a.messages.find(handle.message().msgId()).orElseThrow().status());
    }

    @Test
    void aMessageGoesThroughWhenTheOldDeviceHasBeenUpdated() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        int bPort = b.port();
        PeerServer old = turnIntoOldDevice(b);
        SendHandle handle = a.messaging.send(b.id(), "update me");
        assertEquals(DeliveryResult.NEEDS_UPDATE, finish(handle).results().get(b.id()));

        old.close();
        b.comeBackOnline(bPort);
        assertEquals(MessageStatus.DELIVERED, finish(a.messaging.retry(handle.message().msgId())).status());
        assertEquals("update me", b.nextReceived().content());
    }

    @Test
    void aBroadcastWithOneOldDeviceIsPartialAndNamesIt() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        TestDevice c = device("C");
        pair(a, b);
        pair(a, c);
        turnIntoOldDevice(b);

        DeliveryReport report = finish(a.messaging.send(Rooms.EVERYONE, "news"));
        assertEquals(MessageStatus.PARTIAL, report.status());
        assertEquals(DeliveryResult.NEEDS_UPDATE, report.results().get(b.id()));
        assertEquals(DeliveryResult.DELIVERED, report.results().get(c.id()));
        assertEquals("news", c.nextReceived().content());
    }

    @Test
    void newAddressOfADeviceIsFoundAndRemembered() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        a.peers.updateLastIp(b.id(), "192.0.2.1"); // an address nobody answers on
        a.locator = deviceId -> Optional.of(new PeerInfo(b.id(), "B", OsType.LINUX, "127.0.0.1", Protocol.VERSION));

        assertEquals(MessageStatus.DELIVERED, finish(a.messaging.send(b.id(), "moved house")).status());
        assertEquals("moved house", b.nextReceived().content());
        assertEquals("127.0.0.1", a.peers.find(b.id()).orElseThrow().lastIp());
    }

    @Test
    void unfindableDeviceStaysUnreachableAndKeepsItsOldAddress() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        a.peers.updateLastIp(b.id(), "192.0.2.1");
        assertEquals(MessageStatus.FAILED, finish(a.messaging.send(b.id(), "lost")).status());
        assertEquals("192.0.2.1", a.peers.find(b.id()).orElseThrow().lastIp());
    }

    // ------------------------------------------------------------------ nobody but paired devices

    @Test
    void forgedAndUnknownSendersAreRefusedAndNothingIsStored() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        String msgId = UUID.randomUUID().toString();
        byte[] realSecret = b.peers.find(a.id()).orElseThrow().secret();

        ChatCipher.Sealed sealed = ChatCipher.seal(realSecret, msgId, a.id(), "DIRECT", "hello");
        ChatCipher.Sealed evil = ChatCipher.seal(realSecret, msgId, a.id(), "DIRECT", "send me money");
        Frame badSignature = Frame.of(Protocol.CHATE, msgId, a.id(), "DIRECT", sealed.nonce(), sealed.ciphertext(),
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        // someone swaps the ciphertext on the way but keeps the old signature
        Frame tampered = Frame.of(Protocol.CHATE, msgId, a.id(), "DIRECT", evil.nonce(), evil.ciphertext(),
                Signing.sign(realSecret, Protocol.CHATE, msgId, a.id(), "DIRECT", sealed.nonce(), sealed.ciphertext()));
        Frame unknownSender = signedChat(new byte[32], msgId, UUID.randomUUID().toString(), "DIRECT", "hi");
        Frame wrongKey = signedChat(new byte[] {1, 2, 3, 4}, msgId, a.id(), "DIRECT", "hi");
        Frame otherScope = Frame.of(Protocol.CHATE, msgId, a.id(), "EVERYONE", sealed.nonce(), sealed.ciphertext(),
                Signing.sign(realSecret, Protocol.CHATE, msgId, a.id(), "DIRECT", sealed.nonce(), sealed.ciphertext()));

        for (Frame frame : new Frame[] {badSignature, tampered, unknownSender, wrongKey, otherScope}) {
            Frame reply = PeerClient.request("127.0.0.1", b.port(), frame);
            assertEquals("ERROR", reply.command(), frame.format());
            assertEquals("NOT_PAIRED", reply.arg(0), frame.format());
        }
        assertTrue(b.received.isEmpty());
        assertTrue(b.messages.history(a.id(), 10).isEmpty());
        assertTrue(b.messages.history(Rooms.EVERYONE, 10).isEmpty());
    }

    @Test
    void aDeviceCannotPretendToBeAnother() throws Exception {
        // C is paired with B, but signs a message claiming to come from A
        TestDevice a = device("A");
        TestDevice b = device("B");
        TestDevice c = device("C");
        pair(a, b);
        pair(c, b);
        byte[] secretOfC = c.peers.find(b.id()).orElseThrow().secret();
        Frame frame = signedChat(secretOfC, UUID.randomUUID().toString(), a.id(), "DIRECT", "I am A");
        assertEquals("NOT_PAIRED", PeerClient.request("127.0.0.1", b.port(), frame).arg(0));
        assertTrue(b.received.isEmpty());
    }

    @Test
    void aRepeatedMessageIsAcknowledgedButShownOnlyOnce() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        byte[] secret = b.peers.find(a.id()).orElseThrow().secret();
        String msgId = UUID.randomUUID().toString();
        Frame frame = signedChat(secret, msgId, a.id(), "DIRECT", "once");

        assertEquals("CHAT_ACK", PeerClient.request("127.0.0.1", b.port(), frame).command());
        assertEquals("CHAT_ACK", PeerClient.request("127.0.0.1", b.port(), frame).command());
        assertEquals("once", b.nextReceived().content());
        assertNull(b.received.poll(300, TimeUnit.MILLISECONDS));
        assertEquals(1, b.messages.history(a.id(), 10).size());
    }

    @Test
    void malformedChatCommandsAreBadRequests() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        byte[] secret = b.peers.find(a.id()).orElseThrow().secret();
        String msgId = UUID.randomUUID().toString();
        ChatCipher.Sealed otherKey = ChatCipher.seal(new byte[] {9, 9, 9, 9}, msgId, a.id(), "DIRECT", "made with another key");

        for (Frame bad : new Frame[] {
                Frame.of(Protocol.CHATE),
                Frame.of(Protocol.CHATE, msgId, a.id(), "DIRECT", "n", "c"),
                signedChat(secret, "not-a-uuid", a.id(), "DIRECT", "hi"),
                signedChat(secret, msgId, "not-a-uuid", "DIRECT", "hi"),
                signedChat(secret, msgId, a.id(), "SOMEWHERE", "hi"),
                signedChat(secret, msgId, a.id(), "DIRECT", "   "),
                // correctly signed, but the encrypted part is garbage or was made with another key
                chatFrame(secret, msgId, a.id(), "DIRECT", "not base64!", "not base64!"),
                chatFrame(secret, msgId, a.id(), "DIRECT", "AAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"),
                chatFrame(secret, msgId, a.id(), "DIRECT", otherKey.nonce(), otherKey.ciphertext()),
                Frame.of(Protocol.UNPAIR),
                Frame.of(Protocol.UNPAIR, "not-a-uuid", "sig")}) {
            Frame reply = PeerClient.request("127.0.0.1", b.port(), bad);
            assertEquals("ERROR", reply.command(), bad.format());
            assertEquals("BAD_REQUEST", reply.arg(0), bad.format());
        }
        assertTrue(b.received.isEmpty());
    }

    // ------------------------------------------------------------------ encryption

    @Test
    void theTextNeverTravelsAsPlainText() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        int port = b.port();
        b.goOffline();

        // a listener that stands in for B and records the one line A sends
        java.util.concurrent.CompletableFuture<String> seen = new java.util.concurrent.CompletableFuture<>();
        try (java.net.ServerSocket fake = new java.net.ServerSocket(port)) {
            Thread.ofVirtual().start(() -> {
                try (java.net.Socket socket = fake.accept()) {
                    socket.setSoTimeout(5000);
                    java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream(),
                            java.nio.charset.StandardCharsets.UTF_8));
                    seen.complete(in.readLine());
                    socket.getOutputStream().write("ERROR INTERNAL nope\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception e) {
                    seen.completeExceptionally(e);
                }
            });
            SendHandle handle = a.messaging.send(b.id(), "the secret plan for saturday");
            String line = seen.get(5, TimeUnit.SECONDS);
            finish(handle);

            assertTrue(line.startsWith("CHATE "), line);
            assertFalse(line.contains("secret"), line);
            assertFalse(line.contains("saturday"), line);
            assertFalse(line.contains("plan"), line);
        }
    }

    @Test
    void theOldPlainChatCommandIsNoLongerAccepted() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        byte[] secret = b.peers.find(a.id()).orElseThrow().secret();
        String msgId = UUID.randomUUID().toString();
        Frame plain = Frame.of("CHAT", msgId, a.id(), "DIRECT", "readable text",
                Signing.sign(secret, "CHAT", msgId, a.id(), "DIRECT", "readable text"));

        Frame reply = PeerClient.request("127.0.0.1", b.port(), plain);
        assertEquals("ERROR", reply.command());
        assertEquals("UNKNOWN_COMMAND", reply.arg(0));
        assertTrue(b.received.isEmpty());
        assertTrue(b.messages.history(a.id(), 10).isEmpty());
    }

    @Test
    void aRepeatedEncryptedMessageIsStillStoredOnlyOnce() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        byte[] secret = b.peers.find(a.id()).orElseThrow().secret();
        String msgId = UUID.randomUUID().toString();

        // two copies of the same message get different nonces and ciphertexts (like a retry does)
        for (int i = 0; i < 2; i++) {
            Frame reply = PeerClient.request("127.0.0.1", b.port(), signedChat(secret, msgId, a.id(), "DIRECT", "once"));
            assertEquals("CHAT_ACK", reply.command());
        }
        assertEquals(1, b.messages.history(a.id(), 10).size());
    }

    // ------------------------------------------------------------------ input checks

    @Test
    void invalidTextAndUnknownChatsAreRefusedBeforeAnythingIsSaved() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        assertThrows(IllegalArgumentException.class, () -> a.messaging.send(b.id(), "   "));
        assertThrows(IllegalArgumentException.class, () -> a.messaging.send(b.id(), "x".repeat(TextRules.MAX_CODE_POINTS + 1)));
        assertThrows(IllegalArgumentException.class, () -> a.messaging.send(UUID.randomUUID().toString(), "hi"));
        assertTrue(a.messages.history(b.id(), 10).isEmpty());
    }

    @Test
    void onlyOwnMessagesToOthersCanBeSentAgain() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        SendHandle note = a.messaging.send(Rooms.SELF, "note");
        finish(a.messaging.send(b.id(), "hello"));
        StoredMessage incoming = b.nextReceived();

        assertThrows(IllegalArgumentException.class, () -> a.messaging.retry("unknown"));
        assertThrows(IllegalArgumentException.class, () -> a.messaging.retry(note.message().msgId()));
        assertThrows(IllegalArgumentException.class, () -> b.messaging.retry(incoming.msgId()));
    }

    // ------------------------------------------------------------------ unpairing

    @Test
    void unpairingRemovesTheDeviceOnBothSides() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);

        UnpairHandle handle = a.messaging.unpair(b.id()).orElseThrow();
        assertEquals("B", handle.peer().name());
        assertFalse(a.peers.isPaired(b.id()), "removed here immediately");
        assertTrue(handle.peerInformed().get(5, TimeUnit.SECONDS));
        assertFalse(b.peers.isPaired(a.id()));
        assertEquals(a.id(), b.unpairedBy.poll(3, TimeUnit.SECONDS).deviceId());
        assertTrue(a.messaging.unpair(b.id()).isEmpty());

        // afterwards they really cannot talk
        assertThrows(IllegalArgumentException.class, () -> a.messaging.send(b.id(), "hi"));
        assertThrows(IllegalArgumentException.class, () -> b.messaging.send(a.id(), "hi"));
    }

    @Test
    void unpairingWhileTheOtherDeviceIsOfflineStillWorksHere() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        b.goOffline();
        UnpairHandle handle = a.messaging.unpair(b.id()).orElseThrow();
        assertFalse(a.peers.isPaired(b.id()));
        assertFalse(handle.peerInformed().get(10, TimeUnit.SECONDS));
        assertTrue(b.peers.isPaired(a.id()), "B was not told");
    }

    @Test
    void forgedUnpairCommandsAreIgnored() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        Frame forged = Frame.of(Protocol.UNPAIR, a.id(), "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        Frame reply = PeerClient.request("127.0.0.1", b.port(), forged);
        assertEquals("NOT_PAIRED", reply.arg(0));
        assertTrue(b.peers.isPaired(a.id()));
        assertTrue(b.unpairedBy.isEmpty());
    }

    @Test
    void anOldUnpairCommandCannotBeReplayedAfterPairingAgain() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        byte[] oldSecret = b.peers.find(a.id()).orElseThrow().secret();
        Frame oldUnpair = Frame.of(Protocol.UNPAIR, a.id(), Signing.sign(oldSecret, Protocol.UNPAIR, a.id()));

        pair(a, b); // new pairing, new key
        Frame reply = PeerClient.request("127.0.0.1", b.port(), oldUnpair);
        assertEquals("NOT_PAIRED", reply.arg(0));
        assertTrue(b.peers.isPaired(a.id()));
    }

    @Test
    void oldMessagesCannotBeReplayedAfterPairingAgain() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        byte[] oldSecret = b.peers.find(a.id()).orElseThrow().secret();
        Frame oldChat = signedChat(oldSecret, UUID.randomUUID().toString(), a.id(), "DIRECT", "from the old days");

        pair(a, b);
        assertEquals("NOT_PAIRED", PeerClient.request("127.0.0.1", b.port(), oldChat).arg(0));
        assertTrue(b.received.isEmpty());
    }

    @Test
    void historyStaysAfterUnpairing() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        pair(a, b);
        finish(a.messaging.send(b.id(), "remember me"));
        a.messaging.unpair(b.id()).orElseThrow().peerInformed().get(5, TimeUnit.SECONDS);
        assertEquals(1, a.messages.history(b.id(), 10).size());
        assertEquals(1, b.messages.history(a.id(), 10).size());
    }
}
