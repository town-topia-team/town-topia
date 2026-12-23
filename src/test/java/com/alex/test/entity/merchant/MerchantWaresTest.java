package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class MerchantWaresTest {

    @Test
    void oneDistinctWarePerSpotAndNeverEmeralds() {
        Random r = new Random(7);
        for (MerchantKind kind : MerchantKind.values())
            for (int i = 0; i < 50; i++) {
                List<String> wares = MerchantWares.pick(kind, r::nextInt);
                assertEquals(MerchantWares.spots(kind), wares.size(), kind.name());
                assertEquals(wares.size(), new HashSet<>(wares).size(), "no ware twice");
                assertFalse(wares.contains("minecraft:emerald"));
            }
    }

    @Test
    void lotsStayInTheirRange() {
        Random r = new Random(3);
        for (MerchantKind kind : MerchantKind.values())
            for (int i = 0; i < 100; i++) {
                int n = MerchantWares.lots(kind, r::nextInt);
                int[] range = MerchantWares.lotsRange(kind);
                assertTrue(n >= range[0] && n <= range[1], kind + " " + n);
            }
    }

    @Test
    void priceIsHalfAgainHisShareAndAtLeastOne() {
        assertEquals(1, MerchantWares.price(MerchantKind.MINI, 4, 8, 64), "8 bread from a 4-emerald stack: 0.75, so 1");
        assertEquals(9, MerchantWares.price(MerchantKind.MID, 6, 1, 1), "a book worth 6: 9");
        assertEquals(3, MerchantWares.price(MerchantKind.MID, 64, 2, 64), "a 64-emerald stack, 2 pieces: 3");
    }

    @Test
    void everyWareHasAFairDeal() {
        for (MerchantKind kind : MerchantKind.values())
            for (String id : MerchantWares.pool(kind)) {
                String look = MerchantWares.SAPLING.equals(id) ? "minecraft:cherry_sapling" : id;
                MerchantWares.Deal d = MerchantWares.deal(look);
                assertNotNull(d, id + " has no price");
                assertTrue(d.price() >= 1 && d.price() <= 12 && d.lot() >= 1, id + " " + d);
            }
        assertEquals(new MerchantWares.Deal(1, 8), MerchantWares.deal("minecraft:diamond"));
        assertEquals(new MerchantWares.Deal(6, 1), MerchantWares.deal("minecraft:bread"));
        assertEquals(new MerchantWares.Deal(1, 2), MerchantWares.deal("minecraft:mangrove_propagule"));
        assertNull(MerchantWares.deal("minecraft:dirt"));
    }

    @Test
    void everyRareWareHasAPriceAndOneSpot() {
        for (MerchantKind kind : MerchantKind.values()) {
            for (String id : MerchantWares.rarePool(kind)) {
                String look = switch (id) {
                    case MerchantWares.MUSIC_DISC -> "minecraft:music_disc_cat";
                    case MerchantWares.TRIM -> "minecraft:wild_armor_trim_smithing_template";
                    case MerchantWares.EXPLORER_MAP -> "minecraft:filled_map";
                    default -> id;
                };
                MerchantWares.Deal d = MerchantWares.deal(look);
                assertNotNull(d, id + " has no price");
                assertTrue(d.price() >= 2 && d.price() <= 20, id + " " + d);
            }
            int[] seq = {0};
            assertTrue(MerchantWares.rarePool(kind).contains(MerchantWares.pickRare(kind, n -> seq[0]++ % n)));
        }
        for (int i = 0; i < 2; i++) { int k = i; assertEquals(1 + k, MerchantWares.rareLots(n -> k)); }
        MerchantWares.Spot rare = MerchantWares.Spot.read(new MerchantWares.Spot("minecraft:saddle", 1, 6, 1, true).write());
        assertTrue(rare.rare());
        assertFalse(MerchantWares.Spot.read("minecraft:bread;6;1;3").rare());
    }

    @Test
    void booksCostMoreForStrongerEnchantments() {
        assertEquals(8, MerchantWares.bookPrice(new int[] {1}, 6), "a level I book: 5 + 3");
        assertEquals(20, MerchantWares.bookPrice(new int[] {3, 2}, 6), "Sharpness III and Unbreaking II");
        assertEquals(64, MerchantWares.bookPrice(new int[] {5, 5, 5, 5, 5}, 6), "never over a stack");
        assertEquals(6, MerchantWares.bookPrice(new int[] {}, 6), "no enchantment: the plain price");
    }

    @Test
    void theLargesGoodsArePricedByThePiece() {
        assertEquals(9, MerchantWares.price(MerchantKind.LARGE, 24, 1, 64), "a diamond: a quarter of 24, half again");
        assertEquals(3, MerchantWares.price(MerchantKind.LARGE, 7, 1, 64), "a gold ingot");
        assertEquals(6, MerchantWares.price(MerchantKind.LARGE, 4, 1, 1), "a book never stacks: its whole price");
        assertEquals(1, MerchantWares.price(MerchantKind.MID, 24, 1, 64), "the Mid's rule is unchanged");
        assertEquals(8, MerchantWares.lotSize(MerchantKind.MINI, 64));
        assertEquals(1, MerchantWares.lotSize(MerchantKind.MINI, 1));
        assertEquals(1, MerchantWares.lotSize(MerchantKind.LARGE, 64));
    }

    @Test
    void spotsRoundTrip() {
        List<String> ids = List.of("minecraft:bread", "", "minecraft:string");
        assertEquals(ids, MerchantWares.decode(MerchantWares.encode(ids)));
        assertTrue(MerchantWares.decode("").isEmpty());
    }
}
