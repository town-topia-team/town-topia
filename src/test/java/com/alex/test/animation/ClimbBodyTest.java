package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Climbing a ladder: hands on rungs, no limb without a number, on and off without a jump. */
class ClimbBodyTest {

    private static ClimbState.Ladder ladder() {
        ClimbState.Ladder l = new ClimbState.Ladder();
        l.at(0, -1, 8, 8);
        l.low = 2;
        l.high = 40 * 16 - 2;
        return l;
    }

    private static ClimbState.Tick tick(double y, float yaw, ClimbState.Ladder ladder) {
        ClimbState.Tick t = new ClimbState.Tick();
        t.x = 8.5;
        t.y = y;
        t.z = 8.5;
        t.yaw = yaw;
        t.ladder = ladder;
        t.onGround = ladder == null;
        return t;
    }

    @Test
    void aHandHoldsOneRungWhileHeGoesPastIt() {
        double[] lift = new double[1];
        int held = 0;
        double on = Double.NaN;
        int rungs = 0;
        for (double feet = 100; feet < 200; feet += 0.25) {
            double at = ClimbBody.grip(feet, ClimbBody.ROUND, 0, ClimbBody.HAND_TOP, ClimbBody.HAND_ON, 0f, lift);
            if (lift[0] > 0) {
                on = Double.NaN;
                continue;
            }
            held++;
            if (Double.isNaN(on)) rungs++;
            else assertEquals(on, at, 1e-6, "the same rung till he lets go, at " + feet);
            on = at;
            assertEquals(ClimbBody.rung(at), at, 1e-6, "on a rung at " + feet);
            assertTrue(at - feet <= ClimbBody.HAND_TOP + 2.01 && at - feet >= ClimbBody.HAND_TOP - ClimbBody.ROUND * ClimbBody.HAND_ON - 2.01, "in reach at " + feet);
        }
        assertTrue(held > 100);
        assertTrue(rungs >= 4 && rungs <= 6, "one grip a round: " + rungs);
    }

    @Test
    void standingStillEveryHandIsOnARung() {
        double[] lift = new double[1];
        for (double feet = -300; feet < 300; feet += 0.7) {
            double at = ClimbBody.grip(feet, ClimbBody.ROUND, 12, ClimbBody.HAND_TOP, ClimbBody.HAND_ON, 1f, lift);
            assertEquals(ClimbBody.rung(at), at, 1e-6);
            assertEquals(0, lift[0], 1e-9);
        }
    }

