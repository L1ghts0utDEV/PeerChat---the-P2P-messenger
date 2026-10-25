package peerchat.net;

import org.junit.jupiter.api.Test;

import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatCipherTest {

    private static final byte[] KEY = HexFormat.of()
            .parseHex("327c09cbb3f3104d3d3d4fed6d860371d3e5f2b74e313dfaa8caed4e7491564e");
    private static final String MSG = "11111111-2222-3333-4444-555555555555";
    private static final String SENDER = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final String TEXT = "Hello, w\u00f6rld! \ud83d\ude00";

    private static byte[] counting12() {
        byte[] nonce = new byte[12];
        for (int i = 0; i < nonce.length; i++) nonce[i] = (byte) i;
        return nonce;
    }

    /** The same values are in PROTOCOL.md and were computed independently with Python, so other apps can check. */
    @Test
    void protocolTestVector() throws Exception {
        ChatCipher.Sealed sealed = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", TEXT, counting12());
        assertEquals("AAECAwQFBgcICQoL", sealed.nonce());
        assertEquals("D61W8A4d4msFHr9al3W2K5K9taszWLNoxNpTnpNnGAMvfWU", sealed.ciphertext());
        assertEquals("02-jWM5HblAwUSv7cGUJLFzmqKkzJ--_997ajG9T6Q4",
                Signing.sign(KEY, Protocol.CHATE, MSG, SENDER, "DIRECT", sealed.nonce(), sealed.ciphertext()));
        assertEquals(TEXT, ChatCipher.open(KEY, MSG, SENDER, "DIRECT", sealed.nonce(), sealed.ciphertext()));
    }

    @Test
    void roundTripKeepsEveryKindOfText() throws Exception {
        for (String text : new String[] {"hi", "line one\nline two\tTabbed", "\u00e4\u00f6\u00fc \u00df \u20ac \u4f60\u597d \ud83d\ude00\ud83d\ude80",
                "x".repeat(4000), "\ud83d\ude00".repeat(4000)}) {
            ChatCipher.Sealed sealed = ChatCipher.seal(KEY, MSG, SENDER, "EVERYONE", text);
            assertEquals(text, ChatCipher.open(KEY, MSG, SENDER, "EVERYONE", sealed.nonce(), sealed.ciphertext()));
        }
    }

    @Test
    void theCiphertextDoesNotContainTheText() {
        String text = "my secret plan for saturday";
        ChatCipher.Sealed sealed = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", text);
        assertFalse(sealed.ciphertext().contains("secret"));
        assertFalse(new String(Base64.getUrlDecoder().decode(sealed.ciphertext()),
                java.nio.charset.StandardCharsets.ISO_8859_1).contains("saturday"));
        // 12 byte nonce, text plus a 16 byte tag
        assertEquals(12, Base64.getUrlDecoder().decode(sealed.nonce()).length);
        assertEquals(text.length() + 16, Base64.getUrlDecoder().decode(sealed.ciphertext()).length);
    }

    @Test
    void everyMessageGetsANewNonceAndSoANewCiphertext() {
        ChatCipher.Sealed one = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", "same text");
        ChatCipher.Sealed two = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", "same text");
        assertNotEquals(one.nonce(), two.nonce());
        assertNotEquals(one.ciphertext(), two.ciphertext());
    }

    @Test
    void aWrongKeyCannotOpenIt() {
        ChatCipher.Sealed sealed = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", "hi");
        byte[] other = KEY.clone();
        other[0] ^= 1;
        assertThrows(GeneralSecurityException.class,
                () -> ChatCipher.open(other, MSG, SENDER, "DIRECT", sealed.nonce(), sealed.ciphertext()));
    }

    @Test
    void changingAnythingBreaksIt() {
        ChatCipher.Sealed sealed = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", "hello there");
        byte[] bytes = Base64.getUrlDecoder().decode(sealed.ciphertext());
        bytes[0] ^= 1;
        String flippedFirst = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        bytes[0] ^= 1;
        bytes[bytes.length - 1] ^= 1;
        String flippedTag = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        byte[] nonce = Base64.getUrlDecoder().decode(sealed.nonce());
        nonce[0] ^= 1;
        String otherNonce = Base64.getUrlEncoder().withoutPadding().encodeToString(nonce);

        assertThrows(GeneralSecurityException.class, () -> ChatCipher.open(KEY, MSG, SENDER, "DIRECT", sealed.nonce(), flippedFirst));
        assertThrows(GeneralSecurityException.class, () -> ChatCipher.open(KEY, MSG, SENDER, "DIRECT", sealed.nonce(), flippedTag));
        assertThrows(GeneralSecurityException.class, () -> ChatCipher.open(KEY, MSG, SENDER, "DIRECT", otherNonce, sealed.ciphertext()));
        // the ciphertext is bound to message ID, sender and scope, so it cannot be moved into another message
        assertThrows(GeneralSecurityException.class,
                () -> ChatCipher.open(KEY, MSG.replace('1', '2'), SENDER, "DIRECT", sealed.nonce(), sealed.ciphertext()));
        assertThrows(GeneralSecurityException.class,
                () -> ChatCipher.open(KEY, MSG, SENDER.replace('a', 'b'), "DIRECT", sealed.nonce(), sealed.ciphertext()));
        assertThrows(GeneralSecurityException.class,
                () -> ChatCipher.open(KEY, MSG, SENDER, "EVERYONE", sealed.nonce(), sealed.ciphertext()));
    }

    @Test
    void badEncodingsAndLengthsAreRefused() {
        ChatCipher.Sealed sealed = ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", "hi");
        for (String[] bad : new String[][] {
                {"not base64!", sealed.ciphertext()},
                {sealed.nonce(), "not base64!"},
                {"AAAA", sealed.ciphertext()},               // nonce too short
                {sealed.nonce(), ""},
                {sealed.nonce(), "AAAAAAAAAAAAAAAAAAAAAA"},  // only a tag, no text
                {"", ""}}) {
            assertThrows(GeneralSecurityException.class,
                    () -> ChatCipher.open(KEY, MSG, SENDER, "DIRECT", bad[0], bad[1]), String.join("|", bad));
        }
        assertThrows(IllegalArgumentException.class, () -> ChatCipher.seal(KEY, MSG, SENDER, "DIRECT", "hi", new byte[8]));
    }

    @Test
    void textThatIsNotValidUtf8IsRefusedEvenWithAValidTag() throws Exception {
        // a sender that encrypts broken bytes must not make us show replacement characters
        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        byte[] encKey = peerchat.core.Hmac.sha256(KEY, "HomeHub-enc-key-v1".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        byte[] nonce = counting12();
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(encKey, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, nonce));
        cipher.updateAAD(Signing.encode("CHATE", java.util.List.of(MSG, SENDER, "DIRECT")));
        byte[] broken = cipher.doFinal(new byte[] {(byte) 0xC3, (byte) 0x28, 'h', 'i'});
        String ct = Base64.getUrlEncoder().withoutPadding().encodeToString(broken);
        String n = Base64.getUrlEncoder().withoutPadding().encodeToString(nonce);
        assertThrows(GeneralSecurityException.class, () -> ChatCipher.open(KEY, MSG, SENDER, "DIRECT", n, ct));
        assertTrue(true);
    }
}
