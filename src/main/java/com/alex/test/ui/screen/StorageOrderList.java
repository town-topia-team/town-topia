package com.alex.test.ui.screen;

import com.alex.test.village.economy.StockOrderStatus;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.enchanter.BookOrders;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The storage window's orders as one list: things from the blacksmith, the cook and the archers, and the enchanter's
 * books. Which are shown, in what order, how far each is and what still fits. Only numbers and names of ids here, no
 * Minecraft classes, so it can be tested.
 */
final class StorageOrderList {
    enum Maker { SMITH, COOK, ARCHER, ENCHANTER }

    /** What stands in the way of one more order. */
    enum Full { NO, ONCE, ROWS }

    /**
     * One order. {@code thing}: the id of the item, or of the enchantment with its {@code level}. {@code done}: how many
     * count as done: made for the player, brought to storage for the villagers, lying there for one kept topped up.
     * {@code made}: how many are made, below which a once order cannot go. {@code ready}: how many wait to be taken.
     */
    record Order(UUID id, Maker maker, String thing, int level, int count, boolean once, boolean forPlayer, int made, int done,
                 int ready, String status, int tone, String by) {
        boolean book() { return maker == Maker.ENCHANTER; }

        /** How far it is, 0 to 1. */
        double share() { return count <= 0 ? 0 : Math.max(0, Math.min(1, done / (double) count)); }

        int least() { return once ? Math.max(1, made) : 1; }
        int most() { return StorageOrderList.most(book(), once); }
        int clamp(int wanted) { return Math.max(least(), Math.min(most(), wanted)); }

        /** The count it gets when it is switched to made once, or to kept topped up. It starts over then. */
        int switched(boolean toOnce) { return Math.max(1, Math.min(StorageOrderList.most(book(), toOnce), count)); }
    }

    private StorageOrderList() {}

    static int most(boolean book, boolean once) {
        return book ? once ? BookOrders.MAX_ONCE : BookOrders.MAX_ALWAYS : once ? StockReserves.MAX_ONCE : StockReserves.MAX_ALWAYS;
    }

    /** The orders of {@code maker}, or of all for null: maker by maker, each in the order they were placed. A row never jumps while it is being changed. */
    static List<Order> shown(Collection<Order> orders, @Nullable Maker maker) {
        return orders.stream().filter(order -> maker == null || order.maker() == maker).sorted(Comparator.comparing(Order::maker)).toList();
    }

    /** Whether {@code maker} can take one more, made once or kept topped up. The same limits as on the server. */
    static Full full(Collection<Order> orders, Maker maker, boolean once) {
        List<Order> own = shown(orders, maker);
        if (own.size() >= mostRows(maker)) return Full.ROWS;
        return once && onceFull(orders, maker) ? Full.ONCE : Full.NO;
    }

    static int mostRows(Maker maker) { return maker == Maker.ENCHANTER ? BookOrders.MAX_ROWS : StockReserves.MAX_ROWS; }

    /** Whether no more of this maker's orders can be made once; books have no such limit. */
    static boolean onceFull(Collection<Order> orders, Maker maker) {
        return maker != Maker.ENCHANTER && shown(orders, maker).stream().filter(Order::once).count() >= StockReserves.MAX_OPEN_ORDERS;
    }

    /** The order of this maker that was not there before; null while the server has not answered. */
    @Nullable static Order added(Collection<Order> orders, Set<UUID> before, Maker maker) {
        for (Order order : orders) if (order.maker() == maker && !before.contains(order.id())) return order;
        return null;
    }

    /** Done and ordered of all that is made once, as {done, ordered}. */
    static int[] progress(Collection<Order> orders) {
        int done = 0, count = 0;
        for (Order order : orders) if (order.once()) {
            done += Math.min(order.done(), order.count());
            count += order.count();
        }
        return new int[] {done, count};
    }

    static int with(Collection<Order> orders, int tone) {
        return (int) orders.stream().filter(order -> order.tone() == tone).count();
    }

    /** Two lists of finished orders as one, the latest day first; within a day each list keeps its order. */
    static <T> List<T> latest(List<T> things, List<T> books, java.util.function.ToIntFunction<T> day) {
        List<T> all = new ArrayList<>(things);
        all.addAll(books);
        all.sort(Comparator.comparingInt((T entry) -> -day.applyAsInt(entry)));
        return all;
    }
}
