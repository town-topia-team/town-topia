package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The list the game writes changed places on, and the farmers work off a little each tick. */
class ChangedGroundTest {
    private final ChangedGround changed = new ChangedGround(4);

    private static ChangedGround.Place place(int x, int y, int z, GroundChange change) {
        return new ChangedGround.Place(FarmSoilMemory.key(x, y, z), change);
    }

    @Test
    void placesComeOutInTheOrderTheyChangedAndOnlyOnce() {
        changed.note(9, 64, 9, GroundChange.PLANTS);
        changed.note(1, 64, 1, GroundChange.BUILT);

        assertEquals(List.of(place(9, 64, 9, GroundChange.PLANTS), place(1, 64, 1, GroundChange.BUILT)), changed.take(10));
        assertTrue(changed.isEmpty());
        assertEquals(List.of(), changed.take(10));
    }

    @Test
    void aFewPerTickTheRestWaits() {
        for (int x = 0; x < 3; x++) changed.note(x, 64, 0, GroundChange.PLANTS);

        assertEquals(2, changed.take(2).size());
        assertFalse(changed.isEmpty());
        assertEquals(List.of(place(2, 64, 0, GroundChange.PLANTS)), changed.take(2));
    }

    /** Water flows in, washes the crop away and is scooped up again, all before the farmers' turn. */
    @Test
    void onePlaceChangedTwiceIsLookedAtOnceForTheWiderReason() {
        changed.note(5, 64, 5, GroundChange.WATER);
        changed.note(5, 64, 5, GroundChange.PLANTS);
        changed.note(6, 64, 6, GroundChange.PLANTS);
        changed.note(6, 64, 6, GroundChange.BUILT);

        assertEquals(List.of(place(5, 64, 5, GroundChange.WATER), place(6, 64, 6, GroundChange.BUILT)), changed.take(10));
    }

    /** A hill pasted in by an editor, or a village asleep for days: the list never grows past its size. */
    @Test
    void tooManyPlacesBecomeWholeChunks() {
        for (int x = 0; x < 4; x++) changed.note(x, 64, 0, GroundChange.PLANTS);
        for (int x = 32; x < 48; x++) changed.note(x, 64, -1, GroundChange.PLANTS);
        changed.note(0, 64, 0, GroundChange.WATER); // on the list already: no whole chunk for it

        assertEquals(List.of(FarmNotesByChunk.chunkKey(32, -1)), changed.takeChunks());
        assertEquals(List.of(), changed.takeChunks());
        assertEquals(GroundChange.WATER, changed.take(10).get(0).change());
        assertTrue(changed.isEmpty());
    }

    @Test
    void aWholeChunkAloneIsWorkToo() {
        ChangedGround full = new ChangedGround(0);
        full.note(1, 64, 1, GroundChange.PLANTS);

        assertFalse(full.isEmpty());
        full.clear();
        assertTrue(full.isEmpty());
    }
}
