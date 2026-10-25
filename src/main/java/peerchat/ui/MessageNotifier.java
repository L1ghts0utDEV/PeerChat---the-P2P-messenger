package peerchat.ui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Decides when a new message deserves a desktop notification and what it says. One notification per chat at most
 * every few seconds, so a quick back-and-forth does not stack up pop-ups (the unread count in the window still
 * counts every message).
 */
final class MessageNotifier {
    static final long THROTTLE_MILLIS = 3000;
    static final int MAX_BODY_CHARS = 120;

    private final Notifier sink;
    private final LongSupplier millisClock;
    private final Map<String, Long> lastShown = new HashMap<>();

    MessageNotifier(Notifier sink, LongSupplier millisClock) {
        this.sink = sink;
        this.millisClock = millisClock;
    }

    /** Returns true if a notification was shown. */
    boolean messageArrived(String roomId, String senderName, boolean everyone, String text) {
        long now = millisClock.getAsLong();
        Long before = lastShown.get(roomId);
        if (before != null && now - before < THROTTLE_MILLIS) return false;
        lastShown.put(roomId, now);
        sink.show(everyone ? senderName + " (Everyone)" : senderName, preview(text));
        return true;
    }

    /** One line, no more than {@value #MAX_BODY_CHARS} characters, and never cut in the middle of an emoji. */
    static String preview(String text) {
        String oneLine = text.replaceAll("\\s+", " ").strip();
        if (oneLine.codePointCount(0, oneLine.length()) <= MAX_BODY_CHARS) return oneLine;
        int end = oneLine.offsetByCodePoints(0, MAX_BODY_CHARS - 1);
        return oneLine.substring(0, end).stripTrailing() + "\u2026";
    }

    Notifier sink() {
        return sink;
    }
}
