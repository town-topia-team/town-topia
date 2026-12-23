package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class MerchantStockTest {

    @Test
    void spotsFillInOrder() {
        List<String> stock = List.of("a", "b", "c", "d", "e", "f");
        assertEquals("a", MerchantStock.atSpot("x_spot_1", stock));
        assertEquals("f", MerchantStock.atSpot("x_spot_6", stock));
        assertNull(MerchantStock.atSpot("x_spot_7", stock));
        assertNull(MerchantStock.atSpot("x_box_lid", stock));
        assertNull(MerchantStock.atSpot("head", stock));
        assertEquals(3, MerchantStock.spotNumber("x_spot_3"));
        assertEquals(0, MerchantStock.spotNumber("x_box_lid"));
        assertEquals(0, MerchantStock.spotNumber("x_spot_"));
    }

    @Test
    void everySampleFillsEverySpot() {
        Map<MerchantKind, Integer> spots = Map.of(MerchantKind.MINI, 3, MerchantKind.MID, 6, MerchantKind.LARGE, 6);
        for (MerchantKind kind : MerchantKind.values()) {
            List<String> sample = MerchantStock.sample(kind);
            assertEquals(spots.get(kind), sample.size(), kind + " lays out one item per spot");
            for (int i = 1; i <= sample.size(); i++)
                assertNotNull(MerchantStock.atSpot("x_spot_" + i, sample), kind + " spot " + i);
        }
    }
}
