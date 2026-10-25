package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageNotifierTest {

    private static final class Recorder implements Notifier {
        final List<String> shown = new ArrayList<>();

        @Override
        public void show(String title, String body) {
            shown.add(title + " | " + body);
        }

        @Override
        public String name() {
            return "recorder";
        }
    }

    private final Recorder recorder = new Recorder();
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final MessageNotifier notifier = new MessageNotifier(recorder, clock::get);

    @Test
    void titleIsTheSenderAndEveryoneMessagesSayWhere() {
        assertTrue(notifier.messageArrived("dev-1", "Laptop", false, "hello"));
        assertTrue(notifier.messageArrived("EVERYONE", "Phone", true, "dinner at 7"));
        assertEquals(List.of("Laptop | hello", "Phone (Everyone) | dinner at 7"), recorder.shown);
    }

    @Test
    void aChatMakesOnlyOnePopUpEveryFewSeconds() {
        assertTrue(notifier.messageArrived("dev-1", "Laptop", false, "one"));
        clock.addAndGet(1000);
        assertFalse(notifier.messageArrived("dev-1", "Laptop", false, "two"));
        assertTrue(notifier.messageArrived("dev-2", "Phone", false, "other chat is not held back"));
        clock.addAndGet(MessageNotifier.THROTTLE_MILLIS);
        assertTrue(notifier.messageArrived("dev-1", "Laptop", false, "three"));
        assertEquals(3, recorder.shown.size());
    }

    @Test
    void previewIsOneShortLine() {
        assertEquals("line one line two", MessageNotifier.preview("  line one\n\n  line\ttwo \n"));
        String shortened = MessageNotifier.preview("x".repeat(500));
        assertEquals(MessageNotifier.MAX_BODY_CHARS, shortened.codePointCount(0, shortened.length()));
        assertTrue(shortened.endsWith("\u2026"));
        assertEquals("exactly".repeat(1), MessageNotifier.preview("exactly"));
        assertEquals("y".repeat(MessageNotifier.MAX_BODY_CHARS), MessageNotifier.preview("y".repeat(MessageNotifier.MAX_BODY_CHARS)));
    }

    @Test
    void previewNeverCutsAnEmojiInHalf() {
        String shortened = MessageNotifier.preview("\ud83d\ude00".repeat(300));
        assertEquals(MessageNotifier.MAX_BODY_CHARS, shortened.codePointCount(0, shortened.length()));
        assertEquals("\ud83d\ude00".repeat(MessageNotifier.MAX_BODY_CHARS - 1) + "\u2026", shortened);
        assertFalse(Character.isHighSurrogate(shortened.charAt(shortened.length() - 1)));
    }
}
