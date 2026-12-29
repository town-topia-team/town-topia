package com.alex.test.village.raid.toller;

import java.util.List;

/**
 * How he hits back: when, whom and how hard. A blow takes two beats: one to see it coming, then it falls. No Minecraft in here,
 * so it is tested.
 */
public final class TollerBlows {

    /** The staff and the ring from his bell come so far into their clips (ticks): a good second to get out of the way. */
    public static final int FALLS = 22;
    /** He turns with whoever he means until here, then his aim stands: a step aside from now on is a miss. */
    static final int AIMED = 16;
    /** Two beats of walking between two blows, and at least one between a blow and the toll. */
    static final int BEATS_BETWEEN = 2, BEATS_BEFORE_TOLL = 1;
    /** The same one so many times running, if there is somebody else. */
    static final int RUNNING = 2;

    /** The staff reaches so far (blocks), this much to either side of straight ahead (degrees). */
    static final double STAFF_FAR = 3.0, STAFF_SIDE = 65;
    /** Within this he takes the staff, further off he rings: up to here. */
    static final double STAFF_WITHIN = 4.0, BOLT_FAR = 24.0;
    /** Half hearts. */
    static final float STAFF_HURTS = 2, BOLT_HURTS = 3;
    /** How hard he throws (blocks a tick): the staff about four blocks, the ring a step. */
    static final double STAFF_PUSH = 1.35, STAFF_LIFT = 0.4, BOLT_PUSH = 0.4, BOLT_LIFT = 0.2;
    /** The ring's aim stands from here on (ticks into the clip). */
    static final int BOLT_AIMED = 20;
    /** Blocks a tick: 14 a second. */
    static final double BOLT_SPEED = 0.7;

    /** Somebody he could mean: how far off, and whether he struck the last wrong note. */
    record Mark<T>(T who, double far, boolean struckLast) {}

    private Object last;
    private int running;

    /** Whom he meant last (null: nobody yet), and how many times running. For a saved world. */
    Object last() {
        return last;
    }

    int running() {
        return running;
    }

    void goOn(Object last, int running) {
        this.last = last;
        this.running = running;
    }

    /** Whether a blow may begin after {@code walked} beats of this walk, {@code since} beats after the last blow or toll. */
    static boolean mayBegin(int walked, int since) {
        return since >= BEATS_BETWEEN && walked <= TollerPace.WALK_BEATS - BEATS_BEFORE_TOLL;
    }

    /** Whoever struck the bell last, else the nearest; after {@link #RUNNING} blows at one it is somebody else's turn. Null: nobody. */
    <T> T pick(List<Mark<T>> marks) {
        Mark<T> best = null;
        boolean others = running >= RUNNING && marks.stream().anyMatch(one -> !one.who.equals(last));
        for (Mark<T> one : marks) {
            if (one.far > BOLT_FAR || others && one.who.equals(last)) continue;
            if (best == null || one.struckLast && !best.struckLast || one.struckLast == best.struckLast && one.far < best.far) best = one;
        }
        if (best == null) return null;
        running = best.who.equals(last) ? running + 1 : 1;
        last = best.who;
        return best.who;
    }

    /** Whether the staff meets somebody whose near side is {@code far} blocks off and who stands that way (degrees) from straight ahead. */
    static boolean staffMeets(double far, double side) {
        double turned = Math.abs(((side % 360) + 540) % 360 - 180);
        return far <= STAFF_FAR && (turned <= STAFF_SIDE || far < 0.2 && turned <= 90);
    }

    /** By the game's difficulty: 0 peaceful, 1 easy, 2 normal, 3 hard. */
    static float hurts(float plain, int difficulty) {
        return switch (difficulty) {
            case 0 -> 0;
            case 1 -> plain * 0.75F;
            case 3 -> plain * 1.5F;
            default -> plain;
        };
    }

    /**
     * A slow line is no harder and no easier: whether somebody was hit is asked when what they did, seeing it fall, has reached the
     * server. So many ticks after it fell here.
     */
    static int judgedAfter(double delayMs) {
        return (int) Math.round(Math.max(0, Math.min(TollClock.MOST_DELAY_MS, delayMs)) / 50);
    }
}
