package peerchat.ui;

import peerchat.chat.TextRules;
import peerchat.db.StoredMessage;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.function.Function;

/** The right side: the header of the open chat, its messages, and the box to write a new message. */
@SuppressWarnings({"serial", "this-escape"})
public final class ChatPanel extends JPanel {

    /** What the window must do when the user acts in the chat. */
    public interface Handler {
        void send(String text);

        void retry(String messageId);

        void unpair();

        void addDevice();

        /** Opens the dialog for the private nickname of the open device chat. */
        default void editNickname() {
        }

        /** The emoji used most recently, newest first. */
        default List<String> recentEmoji() {
            return List.of();
        }

        /** Remembers that the emoji was used. */
        default void emojiUsed(String emoji) {
        }
    }

    private static final String CARD_WELCOME = "welcome";
    private static final String CARD_CHAT = "chat";

    private final CardLayout cards = new CardLayout();
    private final MessageListView list = new MessageListView();
    private final JScrollPane scroll = new JScrollPane(list);
    private final Header header = new Header();
    private final Composer composer = new Composer();
    private final Handler handler;
    private final Welcome welcome;

    public ChatPanel(Handler handler) {
        super(null);
        this.handler = handler;
        setLayout(cards);
        setBackground(Theme.BG);

        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.BG);
        scroll.getVerticalScrollBar().setUnitIncrement(Theme.px(28));
        list.setRetryHandler(handler::retry);

        JPanel chat = new JPanel(new BorderLayout());
        chat.setBackground(Theme.BG);
        chat.add(header, BorderLayout.NORTH);
        chat.add(scroll, BorderLayout.CENTER);
        chat.add(composer, BorderLayout.SOUTH);

