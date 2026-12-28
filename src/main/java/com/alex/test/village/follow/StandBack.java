package com.alex.test.village.follow;

import java.util.List;

/**
 * No way round somebody ({@link SideStep}): the villager stops a step before them and lets them go first, for at most
 * {@link #MOST} ticks, then goes on as if they were not there (2026-12-26). No Minecraft types.
 */
public final class StandBack {

    /** It never waits longer than this: nobody can shut a villager in by standing in its door. */
    public static final int MOST = 40;
    /** A wait that has begun looks for no way round sooner, or it stands for a tick and twitches off again. */
    public static final int LEAST = 6;
    /** A shorter one was hardly to be seen: nothing to nod about, and no long rest from waiting after it. */
    public static final int REAL = 10;
    /** It stops when it would be on them within so many ticks: from somebody who stands about 1.2 blocks off. */
    static final int SOON = 5;
    /** So near it would run into them. Further aside the two only brush shoulders, and it walks on. */
    static final double ON_THEM = 0.45;
    /** Nearer than this already (two bodies touch at 0.6), stopping helps nobody: it walks on out. */
    static final double TOO_NEAR = 0.62;
    /** It goes on when nobody is, or in {@link #COMING} ticks will be, nearer than this to the next bit of its line. */
    static final double CLEAR = 0.55;
    private static final double NEXT_BIT = 1.6;
    private static final int COMING = 10;

    private boolean waiting;
    private int ticks;
    private int who;

    /**
     * One tick: whether it stands still now.
     *
     * @param pace     blocks a tick it goes when it walks, whatever it does now
     * @param mayBegin whether a new wait may begin; one under way goes on
     */
    public boolean update(double x, double z, double pace, RouteLine line, double progress,
                          List<SideStep.Other> others, boolean mayBegin) {
        if (waiting) {
            if (++ticks < MOST) {
                for (SideStep.Other o : others) {
                    if (stillThere(line, progress, o)) {
                        who = o.id();
                        return true;
                    }
                }
            }
            waiting = false;
            return false;
        }
        if (!mayBegin) return false;
        for (SideStep.Other o : others) {
            if (Math.hypot(o.x() - x, o.z() - z) < TOO_NEAR || !runsInto(line, progress, pace, o)) continue;
            waiting = true;
            ticks = 0;
            who = o.id();
            return true;
        }
        return false;
    }

    public void end() {
        waiting = false;
    }

    public boolean waiting() { return waiting; }

    /** Ticks of the wait under way, or of the last one. */
    public int ticks() { return ticks; }

    /** Whom it waits for (their id). */
    public int who() { return who; }

    private static boolean runsInto(RouteLine line, double progress, double pace, SideStep.Other o) {
        for (int t = 1; t <= SOON; t++) {
            if (away(line, progress + pace * t, o.x() + o.vx() * t, o.z() + o.vz() * t) < ON_THEM) return true;
        }
        return false;
    }

    private static boolean stillThere(RouteLine line, double progress, SideStep.Other o) {
        for (int t = 0; t <= COMING; t += 2) {
            double ox = o.x() + o.vx() * t, oz = o.z() + o.vz() * t;
            for (double on = 0.0; on <= NEXT_BIT; on += 0.2) {
                if (away(line, progress + on, ox, oz) < CLEAR) return true;
            }
        }
        return false;
    }

    /** How far {@code (ox, oz)} is from the line's point {@code arc} from its start. */
    private static double away(RouteLine line, double arc, double ox, double oz) {
        int last = line.points() - 1;
        if (last == 0) return Math.hypot(line.x(0) - ox, line.z(0) - oz);
        int s = 0;
        while (s < last - 1 && line.arc(s + 1) < arc) s++;
        double span = line.arc(s + 1) - line.arc(s);
        double f = span < 1.0E-12 ? 1.0 : Math.max(0.0, Math.min(1.0, (arc - line.arc(s)) / span));
        return Math.hypot(line.x(s) + (line.x(s + 1) - line.x(s)) * f - ox, line.z(s) + (line.z(s + 1) - line.z(s)) * f - oz);
    }
}
