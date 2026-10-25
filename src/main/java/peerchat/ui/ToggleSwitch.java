package peerchat.ui;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/** An on/off switch, drawn like the ones in phone settings. Click it or press space to flip it. */
@SuppressWarnings({"serial", "this-escape"})
final class ToggleSwitch extends JComponent {
    private boolean on;
    private final List<Runnable> listeners = new ArrayList<>();

    ToggleSwitch(boolean on) {
        this.on = on;
        setPreferredSize(new Dimension(Theme.px(48), Theme.px(28)));
        setMinimumSize(getPreferredSize());
        setMaximumSize(getPreferredSize());
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                requestFocusInWindow();
                flip();
            }
        });
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyCode() == KeyEvent.VK_ENTER) flip();
            }
        });
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                repaint();
            }
        });
    }

    boolean isOn() {
        return on;
    }

    /** Sets the state without telling the listeners. */
    void setOn(boolean on) {
        this.on = on;
        repaint();
    }

    /** Called after the user flips the switch. */
    void onChange(Runnable listener) {
        listeners.add(listener);
    }

    private void flip() {
        on = !on;
        repaint();
        for (Runnable listener : listeners) listener.run();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Painters.smooth((Graphics2D) g0.create());
        int w = getWidth();
        int h = getHeight();
        g.setColor(on ? Theme.ACCENT : new Color(0x3A4150));
        g.fillRoundRect(0, 0, w, h, h, h);
        int pad = Theme.px(3);
        int knob = h - 2 * pad;
        g.setColor(Color.WHITE);
        g.fillOval(on ? w - pad - knob : pad, pad, knob, knob);
        if (isFocusOwner()) {
            g.setColor(Painters.withAlpha(Theme.ACCENT, 160));
            g.drawRoundRect(0, 0, w - 1, h - 1, h, h);
        }
        g.dispose();
    }
}
