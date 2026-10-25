package peerchat.ui;

import peerchat.pairing.PairRequest;
import peerchat.pairing.PairingEnd;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Duration;
import java.time.Instant;

/**
 * Shown on the device that receives a pairing request: it displays the code that must be typed on the other
 * device. Not modal, so messages keep arriving while it is open.
 */
@SuppressWarnings({"serial", "this-escape"})
final class IncomingPairDialog {

    private static final int TEXT_WIDTH = Theme.px(380);

    private final JDialog dialog;
    private final JLabel countdown = Dialogs.text(" ", TEXT_WIDTH, Theme.MUTED, 12f);
    private final Timer timer;
    private final Instant expiresAt;
    private boolean closed;

    IncomingPairDialog(java.awt.Window owner, PairRequest request, Runnable onReject) {
        this.expiresAt = request.expiresAt();
        String name = request.requester().name();
        dialog = Dialogs.create(owner, "Pairing request", false, Theme.px(460), Theme.px(380));
        dialog.setAlwaysOnTop(true);
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        content.add(Dialogs.title(name + " wants to pair"));
        content.add(Box.createVerticalStrut(Theme.px(4)));
        String os = request.requester().os().name();
        content.add(Dialogs.text(os.charAt(0) + os.substring(1).toLowerCase() + " \u00b7 " + request.requester().host(),
                TEXT_WIDTH, Theme.MUTED, 12f));
        content.add(Box.createVerticalStrut(Theme.px(16)));
        content.add(Dialogs.text("Type this code on " + name + " to confirm:", TEXT_WIDTH, Theme.TEXT, 13f));
        content.add(Box.createVerticalStrut(Theme.px(8)));

        JLabel code = new JLabel(request.code().substring(0, 3) + "  " + request.code().substring(3));
        code.setFont(new Font(Font.MONOSPACED, Font.BOLD, Theme.px(46)));
        code.setForeground(Theme.ACCENT);
        code.setAlignmentX(JLabel.LEFT_ALIGNMENT);
        content.add(code);
        content.add(Box.createVerticalStrut(Theme.px(8)));
        content.add(Dialogs.text("Only enter it on a device you are looking at yourself. If you did not start this, "
                + "press Reject.", TEXT_WIDTH, Theme.MUTED, 12f));
        content.add(Box.createVerticalStrut(Theme.px(8)));
        content.add(countdown);
        content.add(Box.createVerticalGlue());

        RoundedButton reject = new RoundedButton("Reject", Theme.PANEL);
        reject.addActionListener(e -> onReject.run());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(JPanel.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(TEXT_WIDTH + Theme.px(20), Theme.px(40)));
        buttons.add(reject);
        content.add(buttons);

        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onReject.run();
            }
        });
        Dialogs.closeOnEscape(dialog, onReject);

        timer = new Timer(500, e -> updateCountdown());
        updateCountdown();
        timer.start();
    }

    void open() {
        dialog.setVisible(true);
        dialog.toFront();
    }

    /** Closes the dialog; called when the request is over, however it ended. */
    void ended(PairingEnd end) {
        if (closed) return;
        closed = true;
        timer.stop();
        dialog.dispose();
    }

    private void updateCountdown() {
        long seconds = Math.max(0, Duration.between(Instant.now(), expiresAt).toSeconds());
        Dialogs.setText(countdown, "Valid for " + seconds / 60 + ":" + String.format("%02d", seconds % 60), TEXT_WIDTH);
    }
}
