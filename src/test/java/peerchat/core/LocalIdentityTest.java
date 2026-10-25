package peerchat.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalIdentityTest {

    @TempDir
    Path tempDir;

    @Test
    void deviceIdIsCreatedOnceAndKept() throws IOException {
        Path file = tempDir.resolve("data").resolve("identity");
        String first = LocalIdentity.loadOrCreateDeviceId(file);
        String second = LocalIdentity.loadOrCreateDeviceId(file);
        assertEquals(first, second);
        assertEquals(first, UUID.fromString(first).toString());
        assertTrue(Files.exists(file));
    }

    @Test
    void differentDataFoldersGetDifferentIds() throws IOException {
        String a = LocalIdentity.loadOrCreateDeviceId(tempDir.resolve("a/identity"));
        String b = LocalIdentity.loadOrCreateDeviceId(tempDir.resolve("b/identity"));
        assertNotEquals(a, b);
    }

    @Test
    void damagedIdFileIsReplacedWithValidId() throws IOException {
        Path file = tempDir.resolve("identity");
        Files.writeString(file, "this is not a uuid");
        String id = LocalIdentity.loadOrCreateDeviceId(file);
        assertEquals(id, UUID.fromString(id).toString());
        assertEquals(id, LocalIdentity.loadOrCreateDeviceId(file));
    }

    @Test
    void loadUsesNameOverrideAndPersistsId() throws IOException {
        AppConfig config = AppConfig.parse(new String[] {"--data-dir", tempDir.toString(), "--name", "Test-B"});
        LocalIdentity first = LocalIdentity.load(config);
        LocalIdentity second = LocalIdentity.load(config);
        assertEquals("Test-B", first.deviceName());
        assertEquals(first.deviceId(), second.deviceId());
    }

    @Test
    void virtualAdaptersAreRecognised() {
        for (String name : new String[] {"docker0", "virbr0", "veth1a2b3c", "br-1234abcd", "vEthernet (WSL)",
                "VMware Network Adapter VMnet8", "tailscale0", "tun0"}) {
            assertTrue(LocalIdentity.isVirtualName(name), name);
        }
        for (String name : new String[] {"enp5s0", "wlp3s0", "eth0", "wlan0", "Ethernet", "Wi-Fi",
                "Realtek PCIe GbE Family Controller", "Intel(R) Wi-Fi 6 AX201 160MHz"}) {
            assertFalse(LocalIdentity.isVirtualName(name), name);
        }
    }

    @Test
    void lanIpIsNullOrARealPrivateAddress() {
        String ip = LocalIdentity.detectLanIp();
        if (ip != null) {
            assertFalse(ip.startsWith("127."), ip);
            assertTrue(ip.startsWith("10.") || ip.startsWith("192.168.") || ip.matches("172\\.(1[6-9]|2\\d|3[01])\\..*"), ip);
        }
    }

    @Test
    void osParsingNeverThrows() {
        assertEquals(OsType.LINUX, OsType.parse("linux"));
        assertEquals(OsType.WINDOWS, OsType.parse(" WINDOWS "));
        assertEquals(OsType.UNKNOWN, OsType.parse("beos"));
        assertEquals(OsType.UNKNOWN, OsType.parse(null));
    }
}
