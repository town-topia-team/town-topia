package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.CropNotes.TakenAway;
import com.alex.test.village.villagers.farmer.CropNotes.Why;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A field of rows, wheat and carrot in turn, 6 wide and 5 deep, is dug out at (0, 0). */
class MovedFieldsTest {
    private static final int DAY = 24_000;

    private final CropNotes notes = new CropNotes();
    private final Set<Long> farmland = new HashSet<>();
    private final PlayerVisits.Ground ground = new PlayerVisits.Ground() {
        @Override
        public PlayerVisits.Lies lies(long spot) {
            return farmland.contains(spot) ? PlayerVisits.Lies.PLOT : PlayerVisits.Lies.OTHER;
        }

        @Override
        public String stands(long spot) {
            return null;
        }
    };

    private static long spot(int x, int z) {
        return FarmSoilMemory.key(x, 64, z);
    }

    private static String row(int z) {
        return z % 2 == 0 ? "wheat" : "carrot";
    }

    private void takeAway(long at) {
        Map<Long, String> crops = new HashMap<>();
        for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) crops.put(spot(x, z), row(z));
        notes.remember(new TakenAway(at, crops));
    }

    private void hoe(int x, int z, int width, int depth, long at) {
        for (int i = 0; i < width; i++) for (int j = 0; j < depth; j++) {
            farmland.add(spot(x + i, z + j));
            notes.playerHoed(spot(x + i, z + j), at);
        }
    }

    private String crop(int x, int z) {
        CropNotes.Note note = notes.get(spot(x, z));
        return note == null ? null : note.crop();
    }

    @Test
    void theOldRowsAreLaidOnTheNewBed() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        assertEquals(30, MovedFields.lay(notes, ground, 3_000).size());
        for (int z = 0; z < 5; z++) assertEquals(row(z), crop(42, 10 + z));
        assertEquals(Why.MOVED, notes.get(spot(42, 10)).why());
    }

    @Test
    void theNewBedMayHaveBeenMadeFirst() {
        hoe(40, 10, 6, 5, 1_000);
        takeAway(DAY);
        MovedFields.lay(notes, ground, DAY + 500);
        assertEquals("carrot", crop(45, 11));
    }

    @Test
    void groundTheFarmerAddedToTheNewBedDoesNotMakeItOlder() {
        hoe(40, 10, 6, 5, 1_000);
        for (int z = 10; z < 15; z++) {
            farmland.add(spot(46, z));
            notes.farmerHoed(spot(46, z));
        }
        takeAway(DAY);
        MovedFields.lay(notes, ground, DAY + 500);
        assertEquals("carrot", crop(45, 11));
        assertNull(crop(46, 11), "the rows go on there by the plan of the field");
    }

    @Test
    void whatIsLeftOfTheFieldDoesNotUseItUp() {
        hoe(0, 0, 6, 5, 500);
        for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) notes.sown(spot(x, z), row(z));
        for (int x = 0; x < 4; x++) for (int z = 0; z < 5; z++) {
            farmland.remove(spot(x, z));
            notes.leaveAlone(spot(x, z));
        }
        takeAway(1_000);
        MovedFields.lay(notes, ground, 1_500);
        assertEquals("carrot", crop(5, 1));
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(42, 11));
    }

    @Test
    void theDugPartHoedAgainGetsItsCropsBackAlsoAfterAHarvest() {
        hoe(0, 0, 6, 5, 500);
        for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) {
            notes.sown(spot(x, z), row(z));
            notes.harvested(spot(x, z), row(z));
        }
        for (int x = 0; x < 4; x++) for (int z = 0; z < 5; z++) notes.leaveAlone(spot(x, z));
        takeAway(1_000);
        hoe(0, 0, 4, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(2, 1));
        assertEquals("wheat", crop(2, 2));
        assertEquals(CropNotes.Why.SETTLED, notes.get(spot(5, 1)).why(), "what was never dug up is as it was");
    }

    @Test
    void aFewPlotsHoedBackDoNotUseItUp() {
        takeAway(1_000);
        hoe(0, 0, 2, 2, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(1, 1));
        hoe(40, 10, 6, 5, 4_000);
        MovedFields.lay(notes, ground, 5_000);
        assertEquals("carrot", crop(42, 11));
    }

    @Test
    void aBedThatNeedsNothingDoesNotUseItUp() {
        hoe(20, 0, 6, 5, 500);
        for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) notes.planted(spot(20 + x, z), row(z));
        takeAway(1_000);
        MovedFields.lay(notes, ground, 1_500);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(42, 11));
    }

    @Test
    void ofTwoNewBedsTheOneOfItsSizeGetsIt() {
        for (int shift = 0; shift < 60; shift += 3) {
            notes.clear();
            farmland.clear();
            takeAway(1_000);
            hoe(10 + shift, 30, 4, 3, 2_000);
            hoe(40, 10 - shift, 6, 5, 2_000);
            MovedFields.lay(notes, ground, 3_000);
            assertEquals("carrot", crop(42, 11 - shift));
            assertNull(crop(11 + shift, 31));
        }
    }

    @Test
    void ofTwoFieldsOfOneSizeTheLastOneDugUpIsMeant() {
        Map<Long, String> potatoes = new HashMap<>();
        for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) potatoes.put(spot(100 + x, z), "potato");
        notes.remember(new TakenAway(900, potatoes));
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(42, 11));
    }

    @Test
    void aFewPlotsHoedBackAndABigNewBedAtOnce() {
        takeAway(1_000);
        hoe(0, 0, 2, 2, 2_000);
        hoe(40, 10, 10, 6, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(1, 1));
        assertEquals("carrot", crop(42, 11));
    }

    @Test
    void whatGrowsInTheNewBedAfterItsFirstHarvestStays() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        notes.harvested(spot(41, 10), "wheat");
        notes.forget(spot(42, 11));
        notes.sown(spot(42, 11), "potato");
        notes.harvested(spot(42, 11), "potato");
        MovedFields.lay(notes, ground, 4_000);
        assertEquals("potato", crop(42, 11));
    }

    @Test
    void aFewPlotsAreNotTheWholeFieldMoved() {
        takeAway(1_000);
        hoe(40, 10, 2, 2, 2_000);
        assertTrue(MovedFields.lay(notes, ground, 3_000).isEmpty());
        assertNull(crop(40, 10));
    }

    @Test
    void afterThreeDaysItIsANewField() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 4 * DAY);
        assertTrue(MovedFields.lay(notes, ground, 4 * DAY + 500).isEmpty());
        assertNull(crop(40, 10));
    }

    @Test
    void plantsOfThePlayerThatFitStayAndTheRestIsLaid() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        notes.planted(spot(41, 12), "wheat");
        MovedFields.lay(notes, ground, 3_000);
        assertEquals(Why.PLANTED, notes.get(spot(41, 12)).why());
        assertEquals("carrot", crop(41, 13));
    }

    @Test
    void otherPlantsThereMeanAnotherField() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        for (int x = 40; x < 44; x++) notes.planted(spot(x, 11), "potato");
        assertTrue(MovedFields.lay(notes, ground, 3_000).isEmpty());
        assertNull(crop(45, 10));
    }

    @Test
    void turnedAQuarterWhenTheNewBedHasThatShape() {
        takeAway(1_000);
        hoe(40, 10, 5, 6, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        for (int x = 0; x < 5; x++) assertEquals(row(x), crop(40 + x, 15));
    }

    @Test
    void turnedAQuarterWhenThePlantsSaySo() {
        takeAway(1_000);
        hoe(40, 10, 5, 6, 2_000);
        for (int x = 0; x < 4; x++) notes.planted(spot(40 + x, 12), row(x));
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("carrot", crop(41, 15));
        assertEquals("wheat", crop(44, 15));
    }

    @Test
    void laidBackOnTheSameGroundEveryPlotGetsItsOwnCrop() {
        takeAway(1_000);
        hoe(1, 0, 5, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        for (int z = 0; z < 5; z++) assertEquals(row(z), crop(3, z));
    }

    @Test
    void aBedThatHasOldGroundInItIsNoMovedField() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        farmland.add(spot(46, 10));
        assertTrue(MovedFields.lay(notes, ground, 3_000).isEmpty());
    }

    @Test
    void aFieldIsMovedOnlyOnce() {
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        hoe(80, 10, 6, 5, 4_000);
        MovedFields.lay(notes, ground, 5_000);
        assertNull(crop(80, 10));
    }

    @Test
    void aNewBedStillGrowingGetsMoreOfTheOldRows() {
        takeAway(1_000);
        hoe(40, 10, 6, 2, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        hoe(40, 12, 6, 3, 4_000);
        MovedFields.lay(notes, ground, 5_000);
        for (int z = 0; z < 5; z++) assertEquals(row(z), crop(42, 10 + z));
    }

    @Test
    void whatWasHarvestedThereAlreadyIsNotTouched() {
        hoe(40, 10, 6, 5, 1_000);
        for (int x = 40; x < 46; x++) for (int z = 10; z < 15; z++) notes.sown(spot(x, z), "potato");
        notes.harvested(spot(40, 10), "potato", null);
        takeAway(DAY);
        assertTrue(MovedFields.lay(notes, ground, DAY + 500).isEmpty());
        assertEquals("potato", crop(44, 11));
    }

    @Test
    void aGuessAlreadySownThereGivesWayAtItsHarvest() {
        hoe(40, 10, 6, 5, 1_000);
        for (int x = 40; x < 46; x++) for (int z = 10; z < 15; z++) notes.sown(spot(x, z), "potato");
        takeAway(DAY);
        MovedFields.lay(notes, ground, DAY + 500);
        notes.harvested(spot(41, 11), "potato", null);
        assertEquals("carrot", crop(41, 11));
    }

    @Test
    void ofTwoFieldsTheOneOfItsSizeWasMoved() {
        Map<Long, String> small = new HashMap<>();
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) small.put(spot(x, 60 + z), "beetroot");
        notes.remember(new TakenAway(1_500, small));
        takeAway(1_000);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("wheat", crop(40, 10));
    }

    /** All of it beetroot, 6 wide and 5 deep like the field of rows, and dug up after it. */
    private void takeAwayBeetroot(int x, int z, long at) {
        Map<Long, String> crops = new HashMap<>();
        for (int i = 0; i < 6; i++) for (int j = 0; j < 5; j++) crops.put(spot(x + i, z + j), "beetroot");
        notes.remember(new TakenAway(at, crops));
    }

    @Test
    void aFieldHoedAgainOnItsOwnSpotLeavesTheNewBedToTheOther() {
        takeAway(1_000);
        takeAwayBeetroot(80, 60, 1_500);
        hoe(80, 60, 6, 5, 2_000);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("beetroot", crop(82, 61));
        for (int z = 0; z < 5; z++) assertEquals(row(z), crop(42, 10 + z));
    }

    @Test
    void soDoesAFieldOfWhichOnlyAPartWasDugUp() {
        takeAway(1_000);
        takeAwayBeetroot(80, 60, 1_500);
        for (int x = 80; x < 86; x++) for (int z = 63; z < 65; z++) farmland.add(spot(x, z));
        hoe(80, 60, 6, 3, 2_000);
        hoe(40, 10, 6, 5, 2_000);
        MovedFields.lay(notes, ground, 3_000);
        assertEquals("beetroot", crop(82, 61));
        for (int z = 0; z < 5; z++) assertEquals(row(z), crop(42, 10 + z));
    }
}
