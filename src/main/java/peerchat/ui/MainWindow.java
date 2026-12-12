package peerchat.ui;

import peerchat.app.AppRuntime;
import peerchat.chat.MessageListener;
import peerchat.chat.Rooms;
import peerchat.chat.SendHandle;
import peerchat.chat.DeliveryResult;
import peerchat.chat.UnpairHandle;
import peerchat.app.UnreadCounts;
import peerchat.autostart.Autostart;
import peerchat.core.Settings;
import peerchat.taskbar.TaskbarBadge;
import peerchat.db.Peer;
import peerchat.db.SettingsStore;
import peerchat.db.StoredMessage;
import peerchat.pairing.PairRequest;
import peerchat.pairing.PairingEnd;
import peerchat.pairing.PairingListener;
import peerchat.presence.PresenceListener;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The PeerChat window: chat list on the left, the open chat on the right. All methods must be called on the Swing
 * thread; events from the background threads are handed over with invokeLater.
 */
public final class MainWindow {
    private static final System.Logger LOG = System.getLogger("peerchat.ui");
    private static final int FOOTER_MESSAGE_MILLIS = 6000;
    private static final int WINDOW_SAVE_DELAY_MILLIS = 1000;
    private static final String LAST_ROOM_KEY = "last_room";
    private static final String NOTIFICATIONS_KEY = "notifications";

    private final AppRuntime runtime;
    private final String meId;
    private final JFrame frame = new JFrame("PeerChat");
    private final SidebarPanel sidebar;
    private final ChatPanel chat;
    private final Timer footerTimer;

    /** Device ID to name; also remembers devices that were unpaired, so that their old messages keep a name. */
    private final Map<String, String> names = new HashMap<>();
    private final UnreadCounts unread;
    private final SettingsStore settings;
    private final Nicknames nicknames;
    private final EmojiRecents recents;
    private final Timer windowSaveTimer;
    private Rectangle normalBounds;
    /** Desktop notifications; null if this system has no way to show them. */
    private final MessageNotifier notifications;
    private boolean notificationsOn;
    private List<ChatEntry> entries = List.of();
    private String currentRoom;
    private IncomingPairDialog incoming;
    private boolean exitOnClose = true;
    private boolean disposed;
    /** The unread count on the taskbar icon. Stays null until the window is opened for real, so tests never touch it. */
    private TaskbarBadge badge;
    /** The tray icon; null on systems that have none. With it, closing the window hides PeerChat instead of quitting. */
    private Tray tray;
    /** Lets tests use a fake tray while keeping the window from ending the program. */
    private boolean trayForTests;
    private boolean hiddenInTray;
    private static final String TRAY_HINT_KEY = "tray_hint_shown";

