package peerchat.net;

import peerchat.core.Hmac;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;

/**
 * Encrypts and decrypts the text of a chat message (the CHATE command), so that someone listening on the
 * network cannot read it.
 *
 * Algorithm: AES-256-GCM with a 12 byte random nonce and a 16 byte tag. The key is derived from the pairing key:
 * encKey = HMAC(pairingKey, "HomeHub-enc-key-v1"). This is a different key from the one used for signatures.
 * The associated data (authenticated, not encrypted) is the command, message ID, sender ID and scope, each as a
 * 4-byte big-endian length plus UTF-8 bytes, so a ciphertext cannot be moved into another message.
 * The ciphertext sent is the encrypted text followed by the tag. Nonce and ciphertext are sent as base64url
 * without padding.
 */
public final class ChatCipher {
    private ChatCipher() {}

    public static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;
    private static final byte[] KEY_LABEL = "HomeHub-enc-key-v1".getBytes(StandardCharsets.US_ASCII);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** What goes on the wire for one message: nonce and ciphertext, both base64url without padding. */
    public record Sealed(String nonce, String ciphertext) {}

    /** Encrypts with a fresh random nonce. Never reuse a nonce with the same key. */
    public static Sealed seal(byte[] pairingKey, String msgId, String senderId, String scope, String text) {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        return seal(pairingKey, msgId, senderId, scope, text, nonce);
    }

    /** Encrypts with the given nonce. Only for test vectors; real messages use the random version. */
    public static Sealed seal(byte[] pairingKey, String msgId, String senderId, String scope, String text,
                              byte[] nonce) {
        if (nonce.length != NONCE_BYTES) throw new IllegalArgumentException("The nonce must be 12 bytes");
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(pairingKey), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(associatedData(msgId, senderId, scope));
            byte[] encrypted = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            return new Sealed(base64(nonce), base64(encrypted));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM is not available", e);
        }
    }

    /**
     * Decrypts and checks the tag.
     *
     * @throws GeneralSecurityException if anything is wrong: bad encoding, wrong length, wrong key, changed data,
     *                                  or text that is not valid UTF-8
     */
    public static String open(byte[] pairingKey, String msgId, String senderId, String scope, String nonce,
                              String ciphertext) throws GeneralSecurityException {
        byte[] nonceBytes;
        byte[] encrypted;
        try {
            nonceBytes = Base64.getUrlDecoder().decode(nonce);
            encrypted = Base64.getUrlDecoder().decode(ciphertext);
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("Not valid base64url");
        }
        if (nonceBytes.length != NONCE_BYTES) throw new GeneralSecurityException("Wrong nonce length");
        if (encrypted.length <= TAG_BYTES) throw new GeneralSecurityException("Ciphertext too short");

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(pairingKey), new GCMParameterSpec(TAG_BITS, nonceBytes));
        cipher.updateAAD(associatedData(msgId, senderId, scope));
        byte[] plain = cipher.doFinal(encrypted); // throws AEADBadTagException if anything changed
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(plain)).toString();
        } catch (CharacterCodingException e) {
            throw new GeneralSecurityException("Text is not valid UTF-8");
        }
    }

    private static SecretKeySpec key(byte[] pairingKey) {
        return new SecretKeySpec(Hmac.sha256(pairingKey, KEY_LABEL), "AES");
    }

    private static byte[] associatedData(String msgId, String senderId, String scope) {
        return Signing.encode("CHATE", List.of(msgId, senderId, scope));
    }

    private static String base64(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }
}
