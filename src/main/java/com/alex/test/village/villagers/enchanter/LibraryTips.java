package com.alex.test.village.villagers.enchanter;

import java.util.ArrayList;
import java.util.List;

/**
 * What would help the enchanters write more and stronger books, for the Library window (12-28). By
 * {@link EnchanterBalance}'s own numbers, so a tip never promises something they then do not do. No Minecraft types.
 */
public final class LibraryTips {

    /** What helps most first. */
    public enum Kind {
        /** Not enough lapis lazuli for the next book. */
        LAPIS,
        /** There is enough in storage, but the enchanter's settings keep it for the player. */
        LAPIS_KEPT,
        /** The same, but it is the Stock tab that keeps it from the enchanter. */
        LAPIS_HELD,
        /** No blank book, and nothing to make one of. */
        BLANKS,
        /** More enchanters than enchanting tables. */
        TABLE,
        SHELVES,
        /** Nobody can sit down to read. */
        CHAIRS
    }

    /**
     * {@code count}: how many more of it; for LAPIS_KEPT how many are kept. {@code level}: for SHELVES the book level
     * they open up, else 0.
     */
    public record Tip(Kind kind, int count, int level) {}

    /**
     * What there is to write with. {@code next}: the level of the next book, 0 when there is nothing to write;
     * {@code stored}: lapis in storage; {@code lapis}: what of it may be used; {@code reserve}: what is kept;
     * {@code books}: blank ones; {@code binds}: another can be made.
     */
    public record Stock(int next, int stored, int lapis, int reserve, int books, boolean binds) {
        /** Nothing known or nothing to write: no tip about it. */
        public static final Stock NONE = new Stock(0, 0, 0, 0, 0, false);
    }

    private LibraryTips() {}

    /**
     * @param shelves    how many count in this library
     * @param enchanters how many work in the village, {@code tables} how many tables its libraries have
     * @param chairs     how many readers can sit here
     */
    public static List<Tip> of(Stock stock, int shelves, int enchanters, int tables, int chairs) {
        List<Tip> tips = new ArrayList<>();
        if (stock.next() > 0) {
            int needed = EnchanterBalance.lapisFor(stock.next());
            if (stock.lapis() < needed) {
                tips.add(stock.stored() - stock.reserve() >= needed ? new Tip(Kind.LAPIS_HELD, needed - stock.lapis(), 0)
                        : stock.stored() >= needed ? new Tip(Kind.LAPIS_KEPT, stock.reserve(), 0)
                        : new Tip(Kind.LAPIS, needed - stock.lapis(), 0));
            }
            if (stock.books() < 1 && !stock.binds()) tips.add(new Tip(Kind.BLANKS, 1, 0));
        }
        // Without any table that is what is wrong, not a tip.
        if (tables > 0 && enchanters > tables) tips.add(new Tip(Kind.TABLE, enchanters - tables, 0));
        int cap = EnchanterBalance.shelfCap(shelves);
        if (cap < BOOK_LEVELS) {
            int more = EnchanterBalance.shelvesFor(cap + 1);
            if (more > shelves) tips.add(new Tip(Kind.SHELVES, more - shelves, cap + 1));
        }
        if (chairs == 0) tips.add(new Tip(Kind.CHAIRS, 1, 0));
        return List.copyOf(tips);
    }

    /** Books go up to level V. */
    public static final int BOOK_LEVELS = 5;

    /** The bookshelves a book of this level takes: none for level I, which an enchanter writes without any. */
    public static int shelvesNeeded(int bookLevel) {
        return bookLevel <= EnchanterBalance.shelfCap(0) ? 0 : EnchanterBalance.shelvesFor(bookLevel);
    }

    /** Bookshelves past this many change nothing. */
    public static int mostShelves() {
        return EnchanterBalance.shelvesFor(BOOK_LEVELS);
    }
}
