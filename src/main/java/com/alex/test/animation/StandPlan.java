package com.alex.test.animation;

import com.alex.test.animation.StandStyle.Moment;
import com.alex.test.animation.StandStyle.Stand;
import com.alex.test.animation.StandStyle.Who;

import javax.annotation.Nullable;

/**
 * Client, one per villager: what it shows while it stands about, tick by tick.
 *
 * <p>It stops walking: the easy stand at once. {@value #STANCE_AFTER} ticks later its own stand of this half minute
 * ({@link StandStyle#stand}); most stops last under three seconds, so it cannot wait longer. After two seconds
 * perhaps a small moment, then one every {@value #MOMENT_GAP_MIN} to {@value #MOMENT_GAP_MAX} ticks. Walking off ends
 * all of it. Whenever something else is going on (a talk, work, a meal) it is the easy stand,
 * which every other clip eases out into.
 *
 * <p>Kept free of Minecraft types so it can be unit tested.
 */
public final class StandPlan {

    /** Ticks into a stop before its own stand shows: once the 8-tick blend into the easy one is through. */
    public static final int STANCE_AFTER = 9;
    /** Ticks into a stop before the first small moment, and one stop in how many has one then. */
    public static final int FIRST_MOMENT = 40, FIRST_ONE_IN = 3;
    public static final int MOMENT_GAP_MIN = 240, MOMENT_GAP_MAX = 500;
    /** The walk track's blend, in ticks (VillagerAnimationState.WORK_BLEND_TICKS): GeckoLib plays it before the clip's own start. */
    public static final int MOMENT_BLEND = 8;

    private static final long SALT_FIRST = 0x57A4_D000_0011L, SALT_GAP = 0x57A4_D000_0012L;

    /** The tick it stopped, or -1 while it walks or does something. */
    private long since = -1;
    private long nextMoment;
    /** Small moments so far; starts somewhere in its row, so a world just loaded does not scratch its head all together. */
    private long count = Long.MIN_VALUE;
    @Nullable private Moment moment;
    private long momentEnds;

    /** On a chair: since when it sits there with nothing else to do, and its small moments, as those on its feet. */
    public static final int SEAT_FIRST = 100, SEAT_GAP_MIN = 260, SEAT_GAP_MAX = 700;
    private long satSince = -1, nextSeat, seatEnds;
    @Nullable private StandStyle.SeatMoment seat;

    /** This long in the rain, and it shakes itself where it next stands under a roof, if that is no later than this. */
    public static final int SOAKED = 100, DRIES = 1200;
    private int soaked, dryFor;
    private long shakeAt = -1;

    /** Every tick, whatever it does: whether rain falls on it. */
    public void rainsOn(boolean wet) {
        if (wet) {
            if (soaked < SOAKED) soaked++;
            dryFor = 0;
        } else if (soaked > 0 && ++dryFor >= DRIES) soaked = 0;
    }

    /** The stand and seat worked out last, for whom and for which half minute: asked every tick, new every 30 s. */
    @Nullable private Who standFor, sitFor;
    private long standSlot, sitSlot;
    private Stand standNow = Stand.EASY;
    private StandStyle.Sit sitNow = StandStyle.Sit.EASY;

    /** Ticks of running that leave it out of breath, and how long it stands catching it (one round of the clip). */
    public static final int RUN_FOR = 60, WINDED_FOR = 200;
    private int ran;
    private long windedUntil = Long.MIN_VALUE;

    /** One tick of running; {@link #moves} is called beside it. */
    public void runs() {
        ran++;
    }

    /** One tick of an ordinary walk: it gets its breath back on the way. */
    public void strolls() {
        if (ran > 0) ran--;
    }

    /** It walks, or something else has its body. */
    public void moves() {
        since = -1;
        moment = null;
        shakeAt = -1;
        windedUntil = Long.MIN_VALUE;
    }

    /** It is on no chair, or does something there. */
    public void leavesSeat() {
        satSince = -1;
        seat = null;
    }

