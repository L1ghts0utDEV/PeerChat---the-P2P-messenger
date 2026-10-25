package peerchat.net;

import peerchat.core.Hmac;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * Signs and checks commands with the key two devices share after pairing. Only a paired device can produce a
 * valid signature, so a message that checks out really comes from that device.
 *
 * The signature is HMAC-SHA256 with a key derived from the pairing key: authKey = HMAC(pairingKey,
 * "HomeHub-auth-key-v1"). Its data is the command and then every argument that is signed (all arguments except
 * the signature itself), each as a 4-byte big-endian length followed by UTF-8 bytes. The result is sent as
 * base64url without padding, as the last argument of the command.
 */
public final class Signing {
    private Signing() {}

    private static final byte[] KEY_LABEL = "HomeHub-auth-key-v1".getBytes(StandardCharsets.US_ASCII);

    public static String sign(byte[] pairingKey, String command, String... fields) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac(pairingKey, command, List.of(fields)));
    }

    /** True if the signature is correct. Takes the same time whether it is almost right or completely wrong. */
    public static boolean verify(byte[] pairingKey, String command, List<String> fields, String signature) {
        if (pairingKey.length == 0) return false;
        String expected = Base64.getUrlEncoder().withoutPadding().encodeToString(mac(pairingKey, command, fields));
        return java.security.MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] mac(byte[] pairingKey, String command, List<String> fields) {
        byte[] authKey = Hmac.sha256(pairingKey, KEY_LABEL);
        return Hmac.sha256(authKey, encode(command, fields));
    }

    /** The command and then each field, every one as a 4-byte big-endian length plus UTF-8 bytes. */
    static byte[] encode(String command, List<String> fields) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            writeField(out, command);
            for (String field : fields) {
                writeField(out, field);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e); // cannot happen with an in-memory stream
        }
    }

    private static void writeField(DataOutputStream out, String text) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        out.writeInt(data.length);
        out.write(data);
    }
}
