package peerchat.net;

import peerchat.core.OsType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PeerInfoTest {

    private static final String ID = "95f27195-18cf-4b0c-8800-0ca07541c823";

    @Test
    void readsAValidHello() throws Exception {
        PeerInfo info = PeerInfo.fromHello(Frame.of("HELLO", ID, "Laptop", "LINUX", "1"), "192.168.178.126");
        assertEquals(ID, info.deviceId());
        assertEquals("Laptop", info.name());
        assertEquals(OsType.LINUX, info.os());
        assertEquals("192.168.178.126", info.host());
        assertEquals(1, info.protocolVersion());
    }

    @Test
    void normalisesIdToLowerCase() throws Exception {
        PeerInfo info = PeerInfo.fromHello(Frame.of("HELLO", ID.toUpperCase(), "x", "LINUX", "1"), "h");
        assertEquals(ID, info.deviceId());
    }

    @Test
    void unknownOsBecomesUnknown() throws Exception {
        assertEquals(OsType.UNKNOWN, PeerInfo.fromHello(Frame.of("HELLO", ID, "x", "BEOS", "1"), "h").os());
    }

    @Test
    void errorReplyBecomesException() {
        ProtocolException e = assertThrows(ProtocolException.class,
                () -> PeerInfo.fromHello(Frame.error("BUSY", "Too many connections"), "h"));
        assertEquals(true, e.getMessage().contains("BUSY"));
    }

    @Test
    void rejectsMalformedHellos() {
        assertThrows(ProtocolException.class, () -> PeerInfo.fromHello(Frame.of("WHOAMI"), "h"));
        assertThrows(ProtocolException.class, () -> PeerInfo.fromHello(Frame.of("HELLO", ID, "x"), "h"));
        assertThrows(ProtocolException.class, () -> PeerInfo.fromHello(Frame.of("HELLO", "1-1-1-1-1", "x", "LINUX", "1"), "h"));
        assertThrows(ProtocolException.class, () -> PeerInfo.fromHello(Frame.of("HELLO", ID, "x", "LINUX", "one"), "h"));
    }

    @Test
    void namesAreCleaned() {
        assertEquals("Unknown device", PeerInfo.cleanName(""));
        assertEquals("Unknown device", PeerInfo.cleanName("  \n\t "));
        assertEquals("Evilname", PeerInfo.cleanName("Evil\u0000\u001bname"));
        assertEquals("a".repeat(64), PeerInfo.cleanName("a".repeat(500)));
        assertEquals("😀".repeat(64), PeerInfo.cleanName("😀".repeat(100)));
        assertEquals("Armaan's PC", PeerInfo.cleanName("  Armaan's PC  "));
    }
}
