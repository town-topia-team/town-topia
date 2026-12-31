package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MerchantGazeTest {

    /** Minecraft's number goes to {@code to} 10 degrees a tick, as it does in the game; the furthest his head got. */
    private static float run(MerchantGaze gaze, float from, float to, int ticks) {
        float off = from, most = 0f, last = gaze.yaw(1f);
        for (int t = 0; t < ticks; t++) {
            off += Math.max(-10f, Math.min(10f, to - off));
            gaze.tick(off, 0f);
            float now = gaze.yaw(1f);
            assertTrue(Math.abs(now - last) <= 3.01f, "never faster than 60 degrees a second");
            last = now;
            most = Math.max(most, Math.abs(now));
        }
        return most;
    }

    @Test
    void looksPartOfTheWayAndNoFurtherThanANeck() {
        MerchantGaze gaze = new MerchantGaze();
        run(gaze, 0, 40, 60);
        assertEquals(32f, gaze.yaw(1f), 0.5f);
        run(gaze, 40, 75, 60);
        assertEquals(MerchantGaze.MOST_YAW, gaze.yaw(1f), 0.5f);
    }

    @Test
    void doesNotSetOffAfterSomebodyBehindHim() {
        assertTrue(run(new MerchantGaze(), 0, 170, 60) < 1f);
        assertTrue(run(new MerchantGaze(), 0, -170, 60) < 1f);
    }

    @Test
    void letsGoOfWhoWalksRoundHim() {
        MerchantGaze gaze = new MerchantGaze();
        float most = 0f;
        for (float off = 0f; off < 180f; off += 3f) {
            gaze.tick(off, 0f);
            most = Math.max(most, gaze.yaw(1f));
        }
        assertTrue(most <= MerchantGaze.MOST_YAW + 1f, "most " + most);
        run(gaze, 179, 179, 40);
        assertEquals(0f, gaze.yaw(1f), 0.5f);
        run(gaze, 72, 72, 40);
        assertEquals(0f, gaze.yaw(1f), 0.5f, "not yet: no flicker at the edge");
        run(gaze, 60, 60, 60);
        assertEquals(MerchantGaze.MOST_YAW, gaze.yaw(1f), 0.5f);
    }

    @Test
    void limitsUpAndDown() {
        MerchantGaze gaze = new MerchantGaze();
        for (int t = 0; t < 60; t++) gaze.tick(0f, 40f);
        assertEquals(MerchantGaze.MOST_UP, gaze.pitch(1f), 0.5f);
        for (int t = 0; t < 60; t++) gaze.tick(0f, -40f);
        assertEquals(-MerchantGaze.MOST_DOWN, gaze.pitch(1f), 0.5f);
    }
}
