package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * What somebody with an open book does, tick by tick: reads calmly, and between two stretches of that makes one other move.
 * A stretch is some whole {@link LibraryMoves#PAGE}s, so the next move always goes on from the pose the calm clip has there.
 * How many: in the library the room says when a move may begin ({@link Pace}); alone with a book (homework, school, prayer)
 * one or two, as often the one as the other. Each stretch goes on with the half of the clip where the last one stopped, so
 * the page is turned every other time, however long they are. The moves that go with every book come in shuffled rounds (none
 * twice before the others had a turn, never the same one twice running); the book's own move comes once, first or second, or
 * later where the room does not have it yet. Children and clerics read without a {@code kind}: quiet moves only.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class BookReader {

    /** When something else than calm reading may begin; asked only at that moment, at the end of a page. */
    public interface Pace {
        /** The book's own move. If not, another one takes its place and it tries later. */
        boolean mayReact();

        /** This move, after {@code pages} of calm reading. If not, it reads one more. */
        boolean mayBegin(VillagerAnimationState move, int pages);
    }

    private final Random random;
    @Nullable private final LibraryMoves.Kind kind;
    private final boolean seated;
    @Nullable private Pace pace;

    private final List<VillagerAnimationState> bag = new ArrayList<>();
    private final List<Integer> stretches = new ArrayList<>();
    @Nullable private VillagerAnimationState lastGeneral;
    /** The move after this stretch of calm reading. */
    @Nullable private VillagerAnimationState next;
    /** How many moves it has made (answers to others not counted), which of them is the book's own, and how many were. */
    private int moves, actAt = -1, acts;
    /** Pages of this stretch, how many it is to have without a {@link Pace}, and all pages so far. */
    private int pages, stretch, read;
    /** It goes on with the second half of the calm clip. */
    private boolean secondHalf;

    @Nullable private VillagerAnimationState move;
    private int blend, inMove, lasts;
    private boolean settles, easyFirst;

    public BookReader(long seed, @Nullable LibraryMoves.Kind kind, boolean seated) {
        this.random = new Random(seed);
        this.kind = kind;
        this.seated = seated;
        this.secondHalf = random.nextBoolean();
    }

    /** From now on {@code pace} says when a move may begin. */
    public void paces(Pace pace) { this.pace = pace; }

    /** Whether a chair {@code walk} ticks away leaves time for 0.5 intelligence, {@code left} ticks before the end of the visit. */
    public static boolean hasTimeFor(int left, int walk, boolean high) {
        return left - walk - LibraryMoves.finishTicks(walk, true, high)
                >= LibraryMoves.BLEND + LibraryMoves.ticks(LIB_SETTLE, true) + 25 * ReadingLedger.TICKS_PER_AWARD;
    }

    /** Its first move that goes with every book is the look round the room, comfortable, instead of any of them. */
    public void beginsAtEase() { easyFirst = true; }

    /** Begins with the shut book, or straight in the open one. */
    public void begin(boolean settles) {
        this.settles = settles;
        move = null;
    }

    /** One tick; {@code left} are the ticks there still are for reading. The move that begins now, or null while one goes on. */
    @Nullable
    public VillagerAnimationState tick(int left) {
        if (move != null && ++inMove < lasts) return null;
        if (settles) {
            settles = false;
            return start(LIB_SETTLE);
        }
        if (!LibraryMoves.isCalm(move)) {
            start(secondHalf ? LIB_CALM_LATE : LIB_CALM);
            if (next == null) next = draw();
            pages = 0;
            stretch = pace == null ? stretch() : 0;
            lasts = blend + LibraryMoves.PAGE;
            return move;
        }
        pages++;
        read++;
        secondHalf = !secondHalf;
        if (kind != null && next == kind.act() && pace != null && !pace.mayReact()) {
            next = general();
            actAt = moves + 1;
        }
        // Too late for the move, or not now: it reads on.
        if (left < LibraryMoves.JOIN + LibraryMoves.ticks(next, seated)
                || !(pace == null ? pages >= stretch : pace.mayBegin(next, pages))) {
            lasts += LibraryMoves.PAGE;
            return null;
        }
        VillagerAnimationState now = next;
        next = null;
        if (kind != null && now == kind.act()) acts++;
        else lastGeneral = now;
        moves++;
        return start(now);
    }

    /** One page or two, as often the one as the other. */
    private int stretch() {
        if (stretches.isEmpty()) {
            stretches.addAll(List.of(1, 1, 2, 2));
            Collections.shuffle(stretches, random);
        }
        return stretches.removeLast();
    }

    /** Something between two villagers, or an answer to one: only while it reads calmly. Then it reads on as before. */
    public void play(VillagerAnimationState other) {
        start(other);
    }

    /** It laughed over a page together with another one: that was the book's own move. */
    public void reacted() {
        acts++;
        if (kind != null && next == kind.act()) next = general();
    }

    /** The other one has left a move that two make together: it reads on with the next tick, unless the move is as good as over. */
    public void leftAlone() {
        if (move != null && left() > LibraryMoves.BLEND) lasts = inMove;
    }

    private VillagerAnimationState start(VillagerAnimationState now) {
        blend = LibraryMoves.blendInto(now, move, seated, blend, inMove);
        move = now;
        inMove = 0;
        lasts = blend + LibraryMoves.ticks(now, seated);
        return now;
    }

    private VillagerAnimationState draw() {
        if (kind != null && acts == 0) {
            if (actAt < 0) actAt = moves + (easyFirst ? 1 : random.nextInt(2));
            if (moves >= actAt) return kind.act();
        }
        return general();
    }

    private VillagerAnimationState general() {
        if (bag.isEmpty()) {
            bag.addAll(kind != null ? LibraryMoves.GENERAL : LibraryMoves.QUIET);
            Collections.shuffle(bag, random);
            if (bag.getLast() == lastGeneral) Collections.swap(bag, bag.size() - 1, random.nextInt(bag.size() - 1));
            if (easyFirst) Collections.swap(bag, bag.size() - 1, bag.indexOf(LIB_EASY));
            easyFirst = false;
        }
        return bag.removeLast();
    }

    /** The move it is in, or null before the first. */
    @Nullable
    public VillagerAnimationState move() { return move; }

    /** Clip ticks into that move; below 0 while it is blended into. */
    public int inClip() { return inMove - blend; }

    /** Reading calmly, with {@code ticks} left over for something else. */
    public boolean canSpare(int ticks, int left) {
        return LibraryMoves.isCalm(move) && inMove >= blend && left >= ticks;
    }

    /** Ticks until the move it is in is over. */
    public int left() { return lasts - inMove; }

    /** How often it has made the book's own move, and how many pages it has read calmly. */
    public int acts() { return acts; }
    public int pagesRead() { return read; }

    @Nullable
    public LibraryMoves.Kind kind() { return kind; }

    public boolean isSeated() { return seated; }
}
