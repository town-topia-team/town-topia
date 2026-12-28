package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the farmers keep of a field while it changes: its id, and which crop belongs on each plot. */
class FarmerFieldMemoryTest {
    private static final UUID VILLAGE = new UUID(1, 2);
    private static final long CORNER = 42L;
    private static final UUID FIELD = FarmerPlanning.stableFarmId(VILLAGE, CORNER);

    /**
     * A field is named after its lowest corner. Cut in two, the half looked at first keeps the name and the half
     * with that corner was given the same one, so the farmers forgot a half.
     */
    @Test
    void bothHalvesOfACutFieldGetTheirOwnId() {
        Set<UUID> known = Set.of(FIELD);
        Set<UUID> taken = new HashSet<>();

        UUID far = FarmerPlanning.chooseFarmId(FIELD, VILLAGE, 99L, taken, known);
        taken.add(far);
        UUID withTheCorner = FarmerPlanning.chooseFarmId(FIELD, VILLAGE, CORNER, taken, known);

        assertEquals(FIELD, far);
        assertNotEquals(far, withTheCorner);
    }

    /** A new field must not take the id of a known one that is looked at after it. */
    @Test
    void aNewFieldNeverTakesTheIdOfAKnownOne() {
        assertNotEquals(FIELD, FarmerPlanning.chooseFarmId(null, VILLAGE, CORNER, Set.of(), Set.of(FIELD)));
    }

    @Test
    void aFieldCutInManyPiecesKeepsThemAll() {
        Set<UUID> taken = new HashSet<>();
        for (int piece = 0; piece < 6; piece++) {
            assertTrue(taken.add(FarmerPlanning.chooseFarmId(FIELD, VILLAGE, CORNER, taken, Set.of(FIELD))));
        }
    }

    @Test
    void anOrdinaryFieldKeepsTheIdItAlwaysHad() {
        assertEquals(FIELD, FarmerPlanning.chooseFarmId(FIELD, VILLAGE, 7L, Set.of(), Set.of(FIELD)));
        assertEquals(FIELD, FarmerPlanning.chooseFarmId(null, VILLAGE, CORNER, Set.of(), Set.of()));
    }

    /** The farmer's own harvest turns the soil to dirt more often than not: the plot is still a carrot plot. */
    @Test
    void aPlotTurnedToDirtKeepsItsCrop() {
        assertTrue(FarmerPlanning.keepsItsCrop(false, true, true));
    }

    @Test
    void farmlandKeepsItsCropAndGroundThatIsGoneForgetsIt() {
        assertTrue(FarmerPlanning.keepsItsCrop(true, true, false));
        assertFalse(FarmerPlanning.keepsItsCrop(false, true, false), "a path or a wall stands there now");
        assertFalse(FarmerPlanning.keepsItsCrop(false, false, true), "never was a plot of this field");
    }

    /** One row of carrots between wheat: the vote of the neighbours says wheat. */
    @Test
    void whatGrewThereBeatsTheNeighbours() {
        assertEquals("carrot", FarmerPlanning.cropForPlot("carrot", () -> "wheat", "wheat"));
    }

    @Test
    void aPlotThatNeverGrewAnythingFollowsTheNeighbours() {
        assertEquals("wheat", FarmerPlanning.cropForPlot(null, () -> "wheat", "carrot"));
        assertEquals("carrot", FarmerPlanning.cropForPlot(null, () -> null, "carrot"));
    }
}
