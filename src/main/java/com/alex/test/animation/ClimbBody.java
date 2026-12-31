package com.alex.test.animation;

/**
 * The sums of a villager on a ladder: which rung each hand and foot is on for the height it is at, and how the body, arms
 * and legs stand for that. No Minecraft and no joml in here: the unit test and the offline film (tools/climb) run this very
 * class; {@code client/ClimbLayer} finds the ladder and writes the bones.
 *
 * <p>Two rulers. World px (16 = a block) for what stands still: rungs, heights, how far the wall is. Model px for the body
 * (a child is drawn at 0.6, so its model px are smaller). The ladder's frame: from his feet, x to his right as he faces the
 * wall, y up, z back (the wall is at -z). Turns are quaternions x, y, z, w; a turn about y goes to his left.
 *
 * <p>Nothing here runs on a clock: a hand holds ONE rung while the body goes past it and then takes a higher one, all of it
 * told from his height. So hands stay on their rungs at any pace, stop when he stops and go the other way when he comes down.
 */
public final class ClimbBody {

    /** Off with {@code /walkfeel ladder off} (client): the old way, standing straight on the ladder. */
    public static volatile boolean on = true;

    /** Rungs are 4 px apart, the lowest of a block at 2; the ladder's picture hangs this far from the middle of its block. */
    public static final double RUNG = 4, FIRST = 2, PLANE = 7.2;
    /** How far he climbs in one round of both hands: a grown-up, a child. */
    static final double ROUND = 24, SMALL_ROUND = 16;
    /** The share of a round a hand, a foot, the only free hand is on its rung. */
    static final double HAND_ON = 0.4, FOOT_ON = 0.36, ONE_HAND_ON = 0.46;
    /** Over his feet, model px: a hand as it takes a rung, a foot as it steps on one. */
    static final double HAND_TOP = 26, FOOT_TOP = 7;
    /** Hands and feet from the middle to the side, model px. */
    static final double HAND_WIDE = 3.4, FOOT_WIDE = 2.1;
    /** From this much of the ladder on the body turns to the wall by itself. */
    static final float TURNS_FROM = 0.45f;

    /** Shoulder to fist and hip to sole, bent by 0, 10, ... 140 degrees: how far down and how far forward (arm) or back (leg). Printed by tools/climb/Reach from the drawn limbs. */
    private static final float[][] ARM = {{8f, 0f}, {7.943f, .695f}, {7.772f, 1.37f}, {7.493f, 2.008f}, {7.113f, 2.589f}, {6.648f, 3.1f}, {6.125f, 3.537f}, {5.555f, 3.889f},
            {4.952f, 4.155f}, {4.333f, 4.333f}, {3.715f, 4.427f}, {3.11f, 4.441f}, {2.531f, 4.383f}, {1.987f, 4.262f}, {1.488f, 4.087f}};
    private static final float[][] LEG = {{12f, 0f}, {11.912f, 1.042f}, {11.651f, 2.054f}, {11.225f, 3.008f}, {10.645f, 3.875f}, {9.933f, 4.632f}, {9.125f, 5.269f}, {8.239f, 5.769f},
            {7.299f, 6.125f}, {6.333f, 6.333f}, {5.367f, 6.397f}, {4.426f, 6.32f}, {3.531f, 6.115f}, {2.702f, 5.794f}, {1.955f, 5.373f}};

    /** What one picture is drawn from. */
    public static final class In {
        /** On the ladder, 0 to 1 (time, not yet softened). */
        public float u;
        /** The side he comes from or goes to: -1 his left, 1 his right, 0 straight on. */
        public float side;
        /** His feet, world px. */
        public double feet;
        /** Where he stands along the wall, world px (a column's middle is 16 n + 8), growing to his right. */
        public double along;
        /** The ladders beside each other he can reach, along the wall, world px. */
        public double from, to;
        /** From the middle of his body to the ladder's picture, world px. */
        public float wall = (float) PLANE;
        /** From the way his body points to the wall, radians to his left. */
        public float turn;
        /** The lowest and the highest rung, world px. */
        public double low = -1e9, high = 1e9;
        /** 1, or a child's 0.6. */
        public float size = 1f;
        /** Up (+) or down (-), 0 to 1 either way; {@code still}: he has stopped, 0 to 1. */
        public float going, still;
        /** Faster than the usual pace, 0 to 1: the hands let go sooner, so that they need not fly. */
        public float rush;
        /** Over the top the way is open and he may lean over it, 0 to 1. */
        public float open;
        /** Something shut over his head he waits under, world px over his feet, and how much of that there is, 0 to 1. */
        public float lid, shut;
        /** The right arm (and the head) belong to something else he does, 0 to 1; a block under the left arm; just hit; falling. */
        public float busy, load, hurt, falls;
        /** Seconds, for his breath and looks round; what tells him from the next one. */
        public double time;
        public int seed;
        /** The chest turned to somebody he talks to, radians to his left; the hand on that side lets go, 0 to 1. */
        public float chest, talk;
        /** The way his face goes to them, radians to his left of the wall. */
        public float gaze;
    }

