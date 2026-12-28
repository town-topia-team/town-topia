package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GreetingTest {

    /** Runs one with the other standing still {@code off} degrees to the right; returns {when the move begins, how far off then, when it is over}. */
    private static float[] run(Greeting greeting, float off) {
        float began = -1, then = 0;
        for (int tick = 1; tick < 400; tick++) {
            off -= greeting.tick(off, false);
            if (greeting.begins()) {
                assertEquals(-1, began, "it begins once");
                began = tick;
                then = off;
            }
            if (greeting.phase() == Greeting.Phase.OVER) return new float[]{began, then, tick, off};
        }
        return fail("never over");
    }

    @Test
    void itFacesThemBeforeTheMoveBegins() {
        for (float off = -180; off <= 180; off += 7.5f) {
            float[] ran = run(Greeting.onTheSpot(40, 14, true, false, false), off);
            assertTrue(Math.abs(ran[1]) <= Greeting.FACES + 0.01f, off + " degrees: still " + ran[1] + " off when it begins");
            assertTrue(ran[0] >= Greeting.FIND && ran[0] <= Greeting.FIND + 24, off + " degrees: begins at " + ran[0]);
            assertEquals(0, ran[3], 3.01f, "the last few degrees come during the move");
        }
    }

    @Test
    void goneInAMomentItDoesNotWaitForTheWholeTurn() {
        for (float off = -180; off <= 180; off += 7.5f) {
            float[] ran = run(Greeting.onTheSpot(40, 14, true, false, true), off);
            assertTrue(ran[0] <= Greeting.FIND_QUICK + Greeting.TURN_QUICK + 1, off + " degrees: begins at " + ran[0]);
            assertEquals(0, ran[3], 3.01f, off + " degrees");
        }
    }

    @Test
    void onlyALookHoldsNothingUp() {
        Greeting look = Greeting.look(30);
        for (int tick = 0; tick < 30; tick++) {
            assertFalse(look.holds() || look.beforeMove() || look.begins());
            assertEquals(0, look.tick(80, false));
        }
        assertEquals(Greeting.Phase.OVER, look.phase());
    }

    @Test
    void theMoveLastsAsLongAsItsOwnPaceSays() {
        Greeting greeting = Greeting.passing(47, 14, false);
        while (!greeting.begins()) greeting.tick(0, false);
        greeting.lasts(20);
        int ticks = 0;
        while (greeting.phase() == Greeting.Phase.MOVE) {
            greeting.tick(0, false);
            ticks++;
        }
        assertEquals(20, ticks);
    }

    @Test
    void theEyesFindThemFirst() {
        Greeting greeting = Greeting.onTheSpot(40, 14, true, false, false);
        for (int tick = 1; tick < Greeting.FIND; tick++) assertEquals(0, greeting.tick(90, false), "the body waits for the head");
    }

    @Test
    void startledItBeginsAtOnceAndTurnsMeanwhile() {
        Greeting greeting = Greeting.onTheSpot(54, 14, true, true, false);
        assertTrue(greeting.tick(170, false) > 0);
        assertTrue(greeting.begins());
        assertTrue(greeting.tick(160, false) > 0);
    }

    @Test
    void overTheShoulderAndInPassingTheBodyStays() {
        for (Greeting greeting : new Greeting[]{Greeting.onTheSpot(54, 14, false, false, false), Greeting.passing(39, 14, false)})
            for (int tick = 0; tick < 100; tick++) assertEquals(0, greeting.tick(130, false));
        assertFalse(Greeting.passing(39, 14, false).holds(), "it walks on");
    }

    @Test
    void walkingOffWaitsForTheMoveAndNotForTheLastLook() {
        Greeting greeting = Greeting.onTheSpot(40, 14, true, false, false);
        while (greeting.phase() != Greeting.Phase.LINGER) {
            assertTrue(greeting.holds());
            greeting.tick(0, false);
        }
        assertFalse(greeting.holds());
        assertNotEquals(Greeting.Phase.OVER, greeting.phase());
    }

    @Test
    void aWaveGoesOnUntilItsHandIsDown() {
        Greeting greeting = Greeting.onTheSpot(0, 14, true, false, false);
        for (int tick = 0; tick < 60; tick++) greeting.tick(0, tick > Greeting.FIND - 2);
        assertEquals(Greeting.Phase.MOVE, greeting.phase());
        greeting.tick(0, false);
        assertEquals(Greeting.Phase.LINGER, greeting.phase());
    }

    @Test
    void itGoesAfterThemButNotForEverySmallStep() {
        Greeting greeting = Greeting.onTheSpot(200, 14, true, false, false);
        for (int tick = 0; tick < 20; tick++) greeting.tick(0, false);
        assertEquals(0, greeting.tick(9, false));
        assertTrue(greeting.tick(25, false) > 0);
        assertTrue(greeting.tick(-25, false) < 0);
    }
}
