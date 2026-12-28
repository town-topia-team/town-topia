package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ChairWayTest {

    @Test
    void everyTileRoundAChairHasItsWay() {
        for (boolean child : new boolean[]{false, true}) {
            double forward = child ? ChairWay.FORWARD_CHILD : ChairWay.FORWARD;
            assertEquals(ChairWay.FRONT, ChairWay.from(0, 1 - forward, child, true, true));
            assertEquals(ChairWay.RIGHT, ChairWay.from(1, -forward, child, true, true));
            assertEquals(ChairWay.LEFT, ChairWay.from(-1, -forward, child, true, true));
            assertEquals(ChairWay.BACK_RIGHT, ChairWay.from(0, -1 - forward, child, true, true));
        }
    }

    @Test
    void behindTheChairItGoesRoundTheOpenSide() {
        assertEquals(ChairWay.BACK_RIGHT, ChairWay.from(-0.1, -1, false, true, false));
        assertEquals(ChairWay.BACK_LEFT, ChairWay.from(0.1, -1, false, false, true));
        assertEquals(ChairWay.BACK_LEFT, ChairWay.from(-0.1, -1, false, true, true));
    }

    @Test
    void nobodyFarOffSlidesOntoIt() {
        assertNull(ChairWay.from(0, 2, false, true, true));
        assertNull(ChairWay.from(2, 0, false, true, true));
        assertNull(ChairWay.from(0, 0, false, true, true));
    }

    @Test
    void theNumberForTheClientsSaysBoth() {
        Set<Byte> seen = new HashSet<>();
        for (ChairWay way : ChairWay.values()) {
            for (ChairWay.Style style : ChairWay.Style.values()) {
                byte code = way.code(style);
                assertTrue(code > 0 && seen.add(code));
                assertEquals(way, ChairWay.of(code));
                assertEquals(style, ChairWay.styleOf(code));
            }
        }
        assertNull(ChairWay.of((byte) 0));
    }

    @Test
    void theWearyAreAlwaysTiredAndTheRestNever() {
        for (long roll = -9; roll < 9; roll++) {
            assertEquals(ChairWay.Style.TIRED, ChairWay.style(true, roll));
            assertNotEquals(ChairWay.Style.TIRED, ChairWay.style(false, roll));
        }
    }

    @Test
    void onlyTheFrontHasStylesOfItsOwn() {
        assertEquals("chair_down_tired", ChairWay.FRONT.downClip(false, ChairWay.Style.TIRED));
        assertEquals("chair_down_r", ChairWay.RIGHT.downClip(false, ChairWay.Style.TIRED));
        assertEquals("chair_kid_up_f", ChairWay.FRONT.upClip(true, ChairWay.Style.BRISK));
    }

    @Test
    void aQuarterTurnOfTheFigureIsFoundWhateverTheBoneLeansTo() {
        // A leg hanging straight, asked for turned a quarter to the left and bent forward a little.
        double[] turned = EulerForms.quarterLike(0, 0, 0, 0.1, Math.PI / 2, 0);
        assertNotNull(turned);
        assertEquals(Math.PI / 2, turned[1], 1e-6);
        // Leaning forward already: it leans the way it now faces, to its new side.
        double[] leaning = EulerForms.quarterLike(0.3, 0, 0, 0, -Math.PI / 2, 0);
        assertNotNull(leaning);
        assertEquals(-Math.PI / 2, leaning[1], 1e-6);
        assertEquals(0.3, Math.abs(leaning[0]) + Math.abs(leaning[2]), 1e-6);
        assertNull(EulerForms.quarterLike(0.3, 0.1, 0, 0.2, 0.2, 0));
    }
}
