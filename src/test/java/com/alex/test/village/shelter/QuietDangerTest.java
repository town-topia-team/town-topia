package com.alex.test.village.shelter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuietDangerTest {

    private static final int QUIET = QuietDanger.QUIET_TICKS;

    @Test
    void quietAfterStandingStillLongEnough() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 100);
        danger.look(0.4, 64, 0.2, 0, false, 100 + QUIET - 1);
        assertFalse(danger.isQuiet(100 + QUIET - 1));
        assertTrue(danger.isQuiet(100 + QUIET));
    }

    @Test
    void movingStartsTheCountAgain() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        danger.look(3, 64, 0, 0, false, QUIET);
        assertFalse(danger.isQuiet(QUIET));
        assertTrue(danger.isQuiet(2L * QUIET));
    }

    @Test
    void slowCreepingIsMoving() {
        QuietDanger danger = new QuietDanger(0, 64, 0, 0, 0);
        for (int t = 20; t <= QUIET; t += 20) danger.look(t * 0.01, 64, 0, 0, false, t);
        assertFalse(danger.isQuiet(QUIET));
    }

    @Test
    void hittingOrAimingAtSomebodyStartsTheCountAgain() {
        QuietDanger hit = new QuietDanger(0, 64, 0, 5, 0);
        hit.look(0, 64, 0, 9, false, QUIET);
        assertFalse(hit.isQuiet(QUIET));

        QuietDanger aiming = new QuietDanger(0, 64, 0, 0, 0);
        aiming.look(0, 64, 0, 0, true, QUIET);
        assertFalse(aiming.isQuiet(QUIET));

        QuietDanger hurt = new QuietDanger(0, 64, 0, 0, 0);
        hurt.hurtSomeone(QUIET);
        assertFalse(hurt.isQuiet(QUIET));
    }
}
