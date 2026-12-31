package com.alex.test.village.villagers.builder.blueprint;

import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.InfestedBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.BitSet;
import java.util.List;

/**
 * Turns the blocks of a file into the ones the Builder puts there, for the items they cost: crops as they are when just
 * planted, a cauldron without its lava, stone without its silverfish, no half of a door or a bed whose other half the file does not have, and only the
 * water he pours ({@link SmallWater}). Done as a file is read, so the preview, the lists, the count and he himself all see the same, and orders
 * from before are put right as well. Reading what was written gives the same again.
 */
final class AsNew {
    private AsNew() {}

    /** Water that comes by itself once he has poured the rest, as running water does: nothing to do there. */
    private static final BlockState COMES = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);
    /** Water that is left to the player: a level that no water in a world has (it looks like 8, water that falls). */
    private static final BlockState DRY = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 15);

    /** Still water: what a Water Bucket makes. */
    static boolean isStillWater(BlockState state) {
        return state.is(Blocks.WATER) && state.getValue(LiquidBlock.LEVEL) == 0;
    }

    /** Water he leaves out ({@link SmallWater.Found#dry}), and still lava, which he never pours. */
    static boolean isLeftDry(BlockState state) {
        return state == DRY || state.is(Blocks.LAVA) && state.getValue(LiquidBlock.LEVEL) == 0;
    }

    /** One block as it is when new. */
    static BlockState of(BlockState state) {
        Block block = state.getBlock();
        // A cauldron costs a cauldron: lava and powder snow would be a gift.
        if (state.is(Blocks.LAVA_CAULDRON) || state.is(Blocks.POWDER_SNOW_CAULDRON)) return Blocks.CAULDRON.defaultBlockState();
        // Stone with silverfish in it is stone to the village, and a light without a block is no block.
        // (Not by hostStateByInfested: that fills a shared map, and files are read off the server's thread.)
        if (block instanceof InfestedBlock infested) return infested.getHostBlock().withPropertiesOf(state);
        if (state.is(Blocks.LIGHT)) {
            return state.getValue(BlockStateProperties.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        // A stem with its fruit is no item; the fruit is a block of its own.
        if (state.is(Blocks.ATTACHED_PUMPKIN_STEM)) return Blocks.PUMPKIN_STEM.defaultBlockState();
        if (state.is(Blocks.ATTACHED_MELON_STEM)) return Blocks.MELON_STEM.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.BERRIES)) state = state.setValue(BlockStateProperties.BERRIES, false);
        if (block instanceof PitcherCropBlock && isUpper(state)) return Blocks.AIR.defaultBlockState();
        if (!(block instanceof BonemealableBlock || block instanceof NetherWartBlock)) return state;
        // Not a crop's age: how far a vine still grows, how thick a bamboo is.
        if (block instanceof GrowingPlantHeadBlock || block instanceof BambooStalkBlock) return state;
        return block.getStateDefinition().getProperty("age") instanceof IntegerProperty age
                ? state.setValue(age, age.getPossibleValues().stream().min(Integer::compare).orElseThrow()) : state;
    }

    /** What only shows with the blocks around it: lone halves and water. Changes {@code cells}, and adds to {@code palette}. */
    static void tidy(int sizeX, int sizeY, int sizeZ, List<BlockState> palette, int[] cells) {
        int states = palette.size();
        boolean[] paired = new boolean[states], still = new boolean[states], floor = new boolean[states];
        boolean anyPaired = false, anyWater = false;
        for (int p = 0; p < states; p++) {
            BlockState state = palette.get(p);
            anyPaired |= paired[p] = isPaired(state);
            anyWater |= still[p] = isStillWater(state);
            floor[p] = state.isSolid();
        }
        if (anyPaired) {
            BitSet lone = new BitSet(cells.length);
            for (int cell = 0; cell < cells.length; cell++) {
                int p = cells[cell];
                if (p != Blueprint.VOID && paired[p] && !hasOther(sizeX, sizeY, sizeZ, palette, cells, cell)) lone.set(cell);
            }
            if (!lone.isEmpty()) put(palette, cells, lone, Blocks.AIR.defaultBlockState());
        }
        if (!anyWater) return;
        BitSet water = new BitSet(cells.length), under = new BitSet(cells.length), open = new BitSet(cells.length);
        for (int cell = 0; cell < cells.length; cell++) {
            int p = cells[cell];
            if (p == Blueprint.VOID || p < states && floor[p]) under.set(cell);    // what the file leaves alone is ground, most likely
            else if (palette.get(p).isAir()) open.set(cell);
            else if (still[p]) water.set(cell);
        }
        SmallWater.Found found = SmallWater.find(sizeX, sizeY, sizeZ, water, under, open, false);
        put(palette, cells, found.comes(), COMES);
        put(palette, cells, found.dry(), DRY);
    }

    private static void put(List<BlockState> palette, int[] cells, BitSet where, BlockState state) {
        if (where.isEmpty()) return;
        int at = palette.indexOf(state);
        if (at < 0) {
            at = palette.size();
            palette.add(state);
        }
        for (int cell = where.nextSetBit(0); cell >= 0; cell = where.nextSetBit(cell + 1)) cells[cell] = at;
    }

    /** A block that only ever stands with its other half. Not the pitcher crop: it is one block high while it is young. */
    private static boolean isPaired(BlockState state) {
        Block block = state.getBlock();
        return block instanceof BedBlock || (block instanceof DoorBlock || block instanceof DoublePlantBlock && !(block instanceof PitcherCropBlock))
                && state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
    }

    private static boolean isUpper(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
    }

    private static boolean hasOther(int sizeX, int sizeY, int sizeZ, List<BlockState> palette, int[] cells, int cell) {
        BlockState state = palette.get(cells[cell]);
        int x = cell % sizeX, z = cell / sizeX % sizeZ, y = cell / (sizeX * sizeZ);
        if (state.getBlock() instanceof BedBlock) {
            boolean foot = state.getValue(BedBlock.PART) == BedPart.FOOT;
            var toOther = foot ? state.getValue(BedBlock.FACING) : state.getValue(BedBlock.FACING).getOpposite();
            x += toOther.getStepX();
            z += toOther.getStepZ();
            if (x < 0 || z < 0 || x >= sizeX || z >= sizeZ) return false;
            int p = cells[(y * sizeZ + z) * sizeX + x];
            if (p == Blueprint.VOID) return false;
            BlockState other = palette.get(p);
            return other.is(state.getBlock()) && other.getValue(BedBlock.FACING) == state.getValue(BedBlock.FACING)
                    && (other.getValue(BedBlock.PART) == BedPart.FOOT) != foot;
        }
        boolean upper = isUpper(state);
        y += upper ? -1 : 1;
        if (y < 0 || y >= sizeY) return false;
        int p = cells[(y * sizeZ + z) * sizeX + x];
        return p != Blueprint.VOID && palette.get(p).is(state.getBlock()) && isUpper(palette.get(p)) != upper;
    }
}
