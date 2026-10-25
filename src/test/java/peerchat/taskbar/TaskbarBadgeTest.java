package peerchat.taskbar;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TaskbarBadgeTest {
    private static final class Recorder implements TaskbarBadge.Backend {
        final List<Integer> shown = Collections.synchronizedList(new ArrayList<>());
        volatile boolean closed;

        @Override
        public void show(int count) {
            shown.add(count);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    void sendsOnlyChangesAndClearsWhenClosed() {
        Recorder recorder = new Recorder();
        TaskbarBadge badge = new TaskbarBadge(recorder);
        badge.update(0);
        badge.update(3);
        badge.update(3);
        badge.update(4);
        badge.update(-2);
        badge.update(0);
        badge.close();
        badge.update(9);
        assertEquals(List.of(0, 3, 4, 0, 0), recorder.shown, "last 0 comes from close()");
        assertEquals(true, recorder.closed);
    }

    @Test
    void aBackendThatFailsDoesNotBreakTheBadge() {
        TaskbarBadge.Backend failing = new TaskbarBadge.Backend() {
            @Override
            public void show(int count) throws Exception {
                throw new java.io.IOException("no bus");
            }

            @Override
            public void close() {
            }
        };
        TaskbarBadge badge = new TaskbarBadge(failing);
        badge.update(1);
        badge.update(2);
        badge.close();
    }
}
