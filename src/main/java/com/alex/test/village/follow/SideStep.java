package com.alex.test.village.follow;

import java.util.List;

/**
 * A short way round somebody who stands or walks on a villager's line: out to one side of them, past, and
 * back onto the line. Gives only a point to aim at in place of the line's own ({@link LinePursuit}, which
 * goes on measuring how far along the line the villager is, and is not told).
 *
 * <p>Asked every tick, so the way follows somebody who moves. Where they will be when the two are level is
 * worked out from how they move now. The side that asks for the smaller curve wins and is kept until the
 * villager is past; only when that side closes and the other is free does it change over, once.
 *
 * <p>A way is taken only when it is whole: out, past and back onto the line, over ground {@link Ground} calls
 * free all along, never nearer than {@link #TOUCH} to anybody. Without one the answer is {@link Doing#NO_ROOM}
 * and nothing is aimed. No Minecraft in it.
 */
public final class SideStep {
    /** Their middle and the villager's this far apart in passing, where there is room... */
    public static final double WIDE = 0.85;
    /** ...or this far where it is narrow. Two bodies touch at 0.6. */
    public static final double TIGHT = 0.68;
    /** Never nearer than this on the way round. */
    public static final double TOUCH = 0.6;
    /** So much out for every block on, at the most, as a way round begins: about 40 degrees. */
    private static final double STEEPEST = 0.84;
    /** A corner of the way is cut no nearer to them than this: the body slides on a little in a turn. */
    static final double CUT = 0.65;
    /** The line passes them nearer than this: they are in the way. */
    static final double IN_THE_WAY = 0.65;
    /** The furthest the way goes from the line. The walker calls a body 1.5 off its line lost. */
    static final double WIDEST = 1.2;
    /** Only somebody met within so many ticks is looked at, and no further off than this now. */
    static final int HORIZON = 24;
    /** Once on the way round, they are followed for longer: the villager slows down in its turns. */
    private static final int HORIZON_ROUND = 45;
    static final double REACH = 6.0;
    /** The nearest to them that the way is back on the line. */
    private static final double SHORTEST_BACK = 0.9;
    /**
     * The way is back on the line this far past them; the first that has room. The last two are for somebody who goes the
     * same way slowly: while it comes back in, they walk on under it.
     */
    private static final double[] BACK = {1.7, 1.3, SHORTEST_BACK, 2.4, 3.2};
    /** On the way back: the line is met again this far ahead, the nearest first. */
    private static final double[] LATER = {1.3, 1.7, 2.2, 2.8};
    /** The line ends this short past them at the least, or they stand where it is going. */
    private static final double END_PAST = 0.7;
    /** How far ahead on the way the villager aims, as on its line. */
    private static final double LOOK = 1.0;
    /** A point nearer than this is no way to go: it stands there. */
    private static final double ON_ITSELF = 0.3;
    /** A narrow way counts as this much longer than it is. */
    private static final double NARROW_COSTS = 0.25;
    /** This near the line again, the way round is over. */
    private static final double BACK_ON_LINE = 0.12;
    /** The side it goes has been shut for so many ticks: the other one, or none. */
    private static final int SHUT = 3;
    /** After a way that came to nothing no new one for so many ticks. */
    private static final int REST = 20;
    /** No way round takes longer than so many ticks, whatever they do meanwhile; most take 25. */
    private static final int LONGEST = 120;
    private static final int TURNS_IN = 2;
    /** From a stand: so far straight to the side, the widest first (a body needs that much to come by at 0.6). */
    private static final double[] STEP_OUT = {1.1, 0.95};
    /** Somebody slower than this stands. */
    private static final double STANDS_STILL = 0.03;
    /** From a stand even somebody it nearly touches is gone round. */
    private static final double ON_THEM = 0.4;

    public enum Doing {
        /** Nobody in the way. */
        NOTHING,
        /** On the way round: aim at {@link #aimX}, {@link #aimZ}. */
        ROUND,
        /** Somebody is in the way and there is no way round. */
        NO_ROOM
    }

    /** Somebody else: where their middle is and how far they go in a tick. */
    public record Other(int id, double x, double z, double vx, double vz) {}

    /** Whether the body can go straight from {@code a} to {@code b}, over free and level ground all the way. */
    @FunctionalInterface
    public interface Ground {
        boolean clear(double ax, double az, double bx, double bz);
    }

    /** Where the villager and somebody come nearest, if it keeps to its line. */
    private record Meeting(Other who, int ticks, double arc, double x, double z) {}

    /** Out to the point beside them, then back to the line at {@code backArc}. */
    private record Way(int side, double sideX, double sideZ, double backArc, double cost) {}

