package com.alex.test.village.brain;

import java.util.UUID;

/**
 * When each villager gets up: its own time after the world's dawn, so the
 * village wakes over about 40 seconds, the early jobs first and the children
 * last, instead of everybody within 5.
 *
 * <p>Only the dawn edge of a villager's night moves. The dusk edge, the 0 to
 * 99 tick spread by id and the evening timetable ({@link EveningSchedule})
 * are what they were. The watch keeps the old clock outright, so there is
 * never a gap between the night shift and the day shift.
 *
 * <p>The latest riser is still asleep at 23,949 and up at 23,950: fifty
 * ticks inside the old day. The night never reaches time of day 0, where the
 * day number (and with it every villager's roll) changes.
 *
 * <p>Kept free of Minecraft types so the rules can be unit tested.
 */
public final class WakeTimes {

    /** How a villager's morning goes. */
    public enum Kind {
        /** Farmers, ranchers, cooks, lumberjacks: up with the sun. */
        EARLY(0, 150),
        /** Most villagers. */
        ORDINARY(100, 450),
        /** Children, and anybody the morning after a late night at the tavern. */
        LATE(350, 650),
        /** Guards, captains, archers, mages, night-shift clerics: today's clock, no extra. */
        ON_WATCH(0, 0);

        /** Fewest and most ticks slept past dawn, both included. */
        public final int min, max;

        Kind(int min, int max) {
            this.min = min;
            this.max = max;
        }
    }

    /** The world's dusk on a villager's own clock: where {@code VillagerBrain.isNight} starts the night. */
    public static final int DUSK_TIME = 12_700;
    /** The world's dawn: the same value as {@link EveningSchedule#WAKE_TIME}. */
    public static final int WAKE_TIME = 23_200;
    /** The existing 0 to 99 spread by id ({@code VillagerBrain.SCHEDULE_SPREAD_TICKS}). */
    public static final int ID_SPREAD = 100;
    /**
     * The most any villager sleeps past dawn. With the id spread on top the
     * last one is up at 23,950, a margin of fifty ticks before the day ends.
     */
    public static final int MAX_EXTRA = 650;
    /**
     * A tavern guest still there at this time of day or later is having a late
     * night: midnight. Well past the ordinary leaving window
     * ({@link EveningSchedule#LEAVE_MIN} to {@link EveningSchedule#LEAVE_MAX}),
     * which most guests overstay: with the middle of that window (15,000, the
     * first build) 27 of 29 guests of the test town counted as late and half
     * the farmers got up last (film of 12-24). At midnight about one guest in
     * five is still there.
     */
    public static final int LATE_GUEST_FROM = 18_000;

    private static final long SALT_WAKE = 0x5EED_3A4E_0001L;

    private WakeTimes() {}

    /**
     * Which kind of riser a villager is. {@code job} is its job's name as the
     * code spells it ({@code Profession.name()}); {@code onWatch} is the game's
     * own answer to "does it keep a shift": a defender, or a cleric on the
     * night shift (the brain says yes for the Mayor and travellers too, who
     * keep their own hours). The watch comes first, whatever the job. A job
     * this does not name (or none) is an ordinary riser.
     */
    public static Kind kindOf(String job, boolean onWatch) {
        if (onWatch) return Kind.ON_WATCH;
        if (job == null) return Kind.ORDINARY;
        return switch (job) {
            case "FARMER", "RANCHER", "COOK", "LUMBERJACK" -> Kind.EARLY;
            case "CHILD" -> Kind.LATE;
            default -> Kind.ORDINARY;
        };
    }

    /**
     * Whether a guest seen at the tavern at {@code dayTime} is out late that
     * night: from {@link #LATE_GUEST_FROM} until dawn. The morning after, it
     * sleeps in ({@code lateNight} in {@link #extra}).
     */
    public static boolean lateAtTavern(long dayTime) {
        long t = EveningSchedule.timeOfDay(dayTime);
        return t >= LATE_GUEST_FROM && t <= WAKE_TIME;
    }

    /**
     * Whether the sleep-in can change what {@link #isNight} says at this
     * moment: only in the {@value #MAX_EXTRA} ticks after the villager's own
     * dawn. At every other time of day {@code isNight} answers the same for
     * any extra, so a caller need not look its villager's extra up at all.
     */
    public static boolean extraDecides(long dayTime, int idDelay) {
        long t = EveningSchedule.timeOfDay(dayTime - idDelay);
        return t > WAKE_TIME && t <= WAKE_TIME + MAX_EXTRA;
    }

    /**
     * Extra ticks this villager sleeps past dawn on this day: rolled per
     * villager per day inside its kind's range. With {@code lateNight} (a late
     * tavern guest last night) it is rolled in the late risers' range
     * instead, whatever the villager's kind. The watch always gets 0.
     *
     * <p>{@code day} is the day number of the evening the night began on: it
     * is the same from dusk until 23,999, which covers every wake time.
     */
    public static int extra(UUID villager, long day, Kind kind, boolean lateNight) {
        if (kind == Kind.ON_WATCH) return 0;
        Kind range = lateNight ? Kind.LATE : kind;
        return EveningSchedule.timeInWindow(villager, day, SALT_WAKE, range.min, range.max);
    }

    /**
     * Night on a villager's own clock: the dusk edge where it was, the dawn
     * edge later by {@code extra}. With {@code extra} 0 this is exactly
     * {@code VillagerBrain.isNight(ServerLevel, UUID)} as it was before wake
     * times. {@code idDelay} is the villager's 0 to 99 spread
     * ({@code VillagerBrain.scheduleDelay}); an {@code extra} outside 0 to
     * {@value #MAX_EXTRA} is held to that range, so no caller can push a
     * night past midnight.
     */
    public static boolean isNight(long dayTime, int idDelay, int extra) {
        long t = EveningSchedule.timeOfDay(dayTime - idDelay);
        return t >= DUSK_TIME && t <= WAKE_TIME + Math.max(0, Math.min(MAX_EXTRA, extra));
    }

    /**
     * Whether two day times lie in one day of the world's count (it turns at 6:00). A villager on its way to bed before
     * nightfall reads "not night" as its evening; once a player slept the night away the day has turned, and it is morning.
     */
    public static boolean sameDay(long dayTime, long otherDayTime) {
        return Math.floorDiv(dayTime, 24_000L) == Math.floorDiv(otherDayTime, 24_000L);
    }

    /**
     * The last time of day anybody is still asleep by this clock: the largest
     * extra on top of the largest id spread, 23,949. That villager is up on
     * the next tick, 23,950, still inside the old day.
     */
    public static int latestWake() {
        return WAKE_TIME + MAX_EXTRA + ID_SPREAD - 1;
    }
}
