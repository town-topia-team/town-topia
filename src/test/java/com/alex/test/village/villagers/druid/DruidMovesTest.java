package com.alex.test.village.villagers.druid;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.villagers.druid.DruidMoves.Job;
import com.alex.test.village.villagers.druid.DruidMoves.Piece;
import com.alex.test.village.villagers.druid.DruidMoves.Step;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static com.alex.test.animation.VillagerAnimationState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DruidMovesTest {
    /** A cleric stops the druid anywhere in a step: what is left opens again and still ends in its hit. */
    @Test
    void aStepHeldUpAnywhereStillEndsInItsHit() {
        Random random = new Random(7);
        for (DruidMoves.Job job : DruidMoves.Job.values()) {
            boolean rock = job == DruidMoves.Job.MINE || job == DruidMoves.Job.DIG_SITE;
            for (boolean ends : rock ? new boolean[]{false} : new boolean[]{false, true}) {
                int whole = rock ? 185 : 900;
                DruidMoves.Step step = new DruidMoves.Step(job, whole, true, ends, 0, false);
                for (int left = 1; left <= whole; left++) {
                    DruidMoves.Step rest = DruidMoves.resumed(step, left);
                    assertTrue(rest.ticks() >= left && rest.ticks() <= Math.max(whole, left), job + " " + left);
                    assertEquals(ends, rest.ends());
                    if (rock) assertTrue(rest.ticks() % 37 == 0 && rest.ticks() >= 74, job + " " + rest.ticks());
                    List<DruidMoves.Piece> moves = DruidMoves.plan(rest, random);
                    assertEquals(0, moves.get(0).start(), job + " " + left + ": idle at first");
                    DruidMoves.Piece last = moves.get(moves.size() - 1);
                    if (rock || ends) assertEquals(rest.ticks(), last.start() + DruidMoves.hitTicks(last.clip()), job + " " + left);
                    for (DruidMoves.Piece piece : moves) {
                        assertTrue(!ends || piece.clip() != VillagerAnimationState.DRUID_TREE_RISE, "on its knees again, " + left);
                    }
                }
            }
        }
    }


    /** Every length a tree's half has: five bands, one sapling and a square of four. */
    private static final int[] TREE_HALVES = {1200, 1100, 1000, 900, 800, 1800, 1650, 1500, 1350, 1200};
    /** Every length a mine or Dig Site step has. */
    private static final int[] ROCK_STEPS = {185, 148, 111, 74};
    private static final int SEEDS = 40;

    private static List<Piece> plan(Step step, long seed) {
        return DruidMoves.plan(step, new Random(seed));
    }

    /** What every plan must keep to. */
    private static List<Piece> checked(Step step, long seed) {
        List<Piece> pieces = plan(step, seed);
        check(pieces, step, step.tail(), step + " seed " + seed + ": " + pieces);
        return pieces;
    }

    private static void check(List<Piece> pieces, Step step, int from, String what) {
        assertFalse(pieces.isEmpty(), what);
        assertEquals(step.opening() ? 0 : from, com.alex.test.compat.J21.first(pieces).start(), what);
        for (int i = 1; i < pieces.size(); i++) {
            assertTrue(pieces.get(i).start() > pieces.get(i - 1).start(), what);
        }
        for (Piece piece : pieces) {
            assertTrue(piece.start() < step.ticks(), what);
            assertTrue(piece.speed() >= 0.88f && piece.speed() <= 1.12f, what);
            assertTrue(piece.speed() == 1f || piece.clip().isDruidLoop(), what);
            assertTrue(piece.clip().isDruidWork(), what);
        }
    }

    private static int lands(Piece hit) {
        return hit.start() + DruidMoves.hitTicks(hit.clip());
    }

    /** A tree's loops are only left where they begin again, and no once-move is cut before it is done. */
    private static void noLurch(List<Piece> pieces, int end, String what) {
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            int next = i + 1 < pieces.size() ? pieces.get(i + 1).start() : end;
            if (piece.clip() == DRUID_TREE_BURST) continue;
            float shown = (next - piece.start()) * piece.speed() - WORK_BLEND_TICKS;
            float cycles = shown / cycleTicks(piece.clip());
            if (piece.clip().isDruidLoop()) {
                assertTrue(Math.round(cycles) >= 1, what);
                assertEquals(Math.round(cycles), cycles, 0.03f, what);
            } else {
                assertEquals(1f, cycles, 0.03f, what);
            }
        }
    }

    @Test
    void theTreeStandsOnTheHit() {
        for (Job job : new Job[] {Job.TREE, Job.TREE_STANDING}) {
            for (int ticks : TREE_HALVES) {
                for (int seed = 0; seed < SEEDS; seed++) {
                    for (boolean opening : new boolean[] {false, true}) {
                        Step step = new Step(job, ticks, opening, true, 0, false);
                        List<Piece> pieces = checked(step, seed);
                        assertEquals(DRUID_TREE_BURST, com.alex.test.compat.J21.last(pieces).clip());
                        assertEquals(ticks, lands(com.alex.test.compat.J21.last(pieces)));
                        noLurch(pieces, ticks, step + " " + seed + " " + pieces);
                    }
                }
            }
        }
    }

    @Test
    void theFirstHalfIsOnItsKneesAndEndsWhereTheLoopBegins() {
        for (int ticks : TREE_HALVES) {
            for (int seed = 0; seed < SEEDS; seed++) {
                Step step = new Step(Job.TREE, ticks, true, false, 0, false);
                List<Piece> pieces = checked(step, seed);
                assertEquals(DRUID_TREE_KNEEL, com.alex.test.compat.J21.first(pieces).clip());
                assertEquals(DRUID_TREE_COAX, com.alex.test.compat.J21.last(pieces).clip());
                noLurch(pieces, ticks, step + " " + seed + " " + pieces);
                for (Piece piece : pieces) assertTrue(piece.clip().getId() <= DRUID_TREE_SOIL.getId(), "" + pieces);
            }
        }
    }

    @Test
    void theSecondHalfGetsUpFirst() {
        List<Piece> pieces = checked(new Step(Job.TREE, 1000, false, true, 0, false), 1);
        assertEquals(DRUID_TREE_RISE, pieces.get(0).clip());
        assertEquals(DRUID_TREE_DRAW, pieces.get(1).clip());
        // Found half grown: down to it first.
        pieces = checked(new Step(Job.TREE, 1000, true, true, 0, false), 1);
        assertEquals(List.of(DRUID_TREE_KNEEL, DRUID_TREE_COAX, DRUID_TREE_RISE, DRUID_TREE_DRAW),
                pieces.stream().map(Piece::clip).limit(4).toList());
    }

    @Test
    void aStandingDruidNeverKneels() {
        for (int seed = 0; seed < SEEDS; seed++) {
            for (boolean ends : new boolean[] {false, true}) {
                Step step = new Step(Job.TREE_STANDING, 1100, true, ends, 0, false);
                for (Piece piece : checked(step, seed)) {
                    assertTrue(piece.clip().getId() >= DRUID_TREE_DRAW.getId(), step + " " + piece);
                }
            }
        }
    }

    @Test
    void somethingElseEveryTenToFifteenSecondsNeverTheSameTwice() {
        for (int ticks : TREE_HALVES) {
            for (boolean ends : new boolean[] {false, true}) {
                for (int seed = 0; seed < SEEDS; seed++) {
                    List<Piece> pieces = checked(new Step(Job.TREE, ticks, !ends, ends, 0, false), seed);
                    VillagerAnimationState last = null;
                    int since = 0;
                    for (Piece piece : pieces) {
                        VillagerAnimationState clip = piece.clip();
                        boolean loop = clip.isDruidLoop();
                        boolean other = clip == DRUID_TREE_WHISPER || clip == DRUID_TREE_SOIL
                                || clip == DRUID_TREE_SWAY || clip == DRUID_TREE_BREATHER;
                        if (other) {
                            assertTrue(clip != last, "" + pieces);
                            last = clip;
                        }
                        if (!loop) {
                            assertTrue(piece.start() - since <= 460, ticks + " " + pieces);
                            since = piece.start();
                        }
                    }
                }
            }
        }
    }

    @Test
    void theRockStandsOnEveryHit() {
        for (Job job : new Job[] {Job.MINE, Job.DIG_SITE}) {
            VillagerAnimationState hit = job == Job.MINE ? DRUID_MINE_SLAM : DRUID_PIT_TAMP;
            VillagerAnimationState loop = job == Job.MINE ? DRUID_MINE_HAUL : DRUID_PIT_SCOOP;
            int tail = DruidMoves.tailTicks(hit) - 1;
            for (int ticks : ROCK_STEPS) {
                List<Piece> first = checked(new Step(job, ticks, true, false, 0, false), 1);
                assertEquals(DRUID_MINE_BRACE, com.alex.test.compat.J21.first(first).clip());
                assertEquals(ticks, lands(com.alex.test.compat.J21.last(first)));
                for (boolean shrug : new boolean[] {false, true}) {
                    List<Piece> pieces = checked(new Step(job, ticks, false, false, tail, shrug), 1);
                    assertEquals(hit, com.alex.test.compat.J21.last(pieces).clip());
                    assertEquals(ticks, lands(com.alex.test.compat.J21.last(pieces)));
                    assertEquals(shrug ? DRUID_MINE_SHRUG : loop, com.alex.test.compat.J21.first(pieces).clip());
                }
            }
        }
    }

    /** The hit always starts from the same place in the work loop, so its first pose can be made for it. */
    @Test
    void theHitStartsFromTheSamePlaceInTheLoop() {
        int tail = DruidMoves.tailTicks(DRUID_MINE_SLAM) - 1;
        for (int ticks : ROCK_STEPS) {
            for (int kind = 0; kind < 3; kind++) {
                Step step = new Step(Job.MINE, ticks, kind == 0, false, kind == 0 ? 0 : tail, kind == 2);
                List<Piece> pieces = checked(step, 1);
                Piece before = pieces.get(pieces.size() - 2);
                if (before.clip() != DRUID_MINE_HAUL) continue;
                int shown = com.alex.test.compat.J21.last(pieces).start() - before.start() - WORK_BLEND_TICKS;
                assertEquals(25, shown % cycleTicks(DRUID_MINE_HAUL), step + " " + pieces);
            }
        }
    }

    @Test
    void aSaplingThatGrewAStageByItselfStillEndsOnTheHit() {
        for (Job job : new Job[] {Job.TREE, Job.TREE_STANDING}) {
            for (int ticks : TREE_HALVES) {
                for (int seed = 0; seed < 5; seed++) {
                    Step step = new Step(job, ticks, true, false, 0, false);
                    List<Piece> before = plan(step, seed);
                    for (int now = 1; now < ticks; now += 7) {
                        List<Piece> pieces = DruidMoves.endNow(before, step, now, new Random(seed));
                        String what = step + " at " + now + ": " + pieces;
                        check(pieces, step, 0, what);
                        for (int i = 0; i < pieces.size(); i++) {
                            if (pieces.get(i).start() <= now) assertEquals(before.get(i), pieces.get(i), what);
                        }
                        if (ticks - now > DruidMoves.hitTicks(DRUID_TREE_BURST)) {
                            assertEquals(DRUID_TREE_BURST, com.alex.test.compat.J21.last(pieces).clip(), what);
                            assertEquals(ticks, lands(com.alex.test.compat.J21.last(pieces)), what);
                        }
                    }
                }
            }
        }
    }

    @Test
    void anyLengthAtAllGivesAPlan() {
        for (Job job : Job.values()) {
            for (int ticks = 1; ticks < 400; ticks++) {
                for (int mask = 0; mask < 8; mask++) {
                    Step step = new Step(job, ticks, (mask & 1) != 0, (mask & 2) != 0, 0, (mask & 4) != 0);
                    List<Piece> pieces = plan(step, ticks);
                    for (int i = 1; i < pieces.size(); i++) {
                        assertTrue(pieces.get(i).start() >= pieces.get(i - 1).start(), step + " " + pieces);
                    }
                }
            }
        }
    }
}
