package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.CropNotes.Note;
import com.alex.test.village.villagers.farmer.CropNotes.TakenAway;
import com.alex.test.village.villagers.farmer.CropNotes.Why;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What belongs on a plot, and who may change that. */
class CropNotesTest {
    private static final long SPOT = FarmSoilMemory.key(10, 64, -10), OTHER = FarmSoilMemory.key(11, 64, -10);
    private final CropNotes notes = new CropNotes();

    private static Note note(String crop, Why why) {
        return new Note(crop, why, CropNotes.NO_SIDE);
    }

    @Test
    void onlyAPlayerChangesWhatBelongsOnASpot() {
        notes.found(SPOT, "wheat");
        notes.found(SPOT, "carrot");
        notes.sown(SPOT, "potato");
        assertEquals(note("wheat", Why.FOUND), notes.get(SPOT));

        notes.planted(SPOT, "carrot");
        assertEquals(note("carrot", Why.PLANTED), notes.get(SPOT));
    }

    @Test
    void aGuessIsSettledByItsFirstHarvestAndNothingElseIs() {
        notes.sown(SPOT, "wheat");
        assertEquals(note("wheat", Why.GUESS), notes.get(SPOT));
        notes.harvested(SPOT, "carrot");
        assertEquals(note("wheat", Why.GUESS), notes.get(SPOT));
        notes.harvested(SPOT, "wheat");
        assertEquals(note("wheat", Why.SETTLED), notes.get(SPOT));

        notes.planted(OTHER, "carrot");
        notes.harvested(OTHER, "carrot");
        assertEquals(note("carrot", Why.PLANTED), notes.get(OTHER));
        long unknown = FarmSoilMemory.key(0, 0, 0);
        notes.harvested(unknown, "potato");
        assertEquals(note("potato", Why.FOUND), notes.get(unknown));
    }

    /** A stem without room for its fruit is put back only where the player had it. */
    @Test
    void whatStoodThereBeforeTheFarmersIsNoGuess() {
        assertFalse(notes.stoodHere(SPOT, "melon"), "nothing written");
        assertFalse(notes.stoodHere(SPOT));
        notes.found(SPOT, "melon");
        assertTrue(notes.stoodHere(SPOT, "melon"));
        assertFalse(notes.stoodHere(SPOT, "pumpkin"), "another plant");
        assertTrue(notes.stoodHere(SPOT));
        notes.planted(SPOT, "pumpkin");
        assertTrue(notes.stoodHere(SPOT, "pumpkin"));

        notes.sown(OTHER, "melon");
        assertFalse(notes.stoodHere(OTHER, "melon"), "a farmer's guess");
        assertFalse(notes.stoodHere(OTHER));
        notes.harvested(OTHER, "melon");
        assertFalse(notes.stoodHere(OTHER, "melon"), "still his own idea");
    }

    @Test
    void aSpotLeftEmptyWaitsForAPlayer() {
        notes.sown(SPOT, "wheat");
        notes.leaveEmpty(SPOT);
        assertTrue(notes.staysEmpty(SPOT));
        notes.sown(SPOT, "wheat");
        notes.found(SPOT, "wheat");
        assertTrue(notes.staysEmpty(SPOT));

        notes.planted(SPOT, "wheat");
        assertFalse(notes.staysEmpty(SPOT));
        notes.leaveEmpty(SPOT);
        notes.playerHoed(SPOT, 0);
        assertFalse(notes.staysEmpty(SPOT));
        assertNull(notes.get(SPOT));
    }

    @Test
    void groundLeftAloneIsNotHoedUntilAPlayerDoesAndForgetsItsCrop() {
        notes.planted(SPOT, "wheat");
        notes.leaveAlone(SPOT);
        assertNull(notes.get(SPOT));
        assertTrue(notes.leftAlone(SPOT) && notes.staysEmpty(SPOT));

        notes.playerHoed(SPOT, 0);
        assertFalse(notes.leftAlone(SPOT) || notes.staysEmpty(SPOT));

        notes.leaveAlone(SPOT);
        notes.isFarmland(SPOT);
        assertFalse(notes.leftAlone(SPOT));
    }

    /** Somebody else's farmland does not make a pulled-out plot the farmers' again: that lies on farmland all the time. */
    @Test
    void farmlandAloneSaysNothingAboutAnEmptyPlot() {
        notes.leaveEmpty(SPOT);
        notes.isFarmland(SPOT);
        assertTrue(notes.staysEmpty(SPOT));
    }

    @Test
    void whatAPlayerIsBusyWithIsNotTouched() {
        notes.planted(SPOT, "wheat");
        notes.hold(List.of(SPOT));
        assertTrue(notes.staysEmpty(SPOT));
        assertFalse(notes.leftAlone(SPOT));
        notes.hold(List.of(OTHER));
        assertFalse(notes.staysEmpty(SPOT));
        assertTrue(notes.staysEmpty(OTHER));
    }

