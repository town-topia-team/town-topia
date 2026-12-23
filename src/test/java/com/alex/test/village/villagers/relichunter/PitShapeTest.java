package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PitShapeTest {

    private static final int RIM = 64;

    /** {@code pit} columns at {@code depth}, then {@code rim} columns of rim ground. */
    private static Map<Long, Integer> ground(int pit, int depth, int rim) {
        Map<Long, Integer> map = new HashMap<>();
        for (int i = 0; i < pit; i++) map.put(Columns.key(i, 0), RIM - 1 - depth);
        for (int i = 0; i < rim; i++) map.put(Columns.key(i, 1), RIM - 1);
        return map;
    }

    @Test
    void pitTooSmall() {
        assertEquals(PitShape.Problem.TOO_SMALL, PitShape.measure(ground(19, 3, 10), RIM).problem());
    }

    @Test
    void pitTooShallow() {
        assertEquals(PitShape.Problem.TOO_SHALLOW, PitShape.measure(ground(20, 2, 10), RIM).problem());
    }

    @Test
    void pitTooBig() {
        assertEquals(PitShape.Problem.TOO_BIG, PitShape.measure(ground(20, 3, 493), RIM).problem());
    }

    @Test
    void pitOk() {
        PitShape.Result result = PitShape.measure(ground(20, 3, 10), RIM);
        assertEquals(PitShape.Problem.NONE, result.problem());
        assertEquals(20, result.pitTiles());
        assertEquals(3, result.deepest());
        assertEquals(30, result.insideTiles());
        assertEquals(1, result.hunterSlots());
    }

    /** Columns x0..x1, z0..z1. */
    private static Set<Long> block(int x0, int x1, int z0, int z1) {
        Set<Long> cells = new HashSet<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) cells.add(Columns.key(x, z));
        return cells;
    }

    // Ring: rim strip along z = 0 from x = 0 to 20; a big hole (x 0-4) and a small one (x 10-11) below it.
    private static final Set<Long> RIM_ROW = block(0, 20, 0, 0);

    @Test
    void secondHoleIsNotThePit() {
        Set<Long> big = block(0, 4, 1, 5);
        Set<Long> small = block(10, 11, 1, 2);
        Set<Long> holes = new HashSet<>(big);
        holes.addAll(small);
        assertEquals(big, PitShape.keptHole(holes, RIM_ROW, null, Columns.key(11, 0)));
    }

    @Test
    void savedLadderKeepsItsHole() {
        Set<Long> big = block(0, 4, 1, 5);
        Set<Long> small = block(10, 11, 1, 2);
        Set<Long> holes = new HashSet<>(big);
        holes.addAll(small);
        assertEquals(small, PitShape.keptHole(holes, RIM_ROW, Columns.key(10, 1), Columns.key(0, 0)));
    }

    @Test
    void holeAwayFromTheRimLosesToOneBesideIt() {
        Set<Long> beside = block(0, 2, 1, 2);
        Set<Long> away = block(10, 15, 5, 9);
        Set<Long> holes = new HashSet<>(beside);
        holes.addAll(away);
        assertEquals(beside, PitShape.keptHole(holes, RIM_ROW, null, Columns.key(0, 0)));
    }

    @Test
    void holesJoinedSideBySideAreOne() {
        Set<Long> holes = block(0, 4, 1, 1);
        holes.addAll(block(4, 4, 2, 6));
        assertEquals(holes, PitShape.keptHole(holes, RIM_ROW, null, Columns.key(0, 0)));
        assertTrue(PitShape.keptHole(Set.of(), RIM_ROW, null, 0L).isEmpty());
    }

    @Test
    void otherHolesStillCountTowardsTheRingSize() {
        Map<Long, Integer> ground = new HashMap<>();
        Set<Long> pit = block(0, 4, 1, 4);
        for (long c : pit) ground.put(c, RIM - 4);
        for (long c : block(10, 11, 1, 2)) ground.put(c, RIM - 2);
        PitShape.Result result = PitShape.measure(ground, pit, RIM, 600);
        assertEquals(20, result.pitTiles());
        assertEquals(3, result.deepest());
        assertEquals(PitShape.Problem.TOO_BIG, result.problem());
    }
}
