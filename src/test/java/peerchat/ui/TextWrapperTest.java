package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextWrapperTest {
    /** Every character is 10 pixels wide. */
    private static final TextWrapper.Measure TEN_PER_CHAR = text -> text.length() * 10;

    @Test
    void breaksBetweenWords() {
        assertEquals(List.of("hello world", "again"), TextWrapper.wrap("hello world again", 110, TEN_PER_CHAR));
    }

    @Test
    void keepsTextThatFitsOnOneLine() {
        assertEquals(List.of("hello world"), TextWrapper.wrap("hello world", 110, TEN_PER_CHAR));
    }

    @Test
    void keepsLineBreaksAndEmptyLines() {
        assertEquals(List.of("a", "", "b"), TextWrapper.wrap("a\n\nb", 500, TEN_PER_CHAR));
        assertEquals(List.of("a", ""), TextWrapper.wrap("a\n", 500, TEN_PER_CHAR));
    }

    @Test
    void emptyTextStillGivesOneLine() {
        assertEquals(List.of(""), TextWrapper.wrap("", 100, TEN_PER_CHAR));
    }

    @Test
    void cutsAWordThatIsWiderThanTheWholeLine() {
        assertEquals(List.of("abcd", "efgh", "ij"), TextWrapper.wrap("abcdefghij", 40, TEN_PER_CHAR));
    }

    @Test
    void aLongWordAfterShortOnesStartsOnItsOwnLine() {
        assertEquals(List.of("hi", "abcd", "efgh"), TextWrapper.wrap("hi abcdefgh", 40, TEN_PER_CHAR));
    }

    @Test
    void tabsBecomeSpaces() {
        assertEquals(List.of("a    b"), TextWrapper.wrap("a\tb", 500, TEN_PER_CHAR));
    }

    @Test
    void doesNotSplitACharacterMadeOfTwoChars() {
        TextWrapper.Measure perCodePoint = text -> text.codePointCount(0, text.length()) * 10;
        String smiley = "\uD83D\uDE00";
        List<String> lines = TextWrapper.wrap(smiley + smiley + smiley, 20, perCodePoint);
        assertEquals(List.of(smiley + smiley, smiley), lines);
    }

    @Test
    void noLineIsWiderThanTheLimitAndNoTextIsLost() {
        String text = "The quick brown fox jumps over the lazy dog, again and again, supercalifragilisticexpialidocious!";
        for (int limit = 30; limit <= 400; limit += 17) {
            List<String> lines = TextWrapper.wrap(text, limit, TEN_PER_CHAR);
            for (String line : lines) {
                assertTrue(TEN_PER_CHAR.width(line) <= limit, "line too wide at limit " + limit + ": " + line);
            }
            // joining with spaces gives the text back unless a long word was cut, so compare without spaces
            assertEquals(text.replace(" ", ""), String.join("", lines).replace(" ", ""));
        }
    }
}
