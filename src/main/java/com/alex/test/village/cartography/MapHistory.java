package com.alex.test.village.cartography;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Which days of a village's old maps are kept. Minecraft-free. */
public final class MapHistory {

    /** Every map of the last this many days is kept. */
    public static final int EVERY_DAY_FOR = 30;
    /** Of older ones, one in this many days. */
    public static final int THEN_ONE_IN = 7;
    /** At most this many old maps a village. */
    public static final int MOST = 60;

    private MapHistory() {}

    /**
     * The days to keep of {@code days}: the first one always, every one of the last {@value #EVERY_DAY_FOR}
     * days, then the latest of each week, and at most {@value #MOST} in all (the oldest after the first go).
     */
    public static List<Long> keep(Iterable<Long> days, long today) {
        TreeSet<Long> sorted = new TreeSet<>();
        for (Long day : days) sorted.add(day);
        if (sorted.isEmpty()) return List.of();
        long first = sorted.first();
        List<Long> kept = new ArrayList<>();
        long week = Long.MIN_VALUE;
        for (Long day : sorted.descendingSet()) {
            if (day > today - EVERY_DAY_FOR) {
                kept.add(day);
                continue;
            }
            long its = Math.floorDiv(day, THEN_ONE_IN);
            if (its == week) continue;
            week = its;
            kept.add(day);
        }
        if (!kept.contains(first)) kept.add(first);
        while (kept.size() > MOST) kept.remove(kept.size() - 2);
        java.util.Collections.reverse(kept);
        return List.copyOf(kept);
    }
}
