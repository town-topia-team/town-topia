package com.alex.test.village.raid;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Fame from raid trophies hanging in the Town Hall: a bonus of its own on top of the village's fame. It never fades
 * and is counted again from what hangs now, so taking a trophy down and hanging it again gains nothing.
 *
 * <p>No Minecraft types: unit-tested on a plain JVM.
 */
final class TrophyFame {

    /** Fame each kind of trophy hanging adds, however many of that kind hang. */
    static final int PER_KIND = 2;
    /** The most all trophies together add. */
    static final int MAX = 10;

    /** What changed at a look at the wall: kinds newly hanging, and kinds no longer hanging. */
    record Change(Set<RaidFaction> added, Set<RaidFaction> removed) {
        boolean none() {
            return added.isEmpty() && removed.isEmpty();
        }
    }

    private final Set<RaidFaction> hanging = EnumSet.noneOf(RaidFaction.class);

    /** The bonus for this many kinds hanging. */
    static int bonusFor(int kinds) {
        return Math.min(MAX, Math.max(0, kinds) * PER_KIND);
    }

    /** The bonus now. */
    int bonus() {
        return bonusFor(hanging.size());
    }

    /** The kinds counted as hanging (for saving). */
    Set<RaidFaction> hanging() {
        return Collections.unmodifiableSet(hanging);
    }

    /** The trophies hanging now (one entry per frame is fine: a kind counts once). */
    Change update(Collection<RaidFaction> now) {
        Set<RaidFaction> current = now.isEmpty() ? EnumSet.noneOf(RaidFaction.class) : EnumSet.copyOf(now);
        Set<RaidFaction> added = EnumSet.copyOf(current);
        added.removeAll(hanging);
        Set<RaidFaction> removed = EnumSet.copyOf(hanging);
        removed.removeAll(current);
        hanging.clear();
        hanging.addAll(current);
        return new Change(added, removed);
    }

    /** Loaded from a save. */
    void set(Collection<RaidFaction> kinds) {
        hanging.clear();
        hanging.addAll(kinds);
    }
}
