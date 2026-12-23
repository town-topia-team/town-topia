package com.alex.test.entity.merchant.stall;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StallFrameTest {

    @Test
    void toWorldTurnsWithFacing() {
        StallFrame f = new StallFrame(new Tile(5, 5), StallFrame.Dir.EAST);
        assertEquals(new Tile(6, 5), f.barrel());
        assertEquals(new Tile(7, 5), f.customer());
        assertEquals(new Tile(5, 6), f.toWorld(1, 0));
        assertEquals(new Tile(4, 5), f.toWorld(0, -1));
        StallFrame n = new StallFrame(new Tile(0, 0), StallFrame.Dir.NORTH);
        assertEquals(new Tile(1, -1), n.toWorld(1, 1));
    }

    @Test
    void dirsTurn() {
        assertEquals(StallFrame.Dir.EAST, StallFrame.Dir.NORTH.clockwise());
        assertEquals(StallFrame.Dir.NORTH, StallFrame.Dir.WEST.clockwise());
        assertEquals(StallFrame.Dir.SOUTH, StallFrame.Dir.NORTH.opposite());
        assertEquals(3, new Tile(0, 0).chebyshev(new Tile(-3, 2)));
        assertEquals(new Tile(2, -1), new Tile(1, 1).plus(1, -2));
    }
}