    @Test
    void aStemKeepsItsSide() {
        notes.planted(SPOT, "melon");
        notes.freeSide(SPOT, 2);
        notes.harvested(SPOT, "melon");
        assertEquals(new Note("melon", Why.PLANTED, 2), notes.get(SPOT));
        notes.freeSide(OTHER, 1);
        assertNull(notes.get(OTHER));
    }

    /** Never where a player planted something, and where another plant has its place only when no other side is left. */
    @Test
    void whereTheFruitOfAStemMayGrow() {
        assertEquals(CropNotes.Room.FREE, notes.roomForFruit(SPOT));
        notes.sown(SPOT, "wheat");
        assertEquals(CropNotes.Room.FREE, notes.roomForFruit(SPOT));
        notes.harvested(SPOT, "wheat");
        assertEquals(CropNotes.Room.LAST, notes.roomForFruit(SPOT));
        notes.planted(SPOT, "wheat");
        assertEquals(CropNotes.Room.NONE, notes.roomForFruit(SPOT));
        notes.leaveEmpty(SPOT);
        assertEquals(CropNotes.Room.FREE, notes.roomForFruit(SPOT));
        notes.found(OTHER, "wheat");
        assertEquals(CropNotes.Room.LAST, notes.roomForFruit(OTHER));
    }

    @Test
    void aFieldTakenAwayIsRememberedForThreeDays() {
        TakenAway first = new TakenAway(1_000, Map.of(SPOT, "wheat")), second = new TakenAway(50_000, Map.of(OTHER, "carrot"));
        notes.remember(first);
        notes.remember(second);
        assertEquals(List.of(first, second), notes.takenAway(1_000 + CropNotes.REMEMBERED_TICKS));
        assertEquals(List.of(second), notes.takenAway(1_001 + CropNotes.REMEMBERED_TICKS));
    }

    /** Thousands of notes of every sort there is come back as they went in, whatever the order. */
    @Test
    void everythingComesBackFromTheSave() {
        Random random = new Random(7);
        String[] crops = {"minecraft:wheat", "minecraft:carrot", "farmersdelight:onion", "minecraft:melon"};
        Map<Long, Note> expected = new HashMap<>();
        Map<Long, String> field = new HashMap<>();
        for (int i = 0; i < 5_000; i++) {
            long spot = FarmSoilMemory.key(random.nextInt(2_000_000) - 1_000_000, random.nextInt(380) - 60, random.nextInt(2_000_000) - 1_000_000);
            String crop = crops[random.nextInt(crops.length)];
            notes.forget(spot);
            switch (random.nextInt(5)) {
                case 0 -> notes.planted(spot, crop);
                case 1 -> notes.sown(spot, crop);
                case 2 -> { notes.sown(spot, crop); notes.harvested(spot, crop); }
                case 3 -> { notes.found(spot, crop); notes.freeSide(spot, random.nextInt(4)); }
                default -> notes.leaveEmpty(spot);
            }
            expected.put(spot, notes.get(spot));
            field.put(spot, crop);
        }
        long lawn = FarmSoilMemory.key(-5, -60, 5);
        notes.leaveAlone(lawn);
        notes.hold(List.of(OTHER));
        notes.remember(new TakenAway(900, field));

        CropNotes again = new CropNotes();
        again.planted(OTHER, "gone");
        again.load(notes.save());

        assertEquals(expected.size(), again.size());
        expected.forEach((spot, note) -> assertEquals(note, again.get(spot)));
        assertTrue(again.leftAlone(lawn));
        assertFalse(again.staysEmpty(OTHER));
        assertEquals(List.of(new TakenAway(900, field)), again.takenAway(1_000));
    }

    /** A save cut short or written by a later version must never stop a world from loading. */
    @Test
    void aDamagedSaveLosesOnlyWhatIsDamaged() {
        notes.planted(SPOT, "wheat");
        CropNotes.Saved good = notes.save();
        CropNotes again = new CropNotes();
        again.load(new CropNotes.Saved(good.crops(), new long[] {SPOT, OTHER, 5, 6}, new int[] {good.says()[0], 0x7FFFFFFF, -1},
                new long[0], List.of(), new long[] {SPOT, OTHER}, new long[] {5}, new long[0]));
        assertEquals(note("wheat", Why.PLANTED), again.get(SPOT));
        assertNull(again.get(OTHER));
        assertNull(again.get(5));
        assertNull(again.get(6));
        assertEquals(5, again.hoedAt(SPOT));
        assertEquals(CropNotes.LONG_AGO, again.hoedAt(OTHER));
    }

