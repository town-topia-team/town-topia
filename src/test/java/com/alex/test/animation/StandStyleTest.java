package com.alex.test.animation;

import com.alex.test.animation.StandStyle.Moment;
import com.alex.test.animation.StandStyle.Stand;
import com.alex.test.animation.StandStyle.Who;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class StandStyleTest {

    private static Who who(long id) { return new Who(id, false, false, false, false, false, false, false, false, false); }

    @Test
    void everyWayComesOnceARoundAndNeverTwiceRunning() {
        for (long id = 1; id < 60; id++) {
            for (int size = 1; size <= 16; size++) {
                int before = -1;
                for (int round = 0; round < 12; round++) {
                    Set<Integer> seen = new HashSet<>();
                    for (int i = 0; i < size; i++) {
                        int now = StandStyle.turn(id, 7, (long) round * size + i, size);
                        assertTrue(seen.add(now), "twice in one round");
                        if (size > 1) assertNotEquals(before, now, "twice running, size " + size);
                        before = now;
                    }
                }
            }
        }
    }

    @Test
    void handsThatHoldSomethingAreLeftAlone() {
        for (int bits = 0; bits < 512; bits++) {
            Who who = new Who(5, (bits & 3) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0, (bits & 32) != 0, (bits & 256) != 0, (bits & 64) != 0, (bits & 128) != 0);
            for (StandStyle.SeatMoment seat : StandStyle.seatMoments(who, StandStyle.Table.NONE))
                assertFalse(seat == StandStyle.SeatMoment.DRUM || seat == StandStyle.SeatMoment.CRUMBS || seat == StandStyle.SeatMoment.KID_KNEEL, seat + " without a table");
            assertFalse(StandStyle.moments(who).contains(Moment.SHAKE), "shakes itself for nothing");
            assertEquals(who.wet() && !who.sad() && !who.shield(), StandStyle.moments(who).contains(Moment.PALM));
            List<Stand> ways = StandStyle.stands(who);
            assertFalse(ways.isEmpty(), "nothing for " + who);
            assertFalse(StandStyle.sits(who).isEmpty(), "no seat for " + who);
            assertFalse(who.pack() && ways.contains(Stand.BACK), "hands in the pack: " + who);
            Set<Stand> bothHands = EnumSet.of(Stand.HIPS, Stand.BACK, Stand.BELT, Stand.SWING, Stand.SKY, Stand.BREATH, Stand.COLD, Stand.SAD_FACE);
            for (Stand stand : ways) {
                if (who.tool() || who.shield()) assertFalse(bothHands.contains(stand), stand + " for " + who);
                assertEquals(who.sad(), stand.name().startsWith("SAD"), stand + " for " + who);
                if (stand.name().startsWith("KID")) assertTrue(who.child());
                if (stand.name().startsWith("BOW")) assertTrue(who.bow());
                if (stand == Stand.COLD) assertTrue(who.cold());
                if (stand.clip.startsWith("rain")) assertTrue(who.wet());
                if (who.wet() && !who.sad()) assertTrue(stand.rain(), stand + " in the rain");
            }
            if (who.sad()) assertTrue(StandStyle.moments(who).isEmpty());
            if (who.tool()) assertFalse(StandStyle.moments(who).contains(Moment.STRETCH));
        }
    }

    @Test
    void inFromTheRainItShakesItselfOnce() {
        Who dry = who(7), wet = new Who(7, false, false, false, false, false, false, true, false, false);
        StandPlan plan = new StandPlan();
        for (int t = 0; t < 200; t++) { plan.rainsOn(true); plan.stands(t, t, wet, true); assertNotEquals(Moment.SHAKE, plan.moment()); }
        int shakes = 0;
        Moment before = null;
        for (int t = 200; t < 1000; t++) {
            plan.rainsOn(false);
            if (t < 260) plan.moves(); else plan.stands(t, t, dry, true);
            if (plan.moment() == Moment.SHAKE && before != Moment.SHAKE) shakes++;
            before = plan.moment();
        }
        assertEquals(1, shakes);
    }

    @Test
    void onAChairTheMomentsComeInTurnAndEndWithTheSitting() {
        StandPlan plan = new StandPlan();
        Set<StandStyle.SeatMoment> seen = EnumSet.noneOf(StandStyle.SeatMoment.class);
        for (int t = 0; t < 12000; t++) { plan.sits(t, t, who(3), true, StandStyle.Table.HIGH); if (plan.seatMoment() != null) seen.add(plan.seatMoment()); }
        assertEquals(EnumSet.copyOf(StandStyle.seatMoments(who(3), StandStyle.Table.HIGH)), seen);
        while (plan.seatMoment() == null) plan.sits(20000 + seen.size(), 0, who(3), true, StandStyle.Table.HIGH);
        plan.leavesSeat();
        assertNull(plan.seatMoment());
        StandPlan far = new StandPlan();
        for (int t = 0; t < 4000; t++) { far.sits(t, t, who(3), false, StandStyle.Table.HIGH); assertNull(far.seatMoment()); }
    }

    @Test
    void aStandHoldsForHalfAMinuteAndNeighboursDiffer() {
        int same = 0;
        for (long id = 1; id <= 200; id++) {
            int changes = 0;
            Stand before = StandStyle.stand(who(id), 0);
            for (int t = 1; t <= 6000; t++) {
                Stand now = StandStyle.stand(who(id), t);
                if (now != before) changes++;
                before = now;
            }
            assertEquals(10, changes, "one change each 30 s");
            if (StandStyle.stand(who(id), 900) == StandStyle.stand(who(id + 1), 900)) same++;
        }
        assertTrue(same < 30, same + " of 200 pairs stand alike");
    }

    @Test
    void walkingOffEndsEverythingAndMomentsKeepTheirTime() {
        int shown = 0;
        for (long id = 1; id <= 300; id++) {
            StandPlan plan = new StandPlan();
            assertNull(plan.stand(0, 0, who(id)));
            plan.stands(0, 1000, who(id), true);
            assertEquals(Stand.EASY, plan.stand(0, 1000, who(id)));
            for (int t = 1; t <= FIRST_SECONDS; t++) plan.stands(t, 1000 + t, who(id), true);
            assertEquals(StandStyle.stand(who(id), 1000 + FIRST_SECONDS), plan.stand(FIRST_SECONDS, 1000 + FIRST_SECONDS, who(id)));
            if (plan.moment() != null) shown++;
            plan.moves();
            assertNull(plan.moment());
            assertNull(plan.stand(FIRST_SECONDS + 1, 0, who(id)));
        }
        assertTrue(shown > 60 && shown < 140, shown + " of 300 stops with a moment after two seconds");
    }

    private static final int FIRST_SECONDS = 45;

    @Test
    void farAwayThereAreNoMomentsAndLongStandsGetManyDifferentOnes() {
        StandPlan far = new StandPlan(), near = new StandPlan();
        Set<Moment> seen = EnumSet.noneOf(Moment.class);
        Moment last = null, running = null;
        for (int t = 0; t < 8 * 520; t++) {
            far.stands(t, t, who(9), false);
            assertNull(far.moment());
            near.stands(t, t, who(9), true);
            Moment now = near.moment();
            if (now != null && running == null) {
                assertNotEquals(last, now, "the same moment twice running");
                last = now;
                seen.add(now);
            }
            running = now;
        }
        assertTrue(seen.size() >= 6, "only " + seen);
    }

    /** Bent over for breath only after a real run, for one round, and never with something in the hands. */
    @Test
    void catchesItsBreathOnlyAfterARun() {
        StandPlan plan = new StandPlan();
        Who who = who(77);
        plan.stands(0, 1000, who, true);
        assertFalse(plan.stand(50, 1050, who) == Stand.BREATH, "stood about only");
        for (int i = 0; i < StandPlan.RUN_FOR; i++) { plan.runs(); plan.moves(); }
        plan.stands(100, 1100, who, true);
        assertEquals(Stand.BREATH, plan.stand(110, 1110, who));
        assertFalse(plan.stand(100 + StandPlan.WINDED_FOR, 1300, who) == Stand.BREATH, "for good");
        // and never by turns
            assertFalse(StandStyle.stands(who).contains(Stand.BREATH));
    }
}
