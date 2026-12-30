package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * The plots of one field that wait for a farmer: the one list every question about them is answered from, be it "is there
 * work", "which job", "which seed to fetch" or "why does nobody work". Each question used to go through the field by rules
 * of its own, and wherever two of them differed a farmer went to work, found nothing and left again, or no field in the
 * village grew any more. No Minecraft in here, so it can be tested.
 *
 * @param <P> a plot
 * @param <C> a crop; null for a plot on which any crop may go
 */
final class PlotWork<P, C> {
    enum Kind {
        /** Hoed, and nothing stands on it. */
        SOW,
        /** Was a plot before and lies there as dirt. */
        HOE_AGAIN,
        /** Never hoed: the field grows. */
        HOE_NEW
    }

    private final Map<Kind, Map<P, C>> plots = new EnumMap<>(Kind.class);
    private final Map<Kind, Map<C, Integer>> need = new EnumMap<>(Kind.class);
    private final BiPredicate<P, C> room;

    /** {@code room}: whether that crop can grow there at all. A melon needs a free side; one without is no work. */
    PlotWork(BiPredicate<P, C> room) {
        this.room = room;
        for (Kind kind : Kind.values()) plots.put(kind, new LinkedHashMap<>());
    }

    void add(Kind kind, P plot, @Nullable C crop) {
        plots.get(kind).put(plot, crop);
        need.clear();
    }

    /** The crop meant for this plot; null when any may go there, or when it is not on the list. */
    @Nullable
    C crop(P plot) {
        for (Map<P, C> some : plots.values()) if (some.containsKey(plot)) return some.get(plot);
        return null;
    }

    boolean has(Kind kind, P plot) {
        Map<P, C> some = plots.get(kind);
        return some.containsKey(plot) && room.test(plot, some.get(plot));
    }

    /**
     * Shows {@code next} the plots whose crop is {@code wanted}, in the order they were added, until it says false. Every
     * crop is asked about once.
     */
    void visit(Kind kind, Predicate<C> wanted, Predicate<P> next) {
        Map<C, Boolean> answers = new HashMap<>();
        for (Map.Entry<P, C> entry : plots.get(kind).entrySet()) {
            C crop = entry.getValue();
            Boolean answer = answers.get(crop);
            if (answer == null) answers.put(crop, answer = wanted.test(crop));
            if (answer && room.test(entry.getKey(), crop) && !next.test(entry.getKey())) return;
        }
    }

    /** How many plots there are with a {@code wanted} crop that pass {@code free}, counting no further than {@code limit}. */
    int count(Kind kind, Predicate<C> wanted, Predicate<P> free, int limit) {
        int[] count = {0};
        if (limit > 0) visit(kind, wanted, plot -> !free.test(plot) || ++count[0] < limit);
        return count[0];
    }

    /** How many plots wait for each crop, under null those for any. */
    Map<C, Integer> need(Kind kind) {
        return need.computeIfAbsent(kind, some -> {
            Map<C, Integer> counts = new LinkedHashMap<>();
            plots.get(some).forEach((plot, crop) -> {
                if (room.test(plot, crop)) counts.merge(crop, 1, Integer::sum);
            });
            return counts;
        });
    }

    Set<C> crops(Kind kind) {
        return need(kind).keySet();
    }
}
