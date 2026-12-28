package com.alex.test.village.follow;

import java.util.List;

/**
 * Somebody walks slowly ahead on the villager's line, the same way, and there is no way past them ({@link SideStep}): it
 * takes their pace and stays a step behind, for at most {@link #MOST} ticks, then goes on as if they were not there
 * (2026-12-27). Without it it caught up and walked through them: {@link StandBack} sees nobody it would run into, so
 * slowly does it come nearer. No Minecraft types.
 */
public final class KeepBehind {

    /** It never stays behind longer than this at a stretch, and then not again for {@link #REST}. */
    public static final int MOST = 120;
    static final int REST = 120;
    /** From this near on it goes no faster than they do... */
    static final double GAP = 1.8;
    /** ...and nearer than this a little slower, until it is this far off again. */
    static final double CLOSE = 1.05;
    private static final double DROPS_BACK = 0.75;
    /** Slower than this they stand ({@link StandBack}). */
    private static final double SLOWEST = 0.03;
    /** Their middle this near the line. */
    private static final double ON_LINE = 0.5;
    private static final double STEP = 0.15;

    /** So long without anybody ahead and the count starts again. */
    private static final int FORGETS = 40;

    private int ticks;
    private long last = Long.MIN_VALUE / 2, restUntil = Long.MIN_VALUE / 2;

    /**
     * One tick: the pace to go at, in blocks a tick; {@code pace} itself when nobody is in the way.
     *
     * @param now the world's ticks; the count belongs to the villager, not to its route, which may change under way
     */
    public double pace(long now, double x, double z, double pace, RouteLine line, double progress, List<SideStep.Other> others) {
        if (now < restUntil) return pace;
        double slowest = pace;
        for (SideStep.Other o : others) {
            // On them already: it walks on out, or it would stay inside them for as long as they go.
            if (Math.hypot(o.x() - x, o.z() - z) < StandBack.TOO_NEAR) continue;
            slowest = Math.min(slowest, behind(o, pace, line, progress));
        }
        if (slowest >= pace) return pace;
        if (now - last > FORGETS) ticks = 0;
        last = now;
        if (++ticks >= MOST) {
            ticks = 0;
            restUntil = now + REST;
            return pace;
        }
        return slowest;
    }

    private static double behind(SideStep.Other o, double pace, RouteLine line, double progress) {
        double best = ON_LINE, at = -1;
        for (double on = STEP; on <= GAP + ON_LINE; on += STEP) {
            double away = Math.hypot(x(line, progress + on) - o.x(), z(line, progress + on) - o.z());
            if (away < best) {
                best = away;
                at = on;
            }
        }
        if (at < 0 || at > GAP) return pace;
        // Which way the line goes where they are, and how much of their pace goes that way.
        double from = progress + at, dx = x(line, from + 0.4) - x(line, from - 0.4), dz = z(line, from + 0.4) - z(line, from - 0.4);
        double len = Math.hypot(dx, dz);
        if (len < 1.0E-6) return pace;
        double along = (o.vx() * dx + o.vz() * dz) / len, across = Math.abs(o.vx() * dz - o.vz() * dx) / len;
        if (along < SLOWEST || along >= pace || across > along * 0.5) return pace;
        return at < CLOSE ? along * DROPS_BACK : along;
    }

    private static double x(RouteLine line, double arc) { return at(line, arc, true); }

    private static double z(RouteLine line, double arc) { return at(line, arc, false); }

    private static double at(RouteLine line, double arc, boolean x) {
        int last = line.points() - 1, s = 0;
        if (last == 0) return x ? line.x(0) : line.z(0);
        while (s < last - 1 && line.arc(s + 1) < arc) s++;
        double span = line.arc(s + 1) - line.arc(s);
        double f = span < 1.0E-12 ? 1.0 : Math.max(0.0, Math.min(1.0, (arc - line.arc(s)) / span));
        return x ? line.x(s) + (line.x(s + 1) - line.x(s)) * f : line.z(s) + (line.z(s + 1) - line.z(s)) * f;
    }
}
