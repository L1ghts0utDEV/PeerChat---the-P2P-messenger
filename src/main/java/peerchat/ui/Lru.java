package peerchat.ui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A small thread-safe cache that forgets the least recently used entry once it is full. */
@SuppressWarnings("serial")
final class Lru<K, V> extends LinkedHashMap<K, V> {
    private final int capacity;

    private Lru(int capacity) {
        super(64, 0.75f, true);
        this.capacity = capacity;
    }

    static <K, V> Map<K, V> of(int capacity) {
        return Collections.synchronizedMap(new Lru<>(capacity));
    }

    @Override
    protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
        return size() > capacity;
    }
}
