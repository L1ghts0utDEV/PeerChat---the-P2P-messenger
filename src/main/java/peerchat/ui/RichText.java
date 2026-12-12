package peerchat.ui;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Draws and measures text that may contain emoji. The text is cut into grapheme clusters (so a flag, a family or a
 * letter with its accent is never torn apart); clusters that are in the built-in emoji set become small pictures, all
 * the rest is handled by {@link TextRuns}, which keeps Cyrillic, CJK and symbols working. Everything the set does not
 * know (skin tones, most flags, keycaps) is drawn as text, exactly as before.
 */
final class RichText {
    private RichText() {}

    /** A stretch of plain text ({@code emoji == null}) or one emoji picture. */
    record Piece(String text, Emoji.Entry emoji) {}

    private static final float SIZE_FACTOR = 1.25f;
    private static final float DROP = 0.2f;
    private static final float GAP = 0.12f;

    private static final Map<String, List<Piece>> CACHE = Lru.of(400);

    /** Side of an emoji picture next to text in this font. */
    static int emojiSize(Font font) {
        return Math.max(8, Math.round(font.getSize2D() * SIZE_FACTOR));
    }

    /** Horizontal space one emoji takes: the picture and a small gap. */
    static int emojiAdvance(Font font) {
        int size = emojiSize(font);
        return size + Math.max(1, Math.round(size * GAP));
    }

    /** The end offsets of the grapheme clusters of the text (the last one is the length of the text). */
    static int[] clusterEnds(String text) {
        BreakIterator it = BreakIterator.getCharacterInstance(Locale.ROOT);
        it.setText(text);
        int[] ends = new int[text.length()];
        int count = 0;
        for (int end = it.next(); end != BreakIterator.DONE; end = it.next()) ends[count++] = end;
        return Arrays.copyOf(ends, count);
    }

    /**
     * Where to cut the text so that it has at most {@code maxCodePoints} code points without cutting a cluster.
     * Always keeps at least the first cluster.
     */
    static int cutPoint(String text, int maxCodePoints) {
        int best = 0;
        int count = 0;
        int previous = 0;
        for (int end : clusterEnds(text)) {
            count += text.codePointCount(previous, end);
            if (count > maxCodePoints) break;
            best = end;
            previous = end;
        }
        return best == 0 ? text.offsetByCodePoints(0, Math.min(maxCodePoints, text.codePointCount(0, text.length()))) : best;
    }

    static List<Piece> split(String text) {
        if (text.isEmpty()) return List.of();
        if (!Emoji.mayContain(text)) return List.of(new Piece(text, null));
        List<Piece> cached = CACHE.get(text);
        if (cached != null) return cached;

        List<Piece> pieces = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        int start = 0;
        for (int end : clusterEnds(text)) {
            String cluster = text.substring(start, end);
            Emoji.Entry entry = Emoji.lookup(cluster);
            if (entry == null) {
                plain.append(cluster);
            } else {
                if (plain.length() > 0) {
                    pieces.add(new Piece(plain.toString(), null));
                    plain.setLength(0);
                }
                pieces.add(new Piece(cluster, entry));
            }
            start = end;
        }
        if (plain.length() > 0) pieces.add(new Piece(plain.toString(), null));
        List<Piece> result = List.copyOf(pieces);
        CACHE.put(text, result);
        return result;
    }

    /** The text without the emoji that are drawn as pictures (what the font still has to be able to show). */
    static String withoutEmoji(String text) {
        StringBuilder rest = new StringBuilder();
        for (Piece piece : split(text)) {
            if (piece.emoji() == null) rest.append(piece.text());
        }
        return rest.toString();
    }

    /** True when the text contains at least one emoji that is drawn as a picture. */
    static boolean containsEmoji(String text) {
        for (Piece piece : split(text)) {
            if (piece.emoji() != null) return true;
        }
        return false;
    }

    static int width(Function<Font, FontMetrics> metrics, Font font, String text) {
        int total = 0;
        int advance = 0;
        for (Piece piece : split(text)) {
            if (piece.emoji() == null) {
                total += TextRuns.width(metrics, font, piece.text());
            } else {
                if (advance == 0) advance = emojiAdvance(font);
                total += advance;
            }
        }
        return total;
    }

    /** The width of the text in the font that is set on the graphics. */
    static int width(Graphics2D g, String text) {
        return width(g::getFontMetrics, g.getFont(), text);
    }

    /** Draws the text with the font set on the graphics; that font stays set afterwards. */
    static void draw(Graphics2D g, String text, int x, int baselineY) {
        Font font = g.getFont();
        int size = emojiSize(font);
        int advance = emojiAdvance(font);
        int cursor = x;
        for (Piece piece : split(text)) {
            if (piece.emoji() == null) {
                TextRuns.draw(g, piece.text(), cursor, baselineY);
                cursor += TextRuns.width(g, piece.text());
            } else {
                BufferedImage image = Emoji.image(piece.emoji(), size);
                if (image != null) {
                    g.drawImage(image, cursor + (advance - size) / 2, baselineY - size + Math.round(size * DROP), null);
                }
                cursor += advance;
            }
        }
        g.setFont(font);
    }

    /** Shortens the text with an ellipsis so that it fits the width; never cuts inside a cluster. */
    static String clip(Graphics2D g, String text, int maxWidth) {
        if (width(g, text) <= maxWidth) return text;
        String ellipsis = "\u2026";
        int[] ends = clusterEnds(text);
        int keep = ends.length;
        while (keep > 0 && width(g, text.substring(0, ends[keep - 1]) + ellipsis) > maxWidth) keep--;
        String head = keep == 0 ? "" : text.substring(0, ends[keep - 1]);
        return head.stripTrailing() + ellipsis;
    }
}
