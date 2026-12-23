package com.alex.test.village.social;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How two who talk too near to each other step apart. */
class TalkRoomTest {

    @Test
    void bothStepBackTheSame() {
        assertArrayEquals(new double[] {0.35, 0.35}, TalkRoom.share(1.0, 9, 9), 1e-9);
        assertArrayEquals(new double[] {0.4, 0.4}, TalkRoom.share(0.9, 0.8, 0.8), 1e-9);
    }

    @Test
    void whoHasRoomDoesTheRest() {
        assertArrayEquals(new double[] {0, 0.7}, TalkRoom.share(1.0, 0, 0.7), 1e-9);
        assertArrayEquals(new double[] {0.6, 0.1}, TalkRoom.share(1.0, 0.7, 0.1), 1e-9);
    }

    @Test
    void notForNothing() {
        assertNull(TalkRoom.share(1.35, 1, 1));             // well as it is
        assertNull(TalkRoom.share(2.2, 1, 1));
        assertNull(TalkRoom.share(1.0, 0, 0));              // a corridor
        assertNull(TalkRoom.share(0.9, 0.2, 0.2));          // still too near after it
    }

    @Test
    void neverLeftTooNearNorTooFar() {
        for (double apart = 0.5; apart < 1.35; apart += 0.05) for (double a = 0; a <= 1.2; a += 0.05) for (double b = 0; b <= 1.2; b += 0.05) {
            double[] ways = TalkRoom.share(apart, a, b);
            if (ways == null) {
                assertTrue(apart + a + b < 1.38);
                continue;
            }
            assertNotNull(ways);
            assertTrue(ways[0] >= 0 && ways[0] <= a + 1e-9 && ways[1] >= 0 && ways[1] <= b + 1e-9);
            double now = apart + ways[0] + ways[1];
            assertTrue(!TalkRoom.isClose(now) && now <= 1.75, "" + now);
        }
    }
}
