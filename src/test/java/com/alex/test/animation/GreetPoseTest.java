package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GreetPoseTest {

    @Test
    void oneFootAfterTheOther() {
        for (float phase = 0; phase < 6; phase += 0.05f)
            assertEquals(0, GreetPose.lift(phase, false) * GreetPose.lift(phase, true), 1e-6, "both up at " + phase);
        assertEquals(1, GreetPose.lift(0.5f, false), 1e-3);
        assertEquals(1, GreetPose.lift(1.5f, true), 1e-3);
        assertEquals(1, GreetPose.lift(2.5f, false), 1e-3);
    }

    @Test
    void whatIsLaidOverComesAndGoesWithoutAJump() {
        GreetPose pose = new GreetPose();
        assertTrue(pose.still());
        for (int tick = 0; tick < 200; tick++) {
            boolean on = tick < 60;
            pose.tick(on ? 30 : 0, on ? 38 : 0, on && tick < 20 ? 11 : 0);
            assertTrue(Math.abs(pose.chest - pose.chestBefore) <= 9.01f && Math.abs(pose.arm - pose.armBefore) <= 9.01f);
            assertTrue(Math.abs(pose.steps - pose.stepsBefore) <= 0.61f);
        }
        assertTrue(pose.still(), "all of it gone in the end");
    }

    @Test
    void theChestGoesNoFurtherThanItMay() {
        assertEquals(0, GreetPose.chestFor(5, false));
        assertEquals(GreetPose.CHEST_MOST, GreetPose.chestFor(120, false));
        assertEquals(-GreetPose.CHEST_TABLE, GreetPose.chestFor(-85, true));
        // On a chair chest and head together reach whoever it greets there (NoticePlayers.SEATED_TURN).
        assertTrue(GreetPose.chestFor(85, false) + HeadTurn.MOST_YAW >= 85);
    }

    @Test
    void anArmAtTheSideStaysThere() {
        assertEquals(0, GreetPose.share(10));
        assertEquals(1, GreetPose.share(90), 1e-3);
        assertTrue(GreetPose.share(175) < 0.35f);
    }
}
