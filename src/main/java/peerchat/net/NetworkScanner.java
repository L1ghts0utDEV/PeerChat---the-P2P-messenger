package peerchat.net;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Finds other PeerChat devices by asking every address of the local /24 network "WHOAMI".
 * Devices are identified by their device ID, so one device with several addresses is listed once.
 */
public final class NetworkScanner {

    private final int port;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public NetworkScanner(int port) {
        this(port, Protocol.SCAN_CONNECT_TIMEOUT_MS, Protocol.SCAN_READ_TIMEOUT_MS);
    }

    public NetworkScanner(int port, int connectTimeoutMs, int readTimeoutMs) {
        this.port = port;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
    }

    /** All addresses a.b.c.1 to a.b.c.254 of the network around localIp, except localIp itself. */
    public static List<String> hostsToScan(String localIp) {
        String[] parts = localIp.split("\\.");
        if (parts.length != 4) throw new IllegalArgumentException("Not an IPv4 address: " + localIp);
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                octets[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Not an IPv4 address: " + localIp);
            }
            if (octets[i] < 0 || octets[i] > 255) throw new IllegalArgumentException("Not an IPv4 address: " + localIp);
        }
        String prefix = octets[0] + "." + octets[1] + "." + octets[2] + ".";
        List<String> hosts = new ArrayList<>(253);
        for (int last = 1; last <= 254; last++) {
            if (last != octets[3]) hosts.add(prefix + last);
        }
        return hosts;
    }

    /**
     * Scans the network and blocks until every address has been tried (about 2 seconds at most).
     * Call it from a background thread, never from the window's event thread.
     *
     * @param localIp       this device's own address, which decides which network is scanned
     * @param ownDeviceId   this device's ID, so it does not list itself
     * @param onFound       called once per device as soon as it answers (may be called from several threads); can be null
     * @return the devices found, ordered by address
     */
    public List<PeerInfo> scan(String localIp, String ownDeviceId, Consumer<PeerInfo> onFound) {
        Map<String, PeerInfo> found = new ConcurrentHashMap<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String host : hostsToScan(localIp)) {
                pool.execute(() -> probe(host, ownDeviceId, found, onFound));
            }
        } // closing the pool waits until all probes are finished
        List<PeerInfo> result = new ArrayList<>(found.values());
        result.sort(Comparator.comparingLong(info -> addressNumber(info.host())));
        return result;
    }

    private void probe(String host, String ownDeviceId, Map<String, PeerInfo> found, Consumer<PeerInfo> onFound) {
        try {
            PeerInfo info = PeerClient.whoAmI(host, port, connectTimeoutMs, readTimeoutMs);
            if (info.deviceId().equals(ownDeviceId)) return;
            if (found.putIfAbsent(info.deviceId(), info) == null && onFound != null) {
                onFound.accept(info);
            }
        } catch (IOException ignored) {
            // nobody there, port closed, or not a PeerChat device
        }
    }

    private static long addressNumber(String host) {
        long value = 0;
        for (String part : host.split("\\.")) {
            value = value * 256 + Integer.parseInt(part);
        }
        return value;
    }
}
