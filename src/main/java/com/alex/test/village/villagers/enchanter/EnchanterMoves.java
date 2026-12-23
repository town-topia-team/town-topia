package com.alex.test.village.villagers.enchanter;

import com.alex.test.animation.VillagerAnimationState;

import java.util.random.RandomGenerator;

/**
 * Which of its moves the enchanter makes next, while it reads up or writes a book: the opening ones, then the loop with
 * a one-off dropped in every {@link #MIN_LINES} to {@link #MAX_LINES} lines, and the closing one so that it ends when the
 * time is up. Only what is seen: how long the work takes is decided elsewhere and never changes for a move.
 * No Minecraft in here, so it can be run on its own.
 */
public final class EnchanterMoves {

    /** The poses its clips begin and end in (tools/enchanter/clips/Poses.java); two that meet need next to no blend. */
    private enum Pose { STANDING, AT_SHELF, BOOK_SHUT, WRITING, HANGING }

    /** Blend in, in clip ticks, between two clips that meet; a full one would stand still in their shared pose for 0.4 s. */
    private static final int MEETING_BLEND = 2;
    /** The blend in when the book grabs it while it still looks at you. */
    private static final int GRABBED_BLEND = 3;
    /** This near its last frame (clip ticks) a clip is in its end pose. */
    private static final double NEAR_END = 2.5;

    /** Lines written between two one-offs (2.4 s each): about 7 to 12 s. */
    private static final int MIN_LINES = 3, MAX_LINES = 5;
    /** A one-off starts only with time left after it for the ease back and this many ticks of writing. */
    private static final int AFTER_ONE_OFF = 24;
    /** How much oftener a strong book (IV, V) bucks than it is reached for or turned over. */
    private static final int STRONG_BOOK_STRUGGLES = 3;

    private static final VillagerAnimationState[] ONE_OFFS =
            {VillagerAnimationState.ENCH_REACH, VillagerAnimationState.ENCH_PAGE, VillagerAnimationState.ENCH_STRUGGLE};

    private final VillagerAnimationState[] opening;
    private final VillagerAnimationState loop;
    /** The last move, over exactly when the time is; null for none. */
    private final VillagerAnimationState closing;
    private final boolean oneOffs;
    private final int struggles;

    private VillagerAnimationState now;
    private VillagerAnimationState lastOneOff;
    /** Ticks of the present move shown so far, its blend in counted, and that blend. */
    private int shown;
    private int blend = VillagerAnimationState.WORK_BLEND_TICKS;
    private int opened;
    /** Lines to write before the next one-off. */
    private int lines;

    private EnchanterMoves(VillagerAnimationState[] opening, VillagerAnimationState loop, VillagerAnimationState closing,
                           boolean oneOffs, int struggles) {
        this.opening = opening;
        this.loop = loop;
        this.closing = closing;
        this.oneOffs = oneOffs;
        this.struggles = struggles;
    }

    /** Reading at a shelf: takes a book out, reads, has it and puts the book back. */
    public static EnchanterMoves reading() {
        return new EnchanterMoves(new VillagerAnimationState[]{VillagerAnimationState.ENCH_PULL},
                VillagerAnimationState.ENCH_STUDY, VillagerAnimationState.ENCH_AHA, false, 0);
    }

    /** Reading where no tall shelf is right before it: the book is in its hands from the start. */
    public static EnchanterMoves readingInHand() {
        return new EnchanterMoves(new VillagerAnimationState[0], VillagerAnimationState.ENCH_STUDY, null, false, 0);
    }

    /** Writing at the table; the seal comes after it. A strong book (level IV or V) bucks more often. */
    public static EnchanterMoves writing(int bookLevel) {
        return new EnchanterMoves(new VillagerAnimationState[]{VillagerAnimationState.ENCH_LAY_OUT,
                VillagerAnimationState.ENCH_CRUSH}, VillagerAnimationState.ENCH_WRITE, null, true,
                bookLevel >= 4 ? STRONG_BOOK_STRUGGLES : 1);
    }

    /** The move to show now; null before the first {@link #tick}. */
    public VillagerAnimationState now() {
        return now;
    }

    /**
     * One tick of work on, {@code left} more after it. True when {@link #now} is a new move, to be started from its
     * beginning. All in ticks of work: a sad villager has one in four of them skipped and its clips play that much slower
     * ({@code VillagerBrain}, {@code NpcEntity.workClipSpeed}), so its mood is no business of this class.
     */
    public boolean tick(int left, RandomGenerator random) {
        if (now == null) return start(first(left), random);
        shown++;
        if (closing != null && now != closing) {
            // At its own moment only: begun later, after a pause, it would be cut off with the book in its hand.
            int needs = ticks(closing);
            if (left <= needs && left > needs - 3) return start(closing, random);
        }
        if (now == loop) {
            if (!oneOffs || shown < blend + lines * VillagerAnimationState.ENCH_WRITE_LINE_TICKS || !atLineEnd()) return false;
            VillagerAnimationState next = pickOneOff(random);
            if (left < ticks(next) + VillagerAnimationState.WORK_BLEND_TICKS + AFTER_ONE_OFF) return false;
            lastOneOff = next;
            return start(next, random);
        }
        if (now == closing || shown < blend + VillagerAnimationState.cycleTicks(now)) return false;
        return start(opened < opening.length && fits(opening[opened], left) ? opening[opened++] : loop, random);
    }

    /** Its pose was taken away (a player opened its screen): on with the loop from the start, the opening is not done over. */
    public void interrupted(RandomGenerator random) {
        opened = opening.length;
        start(loop, random);
        blend = VillagerAnimationState.WORK_BLEND_TICKS;
    }

