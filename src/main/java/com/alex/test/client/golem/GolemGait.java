package com.alex.test.client.golem;

/**
 * How the iron golem walks: not a clip but worked out from the ground it covers, so a planted foot stays where it is
 * at any speed. No Minecraft types (JUnit, and the offline pictures in tools/golem use it too).
 *
 * <p>Space: the drawn model's own, in model pixels (16 to a block): y up, front is -z, the golem's right is +x.
 * Turns are radians as GeckoLib applies them (z, then y, then x): a positive x turn swings a hanging limb forward
 * and tips a face up.
 */
public final class GolemGait {

    /** The bones a pose moves; the names are the geo file's. */
    public enum Part {
        HIPS("hips"), BODY("body"), HEAD("head"),
        RIGHT_ARM("right_arm"), RIGHT_FOREARM("right_forearm"), RIGHT_HAND("right_hand"), RIGHT_FINGERS("right_fingers"),
        LEFT_ARM("left_arm"), LEFT_FOREARM("left_forearm"), LEFT_HAND("left_hand"), LEFT_FINGERS("left_fingers"),
        RIGHT_LEG("right_leg"), RIGHT_SHIN("right_shin"), RIGHT_FOOT("right_foot"),
        LEFT_LEG("left_leg"), LEFT_SHIN("left_shin"), LEFT_FOOT("left_foot");

        public final String bone;

        Part(String bone) {
            this.bone = bone;
        }
    }

    /** Turn (x, y, z) and shift (x, y, z) of every part; reused from frame to frame. */
    public static final class Pose {
        public final double[][] turn = new double[Part.values().length][3];
        public final double[][] shift = new double[Part.values().length][3];

        double[] turn(Part part) {
            return turn[part.ordinal()];
        }

        double[] shift(Part part) {
            return shift[part.ordinal()];
        }

        void clear() {
            for (double[] t : turn) java.util.Arrays.fill(t, 0);
            for (double[] s : shift) java.util.Arrays.fill(s, 0);
        }
    }

    // The body, from the geo file.
    static final double HIP_SIDE = 4.5, HIP_Y = 15, HIPS_PIVOT_Y = 16, LEG_Z = -0.5, ANKLE_Y = 2;
    static final double THIGH = 7, SHIN = 6;
    /** Kept back from a dead straight leg while it moves. */
    private static final double SPARE = 0.3;
    /** Ankle to toe tip: the foot rolls over its toes at the end of a step. */
    private static final double TOE = 2.5;
    /** Share of a full stride a foot stands on the ground. */
    static final double DUTY = 0.56;

    private GolemGait() {}

    /** How far a foot carries the body in one stand, in pixels, at a walking speed in blocks a second. */
    public static double stance(double blocksPerSecond) {
        return clamp(5.5 + 5.6 * blocksPerSecond, 6, 18);
    }

    /** Blocks covered in one full stride (both feet) at that speed: what the caller divides the way by. */
    public static double strideBlocks(double blocksPerSecond) {
        return stance(blocksPerSecond) / DUTY / 16.0;
    }

