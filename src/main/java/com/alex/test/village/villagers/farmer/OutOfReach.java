package com.alex.test.village.villagers.farmer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Spots in a field no farmer could stand beside, as behind a fence without a gate. Only a few are tried per request; when they
 * all waited the same minute, the same ones came up again each time and the ripe wheat in the rest of the field was never cut.
 */
final class OutOfReach {
    private static final int LONGEST = 5;

    private record Miss(UUID field, int times) {}

    private final Map<Long, Miss> misses = new HashMap<>();

    /** One more try with nowhere to stand; how long the spot is left alone now. */
    int missed(UUID field, long spot, int once) {
        Miss old = misses.get(spot);
        int times = old == null ? 1 : Math.min(LONGEST, old.times() + 1);
        misses.put(spot, new Miss(field, times));
        return times * once;
    }

    List<Long> in(UUID field) {
        List<Long> spots = new ArrayList<>();
        misses.forEach((spot, miss) -> {
            if (miss.field().equals(field)) spots.add(spot);
        });
        return spots;
    }

    /** A farmer can stand by {@code spot}. If that is news, the way is open: all of its field that may be tried again now. */
    List<Long> reached(UUID field, long spot) {
        if (!misses.containsKey(spot)) return List.of();
        List<Long> spots = in(field);
        misses.keySet().removeAll(spots);
        misses.remove(spot);
        return spots;
    }

    void clear() {
        misses.clear();
    }
}