    /** How he stands: turns within the bone above, and how much of each part is the ladder's (the rest is the clip's). */
    public static final class Out {
        public float bodyX, bodyY, bodyZ, bodyTurn, body, head;
        public final float[] hips = {0, 0, 0, 1}, look = {0, 0, 0, 1};
        /** Left, right: the upper piece's turn, the bend of the lower one (radians about x), the share. */
        public final float[][] arm = {new float[4], new float[4]}, leg = {new float[4], new float[4]};
        public final float[] elbow = new float[2], knee = new float[2], armOn = new float[2], legOn = new float[2];
        /** Where fists and soles should be and how far off they end, for the checks: in the ladder's frame, model px. */
        public final float[][] fist = {new float[3], new float[3]}, sole = {new float[3], new float[3]};
        public final float[] fistOff = new float[2], soleOff = new float[2];
    }

    private ClimbBody() {}

    // ------------------------------------------------------------------ rungs

    /** Which rung (world px) and how far off the ladder a hand or foot is. {@code e} 0 = on it, 1 = already on the next; {@code lift} 0 to 1. */
    static double grip(double feet, double round, double late, double top, double held, float still, double[] lift) {
        still = soft(still);
        double p = (feet + late) / round, n = Math.floor(p), f = p - n, e = f < held ? 0 : soft((f - held) / (1 - held));
        lift[0] = Math.sin(Math.PI * e) * (1 - still);
        double now = rung(n * round - late + top), next = rung((n + 1) * round - late + top), at = now + (next - now) * e;
        // Standing still nobody hangs with a hand in the air: it takes the rung it is at.
        return at + (rung(at) - at) * still;
    }

    /** The rung nearest to a height, world px. */
    static double rung(double y) {
        return Math.round((y - FIRST) / RUNG) * RUNG + FIRST;
    }

    /** Along the wall, the same way: held where it is under a column, handed over between two. */
    static double along(double at, int k, double wide, float still) {
        double p = at / 16 + k * 0.1, n = Math.floor(p), f = p - n;
        // f 0 to 1 over one column, its middle at 0.5 (0.6 and 0.4 for the two hands)
        double e = f < 0.8 ? 0 : soft((f - 0.8) / 0.2);
        e += ((e < 0.5 ? 0 : 1) - e) * still;
        return (n + e) * 16 + 8 + k * wide;
    }

    // ------------------------------------------------------------------ the whole body

