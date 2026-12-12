package peerchat.pairing;

import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import peerchat.db.Database;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.net.CoreHandlers;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PairingServiceTest {

    @TempDir
    Path tempDir;

    private final List<TestDevice> devices = new ArrayList<>();

    /** A complete device in one object: identity, database, server and pairing, listening on a free port. */
    private final class TestDevice {
        final LocalIdentity identity;
        final PeerStore peers;
        final PeerServer server;
        final PairingService service;
        final BlockingQueue<PairRequest> requests = new LinkedBlockingQueue<>();
        final BlockingQueue<String> ends = new LinkedBlockingQueue<>();

        TestDevice(String name, Duration ttl) throws Exception {
            identity = new LocalIdentity(UUID.randomUUID().toString(), name, OsType.LINUX, "127.0.0.1");
            peers = new PeerStore(new Database(tempDir.resolve(name + ".db")));
            server = new PeerServer(0, 1000);
            service = new PairingService(identity, peers, new PairingListener() {
                @Override
                public void onPairRequest(PairRequest request) {
                    requests.add(request);
                }

                @Override
                public void onPairingEnded(String requesterDeviceId, PairingEnd end) {
                    ends.add(requesterDeviceId + ":" + end);
                }
            }, server::port, ttl);
            CoreHandlers.register(server, identity);
            service.register(server);
            server.start();
            devices.add(this);
        }

        String id() {
            return identity.deviceId();
        }

        int port() {
            return server.port();
        }

        PairRequest nextRequest() throws InterruptedException {
            PairRequest request = requests.poll(3, TimeUnit.SECONDS);
            assertNotNull(request, "no pairing request arrived");
            return request;
        }

        String nextEnd() throws InterruptedException {
            String end = ends.poll(3, TimeUnit.SECONDS);
            assertNotNull(end, "no pairing end reported");
            return end;
        }
    }

    private TestDevice device(String name) throws Exception {
        return new TestDevice(name, PairingService.DEFAULT_TTL);
    }

    @AfterEach
    void shutDown() {
        for (TestDevice device : devices) {
            device.server.close();
            device.service.close();
        }
    }

    private static String wrongCode(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }

    @Test
    void happyPathPairsBothDevices() throws Exception {
        TestDevice laptop = device("Laptop");
        TestDevice desktop = device("Desktop");

        PairingAttempt attempt = laptop.service.begin("127.0.0.1", desktop.port());
        PairRequest request = desktop.nextRequest();

        assertEquals(laptop.id(), request.requester().deviceId());
        assertEquals("Laptop", request.requester().name());
        assertEquals("127.0.0.1", request.requester().host());
        assertTrue(request.code().matches("\\d{6}"));
        assertEquals(desktop.id(), attempt.remote().deviceId());
        assertEquals("Desktop", attempt.remote().name());

        assertTrue(attempt.checkCode(request.code()));
        assertEquals(PairResult.PAIRED, attempt.complete());

        Peer onLaptop = laptop.peers.find(desktop.id()).orElseThrow();
        Peer onDesktop = desktop.peers.find(laptop.id()).orElseThrow();
        assertEquals("Desktop", onLaptop.name());
        assertEquals("Laptop", onDesktop.name());
        assertEquals("127.0.0.1", onDesktop.lastIp());
        assertEquals(desktop.port(), onLaptop.port());
        assertEquals(laptop.port(), onDesktop.port());
        assertEquals(32, onLaptop.secret().length);
        assertArrayEquals(onLaptop.secret(), onDesktop.secret());
        assertEquals(laptop.id() + ":PAIRED", desktop.nextEnd());
        assertTrue(desktop.service.pendingRequest().isEmpty());
    }

    @Test
    void codeIsAcceptedWithSpacesAndDashes() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        String code = b.nextRequest().code();
        assertTrue(attempt.checkCode(code.substring(0, 3) + " - " + code.substring(3)));
    }

    @Test
    void wrongCodesAreCountedAndNothingIsSaved() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        String code = b.nextRequest().code();

        assertEquals(3, attempt.triesLeft());
        assertFalse(attempt.checkCode(wrongCode(code)));
        assertFalse(attempt.checkCode(wrongCode(code)));
        assertFalse(attempt.checkCode(wrongCode(code)));
        assertEquals(0, attempt.triesLeft());
        // out of tries: even the right code no longer works
        assertFalse(attempt.checkCode(code));
        assertThrows(IllegalStateException.class, attempt::complete);

        assertTrue(a.peers.all().isEmpty());
        assertTrue(b.peers.all().isEmpty());
    }

    @Test
    void completeNeedsAVerifiedCode() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        assertThrows(IllegalStateException.class, attempt::complete);
    }

    @Test
    void rejectingOnTheReceivingDeviceStopsThePairing() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        String code = b.nextRequest().code();

        assertTrue(b.service.rejectPending());
        assertEquals(a.id() + ":REJECTED", b.nextEnd());
        assertFalse(b.service.rejectPending());

        assertTrue(attempt.checkCode(code));
        assertEquals(PairResult.NO_SESSION, attempt.complete());
        assertTrue(a.peers.all().isEmpty());
        assertTrue(b.peers.all().isEmpty());
    }

    @Test
    void requestExpiresAfterItsLifetime() throws Exception {
        TestDevice a = device("A");
        TestDevice b = new TestDevice("B", Duration.ofMillis(300));
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        String code = b.nextRequest().code();

        assertEquals(a.id() + ":EXPIRED", b.nextEnd());
        assertTrue(b.service.pendingRequest().isEmpty());
        assertTrue(attempt.checkCode(code));
        assertEquals(PairResult.NO_SESSION, attempt.complete());
        assertTrue(b.peers.all().isEmpty());
    }

    @Test
    void forgedProofsAreDeniedAndThreeOfThemLockTheRequest() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        String code = b.nextRequest().code();

        Frame forged = Frame.of(Protocol.PAIR_CONFIRM, a.id(), "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");
        assertEquals("BAD_PROOF", PeerClient.request("127.0.0.1", b.port(), forged).arg(0));
        assertEquals("BAD_PROOF", PeerClient.request("127.0.0.1", b.port(), forged).arg(0));
        assertEquals("LOCKED", PeerClient.request("127.0.0.1", b.port(), forged).arg(0));
        assertEquals(a.id() + ":LOCKED", b.nextEnd());
        assertEquals("NO_SESSION", PeerClient.request("127.0.0.1", b.port(), forged).arg(0));

        // the honest attempt is dead too, and nothing was saved anywhere
        assertTrue(attempt.checkCode(code));
        assertEquals(PairResult.NO_SESSION, attempt.complete());
        assertTrue(b.peers.all().isEmpty());
    }

    @Test
    void confirmFromAnUnknownDeviceIsDenied() throws Exception {
        TestDevice b = device("B");
        Frame confirm = Frame.of(Protocol.PAIR_CONFIRM, UUID.randomUUID().toString(), "whatever");
        assertEquals("NO_SESSION", PeerClient.request("127.0.0.1", b.port(), confirm).arg(0));
    }

    @Test
    void confirmFromAnotherDeviceDuringARequestIsDenied() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        a.service.begin("127.0.0.1", b.port());
        b.nextRequest();
        Frame confirm = Frame.of(Protocol.PAIR_CONFIRM, UUID.randomUUID().toString(), "whatever");
        assertEquals("NO_SESSION", PeerClient.request("127.0.0.1", b.port(), confirm).arg(0));
        assertTrue(b.service.pendingRequest().isPresent(), "the real request must survive");
    }

    @Test
    void secondDeviceIsToldTheOtherIsBusy() throws Exception {
        TestDevice a = device("A");
        TestDevice c = device("C");
        TestDevice b = device("B");
        a.service.begin("127.0.0.1", b.port());
        b.nextRequest();

        PairingException e = assertThrows(PairingException.class, () -> c.service.begin("127.0.0.1", b.port()));
        assertTrue(e.getMessage().toLowerCase().contains("busy"), e.getMessage());
        assertTrue(b.requests.isEmpty());
    }

    @Test
    void sameDeviceMayStartOver() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt first = a.service.begin("127.0.0.1", b.port());
        b.nextRequest();
        PairingAttempt second = a.service.begin("127.0.0.1", b.port());
        PairRequest secondRequest = b.nextRequest();
        assertEquals(a.id() + ":REPLACED", b.nextEnd());

        // the old attempt used a different key, so its code does not match any more
        assertTrue(second.checkCode(secondRequest.code()));
        assertEquals(PairResult.PAIRED, second.complete());
        assertFalse(first.checkCode(secondRequest.code()));
    }

    @Test
    void cancellingTellsTheOtherDevice() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        b.nextRequest();
        attempt.cancel();
        assertEquals(a.id() + ":CANCELLED", b.nextEnd());
        assertTrue(b.service.pendingRequest().isEmpty());
    }

    @Test
    void pairingWithADeviceThatDoesNotKnowPairingSaysItNeedsAnUpdate() throws Exception {
        TestDevice me = device("Me");
        LocalIdentity oldIdentity = new LocalIdentity(UUID.randomUUID().toString(), "Old", OsType.LINUX, "127.0.0.1");
        PeerServer old = new PeerServer(0, 1000);
        try {
            CoreHandlers.register(old, oldIdentity); // says who it is, knows no pairing commands
            old.start();
            PairingException e = assertThrows(PairingException.class, () -> me.service.begin("127.0.0.1", old.port()));
            assertTrue(e.getMessage().contains("older PeerChat"), e.getMessage());
            assertTrue(e.getMessage().contains("Update PeerChat"), e.getMessage());
        } finally {
            old.close();
        }
    }

    @Test
    void deviceCannotPairWithItself() throws Exception {
        TestDevice a = device("A");
        assertThrows(PairingException.class, () -> a.service.begin("127.0.0.1", a.port()));
        assertTrue(a.requests.isEmpty());
    }

    @Test
    void unexpectedDeviceAtTheAddressCancelsTheRequest() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        String someoneElse = UUID.randomUUID().toString();
        assertThrows(PairingException.class, () -> a.service.begin("127.0.0.1", b.port(), someoneElse));
        b.nextRequest();
        assertEquals(a.id() + ":CANCELLED", b.nextEnd());
    }

    @Test
    void malformedPairRequestsAreRefused() throws Exception {
        TestDevice b = device("B");
        String id = UUID.randomUUID().toString();
        String goodKey = PairingCrypto.encodePublicKey(PairingCrypto.generateKeyPair().getPublic());
        byte[] der = PairingCrypto.generateKeyPair().getPublic().getEncoded();
        der[der.length - 1] ^= 0x01;
        String offCurve = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(der);

        for (Frame bad : new Frame[] {
                Frame.of(Protocol.PAIR_REQ),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", goodKey),
                Frame.of(Protocol.PAIR_REQ, "not-a-uuid", "x", "LINUX", goodKey, "8888"),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", "AAAA", "8888"),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", offCurve, "8888"),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", goodKey, "0"),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", goodKey, "70000"),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", goodKey, "08888"),
                Frame.of(Protocol.PAIR_REQ, id, "x", "LINUX", goodKey, "abc"),
                Frame.of(Protocol.PAIR_CONFIRM, id),
                Frame.of(Protocol.PAIR_CANCEL)}) {
            Frame reply = PeerClient.request("127.0.0.1", b.port(), bad);
            assertEquals("ERROR", reply.command(), bad.format());
            assertEquals("BAD_REQUEST", reply.arg(0), bad.format());
        }
        assertTrue(b.requests.isEmpty());
        assertNull(b.ends.poll(100, TimeUnit.MILLISECONDS));
    }

    @Test
    void pairingAgainReplacesTheOldSecret() throws Exception {
        TestDevice a = device("A");
        TestDevice b = device("B");
        for (int round = 0; round < 2; round++) {
            PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
            assertTrue(attempt.checkCode(b.nextRequest().code()));
            assertEquals(PairResult.PAIRED, attempt.complete());
        }
        assertEquals(1, a.peers.all().size());
        assertEquals(1, b.peers.all().size());
        assertArrayEquals(a.peers.find(b.id()).orElseThrow().secret(), b.peers.find(a.id()).orElseThrow().secret());
    }

    @Test
    void anEavesdropperLearnsNothingUsable() throws Exception {
        // Everything that crosses the network during pairing: the two public keys, the names and the proofs.
        // The code itself is never in it.
        TestDevice a = device("A");
        TestDevice b = device("B");
        PairingAttempt attempt = a.service.begin("127.0.0.1", b.port());
        String code = b.nextRequest().code();
        assertTrue(attempt.checkCode(code));

        // a stranger who knows the public values still cannot produce an accepted proof
        Frame guess = Frame.of(Protocol.PAIR_CONFIRM, a.id(), PairingCrypto.proof(new byte[32], "confirm", code, a.id(), b.id()));
        assertEquals("BAD_PROOF", PeerClient.request("127.0.0.1", b.port(), guess).arg(0));
        assertEquals(PairResult.PAIRED, attempt.complete());
    }
}
