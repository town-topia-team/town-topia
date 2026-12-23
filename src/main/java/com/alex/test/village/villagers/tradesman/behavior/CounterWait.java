package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.entity.merchant.StallRoutine;

/**
 * At the merchant's counter before the merchant is: he waits for him there. No Minecraft in here, so it can be tested.
 *
 * <p>He calls the merchant back to the counter and goes to its customer's side, where nobody is yet if he is the quicker
 * one. A walk to where he stood already took one tick, so his three tries were gone at once, and he gave the merchant up
 * for five minutes, a second or two before he was back. The wait has an end of its own, so he never stands there for good.
 */
final class CounterWait {

    /** Ticks he waits for a merchant who does not stir, and as long as a call to the counter holds. */
    static final int TICKS = 200;
    /** Ticks after which he waits no longer, however much the merchant walks about: more than any walk of his to the stand. */
    static final int LONGEST = 1_200;
    /** So much nearer than ever before the merchant has to be, in blocks, to count as coming. */
    private static final double NEARER = 0.25;

    private long begun = -1, until;
    private double nearest;

    /** He sets off anew: the next wait is a new one. One that is over stays over until then. */
    void reset() { begun = -1; }

    /** Game time the wait is over if nothing happens. */
    long until() { return until; }

    /** One tick at the counter, the merchant {@code distance} blocks away. False: he has waited long enough. */
    boolean goesOn(long now, double distance, boolean walking) {
        if (begun < 0) {
            begun = now;
            nearest = distance;
            until = now + TICKS;
        } else if (now < until && (walking || distance <= nearest - NEARER)) {
            nearest = Math.min(nearest, distance);
            until = Math.min(now + TICKS, begun + LONGEST);
        }
        return now < until;
    }

    /** The merchant is not at his counter, but on his way to it, or will be once he is called. */
    static boolean onHisWay(StallRoutine.Phase phase) {
        return switch (phase) {
            case TO_SIGN, SIGN_UP, WALK_IN, RISE, WANDER, RETURN -> true;
            default -> false;
        };
    }
}