    /** One tick of sitting on a chair with nothing else to do; as {@link #stands}. */
    public void sits(long tick, long gameTime, Who who, boolean near, StandStyle.Table table) {
        if (count == Long.MIN_VALUE) count = StandStyle.roll(who.id(), SALT_FIRST, -1) & 0xFFFF;
        if (satSince < 0) {
            satSince = tick;
            nextSeat = tick + SEAT_FIRST + Math.floorMod(StandStyle.roll(who.id(), SALT_FIRST, gameTime), SEAT_GAP_MAX - SEAT_FIRST);
        }
        if (seat != null && (tick >= seatEnds || !seat.fits(who, table))) seat = null;
        if (seat == null && tick >= nextSeat) {
            nextSeat = tick + SEAT_GAP_MIN + Math.floorMod(StandStyle.roll(who.id(), SALT_GAP, gameTime), SEAT_GAP_MAX - SEAT_GAP_MIN + 1);
            StandStyle.SeatMoment next = near ? StandStyle.seatMoment(who, table, count) : null;
            if (next != null) {
                count++;
                seat = next;
                seatEnds = tick + MOMENT_BLEND + next.ticks;
                nextSeat += next.ticks;
            }
        }
    }

    /** The small moment on its chair that shows now, or null. */
    @Nullable
    public StandStyle.SeatMoment seatMoment() {
        return seat;
    }

    /**
     * One tick of standing about.
     *
     * @param tick     any clock that goes up by one a tick
     * @param gameTime the world's
     * @param near     close enough to a player for the small moments
     */
    public void stands(long tick, long gameTime, Who who, boolean near) {
        if (count == Long.MIN_VALUE) count = StandStyle.roll(who.id(), SALT_FIRST, -1) & 0xFFFF;
        if (since < 0) {
            since = tick;
            long roll = StandStyle.roll(who.id(), SALT_FIRST, gameTime);
            nextMoment = tick + (Math.floorMod(roll, FIRST_ONE_IN) == 0 ? FIRST_MOMENT : gap(who, gameTime));
            if (ran >= RUN_FOR && who.grown() && who.empty()) {
                windedUntil = tick + WINDED_FOR;
                nextMoment += WINDED_FOR;
            }
            ran = 0;
            if (soaked >= SOAKED && !who.wet() && near) {
                soaked = 0;
                if (Moment.SHAKE.fits(who)) shakeAt = tick + STANCE_AFTER;
            }
        }
        if (shakeAt >= 0 && tick >= shakeAt) {
            shakeAt = -1;
            if (Moment.SHAKE.fits(who)) {
                moment = Moment.SHAKE;
                momentEnds = tick + MOMENT_BLEND + moment.ticks;
                nextMoment = Math.max(nextMoment, momentEnds + MOMENT_GAP_MIN);
            }
        }
        if (moment != null && (tick >= momentEnds || !moment.fits(who))) moment = null;
        if (moment == null && tick >= nextMoment) {
            nextMoment = tick + gap(who, gameTime);
            Moment next = near ? StandStyle.moment(who, count) : null;
            if (next != null) {
                count++;
                moment = next;
                momentEnds = tick + MOMENT_BLEND + next.ticks;
            }
        }
    }

    private static long gap(Who who, long gameTime) {
        return MOMENT_GAP_MIN + Math.floorMod(StandStyle.roll(who.id(), SALT_GAP, gameTime), MOMENT_GAP_MAX - MOMENT_GAP_MIN + 1);
    }

    /** The small moment that shows now, or null. */
    @Nullable
    public Moment moment() {
        return moment;
    }

    /** The way it stands now, under a small moment too; null: it does not stand about. */
    @Nullable
    public Stand stand(long tick, long gameTime, Who who) {
        if (since < 0) return null;
        if (tick - since < STANCE_AFTER) return who.sad() ? Stand.SAD : Stand.EASY;
        if (tick < windedUntil && who.grown() && who.empty()) return Stand.BREATH;
        long slot = StandStyle.slot(who.id(), gameTime);
        if (slot != standSlot || !who.equals(standFor)) {
            standFor = who;
            standSlot = slot;
            standNow = StandStyle.stand(who, gameTime);
        }
        return standNow;
    }

    /** The way it sits on a chair now. */
    public StandStyle.Sit sit(long gameTime, Who who) {
        long slot = StandStyle.slot(who.id(), gameTime);
        if (slot != sitSlot || !who.equals(sitFor)) {
            sitFor = who;
            sitSlot = slot;
            sitNow = StandStyle.sit(who, gameTime);
        }
        return sitNow;
    }
}