    /** Since a player planted something else beside it, the plan of the field says another crop: the guess follows it. */
    @Test
    void aGuessFollowsThePlanAtItsHarvestAndNothingElseDoes() {
        notes.sown(SPOT, "wheat");
        notes.harvested(SPOT, "wheat", "carrot");
        assertEquals(note("carrot", Why.SETTLED), notes.get(SPOT));
        notes.harvested(SPOT, "carrot", "potato");
        assertEquals(note("carrot", Why.SETTLED), notes.get(SPOT));
        notes.planted(OTHER, "wheat");
        notes.harvested(OTHER, "wheat", "carrot");
        assertEquals(note("wheat", Why.PLANTED), notes.get(OTHER));
    }

    @Test
    void aMovedCropGivesWayOnlyToAPlantOfThePlayer() {
        notes.sown(SPOT, "wheat");
        assertTrue(notes.moved(SPOT, "carrot"));
        assertFalse(notes.moved(SPOT, "carrot"));
        notes.harvested(SPOT, "wheat");
        assertEquals(note("carrot", Why.MOVED), notes.get(SPOT));
        notes.harvested(SPOT, "carrot");
        assertEquals(note("carrot", Why.SETTLED), notes.get(SPOT));
        notes.planted(OTHER, "potato");
        assertFalse(notes.moved(OTHER, "carrot"));
    }

    @Test
    void whatAPlayerHoedIsRememberedForThreeDaysAndSaved() {
        notes.playerHoed(SPOT, 1_000);
        CropNotes again = new CropNotes();
        again.load(notes.save());
        assertEquals(1_000, again.hoedAt(SPOT));
        assertEquals(1, again.hoed(1_000 + CropNotes.REMEMBERED_TICKS).size());
        assertEquals(0, again.hoed(1_001 + CropNotes.REMEMBERED_TICKS).size());
        assertEquals(CropNotes.LONG_AGO, again.hoedAt(SPOT));
        notes.leaveAlone(SPOT);
        assertEquals(CropNotes.LONG_AGO, notes.hoedAt(SPOT));
    }

    /** A hole a player leaves open: its bottom is no new ground either, until a player hoes down there. */
    @Test
    void theBottomOfTheHoleIsLeftAloneToo() {
        long bottom = FarmSoilMemory.key(FarmSoilMemory.x(SPOT), FarmSoilMemory.y(SPOT) - 1, FarmSoilMemory.z(SPOT));
        long above = FarmSoilMemory.key(FarmSoilMemory.x(SPOT), FarmSoilMemory.y(SPOT) + 1, FarmSoilMemory.z(SPOT));
        notes.leaveAlone(SPOT);
        assertTrue(notes.leftAlone(bottom) && notes.staysEmpty(bottom));
        assertFalse(notes.leftAlone(above));
        notes.playerHoed(bottom, 0);
        assertFalse(notes.leftAlone(bottom) || notes.staysEmpty(bottom));

        notes.leaveAlone(SPOT);
        notes.planted(bottom, "carrot");
        assertFalse(notes.staysEmpty(bottom));
        notes.leaveAlone(SPOT);
        notes.isFarmland(bottom);
        assertFalse(notes.staysEmpty(bottom));
    }

    @Test
    void whereAPlayerIsBusyNothingIsSown() {
        notes.atWork.touched(SPOT, 100);
        assertTrue(notes.staysEmpty(SPOT));
        notes.atWork.letGo(100 + PlayerVisits.QUIET_TICKS);
        assertFalse(notes.staysEmpty(SPOT));
    }

    @Test
    void groundAPlayerHoedAgainIsNotTheFarmersAnyMore() {
        notes.farmerHoed(SPOT);
        assertTrue(notes.hoedByFarmer(SPOT));
        notes.playerHoed(SPOT, 0);
        assertFalse(notes.hoedByFarmer(SPOT));
        notes.farmerHoed(SPOT);
        notes.planted(SPOT, "wheat");
        assertFalse(notes.hoedByFarmer(SPOT), "nor when he plants there");
        notes.farmerHoed(SPOT);
        notes.leaveAlone(SPOT);
        assertFalse(notes.hoedByFarmer(SPOT), "nor when he digs it up");
    }

    @Test
    void clearForgetsEverything() {
        notes.planted(SPOT, "wheat");
        notes.leaveAlone(OTHER);
        notes.hold(List.of(5L));
        notes.remember(new TakenAway(0, Map.of(SPOT, "wheat")));
        notes.clear();
        assertEquals(0, notes.size());
        assertFalse(notes.staysEmpty(OTHER) || notes.staysEmpty(5));
        assertEquals(List.of(), notes.takenAway(0));
    }
}
