package peerchat.dbus;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Writes values in the (little-endian) binary format of D-Bus, with all the padding the format asks for. Positions
 * count from the start of the message, which is why a message is written in one buffer.
 *
 * <p>Java values per type: y, n, q, i, u, x, t = any Number; b = Boolean; s, o, g = String; v = {@link Variant};
 * arrays = List (byte[] for "ay", Map for dictionaries); structs = List.
 */
public final class DBusWriter {
    private byte[] data = new byte[256];
    private int size;

    public int size() {
        return size;
    }

    void put(int value) {
        if (size == data.length) data = Arrays.copyOf(data, size * 2);
        data[size++] = (byte) value;
    }

    void bytes(byte[] values) {
        for (byte value : values) put(value);
    }

    public void align(int boundary) {
        while (size % boundary != 0) put(0);
    }

    private void u16(long value) {
        align(2);
        put((int) value);
        put((int) (value >> 8));
    }

    private void u32(long value) {
        align(4);
        for (int i = 0; i < 4; i++) put((int) (value >> (8 * i)));
    }

    private void u64(long value) {
        align(8);
        for (int i = 0; i < 8; i++) put((int) (value >> (8 * i)));
    }

    private void patchU32(int position, long value) {
        for (int i = 0; i < 4; i++) data[position + i] = (byte) (value >> (8 * i));
    }

    private void string(String text) {
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        u32(encoded.length);
        bytes(encoded);
        put(0);
    }

    private void signature(String text) {
        if (text.length() > 255) throw new IllegalArgumentException("signature too long");
        put(text.length());
        bytes(text.getBytes(StandardCharsets.US_ASCII));
        put(0);
    }

    /** Writes one value of the given complete type. */
    public void write(String type, Object value) {
        switch (type.charAt(0)) {
            case 'y' -> put(((Number) value).intValue());
            case 'b' -> u32(((Boolean) value) ? 1 : 0);
            case 'n', 'q' -> u16(((Number) value).longValue());
            case 'i', 'u' -> u32(((Number) value).longValue());
            case 'x', 't' -> u64(((Number) value).longValue());
            case 'd' -> u64(Double.doubleToRawLongBits(((Number) value).doubleValue()));
            case 's', 'o' -> string((String) value);
            case 'g' -> signature((String) value);
            case 'v' -> {
                Variant variant = (Variant) value;
                if (Signatures.end(variant.signature(), 0) != variant.signature().length()) {
                    throw new IllegalArgumentException("a variant holds exactly one value: " + variant.signature());
                }
                signature(variant.signature());
                write(variant.signature(), variant.value());
            }
            case 'a' -> array(type.substring(1), value);
            case '(' -> {
                align(8);
                List<String> inner = Signatures.split(type.substring(1, type.length() - 1));
                List<?> fields = (List<?>) value;
                if (fields.size() != inner.size()) throw new IllegalArgumentException("wrong number of struct fields for " + type);
                for (int i = 0; i < inner.size(); i++) write(inner.get(i), fields.get(i));
            }
            case '{' -> {
                align(8);
                List<String> inner = Signatures.split(type.substring(1, type.length() - 1));
                Map.Entry<?, ?> entry = (Map.Entry<?, ?>) value;
                write(inner.get(0), entry.getKey());
                write(inner.get(1), entry.getValue());
            }
            default -> throw new IllegalArgumentException("unsupported D-Bus type: " + type);
        }
    }

    private void array(String element, Object value) {
        u32(0);
        int lengthPosition = size - 4;
        align(Signatures.alignment(element.charAt(0))); // padding is there even when the array is empty
        int start = size;
        if (value instanceof byte[] raw) {
            bytes(raw);
        } else if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) write(element, entry);
        } else {
            for (Object item : (List<?>) value) write(element, item);
        }
        patchU32(lengthPosition, size - start);
    }

    public byte[] toByteArray() {
        return Arrays.copyOf(data, size);
    }
}
