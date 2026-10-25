package peerchat.taskbar;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Writes the little-endian binary format of D-Bus messages, with the padding the format asks for. */
final class DBusBuffer {
    private byte[] data = new byte[256];
    private int size;

    int size() {
        return size;
    }

    void put(int value) {
        if (size == data.length) data = Arrays.copyOf(data, size * 2);
        data[size++] = (byte) value;
    }

    void bytes(byte[] values) {
        for (byte value : values) put(value);
    }

    /** Pads with zero bytes until the position is a multiple of {@code boundary}. */
    void align(int boundary) {
        while (size % boundary != 0) put(0);
    }

    void u32(long value) {
        align(4);
        for (int i = 0; i < 4; i++) put((int) (value >> (8 * i)));
    }

    /** Overwrites four bytes that were written earlier, for lengths that are only known afterwards. */
    void patchU32(int position, long value) {
        for (int i = 0; i < 4; i++) data[position + i] = (byte) (value >> (8 * i));
    }

    void i64(long value) {
        align(8);
        for (int i = 0; i < 8; i++) put((int) (value >> (8 * i)));
    }

    /** A string or object path: length, the text, then a zero byte. */
    void string(String text) {
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        u32(encoded.length);
        bytes(encoded);
        put(0);
    }

    /** A type signature: one length byte, the text, then a zero byte. */
    void signature(String text) {
        put(text.length());
        bytes(text.getBytes(StandardCharsets.US_ASCII));
        put(0);
    }

    byte[] toByteArray() {
        return Arrays.copyOf(data, size);
    }
}
