package peerchat.net;

import org.junit.jupiter.api.Test;

import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The test vectors printed in PROTOCOL.md for the presence and locate commands (computed independently in Python). */
class PresenceVectorsTest {
    private static final byte[] KEY = HexFormat.of().parseHex(
            "327c09cbb3f3104d3d3d4fed6d860371d3e5f2b74e313dfaa8caed4e7491564e");
    private static final String ID_A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final String ID_B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";

    @Test
    void signaturesMatchTheDocument() {
        assertEquals("RZpSWXNdA0NVrC5bTR2tmWmqQuL94n_BkS-r509MSa4",
                Signing.sign(KEY, Protocol.PRESENCE, ID_A, "ONLINE", "1700000000000"));
        assertEquals("ps_rhjkg5MHPNxz1wuQbqAM9kFBwHIqmOLH5Y9rvfiM",
                Signing.sign(KEY, Protocol.PRESENCE_QUERY, ID_B));
        assertEquals("-8vfMm1yeKgGk5v4IiuoyocioW0BeJFAI1qhX0ybRWY",
                Signing.sign(KEY, Protocol.LOCATE, ID_B, "bm9uY2UtMTIzNDU2Nzg"));
        assertEquals("_otE61BS1jO28GEfu9MR5DSGtRhmCnjvw5NkhWT8jwU",
                Signing.sign(KEY, Protocol.LOCATE_OK, ID_A, "bm9uY2UtMTIzNDU2Nzg", "Laptop", "LINUX", "1"));
    }
}
