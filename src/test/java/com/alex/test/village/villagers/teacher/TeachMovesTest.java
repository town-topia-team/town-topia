package com.alex.test.village.villagers.teacher;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.villagers.teacher.TeachMoves.Piece;
import com.alex.test.village.villagers.teacher.TeachMoves.Plan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.alex.test.animation.VillagerAnimationState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeachMovesTest {

    /** The things his lessons are about (SchoolSubjects.prop) and how he acts the job out. */
    private static final Map<String, VillagerAnimationState> THINGS = Map.ofEntries(
            Map.entry("iron_hoe", TEACH_ACT_SWING), Map.entry("iron_axe", TEACH_ACT_SWING), Map.entry("iron_pickaxe", TEACH_ACT_SWING),
            Map.entry("iron_sword", TEACH_ACT_SWORD), Map.entry("bow", TEACH_ACT_BOW), Map.entry("bread", TEACH_ACT_FOOD),
            Map.entry("beef", TEACH_ACT_FOOD), Map.entry("golden_apple", TEACH_ACT_FOOD), Map.entry("iron_ingot", TEACH_ACT_SMALL),
            Map.entry("note_block", TEACH_ACT_SMALL), Map.entry("wheat", TEACH_ACT_SMALL), Map.entry("oak_sapling", TEACH_ACT_SMALL),
            Map.entry("book", TEACH_ACT_SMALL), Map.entry("emerald", TEACH_ACT_SMALL), Map.entry("brick", TEACH_ACT_SMALL));

    @Test
    void everyJobIsActedOut() {
        for (var thing : THINGS.entrySet()) assertEquals(thing.getValue(), TeachMoves.actFor(thing.getKey()), thing.getKey());
    }

    /** Every way to explain, and a field trip: no gap but the turns, no move cut short, about as long as before. */
    @Test
    void theMovesOfAStageFollowEachOther() {
        for (String thing : THINGS.keySet()) {
            double sum = 0;
            for (int scene = 0; scene < TeachMoves.SCENES; scene++) {
                Plan plan = TeachMoves.explain(thing, scene, false);
                follow(plan);
                assertTrue(plan.ticks() >= 160 && plan.ticks() <= 300, thing + " scene " + scene + ": " + plan.ticks());
                assertTrue(plan.pieces().stream().noneMatch(Piece::turn), "he faces the class all the time");
                assertEquals(plan.ticks() - 7, TeachMoves.explain(thing, scene, true).ticks(), "straight on from explaining");
                sum += plan.ticks();
            }
            assertEquals(230, sum / TeachMoves.SCENES, 20, thing);
            Plan trip = TeachMoves.trip(thing);
            follow(trip);
            assertEquals(1200, trip.ticks(), 40, thing);
            assertFalse(trip.toClass(0));
            for (Piece piece : trip.pieces()) {
                assertEquals(piece.clip() != TEACH_TRIP, trip.toClass(piece.start()), piece + "");
                if (piece.turn()) {
                    assertTrue(trip.turnsAt(piece.start() - TeachMoves.TURN));
                    assertEquals(piece.toClass(), trip.toClass(piece.start() - TeachMoves.TURN));
                    assertNotEquals(piece.toClass(), trip.toClass(piece.start() - TeachMoves.TURN - 1));
                }
            }
        }
    }

    private static void follow(Plan plan) {
        int at = 0;
        for (Piece piece : plan.pieces()) {
            assertEquals(at + (piece.turn() ? TeachMoves.TURN : 0), piece.start(), plan + "");
            int blend = piece.ticks() - cycleTicks(piece.clip());
            assertTrue(blend == TeachMoves.JOIN || blend == WORK_BLEND_TICKS, plan + "");
            at = piece.end();
        }
        assertEquals(at, plan.ticks());
        assertEquals(WORK_BLEND_TICKS, com.alex.test.compat.J21.first(plan.pieces()).ticks() - cycleTicks(com.alex.test.compat.J21.first(plan.pieces()).clip()));
    }

    /**
     * The client sees each move come in, up to a tick early or late, and picks its blend by itself: it has to be the one
     * the server left time for, or he would be cut off or stand still for part of a second. A sad teacher gets three
     * ticks in four, and his clips play that much slower.
     */
    @Test
    void theClientBlendsAsTheServerCounts() {
        Random random = new Random(5);
        for (int lesson = 0; lesson < 300; lesson++) {
            String thing = THINGS.keySet().stream().sorted().toList().get(lesson % THINGS.size());
            List<int[]> starts = new ArrayList<>();        // state id, tick, the blend the server counts with
            int at = 0, scene = -1;
            boolean explained = false;
            for (int stage = 0; stage < 12; stage++) {
                int roll = random.nextInt(5);
                Plan plan;
                if (roll < 2) plan = TeachMoves.explain(thing, scene = TeachMoves.nextScene(scene, random::nextInt), explained);
                else if (roll == 2) plan = TeachMoves.reading(random.nextBoolean() ? TEACH_READ_ALOUD : TEACH_READ_QUIET, random::nextInt);
                else if (roll == 3) plan = TeachMoves.single(TEACH_QUESTION, 1);
                else plan = TeachMoves.trip(thing);
                if (roll == 4) starts.add(null);               // he walks there, and back
                for (Piece piece : plan.pieces()) {
                    int blend = piece.ticks() - cycleTicks(piece.clip()) * Math.max(1, Math.round(piece.ticks() / (float) cycleTicks(piece.clip())));
                    starts.add(new int[]{piece.clip().getId(), at + piece.start(), blend});
                }
                at += plan.ticks();
                if (roll == 4) starts.add(null);
                explained = roll < 2;
            }
            double pace = lesson % 3 == 0 ? 0.75 : 1;
            VillagerAnimationState last = null;
            int seen = 0, blend = 0;
            for (int[] start : starts) {
                if (start == null) {
                    last = null;
                    continue;
                }
                VillagerAnimationState clip = byId(start[0]);
                int now = (int) Math.round(start[1] / pace) + random.nextInt(3) - 1;
                blend = last == null ? WORK_BLEND_TICKS : TeachMoves.blendInto(clip, last, blend, (now - seen) * pace);
                assertEquals(start[2], blend, last + " to " + clip + " after " + (now - seen) + " at " + pace);
                last = clip;
                seen = now;
            }
        }
    }

    /** A move cut short (a bell, an alarm) is blended out of, never jumped out of. */
    @Test
    void aMoveCutShortIsBlendedOutOf() {
        assertEquals(WORK_BLEND_TICKS, TeachMoves.blendInto(TEACH_POINT, TEACH_SHOW, 8, 40));
        assertEquals(TeachMoves.JOIN, TeachMoves.blendInto(TEACH_POINT, TEACH_SHOW, 8, 68));
        assertEquals(TeachMoves.JOIN, TeachMoves.blendInto(TEACH_POINT, TEACH_SHOW, 8, 90), "it holds its last pose");
        assertEquals(WORK_BLEND_TICKS, TeachMoves.blendInto(TEACH_READ_ALOUD, TEACH_SHOW, 8, 68), "another pose");
        assertEquals(WORK_BLEND_TICKS, TeachMoves.blendInto(TEACH_POINT, TEACH_EXPLAIN, 1, 60));
        assertEquals(WORK_BLEND_TICKS, TeachMoves.blendInto(TEACH_POINT, TEACH_EXPLAIN, 1, 1), "the seam it begins at is no end");
        assertEquals(TeachMoves.JOIN, TeachMoves.blendInto(TEACH_POINT, TEACH_EXPLAIN, 1, 121));
        assertEquals(WORK_BLEND_TICKS, TeachMoves.blendInto(TEACH_POINT, TEACH_EXPLAIN, 1, 150), "a loop goes on past its seam");
        assertEquals(TeachMoves.JOIN, TeachMoves.blendInto(TEACH_POINT, TEACH_EXPLAIN, 1, 241));
    }

    /** Somebody comes into view in the middle of a move and sees it from its start: from the third move after it he is in step. */
    @Test
    void whoeverComesInLateIsSoonInStep() {
        for (int scene = 0; scene < TeachMoves.SCENES; scene++) for (int into = 0; into < 120; into++) for (int late = 0; late < 2; late++) {
            List<Piece> moves = new ArrayList<>(TeachMoves.trip("iron_axe").pieces().subList(1, 4));
            moves.addAll(moves);
            VillagerAnimationState last = null;
            int blend = WORK_BLEND_TICKS, left = 0, joins = 0;
            for (Piece move : moves) {
                if (last != null) {
                    blend = TeachMoves.blendInto(move.clip(), last, blend, left + late);
                    if (++joins > 2) assertEquals(TeachMoves.JOIN, blend, "join " + joins + " after " + into);
                }
                left = TeachMoves.JOIN + cycleTicks(move.clip()) - (last == null ? into % cycleTicks(move.clip()) : 0);
                last = move.clip();
            }
        }
    }

    @Test
    void aLessonBeginsByShowingAndNeverExplainsTheSameWayTwiceInARow() {
        assertEquals(TEACH_SHOW, com.alex.test.compat.J21.first(TeachMoves.explain("iron_axe", TeachMoves.nextScene(-1, bound -> bound - 1), false).pieces()).clip());
        Random random = new Random(3);
        boolean[] seen = new boolean[TeachMoves.SCENES];
        for (int i = 0, last = 0; i < 500; i++) {
            int next = TeachMoves.nextScene(last, random::nextInt);
            assertNotEquals(last, next);
            seen[next] = true;
            last = next;
        }
        for (boolean s : seen) assertTrue(s);
    }

    /** What happens on a certain tick happens while the move is on: the home bell, the nod, the tap on the shoulder. */
    @Test
    void theStrokesTheNodAndTheTapAreInsideTheirMoves() {
        assertTrue(TeachMoves.HOME_BELL_RING < TeachMoves.single(TEACH_BELL_HOME, 1).ticks());
        assertTrue(TeachMoves.QUESTION_NOD < TeachMoves.single(TEACH_QUESTION, 1).ticks());
        for (VillagerAnimationState wake : List.of(TEACH_WAKE, TEACH_WAKE_STAND))
            assertTrue(TeachMoves.WAKE_TAP < TeachMoves.single(wake, 1).ticks());
    }

    @Test
    void theStatesAreHisAndKnowWhatTheyAre() {
        int id = 340;
        for (VillagerAnimationState state : values()) {
            boolean his = state.name().startsWith("TEACH_");
            assertEquals(his, state.isTeacherWork(), state + "");
            assertEquals(his && state != TEACH_WATCH, "teacher".equals(state.propJob()), state + "");
            assertTrue(his || state.getId() < 340 || state.getId() > 369, state + " has one of the Teacher's numbers");
            if (!his) {
                assertFalse(state.isTeacherLoop() || state.isTeacherLesson() || state.showsLessonThing(), state + "");
                continue;
            }
            assertEquals(id++, state.getId(), state + "");
            assertEquals(state, byId(state.getId()));
            assertTrue(cycleTicks(state) > 0, state + "");
            assertEquals(Float.POSITIVE_INFINITY, getDuration(state), state + "");
        }
        assertEquals(361, id);
    }
}
