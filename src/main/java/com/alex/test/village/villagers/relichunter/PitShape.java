package com.alex.test.village.villagers.relichunter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Measures a Dig Site from the ground height of every column inside its ring.
 * Minecraft-free: the scanner hands over plain numbers.
 *
 * <p>{@code rimY} is the feet height at the gate (the air above the rim's
 * ground). A column whose top block sits at {@code rimY - 1} is rim ground,
 * depth 0; anything lower is pit.
 */
public final class PitShape {

    private PitShape() {}

    /** What is wrong with a pit, or NONE. Checked in this order. */
    public enum Problem { NONE, TOO_BIG, TOO_SMALL, TOO_SHALLOW }

    /**
     * @param pitTiles    columns at least one block below the rim
     * @param deepest     the deepest column's depth below the rim
     * @param insideTiles every column inside the ring
     */
    public record Result(int pitTiles, int deepest, int insideTiles) {
        public Problem problem() {
            if (insideTiles > RelicHunterBalance.MAX_INSIDE_TILES) return Problem.TOO_BIG;
            if (pitTiles < RelicHunterBalance.MIN_PIT_TILES) return Problem.TOO_SMALL;
            if (deepest < RelicHunterBalance.MIN_DEPTH) return Problem.TOO_SHALLOW;
            return Problem.NONE;
        }

        public int hunterSlots() {
            return RelicHunterBalance.hunterSlots(pitTiles);
        }
    }

    /**
     * @param groundY top solid block's y for each column inside the ring,
     *                keyed by {@link Columns#key}
     */
    public static Result measure(Map<Long, Integer> groundY, int rimY) {
        int pit = 0;
        int deepest = 0;
        for (int y : groundY.values()) {
            int depth = RelicHunterBalance.depth(y, rimY);
            if (depth >= 1) pit++;
            deepest = Math.max(deepest, depth);
        }
        return new Result(pit, deepest, groundY.size());
    }

    /**
     * Like {@link #measure(Map, int)} over the columns of {@code pit} only, with
     * {@code insideTiles} counted by the caller (other holes in the ring still
     * count towards the ring's size).
     */
    public static Result measure(Map<Long, Integer> groundY, Set<Long> pit, int rimY, int insideTiles) {
        int count = 0;
        int deepest = 0;
        for (long cell : pit) {
            Integer y = groundY.get(cell);
            if (y == null) continue;
            int depth = RelicHunterBalance.depth(y, rimY);
            if (depth >= 1) count++;
            deepest = Math.max(deepest, depth);
        }
        return new Result(count, deepest, insideTiles);
    }

    /**
     * The one hole a Dig Site works: a ring can hold more than one hole, and only
     * the hole its ladder goes into is its pit (2026-12-19: a hunter went down a
     * second hole with no ladder and could not climb out).
     *
     * <p>Holes are groups of below-rim columns touching side by side. The kept one
     * is the hole holding {@code keep} (the saved ladder column); else the largest
     * hole touching rim ground, ties to the one nearest {@code entry}; else the
     * largest hole.
     *
     * @param holes every below-rim column inside the ring
     * @param rim   every rim-ground column inside the ring
     * @param keep  the saved ladder column, or null for a new site
     */
    public static Set<Long> keptHole(Set<Long> holes, Set<Long> rim, Long keep, long entry) {
        List<Set<Long>> groups = groups(holes);
        if (keep != null) {
            for (Set<Long> group : groups) if (group.contains(keep)) return group;
        }
        Set<Long> best = null;
        boolean bestTouches = false;
        long bestDistance = Long.MAX_VALUE;
        for (Set<Long> group : groups) {
            boolean touches = false;
            long distance = Long.MAX_VALUE;
            for (long cell : group) {
                if (!touchesRim(cell, rim)) continue;
                touches = true;
                long dx = Columns.x(cell) - Columns.x(entry), dz = Columns.z(cell) - Columns.z(entry);
                distance = Math.min(distance, dx * dx + dz * dz);
            }
            boolean better;
            if (best == null) better = true;
            else if (touches != bestTouches) better = touches;
            else if (group.size() != best.size()) better = group.size() > best.size();
            else better = distance < bestDistance;
            if (better) {
                best = group;
                bestTouches = touches;
                bestDistance = distance;
            }
        }
        return best == null ? Set.of() : best;
    }

    /** Below-rim columns split into holes that touch side by side, in the order first met. */
    static List<Set<Long>> groups(Set<Long> holes) {
        List<Set<Long>> groups = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (long start : holes) {
            if (!seen.add(start)) continue;
            Set<Long> group = new java.util.LinkedHashSet<>();
            ArrayDeque<Long> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                long cell = queue.poll();
                group.add(cell);
                int x = Columns.x(cell), z = Columns.z(cell);
                for (long next : new long[] {Columns.key(x + 1, z), Columns.key(x - 1, z),
                        Columns.key(x, z + 1), Columns.key(x, z - 1)}) {
                    if (holes.contains(next) && seen.add(next)) queue.add(next);
                }
            }
            groups.add(group);
        }
        return groups;
    }

    private static boolean touchesRim(long cell, Set<Long> rim) {
        int x = Columns.x(cell), z = Columns.z(cell);
        return rim.contains(Columns.key(x + 1, z)) || rim.contains(Columns.key(x - 1, z))
                || rim.contains(Columns.key(x, z + 1)) || rim.contains(Columns.key(x, z - 1));
    }
}
