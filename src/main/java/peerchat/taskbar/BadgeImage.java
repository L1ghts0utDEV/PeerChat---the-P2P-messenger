package peerchat.taskbar;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** The text and the small round picture used as the unread badge where the system wants an image (Windows). */
final class BadgeImage {
    static final int SIZE = 32;

    private BadgeImage() {
    }

    /** What the badge says: nothing for 0, the number up to 99, then "99+". */
    static String label(int count) {
        if (count <= 0) return "";
        return count > 99 ? "99+" : Integer.toString(count);
    }

    /** A red circle with the count in white, drawn at 32 by 32 pixels so the system can scale it down. */
    static BufferedImage overlay(int count) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(new Color(0xD93025));
            g.fillOval(1, 1, SIZE - 2, SIZE - 2);
            String text = label(count);
            float fontSize = text.length() == 1 ? 22f : text.length() == 2 ? 19f : 15f;
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12).deriveFont(fontSize));
            FontMetrics metrics = g.getFontMetrics();
            g.setColor(Color.WHITE);
            g.drawString(text, (SIZE - metrics.stringWidth(text)) / 2f,
                    (SIZE - metrics.getHeight()) / 2f + metrics.getAscent());
        } finally {
            g.dispose();
        }
        return image;
    }
}