    /**
     * The walking pose.
     *
     * @param phase  0 to 1 over a full stride; the left foot lands at 0, the right one at a half
     * @param speed  blocks a second, for the length of the steps
     * @param weight 0 standing to 1 walking
     * @param limp   0 to 1: how badly the left leg carries
     * @param crouch pixels the hips are held lower, to pass under something
     */
    public static void walk(Pose out, double phase, double speed, double weight, double limp, double crouch) {
        out.clear();
        double w = clamp(weight, 0, 1), l = clamp(limp, 0, 1);
        if (w <= 0 && crouch <= 0) return;
        double stride = stance(speed) / DUTY * w;                // pixels a full stride covers
        double big = clamp(speed / 2.2, 0.45, 1.15);             // how much the rest of the body joins in
        double leftDuty = DUTY - 0.10 * l, rightDuty = DUTY + 0.04 * l;
        double left = frac(phase), right = frac(phase + 0.5);
        double midLeft = TAU * (phase - DUTY / 2);               // 0 when the left foot carries the body

        // Hips: over the foot that stands, turned with the leg that reaches, low as a foot lands.
        double yaw = w * big * 0.13 * Math.cos(TAU * phase);
        double roll = w * (0.035 * big * Math.cos(midLeft) + 0.09 * l * Math.max(0, Math.cos(midLeft)));
        double side = -w * (1.5 - 0.6 * l) * Math.cos(midLeft) + 0.7 * w * l;
        double thud = w * big * 0.62 * (bump(left, 0.10, 0.10) * (1 - 0.4 * l) + bump(right, 0.10, 0.10));
        double drop = w * (1.0 + 0.62 * big * Math.cos(2 * TAU * (phase - 0.02))) + thud
                + 1.5 * w * l * bump(left, 0.24, 0.22) + crouch;

        Foot lf = foot(left, stride, leftDuty, w * (2.1 * big + 0.6) * (1 - 0.55 * l), w);
        Foot rf = foot(right, stride, rightDuty, w * (2.1 * big + 0.6), w);
        // A leg only reaches so far: the hips come down rather than a foot leaving its spot.
        double loose = Math.max(w, clamp(crouch, 0, 1));         // grows with the move, or the knees pop as it starts
        double reach = THIGH + SHIN - SPARE * loose;
        double most = Math.min(highest(lf, -HIP_SIDE, side, yaw, roll, reach), highest(rf, HIP_SIDE, side, yaw, roll, reach));
        drop = softMax(drop, HIP_Y - most, 0.8 * loose);

        double[] hips = out.turn(Part.HIPS);
        hips[1] = yaw;
        hips[2] = roll;
        double[] hipsAt = out.shift(Part.HIPS);
        hipsAt[0] = side;
        hipsAt[1] = -drop;
        plant(out, true, new double[]{-HIP_SIDE, lf.ankle, LEG_Z - lf.ahead}, -lf.heel, 0);
        plant(out, false, new double[]{HIP_SIDE, rf.ankle, LEG_Z - rf.ahead}, -rf.heel, 0);

        // Body: leans into the way, turns against the hips, settles a moment after each landing.
        double settle = w * big * (bump(left, 0.17, 0.12) + bump(right, 0.17, 0.12));
        double[] body = out.turn(Part.BODY);
        body[0] = -w * (0.05 + 0.035 * big + 0.10 * l) - 0.045 * settle;
        body[1] = -2.1 * yaw;
        body[2] = -1.5 * roll - 0.04 * w * l;
        double[] head = out.turn(Part.HEAD);
        head[0] = -0.75 * body[0] + 0.03 * settle - 0.16 * w * l - 0.07 * w * l * bump(left, 0.26, 0.2);
        head[1] = -(yaw + body[1]);
        head[2] = -0.8 * (roll + body[2]);

        // Arms: long and heavy, so they trail the legs, the forearm trails the arm and the hand trails that.
        double swing = 0.36 * big * w;
        arm(out, Part.RIGHT_ARM, Part.RIGHT_FOREARM, Part.RIGHT_HAND, 1, swing, phase - 0.05, settle, w);
        arm(out, Part.LEFT_ARM, Part.LEFT_FOREARM, Part.LEFT_HAND, -1, swing * (1 - 0.7 * l), phase + 0.45, settle, w);
        if (l > 0) {                                             // the hurt side: the arm is held in, toward the leg
            out.turn(Part.LEFT_ARM)[0] += 0.18 * w * l;
            out.turn(Part.LEFT_FOREARM)[0] += 0.35 * w * l;
        }
    }

    private static void arm(Pose out, Part arm, Part forearm, Part hand, int side, double reach, double phase,
                            double settle, double w) {
        out.turn(arm)[0] = reach * Math.cos(TAU * phase) - 0.05 * w;
        out.turn(arm)[2] = side * (0.05 * w + 0.035 * settle);
        out.turn(forearm)[0] = 0.16 * w + 0.55 * reach * Math.cos(TAU * (phase - 0.09)) + 0.05 * settle;
        out.turn(hand)[0] = 0.5 * reach * Math.cos(TAU * (phase - 0.17));
    }

    /** Where a foot is: how far ahead of the hip, how high its ankle, how far its heel is up (radians). */
    private record Foot(double ahead, double ankle, double heel) {}

    private static Foot foot(double p, double stride, double duty, double lift, double w) {
        double half = stride * duty / 2, land = half * 0.84;         // lands nearer than it leaves: the heel lifts, so the back leg has reach to spare
        if (p < duty) {
            double t = p / duty;
            double heel = w * 0.52 * smooth((t - 0.48) / 0.52) * Math.min(1, half / 6);
            // Rolling over the toes: they stay put, the ankle comes up and forward round them.
            double up = ANKLE_Y * Math.cos(heel) + TOE * Math.sin(heel);
            double forward = TOE - TOE * Math.cos(heel) + ANKLE_Y * Math.sin(heel);
            return new Foot(land - 2 * half * t + forward, up, heel);
        }
        double q = (p - duty) / (1 - duty);
        Foot from = foot(duty - 1e-9, stride, duty, lift, w);
        double back = -stride * (1 - duty);                      // the ground's own speed, so it leaves and lands softly
        double ahead = hermite(from.ahead, land, back * 0.6, back, q);
        double heel = from.heel * (1 - smooth(q / 0.45)) - w * 0.16 * bump(q, 0.72, 0.3);
        double ankle = from.ankle + (ANKLE_Y - from.ankle) * smooth(q) + lift * Math.pow(Math.sin(Math.PI * q), 1.2);
        return new Foot(ahead, ankle, heel);
    }

