package com.alex.test.village.villagers.blacksmith;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A piece is paid for with all it takes or with nothing. The letters are what lies in each pack slot. */
class ForgeBillTest {

    private static ForgeBill bill(String pack, int... counts) {
        return new ForgeBill(pack, counts);
    }

    /** A pack of letters: I iron, L logs, P planks. */
    private static final class ForgeBill {
        private final String pack;
        private final com.alex.test.village.villagers.blacksmith.ForgeBill bill;

        ForgeBill(String pack, int[] counts) {
            this.pack = pack;
            this.bill = new com.alex.test.village.villagers.blacksmith.ForgeBill(counts);
        }

        boolean take(char what, int amount) { return bill.take(slot -> pack.charAt(slot) == what, amount); }
        boolean handles(int handles) { return bill.handles(slot -> pack.charAt(slot) == 'L', slot -> pack.charAt(slot) == 'P', handles); }
        int[] taken() { return bill.taken(); }
    }

    @Test
    void ironComesFromAsManySlotsAsItTakes() {
        ForgeBill bill = bill("I-I", 2, 0, 5);
        assertTrue(bill.take('I', 3));
        assertArrayEquals(new int[] {2, 0, 1}, bill.taken());
    }

    @Test
    void whatIsShortTakesNothing() {
        ForgeBill bill = bill("II", 2, 3);
        assertFalse(bill.take('I', 6));
        assertArrayEquals(new int[] {0, 0}, bill.taken());
    }

    @Test
    void aHandleIsOneLogBeforeAnyPlank() {
        ForgeBill bill = bill("PL", 4, 1);
        assertTrue(bill.handles(1));
        assertArrayEquals(new int[] {0, 1}, bill.taken());
    }

    @Test
    void twoOddPlanksOfDifferentWoodMakeAHandle() {
        ForgeBill bill = bill("PIP", 1, 9, 1);
        assertTrue(bill.handles(1));
        assertArrayEquals(new int[] {1, 0, 1}, bill.taken());
    }

    @Test
    void oneOddPlankMakesNoHandle() {
        ForgeBill bill = bill("PI", 1, 9);
        assertFalse(bill.handles(1));
        assertArrayEquals(new int[] {0, 0}, bill.taken());
    }

    @Test
    void aSecondHandleComesFromThePlanksWhenTheLogsAreGone() {
        ForgeBill bill = bill("LP", 1, 3);
        assertTrue(bill.handles(2));
        assertArrayEquals(new int[] {1, 2}, bill.taken());
    }

    @Test
    void theSameIronIsNeverCountedTwice() {
        ForgeBill bill = bill("I", 4);
        assertTrue(bill.take('I', 3));
        assertFalse(bill.take('I', 2));
        assertArrayEquals(new int[] {3}, bill.taken());
    }
}
