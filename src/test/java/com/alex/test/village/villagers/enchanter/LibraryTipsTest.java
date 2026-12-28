package com.alex.test.village.villagers.enchanter;

import com.alex.test.village.villagers.enchanter.LibraryTips.Kind;
import com.alex.test.village.villagers.enchanter.LibraryTips.Stock;
import com.alex.test.village.villagers.enchanter.LibraryTips.Tip;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LibraryTipsTest {

    private static final int ALL = LibraryTips.mostShelves();
    private static final Stock PLENTY = new Stock(3, 64, 56, 8, 5, false);

    @Test void nothingToSayWhenAllIsThere() {
        assertEquals(List.of(), LibraryTips.of(PLENTY, ALL, 1, 1, 2));
        assertEquals(List.of(), LibraryTips.of(PLENTY, ALL + 20, 2, 2, 2));
    }

    @Test void lapisIsCountedByTheNextBook() {
        assertEquals(List.of(new Tip(Kind.LAPIS, 2, 0)), LibraryTips.of(new Stock(5, 1, 1, 0, 1, false), ALL, 1, 1, 1));
        assertEquals(List.of(), LibraryTips.of(new Stock(1, 1, 1, 0, 1, false), ALL, 1, 1, 1));
    }

    @Test void lapisKeptForThePlayerIsSaidApart() {
        assertEquals(List.of(new Tip(Kind.LAPIS_KEPT, 8, 0)), LibraryTips.of(new Stock(3, 8, 0, 8, 1, false), ALL, 1, 1, 1));
        // Not enough of it even without that.
        assertEquals(List.of(new Tip(Kind.LAPIS, 3, 0)), LibraryTips.of(new Stock(3, 2, 0, 8, 1, false), ALL, 1, 1, 1));
    }

    @Test void lapisHeldByTheStockTabIsSaidApart() {
        assertEquals(List.of(new Tip(Kind.LAPIS_HELD, 3, 0)), LibraryTips.of(new Stock(3, 40, 0, 8, 1, false), ALL, 1, 1, 1));
    }

    @Test void blankBooksOnlyWhenNoneCanBeMade() {
        assertEquals(List.of(new Tip(Kind.BLANKS, 1, 0)), LibraryTips.of(new Stock(1, 9, 9, 0, 0, false), ALL, 1, 1, 1));
        assertEquals(List.of(), LibraryTips.of(new Stock(1, 9, 9, 0, 0, true), ALL, 1, 1, 1));
    }

    @Test void nothingToWriteAsksForNothingToWriteWith() {
        assertEquals(List.of(), LibraryTips.of(Stock.NONE, ALL, 1, 1, 1));
    }

    @Test void shelvesUpToTheNextLevel() {
        assertEquals(List.of(new Tip(Kind.SHELVES, 6, 2)), LibraryTips.of(PLENTY, 0, 1, 1, 1));
        assertEquals(List.of(new Tip(Kind.SHELVES, 1, 3)), LibraryTips.of(PLENTY, 9, 1, 1, 1));
        // 15 opens both IV and V.
        assertEquals(List.of(new Tip(Kind.SHELVES, 4, 4)), LibraryTips.of(PLENTY, 11, 1, 1, 1));
    }

    @Test void everyEnchanterNeedsATable() {
        assertEquals(List.of(new Tip(Kind.TABLE, 2, 0)), LibraryTips.of(PLENTY, ALL, 3, 1, 1));
        assertEquals(List.of(), LibraryTips.of(PLENTY, ALL, 1, 0, 1));
    }

    @Test void chairsLast() {
        assertEquals(List.of(new Tip(Kind.SHELVES, 4, 4), new Tip(Kind.CHAIRS, 1, 0)), LibraryTips.of(PLENTY, 11, 1, 1, 0));
    }

    @Test void theShelvesNeededAreEnough() {
        for (int book = 1; book <= LibraryTips.BOOK_LEVELS; book++) {
            int shelves = LibraryTips.shelvesNeeded(book);
            assertTrue(EnchanterBalance.shelfCap(shelves) >= book);
            if (shelves > 0) assertTrue(EnchanterBalance.shelfCap(shelves - 1) < book);
        }
    }

    @Test void theLevelsAreTheEnchantersOwn() {
        for (int book = 1; book <= LibraryTips.BOOK_LEVELS; book++) {
            assertEquals(book, EnchanterBalance.skillCap(EnchanterBalance.levelFor(book)));
            if (book > 1) assertEquals(book - 1, EnchanterBalance.skillCap(EnchanterBalance.levelFor(book) - 1));
        }
    }
}
