package com.alex.test.entity.merchant;

import com.alex.test.animation.HeadTurn;

/**
 * Client side, one per merchant: how far his head is turned to whom he looks at, on top of the clip (plan
 * docs/features/visitors/2026-12-30-merchant-head-and-sounds.plan.md, round 1). Minecraft's own number for it
 * (his head's facing against his body's) has no limit while he stands with his body held to the counter: it went right
 * round to his back, at 200 degrees a second. Here it stays what a neck does, sets off slowly and settles, and lets
 * go of whoever walks round behind him. Degrees: yaw to his right, pitch up. No Minecraft in here (unit-tested).
 */
public final class MerchantGaze {

    /** The furthest he turns to the side, up and down (down further: he reads a letter in his hand). */
    static final float MOST_YAW = 45f, MOST_UP = 20f, MOST_DOWN = 30f;
    /** How much of the way to the other he turns: the eyes do the rest. */
    static final float SHARE = 0.8f;
    /** Further round than this he lets go and looks ahead; back inside the second he looks again. */
    static final float LETS_GO = 80f, LOOKS_AGAIN = 65f;
    /**
     * While Minecraft's number still runs (10 degrees a tick and more) nobody knows where it will stop: he waits for it, or
     * his head would set off after somebody behind him and turn back half-way.
     */
    private static final float RUNNING = 8f;

    private float yaw, yawBefore, pitch, pitchBefore;
    private float wantYaw, wantPitch, offBefore;
    private boolean lookedAway;

    /** Once a client tick: {@code off} and {@code up}, how far to the side and up he would have to look. */
    public void tick(float off, float up) {
        if (Math.abs(off - offBefore) < RUNNING) {
            lookedAway = Math.abs(off) > (lookedAway ? LOOKS_AGAIN : LETS_GO);
            wantYaw = lookedAway ? 0f : HeadTurn.aim(off * SHARE, 1f, MOST_YAW);
            wantPitch = lookedAway ? 0f : Math.max(-MOST_DOWN, Math.min(MOST_UP, up * SHARE));
        }
        offBefore = off;
        float yawNow = yaw, pitchNow = pitch;
        yaw = HeadTurn.softly(yawBefore, yawNow, wantYaw);
        pitch = HeadTurn.softly(pitchBefore, pitchNow, wantPitch);
        yawBefore = yawNow;
        pitchBefore = pitchNow;
    }

    public float yaw(float partialTick) { return yawBefore + (yaw - yawBefore) * partialTick; }

    public float pitch(float partialTick) { return pitchBefore + (pitch - pitchBefore) * partialTick; }
}
