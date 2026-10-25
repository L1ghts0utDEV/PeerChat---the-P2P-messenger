package peerchat.net;

import peerchat.core.LocalIdentity;
import peerchat.core.OsType;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkScannerTest {

    private static final String SERVER_ID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    @Test
    void scansTheWholeSubnetExceptYourself() {
        List<String> hosts = NetworkScanner.hostsToScan("192.168.178.58");
        assertEquals(253, hosts.size());
        assertEquals("192.168.178.1", hosts.get(0));
        assertEquals("192.168.178.254", hosts.get(hosts.size() - 1));
        assertFalse(hosts.contains("192.168.178.58"));
        assertFalse(hosts.contains("192.168.178.0"));
        assertFalse(hosts.contains("192.168.178.255"));
    }

    @Test
    void rejectsInvalidAddresses() {
        for (String bad : new String[] {"", "192.168.1", "192.168.1.300", "a.b.c.d", "::1", "1.2.3.4.5"}) {
            assertThrows(IllegalArgumentException.class, () -> NetworkScanner.hostsToScan(bad), bad);
        }
    }

    /**
     * On Linux every 127.x.x.x address leads to this computer, so a server on one port is "found"
     * on 253 addresses at once. That lets us test the real scan without a second computer.
     */
    @Test
    void findsADeviceAndListsItOnlyOnce() throws IOException {
        Assumptions.assumeTrue(OsType.detect() == OsType.LINUX, "needs Linux loopback behaviour");
        try (PeerServer server = new PeerServer(0)) {
            CoreHandlers.register(server, new LocalIdentity(SERVER_ID, "Fake Laptop", OsType.LINUX, "127.0.0.1"));
            server.start();

            List<PeerInfo> reported = new CopyOnWriteArrayList<>();
            List<PeerInfo> result = new NetworkScanner(server.port())
                    .scan("127.0.0.1", "99999999-9999-9999-9999-999999999999", reported::add);

            assertEquals(1, result.size());
            assertEquals(SERVER_ID, result.get(0).deviceId());
            assertEquals("Fake Laptop", result.get(0).name());
            assertEquals(1, reported.size());
        }
    }

    @Test
    void doesNotListItself() throws IOException {
        Assumptions.assumeTrue(OsType.detect() == OsType.LINUX, "needs Linux loopback behaviour");
        try (PeerServer server = new PeerServer(0)) {
            CoreHandlers.register(server, new LocalIdentity(SERVER_ID, "Me", OsType.LINUX, "127.0.0.1"));
            server.start();
            List<PeerInfo> result = new NetworkScanner(server.port()).scan("127.0.0.1", SERVER_ID, null);
            assertTrue(result.isEmpty());
        }
    }

    @Test
    void findsNothingQuicklyWhenNobodyListens() throws IOException {
        int closedPort;
        try (PeerServer server = new PeerServer(0)) {
            server.start();
            closedPort = server.port();
        }
        long start = System.nanoTime();
        List<PeerInfo> result = new NetworkScanner(closedPort, 300, 300).scan("127.0.0.1", SERVER_ID, null);
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertTrue(result.isEmpty());
        assertTrue(millis < 8000, "took " + millis + " ms");
    }
}
