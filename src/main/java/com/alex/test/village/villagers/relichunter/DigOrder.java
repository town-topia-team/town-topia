package com.alex.test.village.villagers.relichunter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which block a Relic Hunter digs next in its zone. Minecraft-free.
 *
 * <ul>
 *   <li>Highest layer first, the whole layer before the next. So nothing in the
 *       pit ever rests on dug air, and sand or gravel can never fall on anyone.</li>
 *   <li>The block under the Relic Hunter's feet last in its layer.</li>
 *   <li>Only the top block of a column, and only what its tools dig
 *       ({@link DigGrid#soil}: earth with a brush, stone with a pickaxe): a column
 *       whose top is anything else is finished.</li>
 *   <li>Never deeper than {@code digLimitY}. The ladder column is dug like the rest: a new rung
 *       goes into each cell it opens, on the rim wall beside it.</li>
 *   <li>Never a block with open air or water or lava under it, or beside it
 *       outside the pit: that would open the pit into a cave or let water in. A cave
 *       under a block of the pit still standing counts as well, and so does gravel or
 *       sand hanging over one: it drops the moment the block beside it is gone.</li>
 *   <li>Never below the way out ({@link Ladder}): the ladder column only as deep as
 *       a rung can hang (solid wall all the way up), every other column no more than
 *       one block below the ladder column's floor. A wall with a gap, or stone under
 *       the ladder, stops the pit there instead of leaving the Relic Hunter at the
 *       bottom with no way up.</li>
 *   <li>Never a block that cuts somebody off (2026-12-21): there must be a spot to dig it
 *       from that can be walked to from the ladder or the rim in steps of one block, and
 *       that spot, and everybody in the pit, must still have a way out afterwards.
 *       Columns that have to stop (a cave under them) would else wall off a corner
 *       of a deep pit with the Relic Hunter in it. A ledge high above the floor goes
 *       down in steps, by the same rule.</li>
 * </ul>
 */
public final class DigOrder {

    private DigOrder() {}

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /**
     * The way out of the pit.
     *
     * @param column the ladder column ({@link Columns#key})
     * @param reachY lowest y a rung can hang at: the wall behind is solid from
     *               the rim ground down to here
     * @param rim    rim ground columns that can be walked to from the entrance
     */
    public record Ladder(long column, int reachY, Set<Long> rim) {
        public Ladder(long column, int reachY) {
            this(column, reachY, Set.of());
        }
    }

    /** As below, with no ladder rule (tests of the other rules). */
    public static Optional<int[]> next(DigGrid grid, Set<Long> pit, Set<Long> zone,
                                       int rimY, int digLimitY, int standX, int standZ) {
        return next(grid, pit, zone, rimY, digLimitY, standX, standZ, null, Set.of());
    }

    /** As below, with nobody else in the pit to think of. */
    public static Optional<int[]> next(DigGrid grid, Set<Long> pit, Set<Long> zone,
                                       int rimY, int digLimitY, int standX, int standZ, Ladder ladder) {
        return next(grid, pit, zone, rimY, digLimitY, standX, standZ, ladder, Set.of());
    }

    /**
     * @param pit       every pit column of the site (for "outside the pit")
     * @param zone      the columns this Relic Hunter may dig
     * @param rimY      feet height at the gate
     * @param digLimitY lowest y that may be dug
     * @param ladder    the way out, or null for none to keep
     * @param people    pit columns somebody stands in: never cut off from the way out
     * @return {x, y, z} of the next block, or empty when the zone is dug out
     */
    public static Optional<int[]> next(DigGrid grid, Set<Long> pit, Set<Long> zone,
                                       int rimY, int digLimitY, int standX, int standZ, Ladder ladder,
                                       Set<Long> people) {
        Pit view = new Pit(grid, pit, rimY, digLimitY, ladder);
        List<int[]> blocks = new ArrayList<>();
        Set<Long> way = null;
        for (long cell : zone) {
            int x = Columns.x(cell), z = Columns.z(cell);
            int top = view.top(cell);
            if (top < digLimitY || !grid.soil(x, top, z)) continue;
            if (ladder != null) {
                // The ladder column: a rung must hang in the cell it opens.
                if (cell == ladder.column() ? top < ladder.reachY() : top < view.ladderTop) continue;
            }
            blocks.add(new int[] {x, top, z});
        }
        blocks.sort(Comparator.<int[]>comparingInt(b -> -b[1])
                .thenComparing(b -> b[0] == standX && b[2] == standZ)
                .thenComparingLong(b -> distance(b, standX, standZ))
                .thenComparingLong(b -> Columns.key(b[0], b[2])));
        for (int[] b : blocks) {
            if (!safe(view, b[0], b[1], b[2])) continue;
            if (ladder != null) {
                if (way == null) way = view.wayOut(Long.MIN_VALUE);
                if (!keepsWayOut(view, way, b, people)) continue;
            }
            return Optional.of(b);
        }
        return Optional.empty();
    }

    /**
     * Where to stand to dig {@code block}: a pit column beside it, on its own layer or as far
     * below as {@link DigGrid#standBelow} allows, that has a way out now and once the block is gone;
     * at most one below before deeper ones, then the nearest to {@code from}. Else on the block itself.
     * The feet cell, {x, y, z}.
     */
    public static int[] stand(DigGrid grid, Set<Long> pit, int rimY, int digLimitY, Ladder ladder,
                              int[] block, int fromX, int fromY, int fromZ) {
        Pit view = new Pit(grid, pit, rimY, digLimitY, ladder);
        Set<Long> way = ladder == null ? null : view.wayOut(Long.MIN_VALUE);
        Set<Long> after = way == null ? null : view.after(Columns.key(block[0], block[2]), block[1], way);
        int[] best = null;
        long bestDistance = Long.MAX_VALUE;
        for (int[] side : SIDES) {
            int x = block[0] + side[0], z = block[2] + side[1];
            long cell = Columns.key(x, z);
            if (!pit.contains(cell) || way != null && !(way.contains(cell) && after.contains(cell))) continue;
            int top = view.top(cell);
            if (!standsBeside(view, top, block) || !grid.open(x, top + 1, z) || !grid.open(x, top + 2, z)) continue;
            long dx = x - fromX, dy = top + 1 - fromY, dz = z - fromZ;
            long distance = dx * dx + dy * dy + dz * dz + (top < block[1] - 1 ? 1_000_000L : 0L);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = new int[] {x, top + 1, z};
            }
        }
        return best != null ? best : new int[] {block[0], block[1] + 1, block[2]};
    }

    private static long distance(int[] block, int standX, int standZ) {
        long dx = block[0] - standX, dz = block[2] - standZ;
        return dx * dx + dz * dz;
    }

    /** The first block that is not open, going down from {@code fromY}; MIN_VALUE if none down to the limit. */
    public static int topBlock(DigGrid grid, int x, int z, int fromY, int lowestY) {
        for (int y = fromY; y >= lowestY; y--) {
            if (!grid.open(x, y, z)) return y;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean safe(Pit view, int x, int y, int z) {
        DigGrid grid = view.grid;
        if (grid.open(x, y - 1, z) || grid.hazard(x, y - 1, z) || hangs(grid, x, y - 1, z)) return false;
        for (int[] side : SIDES) {
            int nx = x + side[0], nz = z + side[1];
            if (grid.hazard(nx, y, nz) || hangs(grid, nx, y, nz)) return false;
            if (!grid.open(nx, y, nz)) continue;
            long cell = Columns.key(nx, nz);
            if (!view.pit.contains(cell)) return false;
            // Open under a block of the pit that still stands: a cave, not the pit.
            int top = view.top(cell);
            if (top > y && grid.ground(nx, top, nz)) return false;
        }
        return true;
    }

    /** Loose ground (the block itself and all under it, down to the first that is not) over a hole or a liquid. */
    private static boolean hangs(DigGrid grid, int x, int y, int z) {
        if (!grid.falls(x, y, z)) return false;
        int under = y - 1;
        while (grid.falls(x, under, z)) under--;
        return grid.open(x, under, z) || grid.hazard(x, under, z);
    }

    /** A floor from which this block's side can be reached. */
    private static boolean standsBeside(Pit view, int floor, int[] block) {
        return floor != Integer.MIN_VALUE && floor <= block[1]
                && floor >= block[1] - view.grid.standBelow(block[0], block[1], block[2]);
    }

    /**
     * Whether the block can be dug from a spot with a way out ({@code way}) that keeps it, without cutting
     * off anyone in the pit.
     */
    private static boolean keepsWayOut(Pit view, Set<Long> way, int[] block, Set<Long> people) {
        long cell = Columns.key(block[0], block[2]);
        Set<Long> after = view.after(cell, block[1], way);
        for (long person : people) {
            if (way.contains(person) && !after.contains(person)) return false;
        }
        if (way.contains(cell) && after.contains(cell)) return true;
        for (int[] side : SIDES) {
            long beside = Columns.key(block[0] + side[0], block[2] + side[1]);
            if (view.pit.contains(beside) && way.contains(beside) && after.contains(beside)
                    && standsBeside(view, view.top(beside), block)) return true;
        }
        return false;
    }

    /** The pit as it is now: every column's top block, read once, and who can walk out of it. */
    private static final class Pit {
        final DigGrid grid;
        final Set<Long> pit;
        final Ladder ladder;
        final int ladderTop;
        private final int rimY;
        private final int lowestY;
        /** The ladder reaches the ladder column's floor, so it is a way out. */
        private final boolean rungs;
        private final Map<Long, Integer> tops = new HashMap<>();

        Pit(DigGrid grid, Set<Long> pit, int rimY, int digLimitY, Ladder ladder) {
            this.grid = grid;
            this.pit = pit;
            this.rimY = rimY;
            // The floor of a pit dug to the full limit, whatever depth is set now: a pit dug
            // deeper before the depth was turned down still has its real floor.
            this.lowestY = Math.min(digLimitY, rimY - 1 - RelicHunterBalance.DIG_LIMIT) - 1;
            this.ladder = ladder;
            this.ladderTop = ladder == null ? Integer.MIN_VALUE : top(ladder.column());
            this.rungs = ladder != null && ladderTop != Integer.MIN_VALUE && ladder.reachY() <= ladderTop + 1;
        }

        /** The column's top block; MIN_VALUE for a hole deeper than any pit (nothing there is a floor). */
        int top(long cell) {
            Integer known = tops.get(cell);
            if (known != null) return known;
            int top = topBlock(grid, Columns.x(cell), Columns.z(cell), rimY - 1, lowestY);
            tops.put(cell, top);
            return top;
        }

        /** Height of the floor in a column, one lower in {@code dug}. */
        private int floor(long cell, long dug) {
            return cell == dug ? top(cell) - 1 : top(cell);
        }

        private boolean walkable(long cell) {
            int top = top(cell);
            return top != Integer.MIN_VALUE && grid.floor(Columns.x(cell), top, Columns.z(cell));
        }

        /**
         * The columns with a way out once the block {@code cell}'s top is gone. Digging takes a step away
         * only from floors one higher; without one beside it nothing can be cut off.
         */
        Set<Long> after(long cell, int top, Set<Long> way) {
            return isStepDown(cell, top, way) ? wayOut(cell) : way;
        }

        /** Whether a floor with a way out lies one higher beside the block. */
        private boolean isStepDown(long cell, int top, Set<Long> way) {
            if (top == rimY - 2 && besideRim(cell)) return true;
            for (int[] side : SIDES) {
                long next = Columns.key(Columns.x(cell) + side[0], Columns.z(cell) + side[1]);
                if (pit.contains(next) && way.contains(next) && top(next) == top + 1) return true;
            }
            return false;
        }

        private boolean besideRim(long cell) {
            for (int[] side : SIDES) {
                if (ladder.rim().contains(Columns.key(Columns.x(cell) + side[0], Columns.z(cell) + side[1]))) return true;
            }
            return false;
        }

        /**
         * Every pit column a villager can walk out of: up the ladder, or to the rim, in steps of one
         * block. Off the ladder it can step at any height the rungs pass.
         *
         * @param dug a column counted as one block lower than it is, or Long.MIN_VALUE for none
         */
        Set<Long> wayOut(long dug) {
            Set<Long> reached = new HashSet<>();
            ArrayDeque<Long> queue = new ArrayDeque<>();
            if (rungs) {
                reached.add(ladder.column());
                queue.add(ladder.column());
            }
            for (long cell : ladder.rim()) spread(cell, rimY - 1, false, dug, reached, queue);
            while (!queue.isEmpty()) {
                long cell = queue.poll();
                spread(cell, floor(cell, dug), rungs && cell == ladder.column(), dug, reached, queue);
            }
            return reached;
        }

        private void spread(long from, int height, boolean offLadder, long dug, Set<Long> reached,
                            ArrayDeque<Long> queue) {
            for (int[] side : SIDES) {
                long next = Columns.key(Columns.x(from) + side[0], Columns.z(from) + side[1]);
                if (!pit.contains(next) || reached.contains(next) || !walkable(next)) continue;
                int there = floor(next, dug);
                if (there < height - 1 || there > height + 1 && !offLadder) continue;
                reached.add(next);
                queue.add(next);
            }
        }
    }
}
