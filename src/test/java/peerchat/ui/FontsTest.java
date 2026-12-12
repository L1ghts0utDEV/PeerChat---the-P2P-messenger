package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FontsTest {
    private static FontMetrics metrics(Font font) {
        Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        return g.getFontMetrics(font);
    }

    @Test
    void theBundledFontLoadsInAllFourStyles() {
        assertTrue(Fonts.loaded());
        assertTrue(Fonts.font(Font.PLAIN, 14f).getFontName().contains("Comic Neue"));
        assertTrue(Fonts.font(Font.BOLD, 14f).getFontName().contains("Bold"));
        assertTrue(Fonts.font(Font.ITALIC, 14f).getFontName().contains("Italic"));
        String both = Fonts.font(Font.BOLD | Font.ITALIC, 14f).getFontName();
        assertTrue(both.contains("Bold") && both.contains("Italic"), both);
        assertEquals(14f * 1.08f, Fonts.font(Font.PLAIN, 14f).getSize2D(), 0.001f);
    }

    @Test
    void boldIsTheRealBoldFileAndNotAnEmboldenedRegular() {
        String text = "Hello, how are you today?";
        assertNotEquals(metrics(Fonts.font(Font.PLAIN, 20f)).stringWidth(text), metrics(Fonts.font(Font.BOLD, 20f)).stringWidth(text));
    }

    @Test
    void theFontIsFoundByNameForHtmlLabelsAndFlatLaf() {
        assertTrue(new Font(Fonts.FAMILY, Font.BOLD, 12).getFontName().contains("Bold"));
        assertEquals(Fonts.FAMILY, new Font(Fonts.FAMILY, Font.PLAIN, 12).getFamily());
    }

    @Test
    void germanAndOtherLatinTextNeedsNoFallback() {
        Font font = Fonts.font(Font.PLAIN, 14f);
        assertFalse(TextRuns.needsFallback(font, "Grüße aus München: Äpfel, Öl, Übung, Straße, 5 € \u201eso\u201c \u2019 \u2026"));
        assertFalse(TextRuns.needsFallback(font, "Café, señor, ça va, œuvre, ¿qué? ¡hola!"));
    }

    @Test
    void otherScriptsAndEmojiAreNotInTheFont() {
        Font font = Fonts.font(Font.PLAIN, 14f);
        assertTrue(TextRuns.needsFallback(font, "Привет"));
        assertTrue(TextRuns.needsFallback(font, "日本語"));
        assertTrue(TextRuns.needsFallback(font, "ok \uD83D\uDE00"));
    }

    @Test
    void theSystemFontKeepsTheStyleOfTheWindowFont() {
        assertTrue(Fonts.fallbackFor(Fonts.font(Font.BOLD, 16f)).isBold());
        assertTrue(Fonts.fallbackFor(Fonts.font(Font.ITALIC, 16f)).isItalic());
        assertFalse(Fonts.fallbackFor(Fonts.font(Font.PLAIN, 16f)).isBold());
        assertEquals(16f, Fonts.fallbackFor(Fonts.font(Font.BOLD, 16f)).getSize2D(), 0.01f);
        assertEquals(Fonts.font(Font.PLAIN, 14f), Fonts.forText(Fonts.font(Font.PLAIN, 14f), "plain text"));
        assertNotEquals(Fonts.font(Font.PLAIN, 14f), Fonts.forText(Fonts.font(Font.PLAIN, 14f), "Привет"));
    }
}
