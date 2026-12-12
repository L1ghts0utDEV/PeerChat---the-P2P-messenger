package peerchat.ui;

import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The small dialog where the private nickname of a device is set, changed or removed. */
final class NicknameDialog {
    private NicknameDialog() {}

    /**
     * @param deviceName the device's own name, shown for reference
     * @param current    the current nickname, or null
     * @param onSave     gets the new nickname (not yet cleaned); an empty text removes the nickname
     */
    static void show(Window owner, String deviceName, String current, Supplier<List<String>> recents,
                     Consumer<String> emojiUsed, Consumer<String> onSave) {
        int textWidth = Theme.px(372);
        JDialog dialog = Dialogs.create(owner, "Nickname", true, Theme.px(420), Theme.px(272));
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        content.add(Dialogs.title("Nickname"));
        content.add(Box.createVerticalStrut(Theme.px(4)));
        content.add(Dialogs.text("Only you see this name. It replaces the device name everywhere in PeerChat on this computer.",
                textWidth, Theme.MUTED, 12f));
        content.add(Box.createVerticalStrut(Theme.px(14)));
        content.add(Dialogs.text("Device name: " + deviceName, textWidth, Theme.TEXT, 13f));
        content.add(Box.createVerticalStrut(Theme.px(10)));

        EmojiTextArea field = new EmojiTextArea();
        field.setLineWrap(false);
        field.setFont(Theme.font(Font.PLAIN, 14f));
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.TEXT);
        field.setOpaque(false);
        field.setBorder(new EmptyBorder(Theme.px(12), Theme.px(14), 0, Theme.px(4)));
        ((AbstractDocument) field.getDocument()).setDocumentFilter(new SingleLine());
        if (current != null) field.setText(current);
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                adjustFont(field);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                adjustFont(field);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                adjustFont(field);
            }
        });

        JPanel box = new FieldBox();
        box.setLayout(new BorderLayout());
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.setMaximumSize(new Dimension(textWidth, Theme.px(46)));
        box.setPreferredSize(new Dimension(textWidth, Theme.px(46)));
        box.add(field, BorderLayout.CENTER);
        if (Emoji.available()) {
            EmojiButton[] button = new EmojiButton[1];
            button[0] = new EmojiButton(() -> {
                if (EmojiPicker.justClosed()) return;
                EmojiPicker.show(dialog, button[0], recents.get(), emoji -> {
                    field.replaceSelection(emoji);
                    field.requestFocusInWindow();
                    emojiUsed.accept(emoji);
                });
            });
            JPanel east = new JPanel(new FlowLayout(FlowLayout.CENTER, Theme.px(8), Theme.px(8)));
            east.setOpaque(false);
            east.add(button[0]);
            box.add(east, BorderLayout.EAST);
        }
        content.add(box);
        content.add(Box.createVerticalGlue());

        RoundedButton save = new RoundedButton("Save", Theme.ACCENT);
        RoundedButton cancel = new RoundedButton("Cancel", Theme.PANEL);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(10), 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(textWidth + Theme.px(20), Theme.px(40)));
        if (current != null) {
            RoundedButton reset = new RoundedButton("Use device name", Theme.PANEL);
            reset.addActionListener(e -> {
                dialog.dispose();
                onSave.accept("");
            });
            buttons.add(reset);
        }
        buttons.add(cancel);
        buttons.add(save);
        content.add(buttons);

        save.addActionListener(e -> {
            String text = field.getText();
            dialog.dispose();
            onSave.accept(text);
        });
        cancel.addActionListener(e -> dialog.dispose());
        field.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "save");
        field.getActionMap().put("save", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                save.doClick();
            }
        });
        Dialogs.closeOnEscape(dialog, dialog::dispose);
        dialog.getRootPane().setDefaultButton(save);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                field.requestFocusInWindow();
                field.selectAll();
            }
        });
        dialog.setVisible(true);
    }

    /** Other scripts need the system font; the emoji are drawn as pictures and need nothing. */
    private static void adjustFont(EmojiTextArea field) {
        SwingUtilities.invokeLater(() -> {
            Font wanted = Fonts.forText(Theme.font(Font.PLAIN, 14f), RichText.withoutEmoji(field.getText()));
            if (!wanted.equals(field.getFont())) field.setFont(wanted);
        });
    }

    private static final class FieldBox extends JPanel {
        private static final long serialVersionUID = 1L;

        FieldBox() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.PANEL);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), Theme.px(16), Theme.px(16));
            g.dispose();
        }
    }

    /** A nickname is one line: line breaks that are typed or pasted become spaces. */
    private static final class SingleLine extends DocumentFilter {
        @Override
        public void insertString(FilterBypass fb, int offset, String text, AttributeSet attributes)
                throws BadLocationException {
            super.insertString(fb, offset, flat(text), attributes);
        }

        @Override
        public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attributes)
                throws BadLocationException {
            super.replace(fb, offset, length, flat(text), attributes);
        }

        private static String flat(String text) {
            return text == null ? null : text.replaceAll("[\\r\\n]+", " ");
        }
    }
}
