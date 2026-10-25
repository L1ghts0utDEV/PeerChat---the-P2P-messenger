package peerchat.net;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionLimiterTest {
    private final AtomicLong nanos = new AtomicLong();

    private void pass(long millis) {
        nanos.addAndGet(millis * 1_000_000L);
    }

    @Test
    void onlyAFewConnectionsFromOneAddressMayBeOpenAtOnce() {
        ConnectionLimiter limiter = new ConnectionLimiter(2, 100, 10_000, nanos::get);
        assertTrue(limiter.tryEnter("10.0.0.5"));
        assertTrue(limiter.tryEnter("10.0.0.5"));
        assertFalse(limiter.tryEnter("10.0.0.5"), "a third open connection");
        assertTrue(limiter.tryEnter("10.0.0.6"), "another address is not affected");
        limiter.leave("10.0.0.5");
        assertTrue(limiter.tryEnter("10.0.0.5"), "a slot is free again");
    }

    @Test
    void newConnectionsPerTimeWindowAreLimitedAndTheWindowSlides() {
        ConnectionLimiter limiter = new ConnectionLimiter(50, 3, 1000, nanos::get);
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.tryEnter("a"));
            limiter.leave("a"); // closed again at once, only the rate counts
            pass(100);
        }
        assertFalse(limiter.tryEnter("a"), "4 in 300 ms");
        pass(750);  // now 1050 ms after the first one
        assertTrue(limiter.tryEnter("a"), "the first one has left the window");
        limiter.leave("a");
        assertFalse(limiter.tryEnter("a"), "the second and third are still inside");
        pass(1000);
        assertTrue(limiter.tryEnter("a"));
    }

    @Test
    void aRefusedConnectionIsNotCountedAndLeavingTwiceIsHarmless() {
        ConnectionLimiter limiter = new ConnectionLimiter(1, 100, 10_000, nanos::get);
        assertTrue(limiter.tryEnter("a"));
        assertFalse(limiter.tryEnter("a"));
        assertFalse(limiter.tryEnter("a"));
        limiter.leave("a");
        limiter.leave("a");
        limiter.leave("never-seen");
        assertTrue(limiter.tryEnter("a"));
        assertFalse(limiter.tryEnter("a"));
    }

    @Test
    void idleAddressesAreForgottenSoTheTableStaysSmall() {
        ConnectionLimiter limiter = new ConnectionLimiter(5, 100, 1000, nanos::get);
        for (int i = 0; i < 1500; i++) {
            assertTrue(limiter.tryEnter("10.1." + (i / 250) + "." + (i % 250)));
            limiter.leave("10.1." + (i / 250) + "." + (i % 250));
        }
        pass(2000);
        assertTrue(limiter.tryEnter("fresh"));
        assertEquals(1, limiter.trackedAddresses(), "everything old was cleaned out");
    }

    @Test
    void limitsMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new ConnectionLimiter(0, 10, 1000, nanos::get));
        assertThrows(IllegalArgumentException.class, () -> new ConnectionLimiter(10, 0, 1000, nanos::get));
        assertThrows(IllegalArgumentException.class, () -> new ConnectionLimiter(10, 10, 0, nanos::get));
    }
}
