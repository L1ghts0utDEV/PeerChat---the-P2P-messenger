package peerchat.ui;

import peerchat.db.MessageStatus;
import peerchat.db.StoredMessage;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Draws into images, so it also runs on a machine without a screen. */
class MessageListViewTest {
    private static final long DAY = 24L * 60 * 60 * 1000;

    private static StoredMessage message(String id, String sender, String text, long time, MessageStatus status) {
        return new StoredMessage(1, id, "anna", sender, "anna", text, time, status);
    }

    private static MessageListView view(int width) {
        MessageListView view = new MessageListView();
        view.configure("me", id -> "Anna", false, false, "Nothing here");
        view.setBounds(0, 0, width, 600);
        return view;
    }

    /** Paints the view once, which also lays it out. */
    private static void paint(MessageListView view) {
        BufferedImage image = new BufferedImage(Math.max(1, view.getWidth()), 600, BufferedImage.TYPE_INT_ARGB);
        view.paint(image.createGraphics());
    }

    private static Set<String> retryLinksFound(MessageListView view) {
        java.util.HashSet<String> found = new java.util.HashSet<>();
        int height = view.contentHeightFor(view.getWidth());
        for (int y = 0; y < height; y += 3) {
            for (int x = 0; x < view.getWidth(); x += 3) {
                String id = view.retryAt(new Point(x, y));
                if (id != null) found.add(id);
            }
        }
        return found;
    }

    @Test
    void aFailedMessageShowsItsReasonUntilItIsSentAgain() {
        MessageListView view = view(600);
        long now = System.currentTimeMillis();
        StoredMessage failed = message("1", "me", "hello", now, MessageStatus.FAILED);
        view.setMessages(List.of(failed));
        paint(view);
        assertEquals("Not delivered \u00b7 Retry", view.statusTextOf("1"));

        view.setFailureNote("1", "Their PeerChat needs an update");
        paint(view);
        assertEquals("Their PeerChat needs an update \u00b7 Retry", view.statusTextOf("1"));
        assertTrue(retryLinksFound(view).contains("1"), "the Retry link must stay");

        view.updateStatus(failed); // the same status arriving again must not drop the reason
        paint(view);
        assertEquals("Their PeerChat needs an update \u00b7 Retry", view.statusTextOf("1"));

        view.updateStatus(message("1", "me", "hello", now, MessageStatus.PENDING)); // sent again
        paint(view);
        assertEquals("sending\u2026", view.statusTextOf("1"));
        view.updateStatus(failed);
        paint(view);
        assertEquals("Not delivered \u00b7 Retry", view.statusTextOf("1"));
    }

    @Test
    void heightGrowsWithEveryMessage() {
        MessageListView view = view(600);
        long now = System.currentTimeMillis();
        view.setMessages(List.of(message("1", "anna", "hi", now, MessageStatus.RECEIVED)));
        int one = view.contentHeightFor(600);
        view.append(message("2", "me", "hello", now + 1, MessageStatus.DELIVERED));
        int two = view.contentHeightFor(600);
        assertTrue(two > one, one + " then " + two);
        assertEquals(2, view.messageCount());
    }

    @Test
    void aNarrowerViewNeedsMoreLinesForALongMessage() {
        MessageListView wide = view(900);
        MessageListView narrow = view(360);
        String text = "This is a fairly long message that has to be wrapped into several lines on a narrow window, "
                + "but needs fewer lines when there is a lot of room.";
        StoredMessage long1 = message("1", "anna", text, System.currentTimeMillis(), MessageStatus.RECEIVED);
        wide.setMessages(List.of(long1));
        narrow.setMessages(List.of(long1));
        assertTrue(narrow.contentHeightFor(360) > wide.contentHeightFor(900));
    }

    @Test
    void appendingTheSameMessageTwiceShowsItOnce() {
        MessageListView view = view(600);
        StoredMessage m = message("1", "anna", "hi", System.currentTimeMillis(), MessageStatus.RECEIVED);
        view.append(m);
        view.append(m);
        assertEquals(1, view.messageCount());
    }

    @Test
    void updateStatusFindsKnownMessagesOnly() {
        MessageListView view = view(600);
        StoredMessage m = message("1", "me", "hi", System.currentTimeMillis(), MessageStatus.PENDING);
        view.setMessages(List.of(m));
        assertTrue(view.updateStatus(m.withStatus(MessageStatus.DELIVERED)));
        assertFalse(view.updateStatus(message("nope", "me", "x", 0, MessageStatus.FAILED)));
    }

    @Test
    void aNewDayGetsAHeading() {
        MessageListView sameDay = view(600);
        MessageListView twoDays = view(600);
        long now = System.currentTimeMillis();
        sameDay.setMessages(List.of(message("1", "anna", "a", now, MessageStatus.RECEIVED),
                message("2", "anna", "b", now + 1, MessageStatus.RECEIVED)));
        twoDays.setMessages(List.of(message("1", "anna", "a", now - 3 * DAY, MessageStatus.RECEIVED),
                message("2", "anna", "b", now, MessageStatus.RECEIVED)));
        assertTrue(twoDays.contentHeightFor(600) > sameDay.contentHeightFor(600));
    }

    @Test
    void onlyFailedAndPartialMessagesOfYoursOfferRetry() {
        MessageListView view = view(600);
        long now = System.currentTimeMillis();
        List<StoredMessage> all = new ArrayList<>();
        all.add(message("failed", "me", "one", now, MessageStatus.FAILED));
        all.add(message("partial", "me", "two", now + 1, MessageStatus.PARTIAL));
        all.add(message("delivered", "me", "three", now + 2, MessageStatus.DELIVERED));
        all.add(message("pending", "me", "four", now + 3, MessageStatus.PENDING));
        all.add(message("received", "anna", "five", now + 4, MessageStatus.RECEIVED));
        view.setMessages(all);
        paint(view);
        assertEquals(Set.of("failed", "partial"), retryLinksFound(view));
    }

    @Test
    void retryDisappearsOnceAMessageIsDelivered() {
        MessageListView view = view(600);
        StoredMessage failed = message("1", "me", "hi", System.currentTimeMillis(), MessageStatus.FAILED);
        view.setMessages(List.of(failed));
        paint(view);
        assertEquals(Set.of("1"), retryLinksFound(view));
        view.updateStatus(failed.withStatus(MessageStatus.DELIVERED));
        paint(view);
        assertEquals(Set.of(), retryLinksFound(view));
    }

    @Test
    void textAtGivesTheMessageUnderThePoint() {
        MessageListView view = view(600);
        view.setMessages(List.of(message("1", "anna", "find me", System.currentTimeMillis(), MessageStatus.RECEIVED)));
        paint(view);
        String found = null;
        for (int y = 0; y < view.contentHeightFor(600) && found == null; y += 4) {
            for (int x = 0; x < 600 && found == null; x += 4) found = view.textAt(new Point(x, y));
        }
        assertEquals("find me", found);
        assertNull(view.textAt(new Point(-5, -5)));
    }
}
