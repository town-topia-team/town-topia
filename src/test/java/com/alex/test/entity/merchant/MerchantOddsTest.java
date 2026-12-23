package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MerchantOddsTest {

    @Test
    void oddsAddUpAndGrowWithTheVillage() {
        for (int v : new int[] {0, 9, 10, 24, 25, 200})
            for (boolean room : new boolean[] {false, true}) {
                int[] c = MerchantOdds.chances(v, room);
                assertEquals(100, c[0] + c[1] + c[2], v + " " + room);
            }
        assertArrayEquals(new int[] {70, 30, 0}, MerchantOdds.chances(5, false));
        assertArrayEquals(new int[] {25, 60, 15}, MerchantOdds.chances(10, false));
        assertArrayEquals(new int[] {10, 50, 40}, MerchantOdds.chances(25, false));
        assertArrayEquals(new int[] {60, 30, 10}, MerchantOdds.chances(5, true), "a room stall: 10 from Mini to Large");
        assertArrayEquals(new int[] {0, 50, 50}, MerchantOdds.chances(30, true));
    }

    @Test
    void rollPicksByTheChances() {
        assertEquals(MerchantKind.MINI, MerchantOdds.pick(5, false, 0));
        assertEquals(MerchantKind.MINI, MerchantOdds.pick(5, false, 69));
        assertEquals(MerchantKind.MID, MerchantOdds.pick(5, false, 70));
        assertEquals(MerchantKind.MID, MerchantOdds.pick(5, false, 99), "no Large in a small village");
        assertEquals(MerchantKind.LARGE, MerchantOdds.pick(30, false, 99));
    }

    @Test
    void richerMerchantsBringMore() {
        assertTrue(MerchantOdds.purseFactor(MerchantKind.MINI) < MerchantOdds.purseFactor(MerchantKind.MID));
        assertTrue(MerchantOdds.purseFactor(MerchantKind.MID) < MerchantOdds.purseFactor(MerchantKind.LARGE));
    }
}
