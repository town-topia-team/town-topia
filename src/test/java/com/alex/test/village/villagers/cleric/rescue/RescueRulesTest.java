package com.alex.test.village.villagers.cleric.rescue;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RescueRulesTest {

    @Test
    void fallsForAClericHisOwnBottleOrAPlayerNear() {
        assertFalse(RescueRules.falls(false, false, Double.MAX_VALUE));
        assertFalse(RescueRules.falls(false, false, RescueRules.PLAYER_NEAR + 0.1));
        assertTrue(RescueRules.falls(false, false, RescueRules.PLAYER_NEAR));
        assertTrue(RescueRules.falls(true, false, Double.MAX_VALUE));
        assertTrue(RescueRules.falls(false, true, Double.MAX_VALUE));
    }

    @Test
    void nobodyStandsOverOneNobodyCanSave() {
        // Only a player was near and has nothing that helps: he costs the others no guard.
        assertFalse(RescueRules.isWorthGuarding(false, false, false));
        assertTrue(RescueRules.isWorthGuarding(false, false, true));
        assertTrue(RescueRules.isWorthGuarding(false, true, false));
        assertTrue(RescueRules.isWorthGuarding(true, false, false));
    }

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

    @Test
    void aClericCanStillComeOnlyWhileHisTimeIsLongEnoughForTheWay() {
        assertTrue(RescueRules.canStillCome(20, false, RescueRules.GROUND_TICKS));
        assertTrue(RescueRules.canStillCome(20, false, RescueRules.routeTicks(20)));
        assertFalse(RescueRules.canStillCome(20, false, RescueRules.routeTicks(20) - 1));
        // Asleep only from near by, however much time there is.
        assertTrue(RescueRules.canStillCome(RescueRules.ASLEEP_REACH, true, RescueRules.GROUND_TICKS));
        assertFalse(RescueRules.canStillCome(RescueRules.ASLEEP_REACH + 1, true, RescueRules.GROUND_TICKS));
    }

    @Test
    void playersAreCalledOnlyWhileOneOfThemCouldStillGetThere() {
        assertTrue(RescueRules.callsPlayers(false, RescueRules.GROUND_TICKS));
        assertTrue(RescueRules.callsPlayers(false, RescueRules.PLAYER_TICKS));
        assertFalse(RescueRules.callsPlayers(false, RescueRules.PLAYER_TICKS - 1));
        assertFalse(RescueRules.callsPlayers(true, RescueRules.GROUND_TICKS));
    }

    @Test
    void aGolemGoesForWhoeverLiesAmongMonstersUnlessTheClericIsThere() {
        assertTrue(RescueRules.golemGoes(1, 100, false, 600));
        assertFalse(RescueRules.golemGoes(3, 100, true, 600), "the cleric kneels beside him");
        assertFalse(RescueRules.golemGoes(1, RescueRules.CLERIC_THERE_TICKS, false, 600), "the cleric is as good as there");
        assertTrue(RescueRules.golemGoes(2, 10, false, 600), "but would not get to him through two of them");
    }

    @Test
    void withoutMonstersItGoesOnlyWhereTheClericIsFar() {
        assertFalse(RescueRules.golemGoes(0, RescueRules.REACH_TICKS, false, 600));
        assertTrue(RescueRules.golemGoes(0, RescueRules.REACH_TICKS + 1, false, 600));
        assertTrue(RescueRules.golemGoes(0, 150, false, 100), "his time is up before the cleric is there");
    }

    @Test
    void theOthersMustFightOn() {
        assertTrue(RescueRules.canBeSpared(false, 0, 0));
        assertFalse(RescueRules.canBeSpared(true, 0, RescueRules.FIGHT_ON - 1));
        assertTrue(RescueRules.canBeSpared(true, 0, RescueRules.FIGHT_ON));
        assertTrue(RescueRules.canBeSpared(true, 1, 0));
    }

    @Test
    void golemAndClericTogetherReachFartherThanTheClericAlone() {
        double alone = 0;
        while (RescueRules.isNearEnough(alone + 1)) alone++;
        assertTrue(RescueRules.golemAndClericSave(RescueRules.GROUND_TICKS, 10, alone + 10), "from " + alone + " blocks");
        assertFalse(RescueRules.golemAndClericSave(RescueRules.GROUND_TICKS, RescueRules.GOLEM_COMES + 1, alone + 10), "a golem too far off");
        assertFalse(RescueRules.golemAndClericSave(RescueRules.GROUND_TICKS, 10, 1000), "no cleric in the world");
        assertFalse(RescueRules.golemAndClericSave(20, 10, 10), "no time left");
    }

    @Test
    void hisTimeStandsStillInItsArmsForFifteenSecondsOnly() {
        assertEquals(600, RescueRules.leftWhenLaid(600, 0, 8));
        assertTrue(RescueRules.leftWhenLaid(600, 0, 60) < 600);
        assertEquals(600 - RescueRules.golemTicks(10), RescueRules.leftWhenLaid(600, 10, 8));
    }

    @Test
    void aLaterCarryGoesOnlyAsFarAsHisClockStillStandsStillFor() {
        for (int borne : new int[]{1, 60, 120, 170}) {
            double farthest = 0;
            for (double far = 1; far <= 60; far++) if (RescueRules.golemMakesIt(600, 5, far, 0, borne)) farthest = far;
            assertTrue(farthest >= RescueRules.CARRY_LEAST, "after " + borne);
            assertTrue(borne + RescueRules.GOLEM_LIFT + RescueRules.golemTicks(farthest) + RescueRules.GOLEM_LAY <= RescueRules.CARRIED_TICKS, "after " + borne);
        }
        // What is left of his time counts in full: the carry before is not taken off it.
        assertTrue(RescueRules.golemMakesIt(230, 8, RescueRules.CARRY_LEAST, 200, 170));
        assertEquals(RescueRules.golemMakesIt(600, 10, 34, 100), RescueRules.golemMakesIt(600, 10, 34, 100, 0), "the first carry as before");
        assertFalse(RescueRules.golemAndClericSave(600, 5, 10, RescueRules.CARRIED_TICKS), "they have had him for too long");
    }

    @Test
    void putDownOnTheWayHeMayBeTakenUpAgainButTheClockNeverStandsStillForLonger() {
        assertTrue(RescueRules.mayBeBorneAgain(0));
        assertTrue(RescueRules.mayBeBorneAgain(RescueRules.GOLEM_LIFT), "the lift was cut short");
        assertFalse(RescueRules.mayBeBorneAgain(RescueRules.CARRIED_TICKS));
        // Dropped again and again after any number of ticks: a last carry that keeps to its time ends within the fifteen seconds.
        for (int each = 1; each <= RescueRules.CARRIED_TICKS; each++) {
            int borne = 0;
            while (RescueRules.mayBeBorneAgain(borne)) {
                int whole = RescueRules.GOLEM_LIFT + RescueRules.golemTicks(RescueRules.CARRY_LEAST) + RescueRules.GOLEM_LAY;
                assertTrue(borne + whole <= RescueRules.CARRIED_TICKS, "after " + borne);
                borne += each;
            }
        }
    }
}