    private int side;
    /** The way it is on began with a step straight to the side ({@link #STEP_OUT}). */
    private boolean stepsOut;
    private boolean stands;
    private int who;
    /** Past them, on the way back to the line. */
    private boolean returning;
    /** The point beside them it goes to first, and where the way meets the line again. */
    private double sideX, sideZ;
    private double backArc;
    private boolean changedSide;
    private int shut;
    private int rest;
    /** Ticks on the way it is on. */
    private int onIt;
    private double aimX, aimZ;
    private int metId;
    private double metAhead;
    private int metTicks;
    private int rounds;

    private RouteLine line;
    private double progress, pace, limit;
    private double x, z;
    private List<Other> others;
    private Ground ground;
    private double px, pz;
    /** The villager's place in {@link #x}, {@link #z} is that of so many ticks from now. */
    private int after;

    /**
     * One tick.
     *
     * @param pace     blocks a tick the villager goes
     * @param progress how far along {@code line} it is
     * @param limit    how far along the line the ground is plain: no way goes back onto it later than this
     */
    public Doing update(double x, double z, double pace, RouteLine line, double progress, double limit,
                        List<Other> others, Ground ground) {
        return update(x, z, pace, line, progress, limit, others, ground, false);
    }

    /** @param stands it has stopped before somebody who does not go on: from a stand it may turn any way, a step to the side too */
    public Doing update(double x, double z, double pace, RouteLine line, double progress, double limit,
                        List<Other> others, Ground ground, boolean stands) {
        this.stands = stands;
        this.x = x;
        this.z = z;
        this.pace = pace;
        this.line = line;
        this.progress = progress;
        this.limit = Math.min(limit, line.length());
        this.others = others;
        this.ground = ground;
        if (rest > 0) rest--;
        if (side != 0 && ++onIt > LONGEST) {
            end();
            rest = REST;
            return Doing.NO_ROOM;
        }

        if (side != 0 && returning) {
            if (goBack()) return Doing.ROUND;
            side = 0;
        }
        Meeting meeting = side != 0 ? meetingWith(who) : null;
        if (side != 0) {
            Other them = byId(who);
            if (them == null) {
                // Gone, or walked off: straight back to the line.
                return leave();
            }
            if (meeting == null || past(them) || beside() || outOfTheWay(meeting)) return leave();
            // The way it is on, as long as that is still whole: a new one every tick would swing about.
            Way way = stillGood() ? new Way(side, sideX, sideZ, backArc, 0.0) : best(meeting, side);
            if (way != null) {
                if (way.sideX != sideX || way.sideZ != sideZ) stepsOut = false;
                shut = 0;
                return take(meeting, way);
            }
            if (++shut < SHUT) {
                noteMeeting(meeting);
                return Doing.ROUND;
            }
            way = changedSide ? null : best(meeting, -side);
            if (way != null) {
                stepsOut = false;
                changedSide = true;
                shut = 0;
                return take(meeting, way);
            }
            end();
            rest = REST;
            noteMeeting(meeting);
            return Doing.NO_ROOM;
        }

        meeting = firstMeeting();
        if (meeting == null) return Doing.NOTHING;
        noteMeeting(meeting);
        if (rest > 0 && !stands) return Doing.NO_ROOM;
        Way left = best(meeting, 1), right = best(meeting, -1);
        stepsOut = left == null && right == null && stands;
        if (stepsOut) {
            left = stepOut(meeting, 1);
            right = stepOut(meeting, -1);
        }
        Way way = left == null ? right : right == null || left.cost <= right.cost ? left : right;
        if (way == null) return Doing.NO_ROOM;
        changedSide = false;
        shut = 0;
        onIt = 0;
        rounds++;
        return take(meeting, way);
    }

    /** Whatever it was doing is over; the next tick starts from nothing. */
    public void end() {
        side = 0;
        returning = false;
        shut = 0;
    }

    public boolean active() {
        return side != 0;
    }

    /** On a way round that begins with a step straight to the side, and not there yet. */
    public boolean stepsOut() {
        return side != 0 && stepsOut && !returning;
    }

    /** On a way round that has just been shut before it: whoever shut it may be waited for. */
    public boolean isShut() {
        return side != 0 && shut > 0;
    }

    /** Where along the line its way round comes back onto it; 0 when it is on none. */
    public double until() {
        return side != 0 ? backArc : 0.0;
    }

    private void noteMeeting(Meeting m) {
        metId = m.who.id;
        metTicks = m.ticks;
        metAhead = m.arc - progress;
    }

