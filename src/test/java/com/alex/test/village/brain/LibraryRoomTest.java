package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static com.alex.test.animation.VillagerAnimationState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A room full of readers: always something to see, seldom two at once, hardly ever loud. */
class LibraryRoomTest {

    /** What a person in the room sees in many evenings. All in seconds, or shares of the time somebody reads there. */
    record Seen(double movesAMinute, double twoAtOnce, double longestQuiet, double longestQuietDull, double loud, double reactions, double moves, double[] stretches, double smalls) {}

    private static final class Reader {
        final LibraryMoves.Kind kind;
        final BookReader book;
        final int from, end;
        int moves, busyUntil, calmFrom;
        VillagerAnimationState move;

        Reader(LibraryMoves.Kind kind, long seed, int from, int end) {
            this.kind = kind;
            this.book = new BookReader(seed, kind, true);
            this.from = from;
            this.end = end;
        }
    }

    /** {@code evenings} of {@code count} readers who come within a minute and read as long as a visit lets them. */
    static Seen watch(int count, int evenings) {
        long here = 0, two = 0, moves = 0, smalls = 0, loud = 0, reactions = 0;
        double[] stretches = new double[4];
        List<Integer> quiets = new ArrayList<>();
        for (int evening = 0; evening < evenings; evening++) {
            Random random = new Random(evening * 31L + count);
            LibraryRoom room = new LibraryRoom();
            List<Reader> readers = new ArrayList<>();
            int over = 0, lastReaction = -99_999, lastLoud = -99_999, quiet = 0, longest = 0;
            for (int i = 0; i < count; i++) {
                int from = random.nextInt(1_200);
                Reader one = new Reader(LibraryMoves.Kind.values()[random.nextInt(6)], random.nextLong(), from, from + 900 + random.nextInt(700));
                readers.add(one);
                over = Math.max(over, one.end);
                one.book.begin(true);
            }
            for (int t = 0; t < over; t++) {
                int now = t, busy = 0, in = 0;
                for (Reader one : readers) {
                    if (t < one.from || t >= one.end) continue;
                    in++;
                    one.book.paces(new BookReader.Pace() {
                        @Override public boolean mayReact() { return room.mayReact(LibraryCues.loudAt(one.kind.act(), true) > 0, now); }
                        @Override public boolean mayBegin(VillagerAnimationState move, int pages) { return room.mayBegin(move, pages, now, random.nextDouble()); }
                    });
                    VillagerAnimationState began = one.book.tick(one.end - t);
                    if (began != null && LibraryMoves.isCalm(began)) one.calmFrom = t;
                    if (began != null && !LibraryMoves.isCalm(began) && began != LIB_SETTLE) {
                        for (Reader other : readers) assertFalse(other != one && t < other.busyUntil && t < other.end && other.move == began, "two do the same");
                        room.begins(began, one.book.left(), t, random.nextDouble());
                        one.move = began;
                        one.busyUntil = t + one.book.left();
                        one.moves++;
                        moves++;
                        if (began == LIB_LINE || began == LIB_SHIFT || began == LIB_ROUND) smalls++;
                        stretches[Math.min(4, (t - one.calmFrom) / LibraryMoves.PAGE) - 1]++;
                        if (began == one.kind.act()) {
                            boolean heard = LibraryCues.loudAt(began, true) > 0;
                            room.reacted(heard, t);
                            assertTrue(t - lastReaction >= LibraryRoom.REACT_AGAIN && (!heard || t - lastLoud >= LibraryRoom.LOUD_AGAIN));
                            lastReaction = t;
                            reactions++;
                            if (heard) {
                                lastLoud = t;
                                loud++;
                            }
                        }
                    }
                }
                for (Reader one : readers) if (t < one.busyUntil && t < one.end) busy++;
                assertTrue(busy <= 2, "three at once");
                if (in == 0) {
                    quiet = 0;
                    continue;
                }
                here++;
                if (busy == 2) two++;
                quiet = busy == 0 ? quiet + 1 : 0;
                longest = Math.max(longest, quiet);
            }
            for (Reader one : readers) assertTrue(one.book.acts() <= 1, "one reaction a visit");
            quiets.add(longest);
        }
        Collections.sort(quiets);
        double all = 0;
        for (double s : stretches) all += s;
        for (int i = 0; i < 4; i++) stretches[i] /= all;
        return new Seen(moves * 1200.0 / here, (double) two / here, quiets.get(evenings / 2) / 20.0, quiets.get(evenings * 9 / 10) / 20.0,
                (double) loud / evenings, (double) reactions / evenings / count, (double) moves / evenings / count, stretches, (double) smalls / moves);
    }

