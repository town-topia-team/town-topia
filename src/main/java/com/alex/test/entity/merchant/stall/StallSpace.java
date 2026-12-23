package com.alex.test.entity.merchant.stall;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A Merchant Stall as {@link StallFit} sees it, on the counter's floor level only.
 *
 * @param floor      walkable floor tiles of the stall (the counter's level: see {@link #onLevel})
 * @param counter    the barrel, or an open stall's middle tile when it has no barrel
 * @param hasBarrel  whether the counter is a real barrel (pieces can be set on it)
 * @param room       a room stall (else open-air)
 * @param doorInside the door's inside tile (room only, else null)
 * @param entries    where customers come in: {doorInside} for a room, the square's edge floor tiles for an open stall
 * @param openFacing open stall only: the way the token faces, or toward the village when it lies flat
 * @param walls      blocks at floor level that stop a walker (walls, furniture, fences)
 * @param outside    ground beyond the stall a person can stand on, next to the counter (a barrel set in the wall
 *                   opens onto it: a shop window); a tile in none of these sets is neither floor nor street
 */
public record StallSpace(Set<Tile> floor, Tile counter, boolean hasBarrel, boolean room, Tile doorInside,
                         Set<Tile> entries, StallFrame.Dir openFacing, Set<Tile> walls, Set<Tile> outside) {

    /** Tiles he never walks on or over: his barrel (the path finder would hop him across it). */
    public Set<Tile> offLimits() {
        return hasBarrel ? Set.of(counter) : Set.of();
    }

    /** The tiles whose floor is at {@code y}: a step up or down in the stall is another level and does not count. */
    public static Set<Tile> onLevel(Map<Tile, Integer> tileY, int y) {
        Set<Tile> out = new LinkedHashSet<>();
        tileY.forEach((t, ty) -> { if (ty == y) out.add(t); });
        return out;
    }
}
