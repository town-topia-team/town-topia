package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static com.alex.test.village.raid.toller.TollerCalendar.Answer.*;
import static org.junit.jupiter.api.Assertions.*;

class TollerCalendarTest {

    private static TollerCalendar.Now at(long day, long clock, boolean inside) {
        return new TollerCalendar.Now(day, clock, inside, 10, true, true);
    }

    private static TollerCalendar due(long day) {
        TollerCalendar calendar = new TollerCalendar();
        calendar.load(new long[] {day, -1, 0, 1, 0, 0});
        return calendar;
    }

    @Test
    void sevenTollsThenHeRises() {
        TollerCalendar calendar = due(9);
        assertEquals(NOTHING, calendar.ask(at(9, 5990, true), () -> 0));
        int tolls = 0;
        for (long clock = 6000; clock < 12500; clock += 20) if (calendar.ask(at(9, clock, clock < 6100), () -> 0) == TOLL) assertEquals(++tolls, calendar.tolled());
        assertEquals(7, tolls);
        assertEquals(RISE, calendar.ask(at(9, 12500, false), () -> 0));
        assertEquals(RISE, calendar.ask(at(9, 12520, false), () -> 0), "asked again until he stands");
        calendar.risen();
        assertEquals(NOTHING, calendar.ask(at(9, 12540, true), () -> 0));
        assertEquals(NOTHING, calendar.ask(at(40, 6000, true), () -> 0), "while he is here no second one");
        calendar.decided(9, true, 10, true, 0);
        assertEquals(19, calendar.nextDay());
        assertEquals(2, calendar.step(10));
    }

    @Test
    void calledNowHeRisesAtAnyHourAndItCounts() {
        for (long clock : new long[] {0, 5000, 8000, 23000}) for (long day : new long[] {0, 9, 30}) {
            TollerCalendar calendar = due(40);
            calendar.ask(at(day, clock, true), () -> 0);
            calendar.comesNow(day);
            assertEquals(RISE, calendar.ask(at(day, clock + 20, true), () -> 0), day + " " + clock);
            assertEquals(1, calendar.step(10));
            calendar.risen();
            calendar.decided(day, true, 10, true, 0);
            assertEquals(day + 10, calendar.nextDay());
            assertEquals(2, calendar.step(10));
            assertEquals(NOTHING, calendar.ask(at(day, clock + 40, true), () -> 0), "once only");
        }
    }

    @Test
    void nobodyThereAtNoonIsADayLater() {
        TollerCalendar calendar = due(9);
        assertEquals(NOTHING, calendar.ask(at(9, 6500, false), () -> 0));
        assertEquals(NOTHING, calendar.ask(at(9, 7000, true), () -> 0), "too late for today");
        assertEquals(10, calendar.nextDay());
        assertEquals(TOLL, calendar.ask(at(10, 6000, true), () -> 0));
    }

    @Test
    void aClockThatStandsStillDoesNotKeepHimAway() {
        for (long clock : new long[] {1000, 6500, 9000, 18000}) {
            TollerCalendar calendar = due(9);
            int came = 0;
            long tolled = -1;
            for (long day = 8; day < 14 && came == 0; day++) for (int i = 0; i < 1200 && came == 0; i++) {
                TollerCalendar.Answer how = calendar.ask(at(day, clock, true), () -> 0);
                if (how == TOLL && tolled < 0) tolled = day;
                if (how == RISE) came = (int) day;
            }
            assertTrue(tolled >= 9 && tolled <= 10, clock + ": tolled on " + tolled);
            assertEquals(tolled + 1, came, clock + ": a whole day after the first toll, not in the same moment");
        }
    }

    @Test
    void aRunningClockNeverStands() {
        TollerCalendar calendar = due(9);
        for (long day = 8; day < 20; day++) for (long clock = 0; clock < 24000; clock += 20) {
            TollerCalendar.Answer how = calendar.ask(at(day, clock, clock < 5000), () -> 0);
            assertEquals(NOTHING, how, day + " " + clock);
        }
    }

    @Test
    void aSkippedNightDoesNotSkipHim() {
        TollerCalendar calendar = due(9);
        calendar.ask(at(9, 6000, true), () -> 0);
        assertEquals(RISE, calendar.ask(at(10, 0, true), () -> 0));
    }

    @Test
    void anotherVillageHasHim() {
        TollerCalendar calendar = due(9);
        assertEquals(NOTHING, calendar.ask(new TollerCalendar.Now(9, 6000, true, 10, true, false), () -> 0));
        calendar.ask(new TollerCalendar.Now(9, 7000, true, 10, true, false), () -> 0);
        assertEquals(10, calendar.nextDay());
    }

    @Test
    void peacefulInTheAfternoonCallsItOffForToday() {
        TollerCalendar calendar = due(9);
        calendar.ask(at(9, 6000, true), () -> 0);
        assertEquals(NOTHING, calendar.ask(new TollerCalendar.Now(9, 9000, true, 10, false, true), () -> 0));
        assertFalse(calendar.isTolling());
        assertEquals(10, calendar.nextDay());
    }

    @Test
    void anOmenRaidLeavesStepAndDayAlone() {
        TollerCalendar calendar = due(9);
        calendar.decided(5, true, 10, false, 0);
        assertEquals(9, calendar.nextDay());
        assertEquals(1, calendar.step(10));
        assertEquals(1, calendar.wins());
    }

    /** Many villages, two years each, with a player who comes and goes: never two sooner than ten days, never lost for good, the same after every save. */
    @Test
    void manyVillagesForTwoYears() {
        for (int seed = 0; seed < 300; seed++) {
            Random random = new Random(seed * 7919L);
            TollerCalendar calendar = new TollerCalendar();
            double home = 0.3 + 0.7 * random.nextDouble();
            int grown = 4 + random.nextInt(40), raids = 0;
            long last = -100;
            for (long day = 0; day < 200; day++) {
                boolean inside = random.nextDouble() < home;
                for (long clock = 0; clock < 24000; clock += 250) {
                    if (random.nextInt(40) == 0) {
                        TollerCalendar again = new TollerCalendar();
                        again.load(calendar.save());
                        calendar = again;
                    }
                    if (calendar.ask(new TollerCalendar.Now(day, clock, inside, grown, true, true), random::nextDouble) != RISE) continue;
                    assertTrue(day - last >= 10, "too soon");
                    assertTrue(day >= 8);
                    last = day;
                    raids++;
                    calendar.risen();
                    calendar.decided(day, random.nextBoolean(), grown, true, random.nextDouble());
                }
            }
            if (grown < 6) assertEquals(0, raids);
            else assertTrue(raids >= 6, "only " + raids + " with somebody home " + home);
        }
    }
}
