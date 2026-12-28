package com.alex.test.village.villagers.cook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A cook whose walk ended beside the tile he works from, as the last cook still stood on it. */
class LastStepTest {

    private final LastStep step = new LastStep();

    @Test
    void heStepsUpOnceTheTileIsFree() {
        assertFalse(step.askAgain(true, false), "somebody still stands on it");
        assertFalse(step.askAgain(true, false));
        assertTrue(step.askAgain(true, true));
    }

    @Test
    void aWalkUnderWayIsLeftAlone() {
        assertFalse(step.askAgain(false, true));
        assertTrue(step.askAgain(true, true), "asking too early did not use up a try");
    }

    @Test
    void heNeverAsksForEver() {
        int asked = 0;
        for (int tick = 0; tick < 10_000; tick++) if (step.askAgain(true, true)) asked++;
        assertEquals(LastStep.TRIES, asked);
    }

    @Test
    void theNextWalkStartsAfresh() {
        while (step.askAgain(true, true)) { }
        step.setOff();
        assertTrue(step.askAgain(true, true));
    }
}
