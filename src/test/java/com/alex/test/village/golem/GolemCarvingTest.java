package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GolemCarvingTest {

    @Test
    void setsAndCarvesOneBlockAfterTheOther() {
        StringBuilder done = new StringBuilder();
        int blocks = 0, shaped = 0;
        for (int i = 0; i < 100; i++) {
            GolemCarving.Next next = GolemCarving.next(GolemKind.IRON, blocks, shaped);
            if (next == GolemCarving.Next.READY) break;
            if (next == GolemCarving.Next.SET_BLOCK) {
                shaped = GolemCarving.afterSetting(GolemKind.IRON, GolemKind.IRON.parts.get(blocks++), shaped);
                done.append('S');
            } else {
                assertEquals(blocks - 1, GolemCarving.at(GolemKind.IRON, shaped).ordinal(), "carves the block that stands on top");
                shaped = GolemCarving.most(GolemKind.IRON, GolemCarving.at(GolemKind.IRON, shaped).ordinal() + 1);
                done.append('C');
            }
        }
        assertEquals("SCSCSCSCSC", done.toString());
        assertEquals(GolemCarving.WHOLE, shaped);
    }

    @Test
    void aGolemThePlayerBuiltOnlyNeedsItsFace() {
        assertEquals(GolemCarving.Next.CARVE, GolemCarving.next(GolemKind.IRON, 5, GolemCarving.builtByHand(GolemKind.IRON)));
        assertEquals(GolemPart.HEAD, GolemCarving.at(GolemKind.IRON, GolemCarving.builtByHand(GolemKind.IRON)));
        assertEquals(GolemCarving.Next.READY, GolemCarving.next(GolemKind.IRON, 5, GolemCarving.WHOLE));
    }

    @Test
    void aBlockThatWasTakenOutIsSetAndCarvedAgain() {
        // The body is gone: only the legs count as standing.
        assertEquals(GolemCarving.Next.SET_BLOCK, GolemCarving.next(GolemKind.IRON, 1, 900));
        int shaped = GolemCarving.afterSetting(GolemKind.IRON, GolemPart.BODY, 900);
        assertEquals(200, shaped);
        assertEquals(GolemPart.BODY, GolemCarving.at(GolemKind.IRON, shaped));
    }

    @Test
    void aBetterSculptorIsFaster() {
        assertEquals(SculptorBalance.MAKE_TICKS_FIRST, Math.round(GolemCarving.WHOLE / GolemCarving.perTick(GolemKind.IRON, 1)));
        assertEquals(SculptorBalance.MAKE_TICKS_BEST, Math.round(GolemCarving.WHOLE / GolemCarving.perTick(GolemKind.IRON, 100)));
        assertTrue(GolemCarving.perTick(GolemKind.IRON, 50) > GolemCarving.perTick(GolemKind.IRON, 10));
    }

    /** What has to stay in storage stays there, also when it is all in blocks. */
    @Test
    void storageKeepsWhatItShould() {
        assertEquals(0, SculptorBalance.ironToTake(2, 0, 16));
        assertEquals(9, SculptorBalance.ironToTake(3, 0, 16));
        assertEquals(49, SculptorBalance.ironToTake(5, 20, 16));
        assertEquals(4, SculptorBalance.ironToTake(1, 11, 16));
        assertEquals(18, SculptorBalance.ironToTake(2, 0, 0));
        assertEquals(0, SculptorBalance.ironToTake(0, 5, 16));
    }
}