    public static void pose(In in, Out o) {
        float u = clamp(in.u), size = in.size;
        double round = size < 0.8f ? SMALL_ROUND : ROUND;
        double wall = in.wall / size;                                          // model px
        double middle = Math.max(in.from + 8, Math.min(in.to - 8, in.along));
        double beside = (in.along - middle) / size;                            // + : he stands to the right of the ladder
        double far = Math.hypot(beside, wall - PLANE / size) * size;
        float near = 1f - soft((far - 5) / 8);                                 // in front of it, and not only on the way there
        o.body = soft(u * 1.15f);

        // His own beat: some start with the other hand, some a rung sooner.
        double late = (in.seed & 1) * round / 2 + ((in.seed >> 1) & 3) * RUNG;
        double turnOf = 2 * Math.PI * (in.feet + late) / round;
        float quiet = 1f - 0.55f * in.still, breath = (float) Math.sin(in.time * 1.9 + in.seed);
        float swing = (float) Math.sin(turnOf - 0.6) * quiet, pull = (float) Math.cos(2 * turnOf) * quiet;

        // Nearly at the top there is nothing left to hold over him: he leans over the edge and pushes himself up.
        float over = soft((16 - (in.high - in.feet) / size) / 12) * clamp(in.open);
        double close = Math.max(0, Math.min(9, wall - 5.6)) * near;
        float lean = rad(-7f + 2f * in.load + 34f * over + 1.2f * pull + 0.8f * breath * in.still + 11f * in.hurt - (in.going < 0 ? 3f * -in.going : 0f));
        float tilt = rad(4.5f * swing - 7f * in.hurt - 3f * in.load), turn = rad(5.5f * swing) + in.chest;
        turn(o.hips, lean, turn, tilt);
        // The body itself comes round fast; the rest only once it has.
        o.bodyTurn = in.turn * soft((u - TURNS_FROM) / (1 - TURNS_FROM)) * near;
        float left = in.turn - o.bodyTurn;                                      // what the body still lacks to face the wall
        float[] at = {(float) (-0.8f * swing - clamp((float) beside, -3f, 3f) * near), 0.6f * pull - 0.5f - 1.2f * in.hurt, (float) -(close - 1.6 * over)};
        about(at, in.turn);
        o.bodyX = at[0];
        o.bodyY = at[1];
        o.bodyZ = at[2];

        // The head keeps still in the room: up when he goes up, down past his shoulder when he comes down.
        float side = (in.seed & 4) == 0 ? 1f : -1f, look = glance(in.time, in.seed);
        float up = Math.max(0f, in.going), down = Math.max(0f, -in.going), pitch = -17f * up + 24f * down * (1 - 0.4f * over) - 3f * in.still + 14f * over * up;
        float yaw = 16f * side * down + look * (18f * in.still + 9f * up);
        pitch -= 16f * in.still * in.shut;
        pitch += 14f * in.hurt;
        float[] room = new float[4], back = {-o.hips[0], -o.hips[1], -o.hips[2], o.hips[3]};
        turn(room, rad(pitch), rad(yaw) * (1f - in.talk) + in.gaze * in.talk, 0f);
        times(back, room, o.look);
        o.head = o.body * (1f - in.busy);

        double[] lift = new double[1];
        for (int k = 0; k < 2; k++) {
            int s = k == 0 ? -1 : 1;
            // a hand
            boolean only = in.load > 0.5f && k == 1;
            double high = grip(in.feet, round, late + (k == 1 ? round / 2 : 0), HAND_TOP * size, (only ? ONE_HAND_ON : HAND_ON) - 0.1 * in.rush, in.still, lift);
            // Above the last rung there is the edge of the floor, if the way over it is open: a hand flat on it.
            float edge = in.open * soft((high - in.high) / RUNG);
            high = Math.max(in.low, Math.min(in.high, high)) + 4.5 * edge;
            double hx = Math.max(in.from + 2, Math.min(in.to - 2, along(in.along, s, only ? 1.2 : HAND_WIDE * Math.max(size, 0.75), in.still)));
            float[] t = {(float) ((hx - in.along) / size), (float) ((high - in.feet) / size), (float) (-wall + 0.9 + 1.2 * lift[0] - 2.6 * edge)};
            if (k == 0 && in.shut > 0f && in.still > 0f) {
                // The other hand up against the lid.
                float[] lid = {-3.5f, Math.min(29f, in.lid / size - 2f), (float) -close - 3f};
                for (int c = 0; c < 3; c++) t[c] += (lid[c] - t[c]) * soft(in.still) * in.shut * (1f - in.load);
            }
            if (k == 0 && in.load > 0f) {
                // Round the block under his arm.
                float[] hold = {-8.2f, 15.2f, (float) -close - 1.5f};
                for (int c = 0; c < 3; c++) t[c] += (hold[c] - t[c]) * in.load;
            }
            if (in.falls > 0f) {
                float flap = (float) Math.sin(in.time * 17 + k * 2.4);
                float[] out = {s * 11.5f, 25f + 2.5f * flap, (float) -close - 2f + 1.5f * flap};
                for (int c = 0; c < 3; c++) t[c] += (out[c] - t[c]) * in.falls;
            }
            float share = share(u, in, s);
            float mine = share * (k == 1 ? 1f - in.busy : 1f) * (in.load > 0.5f ? 1f : 1f - in.talk * soft(in.chest * -s / 0.25f));
            float[] v = toBody(t, in.turn, left, o);
            float[] shoulder = {s * 6f, 10f, 0f};
            rotate(o.hips, shoulder);
            shoulder[1] += 12f;
            sub(v, shoulder);
            float away = length(v);
            float[] hint = {s * 0.75f, -0.8f, 0.25f};
            o.elbow[k] = limb(ARM, v, hint, 1, o.hips, o.arm[k]);
            o.armOn[k] = mine * (in.falls + (1f - in.falls) * (1f - soft((away - 10f) / 10f)));
            o.fistOff[k] = Math.max(0f, away - 8f);
            System.arraycopy(t, 0, o.fist[k], 0, 3);

            // The foot across from the hand that goes with it.
            double sole = grip(in.feet, round, late + (k == 0 ? round / 2 : 0), FOOT_TOP * size, FOOT_ON - 0.06 * in.rush, in.still, lift);
            sole = Math.max(in.low, Math.min(in.high, sole)) + 1;
            double fx = Math.max(in.from + 2, Math.min(in.to - 2, along(in.along, s, FOOT_WIDE * Math.max(size, 0.8), in.still)));
            float[] g = {(float) ((fx - in.along) / size), (float) ((sole - in.feet) / size), (float) (-wall + 1.9 + 1.2 * lift[0])};
            if (in.falls > 0f) {
                float kick = (float) Math.sin(in.time * 13 + k * Math.PI);
                float[] out = {s * 2.6f, 1.5f + kick, (float) -close - 3f * kick};
                for (int c = 0; c < 3; c++) g[c] += (out[c] - g[c]) * in.falls;
            }
            v = toBody(g, in.turn, left, o);
            sub(v, new float[]{s * 2f, 12f, 0f});
            away = length(v);
            o.knee[k] = -limb(LEG, v, new float[]{s * 1f, 0.35f, -0.55f}, -1, null, o.leg[k]);
            o.legOn[k] = share * (1f - soft((away - 12.5f) / 5f));
            o.soleOff[k] = Math.max(0f, away - 12f);
            System.arraycopy(g, 0, o.sole[k], 0, 3);
        }
    }

