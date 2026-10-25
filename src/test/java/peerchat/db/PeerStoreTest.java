package peerchat.db;

import peerchat.core.OsType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeerStoreTest {

    @TempDir
    Path tempDir;
    PeerStore store;

    @BeforeEach
    void setUp() throws Exception {
        store = new PeerStore(new Database(tempDir.resolve("PeerChat.db")));
    }

    private static Peer peer(String id, String name, byte secretByte) {
        byte[] secret = new byte[32];
        java.util.Arrays.fill(secret, secretByte);
        return new Peer(id, name, OsType.LINUX, "192.168.178.58", 8888, 1000L, secret);
    }

    @Test
    void savesAndFindsAPeer() throws Exception {
        store.save(peer("id-1", "Desktop", (byte) 7));
        Peer found = store.find("id-1").orElseThrow();
        assertEquals("Desktop", found.name());
        assertEquals(OsType.LINUX, found.os());
        assertEquals("192.168.178.58", found.lastIp());
        assertEquals(8888, found.port());
        assertEquals(1000L, found.pairedAt());
        assertArrayEquals(peer("x", "x", (byte) 7).secret(), found.secret());
        assertTrue(store.isPaired("id-1"));
    }

    @Test
    void unknownDeviceIsNotPaired() throws Exception {
        assertFalse(store.isPaired("nobody"));
        assertTrue(store.find("nobody").isEmpty());
    }

    @Test
    void savingAgainReplacesTheEntryIncludingTheSecret() throws Exception {
        store.save(peer("id-1", "Old name", (byte) 1));
        store.save(peer("id-1", "New name", (byte) 2));
        assertEquals(1, store.all().size());
        Peer found = store.find("id-1").orElseThrow();
        assertEquals("New name", found.name());
        assertEquals(2, found.secret()[0]);
    }

    @Test
    void listsPeersByName() throws Exception {
        store.save(peer("id-b", "banana", (byte) 1));
        store.save(peer("id-a", "Apple", (byte) 1));
        store.save(peer("id-c", "cherry", (byte) 1));
        List<String> names = store.all().stream().map(Peer::name).toList();
        assertEquals(List.of("Apple", "banana", "cherry"), names);
    }

    @Test
    void deletesOnlyThePairingOnThisSide() throws Exception {
        store.save(peer("id-1", "Desktop", (byte) 1));
        assertTrue(store.delete("id-1"));
        assertFalse(store.delete("id-1"));
        assertFalse(store.isPaired("id-1"));
    }

    @Test
    void updatesTheLastAddress() throws Exception {
        store.save(peer("id-1", "Desktop", (byte) 1));
        store.updateLastIp("id-1", "192.168.178.99");
        assertEquals("192.168.178.99", store.find("id-1").orElseThrow().lastIp());
    }

    @Test
    void toStringDoesNotRevealTheSecret() {
        String text = peer("id-1", "Desktop", (byte) 66).toString();
        assertFalse(text.contains("66"));
        assertTrue(text.contains("Desktop"));
    }
}
