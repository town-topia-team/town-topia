package com.alex.test.animation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Which way a villager stands, sits, or passes the time while it has nothing to do: the clips of
 * tools/everyday, and who may show which.
 *
 * <p>Client only, nothing is sent or saved. A way to stand is read off the game time: every
 * {@value #SLOT_TICKS} ticks the next one, out of a shuffled round in which each of the villager's
 * ways comes once. Everything is rolled from the villager's UUID, so all players see the same, a
 * short walk comes back to the same stand, and neighbours are shifted against each other.
 *
 * <p>Kept free of Minecraft types so the rules can be unit tested. What happens from one tick to
 * the next is {@link StandPlan}'s.
 */
public final class StandStyle {

    /** One way to stand or sit for this long (30 s), then the next. */
    public static final int SLOT_TICKS = 600;

    /**
     * Who stands there.
     *
     * @param tool   something is in its right hand
     * @param bow    that thing is a bow
     * @param shield a shield is on its left arm: nothing that uses that hand
     * @param cold   it freezes where it stands
     * @param wet    rain falls on it
     * @param pack   it has a pack on its back: no hands behind it
     * @param late   evening or night
     */
    public record Who(long id, boolean tool, boolean bow, boolean shield, boolean sad, boolean child, boolean cold, boolean wet, boolean pack, boolean late) {
        boolean grown() { return !child && !sad; }
        /** The right hand is free, and the left one too. */
        boolean empty() { return !tool && !shield; }
    }

    /** Ways to stand, loops. */
    public enum Stand {
        EASY("stand_easy", w -> !w.sad),
        // the left hand acts at most, the right one may hold a tool
        HIP("stand_hip", w -> w.grown() && !w.shield && !w.bow),
        ROCKER("stand_rocker", w -> !w.sad && !w.bow),
        THINK("stand_think", w -> w.grown() && !w.shield && !w.bow),
        TAP("stand_tap", w -> w.grown() && !w.bow),
        NECK("stand_neck", w -> w.grown() && !w.shield && !w.bow),
        PEER("stand_peer", w -> !w.sad && !w.shield),
        TIRED("stand_tired", w -> w.grown() && !w.bow && w.late),
        LEG("stand_leg", w -> !w.sad && !w.bow),
        // both hands empty
        HIPS("stand_hips", w -> !w.sad && w.empty()),
        BACK("stand_back", w -> w.grown() && w.empty() && !w.pack),
        BELT("stand_belt", w -> w.grown() && w.empty()),
        SWING("stand_swing", w -> !w.sad && w.empty()),
        SKY("stand_sky", w -> !w.sad && w.empty()),
        /** Never by turns: only after a run ({@link StandPlan#runs}). */
        BREATH("stand_breath", w -> false),
        COLD("stand_cold", w -> !w.sad && w.empty() && w.cold),
        // in the rain: only these, the easy one and looking up at the sky ({@link #rain})
        RAIN_SHOULDERS("rain_shoulders", w -> w.wet && w.grown()),
        RAIN_VISOR("rain_visor", w -> w.wet && w.grown() && !w.shield && !w.bow),
        KID_RAIN("rain_kid", w -> w.wet && w.child && !w.sad && w.empty()),
        // archers at their posts
        BOW_SCAN("stand_bow_scan", w -> w.grown() && w.bow),
        BOW_STRING("stand_bow_string", w -> w.grown() && w.bow && !w.shield),
        // low
        SAD("stand_sad", w -> w.sad),
        SAD_TOE("stand_sad_toe", w -> w.sad),
        SAD_FACE("stand_sad_face", w -> w.sad && w.empty()),
        // children
        KID_BOUNCE("stand_kid_bounce", w -> w.child && !w.sad && w.empty()),
        KID_TWIST("stand_kid_twist", w -> w.child && !w.sad && w.empty()),
        KID_BALANCE("stand_kid_balance", w -> w.child && !w.sad && w.empty());

        public final String clip;
        private final Predicate<Who> fits;

        Stand(String clip, Predicate<Who> fits) {
            this.clip = clip;
            this.fits = fits;
        }

        /** One that suits the rain. */
        boolean rain() {
            return this == EASY || this == SKY || this == RAIN_SHOULDERS || this == RAIN_VISOR || this == KID_RAIN;
        }
    }

    /** Ways to sit on a chair, loops. */
    public enum Sit {
        EASY("sit_easy", w -> !w.sad),
        BACK("sit_back", w -> w.grown()),
        HEEL("sit_heel", w -> w.grown()),
        LEAN("sit_lean", w -> !w.child),
        KID("sit_kid", w -> w.child);

        public final String clip;
        private final Predicate<Who> fits;

        Sit(String clip, Predicate<Who> fits) {
            this.clip = clip;
            this.fits = fits;
        }
    }

    /** Small moments, played once over a stand. {@code ticks}: the clip's length (EverydayClipsTest compares). */
    public enum Moment {
        SCRATCH("moment_scratch", 62, false, When.ANY),
        STRETCH("moment_stretch", 68, true, When.DRY),
        SHADE("moment_shade", 68, false, When.DRY),
        SKY("moment_sky", 68, false, When.ANY),
        DUST("moment_dust", 66, false, When.DRY),
        PEBBLE("moment_pebble", 68, false, When.ANY),
        FLY("moment_fly", 68, false, When.DRY),
        BEHIND("moment_behind", 68, false, When.ANY),
        /** Holds a hand out into the rain. */
        PALM("rain_palm", 68, false, When.WET),
        /** Never by turns: only on coming in out of the rain ({@link StandPlan#rainsOn}). */
        SHAKE("rain_shake", 40, true, When.DRY);

        private enum When { ANY, DRY, WET }

        public final String clip;
        public final int ticks;
        /** Needs both hands empty; the others leave the right one alone. */
        final boolean bothHands;
        private final When when;

        Moment(String clip, int ticks, boolean bothHands, When when) {
            this.clip = clip;
            this.ticks = ticks;
            this.bothHands = bothHands;
            this.when = when;
        }

        boolean fits(Who who) {
            return !who.sad && !who.shield && !(bothHands && who.tool) && (when == When.ANY || who.wet == (when == When.WET));
        }
    }

    /**
     * What stands in front of a chair: a table a whole block high (the hands of the clips lie on that), one a little lower
     * (a knee that comes up would go through its top), or nothing.
     */
    public enum Table { NONE, LOW, HIGH }

    /**
     * Small moments on a chair, played once over the way it sits. {@code ticks}: the clip's length (EverydayClipsTest compares).
     */
    public enum SeatMoment {
        STRETCH("seat_stretch", 64, (w, table) -> table != Table.LOW && w.empty()),
        TAP("seat_tap", 60, (w, table) -> table != Table.LOW && !w.child),
        BEHIND("seat_behind", 60, (w, table) -> !w.shield),
        NOD_OFF("seat_nod_off", 100, (w, table) -> table != Table.LOW && w.late && !w.child && w.empty()),
        DRUM("seat_drum", 60, (w, table) -> table == Table.HIGH && !w.child && !w.shield),
        CRUMBS("seat_crumbs", 52, (w, table) -> table == Table.HIGH && !w.child && !w.shield),
        KID_KNEEL("seat_kid_kneel", 100, (w, table) -> table == Table.HIGH && w.child && w.empty()),
        KID_FEET("seat_kid_feet", 80, (w, table) -> table == Table.NONE && w.child);

        public final String clip;
        public final int ticks;
        private final java.util.function.BiPredicate<Who, Table> fits;

        SeatMoment(String clip, int ticks, java.util.function.BiPredicate<Who, Table> fits) {
            this.clip = clip;
            this.ticks = ticks;
            this.fits = fits;
        }

        boolean fits(Who who, Table table) {
            return !who.sad && fits.test(who, table);
        }
    }

    private static final long SALT_SHIFT = 0x57A4_D000_0001L, SALT_STAND = 0x57A4_D000_0002L,
            SALT_SIT = 0x57A4_D000_0003L, SALT_MOMENT = 0x57A4_D000_0004L, SALT_SEAT = 0x57A4_D000_0005L;

    private StandStyle() {}

    /** The ways this one may stand, in a fixed order. Never empty. */
    public static List<Stand> stands(Who who) {
        List<Stand> list = new ArrayList<>();
        for (Stand stand : Stand.values()) if (stand.fits.test(who) && (!who.wet || who.sad || stand.rain())) list.add(stand);
        return list;
    }

    public static List<Sit> sits(Who who) {
        List<Sit> list = new ArrayList<>();
        for (Sit sit : Sit.values()) if (sit.fits.test(who)) list.add(sit);
        return list;
    }

    public static List<Moment> moments(Who who) {
        List<Moment> list = new ArrayList<>();
        for (Moment moment : Moment.values()) if (moment != Moment.SHAKE && moment.fits(who)) list.add(moment);
        return list;
    }

    public static List<SeatMoment> seatMoments(Who who, Table table) {
        List<SeatMoment> list = new ArrayList<>();
        for (SeatMoment moment : SeatMoment.values()) if (moment.fits(who, table)) list.add(moment);
        return list;
    }

    /** Its {@code count}th small moment on a chair, or null when it has none. */
    public static SeatMoment seatMoment(Who who, Table table, long count) {
        List<SeatMoment> ways = seatMoments(who, table);
        return ways.isEmpty() ? null : ways.get(turn(who.id, SALT_SEAT, count, ways.size()));
    }

    /** How it stands at this game time. */
    public static Stand stand(Who who, long gameTime) {
        List<Stand> ways = stands(who);
        return ways.get(turn(who.id, SALT_STAND, slot(who.id, gameTime), ways.size()));
    }

    /** How it sits at this game time. */
    public static Sit sit(Who who, long gameTime) {
        List<Sit> ways = sits(who);
        return ways.get(turn(who.id, SALT_SIT, slot(who.id, gameTime), ways.size()));
    }

    /** Its {@code count}th small moment, or null when it has none. */
    public static Moment moment(Who who, long count) {
        List<Moment> ways = moments(who);
        return ways.isEmpty() ? null : ways.get(turn(who.id, SALT_MOMENT, count, ways.size()));
    }

    /** Number of the 30 s stretch this villager is in; everybody changes at another moment. */
    static long slot(long id, long gameTime) {
        return Math.floorDiv(gameTime + Math.floorMod(roll(id, SALT_SHIFT, 0), SLOT_TICKS), (long) SLOT_TICKS);
    }

    /**
     * Which of {@code size} comes at place {@code index} of an endless row of shuffled rounds: each one once a round, and
     * the last of a round never again as the first of the next.
     */
    public static int turn(long id, long salt, long index, int size) {
        if (size == 1) return 0;
        long round = Math.floorDiv(index, (long) size);
        int[] order = shuffled(id, salt, round, size);
        // With two in a round a swap would only move the repeat, so those just take turns.
        if (size == 2) return (int) Math.floorMod(index + (roll(id, salt, 0) & 1), 2L);
        if (order[0] == shuffled(id, salt, round - 1, size)[size - 1]) {
            // Not with the last place: that one is what the next round compares with.
            int swap = order[0];
            order[0] = order[1];
            order[1] = swap;
        }
        return order[(int) Math.floorMod(index, (long) size)];
    }

    private static int[] shuffled(long id, long salt, long round, int size) {
        int[] order = new int[size];
        for (int i = 0; i < size; i++) order[i] = i;
        for (int i = size - 1; i > 0; i--) {
            int j = (int) Math.floorMod(roll(id, salt + i, round), (long) (i + 1));
            int swap = order[i];
            order[i] = order[j];
            order[j] = swap;
        }
        return order;
    }

    /** A well mixed number from the three. */
    static long roll(long id, long salt, long n) {
        long x = id ^ salt * 0x9E3779B97F4A7C15L ^ (n + 0x632BE59BD9B4E019L) * 0xD6E8FEB86659FD93L;
        x = (x ^ x >>> 30) * 0xBF58476D1CE4E5B9L;
        x = (x ^ x >>> 27) * 0x94D049BB133111EBL;
        return x ^ x >>> 31;
    }
}
