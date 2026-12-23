package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CarryStepTest {

    private static final double LENGTH = 62, WALK = LENGTH / 3;

    @Test
    void itGoesThroughThreeWalksWithoutAJump() {
        CarryStep carry = new CarryStep();
        double before = 0;
        for (double t = 0; t < 10 * LENGTH; t += 0.31) {
            double at = carry.follow(t % WALK / WALK, LENGTH);
            assertEquals(t % LENGTH, at, 0.01);
            assertEquals(at, carry.follow(t % WALK / WALK, LENGTH), 1e-9, "asked twice in a frame");
            assertTrue(at >= before && at - before < 0.5 || before > LENGTH - 0.5 && at < 0.5, before + " to " + at);
            before = at;
        }
    }

    @Test
    void aWalkBegunAMomentAgoIsCaughtUpWith() {
        CarryStep carry = new CarryStep();
        assertEquals(0, carry.follow(0.15, LENGTH), 1e-9);
        double before = 0;
        for (double t = 0.15 * WALK; t < 2 * WALK; t += 0.25) {
            double at = carry.follow(t % WALK / WALK, LENGTH);
            assertTrue(at >= before && at - before < 0.4, before + " to " + at);
            before = at;
        }
        assertEquals(carry.follow(0.5, LENGTH) % WALK, 0.5 * WALK, 0.01);
    }

    @Test
    void intoAWalkUnderWayItWaitsForTheNextRound() {
        CarryStep carry = new CarryStep();
        for (double phase = 0.4; phase < 1; phase += 0.02) assertEquals(0, carry.follow(phase, LENGTH));
        assertEquals(0, carry.follow(0.01, LENGTH), 1e-9);
        assertTrue(carry.follow(0.5, LENGTH) > 0.4 * WALK);
    }

    @Test
    void itStaysWhereItIsWhenTheWalkEndsAndThenStandsStill() {
        CarryStep carry = new CarryStep();
        for (double t = 0; t < 30; t += 0.5) carry.follow(t % WALK / WALK, LENGTH);
        double at = carry.follow(Double.NaN, LENGTH);
        assertTrue(at > 29);
        assertTrue(carry.hasStopped(Double.NaN));
        carry.reset();
        assertFalse(carry.hasStopped(Double.NaN));
        assertEquals(0, carry.follow(Double.NaN, LENGTH));
        assertEquals(0, carry.follow(0, LENGTH));
        assertEquals(0.3 * WALK, carry.follow(0.3, LENGTH), 1e-9);
    }
}
