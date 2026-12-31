package com.alex.test.ui.screen;

import com.alex.test.ui.screen.StorageOrderList.Full;
import com.alex.test.ui.screen.StorageOrderList.Maker;
import com.alex.test.ui.screen.StorageOrderList.Order;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The storage window's one list of orders: which, in what order, how far, how many still fit. */
class StorageOrderListTest {

    private static final int FINE = 0, WAITING = 1, BLOCKED = 2;

    private static Order order(Maker maker, String thing, int count, boolean once, int made, int done, int tone) {
        return new Order(UUID.randomUUID(), maker, thing, 0, count, once, true, made, done, 0, "", tone, "");
    }

    private static List<String> things(List<Order> orders) { return orders.stream().map(Order::thing).toList(); }

    @Test
    void makersStandTogetherInTheOrderPlaced() {
        List<Order> all = List.of(order(Maker.ENCHANTER, "book", 1, true, 0, 0, FINE), order(Maker.COOK, "bread", 1, true, 0, 0, FINE),
                order(Maker.SMITH, "axe", 1, false, 0, 0, FINE), order(Maker.COOK, "stew", 1, true, 0, 0, BLOCKED), order(Maker.SMITH, "sword", 1, true, 0, 0, WAITING));
        assertEquals(List.of("axe", "sword", "bread", "stew", "book"), things(StorageOrderList.shown(all, null)));
        assertEquals(List.of("bread", "stew"), things(StorageOrderList.shown(all, Maker.COOK)));
        assertEquals(List.of(), StorageOrderList.shown(all, Maker.ARCHER));
    }

    @Test
    void howFar() {
        assertEquals(0.4, order(Maker.SMITH, "axe", 5, true, 2, 2, FINE).share(), 1e-9);
        assertEquals(1, order(Maker.SMITH, "axe", 5, false, 0, 80, FINE).share(), 1e-9);
        assertEquals(0, order(Maker.SMITH, "axe", 0, false, 0, 3, FINE).share(), 1e-9);
        assertArrayEquals(new int[] {5, 8}, StorageOrderList.progress(List.of(order(Maker.SMITH, "axe", 5, true, 2, 2, FINE),
                order(Maker.COOK, "bread", 3, true, 3, 9, FINE), order(Maker.COOK, "kept", 60, false, 0, 10, FINE))));
    }

    @Test
    void countsStayWithinWhatTheServerTakes() {
        Order once = order(Maker.SMITH, "axe", 10, true, 4, 4, FINE), kept = order(Maker.SMITH, "axe", 500, false, 0, 0, FINE);
        assertEquals(4, once.clamp(0));
        assertEquals(64, once.clamp(100));
        assertEquals(1, kept.clamp(-9));
        assertEquals(512, kept.clamp(510 + 10));
        // Switched it starts over: what is made no longer counts, but the other limit does.
        assertEquals(64, kept.switched(true));
        assertEquals(10, once.switched(false));
        Order book = order(Maker.ENCHANTER, "mending", 16, true, 1, 1, FINE);
        assertEquals(16, book.clamp(21));
        assertEquals(4, book.switched(false));
    }

    @Test
    void eightOnceOrdersFillAMakerButNotAnother() {
        List<Order> all = new ArrayList<>(Collections.nCopies(8, order(Maker.SMITH, "axe", 1, true, 0, 0, FINE)));
        assertEquals(Full.ONCE, StorageOrderList.full(all, Maker.SMITH, true));
        assertEquals(Full.NO, StorageOrderList.full(all, Maker.SMITH, false));
        assertEquals(Full.NO, StorageOrderList.full(all, Maker.COOK, true));
        all.addAll(Collections.nCopies(16, order(Maker.SMITH, "kept", 1, false, 0, 0, FINE)));
        assertEquals(Full.ROWS, StorageOrderList.full(all, Maker.SMITH, false));
    }

    @Test
    void booksHaveOneLimitOnly() {
        List<Order> all = new ArrayList<>(Collections.nCopies(15, order(Maker.ENCHANTER, "mending", 1, true, 0, 0, FINE)));
        assertEquals(Full.NO, StorageOrderList.full(all, Maker.ENCHANTER, true));
        all.add(order(Maker.ENCHANTER, "power", 1, true, 0, 0, FINE));
        assertEquals(Full.ROWS, StorageOrderList.full(all, Maker.ENCHANTER, true));
    }

    @Test
    void theNewOrderIsFound() {
        Order old = order(Maker.COOK, "bread", 1, true, 0, 0, FINE), other = order(Maker.SMITH, "axe", 1, true, 0, 0, FINE), added = order(Maker.COOK, "bread", 1, true, 0, 0, FINE);
        assertNull(StorageOrderList.added(List.of(old, other), Set.of(old.id()), Maker.COOK));
        assertEquals(added, StorageOrderList.added(List.of(old, other, added), Set.of(old.id()), Maker.COOK));
    }

    @Test
    void finishedOnesTheLatestDayFirst() {
        assertEquals(List.of(9, 8, 8, 3), StorageOrderList.latest(List.of(8, 3), List.of(9, 8), day -> day));
    }
}
