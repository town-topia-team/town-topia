package com.alex.test.village.villagers.tradesman;

import com.alex.test.village.villagers.tradesman.StallTips.Kind;
import com.alex.test.village.villagers.tradesman.StallTips.Tip;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StallTipsTest {

    @Test void nothingToSayWhenAllIsWell() {
        assertEquals(List.of(), StallTips.of(0, 1, 3, 27, false, false));
        assertEquals(List.of(), StallTips.of(0, 2, 53, 54, true, false));
    }

    @Test void itemsFromOutsideAreCounted() {
        assertEquals(List.of(new Tip(Kind.FOREIGN, 5)), StallTips.of(5, 1, 3, 27, false, false));
    }

    @Test void fullOnlyWhenNoSlotIsLeft() {
        assertEquals(List.of(new Tip(Kind.FULL, 0)), StallTips.of(0, 1, 27, 27, false, false));
        // Without a barrel there is nothing that could be full.
        assertEquals(List.of(new Tip(Kind.BARREL, 0)), StallTips.of(0, 0, 0, 0, true, false));
    }

    @Test void aRoomWithoutABarrelIsAFaultAndNoTip() {
        assertEquals(List.of(), StallTips.of(0, 0, 0, 0, false, false));
    }

    @Test void whatHelpsMostComesFirst() {
        assertEquals(List.of(new Tip(Kind.FOREIGN, 2), new Tip(Kind.FULL, 0), new Tip(Kind.PURSE, 0)), StallTips.of(2, 1, 27, 27, true, true));
    }
}
