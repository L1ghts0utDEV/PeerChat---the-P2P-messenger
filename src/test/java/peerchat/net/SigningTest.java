package peerchat.net;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SigningTest {

    private static final byte[] KEY = java.util.HexFormat.of()
            .parseHex("327c09cbb3f3104d3d3d4fed6d860371d3e5f2b74e313dfaa8caed4e7491564e");
    private static final String MSG = "11111111-2222-3333-4444-555555555555";
    private static final String SENDER = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";

    /** The same values are in PROTOCOL.md and were re-computed independently, so other apps can check themselves. */
    @Test
    void protocolTestVector() {
        assertEquals("oGBvuryRVmB6TTp6GvoGBBI3g9-FBUa2tQc1_HGoAns",
                Signing.sign(KEY, "CHAT", MSG, SENDER, "DIRECT", "Hello, w\u00f6rld! \ud83d\ude00"));
        assertEquals("-ZlxvWOZ_PYGEyLEGsZNIDENWImfBfOZ1_w_LRvur6k", Signing.sign(KEY, "UNPAIR", SENDER));
    }

    @Test
    void aCorrectSignatureIsAccepted() {
        String signature = Signing.sign(KEY, "CHAT", MSG, SENDER, "DIRECT", "hi");
        assertTrue(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER, "DIRECT", "hi"), signature));
        assertTrue(signature.matches("[A-Za-z0-9_-]{43}"));
    }

    @Test
    void changingAnythingBreaksTheSignature() {
        String signature = Signing.sign(KEY, "CHAT", MSG, SENDER, "DIRECT", "hi");
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER, "DIRECT", "hj"), signature));
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER, "EVERYONE", "hi"), signature));
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG.replace('1', '2'), SENDER, "DIRECT", "hi"), signature));
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER.replace('a', 'b'), "DIRECT", "hi"), signature));
        assertFalse(Signing.verify(KEY, "UNPAIR", List.of(MSG, SENDER, "DIRECT", "hi"), signature));
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER, "DIRECT"), signature));
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER, "DIRECT", "hi", ""), signature));
    }

    @Test
    void aDifferentKeyCannotSign() {
        byte[] other = KEY.clone();
        other[0] ^= 1;
        String forged = Signing.sign(other, "CHAT", MSG, SENDER, "DIRECT", "hi");
        assertFalse(Signing.verify(KEY, "CHAT", List.of(MSG, SENDER, "DIRECT", "hi"), forged));
    }

    @Test
    void movingTextBetweenFieldsChangesTheSignature() {
        assertNotEquals(Signing.sign(KEY, "CHAT", "ab", "c"), Signing.sign(KEY, "CHAT", "a", "bc"));
        assertNotEquals(Signing.sign(KEY, "CHAT", "a", ""), Signing.sign(KEY, "CHAT", "a"));
    }

    @Test
    void garbageAndEmptySignaturesAreRefused() {
        assertFalse(Signing.verify(KEY, "UNPAIR", List.of(SENDER), ""));
        assertFalse(Signing.verify(KEY, "UNPAIR", List.of(SENDER), "AAAA"));
        assertFalse(Signing.verify(KEY, "UNPAIR", List.of(SENDER), "x".repeat(500)));
    }

    @Test
    void anEmptyKeyNeverVerifies() {
        assertFalse(Signing.verify(new byte[0], "UNPAIR", List.of(SENDER), "whatever"));
    }
}
