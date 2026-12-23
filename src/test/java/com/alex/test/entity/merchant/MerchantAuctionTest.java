package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class MerchantAuctionTest {

    @Test
    void stepsAreOneThenATenth() {
        assertEquals(1, MerchantAuction.step(5));
        assertEquals(1, MerchantAuction.step(19));
        assertEquals(2, MerchantAuction.step(20));
        assertEquals(4, MerchantAuction.step(34));
    }

    @Test
    void playerBidsMustBeatTheTopAndNeverTopThemselves() {
        Random r = new Random(1);
        MerchantAuction a = MerchantAuction.start(r::nextInt, MerchantAuction.LOTS.get(0), 0, 12000, List.of());
        assertEquals(20, a.minNext());
        assertFalse(a.bid("Alex", "p1", 19).taken());
        var first = a.bid("Alex", "p1", 20);
        assertTrue(first.taken());
        assertNull(first.beaten());
        assertEquals("already_top", a.bid("Alex", "p1", 30).reason());
        assertEquals(22, a.minNext());
        var second = a.bid("Sam", "p2", 22);
        assertTrue(second.taken());
        assertEquals("p1", second.beaten().player());
        assertEquals("p2", a.close().player());
        assertEquals("closed", a.bid("Alex", "p1", 99).reason());
    }

    @Test
    void rivalsNeverBidOverTheirLimit() {
        for (int seed = 0; seed < 50; seed++) {
            Random r = new Random(seed);
            MerchantAuction a = MerchantAuction.start(r::nextInt, null, 0, 12000, List.of("Mayor of Oakvale"));
            assertTrue(a.rivals().size() >= 2 && a.rivals().size() <= 4);
            assertEquals("Mayor of Oakvale", a.rivals().get(0).name());
            for (long t = 0; t < 12000; t += 20) a.rivalTurn(r::nextInt, t);
            int last = 0;
            for (MerchantAuction.Bid b : a.bids()) {
                assertTrue(b.amount() > last, "bids rise");
                last = b.amount();
                int limit = a.rivals().stream().filter(x -> x.name().equals(b.name())).findFirst().orElseThrow().limit();
                assertTrue(b.amount() <= limit, b + " over " + limit);
            }
        }
    }

    @Test
    void savesAndShowsTheSame() {
        Random r = new Random(7);
        MerchantAuction a = MerchantAuction.start(r::nextInt, null, 100, 5000, List.of());
        a.bid("Alex", "uuid-1", a.minNext());
        for (long t = 100; t < 5000; t += 20) a.rivalTurn(r::nextInt, t);
        MerchantAuction b = MerchantAuction.load(a.save());
        assertNotNull(b);
        assertEquals(a.save(), b.save());
        MerchantAuction.View v = MerchantAuction.View.parse(b.view(1000));
        assertEquals(a.lot().id(), v.lotId());
        assertEquals(a.minNext(), v.minNext());
        assertEquals(4000 - MerchantAuction.CLOSE_BEFORE, v.left());     // ticks until bidding closes
        assertEquals(a.top(), v.top());
        assertNull(MerchantAuction.load("broken"));
    }

    @Test
    void bidsOutsideTheRangeAreRefused() {
        Random r = new Random(3);
        MerchantAuction a = MerchantAuction.start(r::nextInt, MerchantAuction.LOTS.get(0), 0, 12000, List.of());
        assertEquals("out_of_range", a.bid("Alex", "p1", MerchantAuction.MAX_BID + 1).reason());
        assertEquals("out_of_range", a.bid("Alex", "p1", Integer.MAX_VALUE).reason());
        assertEquals("out_of_range", a.bid("Alex", "p1", -5).reason());
        assertTrue(a.bid("Alex", "p1", MerchantAuction.MAX_BID).taken());
    }

    @Test
    void theEndFollowsHisDeparture() {
        Random r = new Random(4);
        MerchantAuction a = MerchantAuction.start(r::nextInt, MerchantAuction.LOTS.get(0), 100, 12000, List.of());
        a.setEnd(6000);
        assertEquals(6000, a.end());
        assertEquals(6000 - MerchantAuction.CLOSE_BEFORE - 1000, a.toClose(1000));
        a.setEnd(50);                                                      // never before it started
        assertEquals(101, a.end());
        assertEquals(0, a.toClose(1000));
        assertEquals(a.save(), MerchantAuction.load(a.save()).save());
    }
}
