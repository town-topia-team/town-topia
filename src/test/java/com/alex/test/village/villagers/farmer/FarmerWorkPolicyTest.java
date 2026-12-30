package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerWorkPolicy.Choice;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarmerWorkPolicyTest {
    @Test
    void freeFieldWithWorkBeatsCrowdedRipeField() {
        double crowdedHarvest = FarmerWorkPolicy.fieldScore(600, 8, true, 1, false, false);
        double freeTill = FarmerWorkPolicy.fieldScore(300, 80, false, 0, false, false);
        assertTrue(freeTill > crowdedHarvest);
    }

    @Test
    void farmerStaysAtItsFieldWhenBothFieldsHaveSameWork() {
        double ownField = FarmerWorkPolicy.fieldScore(400, 12, true, 0, false, false);
        double otherField = FarmerWorkPolicy.fieldScore(400, 18, false, 0, false, false);
        assertTrue(ownField > otherField);
    }

    @Test
    void plantingBacklogStillPreemptsHarvestOnEquallyStaffedFields() {
        double planting = FarmerWorkPolicy.fieldScore(400, 30, false, 0, true, false);
        double harvest = FarmerWorkPolicy.fieldScore(600, 20, false, 0, false, false);
        assertTrue(planting > harvest);
    }

    @Test
    void aSealedFieldIsLeftOutAfterItsTries() {
        assertFalse(FarmerWorkPolicy.outOfStandTries(0));
        assertFalse(FarmerWorkPolicy.outOfStandTries(FarmerWorkPolicy.FIELD_TRIES - 1));
        assertTrue(FarmerWorkPolicy.outOfStandTries(FarmerWorkPolicy.FIELD_TRIES));
    }

    /** The plot just harvested goes first, whatever else waits. */
    @Test
    void theHarvestedPlotIsPlantedAgainBeforeAnythingElse() {
        for (int waiting = 0; waiting <= 2; waiting++) {
            assertEquals(Choice.RESTORE, FarmerWorkPolicy.choose(true, true, true, true, true, waiting));
        }
    }

    @Test
    void harvestComesBeforePlantingUntilTwoPlotsWait() {
        assertEquals(Choice.HARVEST, FarmerWorkPolicy.choose(false, true, true, true, true, 0));
        assertEquals(Choice.HARVEST, FarmerWorkPolicy.choose(false, true, true, true, true, 1));
        assertEquals(Choice.PLANT, FarmerWorkPolicy.choose(false, true, true, true, true, 2));
        assertEquals(Choice.RETILL, FarmerWorkPolicy.choose(false, true, false, true, true, 2));
    }

    /** Plots that wait but cannot be planted or tilled now never keep a ripe crop standing. */
    @Test
    void harvestGoesOnWhenTheWaitingPlotsCannotBeWorked() {
        assertEquals(Choice.HARVEST, FarmerWorkPolicy.choose(false, true, false, false, true, 5));
    }

    /**
     * New ground only when no plot waits. So a plot that can never be planted must not be counted as
     * waiting: one is enough to stop every field in the village from growing.
     */
    @Test
    void newGroundOnlyWhenNoPlotWaits() {
        assertEquals(Choice.EXPAND, FarmerWorkPolicy.choose(false, false, false, false, true, 0));
        assertEquals(Choice.NONE, FarmerWorkPolicy.choose(false, false, false, false, true, 1));
        assertEquals(Choice.NONE, FarmerWorkPolicy.choose(false, false, false, false, false, 0));
    }

    /** Its own field on the village map wins over any other, even with helpers in it already. */
    @Test
    void theMainFieldOutweighsEveryOtherField() {
        double own = FarmerWorkPolicy.fieldScore(300, 200, false, 3, false, false) + FarmerWorkPolicy.MAIN_FIELD_BONUS;
        double other = FarmerWorkPolicy.fieldScore(600, 0, true, 0, true, false);
        assertTrue(own > other);
    }
}
