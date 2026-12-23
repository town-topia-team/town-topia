package com.alex.test.animation;

/**
 * A guard's or captain's blows with sword and shield, one clip each (tools/guard, 12-22). Every clip is one second long and
 * lands at {@link #CONTACT_TICK}; {@link #speed} paces it so the blade arrives on the tick the server deals the damage.
 *
 * <p>The two cuts chain: the one from the right ends coiled at his left hip, where the one back from the left starts.
 * The server picks the blow as it starts (GuardActivity, DrillActivity); clients read it off the synced work sequence, as
 * with the lumberjack's show ({@link LumberShow}), so nothing else is sent.
 */
public enum GuardSwing {
    /** Down from over his right shoulder. */
    CUT_RIGHT("guard_cut_right", false, true, false),
    /** Back up and across from his left hip. */
    CUT_LEFT("guard_cut_left", true, false, false),
    /** A lunging stab: at an enemy that backs away, or stepping back in after a shove. */
    THRUST("guard_thrust", false, false, true),
    /** Level and wide, through everyone in front of him (the sweep skill, with a second enemy in reach). */
    SWEEP("guard_sweep", false, true, false),
    /** The shield rammed into the enemy: the blow that knocks it back. */
    BASH("guard_bash", false, false, true);

    /** Every clip's length, and the clip tick its blow lands on. */
    public static final float CLIP_TICKS = 20f, CONTACT_TICK = 12.2f;
    /** Blend in, in clip ticks: from whatever he was doing, and from the end of the blow this one carries on from. */
    public static final int BLEND = 3, CHAIN_BLEND = 1;
    /** A blow starting at his left hip follows the one that ended there within this many ticks, else he starts afresh. */
    public static final int CHAIN_GAP_TICKS = 6;

    private static final GuardSwing[] ALL = values();

    /** The clip's name in guard.animation.json; {@link #walkClip} is the same without legs. */
    public final String clip;
    /** Coiled at his left hip as it starts / as it ends, instead of standing ready. */
    public final boolean startsLeft, endsLeft;
    /** Has a version without legs, for stepping in while it plays. */
    public final boolean movable;

    GuardSwing(String clip, boolean startsLeft, boolean endsLeft, boolean movable) {
        this.clip = clip;
        this.startsLeft = startsLeft;
        this.endsLeft = endsLeft;
        this.movable = movable;
    }

    public String walkClip() { return clip + "_walk"; }

    /** The blow a work sequence stands for. */
    public static GuardSwing forSequence(int sequence) { return ALL[Math.floorMod(sequence, ALL.length)]; }

    /** Whether he steps in during the blow a work sequence stands for, so the clip leaves the legs to the walk. */
    public static boolean stepsIn(int sequence) {
        return Math.floorMod(sequence, 2 * ALL.length) >= ALL.length && forSequence(sequence).movable;
    }

    /**
     * The next work sequence after {@code sequence} that stands for this blow, stepping in or not (always a new number, so
     * the clip restarts).
     */
    public int sequenceAfter(int sequence, boolean steppingIn) {
        return sequence + 1 + Math.floorMod(ordinal() + (steppingIn && movable ? ALL.length : 0) - (sequence + 1), 2 * ALL.length);
    }

    /** Clip speed, blend in left out, that lands the blow {@code strikeTicks} after the start. */
    public static float speed(int strikeTicks) { return CONTACT_TICK / Math.max(1, strikeTicks); }

    /**
     * How much faster it plays to make up for a blend in of {@code blend} clip ticks: GeckoLib plays the blend first, at the
     * clip's speed, and only then starts the clip, so without this the blade came that much behind the blow.
     */
    public static float blendPace(int blend) { return (CONTACT_TICK + blend) / CONTACT_TICK; }

    /** The cut that comes next: back from the left when the last blow has just ended there, else from the right. */
    public static GuardSwing nextCut(GuardSwing last, int ticksSinceItEnded, int gap) {
        return last != null && last.endsLeft && ticksSinceItEnded <= gap ? CUT_LEFT : CUT_RIGHT;
    }
}
