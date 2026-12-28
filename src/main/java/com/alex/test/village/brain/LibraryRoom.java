package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;

import java.util.ArrayList;
import java.util.List;

/**
 * The pace of one library, shared by all who read in it. Nearly always there is one small thing to see and the others read:
 * after each move the room is quiet for a moment, then whoever is at the end of a page may be next; now and then a second one
 * joins in. Who has read for long is the likelier one, and a room where nothing has happened for a while takes the first.
 * What a book does to somebody comes seldom, and out loud hardly ever. All in game ticks.
 *
 * <p>No Minecraft types in here: it is unit tested (LibraryRoomTest).
 */
final class LibraryRoom {

    /** Quiet for so long after a move, by a roll; and after this long whoever comes first may, however short it has read. */
    private static final int QUIET_MIN = 40, QUIET_MAX = 120, ASLEEP = 340;
    /** How likely the next one begins after one page, two, three; after four it does. */
    private static final double[] AFTER_PAGES = {0.5, 0.75, 0.9};
    /** How likely somebody begins while another is at it; never a third, never the same move. */
    private static final double JOINS_IN = 0.25;
    /** Between two books' own moves in the room, and between two of those that are heard all over it. */
    static final int REACT_AGAIN = 400, LOUD_AGAIN = 2_400;

    private record Going(VillagerAnimationState move, long until) {}

    private final List<Going> going = new ArrayList<>();
    /** When the last move is or was over; -1: nobody has asked yet. */
    private long quietFrom = -1;
    private int quiet;
    private long nextReaction, nextLoud;

    /** Whether a book's own move may come now, {@code loud}: one that disturbs the others. */
    boolean mayReact(boolean loud, long now) {
        return now >= nextReaction && (!loud || now >= nextLoud);
    }

    /** Nobody does anything but read. */
    boolean isQuiet(long now) {
        going.removeIf(one -> one.until() <= now);
        return going.isEmpty();
    }

    /** Whether somebody may begin {@code move} after {@code pages} of calm reading; {@code roll}: its luck, 0 to 1. */
    boolean mayBegin(VillagerAnimationState move, int pages, long now, double roll) {
        if (quietFrom < 0) quietFrom = now;
        if (!isQuiet(now))
            return going.size() == 1 && !isForTwo(going.get(0).move()) && going.get(0).move() != move && roll < JOINS_IN;
        if (now - quietFrom >= ASLEEP) return true;
        return now - quietFrom >= quiet && (pages > AFTER_PAGES.length || roll < AFTER_PAGES[pages - 1]);
    }

    /** Two make it together, over one page: one thing to see, and nobody joins in. */
    private static boolean isForTwo(VillagerAnimationState move) {
        return move == VillagerAnimationState.LIB_SHOW_L || move == VillagerAnimationState.LIB_SHOW_R;
    }

    /** Whether somebody may answer what goes on (a "shh"): not where a second thing goes on already. */
    boolean mayAnswer(long now) { return isQuiet(now) || going.size() < 2; }

    /** Somebody has begun {@code move}, {@code ticks} long; {@code roll}, 0 to 1: how long it is quiet after it. */
    void begins(VillagerAnimationState move, int ticks, long now, double roll) {
        going.add(new Going(move, now + ticks));
        quietFrom = Math.max(quietFrom, now + ticks);
        quiet = QUIET_MIN + (int) (roll * (QUIET_MAX - QUIET_MIN + 1));
    }

    /** ... and it was what a book did to it. */
    void reacted(boolean loud, long now) {
        nextReaction = now + REACT_AGAIN;
        if (loud) nextLoud = now + LOUD_AGAIN;
    }
}
