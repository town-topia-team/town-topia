package com.alex.test.village.shelter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuietDangerTest {

    private static final int QUIET = QuietDanger.QUIET_TICKS;
    private static final QuietDanger.Body AWAKE = QuietDanger.Body.AWAKE;
    private static final QuietDanger.Body RESTING = QuietDanger.Body.RESTING;
    private static final QuietDanger.Body FROZEN = QuietDanger.Body.FROZEN;

    /** Looks once a second, as the village does, at one standing at 0 64 0: after {@code from}, up to {@code to}. */
    private static void watch(QuietDanger danger, QuietDanger.Body body, long from, long to) {
        for (long t = from + 20; t <= to; t += 20) danger.look(0, 64, 0, 0, false, body, t);
    }

    @Test
    void quietAfterStandingStillLongEnough() {
        QuietDanger danger = new QuietDanger(0.4, 64, 0.2, 0, 100);
        watch(danger, AWAKE, 100, 100 + QUIET - 20);
        assertFalse(danger.isQuiet(100 + QUIET - 20));
        watch(danger, AWAKE, 100 + QUIET - 20, 100 + QUIET);
        assertTrue(danger.isQuiet(100 + QUIET));
    }

    /** No player near: Minecraft lets a healthy monster stand about, so that says nothing. */
    @Test
    void restingFarFromPlayersIsNotBeingStuck() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        watch(danger, RESTING, 0, 20L * QUIET);
        assertFalse(danger.isQuiet(20L * QUIET));
        // The player comes near: only now does its standing still count.
        watch(danger, AWAKE, 20L * QUIET, 21L * QUIET - 20);
        assertFalse(danger.isQuiet(21L * QUIET - 20));
        watch(danger, AWAKE, 21L * QUIET - 20, 21L * QUIET);
        assertTrue(danger.isQuiet(21L * QUIET));
    }

    @Test
    void oneFoundStuckStaysSoWhenThePlayerLeaves() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        watch(danger, AWAKE, 0, QUIET);
        watch(danger, RESTING, QUIET, 3L * QUIET);
        assertTrue(danger.isQuiet(3L * QUIET));
        danger.look(3, 64, 0, 0, false, RESTING, 3L * QUIET + 20);
        assertFalse(danger.isQuiet(3L * QUIET + 20));
    }

    @Test
    void frozenIsHarmlessOnlyUntilItWakes() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        watch(danger, FROZEN, 0, QUIET);
        assertTrue(danger.isQuiet(QUIET));
        danger.look(0, 64, 0, 0, false, RESTING, QUIET + 20);
        assertFalse(danger.isQuiet(QUIET + 20));
    }

    @Test
    void timeNobodyWatchedDoesNotCount() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        danger.look(0, 64, 0, 0, false, AWAKE, 5L * QUIET);
        assertFalse(danger.isQuiet(5L * QUIET));
    }

    @Test
    void whatItsBodyIsDoing() {
        assertEquals(AWAKE, QuietDanger.Body.of(true, true, 0));
        assertEquals(AWAKE, QuietDanger.Body.of(true, true, 99));
        assertEquals(RESTING, QuietDanger.Body.of(true, true, 100));
        assertEquals(FROZEN, QuietDanger.Body.of(true, false, 100));
        assertEquals(FROZEN, QuietDanger.Body.of(false, true, 0));
    }

    @Test
    void clearAreaIsFourBlocksRoundOnItsOwnFloor() {
        assertTrue(QuietDanger.inClearArea(4, 2, -4));
        assertFalse(QuietDanger.inClearArea(5, 0, 0));
        assertFalse(QuietDanger.inClearArea(0, -3, 0));
        assertFalse(QuietDanger.inClearArea(0, 0, -5));
    }

    @Test
    void movingStartsTheCountAgain() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        watch(danger, AWAKE, 0, QUIET - 20);
        danger.look(3, 64, 0, 0, false, AWAKE, QUIET);
        assertFalse(danger.isQuiet(QUIET));
        assertTrue(danger.isQuiet(2L * QUIET));
    }

    @Test
    void slowCreepingIsMoving() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        for (int t = 20; t <= QUIET; t += 20) danger.look(t * 0.01, 64, 0, 0, false, AWAKE, t);
        assertFalse(danger.isQuiet(QUIET));
    }

    @Test
    void hittingOrAimingAtSomebodyStartsTheCountAgain() {
        QuietDanger hit = new QuietDanger(0, 64, 0, 0, 0);
        watch(hit, AWAKE, 0, QUIET - 20);
        hit.look(0, 64, 0, 9, false, AWAKE, QUIET);
        assertFalse(hit.isQuiet(QUIET));

        QuietDanger aiming = new QuietDanger(0, 64, 0, 0, 0);
        watch(aiming, AWAKE, 0, QUIET - 20);
        aiming.look(0, 64, 0, 0, true, AWAKE, QUIET);
        assertFalse(aiming.isQuiet(QUIET));

        QuietDanger hurt = new QuietDanger(0, 64, 0, 0, 0);
        hurt.hurtSomeone(QUIET);
        assertFalse(hurt.isQuiet(QUIET));
    }
}
