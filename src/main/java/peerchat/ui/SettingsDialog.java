package peerchat.ui;

import peerchat.core.Settings;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Settings. For now there is one: how large PeerChat is drawn, from {@value Settings#MIN_PERCENT} to
 * {@value Settings#MAX_PERCENT} percent. The window is built with the chosen size, so a new size is saved here and
 * used the next time PeerChat is started; the dialog says so.
 */
@SuppressWarnings({"serial", "this-escape"})
final class SettingsDialog {
    private static final int WIDTH = Theme.px(380);

    private final JDialog dialog;
    private final Path dataDir;
    private final Consumer<Settings> onSaved;
    private final JSlider slider;
    private final JLabel value = new JLabel();
    private final JLabel error = Dialogs.text(" ", WIDTH, Theme.DANGER, 12f);
    private final Preview preview = new Preview();

    SettingsDialog(Window owner, Path dataDir, Consumer<Settings> onSaved) {
        this.dataDir = dataDir;
        this.onSaved = onSaved;
        Settings saved = Settings.load(dataDir);

        dialog = Dialogs.create(owner, "Settings", true, WIDTH + Theme.px(50), Theme.px(410));
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        content.add(Dialogs.title("Settings"));
        content.add(Box.createVerticalStrut(Theme.px(18)));
        JLabel size = new JLabel("Size");
        size.setFont(Theme.font(Font.BOLD, 14f));
        size.setForeground(Theme.TEXT);
        size.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        content.add(size);
        content.add(Box.createVerticalStrut(Theme.px(4)));
        content.add(Dialogs.text("How large PeerChat is drawn. A new size is used the next time you start PeerChat.",
                WIDTH, Theme.MUTED, 12f));
        content.add(Box.createVerticalStrut(Theme.px(14)));

        slider = new JSlider(Settings.MIN_PERCENT, Settings.MAX_PERCENT, saved.uiScalePercent());
        slider.setMajorTickSpacing(20);
        slider.setMinorTickSpacing(10);
        slider.setSnapToTicks(true);
        slider.setPaintTicks(true);
        slider.setOpaque(false);
        slider.putClientProperty("JSlider.isFilled", Boolean.TRUE);
        slider.addChangeListener(e -> refresh());

        JLabel small = new JLabel("A");
        small.setFont(Theme.font(Font.PLAIN, 12f));
        small.setForeground(Theme.MUTED);
        JLabel large = new JLabel("A");
        large.setFont(Theme.font(Font.PLAIN, 22f));
        large.setForeground(Theme.MUTED);
        JPanel row = new JPanel(new BorderLayout(Theme.px(10), 0));
        row.setOpaque(false);
        row.add(small, BorderLayout.WEST);
        row.add(slider, BorderLayout.CENTER);
        row.add(large, BorderLayout.EAST);
        row.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(WIDTH, Theme.px(48)));
        content.add(row);

        value.setFont(Theme.font(Font.BOLD, 13f));
        value.setForeground(Theme.TEXT);
        value.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        content.add(value);
        content.add(Box.createVerticalStrut(Theme.px(12)));

        preview.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        preview.setPreferredSize(new Dimension(WIDTH, Theme.px(80)));
        preview.setMaximumSize(new Dimension(WIDTH, Theme.px(80)));
        content.add(preview);
        content.add(Box.createVerticalStrut(Theme.px(8)));
        content.add(error);
        content.add(Box.createVerticalGlue());

        RoundedButton reset = new RoundedButton("Use 100%", Theme.PANEL);
        reset.addActionListener(e -> slider.setValue(Settings.DEFAULT_PERCENT));
        RoundedButton cancel = new RoundedButton("Cancel", Theme.PANEL);
        cancel.addActionListener(e -> dialog.dispose());
        RoundedButton save = new RoundedButton("Save", Theme.ACCENT);
        save.addActionListener(e -> save());
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        buttons.add(reset, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(10), 0));
        right.setOpaque(false);
        right.add(cancel);
        right.add(save);
        buttons.add(right, BorderLayout.EAST);
        buttons.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(WIDTH + Theme.px(10), Theme.px(40)));
        content.add(buttons);

        Dialogs.closeOnEscape(dialog, dialog::dispose);
        refresh();
    }

    void open() {
        dialog.setVisible(true);
    }

    private void refresh() {
        int percent = slider.getValue();
        value.setText(percent + "%" + (percent == Settings.DEFAULT_PERCENT ? "  (default)" : ""));
        preview.repaint();
    }

    private void save() {
        Settings settings = Settings.defaults().withUiScalePercent(slider.getValue());
        try {
            settings.save(dataDir);
        } catch (IOException e) {
            Dialogs.setText(error, "The setting could not be saved: " + e.getMessage(), WIDTH);
            return;
        }
        dialog.dispose();
        onSaved.accept(settings);
    }

    /** A sample line at the chosen size, so the slider shows what it does before anything is restarted. */
    private final class Preview extends JComponent {
        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.PANEL);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), Theme.px(16), Theme.px(16));
            float size = (float) (15f * slider.getValue() / 100.0);
            g.setFont(Theme.fontPx(Font.PLAIN, size));
            g.setColor(Theme.TEXT);
            java.awt.FontMetrics fm = g.getFontMetrics();
            g.setClip(0, 0, getWidth(), getHeight());
            g.drawString("Hello from PeerChat", Theme.px(18), (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }
    }
}
