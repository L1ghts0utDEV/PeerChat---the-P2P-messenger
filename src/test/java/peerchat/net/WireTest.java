package peerchat.net;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WireTest {

    @Test
    void encodeKeepsSafeCharactersAndEscapesTheRest() {
        assertEquals("Ab-._~09", Wire.encode("Ab-._~09"));
        assertEquals("a%20b", Wire.encode("a b"));
        assertEquals("%25%3A%2B%0A", Wire.encode("%:+\n"));
        assertEquals("%C3%A4", Wire.encode("ä"));
        assertEquals("", Wire.encode(""));
    }

    @Test
    void encodedTextNeverContainsSpaceOrLineBreak() {
        String encoded = Wire.encode("a b\r\nc\td");
        assertEquals(-1, encoded.indexOf(' '));
        assertEquals(-1, encoded.indexOf('\n'));
        assertEquals(-1, encoded.indexOf('\r'));
    }

    @Test
    void roundTripWorksForDifficultText() throws IOException {
        for (String text : new String[] {"", " ", "Armaan's Laptop", "ä ö ü ß", "日本語", "😀 emoji", "100%",
                "a+b", "line\nbreak", "key=value&x=y", "%41", "tab\there"}) {
            assertEquals(text, Wire.decode(Wire.encode(text)), text);
        }
    }

    @Test
    void decodeRejectsBrokenInput() {
        for (String bad : new String[] {"%", "%4", "%zz", "a%", "%C3", "%FF%FF"}) {
            assertThrows(ProtocolException.class, () -> Wire.decode(bad), bad);
        }
    }

    @Test
    void decodeKeepsPlusAndAcceptsRawCharacters() throws IOException {
        assertEquals("a+b", Wire.decode("a+b"));
        assertEquals("é😀", Wire.decode("é😀"));
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readLineReadsLinesOneByOne() throws IOException {
        ByteArrayInputStream in = bytes("first\nsecond\r\nthird\n");
        assertEquals("first", Wire.readLine(in, 100));
        assertEquals("second", Wire.readLine(in, 100));
        assertEquals("third", Wire.readLine(in, 100));
        assertNull(Wire.readLine(in, 100));
    }

    @Test
    void readLineKeepsUtf8() throws IOException {
        assertEquals("äö😀", Wire.readLine(bytes("äö😀\n"), 100));
    }

    @Test
    void readLineRejectsUnfinishedLine() {
        assertThrows(ProtocolException.class, () -> Wire.readLine(bytes("no newline"), 100));
    }

    @Test
    void readLineEnforcesTheLimitExactly() throws IOException {
        assertEquals("12345", Wire.readLine(bytes("12345\n"), 5));
        assertThrows(ProtocolException.class, () -> Wire.readLine(bytes("123456\n"), 5));
    }

    @Test
    void writeLineAddsNewlineAndRefusesLineBreaks() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Wire.writeLine(out, "HELLO x");
        assertEquals("HELLO x\n", out.toString(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> Wire.writeLine(out, "bad\nline"));
    }
}
