package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.BlankField.Crop;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BlankFieldTest {
    private static String choose(int plots, Crop... crops) {
        return BlankField.choose(List.of(crops), plots);
    }

    @Test
    void whatIsOrderedGoesFirst() {
        assertEquals("wheat", choose(20, new Crop("carrot", 0, true, 0, 64), new Crop("wheat", 5, true, 300, 64)));
    }

    @Test
    void elseTheFoodTheVillageHasLeastOf() {
        assertEquals("potato", choose(20, new Crop("carrot", 0, true, 80, 64), new Crop("potato", 0, true, 10, 64),
                new Crop("flax", 0, false, 0, 64)));
    }

    @Test
    void onlyWithSeedForHalfTheFieldAndEightAtLeast() {
        assertEquals("carrot", choose(40, new Crop("beetroot", 0, true, 0, 19), new Crop("carrot", 0, true, 80, 20)));
        assertEquals("carrot", choose(10, new Crop("beetroot", 0, true, 0, 7), new Crop("carrot", 0, true, 80, 8)));
        assertEquals("beetroot", choose(4, new Crop("beetroot", 0, true, 0, 4), new Crop("carrot", 0, true, 80, 64)));
    }

    @Test
    void withTooLittleOfEverythingTheOneWithMostSeed() {
        assertEquals("carrot", choose(80, new Crop("beetroot", 0, true, 0, 2), new Crop("carrot", 0, true, 80, 5)));
    }

    @Test
    void withoutAnySeedNothing() {
        assertNull(choose(20, new Crop("wheat", 9, true, 0, 0)));
        assertNull(choose(20));
    }

    @Test
    void equalCasesAlwaysFallTheSameWay() {
        assertEquals("carrot", choose(20, new Crop("potato", 0, true, 5, 64), new Crop("carrot", 0, true, 5, 64)));
    }
}
