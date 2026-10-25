package peerchat.net;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FrameTest {

    @Test
    void formatsCommandAndEncodedArguments() {
        assertEquals("WHOAMI", Frame.of("WHOAMI").format());
        assertEquals("HELLO abc My%20PC LINUX 1", Frame.of("HELLO", "abc", "My PC", "LINUX", "1").format());
    }

    @Test
    void parsingReversesFormatting() throws IOException {
        Frame original = Frame.of("CHAT", "id-1", "Hello there, 100% sure: ä 😀\nnew line", "");
        Frame parsed = Frame.parse(original.format());
        assertEquals(original, parsed);
        assertEquals(3, parsed.argCount());
        assertEquals("", parsed.arg(2));
    }

    @Test
    void parsesCommandWithoutArguments() throws IOException {
        Frame frame = Frame.parse("WHOAMI");
        assertEquals("WHOAMI", frame.command());
        assertEquals(List.of(), frame.args());
    }

    @Test
    void rejectsInvalidCommands() {
        for (String line : new String[] {"", "whoami", "1ABC", "WHO-AMI", "A".repeat(33), " WHOAMI"}) {
            assertThrows(ProtocolException.class, () -> Frame.parse(line), line);
        }
    }

    @Test
    void rejectsBrokenArgumentEscapes() {
        assertThrows(ProtocolException.class, () -> Frame.parse("CHAT %zz"));
    }

    @Test
    void constructorRejectsInvalidCommands() {
        assertThrows(IllegalArgumentException.class, () -> Frame.of("not valid"));
    }

    @Test
    void errorFrameCarriesCodeAndMessage() {
        Frame error = Frame.error(Protocol.ERR_BAD_REQUEST, "Something is wrong");
        assertEquals(Protocol.ERROR, error.command());
        assertEquals("BAD_REQUEST", error.arg(0));
        assertEquals("Something is wrong", error.arg(1));
    }
}
