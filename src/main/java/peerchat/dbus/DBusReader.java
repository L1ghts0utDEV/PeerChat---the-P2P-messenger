package peerchat.dbus;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads values from the binary format of D-Bus. Anything that does not fit (too short, impossible lengths, nesting that
 * is too deep) throws an {@link IllegalArgumentException} instead of reading on.
 *
 * <p>Java values per type: y, n, q, i = Integer; u, x, t = Long; b = Boolean; d = Double; s, o, g = String;
 * v = {@link Variant}; arrays = List (byte[] for "ay", LinkedHashMap for dictionaries); structs = List.
 */
public final class DBusReader {
    private static final int MAX_DEPTH = 32;
    private static final int MAX_ARRAY = 64 << 20;

    private final ByteBuffer buffer;
    private int position;

    /** {@code offset} is counted from the start of the message, because padding is too. */
    public DBusReader(byte[] data, int offset, boolean littleEndian) {
        this.buffer = ByteBuffer.wrap(data).order(littleEndian ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        this.position = offset;
    }

    public int position() {
        return position;
    }

    public void alignTo(int boundary) {
        while (position % boundary != 0) position++;
        if (position > buffer.limit()) throw new IllegalArgumentException("message too short");
    }

    private void need(int count) {
        if (count < 0 || position + (long) count > buffer.limit()) throw new IllegalArgumentException("message too short");
    }

    private long unsigned32() {
        alignTo(4);
        need(4);
        long value = buffer.getInt(position) & 0xFFFFFFFFL;
        position += 4;
        return value;
    }

    private String string() {
        long length = unsigned32();
        if (length > buffer.limit()) throw new IllegalArgumentException("string longer than the message");
        need((int) length + 1);
        String text = new String(buffer.array(), position, (int) length, StandardCharsets.UTF_8);
        position += (int) length;
        if (buffer.get(position) != 0) throw new IllegalArgumentException("string without end marker");
        position++;
        return text;
    }

    private String signature() {
        need(1);
        int length = buffer.get(position) & 0xFF;
        position++;
        need(length + 1);
        String text = new String(buffer.array(), position, length, StandardCharsets.US_ASCII);
        position += length;
        if (buffer.get(position) != 0) throw new IllegalArgumentException("signature without end marker");
        position++;
        return text;
    }

    public Object read(String type) {
        return read(type, 0);
    }

    private Object read(String type, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("nested too deeply");
        switch (type.charAt(0)) {
            case 'y':
                need(1);
                return buffer.get(position++) & 0xFF;
            case 'b': {
                long value = unsigned32();
                if (value > 1) throw new IllegalArgumentException("boolean is neither 0 nor 1");
                return value == 1;
            }
            case 'n':
                alignTo(2);
                need(2);
                position += 2;
                return (int) buffer.getShort(position - 2);
            case 'q':
                alignTo(2);
                need(2);
                position += 2;
                return buffer.getShort(position - 2) & 0xFFFF;
            case 'i':
                alignTo(4);
                need(4);
                position += 4;
                return buffer.getInt(position - 4);
            case 'u':
                return unsigned32();
            case 'x', 't':
                alignTo(8);
                need(8);
                position += 8;
                return buffer.getLong(position - 8);
            case 'd':
                alignTo(8);
                need(8);
                position += 8;
                return buffer.getDouble(position - 8);
            case 's', 'o':
                return string();
            case 'g':
                return signature();
            case 'v': {
                String inner = signature();
                if (inner.isEmpty() || Signatures.end(inner, 0) != inner.length()) {
                    throw new IllegalArgumentException("a variant holds exactly one value");
                }
                return new Variant(inner, read(inner, depth + 1));
            }
            case 'a':
                return array(type.substring(1), depth);
            case '(': {
                alignTo(8);
                List<Object> fields = new ArrayList<>();
                for (String inner : Signatures.split(type.substring(1, type.length() - 1))) fields.add(read(inner, depth + 1));
                return fields;
            }
            default:
                throw new IllegalArgumentException("unsupported D-Bus type: " + type);
        }
    }

    private Object array(String element, int depth) {
        long length = unsigned32();
        if (length > MAX_ARRAY) throw new IllegalArgumentException("array too large");
        alignTo(Signatures.alignment(element.charAt(0)));
        need((int) length);
        int end = position + (int) length;
        if (element.equals("y")) {
            byte[] raw = new byte[(int) length];
            System.arraycopy(buffer.array(), position, raw, 0, raw.length);
            position = end;
            return raw;
        }
        if (element.charAt(0) == '{') {
            List<String> inner = Signatures.split(element.substring(1, element.length() - 1));
            Map<Object, Object> entries = new LinkedHashMap<>();
            while (position < end) {
                alignTo(8);
                Object key = read(inner.get(0), depth + 1);
                entries.put(key, read(inner.get(1), depth + 1));
            }
            check(end);
            return entries;
        }
        List<Object> items = new ArrayList<>();
        while (position < end) items.add(read(element, depth + 1));
        check(end);
        return items;
    }

    private void check(int end) {
        if (position != end) throw new IllegalArgumentException("array length does not match its content");
    }
}
