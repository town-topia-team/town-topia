package com.alex.test.village.villagers.cleric.rescue;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RescueRulesTest {

    @Test
    void theLastDefenderIsNotTiedDownAndOfTwoOneStands() {
        for (int up = 0; up < RescueRules.DEFENDERS_FOR_ONE; up++) assertEquals(0, RescueRules.standersWanted(5, up, 0));
        assertEquals(1, RescueRules.standersWanted(5, RescueRules.DEFENDERS_FOR_ONE, 0));
        assertEquals(0, RescueRules.standersWanted(5, RescueRules.DEFENDERS_FOR_ONE, 1));
    }

    @Test
    void neverMoreThanAThirdStandGuardOrOneWhoeverIsDown() {
        for (int up = 0; up <= 30; up++) {
            for (int near = 0; near <= 12; near++) {
                int standing = 0;
                for (int fallen = 0; fallen < 6; fallen++) standing += RescueRules.standersWanted(near, up, standing);
                assertTrue(standing <= Math.max(up < RescueRules.DEFENDERS_FOR_ONE ? 0 : 1, up / RescueRules.DEFENDERS_PER_STANDER), up + " up, " + near + " near: " + standing);
            }
        }
    }

    @Test
    void oneGuardForAFewMonstersTwoForManyNoneForNone() {
        assertEquals(0, RescueRules.standersWanted(0, 12, 0));
        assertEquals(1, RescueRules.standersWanted(1, 12, 0));
        assertEquals(1, RescueRules.standersWanted(RescueRules.TWO_GUARDS_FROM - 1, 12, 0));
        assertEquals(2, RescueRules.standersWanted(RescueRules.TWO_GUARDS_FROM, 12, 0));
    }

    @Test
    void sendsTheNearestFitGuardWhoseMonsterIsNotLetLoose() {
        var hurt = new RescueRules.Guard(1, RescueRules.FIT_TO_STAND - 0.01f, true);
        var alone = new RescueRules.Guard(3, 1f, false);
        var spare = new RescueRules.Guard(8, 0.9f, true);
        assertEquals(2, RescueRules.pickStander(List.of(hurt, alone, spare)));
        assertEquals(1, RescueRules.pickStander(List.of(hurt, alone)));
        assertEquals(-1, RescueRules.pickStander(List.of(hurt)));
        assertEquals(-1, RescueRules.pickStander(List.of()));
    }

    @Test
    void theClericNeverKneelsNextToAMonster() {
        double close = RescueRules.TOO_CLOSE - 0.1, between = (RescueRules.TOO_CLOSE + RescueRules.CLEAR) / 2;
        assertFalse(RescueRules.mayGoIn(close, Double.MAX_VALUE, true));
        assertFalse(RescueRules.mayGoIn(close, Double.MAX_VALUE, false));
        // A little nearer with somebody standing guard.
        assertTrue(RescueRules.mayGoIn(between, Double.MAX_VALUE, true));
        assertFalse(RescueRules.mayGoIn(between, Double.MAX_VALUE, false));
        assertTrue(RescueRules.mayGoIn(Double.MAX_VALUE, Double.MAX_VALUE, false));
        // One a guard is fighting may be nearer, but not on top of him.
        assertTrue(RescueRules.mayGoIn(Double.MAX_VALUE, RescueRules.BUSY_TOO_CLOSE + 0.1, true));
        assertFalse(RescueRules.mayGoIn(Double.MAX_VALUE, RescueRules.BUSY_TOO_CLOSE - 0.1, true));
    }

    @Test
    void goesToTheOneWithLeastTimeWhoCanStillBeReached() {
        var lost = new RescueRules.Fallen(40, 200);
        var urgent = new RescueRules.Fallen(260, 100);
        var fresh = new RescueRules.Fallen(400, 20);
        assertEquals(1, RescueRules.pickFallen(List.of(lost, urgent, fresh)));
        assertEquals(-1, RescueRules.pickFallen(List.of(lost)));
        assertEquals(-1, RescueRules.pickFallen(List.of(new RescueRules.Fallen(400, -1))));
    }

    @Test
    void helpsTheOtherOneWhileAMonsterStandsOverTheMostUrgent() {
        var blocked = new RescueRules.Fallen(200, 40, false);
        var free = new RescueRules.Fallen(500, 60, true);
        assertEquals(1, RescueRules.pickFallen(List.of(blocked, free)));
        assertEquals(0, RescueRules.pickFallen(List.of(free, blocked)));
        // Nobody can be got at yet: still the most urgent one, so that it is out there when the way is clear.
        assertEquals(1, RescueRules.pickFallen(List.of(new RescueRules.Fallen(500, 60, false), blocked)));
    }

    @Test
    void aFallCountsForItsDayOnlyWhileThatDayLasts() {
        assertTrue(RescueRules.isSameDay(4, 4, 100_000, 110_000));
        assertFalse(RescueRules.isSameDay(4, 5, 100_000, 110_000));
        // The sun stands still (doDaylightCycle off): after a day's length it is over all the same.
        assertFalse(RescueRules.isSameDay(4, 4, 100_000, 124_000));
        // The clock of the world was set back: nobody is kept in bed by a fall that has not happened yet.
        assertFalse(RescueRules.isSameDay(4, 4, 100_000, 90_000));
    }

    @Test
    void whoeverIsNearEnoughToFallCanBeReachedWithinHisTime() {
        double far = 0;
        while (RescueRules.isNearEnough(far + 0.5)) far += 0.5;
        // One asleep has to wake first: near by it comes, from the far end of its reach it does not.
        assertTrue(RescueRules.isNearEnough(RescueRules.ASLEEP_REACH, true));
        assertFalse(RescueRules.isNearEnough(far, true));
        assertTrue(RescueRules.routeTicks(far) < RescueRules.GROUND_TICKS, far + " blocks");
        assertTrue(far >= 40, "about 40 blocks, as the plan says: " + far);
    }
}
