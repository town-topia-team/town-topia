package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurveyGridTest {

    private static void coversOnce(int[] land, int size) {
        Set<Long> seen = new HashSet<>();
        for (SurveyGrid.Part part : SurveyGrid.parts(land, size)) {
            assertTrue(part.maxX() - part.minX() < size && part.maxZ() - part.minZ() < size);
            for (int x = part.minX(); x <= part.maxX(); x++) {
                for (int z = part.minZ(); z <= part.maxZ(); z++) assertTrue(seen.add(VillageMap.key(x, z)));
            }
        }
        assertEquals((land[2] - land[0] + 1) * (land[3] - land[1] + 1), seen.size());
    }

    @Test
    void everyChunkIsInExactlyOnePart() {
        coversOnce(new int[] {-9, -9, 9, 9}, 5);
        coversOnce(new int[] {-40, 3, -22, 21}, 5);
        coversOnce(new int[] {-12, -12, 12, 12}, 7);
        coversOnce(new int[] {0, 0, 0, 0}, 5);
    }

    @Test
    void aStandardVillageIsSixteenStops() {
        assertEquals(16, SurveyGrid.parts(new int[] {-9, -9, 9, 9}, 5).size());
        assertEquals(9, SurveyGrid.parts(new int[] {-9, -9, 9, 9}, 7).size());
    }

    @Test
    void partsAreAboutTheSameSize() {
        List<SurveyGrid.Part> parts = SurveyGrid.parts(new int[] {-9, -9, 9, 9}, 5);
        for (SurveyGrid.Part part : parts) assertTrue(part.chunks() >= 16);
    }
}
