package com.alex.test.village.golem.day;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.golem.walk.GolemNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The flat open strip of {@link #LONG} by {@link #WIDE} blocks a game is played on: every tile of the village's map, all at one height, under the
 * open sky, no field, no building on it and no door that opens onto it.
 *
 * @param first the tile in the middle of the end where the golem stands
 * @param along from there to the villagers
 */
record GameStrip(BlockPos first, Direction along) {

    static final int LONG = 9, WIDE = 3;
    /** Where the golem stands on it, blocks from the first tile. */
    static final double GOLEM_AT = 1;
    /** Not further than this from the middle of the village, and from doors. */
    private static final int WITHIN = 72, OFF_DOORS = 2;
    private static final int TRIES = 10;

    /** The spot {@code ahead} blocks from the middle of the first tile toward the villagers, {@code left} to the left of one who looks that way. */
    Vec3 at(double ahead, double left) {
        return new Vec3(first.getX() + 0.5 + along.getStepX() * ahead + along.getStepZ() * left, first.getY(), first.getZ() + 0.5 + along.getStepZ() * ahead - along.getStepX() * left);
    }

    BlockPos tile(int ahead, int left) {
        return first.offset(along.getStepX() * ahead + along.getStepZ() * left, 0, along.getStepZ() * ahead - along.getStepX() * left);
    }

    Vec3 middle() {
        return at((LONG - 1) / 2.0, 0);
    }

    // =========================================================================
    // Finding one
    // =========================================================================

    /**
     * Looks for the one nearest to the middle of the village that a golem can walk to. That goes through the whole map, so a little of it a tick:
     * {@link #step} until it says it is done. Gates and lanes too narrow for a big golem may keep it out of the middle: then the nearest to itself.
     */
    static final class Search {

        private static final int COLUMNS_A_TICK = 24;

        private BlockPos centre;
        /** The columns round the middle, from the inside out: which ring, and how far along it. */
        private int ring, on, tried;
        private boolean done, roundTheGolem;
        /** There was room somewhere, whether it gets there or not. */
        private boolean room;
        @Nullable private GameStrip found;

        Search(VillageManager village, PathfinderMob golem) {
            centre = BlockPos.ZERO.equals(village.getBellPos()) ? golem.blockPosition() : village.getBellPos();
        }

        @Nullable
        GameStrip found() { return found; }

        /** There is room, but the golem gets to none of it from where it is now. */
        boolean isOutOfReach() { return found == null && room; }

        /** True when it is done, with or without one. */
        boolean step(ServerLevel level, VillageManager village, PathfinderMob golem) {
            NavGraph graph = village.getGraph();
            GolemNavigation walks = GolemNavigation.onTheMap(golem);
            if (graph == null || walks == null) return done = true;
            for (int n = 0; n < COLUMNS_A_TICK && !done; n++) {
                int round = Math.max(1, ring * 8), side = on / Math.max(1, ring * 2), at = on % Math.max(1, ring * 2) - ring;
                int x = centre.getX() + (ring == 0 ? 0 : side == 0 ? at : side == 1 ? ring : side == 2 ? -at : -ring);
                int z = centre.getZ() + (ring == 0 ? 0 : side == 0 ? -ring : side == 1 ? at : side == 2 ? ring : -at);
                if (++on >= round) {
                    on = 0;
                    if (++ring > WITHIN) done = true;
                }
                // Whether the golem gets there costs the most: one of those a tick.
                if (column(level, village, graph, golem, walks, x, z)) break;
            }
            if (done && isOutOfReach() && !roundTheGolem) {
                roundTheGolem = true;
                centre = golem.blockPosition();
                ring = on = tried = 0;
                done = false;
            }
            return done;
        }

        /** True when it asked for a way. */
        private boolean column(ServerLevel level, VillageManager village, NavGraph graph, PathfinderMob golem, GolemNavigation walks, int x, int z) {
            List<NavNode> tiles = graph.columnNodes(x, z);
            if (tiles == null) return false;
            for (NavNode middle : tiles) {
                if (!isGround(middle)) continue;
                for (Direction along : new Direction[]{Direction.EAST, Direction.SOUTH}) {
                    GameStrip one = new GameStrip(middle.feetPos().relative(along, -(LONG / 2)), along);
                    if (!one.isOnTheMap(graph) || !one.isStillGood(level, village)) continue;
                    room = true;
                    if (++tried > TRIES) done = true;
                    // From the one end or the other is all the same to a golem that gets to its middle.
                    else if (golem instanceof IronGolem ? walks.canWalkTo(one.at(GOLEM_AT, 0)) : getsThere(walks, one.tile((int) GOLEM_AT, 0))) {
                        found = one;
                        done = true;
                    }
                    return true;
                }
            }
            return false;
        }
    }

    private static boolean getsThere(GolemNavigation walks, BlockPos tile) {
        Path way = walks.createPath(tile, 0);
        return way != null && way.canReach();
    }

    private static boolean isGround(@Nullable NavNode node) {
        return node != null && node.isRoutable() && !node.portal && !node.climb && !node.waterDrop && node.standY <= node.feetY && node.standY > node.feetY - 0.07
                && !(node.surfaceBlock instanceof FarmBlock) && !(node.surfaceBlock instanceof LiquidBlock);
    }

    private boolean isOnTheMap(NavGraph graph) {
        for (int ahead = 0; ahead < LONG; ahead++) for (int left = -1; left <= 1; left++) {
            BlockPos at = tile(ahead, left);
            if (!isGround(graph.nodeAt(at.getX(), at.getY(), at.getZ()))) return false;
        }
        return true;
    }

    /** Whether nobody has built, planted or dug here since. */
    boolean isStillGood(ServerLevel level, VillageManager village) {
        NavGraph graph = village.getGraph();
        if (graph == null || !isOnTheMap(graph)) return false;
        for (int ahead = 0; ahead < LONG; ahead++) for (int left = -1; left <= 1; left++) {
            BlockPos at = tile(ahead, left);
            if (!level.isLoaded(at) || !level.canSeeSky(at) || !isBare(level, at)) return false;
        }
        BlockPos a = tile(0, -1), b = tile(LONG - 1, 1);
        int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX()), minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());
        for (Building building : village.getBuildings()) {
            BlockPos door = building.getDoorPos();
            if (door != null && door.getX() >= minX - OFF_DOORS && door.getX() <= maxX + OFF_DOORS && door.getZ() >= minZ - OFF_DOORS && door.getZ() <= maxZ + OFF_DOORS
                    && Math.abs(door.getY() - first.getY()) <= 3) return false;
            for (int ahead = 0; ahead < LONG; ahead++) for (int left = -1; left <= 1; left++) if (building.isInRoom(tile(ahead, left))) return false;
        }
        return true;
    }

    /** Air, or grass and flowers no higher than a knee; nothing somebody planted to eat. */
    private static boolean isBare(ServerLevel level, BlockPos at) {
        for (int up = 0; up < 3; up++) {
            BlockState there = level.getBlockState(at.above(up));
            if (there.isAir()) continue;
            if (up > 0 || !(there.getBlock() instanceof BushBlock) || there.getBlock() instanceof CropBlock || there.getBlock() instanceof StemBlock
                    || there.getBlock() instanceof DoublePlantBlock || there.is(net.minecraft.tags.BlockTags.SAPLINGS)) return false;
        }
        return true;
    }

    /** Where people can look on from: on both sides, a step off the strip, not shoulder to shoulder. In no order. */
    List<BlockPos> rows(ServerLevel level, VillageManager village, int most, GolemGame game) {
        NavGraph graph = village.getGraph();
        List<BlockPos> free = new ArrayList<>(), out = new ArrayList<>();
        if (graph == null) return out;
        // Not beside the golem's end: it has to get there, and needs its room.
        for (int ahead = 2; ahead < LONG; ahead++) for (int left : new int[]{-4, -3, 3, 4}) for (int up : new int[]{0, 1, -1}) {
            BlockPos at = tile(ahead, left).above(up);
            NavNode node = graph.nodeAt(at.getX(), at.getY(), at.getZ());
            if (node == null) continue;
            if (isGround(node) && BuildingAccess.isUsableNode(node) && level.canSeeSky(at) && StandClaims.isFreeFor(level, at, game.id) && !game.isWatchedFrom(at)
                    && village.getBuildings().stream().noneMatch(b -> b.isInRoom(at) || b.getDoorPos() != null && b.getDoorPos().closerThan(at, 2.5))) free.add(at);
            break;
        }
        java.util.Collections.shuffle(free, new java.util.Random(level.random.nextLong()));
        for (BlockPos at : free) {
            if (out.size() >= most) break;
            if (out.stream().noneMatch(other -> other.distManhattan(at) < 2)) out.add(at);
        }
        return out;
    }
}
