package com.alex.test.village.villagers.archer;

import com.alex.test.village.villagers.archer.TowerTips.Height;
import com.alex.test.village.villagers.archer.TowerTips.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TowerTipsTest {

    @Test void nothingToSayWhenAllIsWell() {
        assertEquals(List.of(), TowerTips.of(0, true));
    }

    @Test void railingBeforeBell() {
        assertEquals(List.of(Kind.RAILING), TowerTips.of(3, true));
        assertEquals(List.of(Kind.BELL), TowerTips.of(0, false));
        assertEquals(List.of(Kind.RAILING, Kind.BELL), TowerTips.of(1, false));
    }

    @Test void theLowestHeightIsHighEnough() {
        assertEquals(Height.FINE, TowerTips.height(5, true, 5));
        assertEquals(Height.LOW, TowerTips.height(4, true, 5));
    }

    @Test void groundThatIsNotLoadedIsNeverCalledTooLow() {
        assertEquals(Height.UNKNOWN, TowerTips.height(0, false, 5));
        assertEquals(Height.FINE, TowerTips.height(9, false, 5));
    }
}
