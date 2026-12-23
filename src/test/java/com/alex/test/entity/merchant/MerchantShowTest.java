package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import static com.alex.test.entity.merchant.StallRoutine.Phase.*;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;

import static org.junit.jupiter.api.Assertions.*;

class MerchantShowTest {

    static final MerchantKind MID = MerchantKind.MID;

    @Test
    void nothingShowsPackedUp() {
        assertFalse(MerchantShow.visible("x_rug_flat1", NONE, null, MID, null));
        assertFalse(MerchantShow.visible("x_lid_one", WALK_IN, null, MerchantKind.LARGE, null));
        assertFalse(MerchantShow.visible("x_blanket_flat", WALK_OFF, "beat_hitch", MerchantKind.MINI, null));
        assertTrue(MerchantShow.visible("head", NONE, null, MID, null));
        assertTrue(MerchantShow.visible("pack_trunk", NONE, null, MID, null));
        assertTrue(MerchantShow.visible("pack_trunk", SIGN_UP, null, MID, null));
    }

    @Test
    void piecesShowWhileHeHandlesThem() {
        for (StallRoutine.Phase p : new StallRoutine.Phase[] {UNPACK, PACK_UP}) {
            assertTrue(MerchantShow.visible("x_spot_1", p, null, MID, null), p.toString());
            assertTrue(MerchantShow.visible("pack_trunk", p, null, MID, null), p.toString());
        }
    }

    @Test
    void piecesLeaveHimWhileGoodsAreOut() {
        for (StallRoutine.Phase p : new StallRoutine.Phase[] {TRADING, RISE, WANDER, RETURN, CLOSING}) {
            assertFalse(MerchantShow.visible("x_spot_1", p, null, MID, null), p.toString());
            assertFalse(MerchantShow.visible("pack_trunk", p, null, MID, null), p.toString());
            assertFalse(MerchantShow.visible("third chest", p, null, MerchantKind.LARGE, null), p.toString());
            assertTrue(MerchantShow.visible("head", p, null, MID, null), p.toString());
            assertTrue(MerchantShow.visible("cane", p, null, MID, null), p.toString());
        }
    }

    @Test
    void displayDrawsOnlyPieces() {
        assertTrue(MerchantShow.onDisplay("pack_trunk", MID, null));
        assertTrue(MerchantShow.onDisplay("x_rug_flat1", MID, null));
        assertTrue(MerchantShow.onDisplay("chest two", MerchantKind.LARGE, null));
        assertFalse(MerchantShow.onDisplay("head", MID, null));
        assertFalse(MerchantShow.onDisplay("x_watch", MerchantKind.LARGE, null));
        assertFalse(MerchantShow.onDisplay("pack_trunk", MerchantKind.MINI, null), "the Mini has no trunk");
    }

    @Test
    void piecesThatStayRideOnHim() {
        StallLayout smaller = StallLayouts.of(MID).get(1);
        assertTrue(MerchantShow.visible("pack_rug2", WANDER, null, MID, smaller), "the second rug stays on his back");
        assertFalse(MerchantShow.onDisplay("pack_rug2", MID, smaller));
        assertFalse(MerchantShow.visible("pack_rug1", WANDER, null, MID, smaller));
        assertTrue(MerchantShow.onDisplay("pack_rug1", MID, smaller));
        assertTrue(MerchantShow.visible("pack_trunk", TRADING, null, MID, StallLayouts.FALLBACK), "fallback: all on him");
        assertFalse(MerchantShow.visible("x_spot_1", TRADING, null, MID, StallLayouts.FALLBACK));
        assertFalse(MerchantShow.onDisplay("pack_trunk", MID, StallLayouts.FALLBACK));
    }

