package com.alex.test.village.raid.toller;

/**
 * The four beats of a toll and what a blow on the bell is worth at each moment. No Minecraft in here, so it is tested.
 *
 * <p>Two times are used. <b>Elapsed</b>: ticks since the toll began. <b>Clip time</b>: how far the move is. The act's tempo
 * ({@link TollerWindow#tempo}) turns one into the other. The first toll a player ever sees has its opening at half speed, so it is
 * twice as long and looks it. Whatever the swing, a toll takes whole beats.
 *
 * <p>How long a beat is, is the act's ({@link TollerAct}). The numbers here are act one's.
 */
public final class TollClock {

    /** All of these along the clip: act one's was made for 20 ticks a beat, and is played to 24 ({@link TollerAct#tempo}). */
    public static final int BEAT = TollerAct.ONE.drawn(1);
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

    /**
     * How a toll runs. FIRST: the first a player ever sees, its opening at half speed. FAKE: at its highest the swing stops for a
     * beat, with no note, and whoever strikes by the rhythm strikes too early. The opening itself is as long as ever.
     */
    public enum Swing {
        PLAIN, FIRST, FAKE;

        static Swing of(boolean first) {
            return first ? FIRST : PLAIN;
        }
    }

    /** While a false swing stops it creeps on by so much (ticks of the clip): he is alive. */
    static final double CREEPS = 1;

    private TollClock() {}

    /** How far the move is, {@code elapsed} ticks after it began. */
    public static double clipTime(TollerWindow act, double elapsed, Swing swing) {
        TollerTempo tempo = act.tempo();
        if (swing == Swing.FAKE) {
            double stops = tempo.real(act.stopsAt()), lasts = stopLasts(act);
            return elapsed <= stops ? tempo.clip(elapsed) : elapsed < stops + lasts ? act.stopsAt() + (elapsed - stops) * CREEPS / lasts : tempo.clip(elapsed - act.stop());
        }
        double opens = tempo.real(act.opens());
        if (swing != Swing.FIRST || elapsed <= opens) return tempo.clip(elapsed);
        double closes = firstCloses(act), rings = tempo.real(act.rings()) + firstLonger(act);
        if (elapsed < closes) return act.opens() + (elapsed - opens) / 2;
        return elapsed < rings ? act.closes() + (elapsed - closes) * (act.rings() - act.closes()) / (rings - closes) : tempo.clip(elapsed - firstLonger(act));
    }

    /** The other way round: how long after it began the move is that far. */
    public static double elapsedAt(TollerWindow act, double clipTime, Swing swing) {
        TollerTempo tempo = act.tempo();
        if (swing == Swing.FAKE) {
            double stopsAt = act.stopsAt();
            return clipTime <= stopsAt ? tempo.real(clipTime) : clipTime < stopsAt + CREEPS ? tempo.real(stopsAt) + (clipTime - stopsAt) * stopLasts(act) / CREEPS : tempo.real(clipTime) + act.stop();
        }
        if (swing != Swing.FIRST || clipTime <= act.opens()) return tempo.real(clipTime);
        double closes = firstCloses(act), rings = tempo.real(act.rings()) + firstLonger(act);
        if (clipTime < act.closes()) return tempo.real(act.opens()) + (clipTime - act.opens()) * 2;
        return clipTime < act.rings() ? closes + (clipTime - act.closes()) * (rings - closes) / (act.rings() - act.closes()) : tempo.real(clipTime) + firstLonger(act);
    }

    /** A false swing stands for a beat, and creeps on over what the clip needs for that bit anyway. */
    private static double stopLasts(TollerWindow act) {
        return act.stop() + act.tempo().real(act.stopsAt() + CREEPS) - act.tempo().real(act.stopsAt());
    }

    /** The first toll: when its opening ends, twice as long as any other's. */
    private static double firstCloses(TollerWindow act) {
        return 2 * act.tempo().real(act.closes()) - act.tempo().real(act.opens());
    }

    /** By how much the first toll is longer: a beat, or its opening where that has no beat of its own. */
    private static double firstLonger(TollerWindow act) {
        return Math.max(act.stop(), act.tempo().real(act.closes()) - act.tempo().real(act.opens()));
    }

    public static Verdict judge(TollerWindow act, double elapsed, Swing swing) {
        double at = clipTime(act, elapsed, swing);
        if (at < act.opens()) return Verdict.EARLY;
        if (at < act.perfectUntil()) return Verdict.PERFECT;
        return at < act.closes() ? Verdict.IN : Verdict.LATE;
    }

    /** Ticks a blow missed the opening by: below 0 too early, above 0 too late, 0 in it. */
    public static double missedBy(TollerWindow act, double elapsed, Swing swing) {
        double from = elapsedAt(act, act.opens(), swing), to = elapsedAt(act, act.closes(), swing);
        return elapsed < from ? elapsed - from : elapsed >= to ? elapsed - to : 0;
    }

    /** The same four for act one. The game itself always says which act it means. */
    static double clipTime(double elapsed, boolean first) {
        return clipTime(TollerAct.ONE, elapsed, Swing.of(first));
    }

    static double elapsedAt(double clipTime, boolean first) {
        return elapsedAt(TollerAct.ONE, clipTime, Swing.of(first));
    }

    static Verdict judge(double elapsed, boolean first) {
        return judge(TollerAct.ONE, elapsed, Swing.of(first));
    }

    static double missedBy(double elapsed, boolean first) {
        return missedBy(TollerAct.ONE, elapsed, Swing.of(first));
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
