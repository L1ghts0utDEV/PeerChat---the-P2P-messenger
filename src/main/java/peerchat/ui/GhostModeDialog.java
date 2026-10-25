package peerchat.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.function.Predicate;

/** Ghost Mode: while it is on, this device always looks offline and does not show up when others scan the network. */
@SuppressWarnings({"serial", "this-escape"})
final class GhostModeDialog {
    private static final int WIDTH = Theme.px(380);

    private final JDialog dialog;
    private final ToggleSwitch toggle;
    private final JLabel state = Dialogs.text(" ", WIDTH, Theme.MUTED, 13f);

    /**
     * @param onChange called when the switch is flipped; returns whether the change was applied (if not, the switch
     *                 goes back to where it was)
     */
    GhostModeDialog(Window owner, boolean initial, Predicate<Boolean> onChange) {
        dialog = Dialogs.create(owner, "Ghost Mode", true, Theme.px(430), Theme.px(330));
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        content.add(Dialogs.title("Ghost Mode"));
        content.add(Box.createVerticalStrut(Theme.px(8)));
        content.add(Dialogs.text("While Ghost Mode is on, this device always looks offline to everyone and does not "
                + "show up when other devices scan the network. Messages still arrive and send as usual.",
                WIDTH, Theme.MUTED, 13f));
        content.add(Box.createVerticalStrut(Theme.px(20)));

        JLabel label = new JLabel("Ghost Mode");
        label.setFont(Theme.font(Font.BOLD, 15f));
        label.setForeground(Theme.TEXT);
        toggle = new ToggleSwitch(initial);
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(label, BorderLayout.WEST);
        row.add(toggle, BorderLayout.EAST);
        row.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(WIDTH, Theme.px(36)));
        content.add(row);
        content.add(Box.createVerticalStrut(Theme.px(10)));
        content.add(state);
        content.add(Box.createVerticalStrut(Theme.px(14)));
        content.add(Dialogs.text("Anyone who already knows this device's address can still ask to pair with it, but "
                + "you have to confirm the code.", WIDTH, Theme.MUTED, 12f));
        content.add(Box.createVerticalGlue());

        RoundedButton close = new RoundedButton("Close", Theme.ACCENT);
        close.addActionListener(e -> dialog.dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        buttons.add(close);
        buttons.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(WIDTH, Theme.px(40)));
        content.add(buttons);

        toggle.onChange(() -> {
            boolean wanted = toggle.isOn();
            if (!onChange.test(wanted)) toggle.setOn(!wanted);
            refresh();
        });
        Dialogs.closeOnEscape(dialog, dialog::dispose);
        refresh();
    }

    void open() {
        dialog.setVisible(true);
    }

    private void refresh() {
        Dialogs.setText(state, toggle.isOn() ? "On. You look offline to everyone." : "Off. Others can see when you are online.",
                WIDTH);
        state.setForeground(toggle.isOn() ? Theme.ACCENT : Theme.MUTED);
    }
}
