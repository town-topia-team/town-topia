package com.alex.test.village.raid.toller;

/**
 * The four beats of a toll and what a blow on the bell is worth at each moment. No Minecraft in here, so it is tested.
 *
 * <p>Two times are used. <b>Elapsed</b>: ticks since the toll began. <b>Clip time</b>: how far the move is. They are the same,
 * but for the first toll a player ever sees: its opening goes by at half speed, so it is twice as long and looks it.
 */
public final class TollClock {

    public static final int BEAT = 20;
    public static final int LENGTH = 4 * BEAT;
    /** Clip times: the bell hangs open to a blow from here until {@link #CLOSES}; until {@link #PERFECT_UNTIL} the blow is perfect. */
    public static final int OPENS = 2 * BEAT, PERFECT_UNTIL = OPENS + BEAT / 4, CLOSES = 3 * BEAT;
    /** The toll takes effect. Later than {@link #CLOSES} so that a blow of the slowest line still allowed for gets here first. */
    public static final int RINGS = CLOSES + 5;
    /** Longest delay of a player's line that is allowed for (ms). */
    public static final int MOST_DELAY_MS = 250;
    /** The server's word of a new move leaves one tick after the move began. */
    static final double WORD_LEAVES = 1;
    /** How far (ticks) what a player's game says it showed may be off from what the server works out. */
    static final double TRUST = 3;

    public enum Verdict { EARLY, PERFECT, IN, LATE }

    private TollClock() {}

    /** How far the move is, {@code elapsed} ticks after it began. */
    public static double clipTime(double elapsed, boolean first) {
        if (!first || elapsed <= OPENS) return elapsed;
        double open = CLOSES - OPENS;
        return elapsed < OPENS + 2 * open ? OPENS + (elapsed - OPENS) / 2 : elapsed - open;
    }

    /** The other way round: how long after it began the move is that far. */
    public static double elapsedAt(double clipTime, boolean first) {
        if (!first || clipTime <= OPENS) return clipTime;
        double open = CLOSES - OPENS;
        return clipTime < CLOSES ? OPENS + (clipTime - OPENS) * 2 : clipTime + open;
    }

    public static Verdict judge(double elapsed, boolean first) {
        double at = clipTime(elapsed, first);
        if (at < OPENS) return Verdict.EARLY;
        if (at < PERFECT_UNTIL) return Verdict.PERFECT;
        return at < CLOSES ? Verdict.IN : Verdict.LATE;
    }

    /** Ticks a blow missed the opening by: below 0 too early, above 0 too late, 0 in it. */
    public static double missedBy(double elapsed, boolean first) {
        double from = elapsedAt(OPENS, first), to = elapsedAt(CLOSES, first);
        return elapsed < from ? elapsed - from : elapsed >= to ? elapsed - to : 0;
    }

    /**
     * What the player's screen showed when they struck, as the server works it out: the word of the toll took half the delay
     * to get there and the blow the other half to come back. The opening is moved by it, never made longer.
     */
    static double shownThere(double sinceBegan, double delayMs) {
        return sinceBegan - WORD_LEAVES - Math.max(0, Math.min(MOST_DELAY_MS, delayMs)) / 50;
    }

    /**
     * The moment of a blow. Their own game says what it showed ({@code claimed}), which is exact; it is believed only as far as
     * it fits what the server works out, so a changed game gains next to nothing.
     */
    static double settle(double claimed, double workedOut) {
        if (Double.isNaN(claimed) || Double.isInfinite(claimed)) return workedOut;
        return Math.max(workedOut - TRUST, Math.min(workedOut + TRUST, claimed));
    }

    /**
     * The same on a server that does not keep up: its ticks then go by slower than the player's screen, which keeps to real time.
     * What the player saw lies between the two; on a healthy server they are one.
     */
    static double settle(double claimed, double byTicks, double byRealTime) {
        if (Double.isNaN(claimed) || Double.isInfinite(claimed)) return byTicks;
        return settle(claimed, Math.max(Math.min(byTicks, byRealTime), Math.min(Math.max(byTicks, byRealTime), claimed)));
    }
}
