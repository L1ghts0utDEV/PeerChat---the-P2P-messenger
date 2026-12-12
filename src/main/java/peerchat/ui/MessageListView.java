package peerchat.ui;

import peerchat.db.MessageStatus;
import peerchat.db.StoredMessage;

import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.ToolTipManager;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Shows the messages of one chat as bubbles. Everything is drawn here directly (no component per message),
 * which keeps long chats fast and gives exact control over wrapping and spacing.
 */
@SuppressWarnings({"serial", "this-escape"})
public final class MessageListView extends JComponent implements Scrollable {

    private static final int SIDE = Theme.px(20);
    private static final int TOP = Theme.px(14);
    private static final int BOTTOM = Theme.px(14);
    private static final int PAD_X = Theme.px(13);
    private static final int PAD_Y = Theme.px(8);
    private static final int ARC = Theme.px(18);
    private static final int GAP_SAME = Theme.px(3);
    private static final int GAP_OTHER = Theme.px(10);
    private static final int DATE_HEIGHT = Theme.px(34);
    private static final int MAX_BUBBLE_WIDTH = Theme.px(620);

    private static final Font TEXT_FONT = Theme.font(Font.PLAIN, 14f);
    private static final Font META_FONT = Theme.font(Font.PLAIN, 11f);
    private static final Font NAME_FONT = Theme.font(Font.BOLD, 12f);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);

    /** One line of the chat: a day heading or a message. Layout fields are filled in by layoutRows(). */
    private static final class Row {
        final String dayText;                 // set for a day heading
        final StoredMessage message;          // set for a message
        final String senderName;              // shown above incoming messages in group chats, else null
        final boolean outgoing;

        List<String> lines = List.of();
        int lineHeight;                       // a little taller when a line holds emoji pictures
        int x, y, width, height;
        String time = "";
        String status = "";
        Color statusColor = Theme.MUTED;
        boolean retryLink;
        Rectangle retryRect;

        Row(String dayText) {
            this.dayText = dayText;
            this.message = null;
            this.senderName = null;
            this.outgoing = false;
        }

        Row(StoredMessage message, String senderName, boolean outgoing) {
            this.dayText = null;
            this.message = message;
            this.senderName = senderName;
            this.outgoing = outgoing;
        }

        boolean isDay() {
            return dayText != null;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Row> byMessageId = new HashMap<>();
    /** Why a message was not delivered, where the reason is known. Only kept while PeerChat runs. */
    private final Map<String, String> failureNotes = new HashMap<>();

    private String meId = "";
    private Function<String, String> nameOf = id -> id;
    private boolean groupChat;
    private boolean noteChat;
    private String emptyText = "";
    private Consumer<String> retryHandler = id -> { };

    private boolean dirty = true;
    private int layoutWidth = -1;
    private int contentHeight = 100;

    public MessageListView() {
        setOpaque(true);
        setBackground(Theme.BG);
        Emoji.preload();
        ToolTipManager.sharedInstance().registerComponent(this);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                setCursor(retryAt(e.getPoint()) != null ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        : Cursor.getDefaultCursor());
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) return;
                String id = retryAt(e.getPoint());
                if (id != null) retryHandler.accept(id);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    // ------------------------------------------------------------------ content

    /** Sets what the view needs to know about the chat it shows. Call before setMessages(). */
    public void configure(String meId, Function<String, String> nameOf, boolean groupChat, boolean noteChat,
                          String emptyText) {
        this.meId = meId;
        this.nameOf = nameOf;
        this.groupChat = groupChat;
        this.noteChat = noteChat;
        this.emptyText = emptyText;
    }

    public void setRetryHandler(Consumer<String> handler) {
        this.retryHandler = handler;
    }

    public void setMessages(List<StoredMessage> messages) {
        rows.clear();
        byMessageId.clear();
        LocalDate lastDay = null;
        for (StoredMessage message : messages) {
            lastDay = addRowsFor(message, lastDay);
        }
        markDirty();
    }

    /** Adds a message at the end. Does nothing if it is already shown. */
    public void append(StoredMessage message) {
        if (byMessageId.containsKey(message.msgId())) return;
        LocalDate lastDay = null;
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (!rows.get(i).isDay()) {
                lastDay = dayOf(rows.get(i).message);
                break;
            }
        }
        addRowsFor(message, lastDay);
        markDirty();
    }

    /** Updates the delivery status shown for a message. Returns false if the message is not shown. */
    public boolean updateStatus(StoredMessage message) {
        Row old = byMessageId.get(message.msgId());
        if (old == null) return false;
        if (message.status() != MessageStatus.FAILED) failureNotes.remove(message.msgId());
        Row replacement = new Row(message, old.senderName, old.outgoing);
        rows.set(rows.indexOf(old), replacement);
        byMessageId.put(message.msgId(), replacement);
        markDirty();
        return true;
    }

    /** Shows a reason instead of "Not delivered" on a failed message, for example that the other PeerChat is too old. */
    public void setFailureNote(String messageId, String note) {
        failureNotes.put(messageId, note);
        if (byMessageId.containsKey(messageId)) markDirty();
    }

    /** The delivery text drawn for a message after the last layout, or null if it is not shown. For tests. */
    String statusTextOf(String messageId) {
        Row row = byMessageId.get(messageId);
        return row == null ? null : row.status;
    }

    public int messageCount() {
        return byMessageId.size();
    }

    private LocalDate addRowsFor(StoredMessage message, LocalDate lastDay) {
        LocalDate day = dayOf(message);
        if (!day.equals(lastDay)) {
            rows.add(new Row(dayHeading(day)));
        }
        boolean outgoing = message.senderId().equals(meId);
        String sender = (groupChat && !outgoing) ? nameOf.apply(message.senderId()) : null;
        Row row = new Row(message, sender, outgoing);
        rows.add(row);
        byMessageId.put(message.msgId(), row);
        return day;
    }

    private static LocalDate dayOf(StoredMessage message) {
        return Instant.ofEpochMilli(message.timestamp()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String dayHeading(LocalDate day) {
        LocalDate today = LocalDate.now();
        if (day.equals(today)) return "Today";
        if (day.equals(today.minusDays(1))) return "Yesterday";
        return day.format(DAY);
    }

    private void markDirty() {
        dirty = true;
        revalidate();
        repaint();
    }

    // ------------------------------------------------------------------ layout

    private void ensureLayout(int width) {
        if (!dirty && width == layoutWidth) return;
        layoutRows(width);
        layoutWidth = width;
        dirty = false;
    }

    private void layoutRows(int width) {
        FontMetrics text = getFontMetrics(TEXT_FONT);
        FontMetrics meta = getFontMetrics(META_FONT);
        FontMetrics name = getFontMetrics(NAME_FONT);
        int maxBubble = Math.max(Theme.px(180), Math.min(MAX_BUBBLE_WIDTH, (int) (width * 0.72)));

        int y = TOP;
        Row previous = null;
        for (Row row : rows) {
            if (row.isDay()) {
                y += previous == null ? 0 : Theme.px(8);
                row.y = y;
                row.height = DATE_HEIGHT - Theme.px(8);
                y += DATE_HEIGHT - Theme.px(8) + Theme.px(8);
                previous = row;
                continue;
            }

            row.lines = TextWrapper.wrap(row.message.content(), maxBubble - 2 * PAD_X,
                    line -> RichText.width(this::getFontMetrics, TEXT_FONT, line));
            row.lineHeight = row.lines.stream().anyMatch(RichText::containsEmoji)
                    ? Math.max(text.getHeight(), RichText.emojiSize(TEXT_FONT) + Theme.px(3)) : text.getHeight();
            int textWidth = 0;
            for (String line : row.lines) {
                textWidth = Math.max(textWidth, RichText.width(this::getFontMetrics, TEXT_FONT, line));
            }
            describeStatus(row);
            int metaWidth = meta.stringWidth(row.time)
                    + (row.status.isEmpty() ? 0 : Theme.px(8) + TextRuns.width(this::getFontMetrics, META_FONT, row.status));
            int nameWidth = row.senderName == null ? 0 : RichText.width(this::getFontMetrics, NAME_FONT, row.senderName);
            int contentWidth = Math.max(textWidth, Math.max(metaWidth, nameWidth));

            row.width = contentWidth + 2 * PAD_X;
            row.height = PAD_Y + (row.senderName == null ? 0 : name.getHeight() + 1)
                    + row.lines.size() * row.lineHeight + 3 + meta.getHeight() + PAD_Y - 1;

            int gap;
            if (previous == null || previous.isDay()) gap = Theme.px(4);
            else gap = previous.outgoing == row.outgoing
                    && previous.message.senderId().equals(row.message.senderId()) ? GAP_SAME : GAP_OTHER;
            y += gap;
            row.y = y;
            row.x = row.outgoing ? width - SIDE - row.width : SIDE;
            y += row.height;

            // where the "Retry" link is, so that clicks can be recognised
            row.retryRect = null;
            if (row.retryLink) {
                int right = row.x + row.width - PAD_X;
                int retryWidth = meta.stringWidth("Retry");
                int metaTop = row.y + row.height - PAD_Y + 1 - meta.getHeight();
                row.retryRect = new Rectangle(right - retryWidth - Theme.px(2), metaTop - Theme.px(2), retryWidth + Theme.px(4), meta.getHeight() + Theme.px(4));
            }
            previous = row;
        }
        contentHeight = y + BOTTOM;
    }

    /** Fills in the time and the delivery text of a message row. */
    private void describeStatus(Row row) {
        StoredMessage m = row.message;
        row.time = Instant.ofEpochMilli(m.timestamp()).atZone(ZoneId.systemDefault()).format(TIME);
        row.status = "";
        row.retryLink = false;
        if (!row.outgoing || noteChat) return;
        switch (m.status()) {
            case PENDING -> {
                row.status = "sending\u2026";
                row.statusColor = Painters.withAlpha(Color.WHITE, 170);
            }
            case DELIVERED -> {
                row.status = "\u2713";
                row.statusColor = Painters.withAlpha(Color.WHITE, 200);
            }
            case PARTIAL -> {
                row.status = "Some devices missed it \u00b7 Retry";
                row.statusColor = Theme.WARN;
                row.retryLink = true;
            }
            case FAILED -> {
                row.status = failureNotes.getOrDefault(m.msgId(), "Not delivered") + " \u00b7 Retry";
                row.statusColor = new Color(0xFF9A94);
                row.retryLink = true;
            }
            case RECEIVED -> { }
        }
    }

    @Override
    public Dimension getPreferredSize() {
        int width = Math.max(getWidth(), Theme.px(320));
        ensureLayout(width);
        return new Dimension(width, contentHeight);
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        boolean widthChanged = width != getWidth();
        super.setBounds(x, y, width, height);
        if (widthChanged) {
            dirty = true;
            revalidate();
        }
    }

    /** Height needed for the current messages at the given width (used by tests). */
    public int contentHeightFor(int width) {
        ensureLayout(width);
        return contentHeight;
    }

    // ------------------------------------------------------------------ painting

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Painters.smooth((Graphics2D) g0.create());
        g.setColor(getBackground());
        g.fillRect(0, 0, getWidth(), getHeight());
        ensureLayout(getWidth());

        if (rows.isEmpty()) {
            g.setFont(Theme.font(Font.PLAIN, 14f));
            g.setColor(Theme.MUTED);
            FontMetrics fm = g.getFontMetrics();
            int x = (getWidth() - fm.stringWidth(emptyText)) / 2;
            g.drawString(emptyText, Math.max(SIDE, x), getHeight() / 2);
            g.dispose();
            return;
        }

        Rectangle clip = g.getClipBounds() != null ? g.getClipBounds() : new Rectangle(0, 0, getWidth(), getHeight());
        for (Row row : rows) {
            if (row.y + row.height < clip.y) continue;
            if (row.y > clip.y + clip.height) break;
            if (row.isDay()) paintDay(g, row);
            else paintMessage(g, row);
        }
        g.dispose();
    }

    private void paintDay(Graphics2D g, Row row) {
        g.setFont(Theme.font(Font.PLAIN, 12f));
        FontMetrics fm = g.getFontMetrics();
        int width = fm.stringWidth(row.dayText) + Theme.px(26);
        int x = (getWidth() - width) / 2;
        g.setColor(Theme.PANEL);
        g.fillRoundRect(x, row.y, width, row.height, row.height, row.height);
        g.setColor(Theme.MUTED);
        g.drawString(row.dayText, x + Theme.px(13), row.y + (row.height - fm.getHeight()) / 2 + fm.getAscent());
    }

    private void paintMessage(Graphics2D g, Row row) {
        boolean failed = row.outgoing && !noteChat && row.message.status() == MessageStatus.FAILED;
        Color fill = row.outgoing ? (failed ? Theme.BUBBLE_OUT_FAILED : Theme.BUBBLE_OUT) : Theme.BUBBLE_IN;
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Float(row.x, row.y, row.width, row.height, ARC, ARC));

        FontMetrics text = g.getFontMetrics(TEXT_FONT);
        FontMetrics meta = g.getFontMetrics(META_FONT);
        FontMetrics name = g.getFontMetrics(NAME_FONT);

        int cursor = row.y + PAD_Y;
        if (row.senderName != null) {
            g.setFont(NAME_FONT);
            g.setColor(Theme.avatarColor(row.message.senderId()).brighter());
            RichText.draw(g, row.senderName, row.x + PAD_X, cursor + name.getAscent());
            cursor += name.getHeight() + 1;
        }

        g.setFont(TEXT_FONT);
        g.setColor(row.outgoing ? Color.WHITE : Theme.TEXT);
        for (String line : row.lines) {
            RichText.draw(g, line, row.x + PAD_X, cursor + (row.lineHeight - text.getHeight()) / 2 + text.getAscent());
            cursor += row.lineHeight;
        }

        // time on the left, delivery status on the right end of the bottom line
        int baseline = cursor + Theme.px(3) + meta.getAscent();
        int right = row.x + row.width - PAD_X;
        g.setFont(META_FONT);
        if (!row.status.isEmpty()) {
            int statusWidth = TextRuns.width(g, row.status);
            g.setColor(row.statusColor);
            TextRuns.draw(g, row.status, right - statusWidth, baseline);
            if (row.retryLink && row.retryRect != null) {
                int retryWidth = meta.stringWidth("Retry");
                g.drawLine(right - retryWidth, baseline + Theme.px(1), right, baseline + Theme.px(1));
            }
            right -= statusWidth + Theme.px(8);
        }
        g.setColor(row.outgoing ? Painters.withAlpha(Color.WHITE, 150) : Theme.MUTED);
        g.drawString(row.time, right - meta.stringWidth(row.time), baseline);
    }

    // ------------------------------------------------------------------ mouse

    /** The ID of the message whose "Retry" link is at this point, or null. */
    public String retryAt(Point point) {
        ensureLayout(getWidth());
        for (Row row : rows) {
            if (row.retryRect != null && row.retryRect.contains(point)) return row.message.msgId();
        }
        return null;
    }

    /** The text of the message bubble at this point, or null. */
    public String textAt(Point point) {
        ensureLayout(getWidth());
        for (Row row : rows) {
            if (!row.isDay() && new Rectangle(row.x, row.y, row.width, row.height).contains(point)) {
                return row.message.content();
            }
        }
        return null;
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        ensureLayout(getWidth());
        for (Row row : rows) {
            if (!row.isDay() && new Rectangle(row.x, row.y, row.width, row.height).contains(event.getPoint())) {
                return Instant.ofEpochMilli(row.message.timestamp()).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(Locale.ENGLISH));
            }
        }
        return null;
    }

    private void maybePopup(MouseEvent e) {
        if (!e.isPopupTrigger()) return;
        String text = textAt(e.getPoint());
        if (text == null) return;
        JPopupMenu menu = new JPopupMenu();
        JMenuItem copy = new JMenuItem("Copy text");
        copy.addActionListener(a -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(text), null));
        menu.add(copy);
        menu.show(this, e.getX(), e.getY());
    }

    // ------------------------------------------------------------------ Scrollable

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(Theme.px(600), Theme.px(400));
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Theme.px(28);
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? (int) (visibleRect.height * 0.9) : visibleRect.width;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
