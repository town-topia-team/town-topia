package com.alex.test.animation;

/**
 * Client: what lies over a villager's walk, whichever walk it is ({@link WalkStyle}): it leans into a start and settles back
 * at a stop, leans into a curve, climbs and goes down stairs, gives in the knees as it lands, turns a shoulder to
 * somebody it passes closely; and how light or tired its day has made it. Eased once a tick, drawn by client/WalkLayer.
 * Only the picture: nothing here moves the villager.
 *
 * <p>No Minecraft types in here: it is unit tested (WalkBodyTest).
 */
public final class WalkBody {

    /** Switches for looking at it ({@code /walkfeel body|looks|mood on|off}); all on again after a restart. */
    public static volatile boolean body = true, looks = true, mood = true;

    /** What is eased: how much of all this shows on the body, on the walk's legs and on its arms; then each part of it. */
    public static final int FREE = 0, LEGS = 1, ARMS = 2, LEAN = 3, TILT = 4, UP = 5, DOWN = 6, GIVE = 7, PASS = 8,
            TIRED = 9, HAPPY = 10, TIPSY = 11, TOOL = 12,
            /** How much of its day shows in how it holds itself (through {@link #smooth}): comes and goes far slower than the legs, or it nods at every halt (12-26). */
            BEARING = 13, COUNT = 14;

    /** Most degrees: forward at a start, back at a stop; to the side in a curve; the shoulder. */
    static final float LEAN_ON = 5f, LEAN_BACK = 3f, TILT_MOST = 2.5f, PASS_MOST = 14f;
    /** A change of pace that would lean it less than this is a corner or a step, no start and no stop: it rocked at every one of them, and its head with it (12-26). */
    private static final float NO_LEAN = 3f;
    /** Turning slower than this (degrees a tick) is no curve. */
    private static final float CURVE = 0.8f;
    /** Tired from half past five until bedtime, all of it by seven (ticks of the day). */
    private static final int EVENING = 11500, NIGHTFALL = 13000, MORNING = 23000;

    public final float[] now = new float[COUNT], before = new float[COUNT];
    /** The middle of the arms' swing ({@link WalkStyle#arms}), going over from one walk's to another's as the clip does. */
    public final float[] middle = new float[4], middleBefore = new float[4];
    private float quick, slow, turning, climbing, kick, passing;

    /** What a tick has to go by; filled in anew each time. */
    public static final class Seen {
        /** Its body is its own (no work, talk, greeting, seat, bed, run); it walks; its arms swing with the walk. */
        public boolean free, walks, arms;
        /** Blocks this tick over the ground, as a share of the ordinary walk; and up (+) or down, 0 in a jump or on a ladder. */
        public float pace, rise;
        /** Degrees its body turned to its right this tick. */
        public float turned;
        /** Landed this tick, having come down so fast (blocks a tick); 0 when it did not. Up to 0.23 is a stair or a single block. */
        public float landed;
        /** Somebody close: to its right (+1) or left (-1), times how close, 0 to 1. */
        public float passing;
        public boolean tool, happy, tipsy, weary;
        /** Goes tired in the evening (the watch does not), and the time of the day. */
        public boolean tires;
        public int dayTime;
        /** The middle of the arms' swing in the walk shown. */
        public float[] middle = WalkStyle.PLAIN.arms;
    }

    /** Nothing to draw, and nothing on its way out. */
    public boolean still() {
        return now[FREE] == 0f && before[FREE] == 0f;
    }

    /** Too far off to be seen: all of it gone at once. */
    public void clear() {
        java.util.Arrays.fill(now, 0f);
        java.util.Arrays.fill(before, 0f);
        quick = slow = turning = climbing = kick = passing = 0f;
    }

