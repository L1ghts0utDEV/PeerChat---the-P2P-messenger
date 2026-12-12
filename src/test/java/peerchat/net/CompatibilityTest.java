package peerchat.net;

import peerchat.core.OsType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of "Compatibility between versions" in PROTOCOL.md. The lines below are copied from there. */
class CompatibilityTest {

    private static final String ID = "95f27195-18cf-4b0c-8800-0ca07541c823";
    private static final String HELLO_070 = "HELLO " + ID + " Laptop LINUX 1";

    @Test
    void theProtocolVersionStaysOneForAll1xVersions() {
        assertEquals(1, Protocol.VERSION);
    }

    @Test
    void aHelloFromVersion070IsUnderstood() throws Exception {
        PeerInfo info = PeerInfo.fromHello(Frame.parse(HELLO_070), "192.168.178.126");
        assertEquals(ID, info.deviceId());
        assertEquals("Laptop", info.name());
        assertEquals(OsType.LINUX, info.os());
        assertEquals(1, info.protocolVersion());
    }

    @Test
    void aFieldAddedAtTheEndOfHelloIsIgnored() throws Exception {
        PeerInfo plain = PeerInfo.fromHello(Frame.parse(HELLO_070), "h");
        PeerInfo longer = PeerInfo.fromHello(Frame.parse(HELLO_070 + " 1.0.0"), "h");
        assertEquals(plain, longer);
        PeerInfo muchLonger = PeerInfo.fromHello(Frame.parse(HELLO_070 + " 1.0.0 something%20else"), "h");
        assertEquals(plain, muchLonger);
    }

    @Test
    void anUnknownCommandAnswerIsRecognised() throws Exception {
        Frame unknown = Frame.parse("ERROR UNKNOWN_COMMAND CHATE");
        assertTrue(unknown.isError(Protocol.ERR_UNKNOWN_COMMAND));
        assertFalse(unknown.isError(Protocol.ERR_BUSY));
        assertFalse(Frame.parse(HELLO_070).isError(Protocol.ERR_UNKNOWN_COMMAND));
        assertFalse(Frame.of(Protocol.ERROR).isError(Protocol.ERR_UNKNOWN_COMMAND), "an ERROR without a code is no match");
    }
}
