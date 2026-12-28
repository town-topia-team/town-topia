package com.alex.test.village.brain;

import java.util.UUID;

/**
 * How a snore sounds and when the next one comes. Who snores, and the gaps, are {@link SleepStyle}'s; this is the
 * part of {@code client.SleepSounds} that needs no Minecraft, so JUnit can run it.
 *
 * <p>Snores are played by each player's own game from what it sees (a villager asleep in a bed), as the readers'
 * sounds are ({@link LibraryCues}): the server sends nothing. The id asked with is therefore the one every game
 * knows a villager by, its entity UUID.
 */
public final class Snoring {

    /** Blocks at which a snore can no longer be heard. It gets softer in a straight line up to there. */
    public static final double REACH = 6.0;
    /** How loud a snore is right at the bed, of 1. */
    public static final float LOUDEST = 0.35f;
    /** Each snorer has its own height of voice between these (Minecraft's pitch, 1 = as recorded). */
    public static final float PITCH_LOW = 0.75f, PITCH_HIGH = 0.95f;

    private static final long SALT_PITCH = 0x5EED_500E_0100L;

    private Snoring() {}

    /** How loud a snore is for an ear {@code far} blocks away: nothing from {@link #REACH} on. */
    public static double heard(double far) {
        return LOUDEST * Math.max(0, 1 - Math.max(0, far) / REACH);
    }

    /** This snorer's height of voice: always the same for one villager. */
    public static float pitch(UUID villager) {
        return PITCH_LOW + (float) EveningSchedule.sharedFraction(villager, 0L, SALT_PITCH) * (PITCH_HIGH - PITCH_LOW);
    }

    /**
     * One sleeper's snores as one game counts them: a tick at a time, and only while it is seen asleep in a bed.
     * Awake, startled out of bed or getting up it is quiet, and the next sleep starts with a whole gap.
     */
    public static final class Clock {
        private final UUID villager;
        private final boolean snorer;
        /** Ticks to the next snore; below 0 while not asleep. */
        private int wait = -1;
        /** Snores begun so far: each gap is its own roll ({@link SleepStyle#snoreGap}). */
        private long count;

        public Clock(UUID villager) {
            this.villager = villager;
            this.snorer = SleepStyle.snores(villager);
        }

        /** One tick. True on the tick a snore starts. */
        public boolean tick(boolean asleepInBed) {
            if (!snorer) return false;
            if (!asleepInBed) {
                wait = -1;
                return false;
            }
            if (wait < 0) wait = SleepStyle.snoreGap(villager, count++);
            if (--wait > 0) return false;
            wait = SleepStyle.snoreGap(villager, count++);
            return true;
        }
    }
}
