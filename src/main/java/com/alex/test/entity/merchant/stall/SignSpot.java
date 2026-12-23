package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.stall.StallFrame.Dir;

import java.util.Optional;
import java.util.function.Predicate;

/** Where a merchant hangs his sign at a room stall: on the outside wall beside the door, left of it, else right. */
public final class SignSpot {

    /** The wall block the sign hangs on and the way it faces (out of the room). */
    public record Placed(Tile wall, Dir facing) {}

    private SignSpot() {}

    /**
     * @param doorTile the door's own tile
     * @param out      the way out of the room through the door
     * @param wallAt   whether a tile beside the door is solid wall at sign height
     */
    public static Optional<Placed> pick(Tile doorTile, Dir out, Predicate<Tile> wallAt) {
        Dir left = out.clockwise();          // seen from outside, looking in (opposite of out), the left is out turned clockwise
        for (Dir side : new Dir[] {left, left.opposite()}) {
            Tile t = doorTile.plus(side.dx(), side.dz());
            if (wallAt.test(t)) return Optional.of(new Placed(t, out));
        }
        return Optional.empty();
    }
}
