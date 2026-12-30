package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which field is read next: none may wait for ever, however often others change. */
class ReadingOrderTest {
    private final ReadingOrder<String> order = new ReadingOrder<>();

    @Test
    void aFieldKeepsItsPlaceHoweverOftenItChanges() {
        order.again("a");
        order.again("b");
        order.again("a");
        assertEquals("a", order.next(field -> true));
        assertEquals("b", order.next(field -> true));
        assertNull(order.next(field -> true));
    }

    @Test
    void aFieldReadJustNowWaitsAndHoldsNobodyUp() {
        order.again("a");
        order.again("b");
        assertEquals("b", order.next(field -> !field.equals("a")));
        assertNull(order.next(field -> !field.equals("a")));
        assertEquals("a", order.next(field -> true));
    }

    @Test
    void aFieldWithNewGroundDoesNotWait() {
        order.first("new");
        assertEquals("new", order.next(field -> false));
    }

    @Test
    void newGroundAgainAndAgainLeavesEverySecondTurnToTheOthers() {
        order.again("old 1");
        order.again("old 2");
        List<String> read = new ArrayList<>();
        for (int turn = 0; turn < 4; turn++) {
            order.first("machine");
            read.add(order.next(field -> true));
        }
        assertEquals(List.of("machine", "old 1", "machine", "old 2"), read);
    }

    @Test
    void readOnceItIsOffBothLists() {
        order.again("a");
        order.first("a");
        assertTrue(order.waits("a"));
        assertEquals("a", order.next(field -> true));
        assertFalse(order.waits("a"));
        order.again("b");
        order.first("b");
        order.done("b");
        assertNull(order.next(field -> true));
        assertTrue(order.isEmpty());
    }

    @Test
    void fieldsThatAreNoMoreAreLetGo() {
        order.again("a");
        order.first("b");
        order.again("c");
        order.keepOnly(Set.of("c"));
        assertEquals("c", order.next(field -> true));
        assertNull(order.next(field -> true));
    }

    @Test
    void aPieceTooBigForWhatIsLeftWaitsButNeverForEver() {
        assertTrue(FarmerPlanning.fits(10, 10));
        assertFalse(FarmerPlanning.fits(11, 10));
        assertFalse(FarmerPlanning.fits(0, 0));
        assertFalse(FarmerPlanning.fits(FarmerPlanning.WORK_PER_TICK * 3, FarmerPlanning.WORK_PER_TICK - 1));
        assertTrue(FarmerPlanning.fits(FarmerPlanning.WORK_PER_TICK * 3, FarmerPlanning.WORK_PER_TICK));
        assertTrue(FarmerPlanning.fits(1_000_000, Integer.MAX_VALUE), "read in one go");
    }
}
