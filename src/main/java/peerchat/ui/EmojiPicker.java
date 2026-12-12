package peerchat.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The emoji picker: a small window with a search box, the emoji of one category and a row of category tabs. A click
 * hands the emoji to the caller and closes the picker (hold Shift to keep it open and pick several). It closes by
 * itself when it loses the focus, on Escape, and when the window under it is moved.
 */
final class EmojiPicker {
    private static final String RECENT = "recent";
    private static volatile long closedAt;

    /** True for a moment after the picker closed, so that the click which closed it does not open it again. */
    static boolean justClosed() {
        return System.currentTimeMillis() - closedAt < 300;
    }

    private final Window owner;
    private final JDialog dialog;
    private final List<String> recents;
    private final Consumer<String> onPick;
    private final Grid grid = new Grid();
    private final JScrollPane scroll;
    private final Tabs tabs = new Tabs();
    private final SearchField search = new SearchField();
    private final ComponentListener ownerWatcher;
    private String tab;
    private boolean gainedFocus;
    private boolean open = true;

    /** Opens the picker above the anchor. Does nothing when the emoji set is missing. */
    static void show(Window owner, JComponent anchor, List<String> recents, Consumer<String> onPick) {
        if (!Emoji.available()) return;
        EmojiPicker picker = new EmojiPicker(owner, recents, onPick);
        picker.placeNear(anchor);
        picker.dialog.setVisible(true);
        SwingUtilities.invokeLater(picker.search::requestFocusInWindow);
    }

    /** A picker that is not shown yet (for tests). */
    static EmojiPicker create(Window owner, List<String> recents, Consumer<String> onPick) {
        return new EmojiPicker(owner, recents, onPick);
    }

    private EmojiPicker(Window owner, List<String> recents, Consumer<String> onPick) {
        this.owner = owner;
        this.recents = recents;
        this.onPick = onPick;
        dialog = new JDialog(owner);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.SIDEBAR);
        root.setBorder(BorderFactory.createLineBorder(Theme.DIVIDER));
        root.add(searchBox(), BorderLayout.NORTH);

        scroll = new JScrollPane(grid, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.SIDEBAR);
        scroll.getVerticalScrollBar().setUnitIncrement(Theme.px(24));
        root.add(scroll, BorderLayout.CENTER);

        tabs.build();
        root.add(tabs, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(Theme.px(344), Theme.px(392));

        dialog.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                gainedFocus = true;
            }

