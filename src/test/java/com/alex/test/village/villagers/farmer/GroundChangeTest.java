package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.GroundChange.Ground;
import org.junit.jupiter.api.Test;

import static com.alex.test.village.villagers.farmer.GroundChange.Ground.CLEAR;
import static com.alex.test.village.villagers.farmer.GroundChange.Ground.HOED;
import static com.alex.test.village.villagers.farmer.GroundChange.Ground.OTHER;
import static com.alex.test.village.villagers.farmer.GroundChange.Ground.PLANT;
import static com.alex.test.village.villagers.farmer.GroundChange.Ground.SOIL;
import static com.alex.test.village.villagers.farmer.GroundChange.Ground.WATER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Which of the thousands of block changes in a village are news to a farmer. */
class GroundChangeTest {

    /** Grass spreading over dirt, one stone for another, tall grass for air: the field is as it was. */
    @Test
    void oneThingForAnotherOfItsKindIsNoNews() {
        for (Ground ground : Ground.values()) assertNull(GroundChange.between(ground, ground, true), ground.name());
    }

    @Test
    void anotherCropOnTheSameSpotIsNews() {
        assertEquals(GroundChange.PLANTS, GroundChange.between(PLANT, PLANT, false));
    }

    /** Trampled by a cow, dried out, blown off, sown by a machine. */
    @Test
    void aCropOrHoedSoilThatComesOrGoesConcernsItsOwnField() {
        assertEquals(GroundChange.PLANTS, GroundChange.between(HOED, SOIL, false));
        assertEquals(GroundChange.PLANTS, GroundChange.between(SOIL, HOED, false));
        assertEquals(GroundChange.PLANTS, GroundChange.between(PLANT, CLEAR, false));
        assertEquals(GroundChange.PLANTS, GroundChange.between(CLEAR, PLANT, false));
    }

    /** A bucket poured or filled, ice, a sponge: every other thing may have stood there. */
    @Test
    void waterThatComesOrGoesIsAlwaysWater() {
        for (Ground ground : Ground.values()) {
            if (ground == WATER) continue;
            assertEquals(GroundChange.WATER, GroundChange.between(ground, WATER, false), ground.name());
            assertEquals(GroundChange.WATER, GroundChange.between(WATER, ground, false), ground.name());
        }
    }

    /** A fence, a path, a carpet, a hole: soil can be blocked by it or come free. */
    @Test
    void whatIsBuiltOrDugCanChangeWhereAFieldMayGrow() {
        assertEquals(GroundChange.BUILT, GroundChange.between(CLEAR, OTHER, false));
        assertEquals(GroundChange.BUILT, GroundChange.between(OTHER, CLEAR, false));
        assertEquals(GroundChange.BUILT, GroundChange.between(SOIL, OTHER, false));
        assertEquals(GroundChange.BUILT, GroundChange.between(HOED, OTHER, false));
        assertEquals(GroundChange.BUILT, GroundChange.between(PLANT, OTHER, false));
        assertEquals(GroundChange.BUILT, GroundChange.between(SOIL, CLEAR, false));
        assertEquals(GroundChange.BUILT, GroundChange.between(HOED, CLEAR, false));
    }
}
