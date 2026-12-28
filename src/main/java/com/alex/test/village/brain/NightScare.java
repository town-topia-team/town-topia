package com.alex.test.village.brain;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Woken at night without leaving the bed (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, round 10): who
 * sits bolt upright when lightning strikes near, and when the bell or a shout startles a sleeper. The flow itself
 * (upright, a look around, lying back down, asleep again) is {@code GoHomeActivity.tickScare}; its lengths are in
 * {@link BedMoves}.
 *
 * <p>What a villager was startled by tonight is kept here in memory only, by its village id: a new sleep the same
 * night (it got up and lay down again) still knows it; a closed world forgets it, and a sleeper may then sit up once
 * more that night. No Minecraft types in here: it is unit tested (NightScareTest).
 */
public final class NightScare {

    private NightScare() {}

    /** Thunder wakes one sleeper in this many: a new roll per villager per night. */
    public static final int THUNDER_ONE_IN = 3;
    /** Lightning counts as near a sleeper up to this many blocks away, measured flat. */
    public static final double THUNDER_REACH = 64.0;
    /** A sleeper sits up this many ticks after the strike at most (0 up to it, by its id): they do not all jump at once. */
    public static final int THUNDER_STAGGER = 15;
    /** The same after the bell or a shout. */
    public static final int ALARM_STAGGER = 20;
    /** The bell or a shout startles a sleeper once, and not again for this many ticks. */
    public static final int ALARM_REARM = 600;

    private static final long SALT_THUNDER = 0x5EED_BED0_1000L, SALT_THUNDER_DELAY = 0x5EED_BED0_1001L, SALT_ALARM_DELAY = 0x5EED_BED0_1002L;
    /** More villagers than this remembered: the entries that no longer matter are dropped. */
    private static final int KEPT = 512;

    /** Villager id -> the night thunder last sat it up. */
    private static final Map<UUID, Long> THUNDER_NIGHT = new HashMap<>();
    /** Villager id -> game time from which the bell or a shout may startle it again. */
    private static final Map<UUID, Long> ALARM_AGAIN_AT = new HashMap<>();

    /** Whether lightning at this flat distance from a sleeper is near enough to wake it. */
    public static boolean near(double dx, double dz) {
        return dx * dx + dz * dz <= THUNDER_REACH * THUNDER_REACH;
    }

    /** Whether {@code villager} sleeps lightly on {@code night}: one in {@link #THUNDER_ONE_IN}, others every night. */
    public static boolean lightSleeper(UUID villager, long night) {
        return EveningSchedule.sharedRoll(villager, night, SALT_THUNDER, THUNDER_ONE_IN) == 0;
    }

    /**
     * Lightning struck near this sleeper: whether it sits up. Only a light sleeper does, and only at the first strike
     * of its night; a yes is remembered, so the same call again that night says no.
     *
     * @param night the night it sleeps through (for a night-shift worker's day rest: that day)
     */
    public static boolean thunderJolts(UUID villager, long night) {
        if (!lightSleeper(villager, night)) return false;
        Long had = THUNDER_NIGHT.get(villager);
        if (had != null && had == night) return false;
        THUNDER_NIGHT.put(villager, night);
        if (THUNDER_NIGHT.size() > KEPT) THUNDER_NIGHT.values().removeIf(n -> n != night);
        return true;
    }

    /**
     * The bell rang or a shout was heard: whether this sleeper is startled by it. Every sleeper is, once; a yes is
     * remembered and for {@link #ALARM_REARM} ticks the same call says no.
     */
    public static boolean alarmJolts(UUID villager, long now) {
        Long again = ALARM_AGAIN_AT.get(villager);
        // A time further ahead than the wait itself is left over from another world's clock: it does not count.
        if (again != null && now < again && again - now <= ALARM_REARM) return false;
        ALARM_AGAIN_AT.put(villager, now + ALARM_REARM);
        if (ALARM_AGAIN_AT.size() > KEPT) ALARM_AGAIN_AT.values().removeIf(t -> t <= now || t - now > ALARM_REARM);
        return true;
    }

    /** Ticks between the strike and this sleeper's start: 0 up to {@link #THUNDER_STAGGER}, always the same for it. */
    public static int thunderDelay(UUID villager) {
        // A mixed roll, not the id's own hashCode: in the film of 12-24 the four sleepers thunder woke all got 14 or 15 from it.
        return EveningSchedule.sharedRoll(villager, 0L, SALT_THUNDER_DELAY, THUNDER_STAGGER + 1);
    }

    /** The same after the bell: 0 up to {@link #ALARM_STAGGER}, and not in step with {@link #thunderDelay}. */
    public static int alarmDelay(UUID villager) {
        return EveningSchedule.sharedRoll(villager, 0L, SALT_ALARM_DELAY, ALARM_STAGGER + 1);
    }

    /** How long the server keeps a sleeper sitting upright: the client's blend, then the look around. */
    public static int uprightTicks() {
        return BedMoves.JOLT_BLEND + BedMoves.JOLT;
    }

    /** How long lying back down takes on the server: the short join out of the upright pose, then the clip. */
    public static int lieBackTicks() {
        return BedMoves.JOIN + BedMoves.LIE_BACK;
    }

    /** A defender the alarm calls out of bed sits up first for this long: the blend, then up to the upright picture. */
    public static int alarmUpTicks() {
        return BedMoves.JOLT_BLEND + BedMoves.JOLT_UPRIGHT;
    }

    /** Nothing remembered (tests, and a server that stops). */
    public static void forgetAll() {
        THUNDER_NIGHT.clear();
        ALARM_AGAIN_AT.clear();
    }
}
