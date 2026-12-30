package com.alex.test.village.raid.toller;

/** What a village gets for beating him. No Minecraft in here. */
public final class TollerRewards {

    /** So many days nobody's mood falls below {@link #HAPPY}. */
    public static final int SPIRITS_DAYS = 3;
    public static final float HAPPY = 80;
    /** A Bad Omen raid pays in full once in so many days, else a quarter. */
    public static final int OMEN_WAIT_DAYS = 5;
    /** His bell in the Town Hall shows a crack a win, so many at most. */
    public static final int CRACKS = 5;
    private static final int TWO_APPLES_FROM = 6;

    private TollerRewards() {}

    /** About what one more defender costs here; half more when nobody was cursed. */
    public static int emeralds(int defender, boolean nobodyCursed, boolean inFull) {
        double all = Math.max(1, defender) * (nobodyCursed ? 1.5 : 1);
        return Math.max(1, (int) Math.round(inFull ? all : all / 4));
    }

    public static int apples(int step, boolean inFull) {
        return !inFull ? 0 : step >= TWO_APPLES_FROM ? 2 : 1;
    }

    public static int cracks(int wins) {
        return Math.max(1, Math.min(CRACKS, wins));
    }

    /** {@code lastPaid}: day of the last Bad Omen win paid in full, Long.MIN_VALUE for never. */
    public static boolean omenInFull(long lastPaid, long today) {
        return lastPaid == Long.MIN_VALUE || today - lastPaid >= OMEN_WAIT_DAYS;
    }
}