    public void tick(Seen s) {
        boolean fresh = still();
        System.arraycopy(now, 0, before, 0, COUNT);
        now[FREE] = to(now[FREE], s.free ? 1f : 0f, 0.2f);
        now[LEGS] = to(now[LEGS], s.free && s.walks ? 1f : 0f, 0.2f);
        now[ARMS] = to(now[ARMS], s.free && s.walks && s.arms ? 1f : 0f, 0.15f);
        now[BEARING] = to(now[BEARING], s.walks ? 1f : 0f, 0.04f);
        if (fresh) before[BEARING] = now[BEARING] = s.walks ? 1f : 0f;
        for (int i = 0; i < middle.length; i++) {
            middleBefore[i] = fresh ? s.middle[i] : middle[i];
            middle[i] = fresh ? s.middle[i] : middle[i] + (s.middle[i] - middle[i]) * 0.25f;
        }

        boolean on = body && s.free;
        // Its own pace even while something else has the body: free again in the middle of a walk is no start.
        float pace = clamp(s.pace, 0f, 1.3f);
        if (fresh) quick = slow = pace;
        // The pace against what it was a moment ago: forward as it sets off, back as it stops, nothing at a steady walk.
        quick += (pace - quick) * 0.5f;
        slow += (pace - slow) * 0.16f;
        float push = (quick - slow) * 16f;
        // Eased: many a walk halts for two ticks at a door or a corner, and the lean went there and back in one (12-26).
        now[LEAN] = on ? ease(now[LEAN], clamp(push - clamp(push, -NO_LEAN, NO_LEAN), -LEAN_BACK, LEAN_ON), 0.3f) : to(now[LEAN], 0f, 1f);

        // The body only: a villager going round a post turns 100 degrees and back in a second, and a head that went ahead of that flung about (12-26).
        turning += ((s.free ? clamp(s.turned, -20f, 20f) : 0f) - turning) * 0.2f;
        float curve = !on || Math.abs(turning) < CURVE ? 0f : turning - Math.signum(turning) * CURVE;
        now[TILT] = ease(now[TILT], clamp(curve * 0.7f, -TILT_MOST, TILT_MOST) * Math.min(1f, pace), 0.2f);

        climbing += ((on && s.walks ? clamp(s.rise, -0.3f, 0.3f) : 0f) - climbing) * 0.22f;
        now[UP] = ease(now[UP], clamp((climbing - 0.03f) / 0.08f, 0f, 1f), 0.35f);
        now[DOWN] = ease(now[DOWN], clamp((-climbing - 0.03f) / 0.08f, 0f, 1f), 0.35f);

        if (on && s.landed > 0f) kick = Math.max(kick, clamp((s.landed - 0.23f) / 0.15f, 0f, 1f));
        now[GIVE] = ease(now[GIVE], kick, 0.6f);
        kick = kick < 0.02f ? 0f : kick * 0.6f;

        // Eased twice: the shoulder sets off softly too.
        passing = ease(passing, looks && s.free && s.walks ? clamp(s.passing, -1f, 1f) * PASS_MOST : 0f, 0.3f);
        now[PASS] = ease(now[PASS], passing, 0.35f);

        now[TIRED] = to(now[TIRED], !mood ? 0f : Math.max(s.tires ? evening(s.dayTime) : 0f, s.weary ? 0.7f : 0f), 0.02f);
        now[HAPPY] = to(now[HAPPY], mood && s.happy ? 1f - now[TIRED] : 0f, 0.02f);
        now[TIPSY] = to(now[TIPSY], mood && s.tipsy ? 1f : 0f, 0.02f);
        now[TOOL] = to(now[TOOL], mood && s.tool ? 1f : 0f, 0.1f);
        if (fresh && mood) {
            // Nobody saw it a moment ago: as it is, not on the way there.
            now[TIRED] = Math.max(s.tires ? evening(s.dayTime) : 0f, s.weary ? 0.7f : 0f);
            now[HAPPY] = s.happy ? 1f - now[TIRED] : 0f;
            now[TIPSY] = s.tipsy ? 1f : 0f;
            now[TOOL] = s.tool ? 1f : 0f;
            for (int i = TIRED; i <= TOOL; i++) before[i] = now[i];
        }
    }

    /** 0 by day, 1 at night, in between towards the evening. */
    static float evening(int dayTime) {
        int t = Math.floorMod(dayTime, 24000);
        return t >= MORNING ? 0f : smooth((t - EVENING) / (float) (NIGHTFALL - EVENING));
    }

    /** How much of the walk's swing an arm keeps; {@code own}: its own ({@link WalkStyle#swingOf}). */
    public static float swing(float own, float tired, float happy, float tool) {
        return clamp(own * (1f - 0.3f * tired) * (1f + 0.1f * happy) * (1f - 0.45f * tool), 0.3f, 1.25f);
    }

    /** How far the foot is up in the walk, 0 to 1, at {@code round} of it: it leaves a little after the other has landed. */
    public static float inAir(double round, boolean left) {
        float[] lands = FootSteps.lands(WalkStyle.PLAIN.clip);
        double to = lands[left ? 0 : 1], from = lands[left ? 1 : 0] + 0.07;
        double x = frac(round - from) / frac(to - from);
        return x < 1 ? (float) Math.pow(Math.sin(Math.PI * x), 1.5) : 0f;
    }

    /** The most a knee bends on a stair, degrees: further and the leg's texture is pulled out of shape. */
    public static final float KNEE_MOST = 85f;

    /** How much further a knee may bend by {@code more} when it is bent by {@code bent} already. */
    public static float knee(float bent, float more) {
        return Math.min(more, Math.max(0f, KNEE_MOST - bent));
    }

    /** How long a leg is from hip to foot, px, its thigh so far forward and its knee so far bent (radians). */
    public static float reach(float thigh, float knee) {
        return (float) (6 * Math.cos(thigh) + 6 * Math.cos(thigh - knee));
    }

    private static double frac(double x) {
        return x - Math.floor(x);
    }

    /** Evenly, so much a tick. */
    private static float to(float now, float to, float step) {
        return now < to ? Math.min(to, now + step) : Math.max(to, now - step);
    }

    private static float ease(float now, float to, float share) {
        float next = now + (to - now) * share;
        return to == 0f && Math.abs(next) < 0.01f ? 0f : next;
    }

    private static float clamp(float x, float least, float most) {
        return Math.max(least, Math.min(most, x));
    }

    public static float smooth(float t) {
        t = clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