    public MainWindow(AppRuntime runtime) {
        Look.install();
        this.runtime = runtime;
        this.meId = runtime.me().deviceId();
        names.put(meId, runtime.me().deviceName());
        this.settings = new SettingsStore(runtime.database());
        this.nicknames = new Nicknames(settings);
        this.recents = loadRecents();
        this.unread = UnreadCounts.load(settings, this::isKnownRoom);
        Image trayImage = icons().stream().max(java.util.Comparator.comparingInt(img -> img.getWidth(null))).orElse(null);
        this.tray = Trays.create(trayImage, this::showWindow, this::quit);
        this.notifications = Notifiers.choose(tray)
                .map(notifier -> new MessageNotifier(notifier, System::currentTimeMillis)).orElse(null);
        this.notificationsOn = readBoolean(NOTIFICATIONS_KEY, true);

        sidebar = new SidebarPanel(runtime.me().deviceName(), this::openAddDevice);
        chat = new ChatPanel(new ChatPanel.Handler() {
            @Override
            public void send(String text) {
                sendMessage(text);
            }

            @Override
            public void retry(String messageId) {
                retryMessage(messageId);
            }

            @Override
            public void unpair() {
                ChatEntry entry = entryFor(currentRoom);
                if (entry != null && entry.kind() == ChatEntry.Kind.DEVICE) confirmUnpair(entry);
            }

            @Override
            public void addDevice() {
                openAddDevice();
            }

            @Override
            public void editNickname() {
                MainWindow.this.editNickname(entryFor(currentRoom));
            }

            @Override
            public java.util.List<String> recentEmoji() {
                return recents.list();
            }

            @Override
            public void emojiUsed(String emoji) {
                rememberEmoji(emoji);
            }
        });
        sidebar.onSelect(entry -> selectRoom(entry.roomId()));
        sidebar.onUnpair(this::confirmUnpair);
        sidebar.onNickname(this::editNickname);
        sidebar.onMenu(this::showMenu);

        footerTimer = new Timer(FOOTER_MESSAGE_MILLIS, e -> sidebar.setFooter(defaultFooter()));
        footerTimer.setRepeats(false);
        sidebar.setFooter(defaultFooter());

        frame.setIconImages(icons());
        installShortcuts();
        frame.setLayout(new BorderLayout());
        frame.add(sidebar, BorderLayout.WEST);
        frame.add(chat, BorderLayout.CENTER);
        frame.getContentPane().setBackground(Theme.BG);
        // never open larger than the screen, which matters when the window is drawn at a large scale
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setMinimumSize(new Dimension(Math.min(Theme.px(760), usable.width), Math.min(Theme.px(480), usable.height)));
        frame.setSize(Math.min(Theme.px(1040), usable.width - 40), Math.min(Theme.px(700), usable.height - 40));
        frame.setLocationRelativeTo(null);
        restoreWindow(usable);
        windowSaveTimer = new Timer(WINDOW_SAVE_DELAY_MILLIS, e -> saveWindow());
        windowSaveTimer.setRepeats(false);
        frame.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                windowChanged();
            }

