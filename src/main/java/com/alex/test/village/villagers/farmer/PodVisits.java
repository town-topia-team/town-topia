package com.alex.test.village.villagers.farmer;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongFunction;

/**
 * Cocoa pods a player pulled off by hand, and what it means, judged when they have not pulled one near there for
 * {@link PlayerVisits#QUIET_TICKS}: mostly ripe ones are a harvest and new pods go on those spots, mostly young ones mean
 * "no cocoa here". Until then no farmer puts one back, and the log still counts as a cocoa log.
 *
 * <p>Pods hang above and round each other, so here a visit is everything within {@link #REACH} blocks, not a bed of
 * touching plots as in {@link PlayerVisits}. Game-independent, for plain JUnit tests.
 */
final class PodVisits {
    /** Pods this near each other belong to one visit. */
    static final int REACH = 8;

    enum Now { POD, EMPTY, UNKNOWN }

    private static final class Visit {
        /** Whether each pod was ripe when it was pulled off first. */
        final Map<Long, Boolean> pulled = new LinkedHashMap<>();
        long lastTouch;

        boolean reaches(long spot) {
            for (long other : pulled.keySet()) {
                if (Math.abs(FarmSoilMemory.x(other) - FarmSoilMemory.x(spot)) <= REACH
                        && Math.abs(FarmSoilMemory.y(other) - FarmSoilMemory.y(spot)) <= REACH
                        && Math.abs(FarmSoilMemory.z(other) - FarmSoilMemory.z(spot)) <= REACH) return true;
            }
            return false;
        }
    }

    private final List<Visit> visits = new ArrayList<>();

    void pulled(long spot, boolean ripe, long now) {
        Visit visit = null;
        for (Visit under : visits) if (under.reaches(spot)) visit = under;
        if (visit == null) visits.add(visit = new Visit());
        visit.pulled.putIfAbsent(spot, ripe);
        visit.lastTouch = now;
    }

    /** Whether this spot waits for its verdict: nothing is planted there until then. */
    boolean holds(long spot) {
        for (Visit visit : visits) if (visit.pulled.containsKey(spot)) return true;
        return false;
    }

    /** Every spot that waits. A copy. */
    Set<Long> held() {
        Set<Long> spots = new LinkedHashSet<>();
        for (Visit visit : visits) spots.addAll(visit.pulled.keySet());
        return spots;
    }

    /**
     * @param atOnce the game ends: judge everything that can be seen, drop the rest
     * @return the spots where the player wants no pod any more
     */
    Set<Long> judge(LongFunction<Now> world, long now, boolean atOnce) {
        if (visits.isEmpty()) return Set.of();
        Set<Long> unwanted = new LinkedHashSet<>();
        for (Iterator<Visit> all = visits.iterator(); all.hasNext(); ) {
            Visit visit = all.next();
            if (!atOnce && now - visit.lastTouch < PlayerVisits.QUIET_TICKS) continue;
            boolean seen = visit.pulled.keySet().stream().noneMatch(spot -> world.apply(spot) == Now.UNKNOWN);
            if (!seen && !atOnce) continue;
            all.remove();
            long ripe = visit.pulled.values().stream().filter(Boolean::booleanValue).count();
            if (!seen || 2 * ripe >= visit.pulled.size()) continue;
            for (long spot : visit.pulled.keySet()) if (world.apply(spot) == Now.EMPTY) unwanted.add(spot);
        }
        return unwanted;
    }

    boolean isEmpty() {
        return visits.isEmpty();
    }

    void clear() {
        visits.clear();
    }
}
