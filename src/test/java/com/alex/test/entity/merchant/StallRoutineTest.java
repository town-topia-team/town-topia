package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.alex.test.entity.merchant.StallRoutine.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class StallRoutineTest {

    static final int UNPACK_T = 90, PACK_T = 80;

    /** Ticks until the phase changes (at most {@code max}), with the given inputs. */
    static int run(StallRoutine r, MerchantKind k, boolean arrived, boolean near, int max) {
        StallRoutine.Phase from = r.phase();
        for (int t = 1; t <= max; t++) {
            r.tick(arrived, near, k, UNPACK_T, PACK_T);
            if (r.phase() != from) return t;
        }
        return -1;
    }

    @Test
    void newRoutineIsPacked() {
        StallRoutine r = new StallRoutine();
        assertEquals(NONE, r.phase());
        assertFalse(r.goodsOut());
    }

    @Test
    void fullRoundWithSign() {
        MerchantKind k = MerchantKind.MID;
        StallRoutine r = new StallRoutine();
        r.start(true, false);
        List<StallRoutine.Phase> seen = new ArrayList<>(List.of(r.phase()));
        for (int i = 0; i < 2000 && r.phase() != NONE; i++) {
            if (r.phase() == TRADING && r.ticksInPhase() == 5) {
                assertTrue(r.command());
                seen.add(r.phase());
            }
            r.tick(true, true, k, UNPACK_T, PACK_T);
            if (seen.get(seen.size() - 1) != r.phase()) seen.add(r.phase());
        }
        assertEquals(List.of(TO_SIGN, SIGN_UP, WALK_IN, UNPACK, TRADING, CLOSING, PACK_UP, TO_SIGN_DOWN, SIGN_DOWN,
                WALK_OFF, NONE), seen);
    }

    @Test
    void onlyHisWaysToHisSpotsWaitForATalk() {
        for (StallRoutine.Phase p : StallRoutine.Phase.values())
            assertEquals(List.of(TO_SIGN, WALK_IN, RETURN).contains(p), StallRoutine.waitsForTalk(p), p.toString());
    }

    @Test
    void closingBeginsAsHeGetsUpToItAndLastsUntilHeIsGone() {
        for (boolean seated : new boolean[] {true, false}) {
            StallRoutine r = new StallRoutine();
            assertFalse(r.closing());
            r.start(true, seated);
            boolean told = false;
            for (int i = 0; i < 2000 && r.phase() != NONE; i++) {
                assertEquals(told, r.closing(), r.phase() + ", tick " + i);
                if (r.phase() == TRADING && r.ticksInPhase() == 5) told = r.command();
                assertEquals(told, r.closing(), "told in " + r.phase());
                r.tick(true, true, MerchantKind.MINI, UNPACK_T, PACK_T);
                if (r.phase() == NONE) told = false;
            }
            assertEquals(NONE, r.phase());
            assertFalse(r.closing());
        }
    }

    @Test
    void gettingUpForAStrollIsNotClosing() {
        StallRoutine r = new StallRoutine();
        r.start(false, true);
        for (int i = 0; i < 1000 && r.phase() != RISE; i++) r.tick(true, false, MerchantKind.MINI, UNPACK_T, PACK_T);
        assertEquals(RISE, r.phase());
        assertFalse(r.closing());
        assertTrue(r.command());
        assertTrue(r.closing(), "told to close while he gets up");
    }

    @Test
    void phaseLengths() {
        MerchantKind k = MerchantKind.LARGE;
        StallRoutine r = new StallRoutine();
        r.start(true, false);
        assertEquals(1, run(r, k, true, true, 10));                  // TO_SIGN
        assertEquals(k.signTicks(), run(r, k, true, true, 100));     // SIGN_UP
        assertEquals(1, run(r, k, true, true, 10));                  // WALK_IN
        assertEquals(UNPACK_T, run(r, k, true, true, 500));          // UNPACK
        assertEquals(TRADING, r.phase());
        assertTrue(r.goodsOut());
    }

    @Test
    void noSignSkipsSignPhases() {
        StallRoutine r = new StallRoutine();
        r.start(false, false);
        assertEquals(WALK_IN, r.phase());
    }

    static StallRoutine trading(MerchantKind k, boolean seated) {
        StallRoutine r = new StallRoutine();
        r.start(false, seated);
        run(r, k, true, true, 10);
        run(r, k, true, true, 500);
        assertEquals(TRADING, r.phase());
        return r;
    }

    @Test
    void nobodyNearStartsAWander() {
        StallRoutine r = trading(MerchantKind.MID, false);
        assertEquals(StallRoutine.IDLE_BEFORE_WANDER, run(r, MerchantKind.MID, true, false, 1000));
        assertEquals(WANDER, r.phase());
        assertTrue(r.goodsOut());
    }

    @Test
    void someoneNearCallsHimBack() {
        StallRoutine r = trading(MerchantKind.MID, false);
        run(r, MerchantKind.MID, true, false, 1000);
        assertEquals(-1, run(r, MerchantKind.MID, true, false, 500), "wanders while nobody comes");
        assertEquals(1, run(r, MerchantKind.MID, false, true, 10));
        assertEquals(RETURN, r.phase());
        assertEquals(1, run(r, MerchantKind.MID, true, true, 10));
        assertEquals(TRADING, r.phase());
    }

    @Test
    void someoneNearKeepsHimTrading() {
        StallRoutine r = trading(MerchantKind.MID, false);
        assertEquals(-1, run(r, MerchantKind.MID, true, true, 1000));
    }

    @Test
    void miniRisesBeforeLeaving() {
        StallRoutine r = trading(MerchantKind.MINI, true);
        run(r, MerchantKind.MINI, true, false, 1000);
        assertEquals(RISE, r.phase());
        assertEquals(MerchantKind.MINI.riseTicks(), run(r, MerchantKind.MINI, true, false, 100));
        assertEquals(WANDER, r.phase());
        assertEquals(0, MerchantKind.MID.riseTicks());
        StallRoutine unseated = trading(MerchantKind.MINI, false);
        run(unseated, MerchantKind.MINI, true, false, 1000);
        assertEquals(WANDER, unseated.phase(), "the fallback trades standing: nothing to rise from");
    }

    @Test
    void commandFromWanderCloses() {
        StallRoutine r = trading(MerchantKind.LARGE, false);
        run(r, MerchantKind.LARGE, true, false, 1000);
        assertEquals(WANDER, r.phase());
        assertTrue(r.command());
        assertEquals(CLOSING, r.phase());
        assertTrue(r.goodsOut());
        assertFalse(r.command(), "already closing");
        assertEquals(1, run(r, MerchantKind.LARGE, true, false, 10));
        assertEquals(PACK_UP, r.phase());
        assertEquals(PACK_T, run(r, MerchantKind.LARGE, true, false, 500));
        assertEquals(WALK_OFF, r.phase());
    }

    @Test
    void seatedCommandRisesFirst() {
        StallRoutine r = trading(MerchantKind.MINI, true);
        assertTrue(r.command());
        assertEquals(RISE, r.phase());
        run(r, MerchantKind.MINI, true, true, 100);
        assertEquals(CLOSING, r.phase());
    }

    @Test
    void nothingToCommandOutsideTheStall() {
        StallRoutine r = new StallRoutine();
        assertFalse(r.command());
        r.start(true, true);
        assertFalse(r.command());
    }

    @Test
    void returnGivesUpAfterTimeLimit() {
        StallRoutine r = trading(MerchantKind.MID, false);
        run(r, MerchantKind.MID, true, false, 1000);
        run(r, MerchantKind.MID, false, true, 10);
        assertEquals(RETURN, r.phase());
        assertEquals(StallRoutine.WALK_LIMIT_TICKS, run(r, MerchantKind.MID, false, true, 1000));
        assertEquals(TRADING, r.phase(), "trades from where he got to");
    }

    @Test
    void walksGiveUpAfterTimeLimit() {
        StallRoutine r = new StallRoutine();
        r.start(true, false);
        assertEquals(StallRoutine.WALK_LIMIT_TICKS, run(r, MerchantKind.MINI, false, false, 1000));
        run(r, MerchantKind.MINI, false, false, 100);
        assertEquals(WALK_IN, r.phase());
        assertEquals(StallRoutine.WALK_LIMIT_TICKS, run(r, MerchantKind.MINI, false, false, 1000));
        assertEquals(UNPACK, r.phase());
    }

    @Test
    void stepsThatActClearAnyBeat() {
        // review 12-07: a stumble or a trade wave still playing hid the sign clip, or slid him into his stroll
        for (StallRoutine.Phase p : new StallRoutine.Phase[] {SIGN_UP, SIGN_DOWN, UNPACK, PACK_UP, RISE, WANDER})
            assertTrue(StallRoutine.clearsBeats(p), p.toString());
        for (StallRoutine.Phase p : new StallRoutine.Phase[] {NONE, TO_SIGN, WALK_IN, TRADING, RETURN, CLOSING, WALK_OFF})
            assertFalse(StallRoutine.clearsBeats(p), p.toString());
    }
}

