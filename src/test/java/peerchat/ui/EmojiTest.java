package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiTest {
    @Test
    void loadsTheBuiltInSet() {
        assertTrue(Emoji.available());
        assertTrue(Emoji.entries().size() >= 500, "entries: " + Emoji.entries().size());
        assertEquals(8, Emoji.categories().size());
        assertEquals("Smileys & Emotion", Emoji.categories().get(0));
    }

    @Test
    void knowsCommonEmoji() {
        assertTrue(Emoji.has("\uD83D\uDE00"));      // grinning face
        assertTrue(Emoji.has("\uD83D\uDC4D"));      // thumbs up
        assertTrue(Emoji.has("\u2764\uFE0F"));      // red heart with the emoji marker
    }

    @Test
    void textStyleStaysText() {
        assertFalse(Emoji.has("\u2764"), "a heart without the emoji marker is a text symbol");
        assertFalse(Emoji.has("\uD83D\uDE00\uFE0E"), "explicit text style");
        assertFalse(Emoji.has("a"));
        assertFalse(Emoji.has("1"));
        assertFalse(Emoji.has(""));
    }

    @Test
    void skinTonesAreNotInTheSet() {
        assertFalse(Emoji.has("\uD83D\uDC4D\uD83C\uDFFD"));
    }

    @Test
    void keyIgnoresTheEmojiMarker() {
        assertEquals("2764", Emoji.key("\u2764\uFE0F"));
        assertEquals("2764", Emoji.key("\u2764"));
        assertEquals("1f600", Emoji.key("\uD83D\uDE00"));
    }

    @Test
    void everyEntryIsFoundByItsOwnText() {
        for (Emoji.Entry entry : Emoji.entries()) {
            assertSame(entry, Emoji.lookup(entry.text()), entry.name() + " " + Emoji.key(entry.text()));
            assertTrue(Emoji.categories().contains(entry.category()));
        }
    }

    @Test
    void everyEntryHasAPicture() {
        for (Emoji.Entry entry : Emoji.entries()) {
            BufferedImage image = Emoji.image(entry, 24);
            assertNotNull(image, entry.name());
            boolean visible = false;
            for (int y = 0; y < 24 && !visible; y++) {
                for (int x = 0; x < 24; x++) {
                    if ((image.getRGB(x, y) >>> 24) > 0) { visible = true; break; }
                }
            }
            assertTrue(visible, "empty picture: " + entry.name());
        }
    }

    @Test
    void picturesComeInAnySize() {
        Emoji.Entry smile = Emoji.lookup("\uD83D\uDE00");
        for (int size : new int[]{8, 16, 19, 24, 40, 64, 80}) {
            BufferedImage image = Emoji.image(smile, size);
            assertEquals(size, image.getWidth());
            assertEquals(size, image.getHeight());
        }
    }

    @Test
    void scaledPicturesAreKept() {
        Emoji.Entry smile = Emoji.lookup("\uD83D\uDE00");
        assertSame(Emoji.image(smile, 24), Emoji.image(smile, 24));
    }

    @Test
    void searchFindsByNameAndTagsBestFirst() {
        assertTrue(Emoji.search("").isEmpty());
        assertTrue(Emoji.search("qqqqqq").isEmpty());
        assertEquals(Emoji.lookup("\uD83D\uDE00"), Emoji.search("grinning face").get(0));
        assertFalse(Emoji.search("HEART").isEmpty(), "search ignores case");
        assertTrue(Emoji.search("heart").stream().anyMatch(e -> e.text().equals("\u2764\uFE0F")));
        for (Emoji.Entry entry : Emoji.search("smile")) {
            assertTrue((entry.name() + " " + entry.tags()).toLowerCase().contains("smile"), entry.name());
        }
        assertEquals(List.of(Emoji.lookup("\uD83D\uDC4D")), Emoji.search("\uD83D\uDC4D"), "an emoji finds itself");
    }
}
