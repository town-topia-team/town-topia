package com.alex.test.village.building;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Answers kept for a few ticks: a value is handed out again until it is {@code keepFor} ticks old, or until its
 * group is forgotten (a change that makes it wrong). Old entries are swept when a new one is put. Used on the
 * server thread only.
 *
 * @param <K> what the answer is for
 * @param <V> the answer
 */
final class ShortCache<K, V> {

    private final int keepFor;
    private final Map<K, Entry<V>> entries = new HashMap<>();

    private record Entry<V>(V value, @Nullable Object group, long made) {}

    ShortCache(int keepFor) {
        this.keepFor = keepFor;
    }

    /** The kept answer, or null when there is none or it is too old. */
    @Nullable
    V get(K key, long now) {
        Entry<V> entry = entries.get(key);
        if (entry == null) return null;
        if (!fresh(entry, now)) {
            entries.remove(key);
            return null;
        }
        return entry.value();
    }

    void put(K key, @Nullable Object group, V value, long now) {
        entries.values().removeIf(entry -> !fresh(entry, now));
        entries.put(key, new Entry<>(value, group, now));
    }

    /** Drops every answer of the group. */
    void forgetGroup(Object group) {
        entries.values().removeIf(entry -> Objects.equals(entry.group(), group));
    }

    void clear() {
        entries.clear();
    }

    int size() {
        return entries.size();
    }

    private boolean fresh(Entry<V> entry, long now) {
        long age = now - entry.made();
        return age >= 0 && age < keepFor;
    }
}
