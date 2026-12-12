package peerchat.ui;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

/** Breaks text into lines that fit a given width. The width of text is measured by the caller. */
public final class TextWrapper {
    private TextWrapper() {}

    @FunctionalInterface
    public interface Measure {
        int width(String text);
    }

    /**
     * Breaks text into lines no wider than maxWidth. Line breaks in the text are kept (also empty lines), words
     * are never split unless a single word is wider than a whole line. Always returns at least one line.
     */
    public static List<String> wrap(String text, int maxWidth, Measure measure) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.replace("\t", "    ").split("\n", -1)) {
            wrapParagraph(paragraph, maxWidth, measure, lines);
        }
        return lines;
    }

    private static void wrapParagraph(String paragraph, int maxWidth, Measure measure, List<String> lines) {
        if (paragraph.isEmpty()) {
            lines.add("");
            return;
        }
        String current = "";
        boolean started = false;
        for (String word : paragraph.split(" ", -1)) {
            String candidate = started ? current + " " + word : word;
            if (measure.width(candidate) <= maxWidth) {
                current = candidate;
                started = true;
                continue;
            }
            if (started) {
                lines.add(current);
            }
            // the word starts a new line; if it is wider than a whole line it is cut into pieces
            current = word;
            started = true;
            while (measure.width(current) > maxWidth) {
                int cut = fitting(current, maxWidth, measure);
                if (cut >= current.length()) break;
                lines.add(current.substring(0, cut));
                current = current.substring(cut);
            }
        }
        lines.add(current);
    }

    /**
     * The largest number of chars (always at the end of a grapheme cluster, so never inside a surrogate pair, an emoji
     * sequence or a letter with its accent; at least one cluster) that fits the width.
     */
    private static int fitting(String text, int maxWidth, Measure measure) {
        BreakIterator it = BreakIterator.getCharacterInstance();
        it.setText(text);
        int end = it.next();
        int lastGood = end;
        while (end != BreakIterator.DONE) {
            if (measure.width(text.substring(0, end)) > maxWidth) break;
            lastGood = end;
            end = it.next();
        }
        return lastGood;
    }
}
