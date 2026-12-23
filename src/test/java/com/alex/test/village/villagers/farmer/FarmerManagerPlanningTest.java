package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;
import java.util.List;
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
