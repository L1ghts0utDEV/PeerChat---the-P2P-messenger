package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.db.Peer;
import peerchat.net.PeerInfo;
import peerchat.net.ProtocolException;
import peerchat.pairing.PairingAttempt;
import peerchat.pairing.PairingException;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.text.AbstractDocument;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * "Add a device": scans the home network, lists the PeerChat devices it finds, and lets the user pair with one of
 * them, or with an address typed in by hand. Modal: open() returns when the dialog is closed.
 */
@SuppressWarnings({"serial", "this-escape"})
final class AddDeviceDialog {
    private static final int WIDTH = Theme.px(470);

    private final JDialog dialog;
    private final AppRuntime runtime;
    private final Function<Consumer<PeerInfo>, List<PeerInfo>> scanner;
    private final Consumer<String> onPaired;

    private final DefaultListModel<PeerInfo> model = new DefaultListModel<>();
    private final JList<PeerInfo> list = new JList<>(model);
    private final Set<String> pairedIds = new HashSet<>();
    private final JLabel status = Dialogs.text(" ", WIDTH, Theme.MUTED, 12f);
    private final JLabel message = Dialogs.text(" ", WIDTH, Theme.DANGER, 12f);
    private final RoundedButton scanButton = new RoundedButton("Scan again", Theme.PANEL);
    private final RoundedButton pairSelected = new RoundedButton("Pair with selected", Theme.ACCENT);
    private final RoundedButton pairAddress = new RoundedButton("Pair", Theme.ACCENT);
    private final JTextField host = field();
    private final JTextField port = field();

    private volatile String statusText = " ";
    private volatile String messageText = " ";
    private int scanGeneration;
    private volatile boolean scanning;
    private boolean pairingBusy;
    private boolean closed;