        welcome = new Welcome();
        add(welcome, CARD_WELCOME);
        add(chat, CARD_CHAT);
        cards.show(this, CARD_WELCOME);
    }

    /** Shows the "nothing selected / no devices yet" page. */
    public void showWelcome(boolean hasDevices) {
        welcome.setHasDevices(hasDevices);
        cards.show(this, CARD_WELCOME);
    }

    /** Refreshes the header of the open chat (for example when the other device goes online) without reloading it. */
    public void updateHeader(ChatEntry entry) {
        header.setEntry(entry);
        header.repaint();
    }

    public void showRoom(ChatEntry entry, List<StoredMessage> history, String meId, Function<String, String> nameOf) {
        boolean group = entry.kind() == ChatEntry.Kind.EVERYONE;
        boolean notes = entry.kind() == ChatEntry.Kind.SELF;
        String empty = switch (entry.kind()) {
            case SELF -> "Notes to yourself stay on this device. Write one below.";
            case EVERYONE -> "Messages here go to every paired device.";
            case DEVICE -> "No messages yet. Say hello!";
        };
        list.configure(meId, nameOf, group, notes, empty);
        list.setMessages(history);
        header.setEntry(entry);
        composer.setHint(switch (entry.kind()) {
            case SELF -> "Write a note\u2026";
            case EVERYONE -> "Message everyone\u2026";
            case DEVICE -> "Message " + entry.title() + "\u2026";
        });
        cards.show(this, CARD_CHAT);
        scrollToBottomLater();
        composer.focusInput();
    }

    /** Adds a message. Scrolls down if the user is already at the bottom, or if the message is the user's own. */
    public void append(StoredMessage message, boolean own) {
        boolean wasAtBottom = isAtBottom();
        list.append(message);
        if (wasAtBottom || own) scrollToBottomLater();
    }

    public void updateStatus(StoredMessage message) {
        list.updateStatus(message);
    }

    /** Shows a reason on a message that could not be delivered (see MessageListView). */
    public void setFailureNote(String messageId, String note) {
        list.setFailureNote(messageId, note);
    }

    public void focusInput() {
        composer.focusInput();
    }

    private boolean isAtBottom() {
        JScrollBar bar = scroll.getVerticalScrollBar();
        return bar.getMaximum() - (bar.getValue() + bar.getVisibleAmount()) < Theme.px(60);
    }

    private void scrollToBottomLater() {
        SwingUtilities.invokeLater(() -> {
            scroll.validate();
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    // ------------------------------------------------------------------ header

    private final class Header extends JPanel {
        private ChatEntry entry;
        private final RoundedButton menuButton = RoundedButton.round("\u22EE", Theme.PANEL, Theme.px(34), 18f);

        Header() {
            super(null);
            setPreferredSize(new Dimension(Theme.px(100), Theme.px(70)));
            setBackground(Theme.SIDEBAR);
            menuButton.setToolTipText("More");
            menuButton.addActionListener(e -> {
                JPopupMenu menu = new JPopupMenu();
                JMenuItem nickname = new JMenuItem("Nickname\u2026");
                nickname.addActionListener(a -> handler.editNickname());
                menu.add(nickname);
                JMenuItem unpair = new JMenuItem("Unpair " + (entry == null ? "" : entry.title()) + "\u2026");
                unpair.addActionListener(a -> handler.unpair());
                menu.add(unpair);
                menu.show(menuButton, 0, menuButton.getHeight());
            });
            add(menuButton);
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    menuButton.setBounds(getWidth() - Theme.px(34) - Theme.px(18), Theme.px(18), Theme.px(34), Theme.px(34));
                }
            });
        }

        void setEntry(ChatEntry entry) {
            this.entry = entry;
            menuButton.setVisible(entry.kind() == ChatEntry.Kind.DEVICE);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            if (entry == null) return;
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            int d = Theme.px(42);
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
            Painters.avatar(g, Theme.px(22), (getHeight() - d) / 2, d, label, color);
            g.setFont(Theme.font(Font.BOLD, 16f));
            g.setColor(Theme.TEXT);
            RichText.draw(g, entry.title(), Theme.px(22) + d + Theme.px(14), Theme.px(32));
            g.setFont(Theme.font(Font.PLAIN, 12f));
            int subtitleX = Theme.px(22) + d + Theme.px(14);
            if (entry.kind() == ChatEntry.Kind.DEVICE) {
                String status = entry.online() ? "Online" : "Offline";
                g.setColor(entry.online() ? Theme.OK : Theme.MUTED);
                g.drawString(status, subtitleX, Theme.px(51));
                subtitleX += g.getFontMetrics().stringWidth(status);
                g.setColor(Theme.MUTED);
                RichText.draw(g, " \u00b7 " + entry.subtitle(), subtitleX, Theme.px(51));
            } else {
                g.setColor(Theme.MUTED);
                RichText.draw(g, entry.subtitle(), subtitleX, Theme.px(51));
            }
            g.setColor(Theme.DIVIDER);
            g.fillRect(0, getHeight() - Theme.px(1), getWidth(), Theme.px(1));
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ composer

    private final class Composer extends JPanel {
        private static final int MAX_LINES = 6;
        private final HintTextArea input = new HintTextArea();
        private final JScrollPane inputScroll = new JScrollPane(input);
        private final RoundedButton send = RoundedButton.round("\u2191", Theme.ACCENT, Theme.px(40), 20f);
        private final JLabel counter = new JLabel(" ");
        private final EmojiButton emojiButton = new EmojiButton(this::openEmojiPicker);

        Composer() {
            super(null);
            setBackground(Theme.BG);
            setBorder(new EmptyBorder(0, 0, 0, 0));

            input.setLineWrap(true);
            input.setWrapStyleWord(true);
            input.setFont(Theme.font(Font.PLAIN, 14f));
            input.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    adjustInputFont();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    adjustInputFont();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    adjustInputFont();
                }
            });
            input.setForeground(Theme.TEXT);
            input.setCaretColor(Theme.TEXT);
            input.setOpaque(false);
            input.setBorder(null);
            inputScroll.setBorder(null);
            inputScroll.setOpaque(false);
            inputScroll.getViewport().setOpaque(false);
            inputScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            inputScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);

            counter.setFont(Theme.font(Font.PLAIN, 11f));
            counter.setForeground(Theme.MUTED);

            send.setToolTipText("Send (Enter)");
            send.addActionListener(e -> submit());
            add(inputScroll);
            add(emojiButton);
            emojiButton.setVisible(Emoji.available());
            add(send);
            add(counter);

            input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "send");
            input.getActionMap().put("send", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    submit();
                }
            });
            input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), "insert-break");

            input.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    changedLater();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    changedLater();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    changedLater();
                }
            });
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    doLayout();
                    changed();
                }
            });
            setPreferredSize(new Dimension(Theme.px(100), Theme.px(78)));
            changed();
        }

        void setHint(String text) {
            input.hint = text;
            input.repaint();
        }

        void focusInput() {
            input.requestFocusInWindow();
        }

        private int boxLeft() {
            return Theme.px(20);
        }

        /** Room at the right end of the input box for the emoji button. */
        private int emojiSpace() {
            return Emoji.available() ? Theme.px(34) : 0;
        }

        private void openEmojiPicker() {
            if (EmojiPicker.justClosed()) return;
            java.awt.Window owner = SwingUtilities.getWindowAncestor(this);
            if (owner == null) return;
            EmojiPicker.show(owner, emojiButton, handler.recentEmoji(), emoji -> {
                input.replaceSelection(emoji);
                input.requestFocusInWindow();
                handler.emojiUsed(emoji);
            });
        }

        private int boxWidth() {
            return Math.max(Theme.px(100), getWidth() - Theme.px(20) - Theme.px(20) - Theme.px(40) - Theme.px(12));
        }

        @Override
        public void doLayout() {
            int boxHeight = getHeight() - Theme.px(24);
            inputScroll.setBounds(boxLeft() + Theme.px(14), Theme.px(12) + Theme.px(6), boxWidth() - Theme.px(28) - emojiSpace(), Math.max(Theme.px(20), boxHeight - Theme.px(12)));
            // the button is a little smaller than a one-line box and sits on the centre of the last line of text
            int lineHeight = input.getFontMetrics(input.getFont()).getHeight();
            int size = Math.min(Theme.px(28), lineHeight + Theme.px(8));
            int centreY = getHeight() - Theme.px(12) - (lineHeight + Theme.px(12)) / 2;   // centre of the box's last line
            emojiButton.setBounds(boxLeft() + boxWidth() - size - Theme.px(6), centreY - size / 2, size, size);
            send.setBounds(getWidth() - Theme.px(20) - Theme.px(40), getHeight() - Theme.px(12) - Theme.px(40), Theme.px(40), Theme.px(40));
            counter.setBounds(getWidth() - Theme.px(20) - Theme.px(40) - Theme.px(60), getHeight() - Theme.px(12) - Theme.px(40) - Theme.px(16), Theme.px(52), Theme.px(14));
            counter.setHorizontalAlignment(JLabel.RIGHT);
        }

        /** The input shows other scripts and symbols with the system font while it holds any (later, so that the text is not changed under the document's own update). */
        private void adjustInputFont() {
            SwingUtilities.invokeLater(() -> {
                Font base = Theme.font(Font.PLAIN, 14f);
                Font wanted = Fonts.forText(base, RichText.withoutEmoji(input.getText()));
                if (!wanted.equals(input.getFont())) {
                    input.setFont(wanted);
                    changed();
                }
            });
        }

        private boolean changePending;

        /**
         * The box is measured after the text component has updated its own layout. Measuring inside the document
         * event (as this once did) breaks with emoji and other complex text: Swing's layout is out of date then and
         * throws "TextHitInfo is out of range" when the whole text is replaced or deleted.
         */
        private void changedLater() {
            if (changePending) return;
            changePending = true;
            SwingUtilities.invokeLater(() -> {
                changePending = false;
                changed();
            });
        }

        private void changed() {
            // grow the box with the text, up to MAX_LINES lines
            FontMetrics fm = input.getFontMetrics(input.getFont());
            int width = Math.max(Theme.px(50), boxWidth() - Theme.px(28) - emojiSpace());
            input.setSize(width, Short.MAX_VALUE);
            int wanted = Math.min(MAX_LINES * fm.getHeight(), Math.max(fm.getHeight(), input.getPreferredSize().height));
            int total = wanted + Theme.px(12) + Theme.px(24);
            if (getPreferredSize().height != total) {
                setPreferredSize(new Dimension(Theme.px(100), total));
                revalidate();
            }

            int length = input.getText().codePointCount(0, input.getText().length());
            boolean tooLong = length > TextRules.MAX_CODE_POINTS;
            counter.setText(length > TextRules.MAX_CODE_POINTS - 500 ? length + "/" + TextRules.MAX_CODE_POINTS : " ");
            counter.setForeground(tooLong ? Theme.DANGER : Theme.MUTED);
            send.setEnabled(!input.getText().isBlank() && !tooLong);
            repaint();
        }

        private void submit() {
            String text = input.getText();
            if (text.isBlank() || text.codePointCount(0, text.length()) > TextRules.MAX_CODE_POINTS) return;
            input.setText("");
            handler.send(text);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.PANEL);
            g.fillRoundRect(boxLeft(), Theme.px(12), boxWidth(), getHeight() - Theme.px(24), Theme.px(22), Theme.px(22));
            g.dispose();
        }
    }

    /** A text area that shows a grey hint while it is empty. */
    private static final class HintTextArea extends EmojiTextArea {
        private static final long serialVersionUID = 1L;
        String hint = "";

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            if (getText().isEmpty() && !hint.isEmpty()) {
                Graphics2D g = Painters.smooth((Graphics2D) g0.create());
                g.setColor(Theme.MUTED);
                g.setFont(getFont());
                RichText.draw(g, hint, getInsets().left, getInsets().top + g.getFontMetrics().getAscent());
                g.dispose();
            }
        }
    }

    // ------------------------------------------------------------------ welcome page

    private final class Welcome extends JComponent {
        private boolean hasDevices;
        private final RoundedButton add = new RoundedButton("Add device", Theme.ACCENT);

        Welcome() {
            setLayout(null);
            add.addActionListener(e -> handler.addDevice());
            add(add);
        }

        void setHasDevices(boolean hasDevices) {
            this.hasDevices = hasDevices;
            add.setVisible(!hasDevices);
            repaint();
        }

        @Override
        public void doLayout() {
            Dimension size = add.getPreferredSize();
            add.setBounds((getWidth() - size.width) / 2, getHeight() / 2 + Theme.px(52), size.width, size.height);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Painters.smooth((Graphics2D) g0.create());
            g.setColor(Theme.BG);
            g.fillRect(0, 0, getWidth(), getHeight());
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            Painters.avatar(g, cx - Theme.px(36), cy - Theme.px(120), Theme.px(72), "HH", Theme.ACCENT);
            center(g, "Welcome to PeerChat", Theme.font(Font.BOLD, 22f), Theme.TEXT, cx, cy - Theme.px(10));
            String line = hasDevices ? "Choose a chat on the left."
                    : "Pair a second device to start chatting.";
            center(g, line, Theme.font(Font.PLAIN, 14f), Theme.MUTED, cx, cy + Theme.px(20));
            if (!hasDevices) {
                center(g, "Both devices must run PeerChat in the same home network.",
                        Theme.font(Font.PLAIN, 12f), Theme.MUTED, cx, cy + Theme.px(40));
            }
            g.dispose();
        }

        private void center(Graphics2D g, String text, Font font, Color color, int cx, int baseline) {
            g.setFont(font);
            g.setColor(color);
            g.drawString(text, cx - g.getFontMetrics().stringWidth(text) / 2, baseline);
        }
    }
}
