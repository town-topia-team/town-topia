package com.alex.test.village.building;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomScannerFootprintTest {

    @Test
    void theEntryFloorIsNeverHeldToItsOwnFootprint() {
        assertFalse(RoomScanner.Footprint.holds(true, false, false));
        assertFalse(RoomScanner.Footprint.holds(true, false, true));
    }

    @Test
    void stairsAndTheFloorsTheyReachMayBeWiderThanTheFloorBelow() {
        // A tavern with a small ground floor and a wide upper hall: the climb and
        // the upper storey have no door in between, so nothing clips them.
        assertFalse(RoomScanner.Footprint.holds(true, true, false));
        assertFalse(RoomScanner.Footprint.holds(false, true, false));
        assertFalse(RoomScanner.Footprint.holds(false, false, false));
    }

    @Test
    void whatLiesBehindADoorOnAnotherStoreyStaysOverTheEntryFloor() {
        // An upstairs door onto a hillside must not pull the woods into the house.
        assertTrue(RoomScanner.Footprint.holds(false, false, true));
        assertTrue(RoomScanner.Footprint.holds(false, true, true));
        assertTrue(RoomScanner.Footprint.holds(true, true, true));
    }

    @Test
    void theFootprintAllowsTwoBlocksOverTheEntryFloor() {
        RoomScanner.Footprint ground = new RoomScanner.Footprint(0, 3, 0, 3);
        assertTrue(ground.contains(5, 1));
        assertTrue(ground.contains(-2, -2));
        assertFalse(ground.contains(6, 1));
        assertFalse(ground.contains(1, -3));
        RoomScanner.Footprint wider = ground.union(new RoomScanner.Footprint(10, 10, 1, 1));
        assertTrue(wider.contains(12, 3));
    }

    @Test
    void anUpperFloorReachedByItsStairsMayReachSixBlocksOut() {
        // A wide upper hall fits; a long roofed walkway off it is cut off.
        RoomScanner.Footprint ground = new RoomScanner.Footprint(0, 3, 0, 3);
        int margin = RoomScanner.UPPER_FLOOR_MARGIN;
        assertTrue(ground.contains(3 + margin, 1, margin));
        assertTrue(ground.contains(-margin, -margin, margin));
        assertFalse(ground.contains(4 + margin, 1, margin));
    }
}
