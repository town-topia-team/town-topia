package com.alex.test.village.villagers.archer;

import com.alex.test.village.villagers.archer.RangeTips.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RangeTipsTest {

    @Test void nothingToSayWhenAllIsWell() {
        assertEquals(List.of(), RangeTips.of(3, 1, 4, 3));
        assertEquals(List.of(), RangeTips.of(3, 1, 4, 0));
    }

    @Test void aTableAndHayHelp() {
        assertEquals(List.of(Kind.TABLE), RangeTips.of(3, 0, 4, 1));
        assertEquals(List.of(Kind.HAY), RangeTips.of(3, 1, 0, 1));
    }

    @Test void moreTargetsOnlyWhenArchersMustWait() {
        assertEquals(List.of(), RangeTips.of(2, 1, 1, 2));
        assertEquals(List.of(Kind.TARGET), RangeTips.of(2, 1, 1, 3));
    }

    @Test void withoutATargetInUseOnlyTheTableIsATip() {
        assertEquals(List.of(), RangeTips.of(0, 1, 0, 5));
        assertEquals(List.of(Kind.TABLE), RangeTips.of(0, 0, 0, 5));
    }

    @Test void whatHelpsMostComesFirst() {
        assertEquals(List.of(Kind.TABLE, Kind.HAY, Kind.TARGET), RangeTips.of(1, 0, 0, 2));
    }
}
