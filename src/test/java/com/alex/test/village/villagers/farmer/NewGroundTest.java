package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A new farmer with carrots in the pack hoed the far corner of a wheat field, sowed the carrots there and then
 * stopped, with 48 wheat seeds in storage (12-28, seen on a test server).
 */
class NewGroundTest {

    /** Ground too far from any plant to have a neighbour takes what the field grows, not what is in the pack. */
    @Test
    void groundAwayFromThePlantsTakesTheCropTheFieldGrowsMost() {
        assertEquals(Optional.of("wheat"), NewGround.mainCrop(List.of("carrot", "wheat", "wheat", "carrot", "wheat")));
    }

    /** Asked again after every look at the field: a tie must not flip from one look to the next. */
    @Test
    void aTieAlwaysGivesTheSameCrop() {
        assertEquals(Optional.of("carrot"), NewGround.mainCrop(List.of("wheat", "carrot")));
        assertEquals(Optional.of("carrot"), NewGround.mainCrop(List.of("carrot", "wheat")));
    }

    @Test
    void aFieldThatNeverGrewAnythingHasNoMainCrop() {
        assertEquals(Optional.empty(), NewGround.mainCrop(List.of()));
    }

    @Test
    void heStartsBesideThePlantsEvenWhenTheFarCornerIsCloserToHim() {
        assertTrue(NewGround.startsBefore(true, 90, false, 4));
        assertFalse(NewGround.startsBefore(false, 4, true, 90));
    }

    @Test
    void amongSpotsOfTheSameKindTheNearestIsFirst() {
        assertTrue(NewGround.startsBefore(true, 4, true, 9));
        assertFalse(NewGround.startsBefore(true, 9, true, 4));
        assertTrue(NewGround.startsBefore(false, 4, false, 9));
    }

    @Test
    void heFetchesTheSeedMostSpotsWaitFor() {
        assertEquals(Optional.of("wheat"), NewGround.seedToFetch(spots("carrot", 3, "wheat", 12), seed -> 0, seed -> true));
    }

    /** With some left in the pack the trouble is not the seed. A second trip would only be carried back (the cane trips). */
    @Test
    void heNeverFetchesASeedHeStillCarries() {
        assertEquals(Optional.of("carrot"),
                NewGround.seedToFetch(spots("carrot", 3, "wheat", 12), seed -> seed.equals("wheat") ? 1 : 0, seed -> true));
        assertEquals(Optional.empty(), NewGround.seedToFetch(spots("wheat", 12), seed -> 16, seed -> true));
    }

    @Test
    void aSeedNobodyHasIsLeftForOneThatCanBeHad() {
        assertEquals(Optional.of("carrot"),
                NewGround.seedToFetch(spots("carrot", 3, "wheat", 12), seed -> 0, seed -> seed.equals("carrot")));
        assertEquals(Optional.empty(), NewGround.seedToFetch(spots("wheat", 12), seed -> 0, seed -> false));
    }

    /** Carrots and potatoes are also dinner: new ground never takes more than half of them. */
    @Test
    void newGroundNeverEmptiesTheLarder() {
        assertEquals(5, NewGround.mayTake(10, true));
        assertEquals(1, NewGround.mayTake(1, true), "one is still a start, and never an empty trip");
        assertEquals(0, NewGround.mayTake(0, true));
        assertEquals(48, NewGround.mayTake(48, false), "nobody eats wheat seeds");
    }

    private static Map<String, Integer> spots(Object... pairs) {
        Map<String, Integer> spots = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) spots.put((String) pairs[i], (Integer) pairs[i + 1]);
        return spots;
    }
}
