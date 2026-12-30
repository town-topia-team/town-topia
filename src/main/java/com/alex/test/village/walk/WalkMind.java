package com.alex.test.village.walk;

/**
 * What one walk decides about itself: when to look for a way, what a stuck means, when it is there and when there is no
 * way. No Minecraft in it, so that every rule can be tested by itself ({@code WalkMindTest}); {@link Walker} does what it says.
 *
 * <p>Two clocks: {@code now} is the game's time (how often it may plan), the watch for standing still counts only the
 * ticks the walk was really ticked: whoever rests on the way (the Toller at a toll) is not stuck.
 */
public final class WalkMind {

    /** How the walk goes right now. */
    public enum State { GOING, THERE, NO_WAY }

    /** Why there was no way the last time. */
    public enum Why {
        NONE,
        /** No tile to stand on near the goal. */
        NO_END,
        /** The body stands beside every tile. */
        OFF_THE_MAP,
        /** The map leads nowhere there. */
        NO_ROUTE,
        /** It has a way and does not get on. */
        STUCK,
        /** The search itself broke: says nothing about the way. */
        CRASHED
    }

    /**
     * What differs from body to body, in ticks and blocks.
     *
     * @param planEvery   at most one way looked for in so many ticks
     * @param planClose   the same behind somebody who walks about, and near the goal
     * @param close       so near counts as near
     * @param moved       somebody has walked on so far since the way was planned: a new one
     * @param movedClose  the same when near; once the way is walked to its end one tile is enough
     * @param stuckTries  stuck so many times: no way
     * @param routeTries  looked for in vain so many times: no way
     * @param stands      behind somebody: not a block further in so many ticks counts as stuck; 0: never
     * @param restStuck   after stuck too often the same goal is refused for so long; {@link #FOR_GOOD}: until another goal
     * @param restRoute   the same after no way was found
     */
    public record Habits(int planEvery, int planClose, double close, double moved, double movedClose, int stuckTries, int routeTries,
                         int stands, long restStuck, long restRoute) {}

    public static final long FOR_GOOD = Long.MAX_VALUE;
    /** Stuck again this far from the last time is another trouble, not the same one. */
    private static final double SAME_TROUBLE = 8;
    /** At the end of its way behind somebody: they stand on another tile, so it goes after them. */
    static final double NEXT_TILE = 0.9;
    /** But so many times the allowed number on one goal, wherever it was, is enough. */
    private static final int IN_ALL = 3;
    /** Pushed away from the end by so much more than it stood from it: it walks there again. */
    private static final double PUSHED = 1.5;

    private final Habits habits;
    private State state = State.GOING;
    private Why why = Why.NONE;
    private long plannedAt, restsUntil;
    private boolean atOnce = true, isNew = true, wasStale;
    private int stucks, stucksInAll, vain;
    private double stuckX, stuckY, stuckZ;
    private int ticks, gotOnAt;
    private double gotX, gotY, gotZ;
    private boolean watched;
    private double endedFrom;

    public WalkMind(Habits habits) { this.habits = habits; }

    /** Another goal: everything about the last one is forgotten, but how lately it planned (a little sooner than otherwise it may again). */
    public void fresh() {
        isNew = true;
        state = State.GOING;
        why = Why.NONE;
        restsUntil = 0;
        stucks = stucksInAll = vain = 0;
        wasStale = watched = false;
    }

    /** The next way may be looked for at once, however lately the last one was. */
    public void planNow() { atOnce = true; }

    public State state() { return state; }
    public Why why() { return why; }

    /** After a stuck it keeps to the tiles of the way themselves: no corner cut. */
    public boolean isExact() { return stucks > 0; }
    public int stucks() { return stucks; }

    /**
     * Whether a way should be looked for now (none is being looked for).
     *
     * @param walking  it has a way it walks on
     * @param moving   the goal is somebody who walks about
     * @param off      how far the goal lies from where it lay when the way was planned
     * @param far      how far the goal is
     * @param other    the way does not fit any more: another pace, another map
     */
    public boolean wantsAWay(long now, boolean walking, boolean moving, double off, double far, boolean other) {
        if (state == State.NO_WAY) {
            if (now < restsUntil) return false;
            fresh();
        }
        boolean near = far < habits.close;
        if (state == State.THERE && !other && (!moving || off < NEXT_TILE)) return false;
        if (walking && !other && !(moving && off > (near ? habits.movedClose : habits.moved))) return false;
        if (atOnce && !walking) return true;
        return now - plannedAt >= (isNew || moving && (near || !walking) ? habits.planClose : habits.planEvery);
    }

    /** A way is being looked for. */
    public void planned(long now) {
        plannedAt = now;
        atOnce = isNew = false;
        if (state == State.THERE) state = State.GOING;
    }

    /** Others were first this tick, it looks in the next one: until then it is on its way, not there. */
    public void waitsForItsTurn() {
        if (state == State.THERE) state = State.GOING;
    }

    /** One was found, it walks. */
    public void found() {
        state = State.GOING;
        why = Why.NONE;
        vain = 0;
        wasStale = false;
    }

    /** Something was built on it meanwhile: again at once, but not over and over in one go. */
    public void stale() {
        atOnce = !wasStale;
        wasStale = true;
    }

    /** The way was read only so far: the rest from here. */
    public void goesOn() { atOnce = true; }

    /** Looked for in vain, with none to walk on by. */
    public State inVain(long now, Why reason) {
        why = reason;
        if (++vain < habits.routeTries) return state = State.GOING;
        return refuse(now, habits.restRoute);
    }

    /** It has a way and does not get on, there. */
    public State stuck(long now, double x, double y, double z) {
        why = Why.STUCK;
        boolean same = stucks == 0 || sqr(x - stuckX, y - stuckY, z - stuckZ) <= SAME_TROUBLE * SAME_TROUBLE;
        stucks = same ? stucks + 1 : 1;
        stuckX = x;
        stuckY = y;
        stuckZ = z;
        watched = false;
        // The first time again at once. After that a moment later: something just built is on the map only a little after it stands there.
        if (stucks > 1) plannedAt = now;
        if (stucks < habits.stuckTries && ++stucksInAll < habits.stuckTries * IN_ALL) return state = State.GOING;
        return refuse(now, habits.restStuck);
    }

    private State refuse(long now, long rest) {
        restsUntil = rest == FOR_GOOD ? FOR_GOOD : now + rest;
        return state = State.NO_WAY;
    }

    /** The way is walked to its end; {@code fromEnd}: how far from it the body stands. */
    public void arrived(double fromEnd) {
        state = State.THERE;
        why = Why.NONE;
        stucks = stucksInAll = vain = 0;
        endedFrom = fromEnd;
        atOnce = true;
    }

    /** It stood at the end: is it still there, or was it pushed away and has to walk again? */
    public boolean wasPushedOff(double fromEnd) {
        if (state != State.THERE || fromEnd <= endedFrom + PUSHED) return false;
        state = State.GOING;
        atOnce = true;
        return true;
    }

    /** One tick on the way behind somebody: whether it has stood on one spot for too long. Every new way starts the walker's own watch over again, so that one never notices. */
    public boolean standsStill(double x, double y, double z) {
        ticks++;
        if (!watched || sqr(x - gotX, y - gotY, z - gotZ) > 1) {
            watched = true;
            gotX = x;
            gotY = y;
            gotZ = z;
            gotOnAt = ticks;
            return false;
        }
        return habits.stands > 0 && ticks - gotOnAt > habits.stands;
    }

    private static double sqr(double x, double y, double z) { return x * x + y * y + z * z; }
}
