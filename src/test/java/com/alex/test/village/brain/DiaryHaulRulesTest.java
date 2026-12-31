package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiaryHaulRulesTest {

    private static List<String> tabs(String... lines) {
        List<String> out = new ArrayList<>();
        for (String line : lines) out.add(line.replace('|', '\t'));
        return out;
    }

    @Test
    void whatIsHandedBackIsNoHaul() {
        assertFalse(HaulRules.counts("BARD", "minecraft:torch"));
        assertFalse(HaulRules.counts("FARMER", "minecraft:bucket"));
        assertTrue(HaulRules.counts("BLACKSMITH", "minecraft:bucket"));
        assertFalse(HaulRules.counts("ENCHANTER", "minecraft:lapis_lazuli"));
        assertTrue(HaulRules.counts("MINER", "minecraft:lapis_lazuli"));
        assertTrue(HaulRules.counts("ENCHANTER", "minecraft:enchanted_book"));
        assertFalse(HaulRules.counts("COOK", "minecraft:wheat"));
        assertTrue(HaulRules.counts("COOK", "minecraft:bread"));
        assertTrue(HaulRules.counts("COOK", "minecraft:cooked_beef"));
        assertFalse(HaulRules.counts("COOK", "minecraft:oak_log"));
        assertTrue(HaulRules.counts("LUMBERJACK", "minecraft:oak_log"));
        assertFalse(HaulRules.counts("BUILDER", "minecraft:oak_planks"));
        assertTrue(HaulRules.counts("BUILDER", "minecraft:dirt"));
        // A job nobody knows: everything but the common things.
        assertTrue(HaulRules.counts("", "minecraft:paper"));
        assertFalse(HaulRules.counts("", "minecraft:torch"));
    }

    @Test
    void ribbonsGoByTheJobOfTheMoment() {
        // The same logs are a Cook's fuel and a Lumberjack's haul.
        var found = DiaryRibbons.of(tabs("3|0|TRADE|COOK", "3|2000|BANK|minecraft:oak_log|64",
                "4|0|TRADE|COOK", "4|1000|TRADE|LUMBERJACK", "4|2000|BANK|minecraft:oak_log|40"));
        assertEquals(4, found.bestDay());
        assertEquals(40, found.bestCount());
        // Pages from before books said the job: the first one the book knows.
        var old = DiaryRibbons.of(tabs("3|2000|BANK|minecraft:oak_log|64", "5|0|TRADE|COOK"));
        assertEquals(-1, old.bestDay());
    }

    @Test
    void memoriesOfTheBestDayLeaveOutWhatWasHandedBack() {
        List<String> book = new ArrayList<>();
        for (int day = 3; day <= 12; day++) {
            book.addAll(tabs(day + "|0|TRADE|BARD", day + "|2000|BANK|minecraft:torch|" + (day == 12 ? 64 : 20)));
        }
        String past = DiaryPast.of(book, 12);
        assertTrue(past == null || !past.contains("BEST"), past);
    }
}
