package peerchat.ui;

import javax.swing.JComponent;
import java.awt.AlphaComposite;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

/** The small round button with a smiley that opens the emoji picker. */
final class EmojiButton extends JComponent {
    private static final long serialVersionUID = 1L;
    private static final String SMILEY = "\uD83D\uDE00";

    private boolean hover;

    EmojiButton(Runnable onClick) {
        setFocusable(false);
        setOpaque(false);
        setToolTipText("Emoji");
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(Theme.px(30), Theme.px(30)));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hover = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = false;
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (contains(e.getPoint())) onClick.run();
            }
        });
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Painters.smooth((Graphics2D) g0.create());
        if (hover) {
            g.setColor(Theme.SELECTED);
            g.fillOval(0, 0, getWidth(), getHeight());
        }
        Emoji.Entry smiley = Emoji.lookup(SMILEY);
        int size = Math.min(Theme.px(20), Math.min(getWidth(), getHeight()) - Theme.px(4));
        BufferedImage image = smiley == null ? null : Emoji.image(smiley, size);
        if (image != null) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, hover ? 1f : 0.8f));
            g.drawImage(image, (getWidth() - size) / 2, (getHeight() - size) / 2, null);
        } else {
            g.setColor(Theme.MUTED);
            g.setFont(Theme.font(java.awt.Font.PLAIN, 16f));
            TextRuns.draw(g, "\u263A", (getWidth() - TextRuns.width(g, "\u263A")) / 2, getHeight() / 2 + Theme.px(6));
        }
        g.dispose();
    }
}
