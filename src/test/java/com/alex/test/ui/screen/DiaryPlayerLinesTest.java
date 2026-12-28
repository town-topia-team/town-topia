package com.alex.test.ui.screen;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiaryPlayerLinesTest {

    private static final BiPredicate<String, String> MENDS =
            (reason, item) -> reason.equals("NEEDS_AXE") && item.endsWith("_axe") || reason.equals("NO_FOOD") && item.endsWith("bread");

    private static final String AXE = "\tPLAYER\tGIFT\tSteve\tminecraft:iron_axe\tGEAR",
            BREAD = "\tPLAYER\tGIFT\tSteve\tminecraft:bread\tFOOD";

    private static Set<Integer> shown(String... entries) {
        return DiaryPlayerLines.shown(List.of(entries), MENDS);
    }

    @Test
    void atMostTwoTheStrongest() {
        assertEquals(Set.of(1, 3), shown("100\tPLAYER\tRINSED\tSteve", "200\tPLAYER\tHIT\tSteve",
                "300" + BREAD, "400\tPLAYER\tFREED\tSteve"));
    }

    @Test
    void otherLinesAreNotCounted() {
        assertEquals(Set.of(2), shown("100\tDO\tWORK", "200\tTALKED\tPLAYER", "300" + AXE, "400\tPLAYER\tSOMETHING_NEW\tSteve"));
        assertEquals(Set.of(), shown("100\tDO\tWORK"));
    }

    @Test
    void whatItAskedForComesBeforeOtherNews() {
        String job = "50\tPLAYER\tHIRED\tSteve\tLUMBERJACK", name = "60\tPLAYER\tNAMED\tSteve\tRosa\tBen";
        assertEquals(Set.of(0, 1), shown(job, name, "300" + AXE));
        assertEquals(Set.of(0, 3), shown(job, name, "200\tWHY\tNEEDS_AXE\t1\tHELD", "300" + AXE));
        assertEquals(Set.of(0, 3), shown(job, name, "200\tWHY\tNO_FOOD\t1\tHELD", "300" + BREAD));
    }

    @Test
    void oneGiftAPageTheOneItAskedFor() {
        assertEquals(Set.of(2), shown("100" + BREAD, "200\tWHY\tNEEDS_AXE\t1\tHELD", "300" + AXE));
        assertEquals(Set.of(0), shown("100" + AXE, "300" + BREAD));
    }

    @Test
    void onlyTheLastJobAndTheLastNameAreTrue() {
        assertEquals(Set.of(1, 3), shown("100\tPLAYER\tHIRED\tSteve\tFARMER", "200\tPLAYER\tHIRED\tSteve\tGUARD",
                "300\tPLAYER\tNAMED\tSteve\tRosa\tBen", "400\tPLAYER\tNAMED\tSteve\tMila\tRosa"));
    }

    @Test
    void neededOnlyWhenTheTroubleCameFirst() {
        List<String> day = List.of("100" + AXE, "200\tWHY\tNEEDS_AXE\t1\tHELD", "300" + AXE);
        assertFalse(DiaryPlayerLines.needed(day, 0, MENDS));
        assertTrue(DiaryPlayerLines.needed(day, 2, MENDS));
        assertTrue(DiaryPlayerLines.needed(List.of("9000\tWHY\tNO_BED\t2\tHELD", "14000\tPLAYER\tBED\tSteve\tNEW"), 1, MENDS));
    }

    @Test
    void notNeededOnceTheTroubleWasOver() {
        String why = "200\tWHY\tNEEDS_AXE\t1\tHELD", over = "3000\tSORTED\tNEEDS_AXE";
        assertFalse(DiaryPlayerLines.needed(List.of(why, over, "9000" + AXE), 2, MENDS));
        // The gift itself ended it.
        assertTrue(DiaryPlayerLines.needed(List.of(why, over, "3040" + AXE), 2, MENDS));
        // It came back.
        assertTrue(DiaryPlayerLines.needed(List.of(why, over, "5000\tWHY\tNEEDS_AXE\t1\tHELD", "9000" + AXE), 3, MENDS));
        assertTrue(DiaryPlayerLines.needed(List.of(why, "3000\tSORTED\tNO_FOOD", "9000" + AXE), 2, MENDS));
    }

    @Test
    void aLineCutShortIsLeftOut() {
        assertEquals(Set.of(), shown("100\tPLAYER\tGIFT\tSteve", "200\tPLAYER\tNAMED\tSteve\tRosa", "300\tPLAYER\tHIT"));
    }
}
