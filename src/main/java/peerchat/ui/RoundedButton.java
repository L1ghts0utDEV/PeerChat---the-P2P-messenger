package peerchat.ui;

import javax.swing.JButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

/** A flat button with rounded corners that looks the same with every Swing look. */
@SuppressWarnings({"serial", "this-escape"})
public class RoundedButton extends JButton {

    private final Color fill;
    private boolean circle;

    public RoundedButton(String text, Color fill) {
        super(text);
        this.fill = fill;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setForeground(Color.WHITE);
        setFont(Theme.font(java.awt.Font.BOLD, 13f));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setRolloverEnabled(true);
    }

    /** A round button of the given size (for icons like + or the menu dots). */
    public static RoundedButton round(String text, Color fill, int size, float fontSize) {
        RoundedButton button = new RoundedButton(text, fill);
        button.circle = true;
        button.setFont(Theme.font(java.awt.Font.BOLD, fontSize));
        button.setPreferredSize(new Dimension(size, size));
        return button;
    }

    @Override
    public Dimension getPreferredSize() {
        if (circle) return super.getPreferredSize();
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(TextRuns.width(this::getFontMetrics, getFont(), getText()) + Theme.px(36), Theme.px(36));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Painters.smooth((Graphics2D) g0.create());
        Color base = isEnabled() ? fill : Theme.DIVIDER;
        if (isEnabled() && getModel().isPressed()) base = base.darker();
        else if (isEnabled() && getModel().isRollover()) base = brighter(base);
        g.setColor(base);
        int arc = circle ? getHeight() : Theme.px(14);
        g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);

        g.setColor(isEnabled() ? getForeground() : Theme.MUTED);
        g.setFont(getFont());
        FontMetrics fm = g.getFontMetrics();
        TextRuns.draw(g, getText(), (getWidth() - TextRuns.width(g, getText())) / 2,
                (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        g.dispose();
    }

    private static Color brighter(Color c) {
        return new Color(Math.min(255, c.getRed() + 18), Math.min(255, c.getGreen() + 18), Math.min(255, c.getBlue() + 18));
    }
}
