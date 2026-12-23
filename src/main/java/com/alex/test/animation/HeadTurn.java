package com.alex.test.animation;

/**
 * The sums behind {@code client.TalkGaze}: how far a head turns to somebody on top of what a clip does with it. Degrees.
 * No Minecraft in here (plain JUnit tests).
 */
public final class HeadTurn {

    /** The furthest it is turned, to the side and up or down. */
    public static final float MOST_YAW = 60f, MOST_PITCH = 30f;
    /** The furthest from straight ahead turn and clip bring it together. */
    static final float NECK_YAW = 75f, NECK_PITCH = 45f;
    /** While he acts out a line of his own the clip has the lead: he looks only this much of the way. */
    public static final float SPEAKING = 0.7f;
    /** The most it moves in a tick. */
    private static final float PACE = 9f;

    /** Where the head should be turned for {@code off}, how far to the side (or up) the other is. */
    public static float aim(float off, float share, float most) {
        return Math.max(-most, Math.min(most, off)) * share;
    }

    /** One tick from {@code now} towards {@code to}: quick at first, slower as it gets there. */
    public static float ease(float now, float to) {
        float left = to - now;
        if (Math.abs(left) < 0.1f) return to;
        return now + Math.max(-PACE, Math.min(PACE, left * 0.35f));
    }

    /** {@code turn}, or less of it where the clip ({@code clip}: how far it has turned the head by itself) already goes the same way. */
    public static float besideClip(float turn, float clip, boolean pitch) {
        float neck = pitch ? NECK_PITCH : NECK_YAW;
        if (turn > 0) return Math.max(0, Math.min(turn, neck - clip));
        return Math.min(0, Math.max(turn, -neck - clip));
    }

    private HeadTurn() {}
}