    private Doing take(Meeting m, Way way) {
        noteMeeting(m);
        side = way.side;
        who = m.who.id;
        returning = false;
        sideX = way.sideX;
        sideZ = way.sideZ;
        backArc = way.backArc;
        aimAlong(way.sideX, way.sideZ, true, m);
        return Doing.ROUND;
    }

    /** Past them, or they are out of the way: back to the line from here. */
    private Doing leave() {
        returning = true;
        if (goBack()) return Doing.ROUND;
        end();
        return Doing.NOTHING;
    }

    /**
     * One tick of the way back; false when it is on the line again, or the way back is shut. The place it goes
     * back to is kept, unless going straight there would brush against somebody: then a later one is taken.
     */
    private boolean goBack() {
        if (offLine() <= BACK_ON_LINE) return false;
        double to = Double.NaN;
        for (int i = -1; i < LATER.length && Double.isNaN(to); i++) {
            double arc = Math.min(limit, i < 0 ? backArc : progress + LATER[i]);
            if (arc < backArc && i >= 0 || arc <= progress + BACK_ON_LINE) continue;
            pointAt(arc);
            if (ground.clear(x, z, px, pz) && !meetsAnyone(px, pz, px, pz)) to = arc;
        }
        if (Double.isNaN(to)) {
            // Somebody is close by whichever way it goes: the shortest free one all the same.
            to = Math.min(limit, Math.max(backArc, progress + SHORTEST_BACK));
            pointAt(to);
            if (to <= progress + BACK_ON_LINE || !ground.clear(x, z, px, pz)) return false;
        }
        backArc = to;
        pointAt(to);
        aimAlong(px, pz, false, null);
        return true;
    }

    // ---- who is in the way --------------------------------------------------------------------------------------

    /** The first one it would walk into, keeping to its line. */
    private Meeting firstMeeting() {
        Meeting first = null;
        for (Other o : others) {
            double far = Math.hypot(o.x - x, o.z - z);
            // Already as good as on them (let through, or they stepped onto it): it walks on out.
            if (far > REACH || far < (stands ? ON_THEM : TIGHT)) continue;
            Meeting m = meeting(o, HORIZON);
            if (m == null || m.ticks == 0) continue;
            pointAt(m.arc);
            if (Math.hypot(m.x - px, m.z - pz) >= IN_THE_WAY) continue;
            if (first == null || m.ticks < first.ticks) first = m;
        }
        return first;
    }

    private Meeting meetingWith(int id) {
        Other o = byId(id);
        return o == null ? null : meeting(o, HORIZON_ROUND);
    }

    private Other byId(int id) {
        for (Other o : others) if (o.id == id) return o;
        return null;
    }

    /** Where the two are nearest within {@code horizon} ticks, the villager going along its line and they as they go now. */
    private Meeting meeting(Other o, int horizon) {
        int best = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (int t = 0; t <= horizon; t++) {
            pointAt(Math.min(line.length(), progress + pace * t));
            double d = Math.hypot(o.x + o.vx * t - px, o.z + o.vz * t - pz);
            if (d < nearest - 1.0E-9) {
                nearest = d;
                best = t;
            }
        }
        // Still coming nearer at the end of the horizon: not met yet.
        if (best == horizon) return null;
        return new Meeting(o, best, Math.min(line.length(), progress + pace * best), o.x + o.vx * best, o.z + o.vz * best);
    }

    /** The way it is on is free from here and leads round everybody as they go now. */
    private boolean stillGood() {
        pointAt(backArc);
        double bx = px, bz = pz;
        return ground.clear(x, z, sideX, sideZ) && ground.clear(sideX, sideZ, bx, bz) && !meetsAnyone(sideX, sideZ, bx, bz);
    }

    /** At the point beside them. */
    private boolean beside() {
        direction(progress);
        if (stepsOut) {
            if (Math.abs((sideX - x) * -pz + (sideZ - z) * px) < 0.15) return true;
            // It cut the corner and is past that point already: on from here, if that is free, never back to it.
            if ((sideX - x) * px + (sideZ - z) * pz > 0.0) return false;
            pointAt(backArc);
            return ground.clear(x, z, px, pz) && !meetsAnyone(px, pz, px, pz);
        }
        return (sideX - x) * px + (sideZ - z) * pz <= 0.0 || Math.hypot(sideX - x, sideZ - z) < 0.15;
    }

    /** They have gone off its line: no way round is needed any more. */
    private boolean outOfTheWay(Meeting m) {
        pointAt(m.arc);
        return Math.hypot(m.x - px, m.z - pz) > WIDE;
    }

