package com.alex.test.village.brain;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who does not sleep the night through: a child with a bad dream, a grown-up that gets up for a drink or cannot sleep.
 * Everybody has one moment a night of its own; the first {@link #A_NIGHT} in a village whose moment comes while a player is
 * about get theirs, nobody twice. {@link GoHomeActivity} plays them. Kept in memory only. No Minecraft types: it is unit
 * tested (NightOutingsTest).
 */
public final class NightOutings {

    private NightOutings() {}

    /** What gets it out of bed. */
    public enum Kind {
        /** Sits down at home, drinks a bottle of water. */
        DRINK,
        /** Sits on a chair in the dark for a while. */
        SIT,
        /** Looks out of the window. */
        WINDOW,
        /** To the child that had a bad dream. */
        COMFORT
    }

    /** At most this many a night in one village; comforting the child belongs to its dream. */
    public static final int A_NIGHT = 2;
    /** The times of the day between which it happens: everybody long in bed, and over well before the first wakes. */
    public static final int FROM = 15_000, TO = 21_500;
    /** Its moment is over when it was let pass this long. */
    public static final int LATE = 600;
    /** A player this near sees it (blocks). */
    public static final double SEEN = 24;
    private static final long SALT_WHEN = 0x5EED_BED0_2000L, SALT_WHAT = 0x5EED_BED0_2001L;
    private static final Kind[] OWN = {Kind.DRINK, Kind.SIT, Kind.WINDOW};

    private static final class Night {
        long day = Long.MIN_VALUE;
        int had;
        final Set<UUID> who = new HashSet<>();
    }

    private static final Map<UUID, Night> NIGHTS = new HashMap<>();

    /** The time of the day at which {@code villager} would wake on {@code night}. */
    public static int moment(UUID villager, long night) {
        return FROM + EveningSchedule.sharedRoll(villager, night, SALT_WHEN, TO - LATE - FROM);
    }

    public static boolean isMoment(UUID villager, long night, long timeOfDay) {
        int at = moment(villager, night);
        return timeOfDay >= at && timeOfDay < at + LATE;
    }

    /** Whether the village's nights have room for {@code villager}; nothing is taken yet. */
    public static boolean open(UUID village, UUID villager, long night) {
        Night n = NIGHTS.get(village);
        return n == null || n.day != night || n.had < A_NIGHT && !n.who.contains(villager);
    }

    /** Whether {@code villager} was up already tonight. For {@link Kind#COMFORT}: a dream may be the last of tonight's and still brings somebody. */
    public static boolean wasUp(UUID village, UUID villager, long night) {
        Night n = NIGHTS.get(village);
        return n != null && n.day == night && n.who.contains(villager);
    }

    /** It is up (or dreams): one of tonight's; for {@link Kind#COMFORT} only that it was up is kept. */
    public static void take(UUID village, UUID villager, long night, boolean counts) {
        Night n = NIGHTS.computeIfAbsent(village, id -> new Night());
        if (n.day != night) {
            n.day = night;
            n.had = 0;
            n.who.clear();
        }
        n.who.add(villager);
        if (counts) n.had++;
    }

    /** What it does if the house allows everything, then the next ones: another order every night. */
    public static Kind[] order(UUID villager, long night) {
        int first = EveningSchedule.sharedRoll(villager, night, SALT_WHAT, OWN.length);
        boolean back = EveningSchedule.sharedRoll(villager, night, SALT_WHAT + 1, 2) == 1;
        Kind[] order = new Kind[OWN.length];
        for (int i = 0; i < order.length; i++) order[i] = OWN[Math.floorMod(first + (back ? -i : i), OWN.length)];
        return order;
    }

    public static void forgetAll() {
        NIGHTS.clear();
    }
}