    private VillagerAnimationState first(int left) {
        return opening.length > 0 && fits(opening[0], left) ? opening[opened++] : loop;
    }

    private boolean start(VillagerAnimationState move, RandomGenerator random) {
        blend = blendInto(now, shownClipTicks(), move);
        now = move;
        shown = 0;
        if (move == loop) lines = MIN_LINES + random.nextInt(MAX_LINES - MIN_LINES + 1);
        return true;
    }

    /** Whether {@code move} is over before the closing one has to start. */
    private boolean fits(VillagerAnimationState move, int left) {
        return left >= ticks(move) + (closing == null ? 0 : ticks(closing));
    }

    /** Between two lines, when the writing is back in its first pose. */
    private boolean atLineEnd() {
        return shownClipTicks() % VillagerAnimationState.ENCH_WRITE_LINE_TICKS == 0;
    }

    /**
     * The blend in, in clip ticks, of {@code to} after {@code from}, which has shown {@code clipTicks} of itself: next to
     * none when {@code from} is in the very pose {@code to} begins in, the work clips' full one otherwise. The server times
     * the moves by it and each client plays them by it ({@code NpcEntity}).
     */
    public static int blendInto(VillagerAnimationState from, double clipTicks, VillagerAnimationState to) {
        // Let go of by the book it is dropped, wherever in the swing it hung: any longer and it is lowered, gently.
        if (from != null && endsIn(from) == Pose.HANGING && beginsIn(to) == Pose.HANGING && endsIn(to) != Pose.HANGING) {
            return MEETING_BLEND;
        }
        // Grabbed while it still looks at you: with the full blend it would go calmly back to its writing first.
        if (from == VillagerAnimationState.ENCH_OMEN && to == VillagerAnimationState.ENCH_TAKEN) return GRABBED_BLEND;
        return from != null && from.isEnchanterWork() && to.isEnchanterWork() && endsIn(from) == beginsIn(to)
                && atItsEnd(from, clipTicks) ? MEETING_BLEND : VillagerAnimationState.WORK_BLEND_TICKS;
    }

    /** The blend in of {@code move} in its usual place in the story, for the preview, which shows them in that order. */
    public static int leadIn(VillagerAnimationState move) {
        return beginsIn(move) == Pose.STANDING ? VillagerAnimationState.WORK_BLEND_TICKS : MEETING_BLEND;
    }

    private static boolean atItsEnd(VillagerAnimationState clip, double clipTicks) {
        if (!clip.isEnchanterLoop()) return clipTicks >= VillagerAnimationState.cycleTicks(clip) - NEAR_END;
        int round = clip == VillagerAnimationState.ENCH_WRITE ? VillagerAnimationState.ENCH_WRITE_LINE_TICKS
                : VillagerAnimationState.cycleTicks(clip);
        double into = clipTicks % round;
        return clipTicks >= 0 && (into <= NEAR_END || into >= round - NEAR_END);
    }

    private static Pose beginsIn(VillagerAnimationState clip) {
        return switch (clip) {
            case ENCH_STUDY, ENCH_AHA -> Pose.AT_SHELF;
            case ENCH_CRUSH -> Pose.BOOK_SHUT;
            case ENCH_WRITE, ENCH_REACH, ENCH_PAGE, ENCH_STRUGGLE, ENCH_SEAL, ENCH_OMEN, ENCH_TAKEN -> Pose.WRITING;
            case ENCH_HOLLOW, ENCH_TWITCH, ENCH_DROPPED, ENCH_SLAM -> Pose.HANGING;
            default -> Pose.STANDING;
        };
    }

    private static Pose endsIn(VillagerAnimationState clip) {
        return switch (clip) {
            case ENCH_PULL, ENCH_STUDY -> Pose.AT_SHELF;
            case ENCH_LAY_OUT -> Pose.BOOK_SHUT;
            case ENCH_CRUSH, ENCH_WRITE, ENCH_REACH, ENCH_PAGE, ENCH_STRUGGLE, ENCH_OMEN, ENCH_DROPPED -> Pose.WRITING;
            case ENCH_TAKEN, ENCH_HOLLOW, ENCH_TWITCH -> Pose.HANGING;
            default -> Pose.STANDING;
        };
    }

    /** Never the same twice running; a strong book is wrestled with more often. */
    private VillagerAnimationState pickOneOff(RandomGenerator random) {
        int total = 0;
        for (VillagerAnimationState move : ONE_OFFS) total += weight(move);
        int pick = random.nextInt(total);
        for (VillagerAnimationState move : ONE_OFFS) {
            pick -= weight(move);
            if (pick < 0) return move;
        }
        return ONE_OFFS[0];
    }

    private int weight(VillagerAnimationState move) {
        return move == lastOneOff ? 0 : move == VillagerAnimationState.ENCH_STRUGGLE ? struggles : 1;
    }

    /** Ticks of the present move shown so far, after its blend in; below 0 while it eases in. */
    public int shownClipTicks() {
        return shown - blend;
    }

    /** How many ticks of work {@code move} is on screen, a full blend in counted (it may need less). */
    public static int ticks(VillagerAnimationState move) {
        return VillagerAnimationState.WORK_BLEND_TICKS + VillagerAnimationState.cycleTicks(move);
    }

    /** The speed that makes the once clip {@code move} last {@code ticks} of work. */
    public static float speedFor(VillagerAnimationState move, int ticks) {
        return ticks(move) / (float) Math.max(1, ticks);
    }
}
