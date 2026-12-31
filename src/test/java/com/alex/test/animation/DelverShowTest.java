package com.alex.test.animation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Delver's moves at his workshop: all versions in turn, never one twice running, sparks and scraping only while the stone is on the wheel. */
class DelverShowTest {

    @Test
    void allVersionsComeByBeforeOneComesAgainAndNeverTwiceRunning() {
        for (DelverShow.Kind kind : DelverShow.Kind.values()) {
            int n = kind.versions;
            for (int own = 0; own < 200; own++) {
                for (int round = -5; round < 60; round++) {
                    Set<Integer> seen = new HashSet<>();
                    for (int i = 0; i < n; i++) seen.add(DelverShow.variant(kind, round * n + i, own));
                    assertEquals(n, seen.size(), kind + " " + own);
                    for (int i = 0; i < n; i++) {
                        assertNotEquals(DelverShow.variant(kind, round * n + i - 1, own), DelverShow.variant(kind, round * n + i, own), kind + " " + own + " round " + round);
                    }
                }
            }
        }
    }

    @Test
    void sparksOnlyWhileTheStoneIsOnTheWheel() {
        for (int v = 0; v < 3; v++) {
            int scrapes = 0, dust = 0;
            for (int t = 0; t < 8; t++) assertEquals(DelverShow.Cue.NONE, DelverShow.grindCue(v, t));      // still taking the stone up
            for (int t = 0; t < 8 + DelverShow.GRIND_TICKS; t++) {
                DelverShow.Cue cue = DelverShow.grindCue(v, t);
                if (cue == DelverShow.Cue.SCRAPE) scrapes++;
                if (cue == DelverShow.Cue.DUST) dust++;
            }
            assertEquals(v == 1 ? 7 : 9, scrapes, "version " + v);
            assertEquals(3, dust, "version " + v);
            assertEquals(DelverShow.Cue.NONE, DelverShow.grindCue(v, 8 + DelverShow.GRIND_TICKS));
        }
        assertEquals(DelverShow.Cue.NONE, DelverShow.grindCue(0, 8 + 35));      // T: he turns it over
        assertEquals(DelverShow.Cue.SPARKS, DelverShow.grindCue(0, 8 + 4));
    }

    @Test
    void theGrindingMovesAreTheThreeStates() {
        assertEquals(VillagerAnimationState.RELIC_GRIND_A, DelverShow.grind(0));
        assertEquals(VillagerAnimationState.RELIC_GRIND_C, DelverShow.grind(2));
        assertTrue(DelverShow.GRIND_DONE_WHOLE < DelverShow.GRIND_SHORT);
    }

    /** Eight clay or one: the moves of a batch fill it from its first tick to its last, each long enough to be seen, none much quicker or slower than made. */
    @Test
    void aBatchOfBricksIsFilledToItsLastTick() {
        for (int clay = 1; clay <= 8; clay++) {
            int ticks = clay * 40, moves = DelverShow.kilnMoves(ticks), last = -1;
            float speed = DelverShow.kilnSpeed(ticks);
            assertTrue(speed > 0.79f && speed < 1.25f, clay + " clay at " + speed);
            assertEquals(0, DelverShow.kilnStart(ticks, 0));
            for (int done = 0; done < ticks; done++) {
                int move = DelverShow.kilnMove(ticks, done);
                assertTrue(move == last || move == last + 1, clay + " clay, tick " + done);
                if (move != last) assertEquals(done, DelverShow.kilnStart(ticks, move));
                last = move;
            }
            assertEquals(moves - 1, last);
            int end = DelverShow.kilnStart(ticks, last) + Math.round((8 + DelverShow.KILN_TICKS) / speed);
            assertEquals(ticks, end, 1, clay + " clay");
        }
        assertEquals(5, DelverShow.kilnMoves(320));
        assertEquals(1, DelverShow.kilnMoves(40));
    }

    /** A move played quicker leaves ticks out: no sound may go missing or come twice. */
    @Test
    void everySoundAtTheFurnaceComesOnce() {
        for (float speed : new float[]{0.8f, 0.93f, 1f, 1.07f, 1.2f}) {
            int clay = 0, knocks = 0, hot = 0, puffs = 0;
            for (int t = 0; t < 100; t++) {
                int from = (int) (t * speed), to = (int) ((t + 1) * speed);
                if (DelverShow.kilnCue(VillagerAnimationState.RELIC_KILN_IN, from, to) == DelverShow.Cue.CLAY) clay++;
                DelverShow.Cue out = DelverShow.kilnCue(VillagerAnimationState.RELIC_KILN_OUT, from, to);
                if (out == DelverShow.Cue.KNOCK) knocks++;
                if (out == DelverShow.Cue.HOT) hot++;
                if (DelverShow.kilnCue(VillagerAnimationState.RELIC_KILN_WAIT_B, from, to) == DelverShow.Cue.PUFF) puffs++;
            }
            assertEquals("2 2 1 1", clay + " " + knocks + " " + hot + " " + puffs, "at " + speed);
        }
    }

    /** A find is picked up once, looked at, and put away before the move is over. */
    @Test
    void aFindIsPickedUpOnceAndPutAwayOnce() {
        for (boolean rare : new boolean[]{false, true}) {
            for (int version = 0; version < (rare ? DelverShow.Kind.FIND_RARE : DelverShow.Kind.FIND).versions; version++) {
                VillagerAnimationState move = DelverShow.find(rare, version);
                assertTrue(move.name().startsWith(rare ? "RELIC_FIND_RARE_" : "RELIC_FIND_SMALL_"), move.name());
                int picks = 0, pockets = 0;
                for (int tick = 0; tick < 8 + VillagerAnimationState.cycleTicks(move); tick++) {
                    DelverShow.Cue cue = DelverShow.findCue(move, tick);
                    if (cue == DelverShow.Cue.PICK) { picks++; assertEquals(0, pockets); }
                    if (cue == DelverShow.Cue.POCKET) pockets++;
                }
                assertEquals(1, picks, move.name());
                assertEquals(1, pockets, move.name());
            }
        }
    }
}
