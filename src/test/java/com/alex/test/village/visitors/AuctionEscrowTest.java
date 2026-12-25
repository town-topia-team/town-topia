package com.alex.test.village.visitors;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuctionEscrowTest {

    private final UUID auction = UUID.randomUUID(), merchant = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID(), sam = UUID.randomUUID();

    @Test
    void bidsAreHeldUntilTakenAndNeverPaidTwice() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000);
        assertTrue(l.hold(auction, alex, 20));
        assertTrue(l.hold(auction, sam, 25));
        assertEquals(20, l.take(auction, alex));       // outbid: paid back
        assertEquals(0, l.take(auction, alex));        // and only once
        assertEquals(25, l.take(auction, sam));        // the winner's: the merchant's now
        Map<UUID, Integer> left = l.settle(auction);
        assertTrue(left.isEmpty());
        assertNull(l.settle(auction));                 // settled: the timer finds nothing
        assertFalse(l.isOpen(auction));
    }

    @Test
    void theLotGoesOnlyForTheWholeBidCollected() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000);
        l.hold(auction, sam, 25);
        // Two copies of the same merchant end the same auction: the first collects, the second finds nothing.
        assertTrue(l.collected(l.take(auction, sam), 25));
        assertFalse(l.collected(l.take(auction, sam), 25));
        assertFalse(l.collected(10, 25));      // part of it: paid back, no lot
        assertFalse(l.collected(0, 0));
    }

    @Test
    void settlingPaysBackWhatIsStillHeld() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000);
        l.hold(auction, alex, 30);
        assertEquals(Map.of(alex, 30), l.settle(auction));
        assertFalse(l.hold(auction, alex, 5));         // no holding once settled
    }

    @Test
    void aSecondBidAddsRatherThanReplaces() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000);
        l.hold(auction, alex, 10);
        l.hold(auction, alex, 12);
        assertEquals(22, l.held(auction, alex));
    }

    @Test
    void theOneBidStillHeldAfterTheEndWonTheLot() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000, "minecraft:elytra");
        l.hold(auction, alex, 20);
        l.hold(auction, sam, 25);
        l.take(auction, alex);                         // outbid: paid back
        assertEquals("minecraft:elytra", l.lot(auction));
        assertEquals(sam, AuctionEscrow.Ledger.winner(l.settle(auction)));
    }

    @Test
    void nobodyWinsWithNoBidOrWithMoreThanOneHeld() {
        assertNull(AuctionEscrow.Ledger.winner(Map.of()));
        assertNull(AuctionEscrow.Ledger.winner(Map.of(alex, 20, sam, 25)));
    }

    @Test
    void anAuctionFromAnOlderVersionHasNoLot() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000);
        assertNull(l.lot(auction));
    }

    @Test
    void dueOnlyAGraceAfterTheEndWhichFollowsHisLeaveTime() {
        var l = new AuctionEscrow.Ledger();
        l.open(auction, merchant, 1000);
        assertEquals(List.of(), l.due(1000 + AuctionEscrow.GRACE - 1, AuctionEscrow.GRACE));
        assertEquals(List.of(auction), l.due(1000 + AuctionEscrow.GRACE, AuctionEscrow.GRACE));
        assertTrue(l.setEnd(auction, 5000));
        assertEquals(List.of(), l.due(1000 + AuctionEscrow.GRACE, AuctionEscrow.GRACE));
    }
}
