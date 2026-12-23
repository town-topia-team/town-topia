package com.alex.test.village.villagers.teacher;

import com.alex.test.animation.VillagerAnimationState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * Which of the Teacher's own moves play in one stage of a lesson, and when (docs/features/teacher/
 * 2026-12-21-teacher-animations.plan.md). A stage lasts as long as its moves, so it never ends in the middle of one;
 * on average that is as long as the stages were before (explaining 160 to 300 ticks, reading 200 to 300).
 *
 * <p>A move started on tick t is blended into first: {@link VillagerAnimationState#WORK_BLEND_TICKS} ticks, or
 * {@link #JOIN} when it goes on from the pose the last one ended in ({@link #flows}). The client decides the same way.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class TeachMoves {

    /**
     * One move: the tick of the stage it starts on, and how long it is given, its blend in included. {@code turn}: he
     * turns round before it, over the last {@link #TURN} ticks of the move before; {@code toClass}: then he faces the
     * class, else what they came to see (field trips only).
     */
    public record Piece(VillagerAnimationState clip, int start, int ticks, boolean turn, boolean toClass) {
        public int end() { return start + ticks; }
    }

    /** The moves of one stage, one after the other, and the tick it is over. */
    public record Plan(List<Piece> pieces) {
        public int ticks() { return pieces.get(pieces.size() - 1).end(); }

        /** Whether he begins to turn round on this tick. */
        public boolean turnsAt(int tick) {
            for (Piece piece : pieces) if (piece.turn() && tick == piece.start() - TURN) return true;
            return false;
        }

        /** Whether he faces the class at this tick, or is turning to it; else what they came to see. */
        public boolean toClass(int tick) {
            boolean toClass = pieces.get(0).toClass();
            for (Piece piece : pieces) if (piece.start() - (piece.turn() ? TURN : 0) <= tick) toClass = piece.toClass();
            return toClass;
        }
    }

    private static final int BLEND = WORK_BLEND_TICKS;
    /** The blend between two moves that meet in the same pose. */
    public static final int JOIN = 1;
    /** Ticks a move played once may still have to run, or a loop be off its seam, for the next to go on from its last pose. */
    private static final float SLACK = 2.5f;
    /** Nearly there ({@link #NEAR} ticks): somebody who came into view in the middle of a move, or a lagging server. A
     *  short blend, and the next move finds this one at its end again; with a full one they would never get back in step. */
    private static final int CATCH_UP = 2, NEAR = 10;
    /** Turning round on a field trip, the thing and the stick still in his hands. */
    public static final int TURN = 12;

    /** Ticks into the question: he nods; ticks into waking a child: the second tap on its shoulder. */
    public static final int QUESTION_NOD = BLEND + 40, WAKE_TAP = BLEND + 40;
    /** Ticks into ringing the bell for lunch or home: its stroke, and the class is off. The sound itself, as of every move: {@link TeachCues}. */
    public static final int HOME_BELL_RING = BLEND + 10;

    private TeachMoves() {}

    /** How he acts out the job whose thing ({@link SchoolSubjects#prop}, its registry path) he holds. */
    public static VillagerAnimationState actFor(String thing) {
        if (thing.endsWith("_sword")) return TEACH_ACT_SWORD;
        if (thing.endsWith("_hoe") || thing.endsWith("_axe") || thing.endsWith("_pickaxe") || thing.endsWith("_shovel")) return TEACH_ACT_SWING;
        return switch (thing) {
            case "bow" -> TEACH_ACT_BOW;
            case "bread", "beef", "golden_apple" -> TEACH_ACT_FOOD;
            default -> TEACH_ACT_SMALL;
        };
    }

    /** Whether {@code next} can begin where {@code last} ended, without a blend. */
    public static boolean flows(VillagerAnimationState last, VillagerAnimationState next) {
        return last.isTeacherLesson() && next.isTeacherLesson();
    }

    /**
     * How long {@code next} is blended into on the client, after {@code last} has run for {@code ticks} there, its own
     * blend in of {@code blend} included: hardly when that stands in its last pose, but one cut short has to be left.
     */
    public static int blendInto(VillagerAnimationState next, VillagerAnimationState last, int blend, double ticks) {
        if (!flows(last, next)) return BLEND;
        double in = ticks - blend, length = cycleTicks(last), off = Math.max(0, length - in);
        if (last.isTeacherLoop() && in > length) off = Math.min(in % length, length - in % length);
        return off <= SLACK ? JOIN : off <= NEAR ? CATCH_UP : BLEND;
    }

    /** One move on its own, a loop {@code rounds} times. */
    public static Plan single(VillagerAnimationState clip, int rounds) {
        return new Plan(List.of(new Piece(clip, 0, BLEND + rounds * cycleTicks(clip), false, true)));
    }

    /** Reading aloud, reading quietly or marking while the class works: one round or two. {@code random}: 0 to one less than it is given. */
    public static Plan reading(VillagerAnimationState clip, IntUnaryOperator random) {
        return single(clip, 1 + random.applyAsInt(2));
    }

    /** The ways to explain a thing; a lesson's first one shows it and acts the job out. */
    private static List<List<VillagerAnimationState>> scenes(VillagerAnimationState act) {
        return List.of(
                List.of(TEACH_SHOW, act, TEACH_EXPLAIN),
                List.of(TEACH_EXPLAIN, TEACH_POINT, TEACH_SHOW),
                List.of(TEACH_EXPLAIN, act, TEACH_POINT),
                List.of(TEACH_SHOW, TEACH_EXPLAIN, TEACH_POINT),
                List.of(act, TEACH_EXPLAIN),
                List.of(TEACH_SHOW, TEACH_POINT, act),
                List.of(TEACH_EXPLAIN, TEACH_POINT));
    }

    /** How many ways to explain there are; {@link #explain} takes 0 to one less. */
    public static final int SCENES = 7;

    /** A way to explain that is not {@code last}, the one before (-1 at the start of a lesson: the first). */
    public static int nextScene(int last, IntUnaryOperator random) {
        if (last < 0) return 0;
        int pick = random.applyAsInt(SCENES - 1);
        return pick >= last ? pick + 1 : pick;
    }

    /**
     * He explains the thing whose path is {@code thing} in way number {@code scene}; {@code goesOn}: straight after
     * explaining something in another way.
     */
    public static Plan explain(String thing, int scene, boolean goesOn) {
        return lay(scenes(actFor(thing)).get(scene), goesOn);
    }

    /** A minute on a field trip: shows them the worker, turns to them and explains, and again. */
    public static Plan trip(String thing) {
        VillagerAnimationState act = actFor(thing);
        return lay(List.of(TEACH_TRIP, TEACH_SHOW, TEACH_EXPLAIN, act, TEACH_TRIP, TEACH_EXPLAIN, TEACH_POINT,
                TEACH_TRIP, TEACH_SHOW, TEACH_EXPLAIN, act), false);
    }

    /** One after the other, on a trip with the turns between the worker and the class. */
    private static Plan lay(List<VillagerAnimationState> clips, boolean goesOn) {
        List<Piece> pieces = new ArrayList<>();
        VillagerAnimationState last = null;
        int at = 0;
        for (VillagerAnimationState clip : clips) {
            boolean turn = last != null && (last == TEACH_TRIP) != (clip == TEACH_TRIP);
            if (turn) at += TURN;
            int ticks = ((last != null ? flows(last, clip) : goesOn) ? JOIN : BLEND) + cycleTicks(clip);
            pieces.add(new Piece(clip, at, ticks, turn, clip != TEACH_TRIP));
            at += ticks;
            last = clip;
        }
        return new Plan(List.copyOf(pieces));
    }
}
