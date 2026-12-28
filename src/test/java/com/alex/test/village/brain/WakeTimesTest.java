package com.alex.test.village.brain;

import com.alex.test.village.brain.WakeTimes.Kind;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WakeTimesTest {

    private static final int DAY = 24_000;

    private static UUID[] villagers(int count) {
        Random r = new Random(523);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    /**
     * The rule in the game before wake times, copied from
     * {@code VillagerBrain.isNight(ServerLevel, UUID)}: {@code isNightAt(dayTime - delay)},
     * night from 12,700 to 23,200, both included.
     */
    private static boolean nightBeforeWakeTimes(long dayTime, int delay) {
        long t = Math.floorMod(dayTime - delay, 24000L);
        return t >= 12700L && t <= 23200L;
    }

    // -------------------------------------------------------------------------
    // The clock
    // -------------------------------------------------------------------------

    @Test
    void theNumbersAreTheGamesOwn() {
        assertEquals(23_200, WakeTimes.WAKE_TIME);
        assertEquals(EveningSchedule.WAKE_TIME, WakeTimes.WAKE_TIME);
        assertEquals(100, WakeTimes.ID_SPREAD);
        assertEquals(650, WakeTimes.MAX_EXTRA);
        assertEquals(23_949, WakeTimes.latestWake());
        assertEquals(WakeTimes.WAKE_TIME + WakeTimes.MAX_EXTRA + WakeTimes.ID_SPREAD - 1, WakeTimes.latestWake());
        // A margin inside the old day: the latest riser is up at 23,950, fifty ticks before the day number changes.
        assertEquals(DAY - 50, WakeTimes.latestWake() + 1, "first tick the latest sleeper is awake");
        assertEquals(650, Kind.LATE.max);
        assertEquals(WakeTimes.MAX_EXTRA, Math.max(Kind.EARLY.max, Math.max(Kind.ORDINARY.max, Kind.LATE.max)));
    }

    @Test
    void withNoExtraItIsTodaysRuleAtEveryTimeOfDayForEveryDelay() {
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            for (int t = 0; t < DAY; t++) {
                boolean today = nightBeforeWakeTimes(t, delay);
                if (today != WakeTimes.isNight(t, delay, 0)) {
                    assertEquals(today, WakeTimes.isNight(t, delay, 0), "time " + t + " delay " + delay);
                }
            }
        }
        // The world clock is a running count, far past one day, and /time set can leave it anywhere.
        Random r = new Random(7);
        for (int i = 0; i < 200_000; i++) {
            long dayTime = r.nextLong() >> 20;
            int delay = r.nextInt(WakeTimes.ID_SPREAD);
            assertEquals(nightBeforeWakeTimes(dayTime, delay), WakeTimes.isNight(dayTime, delay, 0));
        }
    }

    @Test
    void theDuskEdgeDoesNotMoveWithTheExtra() {
        int[] extras = {0, 1, 99, 150, 350, 450, 649, 650};
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            for (int extra = 0; extra <= WakeTimes.MAX_EXTRA; extra++) {
                assertFalse(WakeTimes.isNight(12_700 + delay - 1, delay, extra), "one tick before dusk");
                assertTrue(WakeTimes.isNight(12_700 + delay, delay, extra), "dusk");
            }
            // Nothing before the old dawn changes at all: from the day's first tick to 23,200 on its own clock.
            for (int extra : extras) {
                for (int t = 0; t <= 23_200 + delay; t++) {
                    if (nightBeforeWakeTimes(t, delay) != WakeTimes.isNight(t, delay, extra)) {
                        assertEquals(nightBeforeWakeTimes(t, delay), WakeTimes.isNight(t, delay, extra),
                                "time " + t + " delay " + delay + " extra " + extra);
                    }
                }
            }
        }
    }

    @Test
    void theDawnEdgeMovesByExactlyTheExtra() {
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            for (int extra = 0; extra <= WakeTimes.MAX_EXTRA; extra++) {
                int lastAsleep = 23_200 + delay + extra;
                assertTrue(WakeTimes.isNight(lastAsleep, delay, extra), "delay " + delay + " extra " + extra);
                assertFalse(WakeTimes.isNight(lastAsleep + 1, delay, extra), "delay " + delay + " extra " + extra);
                assertTrue(lastAsleep <= WakeTimes.latestWake());
                assertTrue(lastAsleep + 1 <= 23_950, "first awake tick " + (lastAsleep + 1) + " is too near midnight");
            }
        }
        // The very last one: asleep at 23,949, up at 23,950, still inside the old day.
        assertTrue(WakeTimes.isNight(23_949, 99, 650));
        assertFalse(WakeTimes.isNight(23_950, 99, 650));
    }

    @Test
    void nobodyIsStillAsleepAfterMidnightBecauseOfTheExtra() {
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            for (int extra = 0; extra <= WakeTimes.MAX_EXTRA; extra++) {
                for (int t = 0; t < WakeTimes.ID_SPREAD; t++) {
                    if (WakeTimes.isNight(t, delay, extra) || WakeTimes.isNight(DAY + t, delay, extra)) {
                        assertFalse(true, "night at " + t + " of the next day: delay " + delay + " extra " + extra);
                    }
                }
                // Nor in the last fifty ticks of the old day: everybody is up by 23,950.
                for (int t = 23_950; t < DAY; t++) {
                    if (WakeTimes.isNight(t, delay, extra)) {
                        assertFalse(true, "still night at " + t + ": delay " + delay + " extra " + extra);
                    }
                }
            }
        }
    }

    @Test
    void everyDayHasOneNightInOnePieceWhateverTheExtra() {
        int[] extras = {0, 1, 150, 449, 650};
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            for (int extra : extras) {
                int first = -1, last = -1, ticks = 0, starts = 0;
                boolean before = WakeTimes.isNight(-1, delay, extra);
                for (int t = 0; t < DAY; t++) {
                    boolean night = WakeTimes.isNight(t, delay, extra);
                    if (night) {
                        if (first < 0) first = t;
                        last = t;
                        ticks++;
                    }
                    if (night && !before) starts++;
                    before = night;
                }
                assertEquals(12_700 + delay, first);
                assertEquals(23_200 + delay + extra, last);
                assertEquals(last - first + 1, ticks);
                assertEquals(1, starts);
            }
        }
    }

    @Test
    void anExtraOutsideItsRangeIsHeldToIt() {
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay += 9) {
            for (int t = 0; t < DAY; t++) {
                assertEquals(WakeTimes.isNight(t, delay, 650), WakeTimes.isNight(t, delay, 651));
                assertEquals(WakeTimes.isNight(t, delay, 650), WakeTimes.isNight(t, delay, 700));
                assertEquals(WakeTimes.isNight(t, delay, 650), WakeTimes.isNight(t, delay, 50_000));
                assertEquals(WakeTimes.isNight(t, delay, 0), WakeTimes.isNight(t, delay, -1));
                assertEquals(WakeTimes.isNight(t, delay, 0), WakeTimes.isNight(t, delay, -50_000));
            }
        }
    }

    // -------------------------------------------------------------------------
    // The rolls
    // -------------------------------------------------------------------------

    @Test
    void everyKindSleepsInWithinItsOwnRangeAndUsesAllOfIt() {
        Kind[] kinds = {Kind.EARLY, Kind.ORDINARY, Kind.LATE};
        int[] lo = {0, 100, 350};
        int[] hi = {150, 450, 650};
        int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (UUID id : villagers(4_000)) {
            for (long day = -2; day < 8; day++) {
                for (int k = 0; k < kinds.length; k++) {
                    int extra = WakeTimes.extra(id, day, kinds[k], false);
                    assertTrue(extra >= lo[k] && extra <= hi[k], kinds[k] + " " + extra);
                    assertTrue(extra >= 0 && extra <= WakeTimes.MAX_EXTRA);
                    min[k] = Math.min(min[k], extra);
                    max[k] = Math.max(max[k], extra);
                }
            }
        }
        for (int k = 0; k < kinds.length; k++) {
            assertEquals(lo[k], min[k], "earliest " + kinds[k]);
            assertEquals(hi[k], max[k], "latest " + kinds[k]);
        }
    }

    @Test
    void theWatchKeepsTodaysClock() {
        for (UUID id : villagers(2_000)) {
            for (long day = 0; day < 10; day++) {
                assertEquals(0, WakeTimes.extra(id, day, Kind.ON_WATCH, false));
                assertEquals(0, WakeTimes.extra(id, day, Kind.ON_WATCH, true));
            }
        }
    }

    @Test
    void aLateTavernGuestSleepsInLikeAChildWhateverItsJob() {
        Kind[] kinds = {Kind.EARLY, Kind.ORDINARY, Kind.LATE};
        int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        int mornings = 0, onTheLastTick = 0;
        for (UUID id : villagers(4_000)) {
            for (long day = 0; day < 10; day++) {
                int lateRiser = WakeTimes.extra(id, day, Kind.LATE, false);
                for (int k = 0; k < kinds.length; k++) {
                    int guest = WakeTimes.extra(id, day, kinds[k], true);
                    assertTrue(guest >= 350 && guest <= 650, kinds[k] + " after a late night: " + guest);
                    // The late riser's own roll for that day, not its job's roll pushed up.
                    assertEquals(lateRiser, guest, kinds[k].toString());
                    min[k] = Math.min(min[k], guest);
                    max[k] = Math.max(max[k], guest);
                    mornings++;
                    if (guest == 650) onTheLastTick++;
                }
            }
        }
        for (int k = 0; k < kinds.length; k++) {
            assertEquals(350, min[k], "earliest late guest, " + kinds[k]);
            assertEquals(650, max[k], "latest late guest, " + kinds[k]);
        }
        // Nothing is cut off at the top, so late guests do not pile up on the last tick (1 in 301 lands there).
        assertTrue(onTheLastTick * 100 < mornings, onTheLastTick + " of " + mornings + " on the last tick");
    }

    @Test
    void theSameVillagerWakesAtADifferentTimeEveryDayAndTheSameAfterAReload() {
        for (UUID id : villagers(300)) {
            UUID reloaded = UUID.fromString(id.toString());
            Set<Integer> early = new HashSet<>(), plain = new HashSet<>(), late = new HashSet<>();
            for (long day = 0; day < 30; day++) {
                for (Kind kind : Kind.values()) {
                    assertEquals(WakeTimes.extra(id, day, kind, false), WakeTimes.extra(reloaded, day, kind, false));
                    assertEquals(WakeTimes.extra(id, day, kind, true), WakeTimes.extra(reloaded, day, kind, true));
                }
                early.add(WakeTimes.extra(id, day, Kind.EARLY, false));
                plain.add(WakeTimes.extra(id, day, Kind.ORDINARY, false));
                late.add(WakeTimes.extra(id, day, Kind.LATE, false));
            }
            assertTrue(early.size() >= 20, "early riser: " + early.size() + " different mornings in 30");
            assertTrue(plain.size() >= 22, "ordinary: " + plain.size() + " different mornings in 30");
            assertTrue(late.size() >= 22, "late riser: " + late.size() + " different mornings in 30");
        }
    }

    @Test
    void villagersOfOneKindAreSpreadOverTheirRange() {
        UUID[] ids = villagers(300);
        for (Kind kind : new Kind[] {Kind.EARLY, Kind.ORDINARY, Kind.LATE}) {
            int lo = WakeTimes.extra(ids[0], 3, kind, false), hi = lo;
            Set<Integer> seen = new HashSet<>();
            int[] quarter = new int[4];
            int from = kind == Kind.EARLY ? 0 : kind == Kind.ORDINARY ? 100 : 350;
            int width = kind == Kind.EARLY ? 151 : kind == Kind.ORDINARY ? 351 : 301;
            int different = kind == Kind.EARLY ? 110 : kind == Kind.ORDINARY ? 180 : 165;
            for (UUID id : ids) {
                int extra = WakeTimes.extra(id, 3, kind, false);
                seen.add(extra);
                lo = Math.min(lo, extra);
                hi = Math.max(hi, extra);
                quarter[Math.min(3, (extra - from) * 4 / width)]++;
            }
            assertTrue(seen.size() >= different, kind + ": only " + seen.size() + " wake times among 300");
            assertTrue(hi - lo >= width * 9 / 10, kind + " spread over only " + (hi - lo) + " ticks");
            for (int q = 0; q < 4; q++) {
                assertTrue(quarter[q] >= 50 && quarter[q] <= 100, kind + " quarter " + q + " holds " + quarter[q]);
            }
        }
    }

    @Test
    void theSleepInDoesNotMoveWithTheSpreadById() {
        // The 0 to 99 spread comes from the id too (VillagerBrain.scheduleDelay): the two must not line up,
        // or villagers with the same delay would all get up together.
        Map<Integer, Set<Integer>> byDelay = new HashMap<>();
        for (UUID id : villagers(6_000)) {
            int delay = Math.floorMod(id.hashCode(), WakeTimes.ID_SPREAD);
            byDelay.computeIfAbsent(delay, d -> new HashSet<>()).add(WakeTimes.extra(id, 11, Kind.ORDINARY, false));
        }
        assertEquals(WakeTimes.ID_SPREAD, byDelay.size());
        for (Map.Entry<Integer, Set<Integer>> e : byDelay.entrySet()) {
            assertTrue(e.getValue().size() >= 25, "delay " + e.getKey() + ": " + e.getValue().size() + " wake times");
        }
    }

    @Test
    void theVillageWakesInOrderEarlyJobsFirstChildrenLast() {
        UUID[] ids = villagers(2_000);
        double early = 0, plain = 0, late = 0;
        for (UUID id : ids) {
            early += WakeTimes.extra(id, 5, Kind.EARLY, false);
            plain += WakeTimes.extra(id, 5, Kind.ORDINARY, false);
            late += WakeTimes.extra(id, 5, Kind.LATE, false);
        }
        early /= ids.length;
        plain /= ids.length;
        late /= ids.length;
        assertTrue(Math.abs(early - 75) < 6, "early mean " + early);
        assertTrue(Math.abs(plain - 275) < 12, "ordinary mean " + plain);
        assertTrue(Math.abs(late - 500) < 12, "late mean " + late);
    }

    // -------------------------------------------------------------------------
    // Wired into the game (round 5): who is which kind, the late guest, the cheap clock
    // -------------------------------------------------------------------------

    @Test
    void earlyJobsChildrenAndEverybodyElseByTheNameOfTheJob() {
        for (String job : new String[] {"FARMER", "RANCHER", "COOK", "LUMBERJACK"}) {
            assertEquals(Kind.EARLY, WakeTimes.kindOf(job, false), job);
        }
        assertEquals(Kind.LATE, WakeTimes.kindOf("CHILD", false));
        for (String job : new String[] {"NONE", "BLACKSMITH", "BUTCHER", "MINER", "BUILDER", "BARD", "CLERIC", "DRUID",
                "ENCHANTER", "TEACHER", "TRADESMAN", "RELIC_HUNTER", "CARTOGRAPHER"}) {
            assertEquals(Kind.ORDINARY, WakeTimes.kindOf(job, false), job);
        }
        // A job nobody has heard of, a name spelt another way, no name at all: an ordinary riser, never a crash.
        assertEquals(Kind.ORDINARY, WakeTimes.kindOf("ASTRONOMER", false));
        assertEquals(Kind.ORDINARY, WakeTimes.kindOf("farmer", false));
        assertEquals(Kind.ORDINARY, WakeTimes.kindOf("", false));
        assertEquals(Kind.ORDINARY, WakeTimes.kindOf(null, false));
    }

    @Test
    void theWatchIsWhoeverTheGameSaysKeepsAShiftNotAJobName() {
        // By its name alone a guard is nobody special: the game's own test (a defender, a night-shift cleric) decides.
        for (String job : new String[] {"GUARD", "CAPTAIN", "ARCHER", "MAGE", "CLERIC"}) {
            assertEquals(Kind.ORDINARY, WakeTimes.kindOf(job, false), job);
            assertEquals(Kind.ON_WATCH, WakeTimes.kindOf(job, true), job);
        }
        // The watch comes first, whatever the job: a farmer or a child on a shift keeps today's clock too.
        for (String job : new String[] {"FARMER", "CHILD", "NONE", null}) {
            assertEquals(Kind.ON_WATCH, WakeTimes.kindOf(job, true), String.valueOf(job));
        }
        for (UUID id : villagers(500)) {
            assertEquals(0, WakeTimes.extra(id, 9, WakeTimes.kindOf("GUARD", true), false));
            assertEquals(0, WakeTimes.extra(id, 9, WakeTimes.kindOf("CLERIC", true), true));
        }
    }

    @Test
    void aTavernGuestIsOutLateFromMidnightUntilDawn() {
        assertEquals(18_000, WakeTimes.LATE_GUEST_FROM);
        // Later than the ordinary leaving window: most guests overstay that one (27 of 29 in the film of 12-24).
        assertTrue(WakeTimes.LATE_GUEST_FROM > EveningSchedule.LEAVE_MAX);
        for (int t = 0; t < DAY; t++) {
            boolean late = t >= 18_000 && t <= 23_200;
            if (late != WakeTimes.lateAtTavern(t)) assertEquals(late, WakeTimes.lateAtTavern(t), "time " + t);
        }
        // Somebody who goes home at the earliest leaving time, or is there for an hour in the early evening, is not.
        assertFalse(WakeTimes.lateAtTavern(EveningSchedule.LEAVE_MIN));
        assertFalse(WakeTimes.lateAtTavern(EveningSchedule.HEAD_OUT_MAX + EveningSchedule.TAVERN_STAY_MIN));
        assertFalse(WakeTimes.lateAtTavern(EveningSchedule.LEAVE_MAX));
        // The world clock is a running count, and /time set can leave it anywhere.
        assertTrue(WakeTimes.lateAtTavern(7L * DAY + 18_000));
        assertFalse(WakeTimes.lateAtTavern(7L * DAY + 17_999));
        assertTrue(WakeTimes.lateAtTavern(-3L * DAY + 20_000));
        assertFalse(WakeTimes.lateAtTavern(-3L * DAY + 23_201));
    }

    @Test
    void theSleepInDecidesOnlyInTheStretchAfterTheVillagersOwnDawn() {
        int[] between = {1, 150, 449};
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            int decidingTicks = 0;
            for (int t = 0; t < DAY; t++) {
                boolean none = WakeTimes.isNight(t, delay, 0);
                boolean most = WakeTimes.isNight(t, delay, WakeTimes.MAX_EXTRA);
                boolean decides = WakeTimes.extraDecides(t, delay);
                if (decides != (none != most)) {
                    assertEquals(none != most, decides, "time " + t + " delay " + delay);
                }
                if (decides) {
                    decidingTicks++;
                    // It is the dawn edge that moves, never the dusk edge: awake without a sleep-in, asleep with the longest.
                    assertFalse(none, "time " + t + " delay " + delay);
                    assertTrue(most, "time " + t + " delay " + delay);
                } else {
                    for (int extra : between) {
                        if (WakeTimes.isNight(t, delay, extra) != none) {
                            assertEquals(none, WakeTimes.isNight(t, delay, extra), "time " + t + " delay " + delay + " extra " + extra);
                        }
                    }
                }
            }
            assertEquals(WakeTimes.MAX_EXTRA, decidingTicks, "delay " + delay);
            assertFalse(WakeTimes.extraDecides(23_200 + delay, delay), "the old last tick of the night");
            assertTrue(WakeTimes.extraDecides(23_201 + delay, delay), "the old first tick of the day");
            assertTrue(WakeTimes.extraDecides(23_850 + delay, delay));
            assertFalse(WakeTimes.extraDecides(23_851 + delay, delay));
        }
    }

    /**
     * {@code VillagerBrain.isNight(ctx)} looks a villager's sleep-in up only where it decides and takes 0
     * everywhere else. That shortcut must give the very clock the full rule gives.
     */
    @Test
    void theClockIsTheSameWhenTheSleepInIsOnlyLookedUpWhereItDecides() {
        int[] extras = {0, 1, 75, 150, 275, 450, 500, 649, 650};
        for (int delay = 0; delay < WakeTimes.ID_SPREAD; delay++) {
            for (int extra : extras) {
                for (int t = 0; t < DAY; t++) {
                    boolean full = WakeTimes.isNight(t, delay, extra);
                    boolean shortcut = WakeTimes.isNight(t, delay, WakeTimes.extraDecides(t, delay) ? extra : 0);
                    if (full != shortcut) assertEquals(full, shortcut, "time " + t + " delay " + delay + " extra " + extra);
                }
            }
        }
        Random r = new Random(11);
        for (int i = 0; i < 200_000; i++) {
            long dayTime = r.nextLong() >> 20;
            int delay = r.nextInt(WakeTimes.ID_SPREAD);
            int extra = r.nextInt(WakeTimes.MAX_EXTRA + 1);
            assertEquals(WakeTimes.isNight(dayTime, delay, extra),
                    WakeTimes.isNight(dayTime, delay, WakeTimes.extraDecides(dayTime, delay) ? extra : 0));
        }
    }

    /**
     * The two checks a civilian's day hangs on, copied from {@code VillagerBrain}: {@code isWorkHours}
     * (not night on its own clock, and the evening timetable says DAY) and {@code civilianBedtime}
     * (the timetable says NIGHT, or it says DAY while the own clock still says night). The timetable
     * says DAY for everybody from 23,201, long before a late riser is up: there must be no time of day
     * at which both say yes, and none in the morning at which neither does.
     */
    @Test
    void workHoursAndBedtimeNeverBothSayYesAndTheMorningHasNoGapBetweenThem() {
        UUID[] ids = villagers(40);
        Kind[] kinds = {Kind.EARLY, Kind.ORDINARY, Kind.LATE, Kind.ON_WATCH};
        for (UUID id : ids) {
            int delay = Math.floorMod(id.hashCode(), WakeTimes.ID_SPREAD);
            EveningSchedule.Night night = EveningSchedule.forVillager(id).night(4);
            for (Kind kind : kinds) {
                for (boolean lateNight : new boolean[] {false, true}) {
                    int extra = WakeTimes.extra(id, 4, kind, lateNight);
                    int up = 23_201 + delay + extra;
                    for (int t = 0; t < DAY; t++) {
                        boolean ownNight = WakeTimes.isNight(t, delay, extra);
                        EveningSchedule.Phase phase = night.phaseAt(t, false);
                        boolean workHours = !ownNight && phase == EveningSchedule.Phase.DAY;
                        boolean bedtime = phase == EveningSchedule.Phase.NIGHT
                                || (phase == EveningSchedule.Phase.DAY && ownNight);
                        if (workHours && bedtime) assertFalse(true, "work and bed at " + t + " " + kind);
                        if (t > 23_200) {
                            // From the world's dawn to its own: in bed. From then to the end of the day: at work.
                            if (bedtime != (t < up)) assertEquals(t < up, bedtime, "bedtime at " + t + " " + kind + " up " + up);
                            if (workHours != (t >= up)) assertEquals(t >= up, workHours, "work at " + t + " " + kind + " up " + up);
                        }
                    }
                }
            }
        }
    }

    @Test
    void aWholeTownGetsUpOverAboutThirtySevenSecondsInOrderWithTheWatchOnTodaysClock() {
        UUID[] ids = villagers(3_000);
        long day = 12;
        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
        double early = 0, plain = 0, late = 0, guest = 0;
        for (UUID id : ids) {
            int delay = Math.floorMod(id.hashCode(), WakeTimes.ID_SPREAD);
            // First tick awake, on the world's clock: one past the last tick of the night.
            int watch = 23_201 + delay + WakeTimes.extra(id, day, WakeTimes.kindOf("GUARD", true), false);
            int farmer = 23_201 + delay + WakeTimes.extra(id, day, WakeTimes.kindOf("FARMER", false), false);
            int smith = 23_201 + delay + WakeTimes.extra(id, day, WakeTimes.kindOf("BLACKSMITH", false), false);
            int child = 23_201 + delay + WakeTimes.extra(id, day, WakeTimes.kindOf("CHILD", false), false);
            int farmerAfterTavern = 23_201 + delay + WakeTimes.extra(id, day, WakeTimes.kindOf("FARMER", false), true);
            // The watch: exactly the old clock, 23,201 to 23,300.
            assertEquals(23_201 + delay, watch);
            for (int up : new int[] {farmer, smith, child, farmerAfterTavern}) {
                assertTrue(up >= watch, "nobody is up before the old clock had them up");
                assertTrue(up <= 23_950, "up at " + up);
                assertFalse(WakeTimes.isNight(up, delay, up - 23_201 - delay));
                assertTrue(WakeTimes.isNight(up - 1, delay, up - 23_201 - delay));
                first = Math.min(first, up);
                last = Math.max(last, up);
            }
            early += farmer;
            plain += smith;
            late += child;
            guest += farmerAfterTavern;
        }
        // The earliest anybody can be up is 23,201, the latest 23,950: 749 ticks, 37 seconds, where it was 5.
        assertTrue(first >= 23_201 && first <= 23_211, "the first riser of this town: " + first);
        assertTrue(last <= 23_950 && last >= 23_940, "the last riser of this town: " + last);
        assertTrue(last - first >= 729 && last - first <= 749, "the town gets up over " + (last - first) + " ticks");
        early /= ids.length;
        plain /= ids.length;
        late /= ids.length;
        guest /= ids.length;
        assertTrue(early + 150 < plain && plain + 150 < late, early + " < " + plain + " < " + late);
        // A farmer after a late night at the tavern gets up with the children, not with the farmers.
        assertTrue(Math.abs(guest - late) < 15, guest + " against " + late);
    }

    /** On its way to bed at 12,500 when a player sleeps the night away: the next day's 0 is morning, dusk that day is not. */
    @Test
    void aNightSleptAwayIsANewDay() {
        long evening = 5 * 24_000L + 12_500;
        assertTrue(WakeTimes.sameDay(evening, evening + 199), "still its evening");
        assertTrue(WakeTimes.sameDay(evening, 5 * 24_000L + 23_999));
        assertFalse(WakeTimes.sameDay(evening, 6 * 24_000L), "woken at 6:00 the next day");
        assertFalse(WakeTimes.sameDay(evening, 1_000), "/time set day goes back to the world's first day");
    }
}