    @Test
    void everyPoseHasNumbersAndFoldsTheRightWay() {
        Random r = new Random(7);
        ClimbBody.In in = new ClimbBody.In();
        ClimbBody.Out o = new ClimbBody.Out();
        float[] turn = new float[3];
        for (int i = 0; i < 200_000; i++) {
            in.u = r.nextFloat();
            in.side = r.nextInt(3) - 1;
            in.feet = r.nextDouble() * 4000 - 1000;
            in.along = r.nextDouble() * 64;
            in.from = 16;
            in.to = 16 + 16 * (1 + r.nextInt(3));
            in.wall = r.nextFloat() * 24 - 4;
            in.turn = (r.nextFloat() - 0.5f) * 6.4f;
            in.low = in.feet - r.nextInt(40);
            in.high = in.feet + r.nextInt(48);
            in.size = r.nextBoolean() ? 1f : 0.6f;
            in.going = r.nextFloat() * 2 - 1;
            in.still = r.nextFloat();
            in.rush = r.nextFloat();
            in.open = r.nextFloat();
            in.shut = r.nextFloat();
            in.lid = r.nextFloat() * 40;
            in.busy = r.nextFloat();
            in.load = r.nextFloat();
            in.hurt = r.nextFloat();
            in.falls = r.nextFloat();
            in.talk = r.nextFloat();
            in.chest = r.nextFloat() * 1.2f - 0.6f;
            in.gaze = r.nextFloat() * 3 - 1.5f;
            in.time = r.nextDouble() * 1e5;
            in.seed = r.nextInt(65536);
            ClimbBody.pose(in, o);
            for (float[] q : new float[][] {o.hips, o.look, o.arm[0], o.arm[1], o.leg[0], o.leg[1]}) {
                assertEquals(1, Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]), 0.01);
                turn[0] = r.nextFloat() * 6 - 3;
                turn[1] = r.nextFloat() * 6 - 3;
                turn[2] = r.nextFloat() * 6 - 3;
                ClimbBody.blend(turn, q, r.nextFloat());
                assertTrue(Float.isFinite(turn[0] + turn[1] + turn[2]));
            }
            assertTrue(Float.isFinite(o.bodyX + o.bodyY + o.bodyZ + o.bodyTurn + o.head + o.body));
            for (int k = 0; k < 2; k++) {
                assertTrue(o.elbow[k] >= 0 && o.elbow[k] < 2.5 && o.knee[k] <= 0 && o.knee[k] > -2.5);
                assertTrue(o.armOn[k] >= 0 && o.armOn[k] <= 1.0001 && o.legOn[k] >= 0 && o.legOn[k] <= 1.0001);
            }
        }
    }

    @Test
    void aTurnKeptAsAnglesIsTheSameTurn() {
        Random r = new Random(3);
        for (int i = 0; i < 20_000; i++) {
            float[] q = new float[4], a = new float[3], back = {0, 0, 0};
            ClimbBody.turn(q, r.nextFloat() * 6 - 3, r.nextInt(4) == 0 ? (float) (Math.PI / 2) : r.nextFloat() * 6 - 3, r.nextFloat() * 6 - 3);
            ClimbBody.angles(q, a);
            System.arraycopy(a, 0, back, 0, 3);
            // all of nothing further: blending to itself must stay where it is
            ClimbBody.blend(back, q, 0.5f);
            float[] v = {0.3f, -0.9f, 0.5f}, w = v.clone(), p = new float[4];
            ClimbBody.rotate(q, v);
            float sx = (float) Math.sin(back[0] / 2), cx = (float) Math.cos(back[0] / 2), sy = (float) Math.sin(back[1] / 2), cy = (float) Math.cos(back[1] / 2),
                    sz = (float) Math.sin(back[2] / 2), cz = (float) Math.cos(back[2] / 2);
            p[0] = sx * cy * cz - cx * sy * sz;
            p[1] = cx * sy * cz + sx * cy * sz;
            p[2] = cx * cy * sz - sx * sy * cz;
            p[3] = cx * cy * cz + sx * sy * sz;
            ClimbBody.rotate(p, w);
            for (int c = 0; c < 3; c++) assertEquals(v[c], w[c], 0.01);
        }
    }

    @Test
    void onAndOffEasesAndEndsWithNothing() {
        ClimbState s = new ClimbState();
        ClimbBody.In in = new ClimbBody.In();
        ClimbState.Ladder l = ladder();
        s.tick(tick(1, 180, null));
        assertTrue(s.idle());
        float before = 0;
        for (int i = 0; i < 12; i++) {
            s.tick(tick(1 + i * 0.12, 180, l));
            assertTrue(s.frame(1f, 8.5, 1 + i * 0.12, 8.5, 1f, 0, 0, in));
            assertTrue(in.u - before <= 0.18 && in.u >= before);
            before = in.u;
        }
        assertEquals(1f, in.u);
        assertTrue(s.holds());
        assertEquals(7.2f, in.wall, 1e-3);
        for (int i = 0; i < 8; i++) s.tick(tick(2.4, 180, null));
        assertTrue(s.idle());
        assertFalse(s.frame(1f, 8.5, 2.4, 8.5, 1f, 0, 0, in));
    }

    @Test
    void walkingUpToItHeTakesHoldFromTheSideHeComesFrom() {
        for (int from = -1; from <= 1; from += 2) {
            ClimbState s = new ClimbState();
            ClimbBody.In in = new ClimbBody.In();
            ClimbState.Ladder l = ladder();
            for (int i = 0; i < 10; i++) s.tick(tick(4, 180, l));
            for (int i = 0; i < 12; i++) s.tick(tick(4, 180, null));
            assertTrue(s.idle());
            // the wall is to the north, so east is his right
            for (int i = 100; i >= 0; i--) s.walks(8.5 + from * (0.1 + i * 0.1), 1, 8.5, 180);
            s.tick(tick(1.12, 180, l));
            s.frame(1f, 8.5, 1.12, 8.5, 1f, 0, 0, in);
            assertEquals(from, in.side, 1e-3);
            assertTrue(in.u > 0 && in.u < 0.2f, "a fresh start");
        }
    }

    @Test
    void betweenTwoTicksHeIsBetweenThem() {
        ClimbState s = new ClimbState();
        ClimbBody.In in = new ClimbBody.In();
        ClimbState.Ladder l = ladder();
        s.tick(tick(2, 180, l));
        s.tick(tick(2.12, 180, l));
        s.frame(0f, 8.5, 2, 8.5, 1f, 0, 0, in);
        float a = in.u;
        s.frame(1f, 8.5, 2.12, 8.5, 1f, 0, 0, in);
        float b = in.u;
        s.frame(0.5f, 8.5, 2.06, 8.5, 1f, 0, 0, in);
        assertTrue(b > a);
        assertEquals((a + b) / 2, in.u, 1e-4);
        assertEquals(2.06 * 16, in.feet, 1e-3);
    }

    @Test
    void offItsLowerEndHeFallsButASmallStepDownIsNone() {
        for (double drop : new double[] {0.3, 6}) {
            ClimbState s = new ClimbState();
            ClimbBody.In in = new ClimbBody.In();
            ClimbState.Ladder l = ladder();
            double y = 10, v = 0.15;
            for (int i = 0; i < 10; i++) s.tick(tick(y, 180, l));
            boolean fell = false;
            double floor = y - drop;
            while (y > floor) {
                v += 0.08;
                y = Math.max(floor, y - v);
                ClimbState.Tick t = tick(y, 180, null);
                t.onGround = y <= floor;
                s.tick(t);
                s.frame(1f, 8.5, y, 8.5, 1f, 0, 0, in);
                fell |= in.falls > 0;
            }
            assertEquals(drop > 1, fell);
        }
    }

    @Test
    void comingOverTheTopHeTurnsTheShortWay() {
        ClimbState s = new ClimbState();
        ClimbBody.In in = new ClimbBody.In();
        ClimbState.Ladder l = ladder();
        float[] yaws = {360, 360, 315, 270, 225, 180, 180, 180, 180, 180};
        s.tick(tick(4, 360, null));
        for (int i = 0; i < yaws.length; i++) {
            s.tick(tick(4 - i * 0.12, yaws[i], l));
            s.frame(1f, 8.5, 4, 8.5, 1f, 0, 0, in);
            assertEquals(Math.sin(Math.toRadians(yaws[i] - 180)), Math.sin(in.turn), 1e-3);
            assertTrue(Math.abs(in.turn) < 3.2, "turned " + in.turn);
        }
        assertEquals(0, in.turn, 1e-3);
    }

    @Test
    void talkedToHeTurnsHisChestAndHoldsOn() {
        ClimbState s = new ClimbState();
        ClimbBody.In in = new ClimbBody.In();
        ClimbBody.Out o = new ClimbBody.Out();
        ClimbState.Ladder l = ladder();
        for (int i = 0; i < 40; i++) s.tick(tick(2, i < 12 ? 180 : 90, l));
        s.frame(1f, 8.5, 2, 8.5, 1f, 0, 0, in);
        assertEquals(1f, in.talk);
        assertTrue(in.chest > 0.5f && in.gaze > 1f, "to his left: " + in.chest + " " + in.gaze);
        ClimbBody.pose(in, o);
        assertTrue(o.armOn[0] < 0.05f && o.armOn[1] > 0.9f, "the near hand is free, the other holds");
    }

    @Test
    void aLadderTakenAwayLetsHimFallAndLand() {
        ClimbState s = new ClimbState();
        ClimbBody.In in = new ClimbBody.In();
        ClimbState.Ladder l = ladder();
        double y = 10, v = 0;
        for (int i = 0; i < 10; i++) s.tick(tick(y, 180, l));
        boolean fell = false;
        while (y > 0) {
            v += 0.08;
            y = Math.max(0, y - v);
            ClimbState.Tick t = tick(y, 180, null);
            t.onGround = y <= 0;
            t.broken = true;
            s.tick(t);
            s.frame(1f, 8.5, y, 8.5, 1f, 0, 0, in);
            fell |= in.falls >= 1f && in.u >= 1f;
        }
        assertTrue(fell);
        for (int i = 0; i < 10; i++) s.tick(tick(0, 180, null));
        assertTrue(s.idle());
    }
}
