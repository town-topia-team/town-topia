package com.alex.test.animation;

/**
 * What a villager on a ladder carries from tick to tick, eased, on this client only: which ladder, how much it has hold of
 * it, which way it goes. {@link ClimbBody} makes the pose out of it. No Minecraft in here (unit test, offline film).
 */
public final class ClimbState {

    /** A ladder's place in the world, in px (16 = a block). To the wall is ({@code wx}, {@code wz}); its right is (-wz, wx). */
    public static final class Ladder {
        public int wx, wz;
        /** How far the ladder's picture is along the way to the wall; the ladders beside each other, along its right. */
        public double plane, from, to;
        /** The lowest and the highest rung he can hold. */
        public double low, high;
        /** Nothing in the way over its top, on the wall's side. */
        public boolean open;
        /** The underside of something shut over it, or NaN. */
        public double lid = Double.NaN;
        /** The block of it he is at. */
        public int x, y, z;

        /** The same wall and the same row of ladders: hands may go on without letting go. */
        boolean sameRow(Ladder o) {
            return wx == o.wx && wz == o.wz && Math.abs(plane - o.plane) < 1 && o.from <= to && from <= o.to;
        }

        /** The one ladder block at block x, z whose wall is on the side ({@code wx}, {@code wz}). */
        public void at(int wx, int wz, int x, int z) {
            this.wx = wx;
            this.wz = wz;
            plane = ((x + 0.5) * wx + (z + 0.5) * wz) * 16 + ClimbBody.PLANE;
            from = ((x + 0.5) * -wz + (z + 0.5) * wx) * 16 - 8;
            to = from + 16;
        }
    }

    /** What the world says this tick. */
    public static final class Tick {
        public double x, y, z;
        /** The way his body points, degrees as in the game. */
        public float yaw;
        /** Feet at a ladder and off the floor, or null. */
        public Ladder ladder;
        public boolean onGround;
        /** The ladder he held is not there any more. */
        public boolean broken;
        /** The right arm is somebody else's; a block under the left; just hit. */
        public boolean busy, load, hurt;
    }

    private Ladder held;
    private double lastX, lastY, lastZ;
    private float lastYaw;
    private boolean seen;
    private static final int U = 0, TURN = 1, SIDE = 2, GOING = 3, STILL = 4, BUSY = 5, LOAD = 6, HURT = 7, FALLS = 8, OPEN = 9, LID = 10, CHEST = 11, TALK = 12, RUSH = 13, GAZE = 14, ALL = 15;
    private final float[] now = new float[ALL], was = new float[ALL];
    private double lid;

    /** Nothing of the ladder shows. */
    public boolean idle() {
        return now[U] <= 0f && was[U] <= 0f;
    }

    /** The ladder he has or had hold of, or null. */
    public Ladder held() {
        return held;
    }

    /** He has hold of a ladder (or is falling off one): what is only for people standing somewhere waits. */
    public boolean holds() {
        return now[U] > 0.3f;
    }

    public void forget() {
        java.util.Arrays.fill(now, 0f);
        java.util.Arrays.fill(was, 0f);
        held = null;
        seen = false;
    }

    /** A tick on the ground with nothing to show: only where he is, so that he takes hold from the side he comes from. */
    public void walks(double x, double y, double z, float yaw) {
        lastX = x;
        lastY = y;
        lastZ = z;
        lastYaw = yaw;
        held = null;
        seen = true;
    }