    /** The hand and foot nearer to the ladder take hold first and let go last; the others follow. */
    private static float share(float u, In in, int s) {
        float wait = 0.22f + 0.22f * in.side * s;
        return soft((u - wait) / 0.56f);
    }

    /** From the ladder's frame into the frame of the body bone. */
    private static float[] toBody(float[] t, float turn, float left, Out o) {
        float[] v = {t[0], t[1], t[2]};
        about(v, turn);
        v[0] -= o.bodyX;
        v[1] -= o.bodyY;
        v[2] -= o.bodyZ;
        about(v, left - turn);
        return v;
    }

    /** Now and then, slowly, a look to a side: -1 to 1, nearly always 0. */
    static float glance(double time, int seed) {
        double every = 5.5 + (seed >> 3 & 3), t = (time + (seed & 63) * 0.7) / every, n = Math.floor(t), f = (t - n) * every;
        long h = ((long) n * 0x9E3779B97F4A7C15L) ^ (seed * 0x5851F42D4C957F2DL);
        if ((h >>> 40 & 3) != 0) return 0f;
        return ((h >>> 50 & 1) == 0 ? 1f : -1f) * soft(f / 0.7) * (1f - soft((f - 2.2) / 0.8));
    }

    // ------------------------------------------------------------------ the limb

