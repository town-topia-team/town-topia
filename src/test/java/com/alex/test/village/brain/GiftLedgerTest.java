package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GiftLedgerTest {

    private static final UUID STEVE = new UUID(0, 1), ALEX = new UUID(0, 2);

    private final GiftLedger<String, String> ledger = new GiftLedger<>();

    private void steve(int put, int have) {
        ledger.closed("chest", "axe", STEVE, "Steve", put, have);
    }

    private void alex(int put, int have) {
        ledger.closed("chest", "axe", ALEX, "Alex", put, have);
    }

    @Test
    void whoPutItInIsNamedOnceForEach() {
        steve(2, 2);
        assertEquals("Steve", ledger.taken("chest", "axe", 1, 1));
        assertEquals("Steve", ledger.taken("chest", "axe", 1, 0));
        assertNull(ledger.taken("chest", "axe", 1, 0));
    }

    @Test
    void putInAndTakenOutAgainIsNoGift() {
        steve(1, 1);
        steve(-1, 0);
        assertTrue(ledger.isEmpty());
        // In and out before the chest is closed: nothing changed hands.
        steve(0, 0);
        assertTrue(ledger.isEmpty());
    }

    @Test
    void takenOutBySomebodyElse() {
        steve(3, 3);
        alex(-2, 1);
        assertEquals("Steve", ledger.taken("chest", "axe", 1, 0));
    }

    @Test
    void nobodyIsNamedWhenSomeWereThereBefore() {
        steve(1, 4);
        assertNull(ledger.taken("chest", "axe", 1, 3));
    }

    @Test
    void nobodyIsNamedWhenTwoGaveTheSame() {
        steve(1, 1);
        alex(1, 2);
        assertNull(ledger.taken("chest", "axe", 1, 1));
    }

    @Test
    void theSecondGiverIsKnownOnceTheFirstOnesAreGone() {
        steve(1, 1);
        assertEquals("Steve", ledger.taken("chest", "axe", 1, 0));
        alex(1, 1);
        assertEquals("Alex", ledger.taken("chest", "axe", 1, 0));
    }

    @Test
    void moreOfTheSamePlayerAddsUp() {
        steve(2, 2);
        steve(3, 5);
        assertEquals("Steve", ledger.taken("chest", "axe", 4, 1));
    }

    @Test
    void whatCameInUnseenMakesItUncertain() {
        steve(1, 1);
        // A hopper added two.
        assertNull(ledger.taken("chest", "axe", 1, 2));
        steve(1, 1);
        // A villager put one back.
        ledger.added("chest", "axe");
        assertNull(ledger.taken("chest", "axe", 1, 1));
    }

    @Test
    void goneBeforeTheChestWasClosed() {
        steve(1, 0);
        assertTrue(ledger.isEmpty());
    }

    @Test
    void chestsAndThingsAreKeptApart() {
        steve(1, 1);
        assertNull(ledger.taken("other chest", "axe", 1, 0));
        assertNull(ledger.taken("chest", "hoe", 1, 0));
        assertEquals("Steve", ledger.taken("chest", "axe", 1, 0));
    }

    @Test
    void theOldestGoFirst() {
        for (int i = 0; i <= GiftLedger.KEEPS; i++) ledger.closed("chest " + i, "axe", STEVE, "Steve", 1, 1);
        assertNull(ledger.taken("chest 0", "axe", 1, 0));
        assertEquals("Steve", ledger.taken("chest 1", "axe", 1, 0));
    }
}
