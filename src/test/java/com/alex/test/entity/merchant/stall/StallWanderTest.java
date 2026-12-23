package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.MerchantKind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StallWanderTest {

    static final String[] ROOM = {
            "#########",
            "#.......#",
            "#.......#",
            "#...B...#",
            "#.......#",
            "#.......#",
            "#...D...#",
            "#########"};

    static StallSpace room() { return StallFitTest.grid(true, null, ROOM); }

    @Test
    void strollsStayNearAndOffTheGoods() {
        StallSpace s = room();
        StallPlan plan = StallFit.fit(s, MerchantKind.LARGE);
        assertEquals("full", plan.layout().name());
        StallWander w = new StallWander(plan, s.floor(), s.doorInside(), 7);
        Tile stand = plan.frame().stand();
        int moved = 0;
        for (int i = 0; i < 1000; i++) {
            StallWander.Stroll st = w.next();
            assertTrue(st.pauseTicks() >= 60 && st.pauseTicks() <= 140);
            for (Tile t : st.path()) {
                assertTrue(s.floor().contains(t), t + " on the floor");
                assertFalse(plan.goods().contains(t), t + " off the goods");
            }
            if (st.path().isEmpty()) continue;
            moved++;
            Tile end = st.path().get(st.path().size() - 1);
            if (!st.peek()) {
                assertTrue(end.chebyshev(stand) <= 3, end + " near the stand");
                assertFalse(plan.keepClear().contains(end), end + " not on the way in");
                assertNotEquals(stand, end);
            }
        }
        assertTrue(moved > 900, "he does stroll: " + moved);
    }

    @Test
    void roomStrollsPeekOutNowAndThen() {
        StallSpace s = room();
        StallPlan plan = StallFit.fit(s, MerchantKind.MINI);
        StallWander w = new StallWander(plan, s.floor(), s.doorInside(), 3);
        for (int i = 1; i <= 12; i++) {
            StallWander.Stroll st = w.next();
            assertEquals(i % 4 == 0, st.peek(), "stroll " + i);
            if (st.peek()) assertEquals(s.doorInside(), st.path().get(st.path().size() - 1));
        }
    }

    @Test
    void openStrollsNeverPeek() {
        StallSpace s = StallFitTest.openSquare(true);
        StallPlan plan = StallFit.fit(s, MerchantKind.MINI);
        StallWander w = new StallWander(plan, s.floor(), null, 3);
        for (int i = 0; i < 40; i++) assertFalse(w.next().peek());
    }

    @Test
    void pathHomeAvoidsGoods() {
        StallSpace s = room();
        StallPlan plan = StallFit.fit(s, MerchantKind.MID);
        StallWander w = new StallWander(plan, s.floor(), s.doorInside(), 1);
        List<Tile> home = w.pathHome(new Tile(7, 4));
        assertEquals(plan.frame().stand(), home.get(home.size() - 1));
        for (Tile t : home) assertFalse(plan.goods().contains(t), t.toString());
        assertEquals(List.of(), w.pathHome(plan.frame().stand()));
    }

    @Test
    void noFreeTileMeansNoStroll() {
        StallSpace s = StallFitTest.grid(false, StallFrame.Dir.SOUTH,
                "#E#",
                "#.#",
                "#B#",
                "#E#");
        StallPlan plan = StallFit.fit(s, MerchantKind.MINI);
        StallWander w = new StallWander(plan, s.floor(), null, 1);
        // only the entry behind him is free, and it is one step away: fine; walled in by goods: nothing
        StallPlan boxed = new StallPlan(plan.frame(), plan.layout(), null, java.util.Set.of(new Tile(1, 0)),
                plan.keepClear(), plan.why());
        assertEquals(List.of(), new StallWander(boxed, s.floor(), null, 1).next().path());
        assertNotNull(w.next());
    }

    @Test
    void someoneNearCountsWithinSix() {
        Tile stand = new Tile(10, 10);
        assertTrue(StallWander.someoneNear(stand, List.of(new double[]{10.5 + 5.9, 10.5}), 6));
        assertFalse(StallWander.someoneNear(stand, List.of(new double[]{10.5 + 6.1, 10.5}), 6));
        assertFalse(StallWander.someoneNear(stand, List.of(), 6));
    }
}
