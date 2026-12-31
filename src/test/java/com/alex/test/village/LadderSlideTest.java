package com.alex.test.village;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Nobody steers it: it gets to the limit and stays there. */
class LadderSlideTest {

    /** Minecraft's own way with a speed after each move: gravity, then a little drag. */
    private static double after(double speed) {
        return (speed - 0.08) * 0.98;
    }

    @Test
    void fromAStandItComesToTheLimitAndStaysThere() {
        double speed = 0, down = 0;
        for (int tick = 0; tick < 100; tick++) {
            speed = LadderSlide.held(speed);
            assertTrue(speed >= LadderSlide.LIMIT);
            if (tick >= 3) assertEquals(LadderSlide.LIMIT, speed, 1e-9);
            down -= speed;
            speed = after(speed);
        }
        assertEquals(100 * 0.15, down, 0.4);
    }

    @Test
    void aFallIsCaughtAtOnce() {
        assertEquals(LadderSlide.LIMIT, LadderSlide.held(-1.2), 1e-9);
    }

    @Test
    void whatIsSlowerOrGoesUpIsLeftAlone() {
        for (double speed : new double[]{0.42, 0.2, 0.12, 0, -0.0784, -0.12, -0.15}) assertEquals(speed, LadderSlide.held(speed), 0);
    }
}
