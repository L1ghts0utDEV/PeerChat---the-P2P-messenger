package peerchat.ui;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Draws and measures text that may contain characters the window font does not have. Java draws a missing character
 * as an empty box, so the text is cut into runs: what the font can show is drawn with it, the rest with the system
 * SansSerif (which finds other fonts for it).
 */
final class TextRuns {
    private TextRuns() {}

    record Run(String text, boolean fallback) {}

    static boolean needsFallback(Font font, String text) {
        return font.canDisplayUpTo(text) != -1;
    }

    /** Cuts the text into runs. Marks and joiners stay with the character in front of them. */
    static List<Run> split(Font font, String text) {
        List<Run> runs = new ArrayList<>();
        if (text.isEmpty()) return runs;
        if (!needsFallback(font, text)) {
            runs.add(new Run(text, false));
            return runs;
        }
        StringBuilder current = new StringBuilder();
        boolean currentFallback = false;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            boolean fallback = font.canDisplay(cp) ? false : true;
            if (current.length() > 0 && sticksToPrevious(cp)) fallback = currentFallback;
            if (current.length() > 0 && fallback != currentFallback) {
                runs.add(new Run(current.toString(), currentFallback));
                current.setLength(0);
            }
            currentFallback = fallback;
            current.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        runs.add(new Run(current.toString(), currentFallback));
        return runs;
    }

    private static boolean sticksToPrevious(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.FORMAT
                || type == Character.MODIFIER_SYMBOL && cp >= 0x1F3FB && cp <= 0x1F3FF;
    }

    static int width(Function<Font, FontMetrics> metrics, Font font, String text) {
        int total = 0;
        Font fallback = null;
        for (Run run : split(font, text)) {
            Font used = font;
            if (run.fallback()) {
                if (fallback == null) fallback = Fonts.fallbackFor(font);
                used = fallback;
            }
            total += metrics.apply(used).stringWidth(run.text());
        }
        return total;
    }

    /** The width of the text in the font that is set on the graphics. */
    static int width(Graphics2D g, String text) {
        return width(g::getFontMetrics, g.getFont(), text);
    }

    /** Draws the text with the font that is set on the graphics; that font stays set afterwards. */
    static void draw(Graphics2D g, String text, int x, int y) {
        Font font = g.getFont();
        Font fallback = null;
        int cursor = x;
        for (Run run : split(font, text)) {
            Font used = font;
            if (run.fallback()) {
                if (fallback == null) fallback = Fonts.fallbackFor(font);
                used = fallback;
            }
            g.setFont(used);
            g.drawString(run.text(), cursor, y);
            cursor += g.getFontMetrics(used).stringWidth(run.text());
        }
        g.setFont(font);
    }
}
