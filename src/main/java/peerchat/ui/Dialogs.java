package peerchat.ui;

import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.border.EmptyBorder;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

/** Shared pieces for the dialogs so that they all look alike. */
final class Dialogs {
    private Dialogs() {}

    /** A dark dialog with padding. Fill its content pane (a JPanel) with components. */
    static JDialog create(Window owner, String title, boolean modal, int width, int height) {
        JDialog dialog = new JDialog(owner, title, modal ? JDialog.DEFAULT_MODALITY_TYPE : JDialog.ModalityType.MODELESS);
        JPanel content = new JPanel();
        content.setBackground(Theme.BG);
        content.setBorder(new EmptyBorder(Theme.px(22), Theme.px(24), Theme.px(20), Theme.px(24)));
        dialog.setContentPane(content);
        dialog.setSize(new Dimension(width, height));
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(owner);
        return dialog;
    }

    static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.BOLD, 19f));
        label.setForeground(Theme.TEXT);
        label.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return label;
    }

    /** A paragraph of wrapped text. */
    static JLabel text(String text, int widthPx, Color color, float size) {
        JLabel label = new JLabel("<html><body width='" + widthPx + "'>" + escape(text) + "</body></html>");
        label.setFont(Theme.font(Font.PLAIN, size));
        label.setForeground(color);
        label.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return label;
    }

    static void setText(JLabel label, String text, int widthPx) {
        label.setText("<html><body width='" + widthPx + "'>" + escape(text) + "</body></html>");
    }

    static void closeOnEscape(JDialog dialog, Runnable onClose) {
        dialog.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        dialog.getRootPane().getActionMap().put("close", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                onClose.run();
            }
        });
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
    }
}
