package peerchat.core;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;

/** HMAC-SHA256, used for pairing proofs and for signing messages. */
public final class Hmac {
    private Hmac() {}

    /** HMAC-SHA256 of the given parts, fed in order. The key must not be empty. */
    public static byte[] sha256(byte[] key, byte[]... parts) {
        if (key.length == 0) throw new IllegalArgumentException("HMAC key must not be empty");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            for (byte[] part : parts) {
                mac.update(part);
            }
            return mac.doFinal();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC is not available", e);
        }
    }
}
