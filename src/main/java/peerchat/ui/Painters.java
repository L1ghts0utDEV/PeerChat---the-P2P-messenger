package peerchat.ui;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Small drawing helpers shared by the custom-painted parts of the window. */
public final class Painters {
    private Painters() {}

    public static Graphics2D smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    /** A circle with centred text, used for the round pictures of chats. */
    public static void avatar(Graphics2D g, int x, int y, int diameter, String text, Color color) {
        g.setColor(color);
        g.fillOval(x, y, diameter, diameter);
        g.setColor(Color.WHITE);
        g.setFont(Theme.fontPx(java.awt.Font.BOLD, diameter * 0.38f));
        FontMetrics fm = g.getFontMetrics();
        int textX = x + (diameter - RichText.width(g, text)) / 2;
        int textY = y + (diameter - fm.getHeight()) / 2 + fm.getAscent();
        RichText.draw(g, text, textX, textY);
    }

    /** A pill with a number in it, for unread counts. Returns the width used. */
    /**
     * A small status dot with a ring in the colour of the background, so it reads clearly on top of an avatar.
     * {@code cx, cy} is the centre and {@code diameter} the size of the coloured dot (all in pixels).
     */
    public static void presenceDot(Graphics2D g, int cx, int cy, int diameter, boolean online, Color ring) {
        int ringWidth = Math.max(2, diameter / 4);
        int outer = diameter + 2 * ringWidth;
        g.setColor(ring);
        g.fillOval(cx - outer / 2, cy - outer / 2, outer, outer);
        g.setColor(online ? Theme.OK : new Color(0x6B7280));
        g.fillOval(cx - diameter / 2, cy - diameter / 2, diameter, diameter);
    }

    public static int badge(Graphics2D g, int rightX, int y, String text, Color fill) {
        g.setFont(Theme.font(java.awt.Font.BOLD, 11f));
        FontMetrics fm = g.getFontMetrics();
        int height = Theme.px(20);
        int width = Math.max(height, fm.stringWidth(text) + Theme.px(14));
        int x = rightX - width;
        g.setColor(fill);
        g.fillRoundRect(x, y, width, height, height, height);
        g.setColor(Color.WHITE);
        g.drawString(text, x + (width - fm.stringWidth(text)) / 2, y + (height - fm.getHeight()) / 2 + fm.getAscent());
        return width;
    }

    public static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
    }
}
