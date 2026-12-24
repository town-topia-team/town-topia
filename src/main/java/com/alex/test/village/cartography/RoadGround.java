package com.alex.test.village.cartography;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.villagers.builder.copy.PlacedLand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import com.alex.test.util.Legacy;

/**
 * Which ground may become road: the land itself, and dirt, sand or gravel somebody put down (a levelled yard is where
 * a road goes). Never a room, a pen, a field, water, placed stone or a block somebody worked. Only loaded land is
 * asked. Made for one look, for the village as it is now.
 */
public final class RoadGround {

    /** Height not known yet. */
    public static final int ANYWHERE = Integer.MIN_VALUE;

    /** What a place on the map is good for. */
    public enum Verdict {
        /** Can be laid. */
        FREE,
        /** The road block is there already. */
        THERE,
        /** Can't be laid as things are. */
        NO,
        /** Nobody can tell: the land is not loaded. */
        UNKNOWN
    }

    /** {@code pos} is the ground block itself; null unless it can be laid or is there. */
    public record Look(Verdict verdict, @Nullable BlockPos pos) {
        private static final Look NO = new Look(Verdict.NO, null), UNKNOWN = new Look(Verdict.UNKNOWN, null);
    }

    private final ServerLevel level;
    private final PlacedLand placed;
    private final List<Building> rooms;

    public RoadGround(VillageManager village, ServerLevel level) {
        this.level = level;
        placed = PlacedLand.get(level);
        rooms = new ArrayList<>(village.getBuildings());
    }

    public static Block block(MapRoads.Kind kind) {
        return switch (kind) {
            case PATH -> Blocks.DIRT_PATH;
            case GRAVEL -> Blocks.GRAVEL;
            case COBBLESTONE -> Blocks.COBBLESTONE;
            case STONE_BRICKS -> Blocks.STONE_BRICKS;
        };
    }

    /** The block a saved name means; air for one that is gone from the game. */
    public static Block byName(String name) {
        Identifier id = name.isEmpty() ? null : Identifier.tryParse(name);
        return id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(id);
    }

