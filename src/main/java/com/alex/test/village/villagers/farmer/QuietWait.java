package com.alex.test.village.villagers.farmer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Places where something just changed, handed out once nothing changed there for a moment. A player hoes and plants
 * block after block; one look at the whole when they pause is enough. Someone who never pauses is looked at anyway
 * after {@code longestTicks}. A place just handed out rests for {@code restTicks} before it is handed out again.
 */
final class QuietWait<K> {
    private record Times(long first, long last) {}

    private final int quietTicks;
    private final int longestTicks;
    private final int restTicks;
    private final Map<K, Times> waiting = new LinkedHashMap<>();
    /** When each place was handed out last; only those still resting. */
    private final Map<K, Long> resting = new HashMap<>();

    QuietWait(int quietTicks, int longestTicks) {
        this(quietTicks, longestTicks, 0);
    }

    QuietWait(int quietTicks, int longestTicks, int restTicks) {
        this.quietTicks = quietTicks;
        this.longestTicks = longestTicks;
        this.restTicks = restTicks;
    }

    void note(K place, long now) {
        waiting.merge(place, new Times(now, now), (old, latest) -> new Times(old.first(), now));
    }

    /** Whether this place will be handed out without another word. */
    boolean holds(K place) {
        return waiting.containsKey(place);
    }

    /** The places quiet for long enough, oldest first; each is handed out once. */
    List<K> due(long now) {
        if (waiting.isEmpty()) return List.of();
        if (!resting.isEmpty()) resting.values().removeIf(since -> now - since >= restTicks);
        List<K> due = new ArrayList<>();
        for (Iterator<Map.Entry<K, Times>> all = waiting.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<K, Times> entry = all.next();
            Times times = entry.getValue();
            if (now - times.last() < quietTicks && now - times.first() < longestTicks) continue;
            if (resting.containsKey(entry.getKey())) continue;
            due.add(entry.getKey());
            if (restTicks > 0) resting.put(entry.getKey(), now);
            all.remove();
        }
        return due;
    }

    void clear() {
        waiting.clear();
        resting.clear();
    }
}