            @Override
            public void windowLostFocus(WindowEvent e) {
                if (gainedFocus) close();
            }
        });
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
        Dialogs.closeOnEscape(dialog, this::close);
        ownerWatcher = new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent e) {
                close();
            }

            @Override
            public void componentResized(ComponentEvent e) {
                close();
            }

            @Override
            public void componentHidden(ComponentEvent e) {
                close();
            }
        };
        if (owner != null) owner.addComponentListener(ownerWatcher);

        select(recents.isEmpty() ? Emoji.categories().get(0) : RECENT);
    }

    // ------------------------------------------------------------------ state (also used by the tests)

    boolean isOpen() {
        return open;
    }

    /** The emoji shown in the grid right now. */
    List<Emoji.Entry> shown() {
        return grid.items;
    }

    void setSearch(String text) {
        search.setText(text);
    }

    /** Picks the emoji at that position of the grid, as a click would. */
    void pick(int index, boolean keepOpen) {
        Emoji.Entry entry = grid.items.get(index);
        onPick.accept(entry.text());
        if (!keepOpen) close();
    }

    void close() {
        if (!open) return;
        open = false;
        closedAt = System.currentTimeMillis();
        if (owner != null) owner.removeComponentListener(ownerWatcher);
        dialog.dispose();
    }

    private void placeNear(JComponent anchor) {
        Point at = anchor.getLocationOnScreen();
        Rectangle screen = anchor.getGraphicsConfiguration().getBounds();
        int width = dialog.getWidth();
        int height = dialog.getHeight();
        int x = at.x + anchor.getWidth() - width;
        int y = at.y - height - Theme.px(8);
        if (y < screen.y) y = at.y + anchor.getHeight() + Theme.px(8);
        x = Math.max(screen.x + Theme.px(4), Math.min(x, screen.x + screen.width - width - Theme.px(4)));
        dialog.setLocation(x, y);
    }

    private void select(String key) {
        tab = key;
        tabs.repaint();
        List<Emoji.Entry> items = new ArrayList<>();
        String label;
        if (RECENT.equals(key)) {
            for (String text : recents) {
                Emoji.Entry entry = Emoji.lookup(text);
                if (entry != null) items.add(entry);
            }
            label = "Recently used";
        } else {
            items = Emoji.entries(key);
            label = key;
        }
        grid.setItems(items, label);
        scroll.getViewport().setViewPosition(new Point(0, 0));
    }

    private void searchChanged() {
        String query = search.getText();
        if (query.isBlank()) {
            select(tab);
            return;
        }
        List<Emoji.Entry> found = Emoji.search(query);
        grid.setItems(found, found.isEmpty() ? "No emoji found" : "Search results");
        scroll.getViewport().setViewPosition(new Point(0, 0));
    }

    private JPanel searchBox() {
        JPanel outer = new JPanel(new BorderLayout());
        outer.setOpaque(false);
        outer.setBorder(new EmptyBorder(Theme.px(10), Theme.px(10), Theme.px(6), Theme.px(10)));
        JPanel box = new RoundBox();
        box.setLayout(new BorderLayout());
        box.add(search, BorderLayout.CENTER);
        outer.add(box, BorderLayout.CENTER);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                searchChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                searchChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                searchChanged();
            }
        });
        search.addActionListener(e -> {
            if (!grid.items.isEmpty()) pick(0, false);
        });
        return outer;
    }

    private static String capitalised(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    // ------------------------------------------------------------------ pieces

    private static final class RoundBox extends JPanel {
        private static final long serialVersionUID = 1L;

        RoundBox() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.BG);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), Theme.px(16), Theme.px(16));
            g.dispose();
        }
    }

    private static final class SearchField extends JTextField {
        private static final long serialVersionUID = 1L;

        SearchField() {
            setOpaque(false);
            setBorder(new EmptyBorder(Theme.px(8), Theme.px(12), Theme.px(8), Theme.px(12)));
            setFont(Theme.font(Font.PLAIN, 13f));
            setForeground(Theme.TEXT);
            setCaretColor(Theme.TEXT);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            if (getText().isEmpty()) {
                Graphics2D g = Painters.smooth((Graphics2D) g0.create());
                g.setColor(Theme.MUTED);
                g.setFont(getFont());
                g.drawString("Search emoji", getInsets().left, getInsets().top + g.getFontMetrics().getAscent());
                g.dispose();
            }
        }
    }

    /** The emoji of the shown category (or the search result), in rows. */
    private final class Grid extends JComponent {
        private static final long serialVersionUID = 1L;
        private transient List<Emoji.Entry> items = List.of();
        private String label = "";
        private int hover = -1;

        Grid() {
            ToolTipManager.sharedInstance().registerComponent(this);
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    setHover(indexAt(e.getPoint()));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    setHover(-1);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    int index = indexAt(e.getPoint());
                    if (index >= 0) pick(index, e.isShiftDown());
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        void setItems(List<Emoji.Entry> items, String label) {
            this.items = items;
            this.label = label;
            this.hover = -1;
            revalidate();
            repaint();
        }

        private void setHover(int index) {
            if (index != hover) {
                hover = index;
                repaint();
            }
        }

        private int cell() {
            return Theme.px(38);
        }

        private int labelHeight() {
            return Theme.px(28);
        }

        /** The width the grid uses; the scroll bar's space is always kept free so that the columns never change. */
        private int usable() {
            return dialog.getWidth() - Theme.px(2) - Theme.px(14);
        }

        private int columns() {
            return Math.max(1, usable() / cell());
        }

        private int offsetX() {
            return Math.max(0, (usable() - columns() * cell()) / 2);
        }

        @Override
        public Dimension getPreferredSize() {
            int rows = (items.size() + columns() - 1) / columns();
            return new Dimension(usable(), labelHeight() + rows * cell() + Theme.px(8));
        }

        private int indexAt(Point p) {
            int y = p.y - labelHeight();
            int x = p.x - offsetX();
            if (y < 0 || x < 0) return -1;
            int column = x / cell();
            if (column >= columns()) return -1;
            int index = (y / cell()) * columns() + column;
            return index < items.size() ? index : -1;
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int index = indexAt(e.getPoint());
            return index < 0 ? null : capitalised(items.get(index).name());
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.MUTED);
            g.setFont(Theme.font(Font.BOLD, 12f));
            TextRuns.draw(g, label, Theme.px(12), Theme.px(19));
            int columns = columns();
            int cell = cell();
            int picture = Theme.px(26);
            Rectangle clip = g.getClipBounds();
            for (int i = 0; i < items.size(); i++) {
                int x = offsetX() + (i % columns) * cell;
                int y = labelHeight() + (i / columns) * cell;
                if (clip != null && (y + cell < clip.y || y > clip.y + clip.height)) continue;
                if (i == hover) {
                    g.setColor(Theme.SELECTED);
                    g.fillRoundRect(x + 1, y + 1, cell - 2, cell - 2, Theme.px(10), Theme.px(10));
                }
                BufferedImage image = Emoji.image(items.get(i), picture);
                if (image != null) g.drawImage(image, x + (cell - picture) / 2, y + (cell - picture) / 2, null);
            }
            g.dispose();
        }
    }

    /** The row of category tabs at the bottom. */
    private final class Tabs extends JComponent {
        private static final long serialVersionUID = 1L;

        private record Tab(String key, Emoji.Entry icon, String tooltip) {}

        private final transient List<Tab> list = new ArrayList<>();
        private int hover = -1;

        Tabs() {
            setPreferredSize(new Dimension(Theme.px(100), Theme.px(38)));
            ToolTipManager.sharedInstance().registerComponent(this);
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int index = indexAt(e.getPoint());
                    if (index != hover) {
                        hover = index;
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = -1;
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    int index = indexAt(e.getPoint());
                    if (index < 0) return;
                    tab = list.get(index).key();
                    search.setText("");
                    select(tab);
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        void build() {
            if (!recents.isEmpty()) {
                list.add(new Tab(RECENT, null, "Recently used"));   // no picture: a clock is drawn
            }
            for (String category : Emoji.categories()) {
                List<Emoji.Entry> entries = Emoji.entries(category);
                if (!entries.isEmpty()) list.add(new Tab(category, entries.get(0), category));
            }
        }

        private void paintClock(Graphics2D g, int cx, int cy, int radius, boolean bright) {
            g.setColor(bright ? Theme.TEXT : Theme.MUTED);
            g.setStroke(new BasicStroke(Math.max(1.5f, Theme.px(2)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
            g.drawLine(cx, cy, cx, cy - radius * 6 / 10);
            g.drawLine(cx, cy, cx + radius * 5 / 10, cy);
        }

        private int indexAt(Point p) {
            if (list.isEmpty() || p.x < 0 || p.x >= getWidth()) return -1;
            return Math.min(list.size() - 1, p.x * list.size() / getWidth());
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int index = indexAt(e.getPoint());
            return index < 0 ? null : list.get(index).tooltip();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.DIVIDER);
            g.fillRect(0, 0, getWidth(), 1);
            int picture = Theme.px(20);
            for (int i = 0; i < list.size(); i++) {
                int left = i * getWidth() / list.size();
                int right = (i + 1) * getWidth() / list.size();
                Tab entry = list.get(i);
                boolean selected = entry.key().equals(tab) && search.getText().isBlank();
                if (i == hover) {
                    g.setColor(Theme.HOVER);
                    g.fillRoundRect(left + 2, 4, right - left - 4, getHeight() - 8, Theme.px(8), Theme.px(8));
                }
                if (entry.icon() == null) {
                    paintClock(g, (left + right) / 2, getHeight() / 2, picture / 2 - 1, selected || i == hover);
                } else {
                    BufferedImage image = Emoji.image(entry.icon(), picture);
                    if (image != null) g.drawImage(image, (left + right - picture) / 2, (getHeight() - picture) / 2, null);
                }
                if (selected) {
                    g.setColor(Theme.ACCENT);
                    g.fillRect(left + Theme.px(6), getHeight() - 3, right - left - Theme.px(12), 3);
                }
            }
            g.dispose();
        }
    }
}
