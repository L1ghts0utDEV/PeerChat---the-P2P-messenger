package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.core.Version;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shows facts about this device that help when two devices do not find each other. */
@SuppressWarnings({"serial", "this-escape"})
final class DiagnosticsDialog {

    private final JDialog dialog;

    DiagnosticsDialog(java.awt.Window owner, AppRuntime runtime) {
        Map<String, String> facts = collect(runtime);

        dialog = Dialogs.create(owner, "Diagnostics", true, Theme.px(640), Theme.px(150) + facts.size() * Theme.px(34));
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new java.awt.BorderLayout(0, Theme.px(14)));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new javax.swing.BoxLayout(top, javax.swing.BoxLayout.Y_AXIS));
        top.add(Dialogs.title("This device"));
        content.add(top, java.awt.BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.insets = new Insets(Theme.px(4), 0, Theme.px(4), Theme.px(12));
        c.anchor = GridBagConstraints.WEST;
        for (Map.Entry<String, String> fact : facts.entrySet()) {
            c.gridx = 0;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            JLabel label = new JLabel(fact.getKey());
            label.setForeground(Theme.MUTED);
            label.setFont(Theme.font(Font.PLAIN, 12f));
            grid.add(label, c);

            c.gridx = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            JTextField value = new JTextField(fact.getValue());
            value.setEditable(false);
            value.setBorder(null);
            value.setOpaque(false);
            value.setForeground(Theme.TEXT);
            value.setFont(Theme.font(Font.PLAIN, 13f));
            grid.add(value, c);
            c.gridy++;
        }
        content.add(grid, java.awt.BorderLayout.CENTER);

        RoundedButton copy = new RoundedButton("Copy", Theme.PANEL);
        copy.addActionListener(e -> {
            StringBuilder text = new StringBuilder();
            facts.forEach((k, v) -> text.append(k).append(": ").append(v).append('\n'));
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text.toString()), null);
        });
        RoundedButton close = new RoundedButton("Close", Theme.ACCENT);
        close.addActionListener(e -> dialog.dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(10), 0));
        buttons.setOpaque(false);
        buttons.setPreferredSize(new Dimension(Theme.px(100), Theme.px(40)));
        buttons.add(copy);
        buttons.add(close);
        content.add(buttons, java.awt.BorderLayout.SOUTH);
        Dialogs.closeOnEscape(dialog, dialog::dispose);
    }

    void open() {
        dialog.setVisible(true);
    }

    private static Map<String, String> collect(AppRuntime runtime) {
        Map<String, String> facts = new LinkedHashMap<>();
        var me = runtime.me();
        facts.put("PeerChat version", Version.CURRENT);
        facts.put("Device name", me.deviceName());
        facts.put("Device ID", me.deviceId());
        facts.put("Operating system", me.os().name().charAt(0) + me.os().name().substring(1).toLowerCase());
        facts.put("Home network address", me.lanIp() != null ? me.lanIp() : "not found (no home network connection?)");
        facts.put("Listening on port", String.valueOf(runtime.port()));
        facts.put("Data folder", runtime.config().dataDir().toString());
        String database = runtime.database().file().toString();
        try {
            database += "  (schema " + runtime.database().schemaVersion() + ", " + runtime.database().journalMode() + ")";
            facts.put("Paired devices", String.valueOf(runtime.peers().all().size()));
        } catch (SQLException e) {
            database += "  (unreadable: " + e.getMessage() + ")";
        }
        facts.put("Database", database);
        facts.put("Java", System.getProperty("java.version") + " on " + System.getProperty("os.name"));
        return facts;
    }
}
