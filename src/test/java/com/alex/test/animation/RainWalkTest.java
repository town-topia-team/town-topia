package com.alex.test.animation;

import com.alex.test.animation.StandStyle.Who;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RainWalkTest {

    private static Who who(long id, boolean tool, boolean wet) { return new Who(id, tool, false, false, false, false, false, wet, false, false); }

    /** Somebody who holds an arm up this half minute. */
    private static long armUp() {
        for (long id = 1; ; id++) if (RainWalk.ARM.equals(RainWalk.kind(who(id, false, true), 0))) return id;
    }

    @Test
    void aThirdJustWalkAndNobodyWithAToolHoldsTheCoat() {
        Set<String> seen = new HashSet<>();
        int plain = 0;
        for (long id = 0; id < 600; id++) {
            String kind = RainWalk.kind(who(id, false, true), 0);
            seen.add(kind);
            if (kind == null) plain++;
            assertNotEquals(RainWalk.HUNCH, RainWalk.kind(who(id, true, true), 0));
        }
        assertEquals(3, seen.size());
        assertTrue(plain > 140 && plain < 260, "" + plain);
    }

    @Test
    void theArmGoesUpInTheRainAndDownUnderARoof() {
        RainWalk walk = new RainWalk();
        long id = armUp();
        double phase = 0;
        int up = -1;
        for (int t = 0; t < 60; t++, phase = (phase + 0.048) % 1) {
            walk.tick(who(id, false, true), 0, phase, true);
            if (walk.clip() != null && up < 0) up = t;
            assertFalse(walk.takeDrop());
        }
        assertEquals(RainWalk.AFTER - 1, up);
        assertEquals(RainWalk.ARM, walk.clip());
        assertTrue(walk.takeAnew());
        assertFalse(walk.takeAnew());
        for (int t = 0; t < 60; t++, phase = (phase + 0.048) % 1) {
            walk.tick(who(id, false, false), 0, phase, true);
            assertNotEquals(RainWalk.ARM, walk.clip());
            if (walk.takeDrop()) {
                assertTrue(t >= RainWalk.BLEND, "arms not yet down");
                assertTrue(t <= RainWalk.BLEND + 2, "let go as soon as they are down, not held still until some step");
                assertNull(walk.clip());
                assertTrue(walk.idle(false));
                return;
            }
        }
        fail("never let go");
    }

    @Test
    void stoppingEndsItAtOnce() {
        RainWalk walk = new RainWalk();
        for (int t = 0; t < 30; t++) walk.tick(who(armUp(), false, true), 0, 0.5, true);
        assertNotNull(walk.clip());
        walk.tick(who(armUp(), false, true), 0, Double.NaN, true);
        assertNull(walk.clip());
        assertFalse(walk.takeDrop());
    }
}