    public void tick(Tick t) {
        double dx = t.x - lastX, dy = t.y - lastY, dz = t.z - lastZ;
        // Put somewhere else, or seen for the first time.
        boolean jumped = !seen || dx * dx + dy * dy + dz * dz > 9;
        float yawBefore = lastYaw;
        lastX = t.x;
        lastY = t.y;
        lastZ = t.z;
        lastYaw = t.yaw;
        seen = true;
        if (jumped) {
            java.util.Arrays.fill(now, 0f);
            java.util.Arrays.fill(was, 0f);
            held = null;
            dx = dy = dz = 0;
        }
        if (t.ladder == null && idle()) {
            held = null;
            return;
        }
        System.arraycopy(now, 0, was, 0, ALL);

        boolean on = t.ladder != null, other = on && held != null && !held.sameRow(t.ladder);
        if (on && (held == null || other && now[U] <= 0f)) {
            held = t.ladder;
            other = false;
            java.util.Arrays.fill(now, 0f);
            now[TURN] = was[TURN] = toWall(t.yaw);
            now[SIDE] = was[SIDE] = -way(dx, dz);
            now[OPEN] = was[OPEN] = held.open ? 1f : 0f;
            now[LOAD] = was[LOAD] = t.load ? 1f : 0f;
            now[BUSY] = was[BUSY] = t.busy ? 1f : 0f;
            for (int i = 0; i < ALL; i++) was[i] = now[i];
        } else {
            if (on && !other) held = t.ladder;
            if (held == null) {
                forget();
                return;
            }
            // With the body, so that the two together stay on the wall while it comes round; the short way, until the body is turned at all.
            float came = rad(wrap(t.yaw - yawBefore));
            now[TURN] = now[U] <= ClimbBody.TURNS_FROM || now[U] >= 1f ? toWall(t.yaw) : now[TURN] + came;
            was[TURN] = now[TURN] - came;
        }
        // Off a ladder that is gone, or off its lower end: down he goes, arms out, till he lands.
        boolean falls = !on && !t.onGround && (dy < -0.2 && (t.broken || now[FALLS] > 0f) || dy < -0.3 && now[U] > 0.3f);
        ease(FALLS, falls ? 1f : 0f, falls ? 0.25f : 0.2f);
        if (falls) ease(U, 1f, 0.25f);
        else ease(U, on && !other ? 1f : 0f, other ? 0.34f : on ? 0.17f : 0.2f);
        if (!on && !falls && Math.hypot(dx, dz) > 0.01) ease(SIDE, way(dx, dz), 0.5f);
        if (on && now[U] >= 1f) now[SIDE] = 0f;
        ease(GOING, dy > 0.02 ? 1f : dy < -0.02 ? -1f : 0f, 0.2f);
        boolean stands = Math.abs(dy) < 0.012 && Math.hypot(dx, dz) < 0.02;
        ease(STILL, stands ? 1f : 0f, stands ? 0.15f : 0.25f);
        ease(RUSH, Math.abs(dy) > 0.16 ? 1f : 0f, 0.15f); // not a slide, which is 0.15
        ease(BUSY, t.busy ? 1f : 0f, 0.25f);
        ease(LOAD, t.load ? 1f : 0f, 0.2f);
        ease(HURT, t.hurt ? 1f : 0f, t.hurt ? 0.5f : 0.15f);
        ease(OPEN, held.open ? 1f : 0f, 0.2f);
        boolean shut = !Double.isNaN(held.lid);
        if (shut) lid = held.lid;
        ease(LID, shut ? 1f : 0f, 0.2f);
        // Hanging there and turned away from the wall: somebody talks to him (the server turns him to them). His feet stay.
        float away = -wrapped(now[TURN]);
        boolean talks = on && !t.busy && now[STILL] > 0.4f && now[U] >= 1f && Math.abs(away) > 0.35f;
        ease(TALK, talks ? 1f : 0f, 0.15f);
        now[CHEST] += ((talks ? clamp(away * 0.5f, 0.66f) : 0f) - now[CHEST]) * 0.25f;
        if (talks) now[GAZE] += (clamp(away, 1.6f) - now[GAZE]) * 0.3f;
        else if (now[TALK] <= 0f) now[GAZE] = 0f;
    }

    /** Fills {@code in} for this moment; false: nothing to draw. {@code size}: how big he is drawn. */
    public boolean frame(float partialTick, double x, double y, double z, float size, double time, int seed, ClimbBody.In in) {
        if (held == null || idle()) return false;
        in.u = at(U, partialTick);
        in.turn = at(TURN, partialTick);
        in.side = at(SIDE, partialTick);
        in.going = at(GOING, partialTick);
        in.still = at(STILL, partialTick);
        in.rush = at(RUSH, partialTick);
        in.busy = at(BUSY, partialTick);
        in.load = at(LOAD, partialTick);
        in.hurt = at(HURT, partialTick);
        in.falls = at(FALLS, partialTick);
        in.open = at(OPEN, partialTick);
        in.chest = at(CHEST, partialTick);
        in.talk = at(TALK, partialTick);
        in.gaze = at(GAZE, partialTick);
        in.shut = at(LID, partialTick);
        in.feet = y * 16;
        in.lid = (float) (lid - in.feet);
        in.along = (x * -held.wz + z * held.wx) * 16;
        in.wall = (float) (held.plane - (x * held.wx + z * held.wz) * 16);
        in.from = held.from;
        in.to = held.to;
        in.low = held.low;
        in.high = held.high;
        in.size = size;
        in.time = time;
        in.seed = seed;
        return true;
    }

    /** From the way he points to the wall, radians to his left, the short way round. */
    private float toWall(float yaw) {
        float wall = (float) Math.toDegrees(Math.atan2(-held.wx, held.wz));
        return rad(wrap(yaw - wall));
    }

    /** Which way he moves along the wall: 1 to its right, -1 to its left, 0 when mostly to or from it. */
    private float way(double dx, double dz) {
        double along = dx * -held.wz + dz * held.wx, to = dx * held.wx + dz * held.wz;
        return Math.abs(along) > Math.abs(to) && Math.abs(along) > 0.01 ? (float) Math.signum(along) : 0f;
    }

    private void ease(int what, float to, float step) {
        float d = to - now[what];
        now[what] = Math.abs(d) <= step ? to : now[what] + Math.signum(d) * step;
    }

    private float at(int what, float partialTick) {
        return was[what] + (now[what] - was[what]) * partialTick;
    }

    private static float clamp(float x, float most) {
        return Math.max(-most, Math.min(most, x));
    }

    private static float wrapped(float radians) {
        return rad(wrap((float) Math.toDegrees(radians)));
    }

    private static float rad(float degrees) {
        return degrees * (float) (Math.PI / 180);
    }

    private static float wrap(float degrees) {
        float d = degrees % 360f;
        return d >= 180f ? d - 360f : d < -180f ? d + 360f : d;
    }
}
