package com.alex.test.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A dead hand out of the ground: its bones and its four moves (bursts out, holds and strains, breaks, sinks back). Lengths in
 * 1/16 block before {@link #BIG}, times in ticks. No Minecraft in here: tools/toller/HandArt.java draws the same moves offline.
 * It stands on 0,0,0, its palm towards +z.
 */
final class DeadHandShape {

    /** They are the hands of big folk: broader than a player's leg, or nobody sees them from across a square. */
    static final float BIG = 1.35F;
    static final int OUT = 8, LOOP = 80, BROKEN = 26, SUNK = 18;
    /** The picture is so big. */
    static final int SHEET = 32;

    private static final int ARM = 0, PALM = 1, NEAR = 2, FAR = 6, THUMB = 10, THUMB_TIP = 11, BONES = 12, SHIFT = BONES * 3, SIZE = SHIFT + 3;
    private static final int[] PARENT = {-1, ARM, PALM, PALM, PALM, PALM, 2, 3, 4, 5, PALM, THUMB};
    /** Where each bone hangs on the one before it. The middle fingers begin and end a little higher. */
    private static final float[][] AT = {{0, 0, 0}, {0, 7, 0}, {-3, 13, 0}, {-1, 13.6F, 0}, {1, 13.6F, 0}, {3, 13, 0},
            {-3, 16.5F, 0}, {-1, 17.6F, 0}, {1, 17.6F, 0}, {3, 16.5F, 0}, {3.2F, 9, 0.3F}, {3.2F, 12, 0.3F}};
    /** bone, corner x y z, size x y z, place on the picture. */
    private static final float[][] BOXES = {
            {ARM, -2.6F, -14, -1, 2, 21, 2, 0, 0}, {ARM, 0.6F, -14, -1, 2, 21, 2, 8, 0},
            {PALM, -3, 7, -1, 6, 2, 2, 16, 0},
            {PALM, -3.5F, 9, -0.5F, 1, 4, 1, 16, 4}, {PALM, -1.5F, 9, -0.5F, 1, 5, 1, 20, 4}, {PALM, 0.5F, 9, -0.5F, 1, 5, 1, 24, 4}, {PALM, 2.5F, 9, -0.5F, 1, 4, 1, 28, 4},
            {2, -3.5F, 13, -0.5F, 1, 4, 1, 16, 10}, {3, -1.5F, 13.6F, -0.5F, 1, 4, 1, 20, 10}, {4, 0.5F, 13.6F, -0.5F, 1, 4, 1, 24, 10}, {5, 2.5F, 13, -0.5F, 1, 4, 1, 28, 10},
            {6, -3.5F, 16.5F, -0.5F, 1, 3, 1, 16, 15}, {7, -1.5F, 17.6F, -0.5F, 1, 4, 1, 20, 15}, {8, 0.5F, 17.6F, -0.5F, 1, 4, 1, 24, 15}, {9, 2.5F, 16.5F, -0.5F, 1, 3, 1, 28, 15},
            {THUMB, 2.7F, 9, -0.2F, 1, 3, 1, 16, 20}, {THUMB_TIP, 2.7F, 12, -0.2F, 1, 3, 1, 20, 20}};

    /** One corner of a face: place, spot on the picture (0 to 1), and which way the face looks. Four make a face. */
    interface Corners {
        void add(float x, float y, float z, float u, float v, float nx, float ny, float nz);
    }

    private DeadHandShape() {}

    /**
     * The hand as it is so long after it began. {@code broken}, {@code sinks}: how long ago it broke or began to sink, less than 0: not.
     * {@code nth}: any number; every one moves a little differently.
     */
    static void draw(double age, double broken, double sinks, int nth, Matrix4f on, Corners to) {
        if (age <= 0 || broken >= BROKEN || broken < 0 && sinks >= SUNK) return;
        float[] pose = new float[SIZE];
        double stopped = age - Math.max(0, Math.max(broken, sinks));
        if (stopped < OUT) out(pose, stopped, nth);
        else hold(pose, stopped - OUT, nth);
        if (broken < 0 && sinks >= 0) sink(pose, sinks, nth);
        Matrix4f[] bones = stand(pose);
        for (int b = 0; b < BONES; b++) {
            Matrix4f bone = broken >= 0 ? apart(bones[b], b, broken, nth) : bones[b];
            bones[b] = new Matrix4f(on).scale(BIG).mul(bone);
        }
        for (float[] box : BOXES) box(bones[(int) box[0]], box, to);
    }

    /** Clods of the ground lie round where it came out; {@code u}, {@code v} are spots on the ground's own picture. */
    static void clods(double age, double broken, double sinks, int nth, Matrix4f on, Corners to) {
        double gone = broken >= 0 ? broken / BROKEN : sinks >= 0 ? sinks / SUNK : 0;
        if (age <= 1 || gone >= 1) return;
        double up = soft((age - 1) / 3) * (1 - soft(gone * 1.6 - 0.6));
        for (int i = 0; i < 7; i++) {
            double turn = (i + 0.6 * luck(nth, i)) * Math.PI * 2 / 7, far = 3.4 + 1.8 * luck(nth, i + 20);
            float size = i % 3 == 0 ? 3 : 2;
            // Thrown up a little, then it lies half in the ground.
            double hop = Math.max(0, Math.sin(Math.PI * Math.min(1, (age - 1) / 5))) * 2.5 * luck(nth, i + 40);
            Matrix4f m = new Matrix4f(on).scale(BIG).translate((float) (Math.cos(turn) * far), (float) (-1.4 * size + up * size * 0.95 + hop), (float) (Math.sin(turn) * far))
                    .rotateY((float) (turn * 1.7)).rotateX((float) (0.5 * luck(nth, i + 60)));
            cube(m, -size / 2, 0, -size / 2, size, size, size, (dir, w, h) -> new float[] {(i(dir, nth) % 12) / 16F, (i(dir * 5, nth) % 12) / 16F, w / 16F, h / 16F}, to);
        }
    }

    private static int i(int a, int b) {
        return (int) (luck(b, a + 90) * 1000);
    }

    // -------------------------------------------------------------------------
    // Moves
    // -------------------------------------------------------------------------

    /** Up through the ground as a fist, flung open above it, and it grips. */
    private static void out(float[] p, double t, int nth) {
        p[SHIFT + 1] = keys(t, 0, -23, 1.2, -13, 3.6, 3.2, 5.2, 1.4, OUT, 0);
        p[ARM * 3] = keys(t, 0, 6, 3.6, -12, 5, -9, OUT, 15);
        p[ARM * 3 + 1] = keys(t, 0, 40 - 80 * luck(nth, 1), 4, 0);
        p[ARM * 3 + 2] = keys(t, 0, 0, 3.6, 9 * side(nth), OUT, 4 * side(nth));
        p[PALM * 3] = keys(t, 0, 20, 2.4, 10, 4.4, -30, 5.4, -24, OUT, 36);
        p[PALM * 3 + 2] = keys(t, 0, 0, 4.4, -8 * side(nth), OUT, 0);
        for (int f = 0; f < 4; f++) {
            double late = t - 0.35 * f;
            p[(NEAR + f) * 3] = keys(late, 0, 95, 2.2, 90, 4.4, -22, 5.2, -14, OUT - 1.05, 48 + 5 * f);
            p[(FAR + f) * 3] = keys(late, 0, 85, 2.4, 80, 4.8, 8, 5.4, 14, OUT - 1.05, 46);
            p[(NEAR + f) * 3 + 2] = (1.5F - f) * keys(t, 0, 0, 2.2, 0, 4.6, 13, OUT, 5);
        }
        p[THUMB * 3] = keys(t, 0, 70, 2.4, 60, 4.6, 0, OUT, 52);
        p[THUMB * 3 + 2] = keys(t, 0, 0, 2.4, 0, 4.6, -62, OUT, -34);
        p[THUMB_TIP * 3] = keys(t, 0, 50, 4.6, 5, OUT, 34);
    }

    /** It holds and strains: three hard pulls downwards in four seconds, none like the last, and once it takes a better grip, finger by finger. */
    private static void hold(float[] p, double since, int nth) {
        double t = (since * (0.94 + 0.12 * luck(nth, 3))) % LOOP, turn = Math.PI * 2 * t / LOOP;
        double pull = pull(t, 6, 16) + 0.75 * pull(t, 27, 12) + 1.15 * pull(t, 56, 18), shiver = pull * Math.sin(t * 2.9 + nth) * 0.9;
        p[SHIFT + 1] = (float) (-2.0 * pull);
        p[SHIFT + 2] = (float) (0.5 * pull);
        p[ARM * 3] = (float) (15 + 7 * pull + 2.5 * Math.sin(turn * 2 + 1) - 2.5 * Math.sin(1));
        p[ARM * 3 + 1] = (float) (5 * Math.sin(turn));
        p[ARM * 3 + 2] = (float) (4 * side(nth) + 3.5 * Math.sin(turn * 3) + shiver);
        p[PALM * 3] = (float) (36 - 13 * pull + shiver);
        p[PALM * 3 + 2] = (float) (-4 * Math.sin(turn * 2) - shiver);
        for (int f = 0; f < 4; f++) {
            double lift = Math.sin(Math.PI * clamp((t - 38 - 2.6 * f) / 7));
            p[(NEAR + f) * 3] = (float) (48 + 5 * f + 17 * pull - 52 * lift);
            p[(FAR + f) * 3] = (float) (46 + 20 * pull - 26 * lift);
            p[(NEAR + f) * 3 + 2] = (1.5F - f) * (float) (5 - 2 * pull + 3 * lift);
        }
        double lift = Math.sin(Math.PI * clamp((t - 48) / 7));
        p[THUMB * 3] = (float) (52 + 12 * pull - 30 * lift);
        p[THUMB * 3 + 2] = (float) (-34 + 5 * pull - 14 * lift);
        p[THUMB_TIP * 3] = (float) (34 + 16 * pull);
    }

    /** Hard at once, held trembling, let go slowly. */
    private static double pull(double t, double from, double sec) {
        double s = (t - from) / sec;
        return s <= 0 || s >= 1 ? 0 : s < 0.22 ? soft(s / 0.22) : s < 0.55 ? 1 : 1 - soft((s - 0.55) / 0.45);
    }

    /** It lets go, reaches up once more, and is drawn under in two jerks; the fingers go last. */
    private static void sink(float[] p, double t, int nth) {
        float[] to = new float[SIZE];
        to[SHIFT + 1] = keys(t, 0, 0, 3.5, 1.5, 5, 0.5, 8, -9, 10.5, -10, SUNK, -26);
        to[ARM * 3] = keys(t, 0, 10, 4, -6, SUNK, -2);
        to[ARM * 3 + 2] = keys(t, 0, 0, 5, 6 * side(nth), 11, -5 * side(nth), SUNK, 0);
        to[PALM * 3] = keys(t, 0, 30, 4, -14, 9, 12, SUNK, 0);
        for (int f = 0; f < 4; f++) {
            double late = t - 0.5 * f;
            to[(NEAR + f) * 3] = keys(late, 0, 40, 3.5, -8, 7, 24, 11, 6, 15, 62);
            to[(FAR + f) * 3] = keys(late, 0, 40, 3.8, 12, 7, 40, 11, 18, 15, 70);
            to[(NEAR + f) * 3 + 2] = (1.5F - f) * keys(t, 0, 5, 4, 12, SUNK, 3);
        }
        to[THUMB * 3] = keys(t, 0, 40, 4, 8, SUNK, 50);
        to[THUMB * 3 + 2] = keys(t, 0, -34, 4, -58, SUNK, -20);
        float share = (float) soft(t / 3);
        for (int i = 0; i < SIZE; i++) p[i] += (to[i] - p[i]) * share;
    }

    /** Struck: the arm snaps back into the ground, all else flies apart, hops once and is taken by the ground. */
    private static Matrix4f apart(Matrix4f was, int bone, double t, int nth) {
        if (bone == ARM) return new Matrix4f().translate(0, (float) (-17 * soft(t / 12)), 0).rotateZ((float) (side(nth) * 0.5 * soft(t / 3))).mul(was);
        float[] at = AT[bone];
        float half = bone == PALM ? 3 : 1.7F;
        Vector3f from = was.transformPosition(new Vector3f(at[0], at[1] + half, at[2]));
        double turn = (bone * 2.4 + luck(nth, bone + 5) * 1.6), out = (bone == PALM ? 0.35 : 0.45 + 0.6 * luck(nth, bone + 30)), up = bone == PALM ? 1.2 : 1.5 + 1.2 * luck(nth, bone + 50);
        double floor = bone == PALM ? 1 : 0.6, high = Math.max(floor, from.y);
        // Flies until it meets the ground, hops a third as high, lies, sinks.
        double fall = 0.42, first = (up + Math.sqrt(up * up + 2 * fall * (high - floor))) / fall, hop = 0.38 * (fall * first - up), second = 2 * hop / fall;
        double y = t < first ? high + up * t - fall * t * t / 2 : t < first + second ? floor + hop * (t - first) - fall * (t - first) * (t - first) / 2 : floor;
        double moved = Math.min(t, first) + 0.4 * clamp((t - first) / second) * second;
        y -= 2.2 * clamp((t - BROKEN + 9) / 9);
        double spin = (0.35 + 0.3 * luck(nth, bone + 70)) * moved, flat = soft((t - first * 0.7) / 4);
        Matrix4f turned = new Matrix4f(was).setTranslation(0, 0, 0);
        Matrix4f lies = new Matrix4f().rotateY((float) turn).rotate((float) (Math.PI / 2), bone == PALM ? 1 : 0, 0, bone == PALM ? 0 : 1);
        Matrix4f now = new Matrix4f().rotate((float) (spin * (1 - flat)), (float) Math.cos(turn), 0, (float) -Math.sin(turn)).mul(turned);
        now.lerp(lies, (float) flat).normalize3x3();
        return new Matrix4f().translate((float) (from.x + Math.cos(turn) * out * moved), (float) y, (float) (from.z + Math.sin(turn) * out * moved)).mul(now).translate(-at[0], -at[1] - half, -at[2]);
    }

    private static Matrix4f[] stand(float[] pose) {
        Matrix4f[] bones = new Matrix4f[BONES];
        for (int b = 0; b < BONES; b++) {
            float[] at = AT[b];
            Matrix4f m = PARENT[b] < 0 ? new Matrix4f().translate(pose[SHIFT], pose[SHIFT + 1], pose[SHIFT + 2]) : new Matrix4f(bones[PARENT[b]]);
            bones[b] = m.translate(at[0], at[1], at[2]).rotateZ(rad(pose[b * 3 + 2])).rotateY(rad(pose[b * 3 + 1])).rotateX(rad(pose[b * 3])).translate(-at[0], -at[1], -at[2]);
        }
        return bones;
    }

    // -------------------------------------------------------------------------

    private static float rad(float degrees) {
        return (float) Math.toRadians(degrees);
    }

    private static double clamp(double k) {
        return Math.max(0, Math.min(1, k));
    }

    private static double soft(double k) {
        k = clamp(k);
        return k * k * (3 - 2 * k);
    }

    /** Always the same for the same two numbers: 0 to 1. */
    private static double luck(int nth, int what) {
        long h = (nth * 341873128712L + what * 132897987541L) ^ 0x5DEECE66DL;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        return ((h ^ h >>> 27) >>> 11 & 0xFFFFF) / (double) 0x100000;
    }

    private static int side(int nth) {
        return (nth & 1) == 0 ? 1 : -1;
    }

    /** Pairs of time and value, soft in between. */
    private static float keys(double t, double... k) {
        if (t <= k[0]) return (float) k[1];
        for (int i = 2; i < k.length; i += 2) if (t < k[i]) return (float) (k[i - 1] + (k[i + 1] - k[i - 1]) * soft((t - k[i - 2]) / (k[i] - k[i - 2])));
        return (float) k[k.length - 1];
    }

    private interface Spot {
        float[] of(int face, float wide, float high);
    }

    /** Laid out like Minecraft's own boxes: top and bottom above, the four sides in a row below. */
    private static void box(Matrix4f m, float[] box, Corners to) {
        float w = box[4], h = box[5], d = box[6], u = box[7], v = box[8], s = SHEET;
        cube(m, box[1], box[2], box[3], w, h, d, (face, wide, high) -> switch (face) {
            case 0 -> new float[] {(u + d) / s, v / s, w / s, d / s};
            case 1 -> new float[] {(u + d + w) / s, v / s, w / s, d / s};
            case 2 -> new float[] {(u + d) / s, (v + d) / s, w / s, h / s};
            case 3 -> new float[] {(u + 2 * d + w) / s, (v + d) / s, w / s, h / s};
            case 4 -> new float[] {u / s, (v + d) / s, d / s, h / s};
            default -> new float[] {(u + d + w) / s, (v + d) / s, d / s, h / s};
        }, to);
    }

    private static void cube(Matrix4f m, float x, float y, float z, float w, float h, float d, Spot spot, Corners to) {
        float a = x + w, b = y + h, c = z + d;
        // Top, bottom, front (+z), back, left (-x), right.
        float[][] faces = {{x, b, z, x, b, c, a, b, c, a, b, z, 0, 1, 0}, {x, y, c, x, y, z, a, y, z, a, y, c, 0, -1, 0},
                {x, b, c, x, y, c, a, y, c, a, b, c, 0, 0, 1}, {a, b, z, a, y, z, x, y, z, x, b, z, 0, 0, -1},
                {x, b, z, x, y, z, x, y, c, x, b, c, -1, 0, 0}, {a, b, c, a, y, c, a, y, z, a, b, z, 1, 0, 0}};
        for (int f = 0; f < 6; f++) {
            float[] q = faces[f], uv = spot.of(f, f < 4 ? w : d, f < 2 ? d : h);
            Vector3f normal = m.transformDirection(new Vector3f(q[12], q[13], q[14])).normalize();
            for (int i = 0; i < 4; i++) {
                Vector3f at = m.transformPosition(new Vector3f(q[i * 3], q[i * 3 + 1], q[i * 3 + 2]));
                to.add(at.x, at.y, at.z, uv[0] + (i < 2 ? 0 : uv[2]), uv[1] + (i == 0 || i == 3 ? 0 : uv[3]), normal.x, normal.y, normal.z);
            }
        }
    }
}
