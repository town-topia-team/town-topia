package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pieces of the old golem in the ground. */
class AncientFindsTest {

    @Test
    void onlyFromFourBlocksDeep() {
        assertFalse(AncientFinds.isDeepEnough(3));
        assertTrue(AncientFinds.isDeepEnough(4));
    }

    @Test
    void oneInTwoHundredAndFortyAndSureAtFourHundredAndTwenty() {
        assertTrue(AncientFinds.turnsUp(1, 0.0));
        assertTrue(AncientFinds.turnsUp(1, 1.0 / 240 - 1e-9));
        assertFalse(AncientFinds.turnsUp(1, 1.0 / 240));
        assertFalse(AncientFinds.turnsUp(419, 0.999));
        assertTrue(AncientFinds.turnsUp(420, 0.999));
    }

    /** Whatever the order, the five are five different ones, and then there is nothing left. */
    @Test
    void everyPieceOnce() {
        Random random = new Random(7);
        for (int run = 0; run < 500; run++) {
            int have = 0;
            EnumSet<GolemPart> got = EnumSet.noneOf(GolemPart.class);
            for (int i = 0; i < 5; i++) {
                GolemPart part = AncientFinds.which(have, random.nextDouble());
                assertTrue(got.add(part));
                have |= AncientFinds.bit(part);
                assertEquals(i + 1, AncientFinds.count(have));
            }
            assertEquals(AncientFinds.ALL, have);
            assertEquals(EnumSet.copyOf(GolemKind.IRON.parts), got);
            assertNull(AncientFinds.which(have, random.nextDouble()));
        }
    }
}
