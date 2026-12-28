package com.alex.test.village.building;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.TableTops;
import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** What the window of a work room (Kitchen, Forge) reads of the blocks in it. Looking changes nothing and loads no chunk. */
public final class RoomStations {

    private RoomStations() {}

    /** Every chunk the looks below read is loaded. */
    public static boolean loaded(ServerLevel level, Building room) {
        AABB box = room.roomBox().inflate(3);
        return level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    /** Whether the village's storage can be counted without loading anything. */
    public static boolean storageLoaded(VillageManager village, ServerLevel level) {
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (BlockPos chest : storage.getFunctionalBlocks()) if (!level.isLoaded(chest)) return false;
        }
        return true;
    }

    /** Whether the villager is in the room: on its floor, or on a chair beside it. */
    public static boolean isInside(Building room, NpcEntity npc) {
        BlockPos at = npc.blockPosition();
        Set<BlockPos> tiles = room.getNavMeshBlocks();
        if (tiles.contains(at) || tiles.contains(at.above()) || tiles.contains(at.below())) return true;
        // A chair is no floor tile: whoever sits on one is on the tile next to it.
        if (!npc.isChairSeated()) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = at.relative(side);
            if (tiles.contains(beside) || tiles.contains(beside.above()) || tiles.contains(beside.below())) return true;
        }
        return false;
    }

    /** The room's floor tiles; without the tops of tables and work blocks when {@code loaded}. */
    public static List<BlockPos> floor(ServerLevel level, @Nullable NavGraph graph, Building room, boolean loaded) {
        List<BlockPos> floor = new ArrayList<>();
        for (BlockPos tile : room.getNavMeshBlocks()) {
            if (!loaded || !TableTops.isTop(level, graph, tile) && !onThing(level, tile)) floor.add(tile.immutable());
        }
        floor.sort(null);
        return List.copyOf(floor);
    }

    /** On something hollow or narrow that {@link TableTops} takes for no table: the walls round it were drawn a block too high. */
    private static boolean onThing(ServerLevel level, BlockPos tile) {
        Block under = level.getBlockState(tile.below()).getBlock();
        return under instanceof AbstractCauldronBlock || under instanceof ComposterBlock || under instanceof HopperBlock
                || under instanceof AnvilBlock || under instanceof GrindstoneBlock || under instanceof StonecutterBlock
                || under instanceof LecternBlock;
    }

    /**
     * Work blocks standing in the room that nobody knows of, as no floor tile lies beside them: behind a chest, in a
     * corner between two others, or on top of something. Looked for from the floor through whatever stands on it with
     * nothing tall on top; a wall ends the search. One that stands in the wall of the room next door is not meant.
     */
    public static Set<BlockPos> boxedIn(VillageManager village, ServerLevel level, Building room, Predicate<BlockState> isStation) {
        Set<BlockPos> floor = room.getNavMeshBlocks();
        List<Set<BlockPos>> rooms = new ArrayList<>();
        for (Building building : village.getBuildings()) rooms.add(building.getNavMeshBlocks());
        Set<BlockPos> found = new LinkedHashSet<>();
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>(floor);
        while (!open.isEmpty()) {
            BlockPos from = open.poll();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos at = from.relative(dir);
                if (floor.contains(at) || !room.isNearRoom(at) || !seen.add(at)) continue;
                BlockState state = level.getBlockState(at);
                if (state.isAir() || state.getCollisionShape(level, at).isEmpty()) continue;
                if (isStation.test(state) && !isBesideFloor(at, rooms)) found.add(at);
                BlockPos up = at.above();
                if (!floor.contains(up) && isStation.test(level.getBlockState(up)) && !isBesideFloor(up, rooms)) found.add(up);
                if (isLow(level, up)) open.add(at);
            }
        }
        return found;
    }

    private static boolean isBesideFloor(BlockPos pos, Collection<Set<BlockPos>> rooms) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(dir);
            for (Set<BlockPos> room : rooms) if (room.contains(beside)) return true;
        }
        return false;
    }

    private static boolean isLow(ServerLevel level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.95;
    }
}
