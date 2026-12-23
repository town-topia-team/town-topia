package com.alex.test.village.brain;

import com.alex.test.village.stats.WellbeingBalance;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static com.alex.test.village.brain.EveningSchedule.Phase.DAY;
import static com.alex.test.village.brain.EveningSchedule.Phase.GATHER;
import static com.alex.test.village.brain.EveningSchedule.Phase.NIGHT;
import static com.alex.test.village.brain.EveningSchedule.Phase.WIND_DOWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EveningScheduleTest {

    private static UUID[] villagers(int count) {
        Random r = new Random(42);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    @Test
    void everyRollFallsInsideItsInclusiveWindowAndUsesTheWholeWindow() {
        int[] min = new int[9], max = new int[9];
        java.util.Arrays.fill(min, Integer.MAX_VALUE);
        java.util.Arrays.fill(max, Integer.MIN_VALUE);
        for (UUID id : villagers(4_000)) {
            EveningSchedule s = EveningSchedule.forVillager(id);
            for (long day = 0; day < 5; day++) {
                EveningSchedule.Night n = s.night(day);
                int[] v = {n.endWork(), n.headOut(), n.leave(), n.earlyBed(), n.tavernStay(),
                        n.libraryStay(), n.visits(), n.visit1(), n.visit2()};
                for (int i = 0; i < v.length; i++) {
                    min[i] = Math.min(min[i], v[i]);
                    max[i] = Math.max(max[i], v[i]);
                }
            }
        }
        int[] lo = {11_834, 12_000, 14_500, 13_000, 1_500, 1_560, 1, 400, 400};
        int[] hi = {12_500, 12_800, 15_500, 14_000, 2_400, 2_100, 2, 900, 900};
        for (int i = 0; i < lo.length; i++) {
            assertEquals(lo[i], min[i], "min of roll " + i);
            assertEquals(hi[i], max[i], "max of roll " + i);
        }
    }

    @Test
    void rollsAreStableAcrossReloadsButChangeEveryNight() {
        for (UUID id : villagers(200)) {
            EveningSchedule a = EveningSchedule.forVillager(id);
            // A reload rebuilds the UUID from its saved string form.
            EveningSchedule b = EveningSchedule.forVillager(UUID.fromString(id.toString()));
            for (long day = 0; day < 3; day++) assertEquals(a.night(day), b.night(day));
        }
        // Nothing is fixed per villager: over a few weeks its times move around.
        EveningSchedule s = EveningSchedule.forVillager(UUID.fromString("12345678-9abc-def0-1234-56789abcdef0"));
        Set<Integer> ends = new HashSet<>(), heads = new HashSet<>(), leaves = new HashSet<>();
        for (long day = 0; day < 30; day++) {
            ends.add(s.night(day).endWork());
            heads.add(s.night(day).headOut());
            leaves.add(s.night(day).leave());
        }
        assertTrue(ends.size() > 20 && heads.size() > 20 && leaves.size() > 20);
    }

    @Test
    void theTimesUseIndependentSalts() {
        // With one shared hash an early finisher would also head out and leave
        // early. Count nights where all three land within 5% of each other.
        int lockstep = 0, total = 0;
        for (UUID id : villagers(2_000)) {
            EveningSchedule.Night n = EveningSchedule.forVillager(id).night(7);
            double e = (n.endWork() - 11_834) / 666.0;
            double h = (n.headOut() - 12_000) / 800.0;
            double l = (n.leave() - 14_500) / 1_000.0;
            if (Math.abs(e - h) < 0.05 && Math.abs(h - l) < 0.05) lockstep++;
            total++;
        }
        assertTrue(lockstep < total * 0.02, "lockstep " + lockstep);
    }

    @Test
    void phasesChangeExactlyAtTheRolledTimes() {
        // A night whose head-out comes after its end of work (the two windows overlap).
        EveningSchedule.Night n = null;
        for (UUID id : villagers(200)) {
            EveningSchedule.Night candidate = EveningSchedule.forVillager(id).night(7);
            if (candidate.headOut() > candidate.endWork() + 1) { n = candidate; break; }
        }
        long day = 7 * 24_000L;
        assertEquals(DAY,       n.phaseAt(day, false));
        assertEquals(DAY,       n.phaseAt(day + n.endWork() - 1, false));
        assertEquals(WIND_DOWN, n.phaseAt(day + n.endWork(), false));
        assertEquals(WIND_DOWN, n.phaseAt(day + n.headOut() - 1, false));
        assertEquals(GATHER,    n.phaseAt(day + n.headOut(), false));
        assertEquals(GATHER,    n.phaseAt(day + n.leave() - 1, false));
        assertEquals(NIGHT,     n.phaseAt(day + n.leave(), false));
        assertEquals(NIGHT,     n.phaseAt(day + 23_200, false));
        assertEquals(DAY,       n.phaseAt(day + 23_201, false));
        // An early sleeper's night starts at its early bedtime.
        assertEquals(NIGHT,     n.phaseAt(day + n.earlyBed(), true));
        assertEquals(n.leave() - n.endWork(), n.ticksUntilLeave(day + n.endWork(), false));
        assertEquals(0, n.ticksUntilLeave(day + n.leave(), false));
    }

    @Test
    void timeOfDayAndDayIndexHandleTimeSkips() {
        assertEquals(-1, EveningSchedule.dayIndex(-1));
        assertEquals(23_999, EveningSchedule.timeOfDay(-1));
        assertEquals(100, EveningSchedule.dayIndex(100 * 24_000L + 13_000));
    }

    @Test
    void aGuestLeavesAtTheLaterOfItsLeavingTimeAndItsStay() {
        // Arrived late: the stay decides.
        assertEquals(10_000 + 2_000, EveningSchedule.guestLeavesAt(11_000, 10_000, 2_000));
        // Arrived early: the personal leaving time decides.
        assertEquals(15_000, EveningSchedule.guestLeavesAt(15_000, 10_000, 2_000));
        // The stay counts from arrival, not from setting off.
        assertFalse(EveningSchedule.stayUsedUp(11_999, 10_000, 2_000));
        assertTrue(EveningSchedule.stayUsedUp(12_000, 10_000, 2_000));
        // Not arrived yet: never used up, whatever the time.
        assertFalse(EveningSchedule.stayUsedUp(99_999, Long.MIN_VALUE, 2_000));
    }

    @Test
    void earlySleepersAreTenPercentAndChangeNightly() {
        UUID village = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
        List<UUID> roster = new ArrayList<>(List.of(villagers(40)));
        Set<UUID> ever = new HashSet<>();
        double sum = 0;
        for (long day = 0; day < 200; day++) {
            int count = 0;
            for (UUID id : roster) {
                if (EveningSchedule.isEarlySleeper(id, roster, village, day)) {
                    count++;
                    ever.add(id);
                }
            }
            assertEquals(EveningSchedule.earlySleeperCount(village, day, roster.size()), count);
            assertEquals(4, count, "a flat 10% of 40");
            sum += count;
        }
        assertEquals(4.0, sum / 200, 1e-9);
        assertTrue(ever.size() > 30, "early sleepers rotate: " + ever.size());
        // A small village sometimes gets none and sometimes one.
        Set<Integer> small = new HashSet<>();
        for (long day = 0; day < 100; day++) small.add(EveningSchedule.earlySleeperCount(village, day, 4));
        assertTrue(small.contains(0) && small.contains(1), "small " + small);
    }

    @Test
    void theBardSetsOffToBeAtTheTavernByTwelveThousandWhateverItsEndOfWork() {
        assertEquals(12_000, EveningSchedule.BARD_ARRIVE_BY);
        for (UUID id : villagers(500)) {
            EveningSchedule.Night n = EveningSchedule.forVillager(id).night(3);
            for (double blocks : new double[]{0, 10, 30, 60, 500}) {
                int depart = n.bardDeparture(blocks);
                assertEquals(Math.max(EveningSchedule.BARD_EARLIEST_DEPARTURE,
                        12_000 - (100 + Math.round(7 * blocks))), depart);
            }
            assertTrue(n.bardDeparture(60) <= n.bardDeparture(10));
        }
    }

    @Test
    void theBardStaysUntilTheLastGuestHasGoneWithNoCutoff() {
        EveningSchedule.Night n = EveningSchedule.forVillager(
                UUID.fromString("0f4c2b8e-4a55-4f6e-9d1c-2a7b3c4d5e6f")).night(0);
        assertTrue(n.bardStillPlaying(n.headOut() + 1, false));
        assertTrue(n.bardStillPlaying(n.leave() + 1, true));
        assertFalse(n.bardStillPlaying(n.leave() + 1, false));
        // No last possible time any more: guests past 15,500 keep the music going.
        assertTrue(n.bardStillPlaying(17_000, true));
        assertFalse(n.bardStillPlaying(n.endWork(), true));
    }

    @Test
    void aNormalBedtimeStillRestoresATiredVillager() {
        // The latest ordinary leaving time plus a walk home and a meal, from a
        // tired villager's wellbeing, sleeping until the world's dawn. Guests
        // who stay later go to bed later; the very tired leave early instead.
        long bedtime = EveningSchedule.LEAVE_MAX + 1_200;
        float wellbeing = 30f;
        for (long tick = 0; tick < EveningSchedule.WAKE_TIME - bedtime; tick++) {
            wellbeing = WellbeingBalance.recover(wellbeing, true);
        }
        assertEquals(75f, wellbeing, 0.01f);
        assertTrue(EveningSchedule.PROJECTED_BEDTIME > EveningSchedule.LEAVE_MIN);
        assertTrue(EveningSchedule.WAKE_TIME - EveningSchedule.PROJECTED_BEDTIME >= 6_000);
    }
}
