package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarmerManagerPlanningTest {

    @Test
    void stableIdsDependOnlyOnVillageAndAnchor() {
        UUID village = UUID.fromString("00000000-0000-0000-0000-000000000001");
        assertEquals(FarmerPlanning.stableFarmId(village, 42L),
                FarmerPlanning.stableFarmId(village, 42L));
        assertNotEquals(FarmerPlanning.stableFarmId(village, 42L),
                FarmerPlanning.stableFarmId(village, 43L));
    }

    @Test
    void disconnectedFieldsRemainSeparateSites() {
        List<Set<FarmerPlanning.Point>> components = FarmerPlanning.connectedComponents(List.of(
                new FarmerPlanning.Point(0, 65, 0), new FarmerPlanning.Point(1, 65, 0),
                new FarmerPlanning.Point(10, 65, 0), new FarmerPlanning.Point(11, 65, 0)));

        assertEquals(2, components.size());
        assertTrue(components.stream().allMatch(component -> component.size() == 2));
    }

    @Test
    void diagonalRowsAndOneLevelTerracesAreConnected() {
        List<Set<FarmerPlanning.Point>> components = FarmerPlanning.connectedComponents(List.of(
                new FarmerPlanning.Point(0, 65, 0), new FarmerPlanning.Point(1, 66, 1),
                new FarmerPlanning.Point(2, 65, 1)));

        assertEquals(1, components.size());
        assertEquals(3, components.get(0).size());
    }

    @Test
    void oneColumnIrrigationGapDoesNotSplitAField() {
        List<Set<FarmerPlanning.Point>> components = FarmerPlanning.connectedComponents(List.of(
                new FarmerPlanning.Point(0, 65, 0), new FarmerPlanning.Point(2, 65, 0)));

        assertEquals(1, components.size());
    }

    @Test
    void hydrationGeometryMatchesVanillaHorizontalAndVerticalRange() {
        FarmerPlanning.Point soil = new FarmerPlanning.Point(0, 64, 0);
        assertTrue(FarmerPlanning.withinVanillaHydration(
                soil, new FarmerPlanning.Point(4, 64, 4)));
        assertTrue(FarmerPlanning.withinVanillaHydration(
                soil, new FarmerPlanning.Point(4, 65, 4)));
        assertFalse(FarmerPlanning.withinVanillaHydration(
                soil, new FarmerPlanning.Point(5, 64, 0)));
        assertFalse(FarmerPlanning.withinVanillaHydration(
                soil, new FarmerPlanning.Point(0, 63, 0)));
        assertFalse(FarmerPlanning.withinVanillaHydration(
                soil, new FarmerPlanning.Point(0, 66, 0)));
    }

    @Test
    void waterAndOpenDirtDoNotCreateAFarmWithoutExistingFarmland() {
        // Models a riverbank/sugar-cane patch: plenty of hydrated dirt, but
        // no tilled block proving that the player intended a crop field.
        assertFalse(FarmerPlanning.canExpandHydratedField(false, 0, 80));
        assertFalse(FarmerPlanning.canExpandHydratedField(false, 2, 80));
        assertTrue(FarmerPlanning.canExpandHydratedField(false, 3, 80));
        assertTrue(FarmerPlanning.canExpandHydratedField(true, 1, 6));
        assertFalse(FarmerPlanning.canExpandHydratedField(true, 1, 5));
    }

    @Test
    void waterAssociationsMatchVanillaHydrationAtBothAllowedHeights() {
        FarmerPlanning.Point water = new FarmerPlanning.Point(0, 64, 0);
        List<Set<FarmerPlanning.Point>> components = List.of(
                Set.of(new FarmerPlanning.Point(4, 64, 4)),
                Set.of(new FarmerPlanning.Point(-4, 65, -4)),
                Set.of(new FarmerPlanning.Point(0, 66, 0)));

        List<Set<Integer>> associations = FarmerPlanning.waterComponentIndices(components, List.of(water));

        assertEquals(Set.of(0), associations.get(0));
        assertEquals(Set.of(0), associations.get(1));
        assertTrue(associations.get(2).isEmpty());
    }

    /**
     * The quick water matching against the plain one that asks all 162 spots
     * around every tile: same water for every field, listed in the same order.
     */
    @Test
    void quickWaterMatchingAnswersLikeAskingEveryTile() {
        Random random = new Random(20261221L);
        int matches = 0;
        for (int round = 0; round < 3000; round++) {
            int span = 6 + random.nextInt(70);
            int originX = random.nextInt(400) - 200;
            int originZ = random.nextInt(400) - 200;
            // Drawn from a small box, so some water is listed twice.
            List<FarmerPlanning.Point> water = randomPoints(random, random.nextInt(200), originX, originZ, span);
            List<Set<FarmerPlanning.Point>> fields = FarmerPlanning.connectedComponents(
                    randomPoints(random, random.nextInt(120), originX, originZ, span));

            List<Set<Integer>> expected = FarmerPlanning.waterComponentIndicesByTile(fields, water);
            List<Set<Integer>> actual = FarmerPlanning.waterComponentIndices(fields, water);

            assertEquals(expected.size(), actual.size());
            for (int field = 0; field < expected.size(); field++) {
                assertEquals(List.copyOf(expected.get(field)), List.copyOf(actual.get(field)),
                        "round " + round + ", field " + field);
                matches += expected.get(field).size();
            }
        }
        assertTrue(matches > 10_000, "the random fields must really touch water: " + matches);
    }

    @Test
    void waterMatchingHandlesNoTilesNoWaterAndAFieldTooWideForTheGrid() {
        FarmerPlanning.Point water = new FarmerPlanning.Point(0, 64, 0);
        Set<FarmerPlanning.Point> wide = Set.of(new FarmerPlanning.Point(3, 64, 0),
                new FarmerPlanning.Point(20_000, 65, 20_000));

        assertEquals(List.of(), FarmerPlanning.waterComponentIndices(List.of(), List.of(water)));
        assertEquals(List.of(Set.of()), FarmerPlanning.waterComponentIndices(List.of(Set.of()), List.of(water)));
        assertEquals(List.of(Set.of()), FarmerPlanning.waterComponentIndices(List.of(wide), List.of()));
        assertEquals(List.of(Set.of(0)), FarmerPlanning.waterComponentIndices(List.of(wide), List.of(water)));
    }

    private static List<FarmerPlanning.Point> randomPoints(
            Random random, int count, int originX, int originZ, int span) {
        List<FarmerPlanning.Point> points = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            points.add(new FarmerPlanning.Point(originX + random.nextInt(span),
                    random.nextInt(6) - 60, originZ + random.nextInt(span)));
        }
        return points;
    }

    @Test
    void fruitAssociationsKeepTheExistingHorizontalRuleAcrossTerraces() {
        FarmerPlanning.Point fruit = new FarmerPlanning.Point(10, 70, 10);
        List<Set<FarmerPlanning.Point>> components = List.of(
                Set.of(new FarmerPlanning.Point(8, 64, 8)),
                Set.of(new FarmerPlanning.Point(12, 90, 12)),
                Set.of(new FarmerPlanning.Point(13, 70, 10)));

        List<Set<Integer>> associations = FarmerPlanning.fruitComponentIndices(components, List.of(fruit));

        assertEquals(Set.of(0), associations.get(0));
        assertEquals(Set.of(0), associations.get(1));
        assertTrue(associations.get(2).isEmpty());
    }

    @Test
    void weightedCropChoiceUsesTheStrongestLocalPresence() {
        var samples = List.of(
                new FarmerPlanning.CropSample("wheat", -1, 0),
                new FarmerPlanning.CropSample("wheat", 0, -1),
                new FarmerPlanning.CropSample("carrot", 1, 1),
                new FarmerPlanning.CropSample("carrot", 1, 2));

        assertEquals("wheat", FarmerPlanning.weightedCropChoice(samples, null).orElseThrow());
    }

    @Test
    void weightedCropChoiceIsStableOnTiesAndIgnoresOutsideTheFourByFourSample() {
        var samples = List.of(
                new FarmerPlanning.CropSample("potato", -1, 0),
                new FarmerPlanning.CropSample("carrot", 0, -1),
                new FarmerPlanning.CropSample("beetroot", 2, 2));

        assertEquals("potato", FarmerPlanning.weightedCropChoice(samples, "potato").orElseThrow());
        assertEquals("carrot", FarmerPlanning.weightedCropChoice(samples, null).orElseThrow());
    }

    @Test
    void weightedCropChoiceRequiresActualCropEvidence() {
        assertTrue(FarmerPlanning.weightedCropChoice(List.of(), null).isEmpty());
        assertTrue(FarmerPlanning.weightedCropChoice(List.of(
                new FarmerPlanning.CropSample("wheat", 3, 0)), null).isEmpty());
    }
}
