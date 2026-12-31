package com.alex.test.village.brain;

import com.alex.test.village.brain.DiaryTrouble.Kind;
import com.alex.test.village.brain.DiaryTrouble.Line;
import com.alex.test.village.brain.DiaryTrouble.Look;
import com.alex.test.village.brain.DiaryTrouble.Rest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiaryTroubleTest {

    private static final long DAY = 24_000L, WORK_ENDS = 11_000L, BEDTIME = 14_000L;

    /** Days of one villager, looked at every 40 ticks as in the game; lines as "day:tick KIND reason days", back-dated. */
    private static final class Life {
        DiaryTrouble trouble = new DiaryTrouble();
        final List<String> lines = new ArrayList<>();
        boolean fed = true, content = true, always;
        /** Whether what it lacked for its work is there again. */
        boolean mended = true;

        void look(long now, String reason, Kind kind, boolean working, Rest rest) {
            long tick = now % DAY;
            // Saved and read again at every look: nothing may be lost by it.
            trouble = DiaryTrouble.load(trouble.save());
            for (Line line : trouble.look(new Look(now, now / DAY, reason, kind, of -> working && mended, fed, content,
                    always || tick < WORK_ENDS, rest))) {
                long at = now - line.ago();
                lines.add(at / DAY + ":" + at % DAY + " " + line.kind() + " " + line.reason() + " " + line.days());
            }
        }

        void has(long day, long from, long to, String reason, Kind kind) {
            for (long t = from; t < to; t += 40) look(day * DAY + t, reason, kind, false, Rest.AWAKE);
        }

        void works(long day, long from, long to) {
            for (long t = from; t < to; t += 40) look(day * DAY + t, "NONE", Kind.QUIET, true, Rest.AWAKE);
        }

        void idles(long day, long from, long to) {
            for (long t = from; t < to; t += 40) look(day * DAY + t, "NONE", Kind.QUIET, false, Rest.AWAKE);
        }

        void sleeps(long day, Rest where) {
            for (long t = BEDTIME; t < DAY; t += 40) look(day * DAY + t, "NONE", Kind.QUIET, false, where);
        }
    }

    @Test
    void aShortTroubleIsNoLine() {
        Life life = new Life();
        life.works(5, 0, 2_000);
        life.has(5, 2_000, 2_800, "WORK_UNREACHABLE", Kind.WORK);
        life.works(5, 2_800, WORK_ENDS);
        assertEquals(List.of(), life.lines);
    }

    @Test
    void aLastingTroubleIsWrittenForWhenItBegan() {
        Life life = new Life();
        life.works(5, 0, 2_000);
        life.has(5, 2_000, 6_000, "NEEDS_HOE", Kind.WORK);
        assertEquals(List.of("5:2000 WHY NEEDS_HOE 1"), life.lines);
    }

    @Test
    void aShortBreakDoesNotStartItAgain() {
        Life life = new Life();
        life.has(5, 1_000, 1_600, "WORK_UNREACHABLE", Kind.WORK);
        life.idles(5, 1_600, 1_760);
        life.has(5, 1_760, 2_400, "WORK_UNREACHABLE", Kind.WORK);
        assertEquals(List.of("5:1000 WHY WORK_UNREACHABLE 1"), life.lines);
    }

    @Test
    void onAndOffAllDayIsNotMissed() {
        Life life = new Life();
        for (long t = 0; t < 9_000; t += 1_000) {
            life.has(5, t, t + 600, "WORK_UNREACHABLE", Kind.WORK);
            life.idles(5, t + 600, t + 1_000);
        }
        assertEquals(List.of("5:5000 WHY WORK_UNREACHABLE 1"), life.lines);
    }

    @Test
    void backAtWorkWithWhatItLackedIsTheEndOfIt() {
        Life life = new Life();
        life.has(5, 1_000, 4_000, "NEEDS_HOE", Kind.WORK);
        life.works(5, 4_000, 8_000);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1", "5:4000 SORTED NEEDS_HOE 0"), life.lines);
    }

    @Test
    void otherWorkIsNotTheEndOfIt() {
        Life life = new Life();
        life.has(5, 1_000, 4_000, "NEEDS_HOE", Kind.WORK);
        // No hoe yet, but something is ripe.
        life.mended = false;
        life.works(5, 4_000, 8_000);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1"), life.lines);
        life.mended = true;
        life.works(5, 8_000, 9_000);
        assertEquals("5:8000 SORTED NEEDS_HOE 0", life.lines.get(1));
    }

    @Test
    void overAndBackAndOverAgain() {
        Life life = new Life();
        life.has(5, 1_000, 2_400, "WORK_UNREACHABLE", Kind.WORK);
        life.works(5, 2_400, 5_000);
        life.has(5, 5_000, 7_000, "WORK_UNREACHABLE", Kind.WORK);
        life.works(5, 7_000, 9_000);
        assertEquals(List.of("5:1000 WHY WORK_UNREACHABLE 1", "5:2400 SORTED WORK_UNREACHABLE 0",
                "5:5000 WHY WORK_UNREACHABLE 1", "5:7000 SORTED WORK_UNREACHABLE 0"), life.lines);
    }

    @Test
    void whoWorksByNightCountsItsDayAtBedtime() {
        Life life = new Life();
        life.always = true;
        life.has(5, 1_000, 13_000, "NEEDS_SWORD", Kind.WORK);
        life.has(6, 0, 3_000, "NEEDS_SWORD", Kind.WORK);
        // Over long before its bedtime: no day of it.
        life.works(6, 3_000, 13_000);
        life.has(7, 0, 3_000, "NEEDS_SWORD", Kind.WORK);
        assertEquals(List.of("5:1000 WHY NEEDS_SWORD 1", "6:0 WHY NEEDS_SWORD 2", "6:3000 SORTED NEEDS_SWORD 0",
                "7:0 WHY NEEDS_SWORD 1"), life.lines);
    }

    @Test
    void hoursWithoutItsBodyAreNoHoursOfTrouble() {
        Life life = new Life();
        life.has(5, 1_000, 1_400, "NEEDS_HOE", Kind.WORK);
        // Nobody near for a long while; then it is seen for a moment.
        life.has(5, 9_000, 9_400, "NEEDS_HOE", Kind.WORK);
        assertEquals(List.of(), life.lines);
    }

    @Test
    void aClockThatGoesBackStartsAfresh() {
        Life life = new Life();
        life.has(5, 6_000, 6_800, "NEEDS_HOE", Kind.WORK);
        life.has(5, 2_000, 2_800, "NEEDS_HOE", Kind.WORK);
        assertEquals(List.of(), life.lines);
        life.has(5, 2_800, 3_100, "NEEDS_HOE", Kind.WORK);
        assertEquals(List.of("5:2000 WHY NEEDS_HOE 1"), life.lines);
    }

    @Test
    void notShownIsNotSorted() {
        Life life = new Life();
        life.has(5, 1_000, 4_000, "NEEDS_HOE", Kind.WORK);
        life.idles(5, 4_000, BEDTIME);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1"), life.lines);
    }

    @Test
    void behindAnotherTroubleItIsNotSorted() {
        Life life = new Life();
        life.has(5, 1_000, 4_000, "NEEDS_HOE", Kind.WORK);
        life.has(5, 4_000, 8_000, "NO_FOOD", Kind.FOOD);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1", "5:4000 WHY NO_FOOD 1"), life.lines);
    }

    @Test
    void hungerIsOverOnlyWithFood() {
        Life life = new Life();
        life.fed = false;
        life.has(5, 1_000, 3_000, "NO_FOOD", Kind.FOOD);
        life.works(5, 3_000, 5_000);
        assertEquals(1, life.lines.size());
        life.fed = true;
        life.works(5, 5_000, 7_000);
        assertEquals("5:5000 SORTED NO_FOOD 0", life.lines.get(1));
    }

    @Test
    void daysCountOnlyWhenItWasStillThereAtTheEndOfWork() {
        Life life = new Life();
        life.has(5, 1_000, BEDTIME, "NEEDS_HOE", Kind.WORK);
        life.sleeps(5, Rest.IN_BED);
        life.has(6, 0, BEDTIME, "NEEDS_HOE", Kind.WORK);
        life.sleeps(6, Rest.IN_BED);
        // The third day it works from noon on.
        life.has(7, 0, 5_000, "NEEDS_HOE", Kind.WORK);
        life.works(7, 5_000, WORK_ENDS);
        life.idles(7, WORK_ENDS, BEDTIME);
        life.sleeps(7, Rest.IN_BED);
        life.has(8, 0, 5_000, "NEEDS_HOE", Kind.WORK);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1", "6:0 WHY NEEDS_HOE 2", "7:0 WHY NEEDS_HOE 3",
                "7:5000 SORTED NEEDS_HOE 0", "8:0 WHY NEEDS_HOE 1"), life.lines);
    }

    @Test
    void aDayWithoutItBreaksTheRow() {
        Life life = new Life();
        life.has(5, 1_000, BEDTIME, "NEEDS_HOE", Kind.WORK);
        life.works(6, 0, BEDTIME);
        life.has(7, 0, 5_000, "NEEDS_HOE", Kind.WORK);
        assertEquals("7:0 WHY NEEDS_HOE 1", life.lines.get(life.lines.size() - 1));
    }

    @Test
    void lyingDownOutsideSettlesIt() {
        Life life = new Life();
        for (long day = 5; day < 7; day++) {
            life.works(day, 0, BEDTIME - 400);
            life.has(day, BEDTIME - 400, BEDTIME, "NO_BED", Kind.BED);
            life.sleeps(day, Rest.OUTSIDE);
        }
        assertEquals(List.of("5:13600 WHY NO_BED 1", "6:13600 WHY NO_BED 2"), life.lines);
    }

    @Test
    void noBedHiddenByAnotherTroubleIsToldWhenItLiesDown() {
        Life life = new Life();
        life.has(5, 1_000, BEDTIME, "NEEDS_HOE", Kind.WORK);
        life.sleeps(5, Rest.OUTSIDE);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1", "5:14000 WHY NO_BED 1"), life.lines);
    }

    @Test
    void aBedTheNightAfterEndsTheNightsOutside() {
        Life life = new Life();
        life.works(5, 0, BEDTIME);
        life.sleeps(5, Rest.OUTSIDE);
        life.works(6, 0, BEDTIME);
        life.sleeps(6, Rest.IN_BED);
        life.works(7, 0, BEDTIME);
        life.sleeps(7, Rest.IN_BED);
        life.works(8, 0, BEDTIME);
        life.sleeps(8, Rest.OUTSIDE);
        assertEquals(List.of("5:14000 WHY NO_BED 1", "6:14000 SORTED NO_BED 0", "8:14000 WHY NO_BED 1"), life.lines);
    }

    @Test
    void aSickBedIsNoBedOfItsOwn() {
        Life life = new Life();
        for (long day = 5; day < 8; day++) {
            life.works(day, 0, BEDTIME);
            life.sleeps(day, day == 6 ? Rest.SICK_BED : Rest.OUTSIDE);
        }
        life.works(8, 0, BEDTIME);
        life.sleeps(8, Rest.IN_BED);
        // The night in it counts as one more without a bed; only the bed of its own is worth a word.
        assertEquals(List.of("5:14000 WHY NO_BED 1", "7:14000 WHY NO_BED 3", "8:14000 SORTED NO_BED 0"), life.lines);
        // Whoever has a bed gets no line and no count from it.
        Life other = new Life();
        other.works(5, 0, BEDTIME);
        other.sleeps(5, Rest.SICK_BED);
        other.works(6, 0, BEDTIME);
        other.sleeps(6, Rest.OUTSIDE);
        assertEquals(List.of("6:14000 WHY NO_BED 1"), other.lines);
    }

    @Test
    void aBedAfterAllEndsTheSearch() {
        Life life = new Life();
        life.has(5, BEDTIME - 2_000, BEDTIME, "NO_BED", Kind.BED);
        life.sleeps(5, Rest.IN_BED);
        life.has(6, BEDTIME - 2_000, BEDTIME, "NO_BED", Kind.BED);
        assertEquals(List.of("5:12000 WHY NO_BED 1", "5:14000 SORTED NO_BED 0", "6:12000 WHY NO_BED 1"), life.lines);
    }

    @Test
    void aWaitIsNeverSorted() {
        Life life = new Life();
        life.has(5, 1_000, 4_000, "CROPS_GROWING", Kind.WAIT);
        life.works(5, 4_000, 8_000);
        assertEquals(List.of("5:1000 WHY CROPS_GROWING 1"), life.lines);
    }

    @Test
    void anotherJobForgetsTheOldJobsTrouble() {
        Life life = new Life();
        life.has(5, 1_000, 4_000, "NEEDS_HOE", Kind.WORK);
        life.trouble.newJob();
        life.works(5, 4_000, 8_000);
        assertEquals(List.of("5:1000 WHY NEEDS_HOE 1"), life.lines);
    }

    @Test
    void brokenSavesStartAfresh() {
        assertEquals("", DiaryTrouble.load("nonsense;x").save());
        assertEquals("", DiaryTrouble.load("").save());
        assertTrue(new DiaryTrouble().save().isEmpty());
    }
}
