package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DigOrderTest {

    private static final int RIM = FakeGrid.RIM_Y;
    private static final int LIMIT = RIM - 1 - RelicHunterBalance.DIG_LIMIT;

    private final Set<Long> pit = new HashSet<>();

    private Optional<int[]> next(FakeGrid grid, Set<Long> zone, int standX, int standZ, int limit) {
        return DigOrder.next(grid, pit, zone, RIM, limit, standX, standZ);
    }

    @Test
    void digTopLayerFirst() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.clear(3, 60, 3); // (3,3) is already a layer down
        int[] block = next(grid, pit, 1, 1, LIMIT).orElseThrow();
        assertEquals(60, block[1]);
        assertTrue(!(block[0] == 3 && block[2] == 3));
    }

    @Test
    void digStandLast() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        Set<Long> zone = Set.of(Columns.key(1, 1), Columns.key(1, 2));
        assertArrayEquals(new int[] {1, 60, 2}, next(grid, zone, 1, 1, LIMIT).orElseThrow());
        grid.clear(1, 60, 2);
        assertArrayEquals(new int[] {1, 60, 1}, next(grid, zone, 1, 1, LIMIT).orElseThrow());
    }

    @Test
    void digsLadderColumnToo() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        assertTrue(next(grid, Set.of(Columns.key(0, 0)), 2, 2, LIMIT).isPresent());
    }

    @Test
    void digStopsAtCaveBelow() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.clear(2, 59, 2);
        assertTrue(next(grid, Set.of(Columns.key(2, 2)), 1, 1, LIMIT).isEmpty());
    }

    @Test
    void digStopsOverGravelHangingInACave() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.gravel(2, 59, 2).gravel(2, 58, 2);
        // On solid ground it stays where it is.
        assertTrue(next(grid, Set.of(Columns.key(2, 2)), 1, 1, LIMIT).isPresent());
        grid.clear(2, 57, 2);
        assertTrue(next(grid, Set.of(Columns.key(2, 2)), 1, 1, LIMIT).isEmpty());
        grid.water(2, 57, 2);
        assertTrue(next(grid, Set.of(Columns.key(2, 2)), 1, 1, LIMIT).isEmpty());
    }

    @Test
    void digStopsBesideHangingGravel() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.gravel(5, 60, 2); // in the wall beside column (4,2)
        assertTrue(next(grid, Set.of(Columns.key(4, 2)), 1, 1, LIMIT).isPresent());
        grid.clear(5, 59, 2);
        assertTrue(next(grid, Set.of(Columns.key(4, 2)), 1, 1, LIMIT).isEmpty());
    }

    @Test
    void aWholeGravelPitIsDug() {
        FakeGrid grid = FakeGrid.squarePit(3, pit);
        for (long cell : pit) for (int y = 50; y <= 60; y++) grid.gravel(Columns.x(cell), y, Columns.z(cell));
        int dug = 0;
        for (Optional<int[]> b; (b = next(grid, pit, 1, 1, 50)).isPresent(); dug++) {
            grid.clear(b.get()[0], b.get()[1], b.get()[2]);
        }
        assertEquals(9 * 11, dug);
    }

    @Test
    void digStopsBesideWater() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.water(3, 60, 2);
        assertTrue(next(grid, Set.of(Columns.key(2, 2)), 1, 1, LIMIT).isEmpty());
    }

    @Test
    void digStopsBesideCaveOutsidePit() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.clear(5, 60, 2); // outside the pit, beside column (4,2)
        assertTrue(next(grid, Set.of(Columns.key(4, 2)), 1, 1, LIMIT).isEmpty());
    }

    @Test
    void digStopsAtStone() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.stone(2, 60, 2);
        assertTrue(next(grid, Set.of(Columns.key(2, 2)), 1, 1, LIMIT).isEmpty());
    }

    @Test
    void digStopsAtLimit() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        assertTrue(next(grid, pit, 1, 1, 61).isEmpty());
    }

    // ---- the way out: never below where the ladder reaches ----------------

    private static final long LADDER = Columns.key(0, 0);

    private Optional<int[]> withLadder(FakeGrid grid, int reachY) {
        return DigOrder.next(grid, pit, pit, RIM, LIMIT, 2, 2, new DigOrder.Ladder(LADDER, reachY));
    }

    @Test
    void ladderWallGapStopsThePit() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        // The wall behind the ladder holds rungs down to 57 only.
        for (int y = 60; y >= 57; y--) grid.clear(0, y, 0);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                if (x == 0 && z == 0) continue;
                for (int y = 60; y >= 56; y--) grid.clear(x, y, z);
            }
        }
        assertTrue(withLadder(grid, 57).isEmpty());
        assertTrue(next(grid, pit, 2, 2, LIMIT).isPresent());
    }

    @Test
    void stoneUnderLadderKeepsTheRestOneBelow() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.stone(0, 60, 0);
        int[] first = withLadder(grid, LIMIT).orElseThrow();
        assertEquals(60, first[1]);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                if (x != 0 || z != 0) grid.clear(x, 60, z);
            }
        }
        assertTrue(withLadder(grid, LIMIT).isEmpty());
    }

    @Test
    void goodLadderDigsTheWholePit() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        int brushed = 0;
        for (Optional<int[]> next = withLadder(grid, LIMIT); next.isPresent(); next = withLadder(grid, LIMIT)) {
            int[] b = next.get();
            grid.clear(b[0], b[1], b[2]);
            brushed++;
            assertTrue(brushed <= 25 * 11);
        }
        assertEquals(25 * 11, brushed);
    }

    // ---- stone and uneven pits (2026-12-21) --------------------------------

    /** The rim north of a square pit of 5, which can be walked to from the entrance. */
    private static final Set<Long> NORTH_RIM = Set.of(Columns.key(0, -1), Columns.key(1, -1),
            Columns.key(2, -1), Columns.key(3, -1), Columns.key(4, -1));

    private Optional<int[]> dig(FakeGrid grid, int reachY, int standX, int standZ, Set<Long> people) {
        return DigOrder.next(grid, pit, pit, RIM, LIMIT, standX, standZ,
                new DigOrder.Ladder(LADDER, reachY, NORTH_RIM), people);
    }

    private int digAll(FakeGrid grid, int reachY) {
        int dug = 0;
        for (Optional<int[]> next = dig(grid, reachY, 2, 2, Set.of()); next.isPresent();
             next = dig(grid, reachY, 2, 2, Set.of())) {
            int[] b = next.get();
            grid.clear(b[0], b[1], b[2]);
            assertTrue(++dug <= 25 * 17, "never ends");
        }
        return dug;
    }

    @Test
    void brushStopsAtStoneAndPickaxeGoesOn() {
        FakeGrid grid = FakeGrid.squarePit(5, pit); // earth 50..60, stone below
        assertEquals(25 * 11, digAll(grid.tools(true, false), LIMIT));
        assertEquals(25 * 3, digAll(grid.tools(true, true), LIMIT)); // 49, 48, 47: depth 16
        assertTrue(dig(grid, LIMIT, 2, 2, Set.of()).isEmpty());
    }

    @Test
    void pickaxeAloneLeavesEarth() {
        FakeGrid grid = FakeGrid.squarePit(5, pit);
        grid.stone(2, 60, 2);
        grid.tools(false, true);
        assertArrayEquals(new int[] {2, 60, 2}, dig(grid, LIMIT, 2, 2, Set.of()).orElseThrow());
        grid.clear(2, 60, 2);
        assertTrue(dig(grid, LIMIT, 2, 2, Set.of()).isEmpty());
    }

    @Test
    void builtBlocksAreLeft() {
        FakeGrid grid = FakeGrid.squarePit(5, pit).tools(true, true);
        grid.built(2, 60, 2);
        assertEquals(24 * 14, digAll(grid, LIMIT));
        assertTrue(!grid.open(2, 60, 2));
    }

    @Test
    void pillarOverACaveIsNotUndermined() {
        FakeGrid grid = FakeGrid.squarePit(5, pit).tools(true, true);
        grid.clear(2, 55, 2); // a cave in the middle of the pit
        digAll(grid, LIMIT);
        // The block right over the cave stays, and nothing opens the cave from the side.
        assertTrue(!grid.open(2, 56, 2));
        for (int[] side : new int[][] {{1, 2}, {3, 2}, {2, 1}, {2, 3}}) assertTrue(!grid.open(side[0], 55, side[1]));
    }

    @Test
    void anUnreachableLedgeIsSkipped() {
        // Every column 11 deep but the far row, still at the rim's height, off the ladder and the rim.
        FakeGrid grid = FakeGrid.squarePit(5, pit).tools(true, true);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 4; z++) for (int y = 51; y <= 60; y++) grid.clear(x, y, z);
        }
        int[] block = dig(grid, LIMIT, 2, 2, Set.of()).orElseThrow();
        assertEquals(50, block[1]);
        assertTrue(block[2] < 4);
    }

    @Test
    void aLedgeAStepUpComesDownFirst() {
        FakeGrid grid = FakeGrid.squarePit(5, pit).tools(true, true);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 4; z++) for (int y = 58; y <= 60; y++) grid.clear(x, y, z);
        }
        // Floor at 57, ledge at 60: a pickaxe reaches three up, a brush two.
        assertEquals(57, dig(grid, LIMIT, 2, 2, Set.of()).orElseThrow()[1]);
        for (int x = 0; x < 5; x++) for (int y = 58; y <= 60; y++) grid.stone(x, y, 4);
        int[] stone = dig(grid, LIMIT, 2, 2, Set.of()).orElseThrow();
        assertArrayEquals(new int[] {stone[0], 60, 4}, stone);
    }

    @Test
    void nobodyIsCutOff() {
        // A stair along the first row from the ladder (59) to the corner: 59, 59, 58, 57; the rest is a deep floor.
        FakeGrid grid = FakeGrid.squarePit(5, pit).tools(true, true);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                int floor = z != 0 ? 50 : x == 4 ? 57 : x == 3 ? 58 : 59;
                for (int y = floor + 1; y <= 60; y++) grid.clear(x, y, z);
            }
        }
        DigOrder.Ladder ladder = new DigOrder.Ladder(LADDER, LIMIT, Set.of());
        Set<Long> step = Set.of(Columns.key(3, 0)), corner = Set.of(Columns.key(4, 0));
        assertTrue(DigOrder.next(grid, pit, step, RIM, LIMIT, 4, 0, ladder, corner).isEmpty());
        assertTrue(DigOrder.next(grid, pit, corner, RIM, LIMIT, 4, 0, ladder, corner).isEmpty());
        // The stair comes down from its top end, and the corner keeps its way out all along.
        for (int x : new int[] {0, 1, 2}) grid.clear(x, 59, 0);
        assertTrue(DigOrder.next(grid, pit, step, RIM, LIMIT, 4, 0, ladder, corner).isPresent());
    }

    /** Random uneven pits, two diggers walking about: nobody ever loses the way out, and it always ends. */
    @Test
    void randomPitsNeverTrapTheDigger() {
        for (int seed = 0; seed < 60; seed++) {
            java.util.Random random = new java.util.Random(seed);
            pit.clear();
            int size = 3 + random.nextInt(4);
            FakeGrid grid = FakeGrid.squarePit(size, pit).tools(true, random.nextInt(4) != 0);
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    int floor = 60 - random.nextInt(random.nextBoolean() ? 3 : 10);
                    for (int y = floor + 1; y <= 60; y++) grid.clear(x, y, z);
                }
            }
            for (int i = random.nextInt(8); i > 0; i--) {
                int x = random.nextInt(size + 2) - 1, y = 47 + random.nextInt(13), z = random.nextInt(size + 2) - 1;
                switch (random.nextInt(4)) {
                    case 0 -> { if (!grid.open(x, y, z)) grid.water(x, y, z); }
                    case 1 -> { if (!grid.open(x, y, z)) grid.stone(x, y, z); }
                    case 2 -> { if (!grid.open(x, y, z)) grid.built(x, y, z); }
                    default -> grid.clear(x, y, z);
                }
            }
            Set<Long> rim = new HashSet<>();
            if (random.nextBoolean()) for (int x = 0; x < size; x++) rim.add(Columns.key(x, -1));
            DigOrder.Ladder ladder = new DigOrder.Ladder(LADDER, 47 + random.nextInt(8), rim);
            long[] digger = {LADDER, LADDER};
            boolean[] inPit = new boolean[2];
            int dug = 0;
            for (int idle = 0; idle < 2; ) {
                int who = random.nextInt(2);
                Set<Long> people = new HashSet<>();
                for (int i = 0; i < 2; i++) if (inPit[i]) people.add(digger[i]);
                Optional<int[]> next = DigOrder.next(grid, pit, pit, RIM, LIMIT, Columns.x(digger[who]),
                        Columns.z(digger[who]), ladder, people);
                if (next.isEmpty()) break;
                int[] b = next.get();
                int[] stand = DigOrder.stand(grid, pit, RIM, LIMIT, ladder, b, Columns.x(digger[who]), 60, Columns.z(digger[who]));
                long at = Columns.key(stand[0], stand[2]);
                Set<Long> before = walkable(grid, ladder, size);
                assertTrue(before.contains(at), "seed " + seed + ": it cannot walk to its spot");
                assertTrue(stand[1] - 1 <= b[1] && stand[1] - 1 >= b[1] - grid.standBelow(b[0], b[1], b[2]), "seed " + seed + ": out of reach");
                digger[who] = at;
                inPit[who] = true;
                // The other may be in the way of this one now: the same check again, as before the block goes.
                people.clear();
                for (int i = 0; i < 2; i++) if (inPit[i]) people.add(digger[i]);
                Optional<int[]> still = DigOrder.next(grid, pit, Set.of(Columns.key(b[0], b[2])), RIM, LIMIT,
                        stand[0], stand[2], ladder, people);
                if (still.isEmpty()) {
                    idle++;
                    continue;
                }
                assertTrue(grid.soil(b[0], b[1], b[2]) && !grid.open(b[0], b[1] - 1, b[2]));
                grid.clear(b[0], b[1], b[2]);
                assertTrue(++dug <= size * size * 17);
                Set<Long> after = walkable(grid, ladder, size);
                for (int i = 0; i < 2; i++) {
                    if (inPit[i]) assertTrue(after.contains(digger[i]), "seed " + seed + ": cut off after " + dug);
                }
            }
        }
    }

    /** Pit columns that can be walked to and from, worked out apart from DigOrder: cell by cell, up ladders and steps of one. */
    private Set<Long> walkable(FakeGrid grid, DigOrder.Ladder ladder, int size) {
        java.util.Map<Long, Integer> floors = new java.util.HashMap<>();
        for (long cell : pit) {
            int y = RIM - 1;
            while (y > 40 && grid.open(Columns.x(cell), y, Columns.z(cell))) y--;
            if (grid.floor(Columns.x(cell), y, Columns.z(cell))) floors.put(cell, y);
        }
        for (long cell : ladder.rim()) floors.put(cell, RIM - 1);
        boolean ladderWorks = floors.containsKey(ladder.column()) && ladder.reachY() <= floors.get(ladder.column()) + 1;
        Set<Long> reached = new HashSet<>(ladder.rim());
        if (ladderWorks) reached.add(ladder.column());
        for (boolean more = true; more; ) {
            more = false;
            for (long cell : Set.copyOf(reached)) {
                for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    long next = Columns.key(Columns.x(cell) + side[0], Columns.z(cell) + side[1]);
                    if (!floors.containsKey(next) || reached.contains(next)) continue;
                    int from = floors.get(cell), to = floors.get(next);
                    boolean onLadder = ladderWorks && cell == ladder.column() && to >= from - 1;
                    if (Math.abs(to - from) <= 1 || onLadder) more |= reached.add(next);
                }
            }
        }
        return reached;
    }
}