    /** The highest the hip joints may be for this leg to touch its foot. */
    private static double highest(Foot foot, double x, double side, double yaw, double roll, double reach) {
        double ahead = foot.ahead - x * Math.sin(yaw);
        double flat = ahead * ahead + side * side;
        double tilt = x * Math.sin(roll);
        return foot.ankle + Math.sqrt(Math.max(1, reach * reach - flat)) - tilt;
    }

    /**
     * Puts one foot down where it is told, whatever the hips in {@code out} do: turns the leg, the knee and the ankle.
     *
     * @param ankle where the ankle goes: x, y, z in pixels (rest: 4.5 to its side, 2, -0.5)
     * @param pitch the foot's own tip, radians: positive toes up, negative heel up
     * @param yaw   the way the toes point, radians: positive to the golem's left
     */
    public static void plant(Pose out, boolean left, double[] ankle, double pitch, double yaw) {
        double[] hips = out.turn(Part.HIPS), at = out.shift(Part.HIPS);
        double[][] body = turned(hips[0], hips[1], hips[2]);
        double[] from = apply(flipped(body), ankle[0] - at[0], ankle[1] - HIPS_PIVOT_Y - at[1], ankle[2] - at[2]);
        double x = left ? -HIP_SIDE : HIP_SIDE;
        double vx = from[0] - x, vy = from[1] - (HIP_Y - HIPS_PIVOT_Y), vz = from[2] - LEG_Z;

        double outward = Math.atan2(vx, Math.max(0.5, -vy));
        double down = -vy * Math.cos(outward) + vx * Math.sin(outward), ahead = -vz;
        double d = clamp(Math.hypot(down, ahead), Math.abs(THIGH - SHIN) + 0.5, THIGH + SHIN - 1e-4);
        double hip = Math.atan2(ahead, down) + Math.acos(clamp((THIGH * THIGH + d * d - SHIN * SHIN) / (2 * THIGH * d), -1, 1));
        double knee = Math.acos(clamp((THIGH * THIGH + SHIN * SHIN - d * d) / (2 * THIGH * SHIN), -1, 1)) - Math.PI;
        double[] leg = out.turn(left ? Part.LEFT_LEG : Part.RIGHT_LEG);
        leg[0] = hip;
        leg[1] = 0;
        leg[2] = outward;
        double[] shin = out.turn(left ? Part.LEFT_SHIN : Part.RIGHT_SHIN);
        shin[0] = knee;
        shin[1] = shin[2] = 0;
        double[][] above = times(body, turned(hip + knee, 0, outward));
        angles(times(flipped(above), turned(pitch, yaw, 0)), out.turn(left ? Part.LEFT_FOOT : Part.RIGHT_FOOT));
    }

    /** The turns (z, then y, then x) that make up a matrix. */
    static void angles(double[][] m, double[] into) {
        into[1] = Math.asin(clamp(-m[2][0], -1, 1));
        into[0] = Math.atan2(m[2][1], m[2][2]);
        into[2] = Math.atan2(m[1][0], m[0][0]);
    }

    static double[][] turned(double x, double y, double z) {
        return times(times(aboutZ(z), aboutY(y)), aboutX(x));
    }

    static double[] apply(double[][] m, double x, double y, double z) {
        return new double[]{m[0][0] * x + m[0][1] * y + m[0][2] * z, m[1][0] * x + m[1][1] * y + m[1][2] * z,
                m[2][0] * x + m[2][1] * y + m[2][2] * z};
    }

    private static double[][] aboutX(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}};
    }

    private static double[][] aboutY(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
    }

    private static double[][] aboutZ(double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new double[][]{{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
    }

    static double[][] times(double[][] a, double[][] b) {
        double[][] m = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) m[i][j] += a[i][k] * b[k][j];
        return m;
    }

    static double[][] flipped(double[][] a) {
        double[][] m = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) m[i][j] = a[j][i];
        return m;
    }

    // ---- small shapes ---------------------------------------------------------------------------------------------

    private static final double TAU = Math.PI * 2;

    static double frac(double v) {
        return v - Math.floor(v);
    }

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static double smooth(double t) {
        t = clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** One soft hill, 1 at {@code at}, gone {@code wide} either side. */
    private static double bump(double p, double at, double wide) {
        double t = Math.abs(p - at) / wide;
        return t >= 1 ? 0 : 0.5 + 0.5 * Math.cos(Math.PI * t);
    }

    /** The larger of two, without a corner where they cross; never less than either. */
    private static double softMax(double a, double b, double soft) {
        double d = a - b;
        return 0.5 * (a + b + Math.sqrt(d * d + soft * soft));
    }

    private static double hermite(double a, double b, double va, double vb, double t) {
        double t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * a + (t3 - 2 * t2 + t) * va + (-2 * t3 + 3 * t2) * b + (t3 - t2) * vb;
    }
}
