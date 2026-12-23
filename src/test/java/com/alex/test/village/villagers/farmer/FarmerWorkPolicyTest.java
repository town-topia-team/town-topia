package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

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
        assertFalse(FarmerWorkPolicy.outOfStandTries(FarmerWorkPolicy.STAND_TRIES - 1));
        assertTrue(FarmerWorkPolicy.outOfStandTries(FarmerWorkPolicy.STAND_TRIES));
    }
}
