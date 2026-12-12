package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextRunsTest {
    private static final Font FONT = Fonts.font(Font.PLAIN, 14f);

    @Test
    void ordinaryTextIsOneRunInTheWindowFont() {
        assertEquals(List.of(new TextRuns.Run("Grüße, wie geht's?", false)), TextRuns.split(FONT, "Grüße, wie geht's?"));
        assertEquals(List.of(), TextRuns.split(FONT, ""));
    }

    @Test
    void otherScriptsBecomeTheirOwnRuns() {
        assertEquals(List.of(new TextRuns.Run("Hi ", false), new TextRuns.Run("Привет", true), new TextRuns.Run(" there", false)),
                TextRuns.split(FONT, "Hi Привет there"));
        assertEquals(List.of(new TextRuns.Run("ok ", false), new TextRuns.Run("\uD83D\uDE00", true)),
                TextRuns.split(FONT, "ok \uD83D\uDE00"));
    }

    @Test
    void marksAndJoinersStayWithTheirCharacter() {
        List<TextRuns.Run> runs = TextRuns.split(FONT, "a \u65E5\u0301\u200D\uD83D\uDE00 b");
        assertEquals("a ", runs.get(0).text());
        assertFalse(runs.get(0).fallback());
        assertEquals("\u65E5\u0301\u200D\uD83D\uDE00", runs.get(1).text());
        assertTrue(runs.get(1).fallback());
        assertEquals(" b", runs.get(2).text());
        assertEquals(3, runs.size());
    }

    @Test
    void theWidthIsTheSumOfTheRuns() {
        Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        g.setFont(FONT);
        String text = "Hi Привет there";
        FontMetrics main = g.getFontMetrics(FONT);
        FontMetrics system = g.getFontMetrics(Fonts.fallbackFor(FONT));
        assertEquals(main.stringWidth("Hi ") + system.stringWidth("Привет") + main.stringWidth(" there"), TextRuns.width(g, text));
        assertEquals(main.stringWidth("Hello"), TextRuns.width(g, "Hello"));
        assertEquals(0, TextRuns.width(g, ""));
    }

    @Test
    void drawingKeepsTheFontOfTheGraphics() {
        BufferedImage image = new BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setFont(FONT);
        TextRuns.draw(g, "Hi Привет 日本", 4, 24);
        assertEquals(FONT, g.getFont());
        boolean anyInk = false;
        for (int x = 0; x < image.getWidth() && !anyInk; x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    anyInk = true;
                    break;
                }
            }
        }
        assertTrue(anyInk);
    }
}
