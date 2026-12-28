package com.alex.test.village.brain;

import com.alex.test.village.brain.YawnWalk.Plan;
import com.alex.test.village.brain.YawnWalk.Shown;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The yawn on the walk to bed (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, round 7): when one is due,
 * and how a game shows it over the walk from the one number it is sent.
 */
class YawnWalkTest {

    /** mixamo_walk is 1.0333 s long: this much of its loop goes by in a tick. */
    private static final double STEP = 1.0 / 20.667;

    private static UUID[] villagers(int count) {
        Random r = new Random(1224);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    // -------------------------------------------------------------------------
    // When (server)
    // -------------------------------------------------------------------------

    @Test
    void theNumbersAreThePlans() {
        assertEquals(60, YawnWalk.TICKS);
        assertEquals(BedMoves.YAWN_WALK, YawnWalk.TICKS);
        assertEquals(8, YawnWalk.BLEND);
        assertEquals(40, YawnWalk.FIRST_MIN);
        assertEquals(100, YawnWalk.FIRST_MAX);
        assertEquals(120, YawnWalk.SECOND_MIN);
        assertEquals(200, YawnWalk.SECOND_MAX);
        assertEquals("bed_yawn_walk", YawnWalk.CLIP);
        assertTrue(BedMoves.clipTicks().containsKey(YawnWalk.CLIP), "the clip's length is held against the packed clip");
        // Enough walk left for blend and clip, and no more than the longest a game can take over it.
        assertTrue(YawnWalk.WALK_LEFT >= YawnWalk.BLEND + YawnWalk.TICKS);
        assertTrue(YawnWalk.WALK_LEFT <= YawnWalk.serverTicks());
    }

    @Test
    void theFirstYawnComesAfterFortyToAHundredTicksAndDiffersByVillagerAndDay() {
        Set<Integer> firsts = new HashSet<>();
        for (UUID id : villagers(400)) {
            Plan plan = YawnWalk.plan(id, 12, false);
            assertTrue(plan.first() >= 40 && plan.first() <= 100, "first " + plan.first());
            firsts.add(plan.first());
            assertEquals(plan, YawnWalk.plan(id, 12, false), "the same all day");
        }
        assertTrue(firsts.size() > 40, "spread over the window: " + firsts.size());
        assertTrue(firsts.contains(40) && firsts.contains(100), "both ends are reached");
        int changed = 0;
        for (UUID id : villagers(200)) {
            if (YawnWalk.plan(id, 12, false).first() != YawnWalk.plan(id, 13, false).first()) changed++;
        }
        assertTrue(changed > 150, "another moment the next day for most: " + changed);
    }

    @Test
    void oneInTwoYawnsTwiceAndAWearyOneAlways() {
        int twice = 0;
        UUID[] ids = villagers(1000);
        for (UUID id : ids) {
            Plan plan = YawnWalk.plan(id, 7, false);
            if (plan.twice()) {
                twice++;
                assertTrue(plan.gap() >= 120 && plan.gap() <= 200, "gap " + plan.gap());
            } else {
                assertEquals(0, plan.gap());
            }
            Plan weary = YawnWalk.plan(id, 7, true);
            assertTrue(weary.twice(), "a weary one yawns twice");
            assertTrue(weary.gap() >= 120 && weary.gap() <= 200);
            assertEquals(plan.first(), weary.first(), "being weary does not move the first");
        }
        assertTrue(twice > 430 && twice < 570, "about half: " + twice);
        // Not the same half every day.
        int other = 0;
        for (UUID id : ids) if (YawnWalk.plan(id, 7, false).twice() != YawnWalk.plan(id, 8, false).twice()) other++;
        assertTrue(other > 350, "others the next day: " + other);
    }

    @Test
    void aYawnIsDueByTicksWalkedAndTheSecondCountsFromTheFirstOnesStart() {
        Plan once = new Plan(60, 0);
        assertFalse(YawnWalk.due(once, 0, 59, 0));
        assertTrue(YawnWalk.due(once, 0, 60, 0));
        assertTrue(YawnWalk.due(once, 0, 500, 0), "held back (a door, a ladder): still due afterwards");
        assertFalse(YawnWalk.due(once, 1, 5000, 60), "only one today");

        Plan two = new Plan(60, 150);
        assertFalse(YawnWalk.due(two, 1, 209, 60));
        assertTrue(YawnWalk.due(two, 1, 210, 60));
        // The first began late (at 90, not 60): the second keeps its distance from where it really began.
        assertFalse(YawnWalk.due(two, 1, 210, 90));
        assertTrue(YawnWalk.due(two, 1, 240, 90));
        assertFalse(YawnWalk.due(two, 2, 9999, 90), "never a third");
    }

    @Test
    void noYawnBeginsWithTooLittleWalkLeft() {
        double needed = YawnWalk.WALK_LEFT * YawnWalk.BLOCKS_A_TICK;
        assertTrue(needed > 11 && needed < 15, "about 13 blocks: " + needed);
        assertFalse(YawnWalk.roomLeft(needed - 0.5));
        assertFalse(YawnWalk.roomLeft(0));
        assertTrue(YawnWalk.roomLeft(needed));
        assertTrue(YawnWalk.roomLeft(80));
        assertTrue(YawnWalk.roomLeft(Double.NaN), "length not known: the getting-ready move cuts it if it must");
    }

    @Test
    void theNumberSentIsNeverNoughtAndOnlyAFreshOneCounts() {
        assertEquals(1, YawnWalk.stamp(0));
        assertEquals(123456, YawnWalk.stamp(123456));
        assertNotEquals(0, YawnWalk.stamp(1L << 32), "a clock that has gone round the int");
        assertNotEquals(0, YawnWalk.stamp(Integer.MAX_VALUE + 5L));

        assertFalse(YawnWalk.fresh(0, 1000), "nought says none");
        assertTrue(YawnWalk.fresh(YawnWalk.stamp(1000), 1000));
        assertTrue(YawnWalk.fresh(YawnWalk.stamp(1000), 1000 + YawnWalk.LATE));
        assertTrue(YawnWalk.fresh(YawnWalk.stamp(1000), 1000 - 3), "this game's clock a little behind");
        assertFalse(YawnWalk.fresh(YawnWalk.stamp(1000), 1000 + YawnWalk.LATE + 1), "came into view when it was under way");
        assertFalse(YawnWalk.fresh(YawnWalk.stamp(1000), 5000), "an old one, long over");
        // Over the place where the int clock goes round.
        long edge = Integer.MAX_VALUE;
        assertTrue(YawnWalk.fresh(YawnWalk.stamp(edge), edge + 4));
        assertFalse(YawnWalk.fresh(YawnWalk.stamp(edge), edge + 400));
    }

    // -------------------------------------------------------------------------
    // The walk's loop
    // -------------------------------------------------------------------------

    @Test
    void aPhaseIsCrossedGoingForwardAlsoOverTheLoopsEnd() {
        assertTrue(YawnWalk.crossed(0.10, 0.15, 0.12));
        assertTrue(YawnWalk.crossed(0.10, 0.15, 0.15), "landing right on it");
        assertFalse(YawnWalk.crossed(0.10, 0.15, 0.10), "it was there already");
        assertFalse(YawnWalk.crossed(0.10, 0.15, 0.20));
        assertTrue(YawnWalk.crossed(0.97, 0.02, 0.0), "over the end");
        assertTrue(YawnWalk.crossed(0.97, 0.02, 0.99));
        assertFalse(YawnWalk.crossed(0.97, 0.02, 0.5));
        assertFalse(YawnWalk.crossed(0.3, 0.3, 0.3), "standing still");
        assertFalse(YawnWalk.crossed(0.3, 0.1, 0.2), "a leap: another clip came in between");
        assertFalse(YawnWalk.crossed(Double.NaN, 0.1, 0.05));
        assertFalse(YawnWalk.crossed(0.1, Double.NaN, 0.05));
    }

    @Test
    void theStartIsPlacedSoThatTheEndFallsOnTheHandBackStep() {
        double start = YawnWalk.startPhase(STEP);
        double end = YawnWalk.frac(start + (YawnWalk.BLEND + YawnWalk.TICKS) * STEP);
        assertEquals(YawnWalk.HAND_BACK_PHASE, end, 1e-9);
        assertTrue(YawnWalk.nearHandBack(YawnWalk.HAND_BACK_PHASE));
        assertTrue(YawnWalk.nearHandBack(YawnWalk.HAND_BACK_PHASE + 0.06));
        assertTrue(YawnWalk.nearHandBack(YawnWalk.HAND_BACK_PHASE - 0.03));
        assertFalse(YawnWalk.nearHandBack(0.3));
        assertFalse(YawnWalk.nearHandBack(0.8), "the other way round, where the arm is furthest off");
        assertFalse(YawnWalk.nearHandBack(Double.NaN));
        // The step it lets go on is wider than one tick of walking: no round of the walk can step over it.
        assertTrue(YawnWalk.NEAR_BEFORE + YawnWalk.NEAR_AFTER > STEP * 1.5);
    }

    // -------------------------------------------------------------------------
    // How a game shows it
    // -------------------------------------------------------------------------

    /** Runs one yawn over a walk that began at {@code phase0}; returns {start tick, drop tick, phase at the drop}. */
    private static double[] runWalking(double phase0, double step) {
        Shown shown = new Shown();
        long time = 5000;
        int stamp = YawnWalk.stamp(time);
        double phase = phase0;
        assertTrue(shown.idle(0));
        assertFalse(shown.idle(stamp), "a new number is not idle");
        int startedAt = -1, droppedAt = -1;
        double dropPhase = Double.NaN;
        for (int tick = 0; tick < 200; tick++) {
            shown.tick(stamp, time + tick, phase, true);
            if (startedAt < 0 && shown.plays()) {
                startedAt = tick;
                assertTrue(shown.takeAnew(), "the first frame starts the clip afresh");
                assertFalse(shown.takeAnew(), "once");
            }
            if (shown.takeDrop()) {
                droppedAt = tick;
                dropPhase = phase;
                assertFalse(shown.plays(), "let go: the track is free on that very frame");
                assertFalse(shown.takeDrop(), "once");
                break;
            }
            phase = YawnWalk.frac(phase + step);
        }
        assertTrue(startedAt >= 0, "it began");
        assertTrue(droppedAt >= 0, "it was let go");
        return new double[]{startedAt, droppedAt, dropPhase};
    }

    @Test
    void overTheWalkItWaitsForItsStepPlaysWholeAndLetsGoWhereTheWalksArmsAre() {
        for (int i = 0; i < 40; i++) {
            double[] run = runWalking(i / 40.0, STEP);
            int start = (int) run[0], drop = (int) run[1];
            assertTrue(start >= 1 && start <= YawnWalk.STEP_WAIT, "waits one round of the walk at most: " + start);
            assertTrue(drop - start >= YawnWalk.BLEND + YawnWalk.TICKS, "blend and clip are played whole: " + (drop - start));
            assertTrue(drop - start <= YawnWalk.BLEND + YawnWalk.TICKS + 3,
                    "and it does not hang on its last picture: " + (drop - start) + " from phase " + i / 40.0);
            assertTrue(YawnWalk.nearHandBack(run[2]), "let go on the hand-back step: " + run[2]);
            assertTrue(drop <= YawnWalk.serverTicks() + 3, "inside what the server counts for it: " + drop);
        }
    }

    @Test
    void onARoadTheWalkIsFasterAndItStillEndsOnItsStep() {
        // The plain walk is played at 1 to 1.15 of its pace (NpcEntity.walkControllerSpeed, RoadPace).
        for (double pace : new double[]{1.0, 1.08, 1.15}) {
            for (int i = 0; i < 20; i++) {
                double[] run = runWalking(i / 20.0, STEP * pace);
                assertTrue(YawnWalk.nearHandBack(run[2]), "pace " + pace + ": let go at " + run[2]);
                assertTrue(run[1] - run[0] <= YawnWalk.BLEND + YawnWalk.TICKS + 3, "pace " + pace);
            }
        }
        // Any other pace: it may miss its step, but it never hangs on longer than the wait allows.
        for (double pace : new double[]{0.6, 1.5}) {
            for (int i = 0; i < 10; i++) {
                double[] run = runWalking(i / 10.0, STEP * pace);
                assertTrue(run[0] <= YawnWalk.STEP_WAIT, "pace " + pace);
                assertTrue(run[1] - run[0] <= YawnWalk.BLEND + YawnWalk.TICKS + YawnWalk.STEP_WAIT, "pace " + pace);
            }
        }
    }

    @Test
    void standingItBeginsAtOnceAndEndsTheUsualWay() {
        Shown shown = new Shown();
        int stamp = YawnWalk.stamp(900);
        shown.tick(stamp, 900, Double.NaN, true);
        assertFalse(shown.plays());
        shown.tick(stamp, 901, Double.NaN, true);
        assertTrue(shown.plays(), "no walk to wait for");
        for (int tick = 2; tick < 1 + YawnWalk.BLEND + YawnWalk.TICKS; tick++) {
            shown.tick(stamp, 900 + tick, Double.NaN, true);
            assertTrue(shown.plays(), "tick " + tick);
            assertFalse(shown.takeDrop());
        }
        shown.tick(stamp, 900 + 1 + YawnWalk.BLEND + YawnWalk.TICKS, Double.NaN, true);
        assertFalse(shown.plays(), "over: the track eases out by itself");
        assertFalse(shown.takeDrop(), "no letting go without easing where nothing walks");
        assertTrue(shown.idle(stamp), "and the old number starts nothing again");
    }

    @Test
    void theWalkStopsMidYawnAndItFinishesOverTheStand() {
        Shown shown = new Shown();
        int stamp = YawnWalk.stamp(100);
        double phase = YawnWalk.startPhase(STEP) - STEP * 1.5;
        int tick = 0;
        for (; tick < 30; tick++) {
            shown.tick(stamp, 100 + tick, phase, true);
            phase = YawnWalk.frac(phase + STEP);
        }
        assertTrue(shown.plays());
        // It stops walking: the yawn goes on to its end.
        for (; tick < 60; tick++) {
            shown.tick(stamp, 100 + tick, Double.NaN, true);
            assertTrue(shown.plays(), "tick " + tick);
        }
        for (; tick < 120; tick++) shown.tick(stamp, 100 + tick, Double.NaN, true);
        assertFalse(shown.plays());
        assertFalse(shown.takeDrop());
    }

    @Test
    void aCutAnOldNumberAndAGameWithoutTheClipShowNothing() {
        // Cut short by the server (it broke into a run): the number goes back to nought.
        Shown cut = new Shown();
        int stamp = YawnWalk.stamp(300);
        cut.tick(stamp, 300, Double.NaN, true);
        cut.tick(stamp, 301, Double.NaN, true);
        assertTrue(cut.plays());
        cut.tick(0, 302, Double.NaN, true);
        assertFalse(cut.plays());
        assertFalse(cut.takeDrop());
        assertTrue(cut.idle(0));

        // First seen long after it began (the villager came into view, or the number is last evening's).
        Shown late = new Shown();
        for (int tick = 0; tick < 100; tick++) {
            late.tick(stamp, 300 + YawnWalk.LATE + 1 + tick, 0.5, true);
            assertFalse(late.plays());
        }
        assertTrue(late.idle(stamp));

        // No clip in this game, or the body is lying, seated, in water: nothing, and nothing later either.
        Shown none = new Shown();
        for (int tick = 0; tick < 100; tick++) {
            none.tick(stamp, 300 + tick, 0.5, tick > 3);
            assertFalse(none.plays());
        }

        // Another move takes the body while it plays (it has reached its bed): over for good.
        Shown taken = new Shown();
        taken.tick(stamp, 300, Double.NaN, true);
        taken.tick(stamp, 301, Double.NaN, true);
        assertTrue(taken.plays());
        taken.tick(stamp, 302, Double.NaN, false);
        assertFalse(taken.plays());
        taken.tick(stamp, 303, Double.NaN, true);
        assertFalse(taken.plays(), "it does not come back half way");
    }

    @Test
    void aSecondYawnStartsAfreshAfterTheFirst() {
        Shown shown = new Shown();
        int first = YawnWalk.stamp(1000);
        for (int tick = 0; tick < 100; tick++) shown.tick(first, 1000 + tick, Double.NaN, true);
        assertFalse(shown.plays());
        shown.takeAnew();
        int second = YawnWalk.stamp(1150);
        shown.tick(second, 1150, Double.NaN, true);
        shown.tick(second, 1151, Double.NaN, true);
        assertTrue(shown.plays());
        assertTrue(shown.takeAnew(), "the same clip again: from its first picture");
    }

    @Test
    void letGoButNeverDrawnIsForgotten() {
        Shown shown = new Shown();
        int stamp = YawnWalk.stamp(40);
        double phase = 0.2;
        boolean dropping = false;
        for (int tick = 0; tick < 200; tick++) {
            shown.tick(stamp, 40 + tick, phase, true);
            phase = YawnWalk.frac(phase + STEP);
            // Nobody draws it (off screen), so nobody takes the drop.
            if (!shown.plays() && tick > 60) {
                dropping = true;
                break;
            }
        }
        assertTrue(dropping, "it ends by itself");
        assertFalse(shown.takeDrop());
    }
}
