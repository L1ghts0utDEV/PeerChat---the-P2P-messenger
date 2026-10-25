package peerchat.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Low level text handling: percent-encoding of fields and reading/writing single lines. */
public final class Wire {
    private Wire() {}

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private static boolean isUnreserved(int c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '-' || c == '.' || c == '_' || c == '~';
    }

    /**
     * Percent-encodes text as UTF-8. Letters, digits and - . _ ~ stay as they are, every other byte
     * becomes %XX. A space becomes %20 (never +). The result never contains a space or a line break.
     */
    public static String encode(String text) {
        StringBuilder out = new StringBuilder(text.length() + 8);
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if (isUnreserved(c)) {
                out.append((char) c);
            } else {
                out.append('%').append(HEX[c >> 4]).append(HEX[c & 0x0F]);
            }
        }
        return out.toString();
    }

    /** Reverses encode(). A + stays a +. Throws ProtocolException on a broken escape or invalid UTF-8. */
    public static String decode(String text) throws ProtocolException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(text.length());
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            if (cp == '%') {
                if (i + 2 >= text.length()) {
                    throw new ProtocolException("Incomplete %-escape");
                }
                int hi = Character.digit(text.charAt(i + 1), 16);
                int lo = Character.digit(text.charAt(i + 2), 16);
                if (hi < 0 || lo < 0) {
                    throw new ProtocolException("Invalid %-escape");
                }
                bytes.write((hi << 4) | lo);
                i += 3;
            } else {
                // be tolerant towards raw characters: keep them as UTF-8
                byte[] raw = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8);
                bytes.write(raw, 0, raw.length);
                i += Character.charCount(cp);
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes.toByteArray()))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new ProtocolException("Field is not valid UTF-8", e);
        }
    }

    /**
     * Reads one line (up to \n, a preceding \r is removed). Returns null if the stream ended before any byte.
     * Throws ProtocolException if the line is longer than maxBytes or the stream ends in the middle of a line.
     * Pass a buffered stream; bytes are read one at a time.
     */
    public static String readLine(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        while (true) {
            int b = in.read();
            if (b == -1) {
                if (buffer.size() == 0) return null;
                throw new ProtocolException("Connection closed in the middle of a line");
            }
            if (b == '\n') break;
            if (buffer.size() >= maxBytes) {
                throw new ProtocolException("Line is longer than " + maxBytes + " bytes");
            }
            buffer.write(b);
        }
        byte[] bytes = buffer.toByteArray();
        int length = bytes.length;
        if (length > 0 && bytes[length - 1] == '\r') length--;
        return new String(bytes, 0, length, StandardCharsets.UTF_8);
    }

    /** Writes one line followed by \n and flushes. The line itself must not contain a line break. */
    public static void writeLine(OutputStream out, String line) throws IOException {
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Line must not contain a line break");
        }
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
