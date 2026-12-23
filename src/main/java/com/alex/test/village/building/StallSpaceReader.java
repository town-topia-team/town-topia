package com.alex.test.village.building;

import com.alex.test.entity.merchant.stall.SignSpot;
import com.alex.test.entity.merchant.stall.StallFrame.Dir;
import com.alex.test.entity.merchant.stall.StallSpace;
import com.alex.test.entity.merchant.stall.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reads a Merchant Stall in the world into the {@link StallSpace} the stall fitting works on
 * (docs/features/visitors/2026-12-07-merchant-stall-layouts.plan.md): its walkable tiles on the counter's floor
 * level, the counter (the barrel, or an open stall's middle tile), the door, where customers come in, and the solid
 * blocks around at floor level.
 */
public final class StallSpaceReader {

    private StallSpaceReader() {}

    /**
     * A stall as read: its space, its floor level, where his sign hangs (a room with a wall beside the door) and the
     * level of the floor at the door (his sign and his way out; the stall's floor level unless the door is a step off),
     * and where he arrives from: 4 blocks out of the door, or 4 blocks out on an open stall's customer side.
     */
    public record Read(StallSpace space, int floorY, Optional<SignSpot.Placed> sign, int doorY, BlockPos arrival) {}

    /** The stall read from the world, or null when it has no counter (a room stall that lost its barrel). */
    public static Read read(ServerLevel level, MerchantStallBuilding stall, BlockPos villageCentre) {
        BlockPos counterPos = stall.getCounterPos();
        if (counterPos == null) return null;
        boolean hasBarrel = !stall.getFunctionalBlocks().isEmpty();
        Tile counter = tile(counterPos);

        Map<Tile, Integer> tileY = new HashMap<>();
        for (BlockPos p : stall.getNavMeshBlocks()) {
            Tile t = tile(p);
            Integer had = tileY.get(t);
            if (had == null || Math.abs(p.getY() - counterPos.getY()) < Math.abs(had - counterPos.getY()))
                tileY.put(t, p.getY());
        }
        int y = floorLevel(tileY, counter, counterPos.getY());
        Set<Tile> floor = StallSpace.onLevel(tileY, y);
        if (hasBarrel) floor.remove(counter);            // an open stall's middle tile stays floor: he trades over it

        boolean room = !stall.isOpenAir();
        Tile doorInside = room ? tile(stall.entryTile()) : null;
        Set<Tile> entries = new LinkedHashSet<>();
        int doorY = y;
        if (room) {
            entries.add(doorInside);
            if (!floor.contains(doorInside)) {           // the door a step off the counter's level: in by the floor beside it
                doorY = tileY.getOrDefault(doorInside, stall.getDoorPos().getY());
                entries.clear();
                for (Dir d : Dir.values()) {
                    Tile n = doorInside.plus(d.dx(), d.dz());
                    if (floor.contains(n)) entries.add(n);
                }
                if (entries.isEmpty())
                    for (Tile t : floor)
                        for (Dir d : Dir.values()) {
                            Integer ny = tileY.get(t.plus(d.dx(), d.dz()));
                            if (ny != null && ny != y) entries.add(t);
                        }
            }
        } else {
            for (Tile t : floor)
                for (Dir d : Dir.values()) if (!floor.contains(t.plus(d.dx(), d.dz()))) { entries.add(t); break; }
        }
        Dir openFacing = room ? null : openFacing(stall.getInteriorDirection(), counter, villageCentre);

        Set<Tile> walls = new LinkedHashSet<>();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Tile t : floor) {
            minX = Math.min(minX, t.x()); maxX = Math.max(maxX, t.x());
            minZ = Math.min(minZ, t.z()); maxZ = Math.max(maxZ, t.z());
        }
        minX = Math.min(minX, counter.x()); maxX = Math.max(maxX, counter.x());
        minZ = Math.min(minZ, counter.z()); maxZ = Math.max(maxZ, counter.z());
        for (int x = minX - 1; x <= maxX + 1; x++)
            for (int z = minZ - 1; z <= maxZ + 1; z++) {
                Tile t = new Tile(x, z);
                if (floor.contains(t) || t.equals(counter)) continue;
                if (blocks(level, new BlockPos(x, y, z))) walls.add(t);
            }
        Set<Tile> outside = new LinkedHashSet<>();     // a barrel set in the wall: the street a customer stands in
        for (Dir d : Dir.values()) {
            Tile n = counter.plus(d.dx(), d.dz());
            BlockPos at = new BlockPos(n.x(), y, n.z());
            if (!tileY.containsKey(n) && !walls.contains(n) && standable(level, at)) outside.add(n);
        }
        StallSpace space = new StallSpace(floor, counter, hasBarrel, room, doorInside, entries, openFacing, walls, outside);
        int signY = doorY;
        Optional<SignSpot.Placed> sign = !room ? Optional.empty()
                : SignSpot.pick(tile(stall.getDoorPos()), dir(stall.getInteriorDirection().getOpposite()),
                        t -> solid(level, new BlockPos(t.x(), signY, t.z())) && solid(level, new BlockPos(t.x(), signY + 1, t.z())));
        Dir out = room ? dir(stall.getInteriorDirection().getOpposite()) : openFacing;
        Tile from = room ? tile(stall.getDoorPos()) : counter;
        BlockPos arrival = new BlockPos(from.x() + out.dx() * 4, room ? doorY : y, from.z() + out.dz() * 4);
        return new Read(space, y, sign, doorY, arrival);
    }

    /**
     * No stall: an open 5 x 5 square around {@code centre} on its floor level, no barrel (he trades over the middle
     * tile), customers on the {@code facing} side.
     */
    public static Read openSquare(ServerLevel level, BlockPos centre, Dir facing) {
        int y = centre.getY();
        Set<Tile> floor = new LinkedHashSet<>(), walls = new LinkedHashSet<>(), entries = new LinkedHashSet<>();
        int half = MerchantStallBuilding.OPEN_AREA_SIZE / 2;
        for (int dx = -half - 1; dx <= half + 1; dx++)
            for (int dz = -half - 1; dz <= half + 1; dz++) {
                BlockPos p = centre.offset(dx, 0, dz);
                Tile t = tile(p);
                boolean inside = Math.abs(dx) <= half && Math.abs(dz) <= half;
                if (blocks(level, p)) walls.add(t);
                else if (inside && standable(level, p)) {
                    floor.add(t);
                    if (Math.abs(dx) == half || Math.abs(dz) == half) entries.add(t);
                }
            }
        Tile counter = tile(centre);
        floor.add(counter);
        return new Read(new StallSpace(floor, counter, false, false, null, entries, facing, walls, Set.of()), y, Optional.empty(), y,
                centre.offset(facing.dx() * 4, 0, facing.dz() * 4));
    }

    /** Whether a block at floor level stops a walker: any collision (a chest, a bed, a fence, a slab), not only full blocks. */
    public static boolean blocks(ServerLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Whether a person can stand here: nothing in the way at feet and head, a sturdy block below. */
    public static boolean standable(ServerLevel level, BlockPos pos) {
        return !blocks(level, pos) && !blocks(level, pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Whether a block is solid enough to carry a sign (a full block). */
    public static boolean solid(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).isCollisionShapeFullBlock(level, pos);
    }

    public static Tile tile(BlockPos p) { return new Tile(p.getX(), p.getZ()); }

    public static Dir dir(Direction d) {
        return switch (d) {
            case NORTH -> Dir.NORTH;
            case EAST -> Dir.EAST;
            case WEST -> Dir.WEST;
            default -> Dir.SOUTH;
        };
    }

    /** The floor level: the one most of the counter's neighbours stand on, else the counter's own. */
    private static int floorLevel(Map<Tile, Integer> tileY, Tile counter, int counterY) {
        Map<Integer, Integer> votes = new HashMap<>();
        for (Dir d : Dir.values()) {
            Integer ny = tileY.get(counter.plus(d.dx(), d.dz()));
            if (ny != null) votes.merge(ny, ny == counterY ? 2 : 1, Integer::sum);
        }
        return votes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(counterY);
    }

    /** A token on a wall faces its square; one lying flat: toward the village. */
    private static Dir openFacing(Direction facing, Tile counter, BlockPos villageCentre) {
        if (facing.getAxis().isHorizontal()) return dir(facing);
        int dx = villageCentre.getX() - counter.x(), dz = villageCentre.getZ() - counter.z();
        if (dx == 0 && dz == 0) return Dir.SOUTH;
        return Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Dir.EAST : Dir.WEST) : (dz > 0 ? Dir.SOUTH : Dir.NORTH);
    }
}
