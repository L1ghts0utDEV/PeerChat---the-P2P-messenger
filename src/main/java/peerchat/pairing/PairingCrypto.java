package peerchat.pairing;

import peerchat.core.Hmac;
import peerchat.net.ProtocolException;

import javax.crypto.KeyAgreement;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.EllipticCurve;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * All cryptography of the pairing handshake, in one place. Uses only standard Java classes
 * (EC P-256 key agreement and HMAC-SHA256), which Android has as well.
 *
 * How pairing works:
 * 1. Both devices create a throw-away key pair and swap the public halves.
 * 2. Each computes the same shared secret from its own private key and the other's public key.
 * 3. From that secret and the whole conversation (the "transcript") each derives the same 6-digit code
 *    and the same 32-byte pairing key. The code is never sent over the network: the receiving device
 *    shows it, the user types it on the other device, which compares it with its own result.
 * 4. If someone sits in the middle, the two devices hold different secrets and the codes differ.
 */
public final class PairingCrypto {
    private PairingCrypto() {}

    private static final String PROTOCOL_LABEL = "HomeHub-pair-v1";
    private static final int MAX_KEY_TEXT_LENGTH = 200;
    private static final ECParameterSpec P256 = loadP256();

    private static ECParameterSpec loadP256() {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            return parameters.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** A new throw-away P-256 key pair. */
    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("EC key generation is not available", e);
        }
    }

    /** The public key as sent over the network: X.509 DER bytes, base64url without padding. */
    public static String encodePublicKey(PublicKey key) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(key.getEncoded());
    }

    /** Reads a public key received from another device. Anything that is not a valid P-256 point is refused. */
    public static PublicKey decodePublicKey(String text) throws ProtocolException {
        if (text.isEmpty() || text.length() > MAX_KEY_TEXT_LENGTH) {
            throw new ProtocolException("Invalid public key");
        }
        byte[] der;
        try {
            der = Base64.getUrlDecoder().decode(text);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("Invalid public key");
        }
        PublicKey key;
        try {
            key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
        } catch (GeneralSecurityException e) {
            throw new ProtocolException("Invalid public key", e);
        }
        if (!(key instanceof ECPublicKey ec) || !isP256(ec.getParams()) || !isOnCurve(ec.getW())) {
            throw new ProtocolException("Invalid public key");
        }
        return key;
    }

    private static boolean isP256(ECParameterSpec spec) {
        return spec.getCurve().equals(P256.getCurve())
                && spec.getGenerator().equals(P256.getGenerator())
                && spec.getOrder().equals(P256.getOrder())
                && spec.getCofactor() == P256.getCofactor();
    }

    /** Checks y^2 = x^3 + ax + b (mod p), which protects against specially crafted keys. */
    private static boolean isOnCurve(ECPoint point) {
        if (point.equals(ECPoint.POINT_INFINITY)) return false;
        EllipticCurve curve = P256.getCurve();
        BigInteger p = ((ECFieldFp) curve.getField()).getP();
        BigInteger x = point.getAffineX();
        BigInteger y = point.getAffineY();
        if (x.signum() < 0 || y.signum() < 0 || x.compareTo(p) >= 0 || y.compareTo(p) >= 0) return false;
        BigInteger left = y.multiply(y).mod(p);
        BigInteger right = x.pow(3).add(curve.getA().multiply(x)).add(curve.getB()).mod(p);
        return left.equals(right);
    }

    /** The raw shared secret (32 bytes) of our private key and the other side's public key. */
    public static byte[] sharedSecret(PrivateKey own, PublicKey theirs) {
        try {
            KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
            agreement.init(own);
            agreement.doPhase(theirs, true);
            return agreement.generateSecret();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Key agreement failed", e);
        }
    }

    /**
     * The record of who talked to whom with which keys. Six fields, each as a 2-byte length (big endian)
     * followed by UTF-8 bytes: the label "HomeHub-pair-v1", requester ID, responder ID, requester public key
     * text, responder public key text, and the requester's listening port as decimal text. IDs are lower case;
     * key texts are exactly as sent over the network.
     */
    public static byte[] transcript(String requesterId, String responderId, String requesterKey,
                                    String responderKey, int requesterPort) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            for (String field : new String[] {PROTOCOL_LABEL, requesterId, responderId, requesterKey, responderKey,
                    String.valueOf(requesterPort)}) {
                byte[] data = field.getBytes(StandardCharsets.UTF_8);
                out.writeShort(data.length);
                out.write(data);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e); // cannot happen with an in-memory stream
        }
    }

    /** HMAC-SHA256(key = shared secret, data = "key" + transcript): the 32-byte key the two devices keep. */
    public static byte[] pairingKey(byte[] sharedSecret, byte[] transcript) {
        return hmac(sharedSecret, "key".getBytes(StandardCharsets.US_ASCII), transcript);
    }

    /**
     * The 6-digit code: HMAC-SHA256(key = shared secret, data = "code" + transcript), first 4 bytes as an
     * unsigned number, modulo 1 000 000, padded with zeros to 6 digits.
     */
    public static String code(byte[] sharedSecret, byte[] transcript) {
        byte[] mac = hmac(sharedSecret, "code".getBytes(StandardCharsets.US_ASCII), transcript);
        long value = Integer.toUnsignedLong(ByteBuffer.wrap(mac, 0, 4).getInt());
        return String.format("%06d", value % 1_000_000);
    }

    /**
     * Proof that a device knows the pairing key and the code:
     * base64url(HMAC-SHA256(key = pairing key, data = label|code|requesterId|responderId)).
     * The requester sends label "confirm", the responder answers with label "accepted".
     */
    public static String proof(byte[] pairingKey, String label, String code, String requesterId, String responderId) {
        String text = label + "|" + code + "|" + requesterId + "|" + responderId;
        byte[] mac = hmac(pairingKey, text.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac);
    }

    /** Compares two texts without stopping at the first difference. */
    public static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] hmac(byte[] key, byte[]... parts) {
        return Hmac.sha256(key, parts);
    }
}
