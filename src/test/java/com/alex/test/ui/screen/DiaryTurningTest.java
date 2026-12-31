package com.alex.test.ui.screen;

import com.alex.test.network.RequestGate;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Turning the diary's pages: quick clicks, late answers, a slow server, a new day while the book is open. */
class DiaryTurningTest {

    private static final long NOTHING = DiaryTurning.NOTHING, NEWEST = DiaryTurning.NEWEST;

    /** A book of days 3 to 20, open at today. */
    private static DiaryTurning open(boolean cover) {
        DiaryTurning book = new DiaryTurning();
        assertEquals(NEWEST, book.toAsk(0));
        assertEquals(NOTHING, book.toAsk(1));
        book.hasCover(cover);
        assertFalse(book.answered(20, 20, 3, 10));
        assertEquals(20, book.wanted());
        return book;
    }

    @Test
    void nothingTurnsBeforeTheFirstPageIsThere() {
        DiaryTurning book = new DiaryTurning();
        assertFalse(book.turn(-1) || book.open(5) || book.cover(true) || book.canGoBack() || book.canGoOn());
    }

    @Test
    void quickClicksAddUp() {
        DiaryTurning book = open(true);
        for (int i = 0; i < 10; i++) assertTrue(book.turn(-1));
        assertEquals(10, book.wanted());
        assertEquals(10, book.toAsk(20));
        // The answer to an earlier click changes nothing about where the player is, and is kept.
        book.answered(19, 20, 3, 30);
        assertEquals(10, book.wanted());
        assertEquals(NOTHING, book.toAsk(40));
        book.answered(10, 20, 3, 50);
        assertEquals(NOTHING, book.toAsk(60));
        book.open(19);
        assertEquals(NOTHING, book.toAsk(70), "a page read before is not asked for again");
    }

    @Test
    void theBookEndsAtItsCoverAndAtToday() {
        DiaryTurning book = open(true);
        assertFalse(book.turn(1));
        assertFalse(book.canGoOn());
        book.open(3);
        assertTrue(book.coverIsNext());
        assertTrue(book.turn(-1));
        assertTrue(book.atCover());
        assertFalse(book.turn(-1));
        assertEquals(NOTHING, book.toAsk(20), "the cover needs no page");
        assertTrue(book.turn(1));
        assertEquals(3, book.wanted());
        // A villager's cover that has not come: the first page is the end.
        DiaryTurning bare = open(false);
        bare.open(3);
        assertFalse(bare.canGoBack() || bare.turn(-1) || bare.cover(true));
        assertEquals(3, bare.wanted());
    }

    @Test
    void fromTheCoverBackToTheDayThatWasOpen() {
        DiaryTurning book = open(true);
        book.open(12);
        assertTrue(book.cover(true));
        assertTrue(book.cover(false));
        assertEquals(12, book.wanted());
        // Days outside the book: the nearest there is.
        book.open(0);
        assertEquals(3, book.wanted());
        book.open(99);
        assertEquals(20, book.wanted());
    }

    @Test
    void todayIsAskedForAgainButNoOtherDay() {
        DiaryTurning book = open(true);
        assertEquals(NOTHING, book.toAsk(10 + DiaryTurning.RENEW - 1));
        assertEquals(20, book.toAsk(10 + DiaryTurning.RENEW));
        assertEquals(NOTHING, book.toAsk(20 + DiaryTurning.RENEW));
        book.answered(20, 20, 3, 5_100);
        book.open(12);
        assertEquals(12, book.toAsk(5_200));
        book.answered(12, 20, 3, 5_300);
        assertEquals(NOTHING, book.toAsk(60_000));
        book.cover(true);
        assertEquals(NOTHING, book.toAsk(70_000));
    }

    @Test
    void aClickOnTodayReadsItAnewButNotWithoutEnd() {
        DiaryTurning book = open(true);
        book.freshen(2_000);
        assertEquals(20, book.toAsk(2_000));
        book.answered(20, 20, 3, 2_050);
        book.freshen(2_100);
        assertEquals(NOTHING, book.toAsk(2_100));
    }

