package com.alex.test.animation;

import java.util.function.IntUnaryOperator;

/**
 * Client: whether one villager looks up at the player this time. It is settled once for each meeting: most walk on, one in
 * {@link #oneIn} looks, once. One at a time, with a pause after it ({@link Quiet}). Game ticks, blocks.
 *
 * <p>No Minecraft types in here: it is unit tested (GlancePaceTest).
 */
public final class GlancePace {

    /** Within {@link #NEAR} the two meet; further apart than {@link #APART}, or not near for {@link #FORGETS}, and the next time is a new meeting. */
    static final double NEAR = 6, APART = 12;
    static final int FORGETS = 1200;
    /** The same villager not again for five minutes. */
    static final int AGAIN = 6000;
    private static final long NEVER = Long.MIN_VALUE / 2;

    /** One in so many looks; 0: nobody. {@code /walkfeel glance}, not saved. */
    public static int oneIn = 6;

    private long lastNear = NEVER, restsUntil = NEVER;
    private boolean meets, will;
    private int settledWith;

    /** Every tick: whether it would look up at the player now, who is so far off (squared). */
    public boolean wants(double farSqr, long now, IntUnaryOperator random) {
        if (farSqr > NEAR * NEAR) {
            if (farSqr > APART * APART) meets = false;
            return false;
        }
        // Another number while they stand together: settled anew, or tuning it would show nothing.
        if (!meets || now - lastNear > FORGETS || settledWith != oneIn) {
            meets = true;
            settledWith = oneIn;
            will = oneIn > 0 && now >= restsUntil && random.applyAsInt(oneIn) == 0;
        }
        lastNear = now;
        return will;
    }

    /** It has looked, or greeted: that was it for this meeting, and for a while. */
    public void rests(long now) {
        will = false;
        restsUntil = now + AGAIN;
    }

    /** Between two villagers' looks at the player. */
    public static final class Quiet {

        static final int LEAST = 120, MORE = 121;
        /** Longer than any pause: another world, with a clock of its own. */
        private static final int LONGEST = 600;
        private long until = NEVER;

        public boolean may(long now) {
            return now >= until || until - now > LONGEST;
        }

        /** One looks from now on for {@code lasts}. */
        public void looks(long now, int lasts, IntUnaryOperator random) {
            until = now + lasts + LEAST + random.applyAsInt(MORE);
        }
    }
}