    public static String nameOf(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    /**
     * Looks at one place for a road of this kind; {@code near} is the height of the road beside it, if there is any,
     * and {@code ours} says an older road of the village lies there, which may be laid over whatever it is made of.
     */
    public Look look(MapRoads.Kind kind, int x, int z, int near, boolean ours) {
        if (!level.isLoaded(new BlockPos(x, 0, z))) return Look.UNKNOWN;
        BlockPos pos = surface(x, z, near);
        if (pos == null || inRoom(pos.above())) return Look.NO;
        BlockState state = level.getBlockState(pos);
        if (state.is(block(kind))) return isFree(pos.above()) ? new Look(Verdict.THERE, pos) : Look.NO;
        return (ours && pos.getY() == near && kindOf(state) != null || mayBecome(kind, pos, state)) && isFree(pos.above()) ? new Look(Verdict.FREE, pos) : Look.NO;
    }

    /** Whether the ground block here may be made into this road. */
    private boolean mayBecome(MapRoads.Kind kind, BlockPos pos, BlockState state) {
        if (kind.dug()) return canDig(state) && !amongField(pos);
        if (state.hasBlockEntity() || state.getBlock() instanceof BrushableBlock || state.is(Blocks.FARMLAND)) return false;
        if (block(kind) instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()))) return false;
        return placed.isRoadGround(pos, state) && !state.is(Tags.Blocks.ORES) && !amongField(pos);
    }

    /** Ground a shovel makes a path of, as in a player's hand. */
    public static boolean canDig(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL)
                || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.MYCELIUM) || state.is(Blocks.ROOTED_DIRT);
    }

    /** A bare block in the middle of a field: dug dry a moment ago, tilled again soon. */
    private boolean amongField(BlockPos pos) {
        int soil = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) if (level.getBlockState(pos.relative(side)).is(Blocks.FARMLAND)) soil++;
        return soil >= 3;
    }

    /** Whether the feet are in a room or right at its walls, in a pen or over a dig site. */
    public boolean inRoom(BlockPos feet) {
        for (Building room : rooms) {
            if (room.isNearRoom(feet)) return true;
            if (room instanceof RanchBuilding ranch && ranch.getNavMeshBlocks().contains(feet)) return true;
            if (room instanceof DigSiteBuilding site && site.isRingHole(feet.getX(), feet.getZ())) return true;
        }
        return false;
    }

    /** Room to walk over the road: nothing there, or plants that go when it is laid. */
    public boolean isFree(BlockPos feet) {
        BlockState at = level.getBlockState(feet), over = level.getBlockState(feet.above());
        return (at.isAir() || clears(at)) && at.getFluidState().isEmpty()
                && over.getFluidState().isEmpty() && over.getCollisionShape(level, feet.above()).isEmpty();
    }

    /** Grass, flowers and snow go for a road; saplings, crops, torches and all else somebody put there stay. */
    public static boolean clears(BlockState state) {
        if (state.getBlock() instanceof SnowLayerBlock) return state.getValue(SnowLayerBlock.LAYERS) <= 2;
        if (!state.getFluidState().isEmpty()) return false;
        return state.is(BlockTags.SMALL_FLOWERS) || Legacy.isTallFlower(state) || state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN) || state.is(Blocks.DEAD_BUSH)
                || state.is(Blocks.PINK_PETALS) || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM);
    }

    /** The ground block at a place: beside the road that is there already, else what is seen from above. */
    @Nullable
    private BlockPos surface(int x, int z, int near) {
        if (near != ANYWHERE) {
            for (int step : new int[] {0, 1, -1, 2, -2, 3, -3}) {
                BlockPos pos = new BlockPos(x, near + step, z);
                if (isGround(pos)) return pos;
            }
        }
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        // Thick snow lies on the ground, it is not the ground.
        for (int y = top; y > top - 3; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            if (isGround(pos)) return pos;
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !clears(state)) return null;
        }
        return null;
    }

    /** A block to stand on, with nothing in the way above it. */
    private boolean isGround(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.DIRT_PATH) && !state.isFaceSturdy(level, pos, Direction.UP)) return false;
        return isFree(pos.above()) || state.is(Blocks.DIRT_PATH);
    }

    // =========================================================================
    // Paths that are there already
    // =========================================================================

    /**
     * The path a click means: every block of it that hangs together, up and down slopes too (x, y, z, ...). Rooms are
     * left out. Null when there is no path of a road's kind there.
     */
    @Nullable
    public Found pathAt(int x, int z, int[] land) {
        BlockPos start = null;
        MapRoads.Kind kind = null;
        // A click on a map from far off is not exact: the nearest path within two blocks counts.
        double best = 3;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                double away = Math.hypot(dx, dz);
                if (away >= best || !level.isLoaded(new BlockPos(x + dx, 0, z + dz))) continue;
                BlockPos pos = surface(x + dx, z + dz, ANYWHERE);
                MapRoads.Kind there = pos == null || inRoom(pos.above()) ? null : kindOf(level.getBlockState(pos));
                if (there == null) continue;
                best = away;
                start = pos;
                kind = there;
            }
        }
        if (start == null) return null;
        java.util.LinkedHashSet<Long> seen = new java.util.LinkedHashSet<>();
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>();
        List<BlockPos> blocks = new ArrayList<>();
        seen.add(column(start));
        open.add(start);
        Block block = block(kind);
        while (!open.isEmpty() && blocks.size() < MapRoads.MOST_TAKEN) {
            BlockPos at = open.poll();
            blocks.add(at);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int nx = at.getX() + dx, nz = at.getZ() + dz;
                    if (nx >> 4 < land[0] || nz >> 4 < land[1] || nx >> 4 > land[2] || nz >> 4 > land[3]) continue;
                    if (!level.isLoaded(new BlockPos(nx, 0, nz))) continue;
                    for (int dy : new int[] {0, 1, -1}) {
                        BlockPos next = new BlockPos(nx, at.getY() + dy, nz);
                        if (!level.getBlockState(next).is(block) || !isFree(next.above()) || inRoom(next.above())) continue;
                        if (seen.add(column(next))) open.add(next);
                        break;
                    }
                }
            }
        }
        int[] places = new int[blocks.size() * 3];
        for (int i = 0; i < blocks.size(); i++) {
            places[i * 3] = blocks.get(i).getX();
            places[i * 3 + 1] = blocks.get(i).getY();
            places[i * 3 + 2] = blocks.get(i).getZ();
        }
        return new Found(kind, places, !open.isEmpty());
    }

    /** A path in the world; {@code cut} when it goes on past what one click takes. */
    public record Found(MapRoads.Kind kind, int[] blocks, boolean cut) {}

    private static long column(BlockPos pos) { return (long) pos.getX() << 32 | pos.getZ() & 0xFFFFFFFFL; }

    @Nullable
    private static MapRoads.Kind kindOf(BlockState state) {
        for (MapRoads.Kind kind : MapRoads.Kind.values()) if (state.is(block(kind))) return kind;
        return null;
    }
}
