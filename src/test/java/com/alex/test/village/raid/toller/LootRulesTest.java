package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LootRulesTest {

    private static final double EVEN = 1e-9;

    @Test
    void aCloseFightCostsFortyAndAVillageOfCursedSeventyFive() {
        assertEquals(0.40, LootRules.share(12, 0, false), EVEN);
        assertEquals(0.575, LootRules.share(12, 3, false), EVEN);
        assertEquals(0.75, LootRules.share(12, 6, false), EVEN);
        assertEquals(0.75, LootRules.share(12, 12, false), EVEN);
        assertEquals(0.75, LootRules.share(0, 3, false), EVEN);
        assertEquals(0.40, LootRules.share(0, 0, false), EVEN);
    }

    @Test
    void theFirstRaidNeverCostsMoreThanForty() {
        for (int cursed = 0; cursed <= 20; cursed++) assertEquals(0.40, LootRules.share(20, cursed, true), EVEN);
    }

    @Test
    void whatTheThiefHasIsPartOfTheShare() {
        // 1000 at first, the thief has 150: 400 in all.
        assertEquals(250, LootRules.left(850, 150, 0.40), EVEN);
        assertEquals(400, LootRules.left(1000, 0, 0.40), EVEN);
        assertEquals(0, LootRules.left(500, 500, 0.40), EVEN);
        assertEquals(0, LootRules.left(0, 0, 0.75), EVEN);
        assertEquals(150, LootRules.thiefMost(1000), EVEN);
    }

    @Test
    void everyKindLosesTheSameShare() {
        assertArrayEquals(new long[] {400, 40, 4}, LootRules.amounts(new long[] {1000, 100, 10}, new double[] {0.1, 1, 10}, 120));
        assertArrayEquals(new long[] {7, 3}, LootRules.amounts(new long[] {7, 3}, new double[] {1, 2}, 1000));
    }

    @Test
    void whatIsWorthNothingOrDearerThanHisShareStays() {
        assertArrayEquals(new long[] {0, 5}, LootRules.amounts(new long[] {64, 10}, new double[] {0, 1}, 5));
        assertArrayEquals(new long[] {0}, LootRules.amounts(new long[] {1}, new double[] {30}, 12));
        assertArrayEquals(new long[] {0, 0}, LootRules.amounts(new long[] {5, 5}, new double[] {1, 1}, 0));
        assertArrayEquals(new long[0], LootRules.amounts(new long[0], new double[0], 5));
    }

    @Test
    void oneSwordOfFiveIsNotForgottenByTheRounding() {
        // Five single things at 40%: two go, not none.
        assertEquals(2, sum(LootRules.amounts(new long[] {1, 1, 1, 1, 1}, new double[] {4, 4, 4, 4, 4}, 8)));
    }

    @Test
    void inAnyVillageNeverMoreThanTheShareAndHardlyLess() {
        Random random = new Random(7);
        for (int village = 0; village < 2000; village++) {
            int kinds = 1 + random.nextInt(80);
            long[] there = new long[kinds];
            double[] price = new double[kinds];
            double dearest = 0;
            for (int i = 0; i < kinds; i++) {
                there[i] = random.nextInt(4) == 0 ? 1 : random.nextInt(2000);
                price[i] = random.nextInt(8) == 0 ? 0 : (1 + random.nextInt(60)) / (random.nextBoolean() ? 64.0 : 16.0);
                dearest = Math.max(dearest, price[i]);
            }
            double all = LootRules.worth(there, price), share = 0.4 + 0.35 * random.nextDouble();
            long[] take = LootRules.amounts(there, price, all * share);
            for (int i = 0; i < kinds; i++) assertTrue(take[i] >= 0 && take[i] <= there[i] && (price[i] > 0 || take[i] == 0));
            double worth = LootRules.worth(take, price);
            assertTrue(worth <= all * share + 1e-3, "too much: " + worth + " of " + all * share);
            assertTrue(worth >= all * share - dearest - 1e-3, "too little: " + worth + " of " + all * share);
        }
    }

    @Test
    void whatThePlayerOrderedIsPutAside() {
        assertEquals(40, LootRules.spare(64, 24));
        assertEquals(0, LootRules.spare(10, 24));
        assertEquals(10, LootRules.spare(10, 0));
        assertEquals(10, LootRules.spare(10, -3));
    }

    @Test
    void stacksAddUpToWhatHeHeld() {
        assertArrayEquals(new int[] {64, 64, 2}, LootRules.stacks(130, 64));
        assertArrayEquals(new int[] {64}, LootRules.stacks(64, 64));
        assertArrayEquals(new int[] {1, 1, 1}, LootRules.stacks(3, 1));
        assertArrayEquals(new int[0], LootRules.stacks(0, 64));
    }

    private static long sum(long[] amounts) {
        long sum = 0;
        for (long amount : amounts) sum += amount;
        return sum;
    }
}
