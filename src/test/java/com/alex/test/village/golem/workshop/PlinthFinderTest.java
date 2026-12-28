package com.alex.test.village.golem.workshop;

import com.alex.test.village.golem.workshop.PlinthFinder.Cell;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlinthFinderTest {

    /** Flat ground at y 64 with holes and blocks put in by hand. */
    private static final class Ground implements PlinthFinder.World {
        final Set<Cell> holes = new HashSet<>(), blocks = new HashSet<>();

        @Override public boolean floor(Cell cell) { return cell.y() == 64 && !holes.contains(cell); }

        @Override public boolean clear(Cell cell) { return !blocks.contains(cell); }

        /** The tiles a villager can stand on: whole floor with two clear blocks. */
        Set<Cell> tiles(int size) {
            Set<Cell> out = new HashSet<>();
            for (int x = 0; x < size; x++)
                for (int z = 0; z < size; z++) {
                    Cell at = new Cell(x, 64, z);
                    if (floor(at) && clear(at) && clear(new Cell(x, 65, z))) out.add(at);
                }
            return out;
        }
    }

    private static double fromCentre(Cell cell) {
        return Math.hypot(cell.x() - 3, cell.z() - 3);
    }

    @Test
    void openYardTakesTheMiddle() {
        Ground ground = new Ground();
        assertEquals(new Cell(3, 64, 3), PlinthFinder.find(ground.tiles(7), ground, PlinthFinderTest::fromCentre).middle());
    }

    @Test
    void stepsAsideForAStonecutterInTheMiddle() {
        Ground ground = new Ground();
        ground.blocks.add(new Cell(3, 64, 3));
        Cell middle = PlinthFinder.find(ground.tiles(7), ground, PlinthFinderTest::fromCentre).middle();
        assertFalse(PlinthFinder.covers(middle, new Cell(3, 64, 3)));
    }

    @Test
    void lowRoofIsNamed() {
        Ground ground = new Ground();
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) ground.blocks.add(new Cell(x, 67, z));
        PlinthFinder.Result result = PlinthFinder.find(ground.tiles(3), ground, PlinthFinderTest::fromCentre);
        assertNull(result.middle());
        assertEquals(67, result.blocked().y());
    }

    @Test
    void fourBlocksOfAirAreEnough() {
        Ground ground = new Ground();
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) ground.blocks.add(new Cell(x, 68, z));
        assertEquals(new Cell(1, 64, 1), PlinthFinder.find(ground.tiles(3), ground, PlinthFinderTest::fromCentre).middle());
    }

    @Test
    void theBlockWithTheLeastToClearIsNamed() {
        Ground ground = new Ground();
        ground.blocks.add(new Cell(0, 67, 0));
        PlinthFinder.Result result = PlinthFinder.find(ground.tiles(3), ground, PlinthFinderTest::fromCentre);
        assertNull(result.middle());
        assertEquals(new Cell(0, 67, 0), result.blocked());
    }

    @Test
    void noFloorAtAll() {
        Ground ground = new Ground();
        PlinthFinder.Result narrow = PlinthFinder.find(ground.tiles(2), ground, PlinthFinderTest::fromCentre);
        assertNull(narrow.middle());
        assertNull(narrow.blocked());
        assertNull(PlinthFinder.find(List.of(), ground, PlinthFinderTest::fromCentre).middle());
    }

    @Test
    void aKnownPlinthTellsWhatSpoilsIt() {
        Ground ground = new Ground();
        Cell middle = new Cell(3, 64, 3);
        assertNull(PlinthFinder.spoiledBy(middle, ground));
        ground.blocks.add(new Cell(4, 66, 2));
        assertEquals(new Cell(4, 66, 2), PlinthFinder.spoiledBy(middle, ground));
        ground.holes.add(new Cell(2, 64, 2));
        // The hole is the floor block itself, one below where a villager stands.
        assertEquals(new Cell(2, 63, 2), PlinthFinder.spoiledBy(middle, ground));
    }

    @Test
    void twoWorkshopsNeverShareAFloor() {
        Cell a = new Cell(3, 64, 3);
        assertTrue(PlinthFinder.overlap(a, new Cell(5, 64, 3)));
        assertFalse(PlinthFinder.overlap(a, new Cell(6, 64, 3)));
        assertFalse(PlinthFinder.overlap(a, new Cell(3, 68, 3)));
    }
}
