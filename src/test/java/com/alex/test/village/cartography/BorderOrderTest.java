package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BorderOrderTest {

    private static final UUID PAYER = UUID.randomUUID();

    private static BorderOrder ordered(long now) {
        BorderOrder order = new BorderOrder();
        order.begin(3, -2, 9, 10, 26, PAYER, "Somebody", now);
        return order;
    }

    @Test
    void theEightSpotsLieJustInsideTheEdge() {
        List<BorderOrder.Spot> spots = BorderOrder.around(3, -2, 9);
        assertEquals(BorderOrder.SPOTS, spots.size());
        int minX = (3 - 9) * 16, maxX = (3 + 9) * 16 + 15, minZ = (-2 - 9) * 16, maxZ = (-2 + 9) * 16 + 15;
        Set<Long> places = new HashSet<>();
        for (BorderOrder.Spot spot : spots) {
            assertTrue(spot.x >= minX && spot.x <= maxX && spot.z >= minZ && spot.z <= maxZ);
            int toEdge = Math.min(Math.min(spot.x - minX, maxX - spot.x), Math.min(spot.z - minZ, maxZ - spot.z));
            assertEquals(BorderOrder.INSET, toEdge);
            places.add((long) spot.x << 32 | spot.z & 0xFFFFFFFFL);
        }
        assertEquals(BorderOrder.SPOTS, places.size());
    }

    @Test
    void aStageIsOverOnceEverySpotIsSettledOrItsTimeIsUp() {
        BorderOrder order = ordered(1000);
        assertFalse(order.isOver(1000));
        assertTrue(order.isOver(1000 + BorderOrder.TIME));
        for (BorderOrder.Spot spot : List.copyOf(order.spots())) {
            assertFalse(order.isOver(2000));
            if (spot.x % 2 == 0) order.skip(spot);
            else order.set(spot, spot.x * 31L + spot.z);
        }
        assertTrue(order.isOver(2000));
    }

    @Test
    void aClockSetBackDoesNotHoldAnOrderForEver() {
        assertTrue(ordered(5_000_000).isOver(10));
    }

    @Test
    void thePostsMoveOutOnceTheVillageGrew() {
        BorderOrder order = ordered(0);
        long foot = 1;
        for (BorderOrder.Spot spot : List.copyOf(order.spots())) order.set(spot, foot++);
        order.grown(3, -2, 500);
        assertEquals(BorderOrder.Stage.MOVING, order.stage());
        assertEquals(8, order.leaving().size());
        assertTrue(order.posts().isEmpty());
        assertEquals((3 - 10) * 16 + BorderOrder.INSET, order.spots().get(0).x);
        for (BorderOrder.Spot spot : List.copyOf(order.spots())) order.set(spot, foot++);
        // The old posts still stand: not done yet.
        assertFalse(order.isOver(600));
        for (long old : List.copyOf(order.leaving())) order.gone(old);
        assertTrue(order.isOver(600));
        order.end();
        assertEquals(8, order.posts().size());
        assertEquals(BorderOrder.Stage.NONE, order.stage());
    }

    @Test
    void whatIsOwedAddsUpAndIsPaidOnce() {
        BorderOrder order = new BorderOrder();
        assertTrue(order.isEmpty());
        order.owe(PAYER, 20);
        order.owe(PAYER, 6);
        assertEquals(Map.of(PAYER, 26), order.owed());
        assertFalse(order.isEmpty());
        order.paidBack(PAYER);
        assertTrue(order.isEmpty());
    }
}
