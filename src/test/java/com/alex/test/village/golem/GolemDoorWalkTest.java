package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A golem's way through a door: from the spot before it to the spot behind it, never backwards, never with a jump. */
class GolemDoorWalkTest {

    @Test
    void goesAllTheWayAndNeverBack() {
        for (boolean wide : new boolean[]{true, false}) {
            double end = GolemDoorWalk.length(wide), before = 0;
            assertEquals(0, GolemDoorWalk.ahead(wide, 0));
            for (double t = 0; t <= end; t += 0.05) {
                double now = GolemDoorWalk.ahead(wide, t);
                assertTrue(now >= before - 1e-9, "back at " + t);
                assertTrue(now - before < 3, "jumps at " + t);
                before = now;
            }
            assertEquals(2 * GolemDoorWalk.REACH * 16, GolemDoorWalk.ahead(wide, end), 1e-9);
        }
    }

    /** Low before any of it is under the lintel, upright only once all of it is out: 0.72 blocks is half its width. */
    @Test
    void isLowInTheDoorway() {
        for (boolean wide : new boolean[]{true, false}) {
            double into = GolemDoorWalk.REACH - 0.5 - 0.72, out = GolemDoorWalk.REACH + 0.5 + 0.72;
            assertTrue(GolemDoorWalk.ahead(wide, GolemDoorWalk.lowFrom(wide)) / 16 <= into + 0.05);
            assertTrue(GolemDoorWalk.ahead(wide, GolemDoorWalk.lowTo(wide)) / 16 >= out);
            assertTrue(GolemDoorWalk.opensAt(wide) < GolemDoorWalk.lowFrom(wide));
        }
    }

    @Test
    void itsFeetComeDownWhileItWalks() {
        for (boolean wide : new boolean[]{true, false})
            for (double t : GolemDoorWalk.steps(wide)) assertTrue(t > 0 && t < GolemDoorWalk.length(wide));
    }
}
