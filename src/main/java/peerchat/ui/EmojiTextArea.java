package peerchat.ui;

import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.plaf.basic.BasicTextAreaUI;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;
import javax.swing.text.PlainView;
import javax.swing.text.Position;
import javax.swing.text.View;
import javax.swing.text.WrappedPlainView;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.geom.Rectangle2D;
import java.text.CharacterIterator;
import java.util.function.Function;

/**
 * A text area that draws the emoji of the built-in set as pictures. The text itself stays ordinary text (so cut,
 * copy, paste and the caret work as always); only drawing and measuring know about the pictures. Everything else is
 * handled exactly as in a normal text area.
 *
 * <p>Swing measures text through the font ({@code Font.getStringBounds}) as well as through the font metrics, so the
 * area keeps its font wrapped in an {@link EmojiFont} that knows how wide the pictures are.
 */
class EmojiTextArea extends JTextArea {
    private static final long serialVersionUID = 1L;

    private transient Font cachedFont;
    private transient FontMetrics cachedReal;
    private transient FontMetrics cachedMetrics;

    @Override
    public void updateUI() {
        setUI(new AreaUI());
    }

    @Override
    public void setFont(Font font) {
        super.setFont(font == null || font instanceof EmojiFont ? font : new EmojiFont(font));
    }

    @Override
    public FontMetrics getFontMetrics(Font font) {
        FontMetrics real = super.getFontMetrics(font);
        if (font.equals(cachedFont) && real == cachedReal) return cachedMetrics;
        cachedFont = font;
        cachedReal = real;
        Font emojiFont = font instanceof EmojiFont ? font : new EmojiFont(font);
        cachedMetrics = new EmojiMetrics(emojiFont, real, f -> super.getFontMetrics(f));
        return cachedMetrics;
    }

    private static boolean mayHaveEmoji(char[] data, int off, int len) {
        for (int i = off; i < off + len; i++) {
            char c = data[i];
            if (c >= 0x203C || c == 0xA9 || c == 0xAE) return true;
        }
        return false;
    }

    /** A font whose measured width for a text is the width it is drawn with, emoji pictures included. */
    private static final class EmojiFont extends Font {
        private static final long serialVersionUID = 1L;

        EmojiFont(Font font) {
            super(font);
        }

        @Override
        public Rectangle2D getStringBounds(char[] chars, int beginIndex, int limit, FontRenderContext frc) {
            Rectangle2D whole = super.getStringBounds(chars, beginIndex, limit, frc);
            if (limit <= beginIndex || !mayHaveEmoji(chars, beginIndex, limit - beginIndex)) return whole;
            String text = new String(chars, beginIndex, limit - beginIndex);
            if (!RichText.containsEmoji(text)) return whole;
            double width = 0;
            int advance = RichText.emojiAdvance(this);
            for (RichText.Piece piece : RichText.split(text)) {
                if (piece.emoji() != null) {
                    width += advance;
                } else {
                    char[] part = piece.text().toCharArray();
                    width += super.getStringBounds(part, 0, part.length, frc).getWidth();
                }
            }
            whole.setRect(whole.getX(), whole.getY(), width, whole.getHeight());
            return whole;
        }
    }

    // ------------------------------------------------------------------ measuring

    /** The metrics of the real font, except that a stretch of text with emoji pictures is as wide as it is drawn. */
    private static final class EmojiMetrics extends FontMetrics {
        private static final long serialVersionUID = 1L;
        private final transient FontMetrics real;
        private final transient Function<Font, FontMetrics> raw;

        EmojiMetrics(Font font, FontMetrics real, Function<Font, FontMetrics> raw) {
            super(font);
            this.real = real;
            this.raw = raw;
        }

        @Override
        public int getLeading() {
            return real.getLeading();
        }

        @Override
        public int getAscent() {
            return real.getAscent();
        }

        @Override
        public int getDescent() {
            return real.getDescent();
        }

        @Override
        public int getHeight() {
            return real.getHeight();
        }

        @Override
        public int getMaxAscent() {
            return real.getMaxAscent();
        }

        @Override
        public int getMaxDescent() {
            return real.getMaxDescent();
        }

        @Override
        public int getMaxAdvance() {
            return real.getMaxAdvance();
        }

        @Override
        public FontRenderContext getFontRenderContext() {
            return real.getFontRenderContext();
        }

        @Override
        public LineMetrics getLineMetrics(String str, Graphics context) {
            return real.getLineMetrics(str, context);
        }

        @Override
        public LineMetrics getLineMetrics(String str, int beginIndex, int limit, Graphics context) {
            return real.getLineMetrics(str, beginIndex, limit, context);
        }

        @Override
        public LineMetrics getLineMetrics(char[] chars, int beginIndex, int limit, Graphics context) {
            return real.getLineMetrics(chars, beginIndex, limit, context);
        }

        @Override
        public LineMetrics getLineMetrics(CharacterIterator ci, int beginIndex, int limit, Graphics context) {
            return real.getLineMetrics(ci, beginIndex, limit, context);
        }

        @Override
        public int charWidth(char ch) {
            return real.charWidth(ch);
        }

        @Override
        public int charWidth(int codePoint) {
            return real.charWidth(codePoint);
        }

        @Override
        public int charsWidth(char[] data, int off, int len) {
            if (len <= 0) return 0;
            if (!mayHaveEmoji(data, off, len)) return real.charsWidth(data, off, len);
            return width(new String(data, off, len), data, off, len);
        }