    /** They are level with the villager or behind it, seen along the line. */
    private boolean past(Other o) {
        direction(progress);
        return (o.x - x) * px + (o.z - z) * pz <= 0.0;
    }

    // ---- the way round ------------------------------------------------------------------------------------------

    /** The cheapest whole way on that side ({@code 1} left, {@code -1} right of the way it goes), or null. */
    private Way best(Meeting m, int side) {
        Way wide = way(m, side, WIDE, 0.0), tight = way(m, side, TIGHT, NARROW_COSTS);
        return wide == null ? tight : tight == null || wide.cost <= tight.cost ? wide : tight;
    }

    private Way way(Meeting m, int side, double apart, double extra) {
        direction(m.arc);
        // Left of a body going (dx, dz) is (dz, -dx): Minecraft's z runs south.
        double sx = m.x + pz * side * apart, sz = m.z - px * side * apart;
        pointAt(m.arc);
        double off = Math.hypot(sx - px, sz - pz);
        // Beside them on the line itself already, on that side: no curve at all is asked for.
        if (off > WIDEST) return null;
        if (this.side == 0 && !stands && tooSteep(sx, sz)) return null;
        return backFrom(m, side, sx, sz, off + extra);
    }

    /** From a stand close before them: a step straight to the side, then past them. Null when there is no room, or they are on the move. */
    private Way stepOut(Meeting m, int side) {
        if (Math.hypot(m.who.vx, m.who.vz) > STANDS_STILL) return null;
        for (double out : STEP_OUT) {
            direction(progress);
            double sx = pz * side * out, sz = -px * side * out;
            pointAt(Math.min(limit, progress + 0.1));
            Way way = backFrom(m, side, px + sx, pz + sz, out);
            if (way != null) return way;
        }
        return null;
    }

    /** Over that point and back onto the line past them, or null. */
    private Way backFrom(Meeting m, int side, double sx, double sz, double cost) {
        if (!ground.clear(x, z, sx, sz)) return null;
        for (double back : BACK) {
            double arc = m.arc + back;
            if (arc > limit) {
                if (back != SHORTEST_BACK || limit < m.arc + END_PAST) continue;
                arc = limit;
            }
            pointAt(arc);
            double bx = px, bz = pz;
            if (!ground.clear(sx, sz, bx, bz) || meetsAnyone(sx, sz, bx, bz)) continue;
            if (this.side == 0 && !stands && tooLate(sx, sz, bx, bz)) continue;
            return new Way(side, sx, sz, arc, cost);
        }
        return null;
    }

    /** Somebody so close already that it would have to turn right out of its way: a dodge, not a curve. */
    private boolean tooSteep(double sx, double sz) {
        direction(progress);
        double on = (sx - x) * px + (sz - z) * pz, out = Math.abs((sx - x) * -pz + (sz - z) * px);
        return out > STEEPEST * on;
    }

    /** A body on its way does not turn at once: going straight on for {@link #TURNS_IN} ticks first, it would brush them. */
    private boolean tooLate(double sx, double sz, double bx, double bz) {
        double wasX = x, wasZ = z;
        direction(progress);
        x += px * pace * TURNS_IN;
        z += pz * pace * TURNS_IN;
        after = TURNS_IN;
        boolean late = meetsAnyone(sx, sz, bx, bz);
        after = 0;
        x = wasX;
        z = wasZ;
        return late;
    }

    private boolean meetsAnyone(double sx, double sz, double bx, double bz) {
        for (Other o : others) {
            double now = Math.hypot(o.x + o.vx * after - x, o.z + o.vz * after - z);
            if (now > REACH + WIDEST) continue;
            // Somebody already nearer than that: no way can keep further off than now.
            if (nearestOnWay(o, sx, sz, bx, bz) < Math.min(TOUCH, now) - 1.0E-6) return true;
        }
        return false;
    }

    /** How near the villager comes to {@code o} going from here to {@code s} and on to {@code b}, a tick at a time. */
    private double nearestOnWay(Other o, double sx, double sz, double bx, double bz) {
        double out = Math.hypot(sx - x, sz - z), back = Math.hypot(bx - sx, bz - sz);
        double nearest = Double.POSITIVE_INFINITY;
        int ticks = (int) Math.ceil((out + back) / pace);
        for (int i = 0; i <= ticks; i++) {
            int t = i + after;
            double gone = Math.min(out + back, pace * i);
            double wx, wz;
            if (gone < out) {
                wx = x + (sx - x) * gone / out;
                wz = z + (sz - z) * gone / out;
            } else {
                double f = back < 1.0E-9 ? 0.0 : (gone - out) / back;
                wx = sx + (bx - sx) * f;
                wz = sz + (bz - sz) * f;
            }
            nearest = Math.min(nearest, Math.hypot(o.x + o.vx * t - wx, o.z + o.vz * t - wz));
        }
        return nearest;
    }

