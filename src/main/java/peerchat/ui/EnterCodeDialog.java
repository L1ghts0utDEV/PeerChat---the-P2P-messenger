package peerchat.ui;

import peerchat.pairing.PairResult;
import peerchat.pairing.PairingAttempt;

import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.AbstractDocument;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;

/**
 * Asks the user for the 6-digit code that the other device is showing, checks it on this device, and then
 * completes the pairing. Modal: setVisible(true) returns when the dialog is closed; then ask paired().
 */
@SuppressWarnings({"serial", "this-escape"})
final class EnterCodeDialog {

    private static final int TEXT_WIDTH = Theme.px(340);

    private final JDialog dialog;
    private final PairingAttempt attempt;
    private final JTextField code = new JTextField();
    private final JLabel message = Dialogs.text(" ", TEXT_WIDTH, Theme.DANGER, 13f);
    private final RoundedButton pair = new RoundedButton("Pair", Theme.ACCENT);
    private final RoundedButton cancel = new RoundedButton("Cancel", Theme.PANEL);

    private PairResult result;
    private boolean finished;

    EnterCodeDialog(java.awt.Window owner, PairingAttempt attempt) {
        this.attempt = attempt;
        dialog = Dialogs.create(owner, "Pair with " + attempt.remote().name(), true, Theme.px(420), Theme.px(340));
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        content.add(Dialogs.title("Pair with " + attempt.remote().name()));
        content.add(javax.swing.Box.createVerticalStrut(Theme.px(4)));
        content.add(Dialogs.text(capitalise(attempt.remote().os().name()) + " \u00b7 " + attempt.remote().host(),
                TEXT_WIDTH, Theme.MUTED, 12f));
        content.add(javax.swing.Box.createVerticalStrut(Theme.px(14)));
        content.add(Dialogs.text("Enter the 6-digit code that is showing on " + attempt.remote().name() + " now.",
                TEXT_WIDTH, Theme.TEXT, 13f));
        content.add(javax.swing.Box.createVerticalStrut(Theme.px(14)));

        code.setFont(new Font(Font.MONOSPACED, Font.BOLD, Theme.px(30)));
        code.setHorizontalAlignment(JTextField.CENTER);
        code.setForeground(Theme.TEXT);
        code.setCaretColor(Theme.TEXT);
        code.setAlignmentX(JTextField.LEFT_ALIGNMENT);
        code.setMaximumSize(new Dimension(TEXT_WIDTH, Theme.px(52)));
        code.setPreferredSize(new Dimension(TEXT_WIDTH, Theme.px(52)));
        ((AbstractDocument) code.getDocument()).setDocumentFilter(new DigitsOnly(6));
        code.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }
        });
        code.addActionListener(e -> submit());
        content.add(code);
        content.add(javax.swing.Box.createVerticalStrut(Theme.px(10)));
        content.add(message);
        content.add(javax.swing.Box.createVerticalGlue());

        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, Theme.px(10), 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(TEXT_WIDTH + Theme.px(20), Theme.px(40)));
        buttons.add(cancel);
        buttons.add(pair);
        content.add(buttons);

        pair.setEnabled(false);
        pair.addActionListener(e -> submit());
        cancel.addActionListener(e -> close());
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
        Dialogs.closeOnEscape(dialog, this::close);
        dialog.getRootPane().setDefaultButton(pair);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                code.requestFocusInWindow();
            }
        });
    }

    void setVisible(boolean visible) {
        dialog.setVisible(visible);
    }

    /** True if the pairing was completed. */
    boolean paired() {
        return result == PairResult.PAIRED;
    }

    // ------------------------------------------------------------------ actions

    private void changed() {
        pair.setEnabled(!finished && code.getText().length() == 6);
    }

    private void submit() {
        if (finished || code.getText().length() != 6) return;
        if (!attempt.checkCode(code.getText())) {
            int left = attempt.triesLeft();
            if (left == 0) {
                fail("That was the wrong code three times, so the pairing was cancelled. Please start again.");
                runInBackground(attempt::cancel);
            } else {
                Dialogs.setText(message, "That is not the code. " + left + (left == 1 ? " try left." : " tries left."),
                        TEXT_WIDTH);
                code.selectAll();
                code.requestFocusInWindow();
            }
            return;
        }

        busy("Pairing\u2026");
        Thread.ofVirtual().start(() -> {
            try {
                PairResult outcome = attempt.complete();
                SwingUtilities.invokeLater(() -> completed(outcome));
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> fail("Pairing failed: " + e.getMessage()));
            }
        });
    }

    private void completed(PairResult outcome) {
        result = outcome;
        switch (outcome) {
            case PAIRED -> {
                finished = true;
                dialog.dispose();
            }
            case NO_SESSION -> fail("The other device no longer has this request (it was rejected or ran out of time). "
                    + "Please start again.");
            case BAD_PROOF -> fail("The other device did not accept the pairing. Please start again.");
            case LOCKED -> fail("The other device cancelled the request after too many wrong attempts.");
        }
    }

    private void busy(String text) {
        Dialogs.setText(message, text, TEXT_WIDTH);
        message.setForeground(Theme.MUTED);
        code.setEnabled(false);
        pair.setEnabled(false);
        cancel.setEnabled(false);
    }

    private void fail(String text) {
        finished = true;
        Dialogs.setText(message, text, TEXT_WIDTH);
        message.setForeground(Theme.DANGER);
        code.setEnabled(false);
        pair.setVisible(false);
        cancel.setText("Close");
        cancel.setEnabled(true);
        dialog.getRootPane().setDefaultButton(null);
    }

    private void close() {
        if (!finished && result == null) {
            finished = true;
            runInBackground(attempt::cancel);
        }
        dialog.dispose();
    }

    private static void runInBackground(Runnable task) {
        Thread.ofVirtual().start(task);
    }

    private static String capitalise(String name) {
        return name.charAt(0) + name.substring(1).toLowerCase();
    }

    /** Lets only digits through, up to a maximum length. */
    static final class DigitsOnly extends DocumentFilter {
        private final int max;

        DigitsOnly(int max) {
            this.max = max;
        }

        @Override
        public void insertString(FilterBypass fb, int offset, String text, AttributeSet attr) throws BadLocationException {
            replace(fb, offset, 0, text, attr);
        }

        @Override
        public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                throws BadLocationException {
            String digits = text == null ? "" : text.replaceAll("[^0-9]", "");
            int room = max - (fb.getDocument().getLength() - length);
            if (room <= 0 && length == 0) return;
            if (digits.length() > room) digits = digits.substring(0, Math.max(0, room));
            super.replace(fb, offset, length, digits, attrs);
        }
    }
}
