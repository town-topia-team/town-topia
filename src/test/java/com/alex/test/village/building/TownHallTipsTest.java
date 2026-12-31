package com.alex.test.village.building;

import com.alex.test.village.building.TownHallTips.Facts;
import com.alex.test.village.building.TownHallTips.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TownHallTipsTest {

    private static List<Kind> tips(int beds, boolean gone, boolean blocked, boolean floor, boolean standing, int crowded, int low, int tiles) {
        return TownHallTips.of(new Facts(true, beds, gone, blocked, floor, standing, crowded, low, tiles));
    }

    @Test void nothingToSayWhenAllIsWell() {
        assertEquals(List.of(), tips(1, false, false, false, false, 0, 0, 40));
    }

    @Test void noBedExplainsTheFloorToo() {
        assertEquals(List.of(Kind.NO_BED), tips(0, false, false, true, false, 0, 0, 40));
        assertEquals(List.of(Kind.NO_BED), tips(0, true, false, false, false, 0, 0, 40));
        assertEquals(List.of(Kind.NO_BED, Kind.STANDING), tips(0, false, false, false, true, 0, 0, 40));
    }

    @Test void aBlockedBedExplainsTheFloorToo() {
        assertEquals(List.of(Kind.BED_BLOCKED), tips(2, false, true, true, false, 0, 0, 40));
        assertEquals(List.of(Kind.ON_FLOOR), tips(2, false, false, true, false, 0, 0, 40));
    }

    @Test void wrongThingsComeFirst() {
        List<Kind> all = tips(1, true, true, false, true, 9, 30, 40);
        assertEquals(List.of(Kind.BED_GONE, Kind.BED_BLOCKED, Kind.STANDING, Kind.CROWDED, Kind.LOW_CEILING), all);
        assertEquals(List.of(true, true, true, false, false), all.stream().map(Kind::broken).toList());
    }

    @Test void aBrokenRoomSaysOnlyThat() {
        assertEquals(List.of(Kind.NOT_READY), TownHallTips.of(new Facts(false, 0, true, true, true, true, 9, 30, 40)));
    }

    @Test void aFewLowTilesAreNothingToTell() {
        assertEquals(List.of(), tips(1, false, false, false, false, 0, 9, 40));
        assertEquals(List.of(Kind.LOW_CEILING), tips(1, false, false, false, false, 0, 10, 40));
        assertEquals(List.of(Kind.CROWDED, Kind.LOW_CEILING), tips(1, false, false, false, false, 8, 1, 40));
    }
}
