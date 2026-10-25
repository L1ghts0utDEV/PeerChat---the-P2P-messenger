package peerchat.core;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Who this device is: a permanent unique ID, a display name, the OS and the LAN address.
 *
 * @param deviceId   random UUID, created once and stored in the data folder
 * @param deviceName name shown to other devices
 * @param os         operating system of this device
 * @param lanIp      IPv4 address in the home network, or null if the device has no LAN connection
 */
public record LocalIdentity(String deviceId, String deviceName, OsType os, String lanIp) {

    public static LocalIdentity load(AppConfig config) throws IOException {
        String id = loadOrCreateDeviceId(config.identityFile());
        String name = config.nameOverride() != null ? config.nameOverride() : detectDeviceName();
        return new LocalIdentity(id, name, OsType.detect(), detectLanIp());
    }

    /**
     * Reads the device ID from the file, or creates and saves a new one if there is none.
     * The ID must survive restarts, otherwise every pairing would break on the next launch.
     */
    static String loadOrCreateDeviceId(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (Files.exists(file)) {
            String text = Files.readString(file).trim();
            try {
                return UUID.fromString(text).toString();
            } catch (IllegalArgumentException e) {
                // File is damaged: fall through and create a fresh ID
            }
        }
        String id = UUID.randomUUID().toString();
        Files.writeString(file, id + System.lineSeparator());
        return id;
    }

    static String detectDeviceName() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank()) return host;
        } catch (UnknownHostException ignored) {
            // try the next source
        }
        String env = System.getenv("COMPUTERNAME");
        if (env != null && !env.isBlank()) return env;
        return "PeerChat-Device";
    }

    /**
     * Finds this device's address in the home network (10.x, 172.16-31.x or 192.168.x).
     * InetAddress.getLocalHost() is not used because on Linux it often returns 127.x.
     * Docker, VM and VPN adapters are skipped. If several addresses remain, the one the
     * operating system would use to reach the outside is preferred.
     */
    public static String detectLanIp() {
        List<Inet4Address> candidates = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) return null;
            for (NetworkInterface nif : Collections.list(interfaces)) {
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) continue;
                if (isVirtualName(nif.getName()) || isVirtualName(nif.getDisplayName())) continue;
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (addr instanceof Inet4Address v4 && v4.isSiteLocalAddress()) {
                        candidates.add(v4);
                    }
                }
            }
        } catch (SocketException e) {
            return null;
        }
        if (candidates.isEmpty()) return null;

        InetAddress routed = routedAddress();
        for (Inet4Address candidate : candidates) {
            if (candidate.equals(routed)) return candidate.getHostAddress();
        }
        return candidates.get(0).getHostAddress();
    }

    /** Asks the OS which local address it would use to reach the internet. No packet is sent. */
    private static InetAddress routedAddress() {
        try (DatagramSocket socket = new DatagramSocket()) {
            // 192.0.2.1 is a reserved documentation address; connecting a UDP socket only picks a route
            socket.connect(InetAddress.getByAddress(new byte[] {(byte) 192, 0, 2, 1}), 9);
            return socket.getLocalAddress();
        } catch (IOException e) {
            return null;
        }
    }

    private static final List<String> VIRTUAL_MARKERS = List.of(
            "docker", "veth", "virbr", "br-", "vmnet", "vmware", "virtual", "vboxnet", "hyper-v",
            "wsl", "tailscale", "zerotier", "tun", "tap", "bluetooth", "loopback");

    /** True for adapters that are not the real home network (containers, VMs, VPNs). */
    static boolean isVirtualName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String marker : VIRTUAL_MARKERS) {
            if (lower.contains(marker)) return true;
        }
        return false;
    }
}