        @Override
        public int stringWidth(String str) {
            if (!Emoji.mayContain(str) || !RichText.containsEmoji(str)) return real.stringWidth(str);
            return RichText.width(raw, getFont(), str);
        }

        private int width(String text, char[] data, int off, int len) {
            if (!RichText.containsEmoji(text)) return real.charsWidth(data, off, len);
            return RichText.width(raw, getFont(), text);
        }
    }

    // ------------------------------------------------------------------ drawing

    /** Draws the run with RichText when it holds emoji pictures; returns the x after it, or NaN when it did not. */
    private static float drawEmojiRun(View view, Graphics2D g, float x, float y, int p0, int p1, boolean selected)
            throws BadLocationException {
        String text = view.getDocument().getText(p0, p1 - p0);
        if (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
        if (text.indexOf('\t') >= 0 || !Emoji.mayContain(text) || !RichText.containsEmoji(text)) return Float.NaN;
        JTextComponent host = (JTextComponent) view.getContainer();
        Color color = selected ? host.getSelectedTextColor()
                : host.isEnabled() ? host.getForeground() : host.getDisabledTextColor();
        g.setColor(color);
        RichText.draw(g, text, Math.round(x), Math.round(y));
        return x + RichText.width(g, text);
    }

    /** The offsets of the cluster that the position is inside of (start, end), or null when it is on a boundary. */
    private static int[] around(Document doc, int pos) throws BadLocationException {
        Element root = doc.getDefaultRootElement();
        Element line = root.getElement(root.getElementIndex(pos));
        int start = line.getStartOffset();
        int end = Math.min(line.getEndOffset(), doc.getLength());
        if (pos <= start || pos >= end) return null;
        int relative = pos - start;
        int lower = 0;
        for (int clusterEnd : RichText.clusterEnds(doc.getText(start, end - start))) {
            if (clusterEnd == relative) return null;
            if (clusterEnd > relative) return new int[]{start + lower, start + clusterEnd};
            lower = clusterEnd;
        }
        return null;
    }

    /** A click must not put the caret inside an emoji: take the nearer side. */
    private static int snapNearest(View view, int pos, float x, Shape allocation) {
        try {
            int[] box = around(view.getDocument(), pos);
            if (box == null) return pos;
            double left = view.modelToView(box[0], allocation, Position.Bias.Forward).getBounds2D().getX();
            double right = view.modelToView(box[1], allocation, Position.Bias.Forward).getBounds2D().getX();
            return Math.abs(x - left) <= Math.abs(right - x) ? box[0] : box[1];
        } catch (BadLocationException e) {
            return pos;
        }
    }

    /** Left and right arrow keys move over a whole emoji at once. */
    private static int snapStep(View view, int next, int direction) {
        if (direction != SwingConstants.EAST && direction != SwingConstants.WEST) return next;
        try {
            int[] box = around(view.getDocument(), next);
            if (box == null) return next;
            return direction == SwingConstants.EAST ? box[1] : box[0];
        } catch (BadLocationException e) {
            return next;
        }
    }

    private static final class WrappedView extends WrappedPlainView {
        WrappedView(Element element, boolean wordWrap) {
            super(element, wordWrap);
        }

        @Override
        protected float drawUnselectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            float next = drawEmojiRun(this, g, x, y, p0, p1, false);
            return Float.isNaN(next) ? super.drawUnselectedText(g, x, y, p0, p1) : next;
        }

        @Override
        protected float drawSelectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            float next = drawEmojiRun(this, g, x, y, p0, p1, true);
            return Float.isNaN(next) ? super.drawSelectedText(g, x, y, p0, p1) : next;
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            return snapNearest(this, super.viewToModel(x, y, a, bias), x, a);
        }

        @Override
        public int getNextVisualPositionFrom(int pos, Position.Bias b, Shape a, int direction, Position.Bias[] biasRet)
                throws BadLocationException {
            return snapStep(this, super.getNextVisualPositionFrom(pos, b, a, direction, biasRet), direction);
        }
    }

    private static final class LineView extends PlainView {
        LineView(Element element) {
            super(element);
        }

        @Override
        protected float drawUnselectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            float next = drawEmojiRun(this, g, x, y, p0, p1, false);
            return Float.isNaN(next) ? super.drawUnselectedText(g, x, y, p0, p1) : next;
        }

        @Override
        protected float drawSelectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            float next = drawEmojiRun(this, g, x, y, p0, p1, true);
            return Float.isNaN(next) ? super.drawSelectedText(g, x, y, p0, p1) : next;
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            return snapNearest(this, super.viewToModel(x, y, a, bias), x, a);
        }

        @Override
        public int getNextVisualPositionFrom(int pos, Position.Bias b, Shape a, int direction, Position.Bias[] biasRet)
                throws BadLocationException {
            return snapStep(this, super.getNextVisualPositionFrom(pos, b, a, direction, biasRet), direction);
        }
    }

    private static final class AreaUI extends BasicTextAreaUI {
        @Override
        public View create(Element element) {
            JTextComponent component = getComponent();
            if (component instanceof JTextArea area && area.getLineWrap()) {
                return new WrappedView(element, area.getWrapStyleWord());
            }
            return new LineView(element);
        }
    }
}
