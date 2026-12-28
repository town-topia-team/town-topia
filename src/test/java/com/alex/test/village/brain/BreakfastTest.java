package com.alex.test.village.brain;

import com.alex.test.animation.ShortMove;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BreakfastTest {

    @Test
    void onlyTheMorningCounts() {
        assertTrue(Breakfast.isMorning(EveningSchedule.WAKE_TIME));
        assertTrue(Breakfast.isMorning(0));
        assertFalse(Breakfast.isMorning(6_000));
        assertFalse(Breakfast.isMorning(13_000));
        assertFalse(Breakfast.isMorning(EveningSchedule.WAKE_TIME - 1));
    }

    @Test
    void aHousemateIsWorthFourBlocksAndNoMore() {
        assertTrue(Breakfast.cost(5.9, true) < Breakfast.cost(2, false));
        assertTrue(Breakfast.cost(6.1, true) > Breakfast.cost(2, false));
    }

    @Test
    void threeMorningsThreeSleepyMomentsNoneLongerThanTwoSeconds() {
        UUID who = new UUID(5, -77);
        Set<ShortMove> seen = EnumSet.noneOf(ShortMove.class);
        for (long day = 40; day < 43; day++) {
            ShortMove move = Breakfast.sleepy(who, day);
            assertTrue(move.ticks <= 40);
            seen.add(move);
        }
        assertEquals(3, seen.size());
    }
}
