package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RichTextTest {
    private static final Font FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 20);
    private static final String SMILE = "\uD83D\uDE00";
    private static final String FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
    private static final String FLAG_DE = "\uD83C\uDDE9\uD83C\uDDEA";
    private static final String FLAG_FR = "\uD83C\uDDEB\uD83C\uDDF7";

    private static Graphics2D graphics() {
        Graphics2D g = new BufferedImage(400, 80, BufferedImage.TYPE_INT_ARGB).createGraphics();
        g.setFont(FONT);
        return g;
    }

    private static int tenPerCodePoint(String text) {
        return text.codePointCount(0, text.length()) * 10;
    }

    private static boolean noBrokenPairs(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(i + 1))) return false;
                i++;
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ clusters and pieces

    @Test
    void clustersAreKeptWhole() {
        for (String cluster : new String[]{FAMILY, FLAG_DE, "\uD83D\uDC4D\uD83C\uDFFD", "1\uFE0F\u20E3", "e\u0301", SMILE}) {
            int[] ends = RichText.clusterEnds(cluster);
            assertEquals(1, ends.length, "one cluster: " + Emoji.key(cluster));
            assertEquals(cluster.length(), ends[0]);
        }
        assertEquals(0, RichText.clusterEnds("").length);
    }

    @Test
    void splitsTextAndEmoji() {
        List<RichText.Piece> pieces = RichText.split("hi " + SMILE + " there");
        assertEquals(3, pieces.size());
        assertEquals("hi ", pieces.get(0).text());
        assertNull(pieces.get(0).emoji());
        assertEquals(SMILE, pieces.get(1).text());
        assertNotNull(pieces.get(1).emoji());
        assertEquals(" there", pieces.get(2).text());
    }

    @Test
    void emojiInARowStaySeparatePieces() {
        List<RichText.Piece> pieces = RichText.split(SMILE + SMILE + SMILE);
        assertEquals(3, pieces.size());
        assertTrue(pieces.stream().allMatch(p -> p.emoji() != null));
    }

    @Test
    void plainTextIsOnePiece() {
        assertEquals(1, RichText.split("Hello world").size());
        List<RichText.Piece> cyrillic = RichText.split("\u041F\u0440\u0438\u0432\u0435\u0442");
        assertEquals(1, cyrillic.size());
        assertNull(cyrillic.get(0).emoji());
        assertTrue(RichText.split("").isEmpty());
    }

    @Test
    void whatTheSetDoesNotKnowStaysText() {
        List<RichText.Piece> pieces = RichText.split("ok \uD83D\uDC4D\uD83C\uDFFD ok");
        assertEquals(1, pieces.size());
        assertNull(pieces.get(0).emoji());
        List<RichText.Piece> arrow = RichText.split("a \u2194 b");
        assertEquals(1, arrow.size());
    }

    // ------------------------------------------------------------------ measuring and drawing

    @Test
    void widthsAddUp() {
        Graphics2D g = graphics();
        int a = RichText.width(g::getFontMetrics, FONT, "a");
        int b = RichText.width(g::getFontMetrics, FONT, "b");
        int all = RichText.width(g::getFontMetrics, FONT, "a" + SMILE + SMILE + "b");
        assertEquals(a + 2 * RichText.emojiAdvance(FONT) + b, all);
        assertEquals(TextRuns.width(g::getFontMetrics, FONT, "Hello"), RichText.width(g::getFontMetrics, FONT, "Hello"));
        g.dispose();
    }

    @Test
    void anEmojiIsDrawnAsAColourPicture() {
        BufferedImage image = new BufferedImage(120, 60, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setFont(FONT);
        g.setColor(java.awt.Color.BLACK);
        RichText.draw(g, SMILE, 10, 40);
        g.dispose();
        int coloured = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, bl = argb & 0xFF;
                if ((argb >>> 24) > 200 && r > 180 && gr > 140 && bl < 120) coloured++;
            }
        }
        assertTrue(coloured > 100, "yellow pixels: " + coloured);
    }

    @Test
    void drawingLeavesTheFontAlone() {
        Graphics2D g = graphics();
        RichText.draw(g, "a " + SMILE + " \u041F", 0, 30);
        assertEquals(FONT, g.getFont());
        g.dispose();
    }

    // ------------------------------------------------------------------ wrapping, cutting, initials

    @Test
    void wrappingNeverTearsAClusterApart() {
        assertEquals(List.of(FAMILY), TextWrapper.wrap(FAMILY, 20, RichTextTest::tenPerCodePoint));
        assertEquals(List.of(FLAG_DE, FLAG_FR), TextWrapper.wrap(FLAG_DE + FLAG_FR, 30, RichTextTest::tenPerCodePoint));
        assertEquals(List.of("e\u0301", "e\u0301", "e\u0301"),
                TextWrapper.wrap("e\u0301e\u0301e\u0301", 30, RichTextTest::tenPerCodePoint));
    }

    @Test
    void wrappingLongWordsWithEmojiKeepsEveryPair() {
        String text = ("ab" + SMILE + FAMILY + "cd" + FLAG_DE).repeat(6);
        for (int max = 10; max <= 120; max += 5) {
            List<String> lines = TextWrapper.wrap(text, max, RichTextTest::tenPerCodePoint);
            assertEquals(text, String.join("", lines), "nothing lost at width " + max);
            for (String line : lines) {
                assertTrue(noBrokenPairs(line), "broken pair at width " + max);
                assertFalse(line.contains("\u200D") && !line.contains(FAMILY), "family torn at width " + max);
            }
        }
    }

    @Test
    void initialsKeepAnEmojiWhole() {
        assertEquals("AL", Theme.initials("anna lee"));
        assertEquals(SMILE + "S", Theme.initials(SMILE + " smile"));
        assertEquals("\u2764\uFE0FL", Theme.initials("\u2764\uFE0F Love"));
        assertEquals(FAMILY + "X", Theme.initials(FAMILY + " x"));
        assertEquals("?", Theme.initials("  "));
    }

    @Test
    void previewsAreNotCutInsideAnEmoji() {
        String text = "x".repeat(68) + FAMILY + "tail";
        assertEquals("x".repeat(68) + "\u2026", ChatListBuilder.oneLine(text));
        for (int n = 1; n < 300; n++) {
            String preview = MessageNotifier.preview("x".repeat(n) + FAMILY + "y".repeat(5));
            assertTrue(noBrokenPairs(preview), "pair at " + n);
            assertEquals(preview.contains("\uD83D\uDC68"), preview.contains(FAMILY), "family at " + n);
        }
    }

    @Test
    void clippingNeverCutsInsideAnEmoji() {
        Graphics2D g = graphics();
        String text = "x".repeat(10) + SMILE + FAMILY + "y" + FLAG_DE + "zz";
        int full = RichText.width(g, text);
        int ellipsis = RichText.width(g, "\u2026");
        assertEquals(text, RichText.clip(g, text, full));
        for (int max = ellipsis; max < full; max += 3) {
            String clipped = RichText.clip(g, text, max);
            assertTrue(clipped.endsWith("\u2026"));
            assertTrue(RichText.width(g, clipped) <= max, "fits at " + max);
            assertTrue(noBrokenPairs(clipped), "pair at " + max);
            assertEquals(clipped.contains("\uD83D\uDC68"), clipped.contains(FAMILY), "family at " + max);
        }
        g.dispose();
    }

    @Test
    void knowsWhenATextHasEmoji() {
        assertTrue(RichText.containsEmoji("hello " + SMILE));
        assertFalse(RichText.containsEmoji("hello"));
        assertFalse(RichText.containsEmoji("\u2764 text heart"));
    }

    @Test
    void withoutEmojiKeepsOnlyTheText() {
        assertEquals("hi  there", RichText.withoutEmoji("hi " + SMILE + " there"));
        assertEquals("", RichText.withoutEmoji(SMILE + SMILE));
        assertEquals(FAMILY, RichText.withoutEmoji(FAMILY), "an emoji the set does not know stays text");
        assertEquals("plain", RichText.withoutEmoji("plain"));
    }
}
