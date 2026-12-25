package com.alex.test.village.villagers.settings;

import com.alex.test.village.villagers.tradesman.settings.TradesmanSettingsSchema;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RowWarningTest {

    @Test
    void warnsOnlyUnderItsLine() {
        var row = SettingsSchema.Row.numericStepper("food", "Food", 16, 0, 64, 4).warnsBelow(16);
        assertTrue(row.warns(0));
        assertTrue(row.warns(12));
        assertFalse(row.warns(16));
        assertFalse(row.warns(64));
    }

    @Test
    void aRowWithNoLineNeverWarns() {
        var row = SettingsSchema.Row.numericStepper("keep", "Keep", 32, 0, 128, 8);
        assertFalse(row.warns(0));
    }

    @Test
    void copiesKeepTheWarning() {
        var row = SettingsSchema.Row.numericStepper("food", "Food", 16, 0, 64, 4)
                .warnsBelow(16).describedAs("Text").shownInSeconds();
        assertEquals(16, row.warnBelow());
        assertEquals("Text", row.description());
    }

    @Test
    void theOldFullConstructorStillWorksWithNoWarning() {
        var row = new SettingsSchema.Row(SettingsSchema.RowKind.NUMERIC_STEPPER, "keep", "Keep", false, 32, 0, 128, 8,
                java.util.List.of(), java.util.List.of(), "Text", true, true);
        assertTrue(row.ticksAsSeconds());
        assertTrue(row.keepsOne());
        assertFalse(row.warns(0));
    }

    @Test
    void foodToKeepStillGoesToZeroAndStartsAtTheSafe16() {
        assertEquals(0, TradesmanSettingsSchema.MIN_FOOD_PER_VILLAGER);
        assertEquals(16, TradesmanSettingsSchema.DEFAULT_FOOD_PER_VILLAGER);
        assertEquals(16, TradesmanSettingsSchema.SAFE_FOOD_PER_VILLAGER);
    }
}
