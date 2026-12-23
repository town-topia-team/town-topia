package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.MerchantKind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StallLayoutsTest {

    @Test
    void everyKindHasThreeLayoutsBiggestFirst() {
        for (MerchantKind kind : MerchantKind.values()) {
            List<StallLayout> ls = StallLayouts.of(kind);
            assertEquals(List.of("full", "smaller", "smallest"), ls.stream().map(StallLayout::name).toList(), kind.name());
            for (int i = 1; i < ls.size(); i++)
                assertTrue(ls.get(i).tiles().size() <= ls.get(i - 1).tiles().size(), kind + " biggest first");
            assertFalse(ls.get(0).needsBarrel());
            assertFalse(ls.get(1).needsBarrel());
            assertTrue(ls.get(2).needsBarrel());
        }
        assertFalse(StallLayouts.FALLBACK.needsBarrel());
        assertEquals("pack_down", StallLayouts.FALLBACK.name());
    }

    @Test
    void everyLayoutHoldsItsStandAndNeverTheCounterLine() {
        for (MerchantKind kind : MerchantKind.values())
            for (StallLayout l : StallLayouts.of(kind)) {
                assertTrue(l.has(0, 0), kind + " " + l.name() + " stand");
                assertFalse(l.has(0, 1), kind + " " + l.name() + " barrel");
                assertFalse(l.has(0, 2), kind + " " + l.name() + " customer");
            }
        assertEquals(1, StallLayouts.FALLBACK.tiles().size());
    }

    @Test
    void theTableAsPlanned() {
        assertEquals(3, StallLayouts.of(MerchantKind.MINI).get(0).tiles().size());
        assertTrue(StallLayouts.of(MerchantKind.MINI).get(0).has(-1, 1));
        assertTrue(StallLayouts.of(MerchantKind.MID).get(0).has(0, -1));
        assertEquals(5, StallLayouts.of(MerchantKind.LARGE).get(0).tiles().size());
        assertTrue(StallLayouts.of(MerchantKind.LARGE).get(2).has(1, 0));
    }

    @Test
    void staysAsPlanned() {
        assertFalse(StallLayouts.of(MerchantKind.MID).get(0).stays("pack_rug2"));
        assertTrue(StallLayouts.of(MerchantKind.MID).get(1).stays("pack_rug2"));
        assertTrue(StallLayouts.of(MerchantKind.LARGE).get(1).stays("pack_one"));
        assertTrue(StallLayouts.of(MerchantKind.LARGE).get(1).stays("third chest"));
        assertFalse(StallLayouts.of(MerchantKind.LARGE).get(2).stays("pack_one"));
        assertFalse(StallLayouts.of(MerchantKind.MINI).get(2).stays("pack_box"));
        assertTrue(StallLayouts.FALLBACK.stays("pack_box"), "the fallback keeps his whole pack on");
        assertTrue(StallLayouts.FALLBACK.stays("chest two"));
    }

    @Test
    void midSmallestHasHangAndLean() {
        assertEquals(List.of("hang", "lean"), StallLayouts.of(MerchantKind.MID).get(2).variants());
        assertEquals(List.of(), StallLayouts.of(MerchantKind.MINI).get(2).variants());
    }

    @Test
    void clipNames() {
        StallLayout full = StallLayouts.of(MerchantKind.MID).get(0);
        StallLayout smallest = StallLayouts.of(MerchantKind.MID).get(2);
        StallLayout smaller = StallLayouts.of(MerchantKind.MID).get(1);
        assertEquals("unpack_full", StallLayouts.unpackClip(full, null));
        assertEquals("pack_up_smallest_hang", StallLayouts.packClip(smallest, "hang"));
        assertEquals("held_smaller", StallLayouts.heldClip(smaller, null));
        assertEquals("pack_down", StallLayouts.unpackClip(StallLayouts.FALLBACK, null));
        assertEquals("pick_up", StallLayouts.packClip(StallLayouts.FALLBACK, null));
        assertEquals("held_pack_down", StallLayouts.heldClip(StallLayouts.FALLBACK, null));
    }

    @Test
    void noBlendWhereTheDisplayTakesOver() {
        // review 12-07: a blend into a clip starts it late (the display then appears before his unpack ends) or,
        // into a pack-up, swings his laid-out pieces from his back out to the ground and back
        assertEquals(0, StallLayouts.blendTicks("trade_idle", "pack_up_full", 4));
        assertEquals(0, StallLayouts.blendTicks("idle", "pick_up", 4));
        assertEquals(0, StallLayouts.blendTicks("unpack_full", "trade_idle", 4));
        assertEquals(0, StallLayouts.blendTicks("unpack_smallest_hang", "sit_down", 4));
        assertEquals(0, StallLayouts.blendTicks("pack_down", "idle", 4));
        assertEquals(4, StallLayouts.blendTicks("walk", "unpack_full", 4), "into the unpack: blended, the server waits for it");
        assertEquals(4, StallLayouts.blendTicks("pack_up_full", "walk", 4));
        assertEquals(4, StallLayouts.blendTicks("idle", "walk", 4));
        assertEquals(4, StallLayouts.blendTicks(null, "idle", 4));
    }

    @Test
    void anAnswerToASellerBlendsInEvenRightAfterUnpacking() {
        assertEquals(6, StallLayouts.blendTicks("unpack_full", "talk_greet", 6));
        assertEquals(6, StallLayouts.blendTicks("pack_down", "talk_greet_stand", 6));
        assertEquals(0, StallLayouts.blendTicks("talk_look", "pack_up_full", 4), "into the packing: as ever");
    }
}

