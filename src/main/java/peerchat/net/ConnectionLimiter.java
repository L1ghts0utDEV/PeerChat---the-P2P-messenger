package peerchat.net;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Stops one remote address from using up the server: it may have only a few connections open at the same time, and
 * only so many new ones within a time window. Other addresses are not affected.
 */
public final class ConnectionLimiter {
    /** Generous for real use (a person typing, a scan, a burst of messages) but far below what a flood needs. */
    public static final int DEFAULT_MAX_OPEN = 16;
    public static final int DEFAULT_MAX_PER_WINDOW = 100;
    public static final long DEFAULT_WINDOW_MILLIS = 10_000;

    private static final int CLEAN_UP_ABOVE = 1024;

    private final int maxOpen;
    private final int maxPerWindow;
    private final long windowNanos;
    private final LongSupplier nanoClock;
    private final Map<String, Entry> entries = new HashMap<>();

    private static final class Entry {
        int open;
        final ArrayDeque<Long> recent = new ArrayDeque<>();
    }

    public ConnectionLimiter() {
        this(DEFAULT_MAX_OPEN, DEFAULT_MAX_PER_WINDOW, DEFAULT_WINDOW_MILLIS, System::nanoTime);
    }

    public ConnectionLimiter(int maxOpen, int maxPerWindow, long windowMillis, LongSupplier nanoClock) {
        if (maxOpen < 1 || maxPerWindow < 1 || windowMillis < 1) throw new IllegalArgumentException("Limits must be positive");
        this.maxOpen = maxOpen;
        this.maxPerWindow = maxPerWindow;
        this.windowNanos = windowMillis * 1_000_000L;
        this.nanoClock = nanoClock;
    }

    /** Counts a new connection from the address. Returns false if it is over a limit (it is then not counted). */
    public synchronized boolean tryEnter(String address) {
        long now = nanoClock.getAsLong();
        if (entries.size() > CLEAN_UP_ABOVE) cleanUp(now);
        Entry entry = entries.computeIfAbsent(address, key -> new Entry());
        forgetOld(entry, now);
        if (entry.open >= maxOpen || entry.recent.size() >= maxPerWindow) return false;
        entry.open++;
        entry.recent.addLast(now);
        return true;
    }

    /** Call when a connection that was let in has ended. */
    public synchronized void leave(String address) {
        Entry entry = entries.get(address);
        if (entry == null) return;
        if (entry.open > 0) entry.open--;
        if (entry.open == 0 && entry.recent.isEmpty()) entries.remove(address);
    }

    private void forgetOld(Entry entry, long now) {
        while (!entry.recent.isEmpty() && now - entry.recent.peekFirst() >= windowNanos) {
            entry.recent.removeFirst();
        }
    }

    private void cleanUp(long now) {
        entries.values().removeIf(entry -> {
            forgetOld(entry, now);
            return entry.open == 0 && entry.recent.isEmpty();
        });
    }

    /** Number of addresses being tracked (for tests). */
    synchronized int trackedAddresses() {
        return entries.size();
    }
}
