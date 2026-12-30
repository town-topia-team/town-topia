package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlotPlanTest {
    private static final PlotPlan.Crops CROPS = new PlotPlan.Crops() {
        private final List<String> ids = List.of("carrot", "melon", "potato", "wheat");

        @Override
        public int number(String id) {
            return ids.indexOf(id) + 1; // a torchflower is no clue: 0
        }

        @Override
        public boolean stem(int number) {
            return number == 2;
        }

        @Override
        public String id(int number) {
            return ids.get(number - 1);
        }
    };

    private final CropNotes notes = new CropNotes();
    private final Set<Long> plots = new HashSet<>(), soil = new HashSet<>(), fruits = new HashSet<>();

    private static long spot(int x, int z) {
        return FarmSoilMemory.key(x, 64, z);
    }

    private void field(int x, int z, int width, int depth) {
        for (int i = 0; i < width; i++) for (int j = 0; j < depth; j++) plots.add(spot(x + i, z + j));
    }

    private PlotPlan plan() {
        return PlotPlan.read(plots, soil, fruits, notes, CROPS, null);
    }

    @Test
    void aFieldNobodyPlantedIsBlank() {
        field(0, 0, 4, 4);
        assertTrue(plan().isBlank(spot(1, 1)));
        assertNull(plan().at(spot(1, 1)));
    }

    @Test
    void whatThePlayerPlantedSpreads() {
        field(0, 0, 5, 5);
        notes.planted(spot(1, 1), "carrot");
        assertEquals("carrot", plan().at(spot(4, 4)));
    }

    @Test
    void aGuessIsNoClueBesideAPlantOfThePlayer() {
        field(0, 0, 5, 5);
        for (int x = 0; x < 5; x++) notes.sown(spot(x, 0), "wheat");
        notes.planted(spot(1, 3), "carrot");
        assertEquals("carrot", plan().at(spot(0, 1)));
        assertEquals("carrot", plan().at(spot(0, 0)), "and the guess itself gives way at its harvest");
    }

    @Test
    void aFieldTheFarmersFilledStaysWhatTheyMadeIt() {
        field(0, 0, 5, 5);
        notes.sown(spot(0, 0), "potato");
        assertEquals("potato", plan().at(spot(4, 4)));
    }

    @Test
    void whatWasFoundCountsOnlyInABedWithoutPlantsOfThePlayer() {
        field(0, 0, 5, 5);
        field(10, 0, 5, 5);
        for (int x = 0; x < 5; x++) {
            notes.found(spot(x, 0), "wheat");
            notes.found(spot(10 + x, 0), "wheat");
        }
        notes.planted(spot(0, 4), "carrot");
        PlotPlan plan = plan();
        assertEquals("carrot", plan.at(spot(4, 1)));
        assertEquals("wheat", plan.at(spot(14, 4)));
    }

    @Test
    void aPlantThatGivesNoSeedBackDoesNotSpread() {
        field(0, 0, 5, 5);
        notes.planted(spot(0, 0), "torchflower");
        assertTrue(plan().isBlank(spot(1, 0)));
        notes.planted(spot(4, 4), "wheat");
        assertEquals("wheat", plan().at(spot(1, 0)));
    }

    @Test
    void aPlotLeftEmptyIsNoPartOfTheField() {
        field(0, 0, 5, 3);
        notes.planted(spot(0, 0), "carrot");
        notes.leaveEmpty(spot(2, 1));
        assertNull(plan().at(spot(2, 1)));
        assertEquals("carrot", plan().at(spot(4, 2)));
    }

    @Test
    void aBedHoedInALaterVisitHasThePlantsPutIntoIt() {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 6; z++) {
            plots.add(spot(x, z));
            notes.playerHoed(spot(x, z), z < 3 ? 1_000 : 30_000);
            if (z < 3) notes.planted(spot(x, z), "carrot");
        }
        notes.planted(spot(2, 4), "potato");
        PlotPlan plan = plan();
        assertEquals("potato", plan.at(spot(0, 3)));
        assertEquals("potato", plan.at(spot(4, 5)));
    }

    @Test
    void theCropChosenForABlankFieldGoesOnAllOfIt() {
        field(0, 0, 4, 4);
        notes.choose(List.of(spot(0, 0), spot(1, 0)), "potato");
        assertEquals("potato", plan().at(spot(3, 3)));
        notes.planted(spot(3, 3), "carrot");
        assertEquals("carrot", plan().at(spot(0, 0)), "a plant of the player ends the choice");
    }

    @Test
    void twoFieldsAboveEachOtherAreReadApart() {
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) for (int floor = 0; floor < 2; floor++) {
            plots.add(FarmSoilMemory.key(x, 64 + 5 * floor, z));
        }
        notes.planted(FarmSoilMemory.key(0, 64, 0), "carrot");
        notes.planted(FarmSoilMemory.key(0, 69, 0), "potato");
        PlotPlan plan = plan();
        assertEquals("carrot", plan.at(FarmSoilMemory.key(3, 64, 3)));
        assertEquals("potato", plan.at(FarmSoilMemory.key(3, 69, 3)));
    }

    @Test
    void theRowBetweenMelonStemsStaysFree() {
        field(0, 0, 5, 6);
        for (int x = 0; x < 5; x++) {
            notes.planted(spot(x, 0), "melon");
            notes.planted(spot(x, 2), "melon");
        }
        PlotPlan plan = plan();
        assertTrue(plan.staysFree(spot(2, 1)));
        assertEquals("melon", plan.at(spot(2, 4)));
        assertNull(plan.at(spot(2, 1)));
    }

    /** Rows 0 and 2 are melons with a strip of grass between, the rest is soil. Ripe fruit covers a strip for days. */
    @Test
    void ripeFruitOnAStripOfGrassDoesNotHideTheFreeRow() {
        field(0, 0, 8, 1);
        field(0, 2, 8, 1);
        for (int x = 0; x < 8; x++) {
            notes.planted(spot(x, 0), "melon");
            notes.planted(spot(x, 2), "melon");
            soil.add(spot(x, 1));
            for (int z = 3; z < 7; z++) soil.add(spot(x, z));
        }
        PlotPlan open = plan();
        for (int x = 0; x < 8; x++) {
            soil.remove(spot(x, 1));
            fruits.add(spot(x, 1));
        }
        PlotPlan ripe = plan();
        for (PlotPlan plan : List.of(open, ripe)) for (int x = 0; x < 8; x++) {
            assertTrue(plan.staysFree(spot(x, 3)));
            assertEquals("melon", plan.at(spot(x, 4)));
            assertTrue(plan.staysFree(spot(x, 5)));
        }
    }

    @Test
    void theSameFieldIsNotWorkedOutAgain() {
        field(0, 0, 5, 5);
        notes.planted(spot(1, 1), "carrot");
        PlotPlan first = plan();
        notes.sown(spot(0, 0), "carrot");
        assertSame(first, PlotPlan.read(plots, soil, fruits, notes, CROPS, first), "a farmer's own seed is no clue");
        notes.planted(spot(2, 1), "wheat");
        assertTrue(first != PlotPlan.read(plots, soil, fruits, notes, CROPS, first));
    }

    @Test
    void groundTheFarmerAddedDoesNotMoveTheBorder() {
        field(1, 1, 5, 5);
        for (int i = 0; i < 5; i++) for (long spot : new long[] {spot(1 + i, 1), spot(1 + i, 5), spot(1, 1 + i), spot(5, 1 + i)}) {
            notes.planted(spot, "wheat");
        }
        notes.planted(spot(3, 3), "carrot");
        for (int x = 0; x < 7; x++) {
            plots.add(spot(x, 6));
            notes.farmerHoed(spot(x, 6));
        }
        assertEquals("carrot", plan().at(spot(2, 4)));
        assertEquals("wheat", plan().at(spot(3, 6)));
    }

    @Test
    void whatTheFarmerAddedAndCutIsNoClueEither() {
        field(1, 1, 5, 5);
        for (int i = 0; i < 5; i++) for (long spot : new long[] {spot(1 + i, 1), spot(1 + i, 5), spot(1, 1 + i), spot(5, 1 + i)}) {
            notes.planted(spot, "wheat");
        }
        notes.planted(spot(3, 3), "carrot");
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            if (x % 6 != 0 && z % 6 != 0) continue;
            plots.add(spot(x, z));
            notes.farmerHoed(spot(x, z));
            notes.sown(spot(x, z), "wheat");
            notes.harvested(spot(x, z), "wheat");
        }
        CropNotes reopened = new CropNotes();
        reopened.load(notes.save());
        for (CropNotes now : List.of(notes, reopened)) {
            PlotPlan plan = PlotPlan.read(plots, soil, fruits, now, CROPS, null);
            for (int x = 2; x < 5; x++) for (int z = 2; z < 5; z++) assertEquals("carrot", plan.at(spot(x, z)));
        }
    }

    @Test
    void everySecondRowPlantedTodayWaits() {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            plots.add(spot(x, z));
            notes.playerHoed(spot(x, z), 30_000);
            if (z % 2 == 0) notes.planted(spot(x, z), "wheat");
        }
        assertEquals(10, PlotPlan.unfinished(plots, notes, CROPS, 24_000).size());
        assertEquals(0, PlotPlan.unfinished(plots, notes, CROPS, 48_000).size(), "the next morning he goes on");
        notes.sown(spot(0, 1), "wheat");
        List<Long> waiting = new ArrayList<>(PlotPlan.unfinished(plots, notes, CROPS, 24_000));
        assertEquals(0, waiting.size(), "he has begun already");
    }

    @Test
    void groundNobodySawHoedWaitsForNoOne() {
        field(0, 0, 5, 5);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z += 2) notes.planted(spot(x, z), "wheat");
        assertEquals(Set.of(), PlotPlan.unfinished(plots, notes, CROPS, CropNotes.LONG_AGO));
    }
}
