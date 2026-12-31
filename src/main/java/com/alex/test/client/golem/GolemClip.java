package com.alex.test.client.golem;

import com.alex.test.client.golem.GolemGait.Part;
import com.alex.test.client.golem.GolemGait.Pose;

/**
 * One keyed move of the golem (sit down, hold out a flower, crumble). Plain numbers, straight lines between dense keys,
 * in the drawn model's space (see {@link GolemGait}). No Minecraft types.
 *
 * @param length   seconds
 * @param loop     starts over at the end
 * @param holdFrom while the golem is told to stay in the move, it goes round between these two moments ...
 * @param holdTo   ... and plays the rest once it is let go; both 0 for a move without a hold
 * @param legs     whether it takes the hips and legs too; a move without them can be done while walking
 * @param flower   from when to when a flower is in its hand, seconds; null for none
 * @param look     how much the golem still looks at what it looks at, 0 to 1
 * @param turns    by {@link Part}: its turn keys, null when the move leaves it alone
 * @param shifts   by {@link Part}: its shift keys, null likewise
 * @param load     the trunk it handles in this move, null for none
 */
record GolemClip(String name, double length, boolean loop, double holdFrom, double holdTo, boolean legs, double look,
                 double[] flower, Track[] turns, Track[] shifts, Load load) {

    /** A trunk in its hands or on its shoulder, in the space of its chest: where its middle is and how it is turned; it lies along x. */
    record Load(Track turns, Track shifts) {}

    /** Seconds from the hold, wherever it is in its round, over into the end of the move. */
    private static final double LETS_GO = 0.3;

    /** Keys in time order; {@code values} holds three numbers per key. */
    record Track(double[] times, double[] values) {

        double at(double t, int axis) {
            int last = times.length - 1;
            if (t <= times[0]) return values[axis];
            if (t >= times[last]) return values[last * 3 + axis];
            int lo = 0, hi = last;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (times[mid] <= t) lo = mid;
                else hi = mid;
            }
            double f = (t - times[lo]) / (times[hi] - times[lo]);
            double a = values[lo * 3 + axis], b = values[hi * 3 + axis];
            return a + (b - a) * f;
        }
    }

    boolean holds() {
        return holdTo > holdFrom;
    }

    /**
     * The moment of the move to draw, {@code elapsed} seconds after it began.
     *
     * @param released when it was let go, in seconds after it began; negative while it is still held
     */
    double time(double elapsed, double released) {
        if (elapsed <= 0) return 0;
        if (loop) return elapsed % length;
        if (!holds()) return Math.min(elapsed, length);
        double leaves = Math.max(released, holdFrom);
        if (released < 0 || elapsed < leaves) return round(elapsed);
        return Math.min(holdTo + elapsed - leaves, length);
    }

    /** That long after it began, were it never let go. */
    private double round(double elapsed) {
        return elapsed <= holdFrom ? elapsed : holdFrom + (elapsed - holdFrom) % (holdTo - holdFrom);
    }

    /** Whether the move is over that long after it began. */
    boolean over(double elapsed, double released) {
        if (loop) return released >= 0;
        if (holds() && released < 0) return false;
        return time(elapsed, released) >= length;
    }

    /** Lays the move as it is that long after it began. Let go, it slides out of its hold into its end, so nothing jumps. */
    void lay(Pose onto, double elapsed, double released, double weight) {
        double left = holds() && released >= 0 ? elapsed - Math.max(released, holdFrom) : -1;
        if (left <= 0 || left >= LETS_GO) {
            lay(onto, time(elapsed, released), weight);
            return;
        }
        lay(onto, round(elapsed), weight);
        lay(onto, time(elapsed, released), weight * GolemGait.smooth(left / LETS_GO));
    }

    /** Lays one moment of the move over a pose: {@code weight} 1 is the move alone. */
    void lay(Pose onto, double t, double weight) {
        if (weight <= 0) return;
        for (Part part : Part.values()) {
            int i = part.ordinal();
            if (!legs && isLegs(part)) continue;
            for (int axis = 0; axis < 3; axis++) {
                double turn = turns[i] == null ? 0 : turns[i].at(t, axis);
                double shift = shifts[i] == null ? 0 : shifts[i].at(t, axis);
                onto.turn[i][axis] += (turn - onto.turn[i][axis]) * weight;
                onto.shift[i][axis] += (shift - onto.shift[i][axis]) * weight;
            }
        }
    }

    /** A move without legs of its own can still ask the walk to keep the hips low: its hips' shift down, in pixels. */
    double crouch(double t) {
        Track hips = shifts[Part.HIPS.ordinal()];
        return legs || hips == null ? 0 : Math.max(0, -hips.at(t, 1));
    }

    static boolean isLegs(Part part) {
        return switch (part) {
            case HIPS, RIGHT_LEG, RIGHT_SHIN, RIGHT_FOOT, LEFT_LEG, LEFT_SHIN, LEFT_FOOT -> true;
            default -> false;
        };
    }
}
