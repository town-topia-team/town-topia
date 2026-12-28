package com.alex.test.village.golem.waking;

/**
 * The beats of a waking, in ticks of the one clock all three figures follow. No Minecraft types, so it can be tested.
 */
public final class WakingClock {

    public static final int LENGTH = 240;
    /** The golem stands where the statue stood; the caster's magic is paid for in this same tick. */
    public static final int SWAP = 160;
    /** The Sculptor's two last taps. */
    public static final int FIRST_TAP = 12, LAST_TAP = 26;
    /** The magic reaches the statue's feet, and has climbed to the top of its head. */
    public static final int REACHES_FEET = 62, REACHES_TOP = 150;

    private WakingClock() {}

    /** How far up the statue the light is, 0 at its feet to 1 at the top of its head. */
    public static float climbed(float tick) {
        float t = Math.max(0, Math.min(1, (tick - REACHES_FEET) / (REACHES_TOP - REACHES_FEET)));
        // Sets off slowly, as something heavy does, and is quick at the end.
        return t * t * (1.6F - 0.6F * t);
    }
}
