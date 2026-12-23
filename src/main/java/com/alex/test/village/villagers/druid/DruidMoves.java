package com.alex.test.village.villagers.druid;

import com.alex.test.animation.VillagerAnimationState;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * Which of the druid's own moves play in one step of a tree, a mine or a Dig Site, and when (docs/features/druid/
 * 2026-12-21-druid-work-animations.plan.md). Only the looks: the step takes exactly as long as it always did, and
 * the moves are laid inside it so that the hit lands on its last tick, when the thing grows. Crops keep the dance.
 *
 * <p>Tick 0 is the start of the step, {@code ticks} the moment it is done. A move started on tick t shows
 * {@link VillagerAnimationState#WORK_BLEND_TICKS} ticks of blending first, so its hit lands on t + blend + hit. The
 * hit's end runs on into the next step ({@link Step#tail}).
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class DruidMoves {
    /**
     * TREE: on its knees for the first half, on its feet for the second. TREE_STANDING: the sapling grows a block
     * higher or lower than it stands, out of reach from its knees, so it stands for both.
     */
    public enum Job { TREE, TREE_STANDING, MINE, DIG_SITE }

    /**
     * @param ticks   how long the step takes
     * @param opening its first step here, or the first after a wait: starts with the opening move
     * @param ends    trees only: the tree stands when this step is done
     * @param tail    ticks the hit of the step before still has to run; 0 for none
     * @param shrug   mines and Dig Sites: a shrug in this one, if there is room
     */
    public record Step(Job job, int ticks, boolean opening, boolean ends, int tail, boolean shrug) {}

    /** One move: its clip, the tick of the step it starts on, and how fast it plays. Only the tree's loops are ever off 1. */
    public record Piece(VillagerAnimationState clip, int start, float speed) {}

    private static final int BLEND = WORK_BLEND_TICKS;

    /** Something else between two stretches of a tree's loop, on average every 10 to 15 s, its own time counted. */
    private static final int SHORTEST_SPELL = 200, LONGEST_SPELL = 300;

    /**
     * How far a tree's loops may be off their own speed so that whole loops fill the time. Every other move starts
     * from the pose a loop begins on, so a loop cut anywhere else would show as a lurch.
     */
    private static final float MAX_STRETCH = 0.12f;

    /** A loop is not started for less than this, its blend in included: the move before it is held instead. */
    private static final int MIN_LOOP_TICKS = BLEND + 12;

    private static final VillagerAnimationState[] KNEELING = {DRUID_TREE_WHISPER, DRUID_TREE_SOIL};
    private static final VillagerAnimationState[] STANDING = {DRUID_TREE_SWAY, DRUID_TREE_BREATHER};

    private DruidMoves() {}

    /** Ticks one play of a move takes, its blend in included. */
    public static int pieceTicks(VillagerAnimationState clip) {
        return BLEND + cycleTicks(clip);
    }

    /** One tree, then some mining, then some of a Dig Site, for {@code /villager preview druid}. */
    public static final List<VillagerAnimationState> SHOW = List.of(DRUID_TREE_KNEEL, DRUID_TREE_COAX, DRUID_TREE_COAX,
            DRUID_TREE_SOIL, DRUID_TREE_COAX, DRUID_TREE_WHISPER, DRUID_TREE_COAX, DRUID_TREE_RISE, DRUID_TREE_DRAW,
            DRUID_TREE_DRAW, DRUID_TREE_SWAY, DRUID_TREE_DRAW, DRUID_TREE_BREATHER, DRUID_TREE_DRAW, DRUID_TREE_BURST,
            DRUID_TREE_PROUD, DRUID_MINE_BRACE, DRUID_MINE_HAUL, DRUID_MINE_SLAM, DRUID_MINE_HAUL, DRUID_MINE_SLAM,
            DRUID_MINE_SHRUG, DRUID_MINE_HAUL, DRUID_MINE_SLAM, DRUID_MINE_BRACE, DRUID_PIT_SCOOP, DRUID_PIT_TAMP,
            DRUID_PIT_SCOOP, DRUID_PIT_TAMP);

    /** Clip ticks into the hauling and scooping loops at which the hit takes over (the maker's {@code HAUL_OUT}). */
    private static final int ROCK_LOOP_OUT = 25;

    /** Ticks a move gets in {@link #SHOW}: played once, the rock loops up to where the hit cuts in at work. */
    public static int showTicks(VillagerAnimationState clip) {
        return clip == DRUID_MINE_HAUL || clip == DRUID_PIT_SCOOP ? BLEND + ROCK_LOOP_OUT : pieceTicks(clip);
    }

    /** Ticks from the start of a hit to the moment it lands. */
    public static int hitTicks(VillagerAnimationState hit) {
        return BLEND + hit.druidHitTick();
    }

    /** Ticks a hit still runs after it has landed. */
    public static int tailTicks(VillagerAnimationState hit) {
        return pieceTicks(hit) - hitTicks(hit);
    }

    /**
     * What is left of a step after something held the druid up in the middle of it (a cleric). It stands idle by then,
     * so the step opens again; a second half is not begun on its knees. At mines and Dig Sites the length stays a whole
     * number of work loops. Never shorter than the moves need, so {@code left} may be made up a little.
     */
    public static Step resumed(Step step, int left) {
        return switch (step.job()) {
            case MINE, DIG_SITE -> {
                int loop = cycleTicks(DRUID_MINE_HAUL);
                yield new Step(step.job(), Math.max(2, com.alex.test.compat.J21.ceilDiv(left, loop)) * loop, true, false, 0, false);
            }
            case TREE, TREE_STANDING -> step.ends()
                    ? new Step(Job.TREE_STANDING, Math.max(left, lastHeaveTicks()), false, true, 0, false)
                    : new Step(step.job(), Math.max(left, pieceTicks(DRUID_TREE_KNEEL) + pieceTicks(DRUID_TREE_COAX)), true, false, 0, false);
        };
    }

    /** The shortest step a tree can come up in: one heave on its feet, and the arms up. */
    public static int lastHeaveTicks() {
        return pieceTicks(DRUID_TREE_DRAW) + hitTicks(DRUID_TREE_BURST);
    }

    /** The moves of one step, in time order, the first on tick 0 (or on the tick the last step's hit is done). */
    public static List<Piece> plan(Step step, RandomGenerator random) {
        return switch (step.job()) {
            case TREE -> planTree(step, random);
            case TREE_STANDING -> planStanding(step.ticks(), step.ends(), random);
            case MINE -> planRock(step, DRUID_MINE_HAUL, DRUID_MINE_SLAM);
            case DIG_SITE -> planRock(step, DRUID_PIT_SCOOP, DRUID_PIT_TAMP);
        };
    }

    /**
     * The rest of a tree's step whose sapling took a stage by itself (vanilla's own growth) while the druid was still
     * coaxing it: the tree now stands at the end of this step, not of the next. Whatever plays is finished first.
     *
     * @param pieces the step's moves as they were planned
     * @param now    the tick the step is on
     */
    public static List<Piece> endNow(List<Piece> pieces, Step step, int now, RandomGenerator random) {
        List<Piece> kept = new ArrayList<>();
        int free = now;
        for (Piece piece : pieces) {
            if (piece.start() > now) break;
            kept.add(piece);
            free = restAfter(piece, now);
        }
        int left = step.ticks() - free;
        // Too late to let it finish: the last heave cuts in, if even that still fits.
        if (left < hitTicks(DRUID_TREE_BURST)) {
            free = Math.max(now + 1, step.ticks() - hitTicks(DRUID_TREE_BURST));
            left = step.ticks() - free;
            if (left < hitTicks(DRUID_TREE_BURST)) return kept;
        }
        Step rest = new Step(step.job(), left, false, true, 0, false);
        for (Piece piece : plan(rest, random)) {
            kept.add(new Piece(piece.clip(), piece.start() + free, piece.speed()));
        }
        return kept;
    }

    /** The first tick from {@code now} on when a running move is done, or a loop is back where it begins. */
    private static int restAfter(Piece piece, int now) {
        int cycle = cycleTicks(piece.clip());
        if (!piece.clip().isDruidLoop()) return Math.max(now + 1, piece.start() + pieceTicks(piece.clip()));
        int loop = 1;
        while (true) {
            int end = piece.start() + Math.round((BLEND + loop * cycle) / piece.speed());
            if (end > now) return end;
            loop++;
        }
    }

    // =========================================================================
    // Trees
    // =========================================================================

    private static List<Piece> planTree(Step step, RandomGenerator random) {
        List<Piece> pieces = new ArrayList<>();
        int at = 0;
        if (!step.ends()) {
            if (step.opening() && step.ticks() >= pieceTicks(DRUID_TREE_KNEEL) + MIN_LOOP_TICKS) {
                pieces.add(new Piece(DRUID_TREE_KNEEL, 0, 1f));
                at = pieceTicks(DRUID_TREE_KNEEL);
            }
            loops(pieces, at, step.ticks(), DRUID_TREE_COAX, KNEELING, random);
            return pieces;
        }
        // A sapling found half grown gets the whole story in one step: down to it, a breath or two, and up.
        int toRise = pieceTicks(DRUID_TREE_RISE);
        int kneelFirst = pieceTicks(DRUID_TREE_KNEEL) + pieceTicks(DRUID_TREE_COAX);
        int burst = hitTicks(DRUID_TREE_BURST);
        int loop = pieceTicks(DRUID_TREE_DRAW);
        if (step.opening() && step.ticks() >= kneelFirst + toRise + loop + burst) {
            pieces.add(new Piece(DRUID_TREE_KNEEL, 0, 1f));
            pieces.add(new Piece(DRUID_TREE_COAX, pieceTicks(DRUID_TREE_KNEEL), 1f));
            at = kneelFirst;
        }
        if (step.ticks() - at >= toRise + burst) {
            pieces.add(new Piece(DRUID_TREE_RISE, at, 1f));
            at += toRise;
        }
        heave(pieces, at, step.ticks(), random);
        return pieces;
    }

    private static List<Piece> planStanding(int ticks, boolean ends, RandomGenerator random) {
        List<Piece> pieces = new ArrayList<>();
        if (ends) heave(pieces, 0, ticks, random);
        else loops(pieces, 0, ticks, DRUID_TREE_DRAW, STANDING, random);
        return pieces;
    }

    /** Pulls the tree up from {@code at} on, and out of the ground on tick {@code ticks}. */
    private static void heave(List<Piece> pieces, int at, int ticks, RandomGenerator random) {
        int burst = Math.max(at, ticks - hitTicks(DRUID_TREE_BURST));
        loops(pieces, at, burst, DRUID_TREE_DRAW, STANDING, random);
        pieces.add(new Piece(DRUID_TREE_BURST, burst, 1f));
    }

    /**
     * Fills {@code from} to {@code to} with whole loops, played a little faster or slower to come out even, and
     * something else every 10 to 15 s, never the same twice running.
     */
    private static void loops(List<Piece> pieces, int from, int to, VillagerAnimationState loop,
                              VillagerAnimationState[] others, RandomGenerator random) {
        int length = to - from;
        if (length < MIN_LOOP_TICKS) return;
        int first = random.nextInt(others.length);
        int breaks = 0;
        int count = 0;
        float speed = 0f;
        for (int k = 0; k <= length / SHORTEST_SPELL; k++) {
            if (k > 0 && length / (k + 1) < SHORTEST_SPELL / 2) break;
            int left = length - breakTicks(k, first, others);
            int n = Math.round((left - (k + 1) * BLEND) / (float) cycleTicks(loop));
            if (n < k + 1) continue;
            float fit = ((k + 1) * BLEND + n * cycleTicks(loop)) / (float) left;
            // Few enough breaks and a loop near its own speed; between two that will do, the one nearer to 12.5 s.
            if (speed == 0f || cost(fit, length, k) < cost(speed, length, breaks)) {
                breaks = k;
                count = n;
                speed = fit;
            }
        }
        if (speed == 0f || Math.abs(speed - 1f) > MAX_STRETCH) {
            // Too short for whole loops (only a step cut short is): one stretch, cut where it is.
            pieces.add(new Piece(loop, from, 1f));
            return;
        }
        int[] share = new int[breaks + 1];
        for (int i = 0; i < count; i++) share[i % share.length]++;
        // Not every spell the same length: a loop moves from one to another now and then.
        for (int i = 0; i + 1 < share.length; i++) {
            if (share[i] > 1 && random.nextInt(3) == 0) {
                share[i]--;
                share[i + 1]++;
            }
        }
        float at = from;
        for (int i = 0; i <= breaks; i++) {
            pieces.add(new Piece(loop, Math.round(at), speed));
            at += (BLEND + share[i] * cycleTicks(loop)) / speed;
            if (i == breaks) break;
            VillagerAnimationState other = others[(first + i) % others.length];
            pieces.add(new Piece(other, Math.round(at), 1f));
            at += pieceTicks(other);
        }
    }

    private static int breakTicks(int breaks, int first, VillagerAnimationState[] others) {
        int ticks = 0;
        for (int i = 0; i < breaks; i++) ticks += pieceTicks(others[(first + i) % others.length]);
        return ticks;
    }

    /** How bad a choice of breaks is: a loop off its speed, and spells far from the middle of 10 to 15 s. */
    private static double cost(float speed, int length, int breaks) {
        double off = Math.abs(speed - 1f);
        double spell = length / (double) (breaks + 1);
        double middle = (SHORTEST_SPELL + LONGEST_SPELL) / 2.0;
        return (off > MAX_STRETCH ? 100.0 : 0.0) + off * 4.0 + Math.abs(spell - middle) / middle;
    }

    // =========================================================================
    // Mines and Dig Sites
    // =========================================================================

    /**
     * The end of the last hit, the opening on a first step, a shrug now and then, the work loop, the hit. The steps
     * are all a whole number of dances (37 ticks) and the work loop is as long, so the hit always starts from the
     * same place in the loop.
     */
    private static List<Piece> planRock(Step step, VillagerAnimationState loop, VillagerAnimationState hit) {
        List<Piece> pieces = new ArrayList<>();
        int end = Math.max(0, step.ticks() - hitTicks(hit));
        int at = com.alex.test.compat.J21.clamp(step.tail(), 0, end);
        if (step.opening()) {
            pieces.add(new Piece(DRUID_MINE_BRACE, 0, 1f));
            at = pieceTicks(DRUID_MINE_BRACE);
        } else if (step.shrug() && end - at >= pieceTicks(DRUID_MINE_SHRUG) - BLEND / 2) {
            pieces.add(new Piece(DRUID_MINE_SHRUG, at, 1f));
            at += pieceTicks(DRUID_MINE_SHRUG);
        }
        if (end - at >= MIN_LOOP_TICKS) pieces.add(new Piece(loop, at, 1f));
        pieces.add(new Piece(hit, end, 1f));
        return pieces;
    }
}
