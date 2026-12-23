package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReadingLedgerTest {

    private static float read(ReadingLedger ledger, long day, int ticks) {
        float total = 0f;
        for (int i = 0; i < ticks; i++) total += ledger.onReadingTicks(day, 1);
        return total;
    }

    @Test
    void readingPaysPointZeroTwoPerThirtyThreeTicks() {
        ReadingLedger ledger = new ReadingLedger();
        assertEquals(0f, read(ledger, 3, 32), 1e-6);
        assertEquals(0.02f, read(ledger, 3, 1), 1e-6);
        assertEquals(0.06f, read(ledger, 3, 99), 1e-6);
    }

    @Test
    void theDailyCapIsPointSix() {
        ReadingLedger ledger = new ReadingLedger();
        assertEquals(0.6f, read(ledger, 3, 5_000), 1e-5);
        assertEquals(0.6f, ledger.awardedToday(), 1e-5);
        assertEquals(0f, read(ledger, 3, 2_000), 1e-6);
        // The next day pays again.
        assertEquals(0.6f, read(ledger, 4, 2_000), 1e-5);
    }

    @Test
    void theShortestVisitStillPaysHalfAPoint() {
        // LibraryMovesTest plays the shortest visit through: 870 reading ticks and more.
        ReadingLedger ledger = new ReadingLedger();
        assertEquals(0.52f, read(ledger, 3, 870), 1e-5);
    }

    @Test
    void nonReadingTimeGrantsNothing() {
        // Walking, a browser's shelf stops, a watcher's look around and failed
        // visits never report reading ticks, so the ledger never sees them.
        ReadingLedger ledger = new ReadingLedger();
        assertEquals(0f, ledger.onReadingTicks(3, 0), 1e-6);
        assertEquals(0, ledger.awards());
    }

    @Test
    void aReloadCannotPayTwice() {
        ReadingLedger ledger = new ReadingLedger();
        read(ledger, 8, 700);                                   // 21 awards paid
        ReadingLedger reloaded = new ReadingLedger();
        reloaded.load(ledger.day(), ledger.awards());
        assertEquals(0.18f, read(reloaded, 8, 5_000), 1e-5);   // only the 9 left
    }

    @Test
    void theSameDayStaysCapped() {
        ReadingLedger ledger = new ReadingLedger();
        read(ledger, 8, 5_000);
        // /time set back into the same day keeps the village day: still capped.
        assertEquals(0f, read(ledger, 8, 2_000), 1e-6);
        assertEquals(8, ledger.day());
    }

    @Test
    void aSavedDayAheadOfTodayDoesNotBlockReading() {
        // Village days never go back, so a saved day ahead of today is from an
        // old save on the world's own day number, which /time set took back.
        ReadingLedger ledger = new ReadingLedger();
        ledger.load(50, 30);
        assertEquals(0.6f, read(ledger, 5, 2_000), 1e-5);
        assertEquals(5, ledger.day());
    }
}
