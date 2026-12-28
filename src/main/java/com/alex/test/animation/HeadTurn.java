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
    /** The same for a look on the way, and how much quicker it gets in a tick. */
    static final float SOFT_PACE = 3f, SOFT_START = 0.5f;
    /** Walking, it looks up or down at most this far: eyes do the rest, a head that dips to every hen looks odd. */
    public static final float WALKING_PITCH = 8f;

    /** So far down a reader has its face (tools/library, calm reading), and the furthest it is lifted out of the book. */
    static final float IN_BOOK = 26f, MOST_LIFT = 42f;

    /** How far a reader lifts its face to look {@code up} from level over the book. */
    public static float lift(float up) {
        return Math.max(0f, Math.min(MOST_LIFT, up + IN_BOOK));
    }

    /** That lift where the clip has the face at {@code clip}: never further up than {@code up}, whatever the clip does meanwhile. */
    public static float overBook(float lift, float up, float clip) {
        return Math.min(lift, Math.max(0f, up - clip));
    }

    /** How much of the way from the lines to the other the eyes are at that lift, 0 to 1. */
    public static float eyesUp(float lift) {
        return Math.max(0f, Math.min(1f, lift / (IN_BOOK / 2)));
    }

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

    /** As {@link #ease}, for a look on the way: it sets off slowly, goes at most {@link #SOFT_PACE} a tick, and settles. {@code before}: where it was a tick ago. */
    public static float softly(float before, float now, float to) {
        // Taken over from {@link #ease} in full swing (a talk just over) it would need 18 ticks to stop, and swing far past.
        float left = to - now, last = Math.max(-SOFT_PACE, Math.min(SOFT_PACE, now - before));
        if (Math.abs(left) < 0.1f && Math.abs(last) < 0.5f) return to;
        float want = Math.max(-SOFT_PACE, Math.min(SOFT_PACE, left * 0.15f));
        return now + Math.max(last - SOFT_START, Math.min(last + SOFT_START, want));
    }

    /** {@code turn}, or less of it where the clip ({@code clip}: how far it has turned the head by itself) already goes the same way. */
    public static float besideClip(float turn, float clip, boolean pitch) {
        float neck = pitch ? NECK_PITCH : NECK_YAW;
        if (turn > 0) return Math.max(0, Math.min(turn, neck - clip));
        return Math.min(0, Math.max(turn, -neck - clip));
    }

    private HeadTurn() {}
}
