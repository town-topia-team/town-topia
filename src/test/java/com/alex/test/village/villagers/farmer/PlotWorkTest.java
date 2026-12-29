package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.alex.test.village.villagers.farmer.PlotWork.Kind.HOE_AGAIN;
import static com.alex.test.village.villagers.farmer.PlotWork.Kind.HOE_NEW;
import static com.alex.test.village.villagers.farmer.PlotWork.Kind.SOW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlotWorkTest {
    private final PlotWork<Integer, String> work = new PlotWork<>((plot, crop) -> !"melon".equals(crop) || plot % 2 == 0);

    private List<Integer> plots(PlotWork.Kind kind) {
        List<Integer> seen = new ArrayList<>();
        work.visit(kind, crop -> true, seen::add);
        return seen;
    }

    @Test
    void keepsPlotsInTheOrderTheyCame() {
        for (int plot : new int[] {5, 1, 9}) work.add(SOW, plot, "wheat");
        work.add(HOE_NEW, 3, "wheat");
        assertEquals(List.of(5, 1, 9), plots(SOW));
        assertEquals(List.of(3), plots(HOE_NEW));
        assertEquals(List.of(), plots(HOE_AGAIN));
        assertEquals("wheat", work.crop(3));
    }

    @Test
    void aPlotWithoutACropOfItsOwnWaitsForAnySeed() {
        work.add(SOW, 1, null);
        assertTrue(work.has(SOW, 1));
        assertNull(work.crop(1));
        assertEquals(1, work.count(SOW, crop -> crop == null, plot -> true, 10));
        assertEquals(java.util.Collections.singleton(null), work.crops(SOW));
    }

    /** A hoed plot between melons with no free side counted as waiting for ever, and no field in the village grew any more. */
    @Test
    void aMelonPlotWithNoRoomForItsFruitIsNoWork() {
        work.add(SOW, 1, "melon");
        work.add(SOW, 3, "melon");
        assertEquals(0, work.count(SOW, crop -> true, plot -> true, 2));
        assertEquals(Set.of(), work.crops(SOW));
        assertFalse(work.has(SOW, 1));
        assertEquals(Map.of(), work.need(SOW));
        work.add(SOW, 4, "melon");
        assertEquals(1, work.count(SOW, crop -> true, plot -> true, 2));
        assertEquals(Set.of("melon"), work.crops(SOW));
        assertTrue(work.has(SOW, 4));
        assertEquals(Map.of("melon", 1), work.need(SOW));
    }

    @Test
    void countsOnlyAsFarAsAsked() {
        for (int plot = 0; plot < 50; plot++) work.add(SOW, plot, "wheat");
        List<Integer> asked = new ArrayList<>();
        assertEquals(2, work.count(SOW, crop -> true, plot -> asked.add(plot), 2));
        assertEquals(List.of(0, 1), asked);
    }

    @Test
    void asksOnceForEachCropAndNeverForThePlotsOfOneThatIsNotWanted() {
        for (int plot = 0; plot < 50; plot++) work.add(HOE_AGAIN, plot, plot < 40 ? "wheat" : "carrot");
        List<String> crops = new ArrayList<>();
        List<Integer> plots = new ArrayList<>();
        int found = work.count(HOE_AGAIN, crop -> {
            crops.add(crop);
            return crop.equals("carrot");
        }, plot -> {
            plots.add(plot);
            return plot != 41;
        }, 100);
        assertEquals(9, found);
        assertEquals(List.of("wheat", "carrot"), crops);
        assertEquals(10, plots.size());
    }

    @Test
    void saysHowManyPlotsWaitForEachCrop() {
        work.add(SOW, 1, "wheat");
        work.add(SOW, 2, "wheat");
        work.add(SOW, 3, null);
        work.add(SOW, 4, "carrot");
        Map<String, Integer> need = work.need(SOW);
        assertEquals(2, need.get("wheat"));
        assertEquals(1, need.get("carrot"));
        assertEquals(1, need.get(null));
        assertEquals(3, need.size());
    }
}
