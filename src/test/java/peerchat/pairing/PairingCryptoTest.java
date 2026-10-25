package peerchat.pairing;

import peerchat.net.ProtocolException;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PairingCryptoTest {

    private static final String A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final String B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";

    @Test
    void publicKeyRoundTrips() throws Exception {
        KeyPair pair = PairingCrypto.generateKeyPair();
        String text = PairingCrypto.encodePublicKey(pair.getPublic());
        assertEquals(pair.getPublic(), PairingCrypto.decodePublicKey(text));
        assertTrue(text.matches("[A-Za-z0-9_-]+"), "must be safe to send without escaping");
    }

    @Test
    void garbageKeysAreRefused() {
        for (String bad : new String[] {"", "A", "AAAA", "not base64 !!!", "x".repeat(300),
                Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[91])}) {
            assertThrows(ProtocolException.class, () -> PairingCrypto.decodePublicKey(bad), bad);
        }
    }

    @Test
    void keyFromAnotherCurveIsRefused() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp384r1"));
        String text = PairingCrypto.encodePublicKey(generator.generateKeyPair().getPublic());
        assertThrows(ProtocolException.class, () -> PairingCrypto.decodePublicKey(text));
    }

    @Test
    void pointNotOnTheCurveIsRefused() {
        byte[] der = PairingCrypto.generateKeyPair().getPublic().getEncoded();
        der[der.length - 1] ^= 0x01; // changes the last byte of the Y coordinate
        String text = Base64.getUrlEncoder().withoutPadding().encodeToString(der);
        assertThrows(ProtocolException.class, () -> PairingCrypto.decodePublicKey(text));
    }

    @Test
    void bothSidesGetTheSameSecretCodeAndKey() throws Exception {
        KeyPair a = PairingCrypto.generateKeyPair();
        KeyPair b = PairingCrypto.generateKeyPair();
        String keyA = PairingCrypto.encodePublicKey(a.getPublic());
        String keyB = PairingCrypto.encodePublicKey(b.getPublic());

        byte[] secretA = PairingCrypto.sharedSecret(a.getPrivate(), PairingCrypto.decodePublicKey(keyB));
        byte[] secretB = PairingCrypto.sharedSecret(b.getPrivate(), PairingCrypto.decodePublicKey(keyA));
        assertArrayEquals(secretA, secretB);

        byte[] transcript = PairingCrypto.transcript(A, B, keyA, keyB, 8888);
        assertEquals(PairingCrypto.code(secretA, transcript), PairingCrypto.code(secretB, transcript));
        assertArrayEquals(PairingCrypto.pairingKey(secretA, transcript), PairingCrypto.pairingKey(secretB, transcript));
        assertEquals(32, PairingCrypto.pairingKey(secretA, transcript).length);
    }

    @Test
    void codeIsAlwaysSixDigits() {
        byte[] transcript = PairingCrypto.transcript(A, B, "k1", "k2", 8888);
        for (int i = 0; i < 300; i++) {
            byte[] secret = new byte[32];
            new java.security.SecureRandom().nextBytes(secret);
            assertTrue(PairingCrypto.code(secret, transcript).matches("\\d{6}"));
        }
    }

    @Test
    void codesLookRandom() {
        byte[] transcript = PairingCrypto.transcript(A, B, "k1", "k2", 8888);
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            byte[] secret = new byte[32];
            new java.security.SecureRandom().nextBytes(secret);
            codes.add(PairingCrypto.code(secret, transcript));
        }
        assertTrue(codes.size() > 290, "only " + codes.size() + " different codes in 300 tries");
    }

    @Test
    void aManInTheMiddleEndsUpWithDifferentCodes() throws Exception {
        KeyPair a = PairingCrypto.generateKeyPair();
        KeyPair b = PairingCrypto.generateKeyPair();
        KeyPair mallory = PairingCrypto.generateKeyPair();
        String keyA = PairingCrypto.encodePublicKey(a.getPublic());
        String keyB = PairingCrypto.encodePublicKey(b.getPublic());
        String keyM = PairingCrypto.encodePublicKey(mallory.getPublic());

        // A talks to Mallory (who pretends to be B); Mallory talks to B (pretending to be A)
        byte[] secretAM = PairingCrypto.sharedSecret(a.getPrivate(), mallory.getPublic());
        String codeSeenByA = PairingCrypto.code(secretAM, PairingCrypto.transcript(A, B, keyA, keyM, 8888));
        byte[] secretMB = PairingCrypto.sharedSecret(b.getPrivate(), mallory.getPublic());
        String codeSeenByB = PairingCrypto.code(secretMB, PairingCrypto.transcript(A, B, keyM, keyB, 8888));

        assertNotEquals(codeSeenByA, codeSeenByB, "codes must differ when someone is in the middle");
    }

    @Test
    void transcriptDependsOnEveryField() {
        byte[] base = PairingCrypto.transcript(A, B, "k1", "k2", 8888);
        assertFalse(Arrays.equals(base, PairingCrypto.transcript(B, A, "k1", "k2", 8888)));
        assertFalse(Arrays.equals(base, PairingCrypto.transcript(A, B, "k1x", "k2", 8888)));
        assertFalse(Arrays.equals(base, PairingCrypto.transcript(A, B, "k1", "k2x", 8888)));
        // fields are length-prefixed, so moving a character between fields changes the result
        assertFalse(Arrays.equals(PairingCrypto.transcript(A, B, "ab", "c", 8888), PairingCrypto.transcript(A, B, "a", "bc", 8888)));
        // the requester's port is part of what both devices vouch for
        assertFalse(Arrays.equals(base, PairingCrypto.transcript(A, B, "k1", "k2", 8889)));
    }

    @Test
    void proofsDependOnLabelCodeAndKey() {
        byte[] key = new byte[32];
        String confirm = PairingCrypto.proof(key, "confirm", "123456", A, B);
        assertEquals(confirm, PairingCrypto.proof(key, "confirm", "123456", A, B));
        assertNotEquals(confirm, PairingCrypto.proof(key, "accepted", "123456", A, B));
        assertNotEquals(confirm, PairingCrypto.proof(key, "confirm", "123457", A, B));
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        assertNotEquals(confirm, PairingCrypto.proof(otherKey, "confirm", "123456", A, B));
        assertTrue(confirm.matches("[A-Za-z0-9_-]{43}"));
    }

    /** The same values are written in PROTOCOL.md and were re-computed independently, so other apps can check themselves. */
    @Test
    void protocolTestVector() {
        byte[] secret = new byte[32];
        for (int i = 0; i < 32; i++) secret[i] = (byte) i;
        byte[] transcript = PairingCrypto.transcript(A, B, "KEY-A", "KEY-B", 8888);
        byte[] key = PairingCrypto.pairingKey(secret, transcript);
        String code = PairingCrypto.code(secret, transcript);

        assertEquals("000f486f6d654875622d706169722d7631002461616161616161612d616161612d616161612d616161612d6161616161616161"
                + "61616161002462626262626262622d626262622d626262622d626262622d62626262626262626262626200054b45592d4100054b45592d42000438383838",
                java.util.HexFormat.of().formatHex(transcript));
        assertEquals("327c09cbb3f3104d3d3d4fed6d860371d3e5f2b74e313dfaa8caed4e7491564e", java.util.HexFormat.of().formatHex(key));
        assertEquals("156794", code);
        assertEquals("kRe1wP2Pi8ZjO4YwTVPCOsYT_FVX7yWFwuzPYKtWucI", PairingCrypto.proof(key, "confirm", code, A, B));
        assertEquals("BguERe3uAxjnQy_XNsY7DM0h7rVwGtrJqY61I9mcG_g", PairingCrypto.proof(key, "accepted", code, A, B));
    }

    @Test
    void constantTimeEqualsWorks() {
        assertTrue(PairingCrypto.constantTimeEquals("abc", "abc"));
        assertFalse(PairingCrypto.constantTimeEquals("abc", "abd"));
        assertFalse(PairingCrypto.constantTimeEquals("abc", "ab"));
    }
}
