package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TollerScheduleTest {

    @Test
    void tenToFifteenDaysAndEachOfThemTakesItsTurn() {
        boolean[] seen = new boolean[16];
        for (int i = 0; i < 600; i++) {
            long gap = TollerSchedule.next(100, i / 600.0) - 100;
            assertTrue(gap >= 10 && gap <= 15, "gap " + gap);
            seen[(int) gap] = true;
        }
        for (int day = 10; day <= 15; day++) assertTrue(seen[day], "day " + day);
        assertEquals(115, TollerSchedule.next(100, 1));
    }

    @Test
    void aNewVillageHearsHimFromDayEightAndAnOldOneAfterAFullGap() {
        assertEquals(8, TollerSchedule.begins(0, 0));
        assertTrue(TollerSchedule.begins(7, 0) >= 8);
        assertEquals(50, TollerSchedule.begins(40, 0));
        assertEquals(55, TollerSchedule.begins(40, 1));
    }

    @Test
    void sevenTollsFromNoonToDuskEachNearer() {
        assertEquals(0, TollerSchedule.tolls(5999));
        assertEquals(1, TollerSchedule.tolls(6000));
        assertEquals(1, TollerSchedule.tolls(6999));
        assertEquals(7, TollerSchedule.tolls(12000));
        assertEquals(7, TollerSchedule.tolls(18000));
        assertEquals(0, TollerSchedule.near(1));
        assertEquals(1, TollerSchedule.near(7));
        for (int toll = 2; toll <= 7; toll++) assertTrue(TollerSchedule.near(toll) > TollerSchedule.near(toll - 1));
    }

    @Test
    void theVillageWithAPlayerGoesFirstThenTheOneThatWaited() {
        assertTrue(TollerSchedule.first(true, 9, false, 3) < 0);
        assertTrue(TollerSchedule.first(false, 3, true, 9) > 0);
        assertTrue(TollerSchedule.first(true, 3, true, 9) < 0);
        assertEquals(0, TollerSchedule.first(false, 5, false, 5));
    }

    @Test
    void stepsStayInsideWhatTheSizeCanBear() {
        for (int grown : new int[] {6, 14, 15, 29, 30, 90}) {
            TollerSteps.Size size = TollerSteps.size(grown);
            int up = 1, down = TollerSteps.LAST;
            for (int i = 0; i < 12; i++) {
                int was = up;
                up = TollerSteps.next(up, true, grown);
                assertTrue(up - was <= 2, "a leap");
                down = TollerSteps.next(down, false, grown);
            }
            assertEquals(size.most, up);
            assertEquals(size.least, down);
        }
        assertEquals(1, TollerSteps.next(1, false, 40), "losing pulls nobody up");
        assertEquals(3, TollerSteps.next(5, true, 8), "it has shrunk");
        assertEquals(1, TollerSteps.now(6, 5));
        assertEquals(3, TollerSteps.now(6, 8));
    }

    @Test
    void anOmenIsTwoHarderThreeFromTheThirdLevel() {
        assertEquals(3, TollerSteps.omen(1, 1));
        assertEquals(3, TollerSteps.omen(1, 2));
        assertEquals(4, TollerSteps.omen(1, 3));
        assertEquals(7, TollerSteps.omen(6, 5));
    }
}