    @Test
    void thereIsAlwaysSomethingToSeeAndSeldomTwoThings() {
        for (int readers : new int[]{1, 2, 4, 8}) {
            Seen seen = watch(readers, 600);
            System.out.printf("%d readers: %.1f moves a minute, two at once %.0f%%, longest quiet %.0f s (dull evening %.0f s), loud %.1f, reactions a reader %.2f, moves a reader %.1f, stretches 8 s %.0f%% 16 s %.0f%% 24 s %.0f%% longer %.0f%%, small ones %.0f%%%n",
                    readers, seen.movesAMinute, 100 * seen.twoAtOnce, seen.longestQuiet, seen.longestQuietDull, seen.loud, seen.reactions, seen.moves,
                    100 * seen.stretches[0], 100 * seen.stretches[1], 100 * seen.stretches[2], 100 * seen.stretches[3], 100 * seen.smalls);
            assertTrue(seen.movesAMinute >= 2 && seen.movesAMinute <= 6.5, readers + ": " + seen.movesAMinute);
            assertTrue(seen.twoAtOnce <= 0.14, readers + ": " + seen.twoAtOnce);
            assertTrue(seen.longestQuietDull <= 30, readers + ": " + seen.longestQuietDull);
            assertTrue(seen.loud <= 1.5, readers + ": " + seen.loud);
            for (int i = 0; i < 3; i++) assertTrue(seen.stretches[i] >= 0.05, readers + " readers, " + (i + 1) * 8 + " s: " + seen.stretches[i]);
        }
    }

    @Test
    void whileOneIsAtItAnotherJoinsInOnlyNowAndThen() {
        LibraryRoom room = new LibraryRoom();
        room.begins(LIB_THINK, 100, 1_000, 0);
        assertFalse(room.mayBegin(LIB_THINK, 9, 1_050, 0), "never the same");
        assertTrue(room.mayBegin(LIB_EASY, 1, 1_050, 0));
        assertFalse(room.mayBegin(LIB_EASY, 9, 1_050, 0.5));
        room.begins(LIB_EASY, 160, 1_050, 0);
        assertFalse(room.mayBegin(LIB_LOST, 9, 1_060, 0), "never a third");
        assertFalse(room.isQuiet(1_209));
        assertTrue(room.isQuiet(1_210));
        assertFalse(room.mayBegin(LIB_LOST, 9, 1_215, 0), "a moment of quiet first");
        assertTrue(room.mayBegin(LIB_LOST, 9, 1_400, 0.99), "who has read for long");
        assertTrue(room.mayBegin(LIB_LOST, 1, 1_700, 0.99), "nothing has happened for a while");
    }

    @Test
    void booksGetToPeopleSeldomAndLoudOnesHardlyEver() {
        LibraryRoom room = new LibraryRoom();
        assertTrue(room.mayReact(true, 50));
        room.reacted(true, 50);
        assertFalse(room.mayReact(false, 50 + LibraryRoom.REACT_AGAIN - 1));
        assertTrue(room.mayReact(false, 50 + LibraryRoom.REACT_AGAIN));
        assertFalse(room.mayReact(true, 50 + LibraryRoom.LOUD_AGAIN - 1));
        assertTrue(room.mayReact(true, 50 + LibraryRoom.LOUD_AGAIN));
    }

    /** Two over one page are one thing to see: nobody joins them, but they may be hushed, and then that is all. */
    @Test
    void nobodyJoinsTwoOverOnePageButOneMayHushThem() {
        LibraryRoom room = new LibraryRoom();
        room.begins(VillagerAnimationState.LIB_SHOW_L, 100, 1_000, 0);
        assertFalse(room.mayBegin(VillagerAnimationState.LIB_THINK, 9, 1_010, 0));
        assertTrue(room.mayAnswer(1_010));
        room.begins(VillagerAnimationState.LIB_SHH_L, 60, 1_010, 0);
        assertFalse(room.mayAnswer(1_020));
        assertFalse(room.mayBegin(VillagerAnimationState.LIB_THINK, 9, 1_020, 0));
        assertTrue(room.mayAnswer(1_080));      // the hush is over
        assertTrue(room.mayBegin(VillagerAnimationState.LIB_THINK, 9, 2_000, 0));
    }

    /** A hush counts as the second thing of a laugh: no third one. */
    @Test
    void noThirdOneBesideALaughAndItsHush() {
        LibraryRoom room = new LibraryRoom();
        room.begins(VillagerAnimationState.LIB_FUNNY, 100, 1_000, 0);
        assertTrue(room.mayBegin(VillagerAnimationState.LIB_THINK, 1, 1_010, 0));
        room.begins(VillagerAnimationState.LIB_SHH_R, 60, 1_010, 0);
        assertFalse(room.mayBegin(VillagerAnimationState.LIB_THINK, 1, 1_020, 0));
    }
}
