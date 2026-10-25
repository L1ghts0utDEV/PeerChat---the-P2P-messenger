package peerchat.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextRulesTest {

    @Test
    void keepsNormalTextIncludingLineBreaksAndTabs() {
        assertEquals("Hello\nworld\tok", TextRules.clean("Hello\nworld\tok"));
        assertEquals("Grüße 😀", TextRules.clean("Grüße 😀"));
    }

    @Test
    void trimsTheEnds() {
        assertEquals("hi", TextRules.clean("  \n hi \t "));
    }

    @Test
    void removesControlCharacters() {
        assertEquals("ab", TextRules.clean("a\u0007\u001bb"));
        assertEquals("a\nb", TextRules.clean("a\r\nb"));
    }

    @Test
    void refusesEmptyText() {
        assertThrows(IllegalArgumentException.class, () -> TextRules.clean(""));
        assertThrows(IllegalArgumentException.class, () -> TextRules.clean("  \n\t "));
        assertThrows(IllegalArgumentException.class, () -> TextRules.clean("\u0007\u0000"));
    }

    @Test
    void limitIsCountedInCharactersNotBytes() {
        TextRules.clean("😀".repeat(TextRules.MAX_CODE_POINTS));
        TextRules.clean("a".repeat(TextRules.MAX_CODE_POINTS));
        assertThrows(IllegalArgumentException.class, () -> TextRules.clean("a".repeat(TextRules.MAX_CODE_POINTS + 1)));
        assertThrows(IllegalArgumentException.class, () -> TextRules.clean("😀".repeat(TextRules.MAX_CODE_POINTS + 1)));
    }
}
