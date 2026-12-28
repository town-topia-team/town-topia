package com.alex.test.village.villagers.cleric.potions;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PotionOrderRulesTest {

    @Test
    void anOrderIsAlwaysWholeBrews() {
        for (int asked = -5; asked < 60; asked++) {
            for (boolean once : new boolean[]{true, false}) {
                int count = PotionOrderRules.count(asked, once, 0);
                assertEquals(0, count % PotionOrderRules.BATCH, "asked " + asked);
                assertTrue(count >= 3 && count <= (once ? 27 : 9), asked + " gives " + count);
            }
        }
        assertEquals(6, PotionOrderRules.count(4, true, 0));
        assertEquals(9, PotionOrderRules.count(3, true, 9), "never fewer than were made already");
        assertEquals(3, PotionOrderRules.count(3, false, 9), "an always order does not care");
    }

    @Test
    void onceMakesThatManyAndStops() {
        assertEquals(2, PotionOrderRules.brews(true, 6, 0, 0));
        assertEquals(1, PotionOrderRules.brews(true, 6, 3, 0), "three taken already");
        assertEquals(0, PotionOrderRules.brews(true, 6, 6, 1));
    }

    @Test
    void alwaysBrewsAgainWhenAWholeBrewIsGone() {
        assertEquals(1, PotionOrderRules.brews(false, 6, 6, 3));
        assertEquals(0, PotionOrderRules.brews(false, 6, 6, 4), "two gone: one more brew would be too many");
        assertEquals(1, PotionOrderRules.brews(false, 3, 30, 0));
        assertEquals(0, PotionOrderRules.brews(false, 3, 3, 9), "more on the shelf than asked for, after the order was made smaller");
    }

    @Test
    void theOwnBeltComesFirst() {
        assertTrue(PotionOrderRules.ownBeltFirst(3, 8));
        assertFalse(PotionOrderRules.ownBeltFirst(4, 8));
        assertTrue(PotionOrderRules.ownBeltFirst(3, 7));
    }

    @Test
    void everyPotionHasItsOwnNameThingAndLevel() {
        Set<String> names = new HashSet<>(), things = new HashSet<>();
        int level = 0;
        for (PotionKind kind : PotionKind.values()) {
            assertTrue(names.add(kind.potion) && things.add(kind.ingredient), kind.name());
            assertTrue(kind.level > level, kind + " in the order of its level");
            level = kind.level;
            assertSame(kind, PotionKind.byId(kind.potion));
        }
        assertNull(PotionKind.byId("poison"));
    }
}
