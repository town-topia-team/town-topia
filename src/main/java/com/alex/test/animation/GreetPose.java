package com.alex.test.animation;

/**
 * Client: what a greeting lays over its clip, for one villager: the chest turned to the side where the body cannot come
 * round (on a chair, on the way somewhere), arms lifted to the other's face, and small steps while the body turns on the
 * spot. Eased once a tick, drawn by client/GreetLayer. Degrees; {@code 0} to {@code 1} for the steps.
 *
 * <p>No Minecraft types in here: it is unit tested (GreetPoseTest).
 */
public final class GreetPose {

    /** The chest turns this share of the way to the side, at most so far; at a table less: the arms lie on it. */
    static final float CHEST_SHARE = 0.4f, CHEST_MOST = 30f, CHEST_TABLE = 14f;
    /** The most an arm is lifted or lowered. */
    static final float ARM_MOST = 38f;
    /** One step of one foot for so many degrees of turning; and turning this fast, the feet come up all the way. */
    static final float STEP = 32f, FULL = 7f;

    public float chest, chestBefore, arm, armBefore, steps, stepsBefore, phase, phaseBefore;

    /** Nothing to lay over it, and nothing on its way out. */
    public boolean still() {
        return chest == 0f && chestBefore == 0f && arm == 0f && armBefore == 0f && steps == 0f && stepsBefore == 0f;
    }

    /** Where the chest goes for somebody {@code off} degrees to the right. */
    public static float chestFor(float off, boolean table) {
        float most = table ? CHEST_TABLE : CHEST_MOST;
        // Straight ahead or nearly: the head alone.
        float beyond = Math.signum(off) * Math.max(0f, Math.abs(off) - 8f);
        return Math.max(-most, Math.min(most, beyond * CHEST_SHARE));
    }

    /**
     * One client tick.
     *
     * @param chestTo where the chest is to be
     * @param armTo   how far up the other's face is from the shoulder
     * @param turned  how far the body has turned on the spot this tick
     */
    public void tick(float chestTo, float armTo, float turned) {
        chestBefore = chest;
        armBefore = arm;
        stepsBefore = steps;
        phaseBefore = phase;
        chest = HeadTurn.ease(chest, chestTo) * 0.6f + chest * 0.4f;
        if (chestTo == 0f && Math.abs(chest) < 0.1f) chest = 0f;
        arm = HeadTurn.ease(arm, Math.max(-ARM_MOST, Math.min(ARM_MOST, armTo)));
        float to = Math.min(1f, Math.abs(turned) / FULL);
        steps += (to - steps) * (to > steps ? 0.6f : 0.4f);
        if (to == 0f && steps < 0.03f) steps = 0f;
        // The feet go on for the step they are in while the turn dies away.
        if (steps > 0f) phase += Math.max(Math.abs(turned) / STEP, 0.12f);
        else phase = phaseBefore = 0f;
    }

    /** How far up a foot is, 0 to 1, at {@code phase} steps into the turn: one foot, then the other. */
    public static float lift(float phase, boolean right) {
        float at = phase - 2f * (float) Math.floor(phase / 2f);
        if (right) at = at >= 1f ? at - 1f : -1f;
        else if (at >= 1f) at = -1f;
        return at < 0f ? 0f : (float) Math.sin(Math.PI * at);
    }

    /**
     * How much of the lift an arm takes that is {@code raised} degrees up from hanging: one at the side none, one held out
     * all of it, one straight up over the head little again.
     */
    public static float share(float raised) {
        return smooth((raised - 35f) / 35f) * (1f - 0.7f * smooth((raised - 125f) / 35f));
    }

    private static float smooth(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }
}
