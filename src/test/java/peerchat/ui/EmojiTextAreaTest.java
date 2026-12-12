package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiTextAreaTest {
    private static final Font FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 20);
    private static final String SMILE = "\uD83D\uDE00";

    private static EmojiTextArea area(String text, boolean wrap, int width, int height) {
        EmojiTextArea area = new EmojiTextArea();
        area.setFont(FONT);
        area.setLineWrap(wrap);
        area.setText(text);
        area.setSize(width, height);
        area.getPreferredSize();
        return area;
    }

    @Test
    void anEmojiTakesTheWidthOfItsPicture() throws Exception {
        for (boolean wrap : new boolean[]{true, false}) {
            EmojiTextArea area = area("ab" + SMILE + "cd", wrap, 400, 100);
            Rectangle2D before = area.modelToView2D(2);
            Rectangle2D after = area.modelToView2D(4);
            assertEquals(RichText.emojiAdvance(FONT), Math.round(after.getX() - before.getX()), "wrap=" + wrap);
        }
    }

    @Test
    void plainTextIsMeasuredAsBefore() throws Exception {
        EmojiTextArea area = area("hello world", true, 400, 100);
        java.awt.FontMetrics plain = new javax.swing.JTextArea().getFontMetrics(FONT);
        assertEquals(plain.stringWidth("hello"), Math.round(area.modelToView2D(5).getX() - area.modelToView2D(0).getX()), 1.0);
    }

    @Test
    void emojiAreDrawnAsPictures() {
        EmojiTextArea area = area(SMILE, true, 200, 40);
        area.setForeground(Color.BLACK);
        area.setOpaque(false);
        BufferedImage image = new BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        area.paint(g);
        g.dispose();
        int yellow = 0;
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 200; x++) {
                int argb = image.getRGB(x, y);
                int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
                if ((argb >>> 24) > 200 && r > 180 && gr > 140 && b < 120) yellow++;
            }
        }
        assertTrue(yellow > 100, "yellow pixels: " + yellow);
    }

    @Test
    void aLongRunOfEmojiWrapsAndTheCaretStaysBetweenEmoji() throws Exception {
        EmojiTextArea area = area(SMILE.repeat(40), true, 200, 400);
        double firstY = area.modelToView2D(0).getY();
        double lastY = area.modelToView2D(80).getY();
        assertTrue(lastY > firstY, "the run wraps onto more lines");
        for (int x = 0; x < 200; x += 3) {
            int offset = area.viewToModel2D(new Point2D.Double(x, firstY + 5));
            assertEquals(0, offset % 2, "caret inside an emoji at x=" + x);
        }
    }

    @Test
    void typingNextToAnEmojiWorks() throws Exception {
        EmojiTextArea area = area("a" + SMILE + "b", true, 300, 60);
        area.setCaretPosition(3);
        area.replaceSelection("x");
        assertEquals("a" + SMILE + "xb", area.getText());
    }

    @Test
    void arrowKeysMoveOverAWholeEmoji() throws Exception {
        for (boolean wrap : new boolean[]{true, false}) {
            EmojiTextArea area = area("a" + SMILE + "b", wrap, 300, 60);
            Graphics2D g = new BufferedImage(300, 60, BufferedImage.TYPE_INT_ARGB).createGraphics();
            area.paint(g);   // Swing only answers cursor movement once the area has been painted
            g.dispose();
            javax.swing.text.Position.Bias[] bias = new javax.swing.text.Position.Bias[1];
            var ui = area.getUI();
            assertEquals(3, ui.getNextVisualPositionFrom(area, 1, javax.swing.text.Position.Bias.Forward, javax.swing.SwingConstants.EAST, bias), "wrap=" + wrap);
            assertEquals(1, ui.getNextVisualPositionFrom(area, 3, javax.swing.text.Position.Bias.Forward, javax.swing.SwingConstants.WEST, bias), "wrap=" + wrap);
        }
    }
}
