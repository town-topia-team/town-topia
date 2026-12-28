package com.alex.test.village.villagers.farmer;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The crops one farmer could sow during one request for work. An empty plot counts as waiting only when a seed for it
 * can be had: a gap in a potato field, in a village without a potato, used to count as well, and no field in the
 * village was ever extended again. Each crop is asked about once, since the answer may look into the storages.
 */
final class SowableCrops<C> {
    private final Collection<C> forBlankPlots;
    private final Predicate<C> canBeSown;
    private final Map<C, Boolean> answers = new HashMap<>();

    /** {@code forBlankPlots}: every crop that may go on a plot without one of its own. */
    SowableCrops(Collection<C> forBlankPlots, Predicate<C> canBeSown) {
        this.forBlankPlots = forBlankPlots;
        this.canBeSown = canBeSown;
    }

    /** {@code crop}: the plot's own crop, or null for a plot without one (any seed will do). */
    boolean plotWaits(C crop) {
        if (crop != null) return sowable(crop);
        for (C any : forBlankPlots) if (sowable(any)) return true;
        return false;
    }

    private boolean sowable(C crop) {
        return answers.computeIfAbsent(crop, canBeSown::test);
    }
}
