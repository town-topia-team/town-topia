package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * What somebody with an open book does, tick by tick: reads calmly, and between two stretches of that makes one other move.
 * A stretch is one or two {@link LibraryMoves#PAGE}s, in shuffled order (always one where the time is short), so the next
 * move always goes on from the pose the calm clip has there. The moves that go with every book come in shuffled rounds (none
 * twice before the others had a turn, never the same one twice running); the book's own move comes first or second, again two
 * or three moves later, and so on, so that a visit has it twice; the big laugh once, for the asker says no to a second one
 * soon after ({@link #asks}). Children and clerics read without a {@code kind}: quiet moves only.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it.
 */
public final class BookReader {

    private final Random random;
    @Nullable private final LibraryMoves.Kind kind;
    private final boolean seated;
    /** Whether the book's own move may begin now; asked only at that moment. */
    private BooleanSupplier mayAct = () -> true;

    private final List<VillagerAnimationState> bag = new ArrayList<>();
    private final List<Integer> stretches = new ArrayList<>();
    @Nullable private VillagerAnimationState lastGeneral;
    /** The move after this stretch of calm reading. */
    @Nullable private VillagerAnimationState next;
    /** How many moves it has made (answers to others not counted), which of them is the book's own next, and how many were. */
    private int moves, actAt = -1, acts;

    @Nullable private VillagerAnimationState move;
    private int blend, inMove, lasts;
    private boolean settles, easyFirst;

    public BookReader(long seed, @Nullable LibraryMoves.Kind kind, boolean seated) {
        this.random = new Random(seed);
        this.kind = kind;
        this.seated = seated;
    }

    /** {@code mayAct} says whether the book's own move may begin now. If not, another one takes its place and it tries later. */
    public void asks(BooleanSupplier mayAct) { this.mayAct = mayAct; }

    /** Ticks for so many single pages of calm reading, moves that go with every book, and moves of its own kind. */
    private int need(int pages, int others, int own) {
        if (kind == null) return 0;
        int other = 0;
        for (VillagerAnimationState move : LibraryMoves.GENERAL) other = Math.max(other, LibraryMoves.ticks(move, seated));
        return pages * (LibraryMoves.JOIN + LibraryMoves.PAGE) + others * (LibraryMoves.JOIN + other)
                + own * (LibraryMoves.JOIN + LibraryMoves.ticks(kind.act(), seated));
    }

    /** Ticks with the open book, making itself comfortable included, that a visit needs for all its moves that have to come. */
    public static int enough(LibraryMoves.Kind kind, boolean seated) {
        BookReader reader = new BookReader(0, kind, seated);
        int own = reader.wanted();
        return LibraryMoves.BLEND + LibraryMoves.ticks(LIB_SETTLE, seated) + reader.need(2 * own - 1, own - 1, own);
    }

    /** Whether a chair {@code walk} ticks away leaves time for 0.5 intelligence and all moves that have to come, {@code left} ticks before the end of the visit. */
    public static boolean hasTimeFor(int left, int walk, LibraryMoves.Kind kind, boolean high) {
        return left - walk - LibraryMoves.finishTicks(walk, true, high)
                >= Math.max(LibraryMoves.BLEND + LibraryMoves.ticks(LIB_SETTLE, true) + 25 * ReadingLedger.TICKS_PER_AWARD, enough(kind, true));
    }

    /** How often the book's own move should come in a visit. */
    private int wanted() { return kind == null ? 0 : kind == LibraryMoves.Kind.FUNNY ? 1 : 2; }

    /** Ticks for what still has to come after {@link #next}, or the book's own move would not come as often as it should. */
    private int rest() {
        boolean own = kind != null && next == kind.act();
        int missing = wanted() - acts - (own ? 1 : 0);
        if (missing <= 0) return 0;
        int others = Math.max(0, actAt - moves - 1);
        return missing > 1 ? need(others + 3, others + 1, 2) : need(others + 1, others, 1);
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
        if (move != LIB_CALM) {
            start(LIB_CALM);
            if (next == null) next = draw(left);
            lasts = blend + stretch(left - blend);
            return LIB_CALM;
        }
        if (kind != null && next == kind.act() && !mayAct.getAsBoolean()) {
            next = general();
            actAt = moves + 1;
        }
        // Too late for the move: it reads on.
        if (left < LibraryMoves.JOIN + LibraryMoves.ticks(next, seated)) {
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

    /** One page or two, as often the one as the other; one where two would cost a move that has to come. */
    private int stretch(int left) {
        if (stretches.isEmpty()) {
            stretches.addAll(List.of(1, 1, 2, 2));
            Collections.shuffle(stretches, random);
        }
        int ticks = com.alex.test.compat.J21.removeLast(stretches) * LibraryMoves.PAGE;
        return left - ticks - LibraryMoves.JOIN - LibraryMoves.ticks(next, seated) >= rest() ? ticks : LibraryMoves.PAGE;
    }

    /** Something between two villagers, or an answer to one: only while it reads calmly. Then it reads on as before. */
    public void play(VillagerAnimationState other) {
        start(other);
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

    private VillagerAnimationState draw(int left) {
        if (kind != null) {
            // Room for one move more than has to be: before the first of its own, or before the second.
            boolean roomy = left >= need(2 * wanted(), wanted(), wanted());
            if (actAt < 0) actAt = moves + (!roomy ? 0 : easyFirst ? 1 : random.nextInt(2));
            if (moves >= actAt) {
                actAt = moves + 2 + (acts > 0 || roomy ? random.nextInt(2) : 0);
                return kind.act();
            }
        }
        return general();
    }

    private VillagerAnimationState general() {
        if (bag.isEmpty()) {
            bag.addAll(kind != null ? LibraryMoves.GENERAL : LibraryMoves.QUIET);
            Collections.shuffle(bag, random);
            if (com.alex.test.compat.J21.last(bag) == lastGeneral) Collections.swap(bag, bag.size() - 1, random.nextInt(bag.size() - 1));
            if (easyFirst) Collections.swap(bag, bag.size() - 1, bag.indexOf(LIB_EASY));
            easyFirst = false;
        }
        return com.alex.test.compat.J21.removeLast(bag);
    }

    /** The move it is in, or null before the first. */
    @Nullable
    public VillagerAnimationState move() { return move; }

    /** Clip ticks into that move; below 0 while it is blended into. */
    public int inClip() { return inMove - blend; }

    /** Reading calmly, with {@code ticks} left over for something else without losing a move that has to come. */
    public boolean canSpare(int ticks, int left) {
        if (move != LIB_CALM || inMove < blend || next == null) return false;
        int still = kind == null || acts >= wanted() ? 0
                : 2 * LibraryMoves.JOIN + LibraryMoves.PAGE + LibraryMoves.ticks(next, seated) + rest();
        return left - ticks >= still;
    }

    /** Ticks until the move it is in is over. */
    public int left() { return lasts - inMove; }

    /** How often it has made the book's own move. */
    public int acts() { return acts; }

    @Nullable
    public LibraryMoves.Kind kind() { return kind; }

    public boolean isSeated() { return seated; }
}
