package peerchat.presence;

import peerchat.chat.SecureLocator;
import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import peerchat.db.Database;
import peerchat.db.PeerStore;
import peerchat.db.SettingsStore;
import peerchat.net.CoreHandlers;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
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

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresenceServiceTest {
    /** Short times, so that the tests do not have to wait for 30 and 90 seconds. */
    private static final PresenceService.Timing FAST = new PresenceService.Timing(50, 200, 600, 100);
    /** Nothing happens by itself, so that a test sees only what it causes. */
    private static final PresenceService.Timing QUIET = new PresenceService.Timing(50, 600_000, 600_000, 600_000);

    @TempDir
    Path tempDir;
    private final List<TestDevice> devices = new ArrayList<>();

    private final class TestDevice {
        final LocalIdentity identity;
        final PeerStore peers;
        final SettingsStore settings;
        final PairingService pairing;
        final PresenceService presence;
        final PeerServer server;
        final BlockingQueue<PairRequest> pairRequests = new LinkedBlockingQueue<>();
        final BlockingQueue<String> changes = new LinkedBlockingQueue<>();

        TestDevice(String name, PresenceService.Timing timing, AtomicLong clock) throws Exception {
            identity = new LocalIdentity(UUID.randomUUID().toString(), name, OsType.LINUX, "127.0.0.1");
            Database database = new Database(tempDir.resolve(name + ".db"));
            peers = new PeerStore(database);
            settings = new SettingsStore(database);
            server = new PeerServer(0, 1000);
            pairing = new PairingService(identity, peers, new PairingListener() {
                @Override
                public void onPairRequest(PairRequest request) {
                    pairRequests.add(request);
                }
            }, () -> server.port());
            presence = new PresenceService(identity, peers, settings,
                    (id, online) -> changes.add(id + ":" + online),
                    clock == null ? System::currentTimeMillis : clock::get, timing);
            SecureLocator locator = new SecureLocator(identity, peers);
            CoreHandlers.register(server, identity, presence::ghostMode);
            pairing.register(server);
            locator.register(server);
            presence.register(server);
            server.start();
            devices.add(this);
        }

        String id() {
            return identity.deviceId();
        }

        int port() {
            return server.port();
        }

        /** Waits until this device has been told that the other one is (not) online. */
        void awaitChange(TestDevice other, boolean online) throws InterruptedException {
            String wanted = other.id() + ":" + online;
            long end = System.currentTimeMillis() + 4000;
            while (System.currentTimeMillis() < end) {
                String next = changes.poll(100, TimeUnit.MILLISECONDS);
                if (wanted.equals(next)) return;
            }
            throw new AssertionError("never heard that " + other.identity.deviceName() + " is "
                    + (online ? "online" : "offline"));
        }
    }

    private TestDevice device(String name, PresenceService.Timing timing) throws Exception {
        return new TestDevice(name, timing, null);
    }

    private void pair(TestDevice requester, TestDevice responder) throws Exception {
        PairingAttempt attempt = requester.pairing.begin("127.0.0.1", responder.port());
        PairRequest request = responder.pairRequests.poll(3, TimeUnit.SECONDS);
        assertNotNull(request);
        assertTrue(attempt.checkCode(request.code()));
        assertEquals(PairResult.PAIRED, attempt.complete());
    }

    private static Frame ask(TestDevice target, Frame frame) throws IOException {
        return PeerClient.request("127.0.0.1", target.port(), frame, 1000, 2000);
    }

    /** A PRESENCE message that {@code sender} would send to {@code receiver}, signed with their shared key. */
    private static Frame presenceFrame(TestDevice sender, TestDevice receiver, String state, long seq) throws Exception {
        byte[] secret = receiver.peers.find(sender.id()).orElseThrow().secret();
        return Frame.of(Protocol.PRESENCE, sender.id(), state, String.valueOf(seq),
                Signing.sign(secret, Protocol.PRESENCE, sender.id(), state, String.valueOf(seq)));
    }

    @AfterEach
    void shutDown() {
        for (TestDevice device : devices) {
            device.presence.crash();
            device.server.close();
            device.pairing.close();
        }
    }

    // ------------------------------------------------------------------ announcing

    @Test
    void announcesOnlineAndOfflineToPairedDevices() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        a.presence.start();
        b.awaitChange(a, true);
        assertTrue(b.presence.isOnline(a.id()));

        a.presence.setWindowActive(false); // minimized
        b.awaitChange(a, false);
        assertFalse(b.presence.isOnline(a.id()));

        a.presence.setWindowActive(true); // restored
        b.awaitChange(a, true);
    }

    @Test
    void aQuickMinimizeAndRestoreSendsNothing() throws Exception {
        TestDevice a = device("A", new PresenceService.Timing(400, 600_000, 600_000, 600_000));
        TestDevice b = device("B", QUIET);
        pair(a, b);
        a.presence.start();
        b.awaitChange(a, true);
        a.presence.setWindowActive(false);
        Thread.sleep(100);
        a.presence.setWindowActive(true);
        Thread.sleep(800);
        assertTrue(b.presence.isOnline(a.id()));
        assertNull(b.changes.poll(), "no change should have been reported");
    }

    @Test
    void closingSaysGoodbyeAtOnce() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        a.presence.start();
        b.awaitChange(a, true);
        a.presence.close();
        b.awaitChange(a, false);
    }

    @Test
    void aHeartbeatKeepsADeviceOnlineAndSilenceMakesItOffline() throws Exception {
        TestDevice a = device("A", FAST);
        TestDevice b = device("B", FAST);
        pair(a, b);
        a.presence.start();
        b.presence.start();
        b.awaitChange(a, true);
        Thread.sleep(1500); // more than twice the timeout
        assertTrue(b.presence.isOnline(a.id()), "the heartbeat should keep it online");

        a.presence.crash(); // no goodbye
        b.awaitChange(a, false);
        assertFalse(b.presence.isOnline(a.id()));
    }

    @Test
    void aDeviceAsksForTheStateOfTheOthersWhenItStarts() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        // B started first and then A came up; B was not told, so it asks when it starts
        b.presence.start();
        a.presence.start();
        b.awaitChange(a, true);
        // and the answer to a question is signed and tells the truth
        byte[] secret = a.peers.find(b.id()).orElseThrow().secret();
        Frame reply = ask(a, Frame.of(Protocol.PRESENCE_QUERY, b.id(),
                Signing.sign(secret, Protocol.PRESENCE_QUERY, b.id())));
        assertEquals(Protocol.PRESENCE, reply.command());
        assertEquals(a.id(), reply.arg(0));
        assertEquals("ONLINE", reply.arg(1));
        assertTrue(Signing.verify(secret, Protocol.PRESENCE, List.of(reply.arg(0), reply.arg(1), reply.arg(2)),
                reply.arg(3)));
    }

    // ------------------------------------------------------------------ Ghost Mode

    @Test
    void ghostModeLooksOfflineToEveryoneAndIsRemembered() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        a.presence.start();
        b.awaitChange(a, true);

        a.presence.setGhostMode(true);
        b.awaitChange(a, false);
        assertEquals("OFFLINE", a.presence.ownState());

        byte[] secret = a.peers.find(b.id()).orElseThrow().secret();
        Frame reply = ask(a, Frame.of(Protocol.PRESENCE_QUERY, b.id(),
                Signing.sign(secret, Protocol.PRESENCE_QUERY, b.id())));
        assertEquals("OFFLINE", reply.arg(1), "a question is answered with OFFLINE too");

        // never started, so closing it sends no goodbye
        try (PresenceService again = new PresenceService(a.identity, a.peers, a.settings, (id, online) -> { })) {
            assertTrue(again.ghostMode(), "Ghost Mode survives a restart");
        }

        a.presence.setGhostMode(false);
        b.awaitChange(a, true);
    }

    @Test
    void aGhostDoesNotAnswerWhoAreYouButPairedDevicesCanStillFindIt() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        assertEquals(a.id(), PeerClient.whoAmI("127.0.0.1", a.port(), 500, 1000).deviceId());

        a.presence.setGhostMode(true);
        assertThrows(IOException.class, () -> PeerClient.whoAmI("127.0.0.1", a.port(), 500, 1000),
                "a hidden device must not answer WHOAMI");

        SecureLocator locator = new SecureLocator(b.identity, b.peers, () -> List.of("127.0.0.1"), 500, 1000,
                System::currentTimeMillis);
        var found = locator.locate(a.id());
        assertTrue(found.isPresent(), "a paired device still finds it");
        assertEquals("127.0.0.1", found.get().host());
        assertEquals("A", found.get().name());
    }

    // ------------------------------------------------------------------ strangers and forgeries

    @Test
    void forgedAndUnknownSendersGetTheSameAnswerAndChangeNothing() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);

        Frame forged = Frame.of(Protocol.PRESENCE, a.id(), "ONLINE", "5000", "not-a-real-signature");
        Frame stranger = Frame.of(Protocol.PRESENCE, UUID.randomUUID().toString(), "ONLINE", "5000", "whatever");
        Frame forgedReply = ask(b, forged);
        Frame strangerReply = ask(b, stranger);
        assertEquals(Protocol.ERROR, forgedReply.command());
        assertEquals(Protocol.ERR_NOT_PAIRED, forgedReply.arg(0));
        assertEquals(forgedReply, strangerReply);
        assertFalse(b.presence.isOnline(a.id()));

        Frame queryForged = Frame.of(Protocol.PRESENCE_QUERY, a.id(), "nope");
        assertEquals(Protocol.ERR_NOT_PAIRED, ask(b, queryForged).arg(0));
    }

    @Test
    void malformedMessagesAreBadRequests() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        assertEquals(Protocol.ERR_BAD_REQUEST, ask(b, Frame.of(Protocol.PRESENCE, a.id(), "ONLINE")).arg(0));
        assertEquals(Protocol.ERR_BAD_REQUEST, ask(b, Frame.of(Protocol.PRESENCE, a.id(), "MAYBE", "1", "x")).arg(0));
        assertEquals(Protocol.ERR_BAD_REQUEST, ask(b, Frame.of(Protocol.PRESENCE, a.id(), "ONLINE", "soon", "x")).arg(0));
        assertEquals(Protocol.ERR_BAD_REQUEST, ask(b, Frame.of(Protocol.PRESENCE, "not-an-id", "ONLINE", "1", "x")).arg(0));
    }

    @Test
    void aRecordedMessageCannotBePlayedBackLater() throws Exception {
        TestDevice a = device("A", QUIET);
        TestDevice b = device("B", QUIET);
        pair(a, b);
        assertEquals(Protocol.PRESENCE_OK, ask(b, presenceFrame(a, b, "ONLINE", 10_000)).command());
        assertTrue(b.presence.isOnline(a.id()));
        assertEquals(Protocol.PRESENCE_OK, ask(b, presenceFrame(a, b, "OFFLINE", 20_000)).command());
        assertFalse(b.presence.isOnline(a.id()));

        // the old ONLINE message is sent again: it is valid, but old
        assertEquals(Protocol.PRESENCE_OK, ask(b, presenceFrame(a, b, "ONLINE", 10_000)).command());
        assertFalse(b.presence.isOnline(a.id()), "an older message must not bring the device back online");
        // the same message twice changes nothing either
        ask(b, presenceFrame(a, b, "OFFLINE", 20_000));
        assertFalse(b.presence.isOnline(a.id()));
    }

    @Test
    void aDeviceThatWasQuietForLongIsBelievedAgainEvenWithAnOlderNumber() throws Exception {
        AtomicLong clock = new AtomicLong(1_000_000);
        TestDevice a = device("A", QUIET);
        TestDevice b = new TestDevice("B", FAST, clock);
        pair(a, b);
        ask(b, presenceFrame(a, b, "ONLINE", 50_000));
        assertTrue(b.presence.isOnline(a.id()));

        clock.addAndGet(5_000); // longer than the 600 ms timeout: A counts as offline by now
        assertFalse(b.presence.isOnline(a.id()));
        // A's clock was set back, so its numbers are lower now; it must not stay "offline" because of that
        ask(b, presenceFrame(a, b, "ONLINE", 3_000));
        assertTrue(b.presence.isOnline(a.id()));
    }
}
