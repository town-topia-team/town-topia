package com.alex.test.village.building;

import com.alex.test.village.building.BedRoomTips.Facts;
import com.alex.test.village.building.BedRoomTips.Kind;
import com.alex.test.village.building.BedRoomTips.Room;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BedRoomTipsTest {

    private static List<Kind> house(int gone, int living, int beds, int capacity, int fits) {
        return BedRoomTips.of(new Facts(Room.HOUSE, true, true, gone, living, beds, capacity, fits, false, 0, 0, 0, 15, 0));
    }

    private static List<Kind> tower(int spots, int blocked, int shelves, int crystals) {
        return BedRoomTips.of(new Facts(Room.MAGE_TOWER, true, true, 0, 1, 8, 8, 1, false, spots, blocked, shelves, 15, crystals));
    }

    @Test void nothingToSayWhenAllIsWell() {
        assertEquals(List.of(), house(0, 4, 4, 4, 4));
        assertEquals(List.of(), tower(2, 0, 15, 1));
    }

    @Test void aBrokenRoomSaysOnlyThat() {
        assertEquals(List.of(Kind.NOT_READY), BedRoomTips.of(new Facts(Room.HOUSE, false, true, 2, 4, 0, 4, 1, false, 0, 0, 0, 15, 0)));
    }

    @Test void crowdedNowOrOnceFull() {
        assertEquals(List.of(Kind.CROWDED), house(0, 4, 4, 4, 2));
        assertEquals(List.of(Kind.TOO_SMALL), house(0, 1, 4, 4, 2));
        assertEquals(List.of(Kind.TOO_SMALL), house(0, 2, 3, 4, 2));
    }

    @Test void moreBedsOnlyWhereTheyFit() {
        assertEquals(List.of(Kind.MORE_BEDS), house(0, 2, 2, 4, 4));
        assertEquals(List.of(Kind.MORE_BEDS), house(0, 2, 2, 4, 0));
        assertEquals(List.of(), house(0, 2, 2, 4, 2));
        assertEquals(List.of(Kind.NO_BED), house(0, 0, 0, 4, 4));
        assertEquals(List.of(Kind.SPARE_BEDS), house(0, 2, 5, 2, 6));
    }

    @Test void aMissingBedComesFirst() {
        assertEquals(List.of(Kind.BED_GONE, Kind.CROWDED), house(1, 4, 3, 4, 2));
    }

    @Test void whatIsNotLoadedIsNotMissing() {
        assertEquals(List.of(), BedRoomTips.of(new Facts(Room.MAGE_TOWER, true, false, 0, 0, 0, 8, 0, false, 0, 0, 0, 15, 0)));
    }

    @Test void onlyTheBarracksHasACaptain() {
        assertEquals(List.of(Kind.NO_CAPTAIN), BedRoomTips.of(new Facts(Room.BARRACKS, true, true, 0, 10, 10, 10, 1, true, 0, 0, 0, 15, 0)));
    }

    @Test void aTowersStudy() {
        assertEquals(List.of(Kind.SPOT_BLOCKED, Kind.MORE_SHELVES, Kind.NO_CRYSTAL), tower(1, 1, 3, 0));
        assertEquals(List.of(Kind.NO_SPOT), tower(0, 0, 15, 1));
    }
}
