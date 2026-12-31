package com.alex.test.client.golem;

import com.alex.test.client.golem.GolemGait.Part;
import com.alex.test.client.golem.GolemGait.Pose;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The golem's feet stay where they stand, its knees bend the right way, and nothing jumps. */
class GolemGaitTest {

    private static final double[] SPEEDS = {0.5, 1.0, 1.6, 2.2, 2.8};

    /** The sole's toe end in the golem's own space, by turning the bones the way the game does. */
    private static double[] toe(Pose p, boolean left) {
        double s = left ? -1 : 1;
        Part leg = left ? Part.LEFT_LEG : Part.RIGHT_LEG, shin = left ? Part.LEFT_SHIN : Part.RIGHT_SHIN;
        Part foot = left ? Part.LEFT_FOOT : Part.RIGHT_FOOT;
        double[] v = {s * 4.5, 0, -3};
        v = turned(v, p.turn(foot), new double[]{s * 4.5, 2, -0.5});
        v = turned(v, p.turn(shin), new double[]{s * 4.5, 8, -0.5});
        v = turned(v, p.turn(leg), new double[]{s * 4.5, 15, -0.5});
        v = turned(v, p.turn(Part.HIPS), new double[]{0, 16, 0});
        double[] m = p.shift(Part.HIPS);
        return new double[]{v[0] + m[0], v[1] + m[1], v[2] + m[2]};
    }

    private static double[] turned(double[] v, double[] r, double[] pivot) {
        double x = v[0] - pivot[0], y = v[1] - pivot[1], z = v[2] - pivot[2];
        double c = Math.cos(r[0]), s = Math.sin(r[0]);
        double y1 = y * c - z * s, z1 = y * s + z * c;
        c = Math.cos(r[1]); s = Math.sin(r[1]);
        double x2 = x * c + z1 * s, z2 = -x * s + z1 * c;
        c = Math.cos(r[2]); s = Math.sin(r[2]);
        return new double[]{x2 * c - y1 * s + pivot[0], x2 * s + y1 * c + pivot[1], z2 + pivot[2]};
    }

    @Test
    void aStandingFootStaysOnItsSpot() {
        Pose pose = new Pose();
        for (double limp : new double[]{0, 1}) for (double speed : SPEEDS) for (boolean left : new boolean[]{true, false}) {
            double stride = GolemGait.strideBlocks(speed) * 16;
            double duty = GolemGait.DUTY + (left ? -0.10 : 0.04) * limp;
            double[] first = null;
            for (int i = 1; i < 200; i++) {
                double local = duty * i / 200.0;
                double phase = GolemGait.frac(local + (left ? 0 : 0.5));
                GolemGait.walk(pose, phase, speed, 1, limp, 0);
                double[] at = toe(pose, left);
                at[2] -= stride * local;                         // the golem moved on by this much
                if (first == null) first = at;
                String where = "speed " + speed + " limp " + limp + " left " + left + " at " + local;
                assertTrue(Math.abs(at[2] - first[2]) < 0.35, "slides " + (at[2] - first[2]) + " " + where);
                assertTrue(Math.abs(at[0] - first[0]) < 0.35, "slides sideways " + (at[0] - first[0]) + " " + where);
                assertTrue(Math.abs(at[1]) < 0.35, "off the ground " + at[1] + " " + where);
            }
        }
    }

    @Test
    void kneesNeverBendBackward() {
        Pose pose = new Pose();
        for (double speed : SPEEDS) for (int i = 0; i < 400; i++) {
            GolemGait.walk(pose, i / 400.0, speed, 1, i % 2, 0);
            assertTrue(pose.turn(Part.LEFT_SHIN)[0] <= 1e-6 && pose.turn(Part.LEFT_SHIN)[0] > -1.9);
            assertTrue(pose.turn(Part.RIGHT_SHIN)[0] <= 1e-6 && pose.turn(Part.RIGHT_SHIN)[0] > -1.9);
        }
    }

    @Test
    void nothingJumpsBetweenFrames() {
        Pose a = new Pose(), b = new Pose();
        for (double limp : new double[]{0, 1}) for (double speed : SPEEDS) for (int i = 0; i < 500; i++) {
            GolemGait.walk(a, i / 500.0, speed, 1, limp, 0);
            GolemGait.walk(b, GolemGait.frac((i + 1) / 500.0), speed, 1, limp, 0);
            for (Part part : Part.values()) for (int k = 0; k < 3; k++) {
                double turn = Math.abs(a.turn(part)[k] - b.turn(part)[k]);
                double shift = Math.abs(a.shift(part)[k] - b.shift(part)[k]);
                assertTrue(turn < 0.05, part + " axis " + k + " turns " + turn + " at " + i + " speed " + speed + " limp " + limp);
                assertTrue(shift < 0.12, part + " axis " + k + " moves " + shift + " at " + i + " speed " + speed);
            }
        }
    }

    /** Setting off, stopping and ducking come in over a few ticks: no knee may pop on the way. */
    @Test
    void settingOffAndDuckingAreSmooth() {
        Pose a = new Pose(), b = new Pose();
        for (double phase = 0; phase < 1; phase += 0.05) for (int i = 0; i < 100; i++) {
            double from = GolemGait.smooth(i / 100.0), to = GolemGait.smooth((i + 1) / 100.0);
            GolemGait.walk(a, phase, 1.6, from, 0, 0);
            GolemGait.walk(b, phase, 1.6, to, 0, 0);
            near(a, b, "setting off " + i + " phase " + phase);
            GolemGait.walk(a, 0, 0, 0, 0, 5.6 * from);
            GolemGait.walk(b, 0, 0, 0, 0, 5.6 * to);
            near(a, b, "ducking " + i);
        }
    }

    private static void near(Pose a, Pose b, String where) {
        for (Part part : Part.values()) for (int k = 0; k < 3; k++)
            assertTrue(Math.abs(a.turn(part)[k] - b.turn(part)[k]) < 0.06, part + " axis " + k + " turns "
                    + Math.abs(a.turn(part)[k] - b.turn(part)[k]) + " " + where);
    }

    @Test
    void lettingGoOfAHeldMoveNeverJumps() {
        GolemClip.Track[] turns = new GolemClip.Track[Part.values().length], shifts = new GolemClip.Track[Part.values().length];
        turns[Part.HEAD.ordinal()] = new GolemClip.Track(new double[]{0, 1, 2, 3, 4}, new double[]{0, 0, 0, 0.5, 0, 0, 0.9, 0, 0, 0.5, 0, 0, 0, 0, 0});
        GolemClip clip = new GolemClip("test", 4, false, 1, 3, true, 0, null, turns, shifts, null);
        for (double released : new double[]{0.3, 1, 1.4, 2, 2.9, 3, 7.7}) {
            double before = 0;
            for (double t = 0; t < 12; t += 0.01) {
                Pose pose = new Pose();
                clip.lay(pose, t, released, 1);
                double now = pose.turn(Part.HEAD)[0];
                assertTrue(Math.abs(now - before) < 0.05, "jumps " + (now - before) + " at " + t + " let go at " + released);
                before = now;
            }
            assertTrue(clip.over(Math.max(released, 1) + 1.01, released), "over a second after it is let go at " + released);
        }
    }

    @Test
    void standingIsTheRestPose() {
        Pose pose = new Pose();
        GolemGait.walk(pose, 0.3, 2, 0, 0, 0);
        for (double[] t : pose.turn) for (double v : t) assertTrue(v == 0);
    }
}
