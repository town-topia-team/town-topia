package com.alex.test.village.brain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Woken at night without leaving the bed (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, round 10): who
 * sits up at thunder, how often the bell startles a sleeper, and how long the game waits for each part.
 */
class NightScareTest {

    private static UUID[] villagers(int count) {
        Random r = new Random(1224);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    @BeforeEach
    void nothingRemembered() {
        NightScare.forgetAll();
    }

    @Test
    void theLengthsAreThePlans() {
        assertEquals(60, BedMoves.JOLT);
        assertEquals(12, BedMoves.JOLT_UPRIGHT);
        assertEquals(4, BedMoves.JOLT_BLEND);
        assertTrue(BedMoves.JOLT_BLEND < BedMoves.WAKE_BLEND, "a fright starts faster than a waking");
        assertEquals(2, BedMoves.JOIN);
        assertEquals(34, BedMoves.LIE_BACK);
        // A blend plays before the clip's own first picture: the server waits blend and clip.
        assertEquals(64, NightScare.uprightTicks());
        assertEquals(36, NightScare.lieBackTicks());
        assertEquals(16, NightScare.alarmUpTicks());
        assertTrue(NightScare.alarmUpTicks() < NightScare.uprightTicks(), "a defender leaves from the upright picture, before the look around");
        // The game counts the sit-up and the look around itself: bed_jolt is not a clip it waits for by its length.
        assertFalse(BedMoves.clipTicks().containsKey(BedMoves.JOLT_CLIP));
        assertTrue(BedMoves.clipTicks().containsKey(BedMoves.LIE_BACK_CLIP));
        assertEquals(15, NightScare.THUNDER_STAGGER);
        assertEquals(20, NightScare.ALARM_STAGGER);
        assertEquals(600, NightScare.ALARM_REARM);
        assertEquals(3, NightScare.THUNDER_ONE_IN);
    }

    @Test
    void lightningCountsUpToSixtyFourBlocksAwayMeasuredFlat() {
        assertTrue(NightScare.near(0, 0));
        assertTrue(NightScare.near(64, 0));
        assertTrue(NightScare.near(-45, 45));
        assertFalse(NightScare.near(64.5, 0));
        assertFalse(NightScare.near(46, -46));
    }

    @Test
    void oneSleeperInThreeIsALightSleeperAndNotTheSameOnesEveryNight() {
        UUID[] ids = villagers(900);
        int light = 0, sameBothNights = 0, lightEitherNight = 0;
        for (UUID id : ids) {
            boolean tonight = NightScare.lightSleeper(id, 40);
            boolean tomorrow = NightScare.lightSleeper(id, 41);
            assertEquals(tonight, NightScare.lightSleeper(id, 40), "the same all night");
            if (tonight) light++;
            if (tonight && tomorrow) sameBothNights++;
            if (tonight || tomorrow) lightEitherNight++;
        }
        assertTrue(light > 250 && light < 350, "about a third: " + light);
        // Were it always the same villagers, all of tonight's would be tomorrow's too.
        assertTrue(sameBothNights < light / 2, "others the next night: " + sameBothNights + " of " + light);
        assertTrue(lightEitherNight > light + 100, "the two nights' sleepers differ: " + lightEitherNight);
        // Over a fortnight nearly everybody has been woken by thunder once.
        int ever = 0;
        for (UUID id : ids) {
            for (long night = 0; night < 14; night++) {
                if (NightScare.lightSleeper(id, night)) {
                    ever++;
                    break;
                }
            }
        }
        assertTrue(ever > 880, "nobody is spared for ever: " + ever);
    }

    @Test
    void thunderSitsALightSleeperUpOnceANight() {
        UUID light = null, sound = null;
        for (UUID id : villagers(50)) {
            if (NightScare.lightSleeper(id, 9) && light == null) light = id;
            if (!NightScare.lightSleeper(id, 9) && sound == null) sound = id;
        }
        assertTrue(light != null && sound != null);
        assertFalse(NightScare.thunderJolts(sound, 9), "a sound sleeper hears nothing");
        assertFalse(NightScare.thunderJolts(sound, 9));
        assertTrue(NightScare.thunderJolts(light, 9), "the first strike of its night");
        assertFalse(NightScare.thunderJolts(light, 9), "not again that night");
        assertFalse(NightScare.thunderJolts(light, 9));
        // Another night it may again, if it is a light sleeper then.
        for (long night = 10; night < 60; night++) {
            if (!NightScare.lightSleeper(light, night)) continue;
            assertTrue(NightScare.thunderJolts(light, night), "night " + night);
            assertFalse(NightScare.thunderJolts(light, night));
            break;
        }
    }

    @Test
    void manyVillagersAreRememberedWithoutForgettingTonight() {
        UUID[] ids = villagers(3000);
        Set<UUID> sat = new HashSet<>();
        for (UUID id : ids) if (NightScare.thunderJolts(id, 5)) sat.add(id);
        assertTrue(sat.size() > 800, "a third of them: " + sat.size());
        for (UUID id : sat) assertFalse(NightScare.thunderJolts(id, 5), "once a night, however many there are");
    }

    @Test
    void theBellStartlesASleeperOnceAndNotAgainForSixHundredTicks() {
        UUID id = villagers(1)[0];
        assertTrue(NightScare.alarmJolts(id, 10_000));
        assertFalse(NightScare.alarmJolts(id, 10_001), "the same alarm");
        assertFalse(NightScare.alarmJolts(id, 10_599));
        assertTrue(NightScare.alarmJolts(id, 10_600), "a later alarm");
        assertFalse(NightScare.alarmJolts(id, 10_700));
        // Each sleeper for itself.
        UUID other = villagers(2)[1];
        assertTrue(NightScare.alarmJolts(other, 10_700));
        // Another world in the same game, its clock far behind: the old time does not hold it down for ever.
        assertTrue(NightScare.alarmJolts(id, 50));
        assertFalse(NightScare.alarmJolts(id, 60));
    }

    @Test
    void sleepersDoNotAllJumpOnTheSameTick() {
        Set<Integer> thunder = new HashSet<>(), alarm = new HashSet<>();
        int inStep = 0;
        UUID[] ids = villagers(400);
        for (UUID id : ids) {
            int t = NightScare.thunderDelay(id), a = NightScare.alarmDelay(id);
            assertTrue(t >= 0 && t <= 15, "thunder " + t);
            assertTrue(a >= 0 && a <= 20, "alarm " + a);
            assertEquals(t, NightScare.thunderDelay(id), "always the same for it");
            assertEquals(a, NightScare.alarmDelay(id));
            thunder.add(t);
            alarm.add(a);
            if (t == a) inStep++;
        }
        assertEquals(16, thunder.size(), "every tick from 0 to 15 is somebody's");
        assertEquals(21, alarm.size(), "every tick from 0 to 20 is somebody's");
        assertTrue(inStep < 100, "the two are not the same number: " + inStep);
    }

    /** Film of 12-24: the four sleepers thunder woke all sat up on tick 14 or 15, because the delay was the id's own hashCode. */
    @Test
    void idsThatLookAlikeStillSitUpOneAfterAnother() {
        Set<Integer> thunder = new HashSet<>(), alarm = new HashSet<>();
        for (int i = 0; i < 64; i++) {
            // Every one of these has the same last four bits in its hashCode.
            UUID id = new UUID(((long) i) << 8, 0x0FL);
            assertEquals(15, Math.floorMod(id.hashCode(), 16), "the old rule put them all on one tick");
            thunder.add(NightScare.thunderDelay(id));
            alarm.add(NightScare.alarmDelay(id));
        }
        assertTrue(thunder.size() >= 12, "thunder spread over " + thunder.size() + " ticks");
        assertTrue(alarm.size() >= 14, "the bell spread over " + alarm.size() + " ticks");
    }
}
