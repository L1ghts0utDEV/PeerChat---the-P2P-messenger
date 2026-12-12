package peerchat.ui;

import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The left side: the app name, the "add device" button, and the list of chats. */
@SuppressWarnings({"serial", "this-escape"})
public final class SidebarPanel extends JPanel {

    private static final int ROW_HEIGHT = Theme.px(68);

    private final DefaultListModel<ChatEntry> model = new DefaultListModel<>();
    private final JList<ChatEntry> list = new ChatList(model);
    private final JLabel footer = new JLabel(" ");
    private final String deviceName;

    private boolean adjusting;
    private int hoverIndex = -1;
    private Consumer<ChatEntry> selectionHandler = entry -> { };
    private Consumer<ChatEntry> unpairHandler = entry -> { };
    private Consumer<ChatEntry> nicknameHandler = entry -> { };
    private Consumer<java.awt.Component> menuHandler = anchor -> { };

    public SidebarPanel(String deviceName, Runnable onAddDevice) {
        super(new BorderLayout());
        this.deviceName = deviceName;
        setBackground(Theme.SIDEBAR);
        setPreferredSize(new Dimension(Theme.px(310), Theme.px(100)));

        add(new Header(onAddDevice), BorderLayout.NORTH);

        list.setCellRenderer(new EntryRenderer());
        list.setFixedCellHeight(ROW_HEIGHT);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.SIDEBAR);
        list.setBorder(null);
        list.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || adjusting) return;
            ChatEntry entry = list.getSelectedValue();
            if (entry != null) selectionHandler.accept(entry);
        });
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index >= 0 && !list.getCellBounds(index, index).contains(e.getPoint())) index = -1;
                if (index != hoverIndex) {
                    hoverIndex = index;
                    list.repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverIndex = -1;
                list.repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }
        };
        list.addMouseListener(mouse);
        list.addMouseMotionListener(mouse);

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(null);
        scroll.setBackground(Theme.SIDEBAR);
        scroll.getViewport().setBackground(Theme.SIDEBAR);
        add(scroll, BorderLayout.CENTER);

        footer.setForeground(Theme.MUTED);
        footer.setFont(Theme.font(Font.PLAIN, 11f));
        footer.setBorder(new EmptyBorder(Theme.px(8), Theme.px(18), Theme.px(10), Theme.px(18)));
        add(footer, BorderLayout.SOUTH);
    }

    /** Called with the menu button when the user presses it, so the caller can show a popup menu under it. */
    public void onMenu(Consumer<java.awt.Component> handler) {
        this.menuHandler = handler;
    }

    public void onSelect(Consumer<ChatEntry> handler) {
        this.selectionHandler = handler;
    }

    public void onUnpair(Consumer<ChatEntry> handler) {
        this.unpairHandler = handler;
    }

    public void onNickname(Consumer<ChatEntry> handler) {
        this.nicknameHandler = handler;
    }

    public void setFooter(String text) {
        footer.setText(text);
    }

    /** Replaces the list and keeps the selected chat selected. Does not report this as a user selection. */
    public void setEntries(List<ChatEntry> entries, String selectedRoomId) {
        adjusting = true;
        try {
            model.clear();
            int selectedIndex = -1;
            for (int i = 0; i < entries.size(); i++) {
                model.addElement(entries.get(i));
                if (entries.get(i).roomId().equals(selectedRoomId)) selectedIndex = i;
            }
            if (selectedIndex >= 0) list.setSelectedIndex(selectedIndex);
            else list.clearSelection();
        } finally {
            adjusting = false;
        }
    }

    private void popup(MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        int index = list.locationToIndex(e.getPoint());
        if (index < 0) return;
        ChatEntry entry = model.get(index);
        if (entry.kind() != ChatEntry.Kind.DEVICE) return;
        JPopupMenu menu = new JPopupMenu();
        JMenuItem nickname = new JMenuItem("Nickname\u2026");
        nickname.addActionListener(a -> nicknameHandler.accept(entry));
        menu.add(nickname);
        JMenuItem unpair = new JMenuItem("Unpair " + entry.title() + "\u2026");
        unpair.addActionListener(a -> unpairHandler.accept(entry));
        menu.add(unpair);
        menu.show(list, e.getX(), e.getY());
    }

    /**
     * The list of chats. A JList treats the empty space below the last row as part of the last row (a click there
     * selects it, a right click opens its menu); here that space belongs to no row.
     */
    static final class ChatList extends JList<ChatEntry> {
        private static final long serialVersionUID = 1L;

        ChatList(javax.swing.ListModel<ChatEntry> model) {
            super(model);
        }

        @Override
        public int locationToIndex(java.awt.Point location) {
            int index = super.locationToIndex(location);
            if (index < 0) return -1;
            java.awt.Rectangle cell = getCellBounds(index, index);
            return cell != null && cell.contains(location) ? index : -1;
        }
    }

    // ------------------------------------------------------------------ pieces

    private final class Header extends JPanel {
        Header(Runnable onAddDevice) {
            super(null);
            setOpaque(false);
            setPreferredSize(new Dimension(Theme.px(100), Theme.px(78)));
            RoundedButton add = RoundedButton.round("+", Theme.ACCENT, Theme.px(38), 22f);
            add.setToolTipText("Add device");
            add.addActionListener(e -> onAddDevice.run());
            add.setBounds(0, Theme.px(20), Theme.px(38), Theme.px(38));
            add(add);
            RoundedButton menu = RoundedButton.round("\u22EE", Theme.PANEL, Theme.px(38), 20f);
            menu.setToolTipText("Menu");
            menu.addActionListener(e -> menuHandler.accept(menu));
            menu.setBounds(0, Theme.px(20), Theme.px(38), Theme.px(38));
            add(menu);
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    add.setLocation(getWidth() - Theme.px(38) - Theme.px(16), Theme.px(20));
                    menu.setLocation(getWidth() - Theme.px(38) - Theme.px(16) - Theme.px(8) - Theme.px(38), Theme.px(20));
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setFont(Theme.font(Font.BOLD, 20f));
            g.setColor(Theme.TEXT);
            g.drawString("PeerChat", Theme.px(18), Theme.px(36));
            g.setFont(Theme.font(Font.PLAIN, 12f));
            g.setColor(Theme.MUTED);
            RichText.draw(g, deviceName, Theme.px(18), Theme.px(56));
            g.setColor(Theme.DIVIDER);
            g.fillRect(0, getHeight() - Theme.px(1), getWidth(), Theme.px(1));
            g.dispose();
        }
    }

    private final class EntryRenderer extends JComponent implements ListCellRenderer<ChatEntry> {
        private ChatEntry entry;
        private boolean selected;
        private boolean hover;

        @Override
        public java.awt.Component getListCellRendererComponent(JList<? extends ChatEntry> list, ChatEntry value,
                                                               int index, boolean isSelected, boolean cellHasFocus) {
            this.entry = value;
            this.selected = isSelected;
            this.hover = index == hoverIndex;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Theme.px(100), ROW_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            int width = getWidth();
            g.setColor(selected ? Theme.SELECTED : hover ? Theme.HOVER : Theme.SIDEBAR);
            g.fillRect(0, 0, width, getHeight());
            if (selected) {
                g.setColor(Theme.ACCENT);
                g.fillRect(0, Theme.px(10), Theme.px(3), getHeight() - Theme.px(20));
            }

            int d = Theme.px(46);
            int avatarY = (getHeight() - d) / 2;
            String label = switch (entry.kind()) {
                case SELF -> "Me";
                case EVERYONE -> "All";
                case DEVICE -> Theme.initials(entry.title());
            };
            Color color = switch (entry.kind()) {
                case SELF -> new Color(0x5B6475);
                case EVERYONE -> Theme.ACCENT;
                case DEVICE -> Theme.avatarColor(entry.roomId());
            };
            Painters.avatar(g, Theme.px(16), avatarY, d, label, color);
            if (entry.kind() == ChatEntry.Kind.DEVICE) {
                int dot = Theme.px(11);
                Color rowColor = selected ? Theme.SELECTED : hover ? Theme.HOVER : Theme.SIDEBAR;
                // on the circle's edge at the lower right (45 degrees), so it does not hide the initials
                int cx = Theme.px(16) + d / 2 + (int) Math.round(d / 2.0 * 0.7071);
                int cy = avatarY + d / 2 + (int) Math.round(d / 2.0 * 0.7071);
                Painters.presenceDot(g, cx, cy, dot, entry.online(), rowColor);
            }

            int textX = Theme.px(16) + d + Theme.px(14);
            int rightEdge = width - Theme.px(16);

            // time (top right) and unread badge (bottom right)
            g.setFont(Theme.font(Font.PLAIN, 11f));
            FontMetrics small = g.getFontMetrics();
            int timeWidth = 0;
            if (entry.lastTime() > 0) {
                String time = formatTime(entry.lastTime());
                timeWidth = small.stringWidth(time);
                g.setColor(entry.unread() > 0 ? Theme.ACCENT : Theme.MUTED);
                g.drawString(time, rightEdge - timeWidth, Theme.px(29));
            }
            int badgeWidth = 0;
            if (entry.unread() > 0) {
                badgeWidth = Painters.badge(g, rightEdge, Theme.px(38), entry.unread() > 99 ? "99+" : String.valueOf(entry.unread()),
                        Theme.ACCENT) + Theme.px(8);
            }

            g.setFont(Theme.font(Font.BOLD, 14f));
            g.setColor(Theme.TEXT);
            RichText.draw(g, clip(g, entry.title(), rightEdge - textX - timeWidth - Theme.px(10)), textX, Theme.px(29));

            g.setFont(Theme.font(Font.PLAIN, 12f));
            g.setColor(Theme.MUTED);
            String second = entry.preview().isEmpty() ? entry.subtitle() : entry.preview();
            RichText.draw(g, clip(g, second, rightEdge - textX - badgeWidth), textX, Theme.px(49));
            g.dispose();
        }

        private String clip(Graphics2D g, String text, int maxWidth) {
            return RichText.clip(g, text, maxWidth);
        }
    }

    static String formatTime(long millis) {
        var time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
        LocalDate day = time.toLocalDate();
        LocalDate today = LocalDate.now();
        if (day.equals(today)) return time.format(DateTimeFormatter.ofPattern("HH:mm"));
        if (day.equals(today.minusDays(1))) return "Yesterday";
        if (day.isAfter(today.minusDays(7))) return time.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH));
        return time.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
    }
}
