package com.alex.test.village.raid.toller;

import java.util.ArrayList;
import java.util.List;

/**
 * When he walks and when he tolls (eight beats, four beats), and when he is getting nowhere. Every move starts on a beat
 * counted from {@link #start}, so the music keeps step with him. No Minecraft in here, so it is tested.
 */
final class TollerPace {

    static final int WALK_BEATS = 8;
    /** Under a low roof he walks on, this many beats in all, before he tolls anyway. */
    static final int WALK_BEATS_MOST = 16;
    /** Walked for so long (ticks) without getting a block on: another way; three times as long: through the ground. */
    static final int OTHER_WAY_AFTER = 100, SINK_AFTER = 300;
    /**
     * Walked for so long only where he had been before, and no nearer the bell: round in circles, through the ground too. A way
     * round a hill is new ground all along and is his to walk, up to a very long one.
     */
    static final int CIRCLES_AFTER = 900, ROUND_AFTER = 4000;
    /** No way at all for so long (ticks) and not a block further: through the ground at once, but so soon after the last time (ticks of walking) not again. */
    static final int NO_WAY_AFTER = 40, NO_WAY_AGAIN = 600;
    /** Ground this far from all he has trodden is new. */
    private static final double NEW_GROUND = 1.5;
    /** {@code FREE}: a step to and fro between four walls is no getting on: so far off he must be within {@link #SINK_AFTER}. */
    private static final double ON = 1.0, NEARER = 2.0, FREE = 4.0;

    enum Next { WALK, TOLL, STAND }

    enum Getting { ON, OTHER_WAY, NOWHERE }

    private final long start;
    private final TollerAct act;
    private int beats, sinceBlow, rounds;
    /** Act two: a CLANG ended the round, wherever it was. On the next beat a whole new one begins. */
    private boolean brokenOff;
    private double x, y, z, nearest = Double.MAX_VALUE;
    /** Where he last was free, and for how long he has not come away from there. */
    private double wideX, wideY, wideZ;
    private boolean marked;
    private int stood, penned, circled, round, vain, sinceVain = NO_WAY_AGAIN;
    private final List<double[]> trodden = new ArrayList<>();

    TollerPace(long start, TollerAct act) {
        this.start = start;
        this.act = act;
        // The first round of act two is under way when he sets off; act one does not count them.
        if (act == TollerAct.TWO) rounds = 1;
    }

    TollerPace(long start) {
        this(start, TollerAct.ONE);
    }

    /** What a saved world has to know of him; where he has trodden is found out anew. */
    int[] state() {
        return new int[] {beats, sinceBlow, rounds, brokenOff ? 1 : 0};
    }

    void goOn(int beats, int sinceBlow, int rounds, boolean brokenOff) {
        this.brokenOff = brokenOff;
        this.rounds = rounds;
        this.beats = beats;
        this.sinceBlow = sinceBlow;
    }

    long start() {
        return start;
    }

    boolean isBeat(long now) {
        return Math.floorMod(now - start, (long) act.beat()) == 0;
    }

    /** Act two: whether this beat of the round is one he strikes on. */
    boolean strikesNow() {
        return TollerChainBlows.strikesAt(beats);
    }

    /** Act two: whether this round begins with the Falling Bell. */
    boolean fallsNow() {
        return beats == 0 && TollerFall.isDue(rounds);
    }

    /** That takes the whole of it: the toll comes right after. */
    void fell() {
        beats += TollerFall.BEATS;
    }

    boolean isRoundOver() {
        return beats >= WALK_BEATS;
    }

    /** On a beat of his walk: what the next beat is. */
    Next beat(boolean there, boolean room) {
        beats++;
        sinceBlow++;
        if (there) return Next.STAND;
        return beats >= WALK_BEATS && room || beats >= WALK_BEATS_MOST ? Next.TOLL : Next.WALK;
    }

    /** Ticks from {@code now} until he tolls at the soonest, if nothing comes in between. */
    int tollsIn(long now) {
        return (int) Math.max(0, (WALK_BEATS - beats) * act.beat() - Math.floorMod(now - start, (long) act.beat()));
    }

    void breakOff() {
        brokenOff = true;
    }

    boolean isBrokenOff() {
        return brokenOff;
    }

    /** He sets off (again). */
    void setOff() {
        brokenOff = false;
        beats = 0;
        sinceBlow = 0;
        rounds++;
    }

    /** Whether he may stop for a blow on this beat. */
    boolean mayStrike() {
        return TollerBlows.mayBegin(beats, sinceBlow);
    }

    /** He stops for a blow; in act one his walk goes on after it where it was, in act two the round runs on under it. */
    void struck() {
        struck(TollerChainBlows.BEATS);
    }

    /** {@code took}: beats of the round that go by under it. */
    void struck(int took) {
        if (act.isChained()) beats += took;
        sinceBlow = 0;
    }

    /** Act two: the beginning of a round, from the third on. */
    boolean isThirdRound() {
        return beats == 0 && rounds >= 3;
    }

    /** One tick of walking, {@code left} blocks from where he goes. */
    Getting walked(double x, double y, double z, double left) {
        return walked(x, y, z, left, true);
    }

    /** {@code goes}: there is a way, as far as he knows. */
    Getting walked(double x, double y, double z, double left, boolean goes) {
        sinceVain++;
        if (!goes) vain++;
        if (left < nearest - NEARER) {
            nearest = left;
            circled = 0;
            round = 0;
        } else round++;
        if (isNew(x, y, z)) {
            trodden.add(new double[] {x, y, z});
            circled = 0;
        } else circled++;
        double wx = x - wideX, wy = y - wideY, wz = z - wideZ;
        if (!marked || wx * wx + wy * wy + wz * wz >= FREE * FREE) {
            wideX = x;
            wideY = y;
            wideZ = z;
            penned = 0;
        } else penned++;
        double dx = x - this.x, dy = y - this.y, dz = z - this.z;
        if (!marked || dx * dx + dy * dy + dz * dz >= ON * ON) {
            this.x = x;
            this.y = y;
            this.z = z;
            marked = true;
            stood = 0;
            vain = goes ? 0 : 1;
        } else stood++;
        if (hasNoWay()) return Getting.NOWHERE;
        if (stood >= SINK_AFTER || penned >= SINK_AFTER || circled >= CIRCLES_AFTER || round >= ROUND_AFTER) return Getting.NOWHERE;
        return stood > 0 && stood % OTHER_WAY_AFTER == 0 ? Getting.OTHER_WAY : Getting.ON;
    }

    private boolean isNew(double x, double y, double z) {
        for (double[] at : trodden) {
            double dx = x - at[0], dy = y - at[1], dz = z - at[2];
            if (dx * dx + dy * dy + dz * dz < NEW_GROUND * NEW_GROUND) return false;
        }
        return true;
    }

    private boolean hasNoWay() {
        return vain >= NO_WAY_AFTER && sinceVain >= NO_WAY_AGAIN;
    }

    /** He came up somewhere else, or goes somewhere else. */
    void forget() {
        if (hasNoWay()) sinceVain = 0;
        marked = false;
        nearest = Double.MAX_VALUE;
        vain = 0;
        stood = 0;
        penned = 0;
        circled = 0;
        round = 0;
        trodden.clear();
    }
}