    @Test
    void partsOfAPieceGoWithIt() {
        // the Mini's box sides (bone6) and the Large's chest bodies and goods hang under their pieces
        assertTrue(MerchantShow.onDisplay("bone6", MerchantKind.MINI, null), "the box's sides lie on the display");
        assertFalse(MerchantShow.visible("bone6", WANDER, null, MerchantKind.MINI, null));
        assertTrue(MerchantShow.visible("bone6", UNPACK, null, MerchantKind.MINI, null));
        for (String part : new String[] {"bone7", "bone8", "goods_turn", "bone9"}) {
            assertTrue(MerchantShow.onDisplay(part, MerchantKind.LARGE, null), part);
            assertFalse(MerchantShow.visible(part, TRADING, null, MerchantKind.LARGE, null), part);
        }
        StallLayout smaller = StallLayouts.of(MerchantKind.LARGE).get(1);
        assertTrue(MerchantShow.visible("bone8", WANDER, null, MerchantKind.LARGE, smaller), "third chest stays on him");
        assertFalse(MerchantShow.onDisplay("bone8", MerchantKind.LARGE, smaller));
        assertFalse(MerchantShow.onDisplay("bone6", MID, null), "not a Mid part");
    }

    @Test
    void trunkStrapsLeaveWithTheTrunk() {
        assertTrue(MerchantShow.visible("straps for chest", NONE, null, MID, null));
        assertTrue(MerchantShow.visible("straps for chest", UNPACK, null, MID, null), "his clip hides them as the trunk goes");
        for (StallRoutine.Phase p : new StallRoutine.Phase[] {TRADING, WANDER, RETURN, CLOSING})
            assertFalse(MerchantShow.visible("straps for chest", p, null, MID, StallLayouts.of(MID).get(0)), p.toString());
        assertTrue(MerchantShow.visible("straps for chest", TRADING, null, MID, StallLayouts.FALLBACK), "trunk still on him");
        assertFalse(MerchantShow.onDisplay("straps for chest", MID, null), "no straps lying where his back was");
    }

    @Test
    void emptyPackFrameLeavesWithTheLastPiece() {
        // user 12-07: "the backpack straps are remaining" once everything was set out
        StallLayout midFull = StallLayouts.of(MID).get(0), midSmaller = StallLayouts.of(MID).get(1);
        assertFalse(MerchantShow.visible("pack_frame", WANDER, null, MID, midFull));
        assertFalse(MerchantShow.visible("pack_frame", TRADING, null,
                MerchantKind.MINI, StallLayouts.of(MerchantKind.MINI).get(0)));
        assertFalse(MerchantShow.visible("pack_frame", RETURN, null, MerchantKind.LARGE, StallLayouts.of(MerchantKind.LARGE).get(0)));
        assertTrue(MerchantShow.visible("pack_frame", WANDER, null, MID, midSmaller), "the second rug still hangs on it");
        assertTrue(MerchantShow.visible("pack_frame", TRADING, null, MerchantKind.LARGE, StallLayouts.of(MerchantKind.LARGE).get(1)));
        assertTrue(MerchantShow.visible("pack_frame", TRADING, null, MID, StallLayouts.FALLBACK));
        assertTrue(MerchantShow.visible("pack_frame", NONE, null, MID, null));
        assertTrue(MerchantShow.visible("pack_frame", PACK_UP, null, MID, midFull), "his clip brings it back");
        assertFalse(MerchantShow.onDisplay("pack_frame", MID, midFull));
        assertTrue(MerchantShow.visible("backpack", WANDER, null, MID, midFull), "the bone the pieces hang from stays");
    }

    @Test
    void watchOnlyInItsBeat() {
        assertTrue(MerchantShow.visible("x_watch", NONE, "beat_watch", MerchantKind.LARGE, null));
        assertFalse(MerchantShow.visible("x_watch", NONE, "beat_monocle", MerchantKind.LARGE, null));
        assertFalse(MerchantShow.visible("x_watch", TRADING, null, MerchantKind.LARGE, null));
        // the coin: in his hand only while he flips it, never on the stall display (12-19)
        assertTrue(MerchantShow.visible("x_coin", TRADING, "beat_coin_win", MerchantKind.LARGE, null));
        assertTrue(MerchantShow.visible("x_coin", TRADING, "beat_coin_lose", MerchantKind.LARGE, null));
        assertFalse(MerchantShow.visible("x_coin", UNPACK, null, MerchantKind.LARGE, null));
        assertFalse(MerchantShow.onDisplay("x_coin", MerchantKind.LARGE, null));
    }
}
