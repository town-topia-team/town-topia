package com.alex.test.village.villagers.settings;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChoiceRowTest {

    /** The smith's "Guards" went: a village that had it must not wake up with "Workers". */
    @Test
    void aChoiceThatIsGoneBecomesTheDefault() {
        var row = SettingsSchema.Row.choice("focus", "Make first", 0, List.of("Balanced", "Workers"));
        assertEquals(1, row.fit(1));
        assertEquals(0, row.fit(2));
        assertEquals(0, row.fit(-1));
    }

    @Test
    void aStepperStopsAtItsEnds() {
        var row = SettingsSchema.Row.numericStepper("keep", "Keep", 32, 8, 128, 8);
        assertEquals(8, row.fit(0));
        assertEquals(40, row.fit(40));
        assertEquals(128, row.fit(500));
    }
}
