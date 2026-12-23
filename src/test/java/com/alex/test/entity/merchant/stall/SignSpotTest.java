package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.stall.StallFrame.Dir;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SignSpotTest {

    @Test
    void signGoesLeftThenRightThenNowhere() {
        Tile door = new Tile(0, 0);
        // outside is south: seen from outside (looking north) the left is west
        assertEquals(Optional.of(new SignSpot.Placed(new Tile(-1, 0), Dir.SOUTH)),
                SignSpot.pick(door, Dir.SOUTH, Set.of(new Tile(-1, 0), new Tile(1, 0))::contains));
        assertEquals(Optional.of(new SignSpot.Placed(new Tile(1, 0), Dir.SOUTH)),
                SignSpot.pick(door, Dir.SOUTH, Set.of(new Tile(1, 0))::contains));
        assertEquals(Optional.empty(), SignSpot.pick(door, Dir.SOUTH, t -> false));
        // outside is east: seen from outside (looking west) the left is south
        assertEquals(new Tile(0, 1), SignSpot.pick(door, Dir.EAST, t -> true).orElseThrow().wall());
    }
}
