package com.alex.test.village.golem.copper;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CopperPatinaTest {

    private static final int STEP = CopperPatina.STEP_TICKS;

    @Test
    void goesGreenStepByStepAndThenFreezes() {
        CopperPatina one = new CopperPatina(0.5);
        for (CopperAge next : new CopperAge[]{CopperAge.EXPOSED, CopperAge.WEATHERED, CopperAge.OXIDIZED}) {
            assertEquals(CopperPatina.Change.NONE, one.pass(STEP - 1, 0.5));
            assertEquals(CopperPatina.Change.GREENER, one.pass(1, 0.5));
            assertEquals(next, one.age());
        }
        assertEquals(CopperPatina.Change.FROZE, one.pass(STEP, 0.5));
        assertTrue(one.frozen());
        assertEquals(CopperPatina.Change.NONE, one.pass(STEP * 5, 0.5));
    }

    @Test
    void neverTwoStepsAtOnceAndNeverFarFromTenDays() {
        for (double chance : new double[]{0, 0.3, 1}) {
            CopperPatina one = new CopperPatina(chance);
            assertTrue(one.left() >= STEP * 0.9 - 1 && one.left() <= STEP * 1.1 + 1);
        }
        CopperPatina one = new CopperPatina(0.5);
        one.pass(STEP * 4, 0.5);
        assertEquals(CopperAge.EXPOSED, one.age());
    }

    @Test
    void anAxeTakesTheWaxFirstThenOneStepAndWakesAFrozenOne() {
        CopperPatina one = new CopperPatina(0.5);
        one.load(3, 100, true, true);
        assertTrue(one.scrape(0.5));
        assertFalse(one.waxed());
        assertTrue(one.frozen(), "only the wax came off");
        assertTrue(one.scrape(0.5));
        assertFalse(one.frozen());
        assertEquals(CopperAge.WEATHERED, one.age());
        one.scrape(0.5);
        one.scrape(0.5);
        assertEquals(CopperAge.COPPER, one.age());
        assertFalse(one.scrape(0.5));
    }

    @Test
    void honeycombStopsTheGreen() {
        CopperPatina one = new CopperPatina(0.5);
        assertTrue(one.wax());
        assertFalse(one.wax());
        assertEquals(CopperPatina.Change.NONE, one.pass(STEP * 9, 0.5));
        assertEquals(CopperAge.COPPER, one.age());
    }

    @Test
    void nonsenseFromASaveDoesNoHarm() {
        CopperPatina one = new CopperPatina(0.5);
        one.load(77, -5, false, false);
        assertEquals(CopperAge.OXIDIZED, one.age());
        assertTrue(one.left() >= 1);
        one.load(0, Integer.MAX_VALUE, false, false);
        assertTrue(one.left() <= STEP * 1.1 + 1);
    }

    @Test
    void eachStepIsATenthSlower() {
        assertEquals(1.0, CopperAge.COPPER.pace(), 1e-9);
        assertEquals(0.7, CopperAge.OXIDIZED.pace(), 1e-9);
        assertFalse(CopperAge.EXPOSED.isStiff());
        assertTrue(CopperAge.WEATHERED.isStiff());
    }
}
