package com.alex.test.village.walk;

import com.alex.test.village.walk.WalkMind.Habits;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.WalkMind.Why;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WalkMindTest {

    private static final Habits HABITS = new Habits(20, 8, 8, 3, 1.5, 3, 2, 80, 200, 40);

    private static WalkMind mind() { return new WalkMind(HABITS); }

    private static boolean fixed(WalkMind mind, long now, boolean walking) { return mind.wantsAWay(now, walking, false, 0, 30, false); }

    @Test void theFirstWayIsLookedForAtOnce() {
        assertTrue(fixed(mind(), 5, false));
    }

    @Test void afterThatOneInTwentyTicks() {
        WalkMind mind = mind();
        mind.planned(100);
        assertFalse(fixed(mind, 119, false));
        assertTrue(fixed(mind, 120, false));
    }

    @Test void anotherGoalALittleSooner() {
        WalkMind mind = mind();
        mind.planned(100);
        mind.fresh();
        assertFalse(fixed(mind, 107, false));
        assertTrue(fixed(mind, 108, false));
        mind.planned(108);
        assertFalse(fixed(mind, 116, false));
        mind.planNow();
        assertTrue(fixed(mind, 116, false));
    }

    @Test void whoWalksToAFixedSpotNeedsNoOtherWay() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        assertFalse(fixed(mind, 5000, true));
    }

    @Test void anotherPaceOrMapIsAnotherWay() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        assertFalse(mind.wantsAWay(19, true, false, 0, 30, true));
        assertTrue(mind.wantsAWay(20, true, false, 0, 30, true));
    }

    @Test void behindSomebodyOnlyOnceTheyHaveWalkedOn() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        assertFalse(mind.wantsAWay(50, true, true, 2.9, 20, false));
        assertTrue(mind.wantsAWay(50, true, true, 3.1, 20, false));
        assertFalse(mind.wantsAWay(19, true, true, 3.1, 20, false));
    }

    @Test void closeBehindThemSooner() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        assertFalse(mind.wantsAWay(7, true, true, 1.6, 5, false));
        assertTrue(mind.wantsAWay(8, true, true, 1.6, 5, false));
        assertFalse(mind.wantsAWay(8, true, true, 1.4, 5, false));
    }

    @Test void lookedForInVain() {
        WalkMind mind = mind();
        assertEquals(State.GOING, mind.inVain(100, Why.NO_ROUTE));
        assertEquals(State.NO_WAY, mind.inVain(120, Why.NO_ROUTE));
        assertEquals(Why.NO_ROUTE, mind.why());
        assertFalse(fixed(mind, 159, false));
        assertEquals(State.NO_WAY, mind.state());
        assertTrue(fixed(mind, 160, false));
        assertEquals(State.GOING, mind.state());
    }

    @Test void aWayFoundMeanwhileStartsTheCountAgain() {
        WalkMind mind = mind();
        mind.inVain(0, Why.NO_ROUTE);
        mind.found();
        assertEquals(State.GOING, mind.inVain(20, Why.NO_ROUTE));
    }

    @Test void stuckThreeTimesInOnePlace() {
        WalkMind mind = mind();
        assertFalse(mind.isExact());
        assertEquals(State.GOING, mind.stuck(0, 0, 64, 0));
        assertTrue(mind.isExact());
        assertEquals(State.GOING, mind.stuck(50, 1, 64, 0));
        assertEquals(State.NO_WAY, mind.stuck(100, 2, 64, 0));
        assertFalse(fixed(mind, 299, false));
        assertTrue(fixed(mind, 300, false));
        assertFalse(mind.isExact());
    }

    @Test void theSecondTimeItWaitsForTheMap() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        mind.stuck(50, 0, 64, 0);
        assertTrue(fixed(mind, 51, false));
        mind.planned(51);
        mind.stuck(60, 0, 64, 0);
        assertFalse(fixed(mind, 79, false));
        assertTrue(fixed(mind, 80, false));
    }

    @Test void stuckFarFromTheLastTimeIsAnotherTrouble() {
        WalkMind mind = mind();
        mind.stuck(0, 0, 64, 0);
        mind.stuck(0, 0, 64, 0);
        assertEquals(State.GOING, mind.stuck(0, 40, 64, 0));
        assertEquals(1, mind.stucks());
    }

    @Test void butNotForEver() {
        WalkMind mind = mind();
        State state = State.GOING;
        int times = 0;
        while (state == State.GOING && times < 100) state = mind.stuck(0, times++ % 2 * 40, 64, 0);
        assertEquals(State.NO_WAY, state);
        assertEquals(9, times);
    }

    @Test void refusedForGood() {
        WalkMind mind = new WalkMind(new Habits(20, 8, 8, 3, 1.5, 1, 1, 0, WalkMind.FOR_GOOD, 40));
        assertEquals(State.NO_WAY, mind.stuck(0, 0, 0, 0));
        assertFalse(fixed(mind, Long.MAX_VALUE - 1, false));
        mind.fresh();
        assertTrue(fixed(mind, Long.MAX_VALUE - 1, false));
    }

    @Test void thereStaysThere() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        mind.arrived(0.3);
        assertEquals(State.THERE, mind.state());
        assertFalse(fixed(mind, 5000, false));
        assertFalse(mind.wasPushedOff(1.7));
        assertTrue(mind.wasPushedOff(1.9));
        assertEquals(State.GOING, mind.state());
        assertTrue(fixed(mind, 1, false));
    }

    @Test void atTheEndBehindSomebodyWhoWalksOn() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        mind.arrived(0.3);
        // One tile aslant (1.41) once counted as "still there", and a golem with something for them stood beside them for two minutes.
        assertFalse(mind.wantsAWay(3, false, true, 0, 2, false));
        assertTrue(mind.wantsAWay(3, false, true, 1.41, 2, false));
        mind.planned(3);
        assertEquals(State.GOING, mind.state());
    }

    @Test void atTheEndBesideSomebodyWhoStepsOneTileOn() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        mind.arrived(0.3);
        assertFalse(mind.wantsAWay(100, false, true, 0, 1, false));
        assertTrue(mind.wantsAWay(100, false, true, 1, 1, false));
        assertTrue(mind.wantsAWay(100, false, true, 1.42, 2, false));
    }

    @Test void waitingForItsTurnIsNotBeingThere() {
        WalkMind mind = mind();
        mind.planned(0);
        mind.found();
        mind.arrived(0.3);
        assertTrue(mind.wantsAWay(100, false, true, 4, 4, false));
        mind.waitsForItsTurn();
        assertEquals(State.GOING, mind.state());
        assertTrue(mind.wantsAWay(101, false, true, 4, 4, false));
    }

    @Test void aWallWentUpMeanwhile() {
        WalkMind mind = mind();
        mind.planned(100);
        mind.stale();
        assertTrue(fixed(mind, 101, false));
        mind.planned(101);
        mind.stale();
        assertFalse(fixed(mind, 102, false));
        assertTrue(fixed(mind, 121, false));
        mind.found();
        mind.stale();
        assertTrue(fixed(mind, 122, false));
    }

    @Test void theRestOfALongWayAtOnce() {
        WalkMind mind = mind();
        mind.planned(100);
        mind.found();
        mind.goesOn();
        assertTrue(fixed(mind, 101, false));
    }

    @Test void standsStillCountsItsOwnTicksOnly() {
        WalkMind mind = mind();
        for (int i = 0; i <= 80; i++) assertFalse(mind.standsStill(0, 64, 0), "tick " + i);
        assertTrue(mind.standsStill(0.5, 64, 0));
        mind.stuck(0, 0.5, 64, 0);
        assertFalse(mind.standsStill(0.5, 64, 0));
    }

    @Test void gettingOnStartsTheWatchAgain() {
        WalkMind mind = mind();
        for (int i = 0; i < 200; i++) assertFalse(mind.standsStill(i * 0.05, 64, 0), "tick " + i);
    }

    @Test void whoNeverWatchesNeverStands() {
        WalkMind mind = new WalkMind(new Habits(20, 8, 8, 3, 1.5, 3, 2, 0, 200, 40));
        for (int i = 0; i < 500; i++) assertFalse(mind.standsStill(0, 0, 0));
    }

    @Test void theFirstWayEvenWhenTheWorldIsYoung() {
        WalkMind mind = mind();
        assertTrue(fixed(mind, 0, false));
    }
}