    /**
     * Turns a limb so that its end is at {@code v} from its joint, the elbow or knee towards {@code hint}: the bend alone makes the length, so
     * the joint folds its own way only. Answers the bend, 0 or more; {@code out} is its turn within {@code above} (null: not turned).
     */
    static float limb(float[][] reach, float[] v, float[] hint, int fold, float[] above, float[] out) {
        if (above != null) {
            float[] back = {-above[0], -above[1], -above[2], above[3]};
            rotate(back, v);
        }
        float want = Math.max(0.01f, length(v));
        int last = reach.length - 1, i = 0;
        while (i < last && len(reach[i + 1]) > want) i++;
        float share = i == last ? 0f : clamp((len(reach[i]) - want) / Math.max(1e-4f, len(reach[i]) - len(reach[i + 1])));
        if (i == 0 && want >= len(reach[0])) share = 0f;
        float down = i == last ? reach[last][0] : reach[i][0] + (reach[i + 1][0] - reach[i][0]) * share;
        float ahead = i == last ? reach[last][1] : reach[i][1] + (reach[i + 1][1] - reach[i][1]) * share;
        float bend = rad(10f * (i + share));
        float l = (float) Math.hypot(down, ahead), fy = -down / l, fz = -fold * ahead / l;
        float vx = v[0] / want, vy = v[1] / want, vz = v[2] / want;
        // across the limb: the hinge
        float sx = fold * (hint[1] * vz - hint[2] * vy), sy = fold * (hint[2] * vx - hint[0] * vz), sz = fold * (hint[0] * vy - hint[1] * vx);
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-3f) {
            sx = 1f;
            sy = sz = 0f;
        } else {
            sx /= sl;
            sy /= sl;
            sz /= sl;
        }
        float tx = sy * vz - sz * vy, ty = sz * vx - sx * vz, tz = sx * vy - sy * vx;
        // rest: hinge (1,0,0), limb (0,fy,fz), third (0,-fz,fy). Columns of the turn = where x, y, z go.
        float m01 = vx * fy - tx * fz, m11 = vy * fy - ty * fz, m21 = vz * fy - tz * fz;
        float m02 = vx * fz + tx * fy, m12 = vy * fz + ty * fy, m22 = vz * fz + tz * fy;
        fromColumns(out, sx, sy, sz, m01, m11, m21, m02, m12, m22);
        return bend;
    }

    private static float len(float[] a) {
        return (float) Math.hypot(a[0], a[1]);
    }

    // ------------------------------------------------------------------ small sums

    /** lean forward, turn and tilt to his left, as one turn. */
    static void turn(float[] q, float lean, float turn, float tilt) {
        float a = -lean / 2, b = turn / 2, c = tilt / 2;
        float cx = (float) Math.cos(a), sx = (float) Math.sin(a), cy = (float) Math.cos(b), sy = (float) Math.sin(b), cz = (float) Math.cos(c), sz = (float) Math.sin(c);
        q[0] = sx * cy * cz - cx * sy * sz;
        q[1] = cx * sy * cz + sx * cy * sz;
        q[2] = cx * cy * sz - sx * sy * cz;
        q[3] = cx * cy * cz + sx * sy * sz;
    }

    static void times(float[] a, float[] b, float[] o) {
        float x = a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1], y = a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0];
        float z = a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3], w = a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2];
        o[0] = x;
        o[1] = y;
        o[2] = z;
        o[3] = w;
    }

    static void rotate(float[] q, float[] v) {
        float tx = 2 * (q[1] * v[2] - q[2] * v[1]), ty = 2 * (q[2] * v[0] - q[0] * v[2]), tz = 2 * (q[0] * v[1] - q[1] * v[0]);
        float x = v[0] + q[3] * tx + q[1] * tz - q[2] * ty, y = v[1] + q[3] * ty + q[2] * tx - q[0] * tz, z = v[2] + q[3] * tz + q[0] * ty - q[1] * tx;
        v[0] = x;
        v[1] = y;
        v[2] = z;
    }

    /** Round the upright line, to his left. */
    static void about(float[] v, float angle) {
        float c = (float) Math.cos(angle), s = (float) Math.sin(angle), x = v[0], z = v[2];
        v[0] = c * x + s * z;
        v[2] = -s * x + c * z;
    }

    /** A turn as a bone keeps it: about x, then y, then z. Straight up and down too, where joml 1.10.5 answers no number. */
    public static void angles(float[] q, float[] out) {
        float x = q[0], y = q[1], z = q[2], w = q[3], l = (float) Math.sqrt(x * x + y * y + z * z + w * w);
        x /= l;
        y /= l;
        z /= l;
        w /= l;
        float m02 = 2 * (x * z - y * w);
        out[1] = (float) Math.asin(clamp(-m02, -1f, 1f));
        if (Math.abs(m02) > 0.99999f) {
            out[0] = 0f;
            out[2] = (float) Math.atan2(-2 * (x * y - z * w), 1 - 2 * (x * x + z * z));
        } else {
            out[0] = (float) Math.atan2(2 * (y * z + x * w), 1 - 2 * (x * x + y * y));
            out[2] = (float) Math.atan2(2 * (x * y + z * w), 1 - 2 * (y * y + z * z));
        }
    }

    /** The bone turned {@code was} (about x, y, z) goes {@code share} of the way, the short way round, to {@code to}; {@code was} becomes that. */
    public static void blend(float[] was, float[] to, float share) {
        if (share <= 0f) return;
        float[] q = to;
        if (share < 1f) {
            float a = was[0] / 2, b = was[1] / 2, c = was[2] / 2;
            float cx = (float) Math.cos(a), sx = (float) Math.sin(a), cy = (float) Math.cos(b), sy = (float) Math.sin(b), cz = (float) Math.cos(c), sz = (float) Math.sin(c);
            float[] p = {sx * cy * cz - cx * sy * sz, cx * sy * cz + sx * cy * sz, cx * cy * sz - sx * sy * cz, cx * cy * cz + sx * sy * sz};
            float dot = p[0] * to[0] + p[1] * to[1] + p[2] * to[2] + p[3] * to[3], sign = dot < 0 ? -1f : 1f, one = 1f - share, other = share;
            double angle = Math.acos(Math.min(1.0, Math.abs(dot)));
            if (angle > 1e-3) {
                one = (float) (Math.sin(one * angle) / Math.sin(angle));
                other = (float) (Math.sin(share * angle) / Math.sin(angle));
            }
            q = new float[4];
            for (int i = 0; i < 4; i++) q[i] = p[i] * one + to[i] * other * sign;
        }
        angles(q, was);
    }

    /** The turn of a piece that only folds, by {@code bend} about x. */
    public static float[] fold(float bend) {
        return new float[]{(float) Math.sin(bend / 2), 0f, 0f, (float) Math.cos(bend / 2)};
    }

    /** A point of his chest (over his feet, x to his right, z back) where the body bone has it, once the hips are turned; {@code v} becomes that. */
    public static void onChest(Out o, float[] v) {
        v[1] -= 12f;
        rotate(o.hips, v);
        v[1] += 12f;
    }

    private static void fromColumns(float[] q, float a0, float a1, float a2, float b0, float b1, float b2, float c0, float c1, float c2) {
        float trace = a0 + b1 + c2;
        if (trace > 0) {
            float s = (float) Math.sqrt(trace + 1) * 2;
            q[3] = s / 4;
            q[0] = (b2 - c1) / s;
            q[1] = (c0 - a2) / s;
            q[2] = (a1 - b0) / s;
        } else if (a0 > b1 && a0 > c2) {
            float s = (float) Math.sqrt(1 + a0 - b1 - c2) * 2;
            q[3] = (b2 - c1) / s;
            q[0] = s / 4;
            q[1] = (b0 + a1) / s;
            q[2] = (c0 + a2) / s;
        } else if (b1 > c2) {
            float s = (float) Math.sqrt(1 + b1 - a0 - c2) * 2;
            q[3] = (c0 - a2) / s;
            q[0] = (b0 + a1) / s;
            q[1] = s / 4;
            q[2] = (c1 + b2) / s;
        } else {
            float s = (float) Math.sqrt(1 + c2 - a0 - b1) * 2;
            q[3] = (a1 - b0) / s;
            q[0] = (c0 + a2) / s;
            q[1] = (c1 + b2) / s;
            q[2] = s / 4;
        }
    }

    private static void sub(float[] a, float[] b) {
        for (int i = 0; i < 3; i++) a[i] -= b[i];
    }

    private static float length(float[] v) {
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    static float rad(float degrees) {
        return degrees * (float) (Math.PI / 180);
    }

    static float clamp(float x) {
        return clamp(x, 0f, 1f);
    }

    static float clamp(float x, float a, float b) {
        return x < a ? a : Math.min(x, b);
    }

    static float soft(double x) {
        x = x < 0 ? 0 : Math.min(1, x);
        return (float) (x * x * (3 - 2 * x));
    }
}