            @Override
            public void componentMoved(ComponentEvent e) {
                windowChanged();
            }
        });
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closeRequested();
            }

            @Override
            public void windowActivated(WindowEvent e) {
                clearUnread(currentRoom);
            }
        });

        Events events = new Events();
        runtime.events().addMessageListener(events);
        runtime.events().addPairingListener(events);
        runtime.events().addPresenceListener(events);
        // online means: PeerChat is running and the window is not minimized
        frame.addWindowStateListener(e -> runtime.presence().setWindowActive((e.getNewState() & Frame.ICONIFIED) == 0));

        refreshSidebar();
        selectStartChat();
        if (runtime.interruptedMessages() > 0) {
            int n = runtime.interruptedMessages();
            flash(n == 1 ? "1 message was not delivered" : n + " messages were not delivered");
        }
    }

    /** Shows the window. */
    public void open() {
        installShowHandler();
        frame.setVisible(true);
        ensureBadge();
        if (exitOnClose && backgroundWanted() && tray != null) tray.ensure();
        updateTitle();
        chat.focusInput();
    }

    /**
     * Starts without showing the window: PeerChat waits in the tray (this is how it starts when it is set to start at
     * log in). Without a usable tray there would be no way to reach it, so the window is shown after all.
     */
    public void openHidden() {
        installShowHandler();
        if (tray == null || !tray.ensure()) {
            open();
            return;
        }
        hiddenInTray = true;
        runtime.presence().setWindowActive(true);
        updateTitle();
    }

    /** Brings the window back from the tray, or up from behind other windows. Can be called from any thread. */
    public void showWindow() {
        SwingUtilities.invokeLater(() -> {
            if (disposed) return;
            hiddenInTray = false;
            frame.setVisible(true);
            frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
            frame.toFront();
            frame.requestFocus();
            runtime.presence().setWindowActive(true);
            ensureBadge();
            updateTitle();
            chat.focusInput();
        });
    }

    /** A second PeerChat started on this computer asks this one to show itself. */
    private void installShowHandler() {
        if (exitOnClose) runtime.setShowHandler(this::showWindow);
    }

    private void ensureBadge() {
        if (exitOnClose && badge == null && frame.isShowing()) badge = TaskbarBadge.create(frame);
    }

    private boolean backgroundWanted() {
        return Settings.load(runtime.config().dataDir()).runInBackground();
    }

    /** Closing the window: hide it in the tray if PeerChat is set up to keep running, otherwise quit. */
    private void closeRequested() {
        if (disposed) return;
        if ((exitOnClose || trayForTests) && tray != null && backgroundWanted() && tray.ensure()) {
            hideToTray();
        } else {
            quit();
        }
    }

    private void hideToTray() {
        saveWindow();
        frame.setVisible(false);
        hiddenInTray = true;
        // PeerChat still listens and can be reached, so a window in the tray counts as online
        runtime.presence().setWindowActive(true);
        updateTitle();
        showTrayHintOnce();
    }

    private void showTrayHintOnce() {
        if (readBoolean(TRAY_HINT_KEY, false)) return;
        try {
            settings.putBoolean(TRAY_HINT_KEY, true);
        } catch (SQLException e) {
            // the hint may show once more next time
        }
        if (notifications != null) {
            notifications.sink().show("PeerChat is still running",
                    "It waits in the tray so you keep getting messages. Click the icon to open it, or use its menu to quit.");
        }
    }

    /** Tests swap in a fake tray; with one, closing the window hides it even though the program is not ending. */
    void useTrayForTests(Tray fake) {
        this.tray = fake;
        this.trayForTests = true;
    }

    boolean isHiddenInTray() {
        return hiddenInTray;
    }

    /** Tests and the screenshot tool turn this off so that closing the window does not end the program. */
    public void setExitOnClose(boolean exitOnClose) {
        this.exitOnClose = exitOnClose;
    }

    public JFrame frame() {
        return frame;
    }

    // ------------------------------------------------------------------ chats

    /**
     * Which chat to open at start: the one that was open last time if it still exists, otherwise the first device
     * chat in the list, otherwise none (the welcome page).
     */
    static String pickStartRoom(String lastRoom, List<ChatEntry> entries) {
        if (lastRoom != null) {
            for (ChatEntry entry : entries) {
                if (entry.roomId().equals(lastRoom)) return lastRoom;
            }
        }
        for (ChatEntry entry : entries) {
            if (entry.kind() == ChatEntry.Kind.DEVICE) return entry.roomId();
        }
        return null;
    }

    private void selectStartChat() {
        String lastRoom = null;
        try {
            lastRoom = settings.get(LAST_ROOM_KEY).orElse(null);
        } catch (SQLException e) {
            // fall back to the default choice
        }
        String room = pickStartRoom(lastRoom, entries);
        if (room != null) {
            selectRoom(room);
            return;
        }
        currentRoom = null;
        chat.showWelcome(false);
    }

    private void selectRoom(String roomId) {
        ChatEntry entry = entryFor(roomId);
        if (entry == null) return;
        currentRoom = roomId;
        unread.remove(roomId);
        try {
            settings.put(LAST_ROOM_KEY, roomId);
        } catch (SQLException e) {
            // only the start-up choice is lost
        }
        try {
            List<StoredMessage> history = runtime.messages().history(roomId, 300);
            chat.showRoom(entry, history, meId, this::nameOf);
        } catch (SQLException e) {
            showError("The messages could not be loaded.", e);
        }
        // the sidebar may be inside its own selection event here, so rebuild it afterwards
        SwingUtilities.invokeLater(this::refreshSidebar);
    }

    private void leaveCurrentChat() {
        currentRoom = null;
        selectStartChat();
        refreshSidebar();
    }

    private ChatEntry entryFor(String roomId) {
        if (roomId == null) return null;
        for (ChatEntry entry : entries) {
            if (entry.roomId().equals(roomId)) return entry;
        }
        return null;
    }

    /** The name shown for a device: the private nickname if there is one, otherwise the device's own name. */
    private String nameOf(String deviceId) {
        return nicknames.display(deviceId, names.getOrDefault(deviceId, "Unknown device"));
    }

    private EmojiRecents loadRecents() {
        try {
            return EmojiRecents.parse(settings.get(EmojiRecents.KEY).orElse(null));
        } catch (SQLException e) {
            return new EmojiRecents();
        }
    }

    private void rememberEmoji(String emoji) {
        recents.use(emoji);
        try {
            settings.put(EmojiRecents.KEY, recents.format());
        } catch (SQLException e) {
            // only the list of recent emoji is lost
        }
    }

    private void editNickname(ChatEntry entry) {
        if (entry == null || entry.kind() != ChatEntry.Kind.DEVICE) return;
        String deviceId = entry.roomId();
        String deviceName = names.getOrDefault(deviceId, entry.title());
        NicknameDialog.show(frame, deviceName, nicknames.get(deviceId), recents::list, this::rememberEmoji, text -> {
            try {
                nicknames.set(deviceId, text);
            } catch (SQLException e) {
                showError("The nickname could not be saved.", e);
                return;
            }
            refreshSidebar();
        });
    }

    private void refreshSidebar() {
        if (disposed) return;
        try {
            List<Peer> peers = runtime.peers().all();
            for (Peer peer : peers) names.put(peer.deviceId(), peer.name());
            entries = ChatListBuilder.build(meId, peers, runtime.messages().lastMessages(), unread.view(), this::nameOf,
                    runtime.presence()::isOnline, nicknames::get);
            sidebar.setEntries(entries, currentRoom);
            ChatEntry open = entryFor(currentRoom);
            if (open != null) chat.updateHeader(open);
            updateTitle();
        } catch (SQLException e) {
            showError("The chat list could not be loaded.", e);
        }
    }

    // ------------------------------------------------------------------ sending

    private void sendMessage(String text) {
        String room = currentRoom;
        if (room == null) return;
        if (Rooms.SELF.equals(room) && SecretMenu.isTrigger(text)) {
            try {
                openGhostMode();
            } catch (RuntimeException e) {
                showError("Ghost Mode could not be opened.", e);
            }
            return;
        }
        try {
            SendHandle handle = runtime.messaging().send(room, text);
            chat.append(handle.message(), true);
            watchDelivery(handle);
            refreshSidebar();
        } catch (IllegalArgumentException e) {
            flash(e.getMessage());
        } catch (SQLException e) {
            showError("The message could not be saved.", e);
        }
    }

    private void retryMessage(String messageId) {
        try {
            SendHandle handle = runtime.messaging().retry(messageId);
            chat.updateStatus(handle.message());
            watchDelivery(handle);
        } catch (IllegalArgumentException e) {
            flash(e.getMessage());
        } catch (SQLException e) {
            showError("The message could not be sent again.", e);
        }
    }

    /** Tells the user when a device is too old to take a message: on the message itself and in the footer. */
    private void watchDelivery(SendHandle handle) {
        String msgId = handle.message().msgId();
        handle.report().thenAccept(report -> SwingUtilities.invokeLater(() -> {
            if (disposed) return;
            List<String> tooOld = report.results().entrySet().stream()
                    .filter(e -> e.getValue() == DeliveryResult.NEEDS_UPDATE)
                    .map(Map.Entry::getKey).toList();
            if (tooOld.isEmpty()) return;
            if (tooOld.size() == report.results().size()) {
                chat.setFailureNote(msgId, tooOld.size() == 1 ? "Their PeerChat needs an update"
                        : "Their PeerChats need an update");
            }
            flash(tooOld.size() == 1 ? nameOf(tooOld.get(0)) + " needs a PeerChat update"
                    : tooOld.size() + " devices need a PeerChat update");
        }));
    }

    // ------------------------------------------------------------------ pairing and unpairing

    private void openAddDevice() {
        new AddDeviceDialog(frame, runtime, runtime::scanNetwork, this::pairedWith).open();
    }

    private void openGhostMode() {
        new GhostModeDialog(frame, runtime.presence().ghostMode(), on -> {
            try {
                runtime.presence().setGhostMode(on);
                sidebar.setFooter(defaultFooter());
                return true;
            } catch (SQLException e) {
                showError("Ghost Mode could not be saved.", e);
                return false;
            }
        }).open();
    }

    private void pairedWith(String deviceId) {
        runtime.presence().peerPaired(deviceId);
        refreshSidebar();
        flash("Paired with " + nameOf(deviceId));
    }

    private void confirmUnpair(ChatEntry entry) {
        if (entry.kind() != ChatEntry.Kind.DEVICE) return;
        Object[] options = {"Unpair", "Cancel"};
        int choice = JOptionPane.showOptionDialog(frame,
                "Unpair from " + entry.title() + "?\nYou will not be able to message each other until you pair again. "
                        + "The chat history stays on this device.",
                "Unpair", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        if (choice != 0) return;
        String name = entry.title();
        try {
            Optional<UnpairHandle> handle = runtime.messaging().unpair(entry.roomId());
            boolean wasOpen = entry.roomId().equals(currentRoom);
            unread.remove(entry.roomId());
            refreshSidebar();
            if (wasOpen) leaveCurrentChat();
            flash("Unpaired from " + name);
            handle.ifPresent(h -> h.peerInformed().thenAccept(informed -> SwingUtilities.invokeLater(() ->
                    flash(informed ? name + " was told" : name + " could not be reached"))));
        } catch (SQLException e) {
            showError("The pairing could not be removed.", e);
        }
    }

    // ------------------------------------------------------------------ unread counts, title, footer

    private boolean appActive() {
        return KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() != null;
    }

    private void clearUnread(String roomId) {
        if (roomId != null && unread.remove(roomId)) refreshSidebar();
        else updateTitle();
    }

    private void updateTitle() {
        int total = unread.total();
        frame.setTitle(total > 0 ? "(" + total + ") PeerChat" : "PeerChat");
        if (badge != null) badge.update(total);
        if (tray != null) tray.setToolTip(total > 0 ? "PeerChat (" + total + " unread)" : "PeerChat");
    }

    private String defaultFooter() {
        String ip = runtime.me().lanIp();
        if (runtime.presence().ghostMode()) return ip == null ? "Ghost Mode on" : "Ghost Mode on \u00b7 " + ip;
        return ip == null ? "No home network connection" : ip + " \u00b7 port " + runtime.port();
    }

    /** Shows a short note in the footer of the sidebar for a few seconds. */
    private void flash(String text) {
        sidebar.setFooter(text);
        footerTimer.restart();
    }

    private void showError(String text, Exception cause) {
        LOG.log(System.Logger.Level.ERROR, text, cause);
        JOptionPane.showMessageDialog(frame, text + "\n" + cause.getMessage(), "PeerChat", JOptionPane.ERROR_MESSAGE);
    }

    // ------------------------------------------------------------------ closing

    private boolean readBoolean(String key, boolean fallback) {
        try {
            return settings.getBoolean(key, fallback);
        } catch (SQLException e) {
            return fallback;
        }
    }

    /** A desktop pop-up for a message that arrived while PeerChat is minimized or behind other windows. */
    private void notifyAbout(StoredMessage message) {
        if (notifications == null || !notificationsOn) return;
        notifications.messageArrived(message.roomId(), nameOf(message.senderId()),
                Rooms.EVERYONE.equals(message.roomId()), message.content());
    }

    private void toggleNotifications(boolean on) {
        notificationsOn = on;
        try {
            settings.putBoolean(NOTIFICATIONS_KEY, on);
        } catch (SQLException e) {
            // the choice lasts until PeerChat is closed
        }
        flash(on ? "Desktop notifications on" : "Desktop notifications off");
    }

    private boolean isKnownRoom(String roomId) {
        if (roomId.equals(Rooms.EVERYONE) || roomId.equals(Rooms.SELF)) return true;
        try {
            return runtime.peers().isPaired(roomId);
        } catch (SQLException e) {
            return true;
        }
    }

    // ------------------------------------------------------------------ remembering the window

    private void restoreWindow(Rectangle usable) {
        List<Rectangle> screens = new ArrayList<>();
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            screens.add(device.getDefaultConfiguration().getBounds());
        }
        normalBounds = frame.getBounds();
        Optional<WindowMemory.Saved> saved = WindowMemory.load(settings, screens);
        if (saved.isEmpty()) return;
        Rectangle b = saved.get().bounds();
        Dimension min = frame.getMinimumSize();
        b.width = Math.max(min.width, b.width);
        b.height = Math.max(min.height, b.height);
        frame.setBounds(b);
        normalBounds = b;
        if (saved.get().maximized()) frame.setExtendedState(Frame.MAXIMIZED_BOTH);
    }

    private void windowChanged() {
        if ((frame.getExtendedState() & Frame.MAXIMIZED_BOTH) == 0) normalBounds = frame.getBounds();
        windowSaveTimer.restart();
    }

    private void saveWindow() {
        boolean maximized = (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        Rectangle bounds = maximized || !frame.isShowing() ? normalBounds : frame.getBounds();
        if (bounds == null) return;
        WindowMemory.save(settings, new WindowMemory.Saved(bounds, maximized));
    }

    /** Really quits PeerChat (Ctrl+Q, the menu, or Quit in the tray menu). */
    private void quit() {
        if (disposed) return;
        saveWindow();
        windowSaveTimer.stop();
        if (notifications != null) notifications.sink().close();
        disposed = true;
        footerTimer.stop();
        runtime.presence().setWindowActive(false);
        if (badge != null) badge.close();
        if (tray != null) tray.close();
        frame.dispose();
        if (exitOnClose) {
            runtime.close();
            System.exit(0);
        }
    }

    // ------------------------------------------------------------------ events from the background threads

    private final class Events implements MessageListener, PairingListener, PresenceListener {
        @Override
        public void onMessageReceived(StoredMessage message) {
            SwingUtilities.invokeLater(() -> {
                if (disposed) return;
                boolean open = message.roomId().equals(currentRoom);
                if (open) chat.append(message, false);
                boolean inFront = appActive();
                if (!open || !inFront) unread.increment(message.roomId());
                if (!inFront) notifyAbout(message);
                refreshSidebar();
            });
        }

        @Override
        public void onPresenceChanged(String deviceId, boolean online) {
            SwingUtilities.invokeLater(() -> {
                if (!disposed) refreshSidebar();
            });
        }

        @Override
        public void onStatusChanged(StoredMessage message) {
            SwingUtilities.invokeLater(() -> {
                if (disposed) return;
                if (message.roomId().equals(currentRoom)) chat.updateStatus(message);
            });
        }

        @Override
        public void onPeerUnpaired(Peer peer) {
            SwingUtilities.invokeLater(() -> {
                if (disposed) return;
                names.put(peer.deviceId(), peer.name());
                boolean wasOpen = peer.deviceId().equals(currentRoom);
                unread.remove(peer.deviceId());
                refreshSidebar();
                if (wasOpen) leaveCurrentChat();
                flash(nicknames.display(peer.deviceId(), peer.name()) + " removed the pairing");
            });
        }

        @Override
        public void onPairRequest(PairRequest request) {
            SwingUtilities.invokeLater(() -> {
                if (disposed) return;
                if (incoming != null) incoming.ended(PairingEnd.REPLACED);
                incoming = new IncomingPairDialog(frame, request,
                        () -> Thread.ofVirtual().start(() -> runtime.pairing().rejectPending()));
                incoming.open();
            });
        }

        @Override
        public void onPairingEnded(String requesterDeviceId, PairingEnd end) {
            SwingUtilities.invokeLater(() -> {
                if (disposed) return;
                if (end == PairingEnd.REPLACED) return; // the new request closes the old dialog itself
                if (incoming != null) {
                    incoming.ended(end);
                    incoming = null;
                }
                switch (end) {
                    case PAIRED -> {
                        runtime.presence().peerPaired(requesterDeviceId);
                        refreshSidebar();
                        flash("Paired with " + nameOf(requesterDeviceId));
                    }
                    case EXPIRED -> flash("The pairing request ran out of time");
                    case LOCKED -> flash("Pairing cancelled: too many wrong codes");
                    case CANCELLED -> flash("The other device cancelled pairing");
                    case FAILED -> flash("Pairing failed");
                    case REJECTED, REPLACED -> { }
                }
            });
        }
    }

    // ------------------------------------------------------------------ menu and icon

    private void openSettings() {
        Settings before = Settings.load(runtime.config().dataDir());
        new SettingsDialog(frame, runtime.config().dataDir(), tray != null && tray.available(), Autostart.forThisSystem(runtime.config()),
                saved -> {
                    flash(saved.uiScalePercent() != before.uiScalePercent()
                            ? "Restart PeerChat for the new size" : "Settings saved");
                    if (exitOnClose && saved.runInBackground() && tray != null) tray.ensure();
                }).open();
    }

    /** The menu under the "more" button in the sidebar. There is no menu bar; the window frame already has the name. */
    private void showMenu(Component anchor) {
        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JPopupMenu menu = new JPopupMenu();
        JMenuItem add = new JMenuItem("Add device\u2026");
        add.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_N, shortcut));
        add.addActionListener(e -> openAddDevice());
        JMenuItem settings = new JMenuItem("Settings\u2026");
        settings.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, shortcut));
        settings.addActionListener(e -> openSettings());
        JMenuItem diagnostics = new JMenuItem("Diagnostics\u2026");
        diagnostics.addActionListener(e -> new DiagnosticsDialog(frame, runtime).open());
        JMenuItem quit = new JMenuItem("Quit");
        quit.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Q, shortcut));
        quit.addActionListener(e -> quit());
        menu.add(add);
        menu.add(settings);
        if (notifications != null) {
            javax.swing.JCheckBoxMenuItem notify = new javax.swing.JCheckBoxMenuItem("Desktop notifications", notificationsOn);
            notify.addActionListener(e -> toggleNotifications(notify.isSelected()));
            menu.add(notify);
        }
        menu.add(diagnostics);
        menu.addSeparator();
        menu.add(quit);
        menu.show(anchor, 0, anchor.getHeight());
    }

    private void installShortcuts() {
        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(KeyEvent.VK_N, shortcut, "add-device", this::openAddDevice);
        bind(KeyEvent.VK_COMMA, shortcut, "settings", this::openSettings);
        bind(KeyEvent.VK_Q, shortcut, "quit", this::quit);
    }

    private void bind(int key, int modifiers, String name, Runnable action) {
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key, modifiers), name);
        frame.getRootPane().getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    /** The app icon, drawn in code: a blue rounded square with a white speech bubble. */
    static List<Image> icons() {
        List<Image> images = new ArrayList<>();
        for (int size : new int[] {16, 32, 64, 128, 256}) {
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = Painters.smooth(image.createGraphics());
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            double s = size / 128.0;
            g.setColor(Theme.ACCENT);
            g.fillRoundRect(0, 0, size, size, (int) (30 * s), (int) (30 * s));
            g.setColor(java.awt.Color.WHITE);
            g.fillRoundRect((int) (26 * s), (int) (30 * s), (int) (76 * s), (int) (54 * s), (int) (24 * s), (int) (24 * s));
            java.awt.Polygon tail = new java.awt.Polygon();
            tail.addPoint((int) (42 * s), (int) (78 * s));
            tail.addPoint((int) (66 * s), (int) (78 * s));
            tail.addPoint((int) (38 * s), (int) (102 * s));
            g.fillPolygon(tail);
            g.setColor(Theme.ACCENT);
            int dot = Math.max(2, (int) (9 * s));
            for (int i = 0; i < 3; i++) {
                g.fillOval((int) ((46 + i * 18) * s), (int) (52 * s), dot, dot);
            }
            g.dispose();
            images.add(image);
        }
        return images;
    }
}
