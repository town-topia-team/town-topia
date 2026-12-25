package com.alex.test.village;

import com.alex.test.block.WoodenChairBlock;
import com.alex.test.block.ZalithPianoBenchBlock;
import com.alex.test.village.nav.TableTop;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import com.alex.test.DynamicVillages;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Off the tables (12-21, walking plan R1): whether a map tile is the top of a table, a counter or a bench. Standing and
 * chatting spots skip these tiles. The shape rule is {@link TableTop}; this side checks the block under the tile (its
 * shape, and under the open sky that it is a table block: {@link #TABLE_TOPS}) and asks
 * the village's map for standing heights.
 */
public final class TableTops {

    /**
     * Blocks a table, a counter or a desk outdoors is made of (data/towntopia/tags/block/table_tops.json): slabs, stairs,
     * carpets, pressure plates, work blocks, barrels and furniture mods' tables. Packs and mods add their own. The shape
     * alone also took one-wide wall walks, narrow bridges and raised paths between farm plots for tables. Those are under
     * the open sky; with something overhead the shape is enough, so a table of planks or logs indoors still counts.
     */
    public static final TagKey<Block> TABLE_TOPS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "table_tops"));

    private TableTops() {}

    /**
     * Whether the tile with its feet at {@code tile} is a table top. False with no map, or no map tile there. Blocks in a
     * chunk not loaded read as nothing (never loaded for this): the marks for routes run over the whole map.
     */
    public static boolean isTop(Level level, @Nullable NavGraph graph, BlockPos tile) {
        if (graph == null) return false;
        NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
        if (node == null || node.climb || node.portal || !node.isRoutable()) return false;
        if (levelAllRound(graph, node)) return false;
        if (!flatTop(level, tile) || openSky(level, tile) && !tableBlock(level, tile)) return false;
        return TableTop.narrowRaised(tile.getX(), tile.getY(), tile.getZ(), new TableTop.Tiles() {
            @Override
            public double stand(int x, int y, int z) {
                NavNode n = graph.nodeAt(x, y, z);
                return n == null || n.climb || !n.isRoutable() ? Double.NaN : n.standY;
            }

            @Override
            public boolean top(int x, int y, int z) {
                return flatTop(level, new BlockPos(x, y, z));
            }

            @Override
            public boolean seat(int x, int y, int z) {
                BlockPos at = new BlockPos(x, y, z);
                return level.isLoaded(at) && isSeat(level.getBlockState(at));
            }
        });
    }

    /**
     * Whether nobody would stroll to stand on this tile: a marked table top ({@link NavGraph#tableTops}), or the top of a
     * work block lower or narrower than a full one, which {@link #isTop} does not know (an enchanting table is 3/4 high).
     * Cheap, map only. For picking a spot; routes do not ask it.
     */
    public static boolean isPerch(NavGraph graph, NavNode node) {
        Block b = node.surfaceBlock;
        return b instanceof EnchantingTableBlock || b instanceof AnvilBlock || b instanceof StonecutterBlock
                || b instanceof GrindstoneBlock || b instanceof LecternBlock
                || graph.tableTops().contains(NavNode.key(node.x, node.feetY, node.z));
    }

    /**
     * The quick no for most of the map, from the map alone: level ground on all four sides, none of it a stair. The full
     * rule says no there too (each way the run is three wide, or it meets a level tile that is no table; only a stair
     * hidden under a neighbour's floor block could say otherwise, and no is the safe answer), so this spares block reads.
     */
    private static boolean levelAllRound(NavGraph graph, NavNode node) {
        int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] w : ways) {
            NavNode n = graph.nodeAt(node.x + w[0], node.feetY, node.z + w[1]);
            if (n == null || n.climb || !n.isRoutable() || Math.abs(n.standY - node.standY) > 0.25
                    || n.surfaceBlock instanceof StairBlock) return false;
        }
        return true;
    }

    /**
     * Nothing over the head of someone standing on the tile (leaves don't count, glass does). The height is the first
     * free block above the ground: the tile's own, or one up when a carpet or a slab lies in the tile.
     */
    private static boolean openSky(Level level, BlockPos tile) {
        return level.isLoaded(tile) && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                tile.getX(), tile.getZ()) <= tile.getY() + 1;
    }

    /**
     * The tile is made of a table block ({@link #TABLE_TOPS}): the block stood on (a top slab, an upside-down stair, a work
     * block, a barrel, a modded table, a carpet laid on a fence), or a carpet or a pressure plate lying on it, which the map
     * puts in the feet cell itself (NavGraph: a floor covering, a plate the feet go through).
     */
    static boolean tableBlock(Level level, BlockPos tile) {
        BlockPos under = tile.below();
        if (level.isLoaded(under) && level.getBlockState(under).is(TABLE_TOPS)) return true;
        return level.isLoaded(tile) && level.getBlockState(tile).is(TABLE_TOPS);
    }

    /** A chair, a bench, or a stair right way up (a seat in many a player's tavern). */
    public static boolean isSeat(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof WoodenChairBlock || b instanceof ZalithPianoBenchBlock) return true;
        return b instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM;
    }

    /**
     * Stood on as a table is: the block under the feet has a flat, full top about a block up (a full block, a top slab, an
     * upside-down stair, a barrel), or it is a carpet laid on a fence. Not a stair, a slab or a path step.
     */
    static boolean flatTop(Level level, BlockPos tile) {
        BlockPos under = tile.below();
        if (!level.isLoaded(under)) return false;
        BlockState s = level.getBlockState(under);
        if (s.getBlock() instanceof CarpetBlock) {
            return level.isLoaded(under.below()) && level.getBlockState(under.below()).getBlock() instanceof FenceBlock;
        }
        VoxelShape shape = s.getShape(level, under);
        if (shape.isEmpty()) return false;
        double top = shape.max(Direction.Axis.Y);
        return top >= 0.9 && top <= 1.01 && Block.isFaceFull(shape, Direction.UP);
    }
}