    /**
     * Aims {@link #LOOK} ahead on the way over {@code s} back to the line and on along it, so its corners are
     * rounded. Where cutting the corner is not free it looks less far, a little at a time: aiming at the corner itself
     * until it stands on it would whip it round there.
     */
    private void aimAlong(double sx, double sz, boolean thenBack, Meeting m) {
        double toS = Math.hypot(sx - x, sz - z);
        aimX = sx;
        aimZ = sz;
        // Before a bend that turns back over it the way out and the way back lie on each other, and a point further on may be
        // where it stands already. It would spin there.
        boolean folds = false;
        if (stepsOut && thenBack) {
            pointAt(backArc);
            folds = (sx - x) * (px - sx) + (sz - z) * (pz - sz) < 0.0;
        }
        for (double look = LOOK; !folds && look > toS && look > 0.15; look -= 0.1) {
            onWay(sx, sz, thenBack, look - toS);
            double ax = px, az = pz;
            if ((stepsOut || Math.hypot(ax - x, az - z) >= Math.min(ON_ITSELF, toS)) && ground.clear(x, z, ax, az)
                    && (m == null || fromSegment(m.x, m.z, x, z, ax, az) >= Math.min(CUT, Math.hypot(m.x - x, m.z - z)) - 1.0E-6)) {
                aimX = ax;
                aimZ = az;
                return;
            }
        }
        if (toS < 0.2) {
            onWay(sx, sz, thenBack, LOOK - toS);
            aimX = px;
            aimZ = pz;
        }
    }

    /** The point {@code further} past {@code s} on the way back to the line and along it, into {@link #px}, {@link #pz}. */
    private void onWay(double sx, double sz, boolean thenBack, double further) {
        if (thenBack) {
            pointAt(backArc);
            double leg = Math.hypot(px - sx, pz - sz);
            if (further < leg) {
                px = sx + (px - sx) * further / leg;
                pz = sz + (pz - sz) * further / leg;
                return;
            }
            further -= leg;
        }
        pointAt(Math.min(Math.max(limit, backArc), backArc + further));
    }

    private static double fromSegment(double x, double z, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, len = dx * dx + dz * dz;
        double t = len < 1.0E-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (z - az) * dz) / len));
        return Math.hypot(ax + dx * t - x, az + dz * t - z);
    }

    // ---- the line -----------------------------------------------------------------------------------------------

    private double offLine() {
        pointAt(progress);
        return Math.hypot(px - x, pz - z);
    }

    /** The line's point {@code arc} from its start, into {@link #px}, {@link #pz}. */
    private void pointAt(double arc) {
        int last = line.points() - 1;
        if (last == 0) {
            px = line.x(0);
            pz = line.z(0);
            return;
        }
        int s = 0;
        while (s < last - 1 && line.arc(s + 1) < arc) s++;
        double span = line.arc(s + 1) - line.arc(s);
        double t = span < 1.0E-12 ? 1.0 : Math.max(0.0, Math.min(1.0, (arc - line.arc(s)) / span));
        px = line.x(s) + (line.x(s + 1) - line.x(s)) * t;
        pz = line.z(s) + (line.z(s + 1) - line.z(s)) * t;
    }

    /** Which way the line goes round {@code arc}, a corner's two stretches together, into {@link #px}, {@link #pz}. */
    private void direction(double arc) {
        double to = Math.min(line.length(), arc + 0.8), from = Math.max(0.0, Math.min(arc - 0.8, to - 0.8));
        pointAt(from);
        double ax = px, az = pz;
        pointAt(to);
        double dx = px - ax, dz = pz - az, len = Math.hypot(dx, dz);
        px = len < 1.0E-9 ? 1.0 : dx / len;
        pz = len < 1.0E-9 ? 0.0 : dz / len;
    }

    // ---- answers ------------------------------------------------------------------------------------------------

    public double aimX() { return aimX; }

    public double aimZ() { return aimZ; }

    /** Who is in the way (their id), after {@link Doing#ROUND} or {@link Doing#NO_ROOM}. */
    public int metId() { return metId; }

    /** How far ahead along the line the two meet, and in how many ticks. */
    public double metAhead() { return metAhead; }

    public int metTicks() { return metTicks; }

    /** Ways round begun so far. */
    public int rounds() { return rounds; }
}