    /**
     * @param scanner  runs a scan and returns everything found; it reports each device as soon as it is found.
     *                 In the app this is {@code runtime::scanNetwork}; tests can pass their own.
     * @param onPaired called with the new device's ID after a successful pairing (the dialog closes first)
     */
    AddDeviceDialog(Window owner, AppRuntime runtime, Function<Consumer<PeerInfo>, List<PeerInfo>> scanner,
                    Consumer<String> onPaired) {
        this.runtime = runtime;
        this.scanner = scanner;
        this.onPaired = onPaired;

        dialog = Dialogs.create(owner, "Add a device", true, WIDTH + Theme.px(50), Theme.px(640));
        JPanel content = (JPanel) dialog.getContentPane();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        content.add(Dialogs.title("Add a device"));
        content.add(Box.createVerticalStrut(Theme.px(6)));
        content.add(Dialogs.text("PeerChat has to be running on the other device too. It will show a 6-digit code "
                + "that you type here.", WIDTH, Theme.MUTED, 13f));
        content.add(Box.createVerticalStrut(Theme.px(16)));

        JPanel header = new JPanel(new java.awt.BorderLayout());
        header.setOpaque(false);
        header.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        header.setMaximumSize(new Dimension(WIDTH, Theme.px(40)));
        JLabel found = new JLabel("Devices on your network");
        found.setFont(Theme.font(Font.BOLD, 14f));
        found.setForeground(Theme.TEXT);
        header.add(found, java.awt.BorderLayout.WEST);
        header.add(scanButton, java.awt.BorderLayout.EAST);
        content.add(header);
        content.add(Box.createVerticalStrut(Theme.px(8)));

        list.setCellRenderer(new DeviceRow());
        list.setFixedCellHeight(Theme.px(58));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.PANEL);
        list.addListSelectionListener(e -> updateButtons());
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() != 2) return;
                int index = list.locationToIndex(e.getPoint());
                if (index >= 0 && list.getCellBounds(index, index).contains(e.getPoint())) {
                    list.setSelectedIndex(index);
                    pairWithSelected();
                }
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(new LineBorder(Theme.DIVIDER, Theme.px(1)));
        scroll.getViewport().setBackground(Theme.PANEL);
        scroll.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        scroll.setPreferredSize(new Dimension(WIDTH, Theme.px(190)));
        scroll.setMaximumSize(new Dimension(WIDTH, Theme.px(190)));
        content.add(scroll);
        content.add(Box.createVerticalStrut(Theme.px(8)));
        content.add(status);
        content.add(Box.createVerticalStrut(Theme.px(18)));

        JLabel manual = new JLabel("Connect by IP address");
        manual.setFont(Theme.font(Font.BOLD, 14f));
        manual.setForeground(Theme.TEXT);
        manual.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        content.add(manual);
        content.add(Box.createVerticalStrut(Theme.px(4)));
        content.add(Dialogs.text("Use this if the scan does not find the device, for example because it uses another "
                + "port.", WIDTH, Theme.MUTED, 12f));
        content.add(Box.createVerticalStrut(Theme.px(10)));
        content.add(addressRow());
        content.add(Box.createVerticalStrut(Theme.px(8)));
        content.add(message);
        content.add(Box.createVerticalGlue());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(10), 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(WIDTH + Theme.px(20), Theme.px(40)));
        RoundedButton close = new RoundedButton("Close", Theme.PANEL);
        close.addActionListener(e -> close());
        buttons.add(close);
        buttons.add(pairSelected);
        content.add(buttons);

        port.setText(String.valueOf(runtime.config().port()));
        ((AbstractDocument) port.getDocument()).setDocumentFilter(new EnterCodeDialog.DigitsOnly(5));
        host.addActionListener(e -> pairByAddress());
        port.addActionListener(e -> pairByAddress());
        scanButton.addActionListener(e -> startScan());
        pairSelected.addActionListener(e -> pairWithSelected());
        pairAddress.addActionListener(e -> pairByAddress());
        pairSelected.setEnabled(false);

        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
        Dialogs.closeOnEscape(dialog, this::close);
    }

    /** Starts the first scan and shows the dialog. Returns when it is closed. */
    void open() {
        startScan();
        dialog.setVisible(true);
    }

    // ------------------------------------------------------------------ for tests

    int foundCount() {
        return model.size();
    }

    String statusText() {
        return statusText;
    }

    String messageText() {
        return messageText;
    }

    boolean isScanning() {
        return scanning;
    }

    void close() {
        closed = true;
        scanGeneration++;
        dialog.dispose();
    }

    // ------------------------------------------------------------------ scanning

    private void startScan() {
        if (closed || scanning) return;
        int generation = ++scanGeneration;
        scanning = true;
        model.clear();
        loadPairedIds();
        setStatus("Scanning your network\u2026");
        clearMessage();
        updateButtons();
        Thread.ofVirtual().start(() -> {
            List<PeerInfo> result;
            boolean failed = false;
            try {
                result = scanner.apply(info -> SwingUtilities.invokeLater(() -> addFound(generation, info)));
            } catch (RuntimeException e) {
                result = List.of();
                failed = true;
            }
            List<PeerInfo> all = result;
            boolean scanFailed = failed;
            SwingUtilities.invokeLater(() -> scanDone(generation, all, scanFailed));
        });
    }

    private void addFound(int generation, PeerInfo info) {
        if (closed || generation != scanGeneration || contains(info.deviceId())) return;
        model.addElement(info);
        if (list.getSelectedIndex() < 0) list.setSelectedIndex(0);
    }

    private void scanDone(int generation, List<PeerInfo> result, boolean failed) {
        if (closed || generation != scanGeneration) return;
        for (PeerInfo info : result) {
            if (!contains(info.deviceId())) model.addElement(info);
        }
        sortFound();
        if (failed) {
            setStatus("The scan failed. You can still connect by IP address below.");
        } else if (model.isEmpty()) {
            setStatus(runtime.me().lanIp() == null
                    ? "No home network connection found."
                    : "No devices found. Is PeerChat running on the other device?");
        } else {
            setStatus("Found " + model.size() + (model.size() == 1 ? " device." : " devices."));
        }
        if (list.getSelectedIndex() < 0 && !model.isEmpty()) list.setSelectedIndex(0);
        scanning = false;
        updateButtons();
    }

    private boolean contains(String deviceId) {
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).deviceId().equals(deviceId)) return true;
        }
        return false;
    }

    private void sortFound() {
        PeerInfo selected = list.getSelectedValue();
        List<PeerInfo> sorted = new ArrayList<>();
        for (int i = 0; i < model.size(); i++) sorted.add(model.get(i));
        sorted.sort(Comparator.comparing((PeerInfo p) -> p.name().toLowerCase()).thenComparing(PeerInfo::host));
        model.clear();
        for (PeerInfo info : sorted) model.addElement(info);
        if (selected != null) list.setSelectedValue(selected, true);
    }

    private void loadPairedIds() {
        pairedIds.clear();
        try {
            for (Peer peer : runtime.peers().all()) pairedIds.add(peer.deviceId());
        } catch (SQLException e) {
            // the "Paired" tags are only a hint, so a database problem is not worth an error here
        }
    }

    // ------------------------------------------------------------------ pairing

    private void pairWithSelected() {
        PeerInfo selected = list.getSelectedValue();
        if (selected == null) return;
        pairWith(selected.host(), runtime.config().port(), selected.deviceId());
    }

    private void pairByAddress() {
        String address = host.getText().strip();
        if (address.isEmpty() || address.chars().anyMatch(Character::isWhitespace)) {
            showError("Enter the IP address of the other device, for example 192.168.178.20.");
            host.requestFocusInWindow();
            return;
        }
        int portNumber;
        try {
            portNumber = Integer.parseInt(port.getText().strip());
        } catch (NumberFormatException e) {
            portNumber = -1;
        }
        if (portNumber < 1 || portNumber > 65535) {
            showError("The port must be a number from 1 to 65535.");
            port.requestFocusInWindow();
            return;
        }
        pairWith(address, portNumber, null);
    }

    private void pairWith(String targetHost, int targetPort, String expectedDeviceId) {
        if (pairingBusy || closed) return;
        pairingBusy = true;
        showProgress("Contacting " + targetHost + "\u2026");
        updateButtons();
        Thread.ofVirtual().start(() -> {
            try {
                PairingAttempt attempt = runtime.pairing().begin(targetHost, targetPort, expectedDeviceId);
                SwingUtilities.invokeLater(() -> enterCode(attempt));
            } catch (PairingException e) {
                failLater(e.getMessage());
            } catch (ProtocolException e) {
                failLater(targetHost + " did not answer like PeerChat.");
            } catch (IOException e) {
                failLater("Could not reach " + targetHost + ":" + targetPort + ". Is PeerChat running there, and is port "
                        + targetPort + " open in its firewall?");
            } catch (RuntimeException e) {
                failLater("That address cannot be used.");
            }
        });
    }

    private void failLater(String text) {
        SwingUtilities.invokeLater(() -> {
            pairingBusy = false;
            showError(text);
            updateButtons();
        });
    }

    private void enterCode(PairingAttempt attempt) {
        if (closed) {
            Thread.ofVirtual().start(attempt::cancel);
            return;
        }
        clearMessage();
        EnterCodeDialog enter = new EnterCodeDialog(dialog, attempt);
        enter.setVisible(true);
        pairingBusy = false;
        if (enter.paired()) {
            String deviceId = attempt.remote().deviceId();
            close();
            onPaired.accept(deviceId);
        } else if (!closed) {
            updateButtons();
        }
    }

    // ------------------------------------------------------------------ small helpers

    private void updateButtons() {
        pairSelected.setEnabled(!pairingBusy && list.getSelectedValue() != null);
        pairAddress.setEnabled(!pairingBusy);
        scanButton.setEnabled(!scanning && !pairingBusy);
        host.setEnabled(!pairingBusy);
        port.setEnabled(!pairingBusy);
    }

    private void setStatus(String text) {
        statusText = text;
        Dialogs.setText(status, text, WIDTH);
    }

    private void showError(String text) {
        messageText = text;
        message.setForeground(Theme.DANGER);
        Dialogs.setText(message, text, WIDTH);
    }

    private void showProgress(String text) {
        messageText = text;
        message.setForeground(Theme.MUTED);
        Dialogs.setText(message, text, WIDTH);
    }

    private void clearMessage() {
        messageText = " ";
        Dialogs.setText(message, " ", WIDTH);
    }

    private JPanel addressRow() {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        row.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(WIDTH, Theme.px(70)));
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(0, 0, Theme.px(4), Theme.px(8));
        c.gridy = 0;
        c.gridx = 0;
        row.add(smallLabel("Address"), c);
        c.gridx = 1;
        row.add(smallLabel("Port"), c);
        c.gridy = 1;
        c.insets = new Insets(0, 0, 0, Theme.px(8));
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;
        c.weightx = 1;
        host.setPreferredSize(new Dimension(Theme.px(200), Theme.px(36)));
        row.add(host, c);
        c.gridx = 1;
        c.weightx = 0;
        port.setPreferredSize(new Dimension(Theme.px(80), Theme.px(36)));
        row.add(port, c);
        c.gridx = 2;
        c.insets = new Insets(0, 0, 0, 0);
        c.fill = GridBagConstraints.NONE;
        row.add(pairAddress, c);
        return row;
    }

    private static JLabel smallLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 11f));
        label.setForeground(Theme.MUTED);
        return label;
    }

    private static JTextField field() {
        JTextField field = new JTextField();
        field.setFont(Theme.font(Font.PLAIN, 14f));
        field.setBackground(Theme.PANEL);
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.TEXT);
        field.setBorder(new CompoundBorder(new LineBorder(Theme.DIVIDER, Theme.px(1), true), new EmptyBorder(Theme.px(4), Theme.px(10), Theme.px(4), Theme.px(10))));
        return field;
    }

    private static String capitalise(String text) {
        return text.isEmpty() ? text : text.charAt(0) + text.substring(1).toLowerCase();
    }

    // ------------------------------------------------------------------ list rows

    /** One found device: round picture, name, system and address, and a "Paired" tag. */
    private final class DeviceRow extends JComponent implements javax.swing.ListCellRenderer<PeerInfo> {
        private PeerInfo info;
        private boolean selected;

        @Override
        public Component getListCellRendererComponent(JList<? extends PeerInfo> l, PeerInfo value, int index,
                                                      boolean isSelected, boolean hasFocus) {
            this.info = value;
            this.selected = isSelected;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Theme.px(100), Theme.px(58));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            if (info == null) return;
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(selected ? Theme.SELECTED : Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            Painters.avatar(g, Theme.px(14), Theme.px(11), Theme.px(36), Theme.initials(info.name()), Theme.avatarColor(info.deviceId()));

            boolean paired = pairedIds.contains(info.deviceId());
            int textRight = getWidth() - Theme.px(14);
            if (paired) {
                g.setFont(Theme.font(Font.BOLD, 11f));
                FontMetrics fm = g.getFontMetrics();
                int tagWidth = fm.stringWidth("Paired") + Theme.px(16);
                int tagX = getWidth() - Theme.px(14) - tagWidth;
                g.setColor(Painters.withAlpha(Theme.OK, 45));
                g.fillRoundRect(tagX, (getHeight() - Theme.px(22)) / 2, tagWidth, Theme.px(22), Theme.px(22), Theme.px(22));
                g.setColor(Theme.OK);
                g.drawString("Paired", tagX + Theme.px(8), (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                textRight = tagX - Theme.px(10);
            }

            g.setClip(0, 0, textRight, getHeight());
            g.setFont(Theme.font(Font.BOLD, 14f));
            g.setColor(Theme.TEXT);
            RichText.draw(g, info.name(), Theme.px(62), Theme.px(25));
            g.setFont(Theme.font(Font.PLAIN, 12f));
            g.setColor(Theme.MUTED);
            String os = info.os().name().equals("UNKNOWN") ? "Unknown system" : capitalise(info.os().name());
            g.drawString(os + " \u00b7 " + info.host(), Theme.px(62), Theme.px(43));
            g.dispose();
        }
    }
}
