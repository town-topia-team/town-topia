package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoilMixTest {

    @Test
    void soilDesertIsSand() {
        assertEquals(SoilMix.Soil.SAND, SoilMix.pick(SoilMix.Land.DESERT, 1, 0.5));
        assertEquals(SoilMix.Soil.RED_SAND, SoilMix.pick(SoilMix.Land.BADLANDS, 1, 0.5));
    }

    @Test
    void soilPlainDeepHasClay() {
        int clay = 0;
        for (int i = 0; i < 1000; i++) {
            if (SoilMix.pick(SoilMix.Land.PLAIN, 8, i / 1000.0) == SoilMix.Soil.CLAY) clay++;
        }
        assertTrue(clay >= 400);
    }

    @Test
    void stoneIsTheLandsOwn() {
        assertEquals(SoilMix.Soil.STONE, SoilMix.stone(SoilMix.Land.SWAMP, false));
        assertEquals(SoilMix.Soil.SANDSTONE, SoilMix.stone(SoilMix.Land.DESERT, false));
        assertEquals(SoilMix.Soil.RED_SANDSTONE, SoilMix.stone(SoilMix.Land.BADLANDS, false));
        assertEquals(SoilMix.Soil.DEEPSLATE, SoilMix.stone(SoilMix.Land.DESERT, true));
        assertEquals(5, RelicHunterBalance.DIG_LIMIT - SoilMix.STONE_DEPTH + 1);
    }

    @Test
    void topOfRangeStaysInTable() {
        for (SoilMix.Land land : SoilMix.Land.values()) {
            for (int depth : new int[] {1, 5, 12}) {
                SoilMix.pick(land, depth, 0.999999); // no exception, always a soil
            }
        }
    }
}
