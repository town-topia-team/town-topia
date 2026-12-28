package com.alex.test.village.villagers.blacksmith;

/**
 * Whether a village's iron still grows: the most it had since the smith's last iron piece, and the day that last
 * rose. The highest, not the latest, so iron somebody takes and puts back is no rise.
 */
public record IronWatch(int high, long riseDay) {

    /** Days without a rise after which he stops saving and makes the best piece he can pay. */
    public static final int GIVE_UP_DAYS = 2;

    public static IronWatch start(int iron, long day) {
        return new IronWatch(iron, day);
    }

    public IronWatch see(int iron, long day) {
        // A day before the last one: /time set, or an older save. Count from here.
        if (iron > high || day < riseDay) return new IronWatch(Math.max(iron, high), day);
        return this;
    }

    /** Iron went into something besides his list, a shield or an order: {@code iron} is left, the days go on. */
    public IronWatch spent(int iron) {
        return new IronWatch(Math.min(high, iron), riseDay);
    }

    /** Days nobody lived through: the last rise moves on with them, never past {@code today}. */
    public IronWatch skip(long days, long today) {
        return new IronWatch(high, Math.max(riseDay, Math.min(today, riseDay + days)));
    }

    public boolean givenUp(long day) {
        return day - riseDay >= GIVE_UP_DAYS;
    }
}
