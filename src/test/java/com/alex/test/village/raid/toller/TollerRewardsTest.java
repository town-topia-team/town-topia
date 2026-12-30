package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TollerRewardsTest {

    @Test
    void aWinPaysAboutADefender() {
        assertEquals(8, TollerRewards.emeralds(8, false, true));
        assertEquals(12, TollerRewards.emeralds(8, true, true));
        assertEquals(3, TollerRewards.emeralds(8, true, false));
        assertEquals(1, TollerRewards.emeralds(0, false, false));
    }

    @Test
    void omensPayInFullOnceInFiveDays() {
        assertTrue(TollerRewards.omenInFull(Long.MIN_VALUE, 3));
        assertFalse(TollerRewards.omenInFull(10, 14));
        assertTrue(TollerRewards.omenInFull(10, 15));
        assertEquals(0, TollerRewards.apples(7, false));
        assertEquals(1, TollerRewards.apples(5, true));
        assertEquals(2, TollerRewards.apples(6, true));
    }

    @Test
    void fiveCracksAtMost() {
        assertEquals(1, TollerRewards.cracks(1));
        assertEquals(5, TollerRewards.cracks(9));
    }
}
