package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which empty plots count as waiting to be planted. One that waits keeps every field from growing. */
class SowableCropsTest {
    private static final List<String> CROPS = List.of("wheat", "potato", "carrot");

    @Test
    void aPlotWaitsWhenThereIsSeedForItsCrop() {
        assertTrue(new SowableCrops<>(CROPS, Set.of("potato")::contains).plotWaits("potato"));
    }

    /** One gap in a potato field, in a village without a potato, stopped every field from growing. */
    @Test
    void aPlotNobodyHasSeedForDoesNotWait() {
        assertFalse(new SowableCrops<>(CROPS, Set.of("wheat")::contains).plotWaits("potato"));
    }

    @Test
    void aPlotWithoutACropWaitsWhenThereIsAnySeed() {
        assertTrue(new SowableCrops<>(CROPS, Set.of("carrot")::contains).plotWaits(null));
        assertFalse(new SowableCrops<>(CROPS, crop -> false).plotWaits(null));
    }

    /** The question opens the village's chests, so a big field must not ask it for every plot. */
    @Test
    void eachCropIsAskedOnce() {
        List<String> asked = new ArrayList<>();
        SowableCrops<String> crops = new SowableCrops<>(CROPS, crop -> {
            asked.add(crop);
            return false;
        });
        for (int plot = 0; plot < 50; plot++) {
            crops.plotWaits("potato");
            crops.plotWaits(null);
        }
        assertEquals(Set.copyOf(CROPS), Set.copyOf(asked));
        assertEquals(CROPS.size(), asked.size());
    }
}