    @Test
    void aPageThatNeverComesIsAskedForOnceMore() {
        DiaryTurning book = open(true);
        book.open(7);
        assertEquals(7, book.toAsk(100));
        assertEquals(NOTHING, book.toAsk(100 + DiaryTurning.AGAIN - 1));
        assertEquals(7, book.toAsk(100 + DiaryTurning.AGAIN));
    }

    @Test
    void theVillagerBeginsANewPageWhileItIsRead() {
        DiaryTurning book = open(true);
        assertEquals(20, book.toAsk(5_010));
        // The answer is the finished page of day 20, and says that today is 21.
        assertTrue(book.answered(20, 21, 3, 5_050));
        assertEquals(21, book.wanted());
        assertEquals(21, book.toAsk(5_060));
        // Who read an older day stays there.
        DiaryTurning old = open(true);
        old.open(8);
        old.toAsk(20);
        assertTrue(old.answered(8, 21, 3, 30));
        assertEquals(8, old.wanted());
        assertTrue(old.canGoOn());
    }

    @Test
    void theClockIsSetBack() {
        DiaryTurning book = open(true);
        book.open(18);
        book.answered(18, 15, 3, 20);
        assertEquals(15, book.wanted());
        assertEquals(15, book.toAsk(30));
    }

    /** The real gate of the server, a road of {@code road} ms each way, reading of {@code reading} ms a page. */
    private static long playAgainst(long road, long reading, int clicks, long everyMs, List<Long> asked) {
        DiaryTurning book = new DiaryTurning();
        RequestGate<String, Long> gate = new RequestGate<>(5, 200);
        Map<Long, List<Runnable>> later = new HashMap<>();
        boolean[] there = new boolean[21];
        for (long ms = 0; ms < 60_000; ms++) {
            long now = ms;
            List<Runnable> due = later.remove(now);
            if (due != null) due.forEach(Runnable::run);
            java.util.function.Consumer<Long> read = day -> {
                long turn = gate.turn("player"), page = day < 0 ? 20 : day;
                later.computeIfAbsent(now + reading, t -> new ArrayList<>()).add(() -> {
                    gate.done("player", turn);
                    later.computeIfAbsent(now + reading + road, t -> new ArrayList<>()).add(() -> {
                        book.hasCover(true);
                        book.answered(page, 20, 3, now + reading + road);
                        there[(int) page] = true;
                    });
                });
            };
            if (now % 50 == 0) gate.due(now / 50).forEach(entry -> read.accept(entry.getValue()));
            long wish = book.toAsk(now);
            if (wish != NOTHING) {
                asked.add(wish);
                later.computeIfAbsent(now + road, t -> new ArrayList<>()).add(() -> {
                    Long start = gate.offer("player", wish, (now + road) / 50);
                    if (start != null) read.accept(start);
                });
            }
            if (now >= 3_000 && now < 3_000 + clicks * everyMs && (now - 3_000) % everyMs == 0) book.turn(-1);
            if (now > 3_000 + clicks * everyMs && there[(int) book.wanted()]) {
                assertEquals(20 - clicks, book.wanted());
                return now - 3_000 - clicks * everyMs;
            }
        }
        throw new AssertionError("the page never came");
    }

    @Test
    void tenQuickClicksOnAFastAndASlowServer() {
        List<Long> asked = new ArrayList<>();
        assertTrue(playAgainst(1, 5, 10, 120, asked) <= 400);
        asked.clear();
        // 300 ms each way, half a second to read a page: the last page is there after two reads at most.
        long waited = playAgainst(300, 500, 10, 120, asked);
        assertTrue(waited <= 2_000, "waited " + waited);
        assertTrue(asked.size() <= 12, "asked " + asked);
    }
}
