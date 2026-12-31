package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerPaceTest {

    private static final double SPEED = 0.0271;

    @Test
    void beatsAreCountedFromHisFirst() {
        TollerPace pace = new TollerPace(1007);
        assertTrue(pace.isBeat(1007));
        assertTrue(pace.isBeat(1007 + 5 * TollerAct.ONE.beat()));
        assertFalse(pace.isBeat(1008));
        assertTrue(pace.isBeat(1007 - TollerAct.ONE.beat()));
    }

    @Test
    void everyMoveOfHisMarchIsWholeBeatsLong() {
        for (TollerClip clip : new TollerClip[] {TollerClip.WALK, TollerClip.TOLL, TollerClip.STRIKE, TollerClip.BOLT, TollerClip.CLIMB}) {
            assertEquals(0, clip.lasts() % TollerAct.ONE.beat(), clip.id());
        }
        assertEquals(0, (TollerClip.SINK.lasts() + TollerClip.RISE.lasts()) % TollerAct.ONE.beat());
        for (TollClock.Swing swing : TollClock.Swing.values()) assertEquals(0, TollClock.elapsedAt(TollerAct.ONE, TollClock.LENGTH, swing) % TollerAct.ONE.beat(), 1e-9);
    }

    @Test
    void eightBeatsOfWalkingThenTheToll() {
        TollerPace pace = new TollerPace(0);
        for (int round = 0; round < 3; round++) {
            pace.setOff();
            for (int beat = 1; beat < TollerPace.WALK_BEATS; beat++) assertEquals(TollerPace.Next.WALK, pace.beat(false, true));
            assertEquals(TollerPace.Next.TOLL, pace.beat(false, true));
        }
    }

    /** The defenders step back by this: it has to run down to nothing just when he tolls. */
    @Test
    void howLongUntilHeTollsRunsDownToTheToll() {
        TollerPace pace = new TollerPace(100);
        pace.setOff();
        int beat = TollerAct.ONE.beat(), whole = TollerPace.WALK_BEATS * beat;
        for (int passed = 0; passed < whole; passed++) {
            if (passed > 0 && pace.isBeat(100 + passed)) assertEquals(TollerPace.Next.WALK, pace.beat(false, true));
            assertEquals(whole - passed, pace.tollsIn(100 + passed), "after " + passed);
        }
        assertEquals(TollerPace.Next.TOLL, pace.beat(false, true));
        assertEquals(0, pace.tollsIn(100 + whole));
    }

    @Test
    void underALowRoofHeWalksOnButNotForever() {
        TollerPace pace = new TollerPace(0);
        for (int beat = 1; beat < 11; beat++) assertEquals(TollerPace.Next.WALK, pace.beat(false, false));
        assertEquals(TollerPace.Next.TOLL, pace.beat(false, true));
        pace.setOff();
        for (int beat = 1; beat < TollerPace.WALK_BEATS_MOST; beat++) assertEquals(TollerPace.Next.WALK, pace.beat(false, false));
        assertEquals(TollerPace.Next.TOLL, pace.beat(false, false));
    }

    @Test
    void atTheBellHeStands() {
        assertEquals(TollerPace.Next.STAND, new TollerPace(0).beat(true, true));
    }

    @Test
    void hisOwnSlowPaceIsNeverTakenForStuck() {
        TollerPace pace = new TollerPace(0);
        for (int t = 0; t < 4000; t++) assertEquals(TollerPace.Getting.ON, pace.walked(t * SPEED, 64, 0, 200 - t * SPEED), "tick " + t);
    }

    @Test
    void stuckHeTriesAnotherWayTwiceThenGoesUnder() {
        TollerPace pace = new TollerPace(0);
        int others = 0, tick = 0;
        while (true) {
            TollerPace.Getting now = pace.walked(5, 64, 5, 40);
            if (now == TollerPace.Getting.OTHER_WAY) others++;
            if (now == TollerPace.Getting.NOWHERE) break;
            assertTrue(++tick < 1000);
        }
        assertEquals(2, others);
        assertEquals(TollerPace.SINK_AFTER, tick);
        pace.forget();
        assertEquals(TollerPace.Getting.ON, pace.walked(5, 64, 5, 40));
    }

    @Test
    void toAndFroBetweenFourWallsIsNowhereAsSoon() {
        TollerPace pace = new TollerPace(0);
        int tick = 0;
        while (pace.walked(5 + Math.abs(tick * SPEED % 4 - 2), 64, 5, 40) != TollerPace.Getting.NOWHERE) assertTrue(++tick < 1000);
        assertEquals(TollerPace.SINK_AFTER, tick);
    }

    @Test
    void whoWalksIsNeverPenned() {
        TollerPace pace = new TollerPace(0);
        for (int tick = 0; tick < 4000; tick++) assertEquals(TollerPace.Getting.ON, pace.walked(tick * SPEED, 64, 5, 200 - tick * SPEED));
    }

    @Test
    void roundInCirclesIsNowhereToo() {
        TollerPace pace = new TollerPace(0);
        int tick = 0;
        while (pace.walked(10 + 3 * Math.cos(tick * SPEED / 3), 64, 3 * Math.sin(tick * SPEED / 3), 30) != TollerPace.Getting.NOWHERE) {
            assertTrue(++tick < 5000);
        }
        double once = 2 * Math.PI * 3 / SPEED;
        assertEquals(once + TollerPace.CIRCLES_AFTER, tick, 100);
    }

    /** Two minutes along a hill, no nearer all the while, and then to the bell (Dev world, 12-28). */
    @Test
    void theLongWayRoundAHillIsHisToWalk() {
        TollerPace pace = new TollerPace(0);
        for (int tick = 0; tick * SPEED < 100; tick++) {
            double way = tick * SPEED, x = Math.min(way, 60), z = Math.max(0, way - 60);
            assertEquals(TollerPace.Getting.ON, pace.walked(x, 64, z, Math.hypot(x - 50, z - 40)), "at " + way);
        }
    }

    @Test
    void onAndOnWithoutComingNearerEndsToo() {
        TollerPace pace = new TollerPace(0);
        int tick = 0;
        while (pace.walked(tick * SPEED, 64, 0, 40 + tick * SPEED) != TollerPace.Getting.NOWHERE) assertTrue(++tick < 6000);
        assertEquals(TollerPace.ROUND_AFTER, tick);
    }

    /** No way there on his map: through the ground after two seconds, and it says so until he does. */
    @Test
    void withoutAWayHeSinksAtOnce() {
        TollerPace pace = new TollerPace(0);
        int tick = 0;
        while (pace.walked(5, 64, 5, 40, false) != TollerPace.Getting.NOWHERE) assertTrue(++tick < 1000);
        assertEquals(TollerPace.NO_WAY_AFTER, tick, 1);
        for (int more = 0; more < 20; more++) assertEquals(TollerPace.Getting.NOWHERE, pace.walked(5, 64, 5, 40, false));
    }

    /** But not over and over: the next time only after half a minute of walking, or as ever after 15 s on one spot. */
    @Test
    void notTwiceRightBehindEachOther() {
        TollerPace pace = new TollerPace(0);
        while (pace.walked(5, 64, 5, 40, false) != TollerPace.Getting.NOWHERE) {}
        pace.forget();
        int tick = 0;
        while (pace.walked(30, 64, 5, 20, false) != TollerPace.Getting.NOWHERE) assertTrue(++tick < 1000);
        assertEquals(TollerPace.SINK_AFTER, tick);
    }

    /** A moment without a way while he walks on is none. */
    @Test
    void aMomentWithoutAWayIsNothing() {
        TollerPace pace = new TollerPace(0);
        for (int tick = 0; tick < 1000; tick++) assertEquals(TollerPace.Getting.ON, pace.walked(tick * SPEED, 64, 5, 200 - tick * SPEED, tick % 40 != 0));
    }
}
