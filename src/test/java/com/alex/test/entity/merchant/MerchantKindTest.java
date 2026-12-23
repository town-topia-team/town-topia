package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MerchantKindTest {

    @Test
    void animSpeedFollowsGround() {
        assertEquals(MerchantKind.MAX_ANIM_SPEED, MerchantKind.MID.animSpeed(1.8 * MerchantKind.GLIDE), 1e-9);
        assertEquals(0.8, MerchantKind.MID.animSpeed(0.8 * 1.8 * MerchantKind.GLIDE), 1e-9);
        assertEquals(0.6, MerchantKind.MID.animSpeed(0.2), 1e-9);   // shuffling, never frozen mid-step
        assertEquals(MerchantKind.MAX_ANIM_SPEED, MerchantKind.MINI.animSpeed(9.0), 1e-9);  // clamped: slower than the clip was made
    }

    @Test
    void midBriskestMiniKeepsUp() {   // user 12-07: the Mini walked "way slower" than the other two
        assertTrue(MerchantKind.LARGE.walkSpeed() < MerchantKind.MID.walkSpeed());
        assertTrue(MerchantKind.MINI.walkSpeed() >= MerchantKind.LARGE.walkSpeed());
    }

    @Test
    void everyFigureFitsThroughADoor() {   // 12-07 film: the Mini's 2.2 box never found a path through a door
        for (MerchantKind k : MerchantKind.values())
            assertTrue(k.boxHeight() < 2.0F, k + " box " + k.boxHeight() + " is not under a door's 2 blocks");
    }

    @Test
    void byEntityPathMapsAllThree() {
        assertEquals(MerchantKind.MINI, MerchantKind.byEntityPath("mini_merchant_preview"));
        assertEquals(MerchantKind.MID, MerchantKind.byEntityPath("mid_merchant_preview"));
        assertEquals(MerchantKind.LARGE, MerchantKind.byEntityPath("large_merchant_preview"));
        assertThrows(IllegalArgumentException.class, () -> MerchantKind.byEntityPath("villager"));
    }

    @Test
    void modelNamesAreTheAssetNames() {
        assertEquals("mini_merchant", MerchantKind.MINI.model());
        assertEquals("large_merchant", MerchantKind.LARGE.model());
    }

    @Test
    void footprintsMatchTheSpec() {
        assertArrayEquals(new int[] {1, 1}, MerchantKind.MINI.footprint());
        assertArrayEquals(new int[] {2, 1}, MerchantKind.MID.footprint());
        assertArrayEquals(new int[] {3, 2}, MerchantKind.LARGE.footprint());
    }

    @Test
    void beatsAreEachMerchantsOwn() {
        assertEquals(List.of("beat_hitch", "beat_stumble"), MerchantKind.MINI.walkBeats());
        assertEquals(List.of("beat_twirl", "beat_hat"), MerchantKind.MID.walkBeats());
        assertEquals(List.of("beat_watch", "beat_monocle"), MerchantKind.LARGE.walkBeats());
        assertEquals(List.of(), MerchantKind.MINI.tradeBeats());
        assertEquals(List.of("trade_wave"), MerchantKind.MID.tradeBeats());
        assertEquals(List.of("trade_polish"), MerchantKind.LARGE.tradeBeats());
    }

    @Test
    void everyClipNameIsListed() {
        assertTrue(MerchantKind.LARGE.clips().containsAll(List.of("idle", "walk", "walk_free", "idle_free", "trade_idle",
                "sign_up", "sign_down", "unpack_full", "pack_up_smaller", "held_smallest", "pack_down", "pick_up",
                "held_pack_down", "beat_watch", "beat_monocle", "trade_polish")));
        assertTrue(MerchantKind.MID.clips().containsAll(List.of("unpack_smallest_hang", "held_smallest_lean")));
        assertFalse(MerchantKind.MID.clips().contains("unpack_smallest"), "the Mid's smallest is always a variant");
        assertTrue(MerchantKind.MINI.clips().containsAll(List.of("sit_down", "get_up")));
        assertFalse(MerchantKind.MID.clips().contains("sit_down"));
        assertFalse(MerchantKind.MINI.clips().contains("unpack"), "the old single unpack is gone");
    }

    @Test
    void everyAnswerToASellerIsListed() {
        for (MerchantTalk talk : MerchantTalk.values()) {
            for (MerchantKind k : MerchantKind.values()) assertTrue(k.clips().contains(talk.clip()), k + " " + talk);
            String standing = talk.clip() + "_stand";
            assertTrue(MerchantKind.MINI.clips().contains(standing), "the Mini on his feet: " + standing);
            assertFalse(MerchantKind.MID.clips().contains(standing), "only the Mini sits");
            assertFalse(MerchantKind.LARGE.clips().contains(standing), "only the Mini sits");
        }
    }

    @Test
    void signAndRiseTicks() {
        for (MerchantKind k : MerchantKind.values()) assertEquals(30, k.signTicks());
        assertEquals(16, MerchantKind.MINI.riseTicks());
        assertEquals(0, MerchantKind.LARGE.riseTicks());
    }
}
