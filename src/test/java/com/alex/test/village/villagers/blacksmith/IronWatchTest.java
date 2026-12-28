package com.alex.test.village.villagers.blacksmith;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** When the smith stops saving for a piece the village's iron will not reach. */
class IronWatchTest {

    @Test
    void twoDaysWithoutMoreIronAndHeGivesUp() {
        IronWatch watch = IronWatch.start(5, 10);
        assertFalse(watch.see(5, 10).givenUp(10));
        assertFalse(watch.see(5, 11).givenUp(11));
        assertTrue(watch.see(5, 12).givenUp(12));
    }

    @Test
    void everyRiseStartsTheTwoDaysAgain() {
        IronWatch watch = IronWatch.start(5, 10).see(6, 11).see(6, 12);
        assertFalse(watch.givenUp(12));
        assertTrue(watch.see(6, 13).givenUp(13));
    }

    @Test
    void ironTakenAndPutBackIsNoRise() {
        IronWatch watch = IronWatch.start(16, 10).see(0, 11).see(16, 12);
        assertTrue(watch.givenUp(12));
    }

    @Test
    void afterAPieceHeWaitsTwoDaysAgain() {
        IronWatch watch = IronWatch.start(9, 10).see(9, 12);
        assertTrue(watch.givenUp(12));
        watch = IronWatch.start(5, 12);
        assertFalse(watch.givenUp(13));
        assertFalse(watch.see(6, 13).givenUp(14), "six is more than what was left");
        assertTrue(watch.see(5, 14).givenUp(14));
    }

    @Test
    void aClockSetBackNeverLeavesHimWaitingForWeeks() {
        IronWatch watch = IronWatch.start(5, 100).see(5, 3);
        assertFalse(watch.givenUp(3));
        assertTrue(watch.see(5, 5).givenUp(5));
    }

    @Test
    void daysTheVillageDidNotLiveThroughDoNotCount() {
        IronWatch watch = IronWatch.start(5, 10).skip(7, 18);
        assertFalse(watch.givenUp(18));
        assertTrue(watch.givenUp(19));
        assertEquals(18, IronWatch.start(5, 17).skip(7, 18).riseDay(), "never past today");
        assertEquals(20, IronWatch.start(5, 20).skip(7, 18).riseDay());
    }

    @Test
    void aShieldInBetweenDoesNotStartTheTwoDaysAgain() {
        IronWatch watch = IronWatch.start(5, 10).see(5, 11).spent(4);
        assertTrue(watch.see(4, 12).givenUp(12));
        // The one iron it took coming back is a rise all the same.
        assertFalse(IronWatch.start(5, 10).spent(4).see(5, 11).givenUp(12));
        assertEquals(3, IronWatch.start(3, 10).spent(4).high(), "what he used never makes it more");
    }
}
