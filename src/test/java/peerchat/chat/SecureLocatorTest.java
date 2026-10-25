package peerchat.chat;

import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import peerchat.db.Database;
import peerchat.db.Peer;
import peerchat.db.PeerStore;
import peerchat.net.Frame;
import peerchat.net.PeerClient;
import peerchat.net.PeerServer;
import peerchat.net.Protocol;
import peerchat.net.Signing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecureLocatorTest {
    @TempDir
    Path tempDir;
    private final List<PeerServer> servers = new ArrayList<>();

    @AfterEach
    void shutDown() {
        servers.forEach(PeerServer::close);
    }

    /** A device that is paired with {@code other} (both hold the same secret) and answers LOCATE. */
    private record Side(LocalIdentity identity, PeerStore peers, SecureLocator locator, PeerServer server) { }

    private Side side(String name, SecureLocatorTestHelper helper) throws Exception {
        LocalIdentity identity = new LocalIdentity(UUID.randomUUID().toString(), name, OsType.LINUX, "127.0.0.1");
        PeerStore peers = new PeerStore(new Database(tempDir.resolve(name + ".db")));
        PeerServer server = new PeerServer(0, 1000);
        servers.add(server);
        SecureLocator locator = new SecureLocator(identity, peers, () -> List.of("127.0.0.1"), 500, 1000, helper.clock::get);
        locator.register(server);
        server.start();
        return new Side(identity, peers, locator, server);
    }

    private static final class SecureLocatorTestHelper {
        final AtomicLong clock = new AtomicLong(1_000_000);
    }

    private void pair(Side a, Side b, byte[] secret) throws Exception {
        a.peers().save(new Peer(b.identity().deviceId(), "B", OsType.LINUX, "10.0.0.99", b.server().port(), 1L, secret));
        b.peers().save(new Peer(a.identity().deviceId(), "A", OsType.LINUX, "10.0.0.98", a.server().port(), 1L, secret));
    }

    private static byte[] secret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    @Test
    void findsAPairedDeviceAtItsNewAddress() throws Exception {
        SecureLocatorTestHelper h = new SecureLocatorTestHelper();
        Side a = side("A", h);
        Side b = side("B", h);
        pair(a, b, secret());
        var found = b.locator().locate(a.identity().deviceId());
        assertTrue(found.isPresent());
        assertEquals("127.0.0.1", found.get().host());
        assertEquals("A", found.get().name());
        assertEquals(a.identity().deviceId(), found.get().deviceId());
    }

    @Test
    void doesNotFindADeviceItIsNotPairedWith() throws Exception {
        SecureLocatorTestHelper h = new SecureLocatorTestHelper();
        Side a = side("A", h);
        Side b = side("B", h);
        // not paired at all
        assertTrue(b.locator().locate(a.identity().deviceId()).isEmpty());
        assertTrue(b.locator().locate(UUID.randomUUID().toString()).isEmpty());
    }

    @Test
    void doesNotAcceptAnAnswerFromAnImpostorWithAnotherSecret() throws Exception {
        SecureLocatorTestHelper h = new SecureLocatorTestHelper();
        Side a = side("A", h);
        Side b = side("B", h);
        // B believes it shares secret X with A, but A holds secret Y: A answers NOT_PAIRED, nothing is found
        a.peers().save(new Peer(b.identity().deviceId(), "B", OsType.LINUX, "10.0.0.99", b.server().port(), 1L, secret()));
        b.peers().save(new Peer(a.identity().deviceId(), "A", OsType.LINUX, "10.0.0.98", a.server().port(), 1L, secret()));
        assertTrue(b.locator().locate(a.identity().deviceId()).isEmpty());
    }

    @Test
    void theAnswerIsSignedAndTiedToTheQuestion() throws Exception {
        SecureLocatorTestHelper h = new SecureLocatorTestHelper();
        Side a = side("A", h);
        Side b = side("B", h);
        byte[] secret = secret();
        pair(a, b, secret);
        String bId = b.identity().deviceId();

        Frame ok = PeerClient.request("127.0.0.1", a.server().port(), Frame.of(Protocol.LOCATE, bId, "nonce-1",
                Signing.sign(secret, Protocol.LOCATE, bId, "nonce-1")), 500, 1000);
        assertEquals(Protocol.LOCATE_OK, ok.command());
        assertTrue(Signing.verify(secret, Protocol.LOCATE_OK,
                List.of(ok.arg(0), "nonce-1", ok.arg(1), ok.arg(2), ok.arg(3)), ok.arg(4)));
        assertFalse(Signing.verify(secret, Protocol.LOCATE_OK,
                List.of(ok.arg(0), "nonce-2", ok.arg(1), ok.arg(2), ok.arg(3)), ok.arg(4)),
                "the answer must not be valid for another nonce");

        Frame forged = PeerClient.request("127.0.0.1", a.server().port(),
                Frame.of(Protocol.LOCATE, bId, "nonce-1", "forged"), 500, 1000);
        Frame stranger = PeerClient.request("127.0.0.1", a.server().port(),
                Frame.of(Protocol.LOCATE, UUID.randomUUID().toString(), "nonce-1", "forged"), 500, 1000);
        assertEquals(Protocol.ERR_NOT_PAIRED, forged.arg(0));
        assertEquals(forged, stranger);
    }

    @Test
    void rememembersAnAnswerForAShortTime() throws Exception {
        SecureLocatorTestHelper h = new SecureLocatorTestHelper();
        Side a = side("A", h);
        Side b = side("B", h);
        pair(a, b, secret());
        assertTrue(b.locator().locate(a.identity().deviceId()).isPresent());
        a.server().close(); // gone, but the answer is still fresh
        assertTrue(b.locator().locate(a.identity().deviceId()).isPresent());
        h.clock.addAndGet(60_000); // not any more
        assertTrue(b.locator().locate(a.identity().deviceId()).isEmpty());
    }
}
