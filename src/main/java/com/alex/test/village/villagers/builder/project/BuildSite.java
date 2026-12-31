package com.alex.test.village.villagers.builder.project;

import com.alex.test.block.ZalithPianoBlock;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.TintedGlassBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The order the Builder works through a project's cells, and what each cell needs.
 * No list is stored: a cursor index turns into a cell by formula. Clearing goes top layer
 * down; placing goes bottom layer up, solid blocks first, then the rest (torches, doors,
 * glass panes...). Each layer runs in rows that snake back and forth so the next cell is
 * usually beside the last one.
 */
public final class BuildSite {
    private BuildSite() {}

    /** He builds at most this many layers over the lowest gap in the walls, so no roof hangs over a missing one. */
    public static final int GAP_LAYERS = 3;

    /** What a cell needs now. TURN: dirt lies there already and becomes a path or farmland, for no item. */
    public enum Need { NOTHING, CLEAR, PLACE, TURN }

    /** Cells in one phase: the whole box. */
    public static int cells(Blueprint blueprint) {
        return blueprint.volume();
    }

    /** The cell (blueprint coordinates) at {@code index} of {@code phase}. */
    public static BlockPos local(Blueprint blueprint, int phase, int index) {
        int cell = cell(blueprint, phase, index);
        return new BlockPos(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell));
    }

    /** The same cell as its number in the blueprint ({@link Blueprint#index}). */
    public static int cell(Blueprint blueprint, int phase, int index) {
        int sx = blueprint.sizeX(), sz = blueprint.sizeZ(), perLayer = sx * sz;
        int layer = index / perLayer, inLayer = index % perLayer;
        int y = phase == BuildProjects.Project.CLEAR ? blueprint.sizeY() - 1 - layer : layer;
        int z = inLayer / sx, step = inLayer % sx;
        // Snake rows; odd layers also run the other way, so a layer starts where the last ended.
        if (layer % 2 == 1) z = sz - 1 - z;
        int x = (z + layer) % 2 == 0 ? step : sx - 1 - step;
        return blueprint.index(x, y, z);
    }

    /** The other way round: the index in {@code phase} of a cell inside the box. */
    public static int index(Blueprint blueprint, int phase, int x, int y, int z) {
        int sx = blueprint.sizeX(), sz = blueprint.sizeZ();
        int layer = phase == BuildProjects.Project.CLEAR ? blueprint.sizeY() - 1 - y : y;
        int row = layer % 2 == 1 ? sz - 1 - z : z, step = (z + layer) % 2 == 0 ? x : sx - 1 - x;
        return (layer * sz + row) * sx + step;
    }

    /** The layer of {@code index}, to notice when a layer ends. */
    public static int layer(Blueprint blueprint, int index) {
        return index / (blueprint.sizeX() * blueprint.sizeZ());
    }

    /**
     * Keeps {@code project.back} on the cursor's layer: at the layer's end when unset or left on another
     * layer. Once the cursor has passed it the layer is done and the cursor goes to the next layer's
     * first cell. With one Builder back stays at the end, so the cursor just runs on. True when it changed anything.
     */
    public static boolean settleBack(Blueprint blueprint, BuildProjects.Project project) {
        int perLayer = blueprint.sizeX() * blueprint.sizeZ();
        int layer = project.cursor / perLayer;
        boolean changed = false;
        if (project.back >= 0 && project.back / perLayer == layer && project.cursor > project.back) {
            project.cursor = (layer + 1) * perLayer;
            layer++;
            changed = true;
        }
        if (project.back < 0 || project.back / perLayer != layer) {
            project.back = (layer + 1) * perLayer - 1;
            changed = true;
        }
        return changed;
    }

    /**
     * The Builder at the far end is done with his cell: {@code back} goes one down. When it passes the cursor the
     * whole layer is done and the cursor goes to the next one's first cell. Said here and not left to
     * {@link #settleBack}: one below a layer's first cell lies on another layer, which there means "not set", so a
     * finished layer was run over again and again.
     */
    public static void doneAtBack(BuildProjects.Project project) {
        int perLayer = project.sizeX * project.sizeZ, layer = project.cursor / perLayer;
        boolean here = project.back >= 0 && project.back / perLayer == layer;
        project.back--;
        if (here && project.back < project.cursor) {
            project.cursor = (layer + 1) * perLayer;
            project.back = -1;
        }
    }

    /** True for a cell of the current phase already done from the far end (none with one Builder). */
    public static boolean doneFromBack(Blueprint blueprint, BuildProjects.Project project, int index) {
        int perLayer = blueprint.sizeX() * blueprint.sizeZ();
        // A back left on another layer (just after the cursor moved up, or an old save) means nothing.
        return project.back >= 0 && project.back / perLayer == project.cursor / perLayer
                && index > project.back && index / perLayer == project.back / perLayer;
    }

    /** The blueprint's state for this cell, or null when it leaves the world alone. */
    @Nullable
    public static BlockState wanted(Blueprint blueprint, BlockPos local) {
        if (!blueprint.contains(local.getX(), local.getY(), local.getZ())) return null;
        if (blueprint.paletteIndexAt(local.getX(), local.getY(), local.getZ()) == Blueprint.VOID) return null;
        return blueprint.stateAt(local.getX(), local.getY(), local.getZ());
    }

    /** Solid, light-blocking blocks go up in the first placing pass. */
    public static boolean solid(BlockState state) {
        return state.canOcclude();
    }

    /**
     * What this cell needs in {@code phase}. Clearing: anything standing where the blueprint
     * wants something else (fluids are left alone). Placing: the blueprint's block (or still water) where it
     * is missing, in the pass it belongs to; a block in the way is cleared first.
     */
    public static Need need(Level level, BlockPos pos, @Nullable BlockState wanted, int phase) {
        if (wanted == null) return Need.NOTHING;
        BlockState world = level.getBlockState(pos);
        if (world.equals(wanted)) return Need.NOTHING;
        // The right block, only changed by use (a door opened, a furnace gone out, a fence joined to a
        // new neighbour): built. Clearing it would only put it back, and every pass would do it again.
        if (WalkFeel.buildLive && builtAsWanted(world, wanted)) return Need.NOTHING;
        // The piano and its bench: never built (an older copy or a file may hold one) and never cleared away.
        if (ZalithPianoBlock.isPianoOrBench(wanted) || ZalithPianoBlock.isPianoOrBench(world)) return Need.NOTHING;
        // Any dirt already there will do for grass, podzol and mycelium: it is never dug out for them (copied
        // floors are full of these). For a path or farmland it is turned into that, or crops could not go in.
        if (BuildItems.isGround(wanted) && isDirtLike(world)) {
            return phase == BuildProjects.Project.SOLID && turns(level, pos, world, wanted) ? Need.TURN : Need.NOTHING;
        }
        // The other way round: grass (or mycelium, podzol) grows over dirt by itself. Digging it out would only
        // grow back, and every pass would do it again.
        if (WalkFeel.buildDirtGrass && wanted.is(Blocks.DIRT)
                && (world.is(Blocks.GRASS_BLOCK) || world.is(Blocks.MYCELIUM) || world.is(Blocks.PODZOL))) {
            return Need.NOTHING;
        }
        // In the Nether water is gone as soon as it is poured; in the cold it freezes, and that is as good.
        boolean water = BuildItems.isWater(wanted);
        if (water && (world.is(Blocks.ICE) || level.dimensionType().ultraWarm())) return Need.NOTHING;
        boolean worldFluid = world.getBlock() instanceof LiquidBlock;
        boolean blocking = !world.isAir() && !worldFluid && (wanted.isAir() || !world.canBeReplaced());
        if (phase == BuildProjects.Project.CLEAR) return blocking ? Need.CLEAR : Need.NOTHING;
        if (wanted.isAir() || !placedOnItsOwn(wanted)) return Need.NOTHING;
        if (solid(wanted) != (phase == BuildProjects.Project.SOLID)) return Need.NOTHING;
        if (BuildItems.of(wanted) == Items.AIR) return Need.NOTHING;
        return blocking ? Need.CLEAR : Need.PLACE;
    }

    /**
     * The same for a cell of this order. One that is taken down only ever clears, and only what the Builder put there: first
     * what hangs on the walls, and once that was gone through (the leftovers) all of it.
     */
    public static Need need(Level level, BuildProjects.Project project, int cell, BlockPos pos, @Nullable BlockState wanted) {
        if (!project.takeDown) return need(level, pos, wanted, project.phase);
        if (wanted == null || !project.within(cell) || !project.leftovers && TakeDown.later(wanted)) return Need.NOTHING;
        return TakeDown.stands(level, pos, wanted) ? Need.CLEAR : Need.NOTHING;
    }

    /** The steps {@link #work} counts. */
    public static final int TO_CLEAR = 1, TO_PLACE = 2;

    /**
     * What is left to do at this cell over all phases: {@link #TO_CLEAR}, {@link #TO_PLACE}, both or 0. Dirt that
     * still becomes a path or farmland ({@link Need#TURN}) is not counted: it costs nothing, and bare farmland
     * dries out again by itself.
     */
    public static int work(Level level, BlockPos pos, BlockState wanted) {
        int work = need(level, pos, wanted, BuildProjects.Project.CLEAR) == Need.CLEAR ? TO_CLEAR : 0;
        Need placing = need(level, pos, wanted, solid(wanted) ? BuildProjects.Project.SOLID : BuildProjects.Project.REST);
        return placing == Need.PLACE || placing == Need.CLEAR ? work | TO_PLACE : work;
    }

    /**
     * Details the game or villagers change on their own once a block stands: opened, powered, lit,
     * joined to a neighbour, grown, filled, slept in. Facing, half, slab type, axis, hinge and
     * waterlogged are not here (nothing changes them by itself), so a block the wrong way round is
     * still put right. Copied from a list, so a repeat can't throw.
     */
    private static final Set<Property<?>> LIVE = Set.copyOf(List.of(
            BlockStateProperties.OPEN, BlockStateProperties.POWERED, BlockStateProperties.LIT,
            BlockStateProperties.POWER, BlockStateProperties.TRIGGERED, BlockStateProperties.ENABLED,
            BlockStateProperties.LOCKED, BlockStateProperties.IN_WALL, BlockStateProperties.OCCUPIED,
            BlockStateProperties.SNOWY, BlockStateProperties.SIGNAL_FIRE,
            BlockStateProperties.ATTACHED, BlockStateProperties.DISARMED,
            BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH,
            BlockStateProperties.WEST, BlockStateProperties.UP, BlockStateProperties.DOWN,
            BlockStateProperties.NORTH_WALL, BlockStateProperties.EAST_WALL, BlockStateProperties.SOUTH_WALL,
            BlockStateProperties.WEST_WALL,
            BlockStateProperties.NORTH_REDSTONE, BlockStateProperties.EAST_REDSTONE,
            BlockStateProperties.SOUTH_REDSTONE, BlockStateProperties.WEST_REDSTONE,
            BlockStateProperties.STAIRS_SHAPE, BlockStateProperties.RAIL_SHAPE, BlockStateProperties.RAIL_SHAPE_STRAIGHT,
            BlockStateProperties.HAS_BOTTLE_0, BlockStateProperties.HAS_BOTTLE_1, BlockStateProperties.HAS_BOTTLE_2,
            BlockStateProperties.HAS_BOOK, BlockStateProperties.HAS_RECORD,
            BlockStateProperties.CHISELED_BOOKSHELF_SLOT_0_OCCUPIED, BlockStateProperties.CHISELED_BOOKSHELF_SLOT_1_OCCUPIED,
            BlockStateProperties.CHISELED_BOOKSHELF_SLOT_2_OCCUPIED, BlockStateProperties.CHISELED_BOOKSHELF_SLOT_3_OCCUPIED,
            BlockStateProperties.CHISELED_BOOKSHELF_SLOT_4_OCCUPIED, BlockStateProperties.CHISELED_BOOKSHELF_SLOT_5_OCCUPIED,
            BlockStateProperties.LEVEL_COMPOSTER, BlockStateProperties.LEVEL_CAULDRON, BlockStateProperties.LEVEL_HONEY,
            BlockStateProperties.BITES, BlockStateProperties.NOTE, BlockStateProperties.NOTEBLOCK_INSTRUMENT,
            BlockStateProperties.DISTANCE, BlockStateProperties.STABILITY_DISTANCE, BlockStateProperties.BOTTOM,
            BlockStateProperties.AGE_1, BlockStateProperties.AGE_2, BlockStateProperties.AGE_3, BlockStateProperties.AGE_4,
            BlockStateProperties.AGE_5, BlockStateProperties.AGE_7, BlockStateProperties.AGE_15, BlockStateProperties.AGE_25,
            BlockStateProperties.STAGE, BlockStateProperties.BAMBOO_LEAVES, BlockStateProperties.BERRIES,
            BlockStateProperties.HATCH, BlockStateProperties.DRIPSTONE_THICKNESS));

    /** Same block as the blueprint's, every difference one of the {@link #LIVE} details (or how old a plant is, a mod's too). */
    private static boolean builtAsWanted(BlockState world, BlockState wanted) {
        if (!world.is(wanted.getBlock())) return samePlant(world, wanted);
        Map<Property<?>, Comparable<?>> there = world.getValues();
        for (Map.Entry<Property<?>, Comparable<?>> entry : wanted.getValues().entrySet()) {
            if (!LIVE.contains(entry.getKey()) && !entry.getKey().getName().equals("age")
                    && !entry.getValue().equals(there.get(entry.getKey()))) return false;
        }
        return true;
    }

    /**
     * Another block, but the same plant: the tip of a vine becomes its middle as it grows (and the other way round when the
     * part under it goes), and a pumpkin or melon stem turns to its fruit.
     */
    static boolean samePlant(BlockState world, BlockState wanted) {
        if (wanted.getBlock() instanceof GrowingPlantBlock && world.getBlock() instanceof GrowingPlantBlock) {
            return BuildItems.of(world) != Items.AIR && BuildItems.of(world) == BuildItems.of(wanted);
        }
        if (wanted.is(Blocks.BAMBOO_SAPLING) && world.is(Blocks.BAMBOO)
                || wanted.is(Blocks.BIG_DRIPLEAF) && world.is(Blocks.BIG_DRIPLEAF_STEM)) return true;
        return wanted.is(Blocks.PUMPKIN_STEM) && world.is(Blocks.ATTACHED_PUMPKIN_STEM)
                || wanted.is(Blocks.MELON_STEM) && world.is(Blocks.ATTACHED_MELON_STEM);
    }

    /** The dirt there is not yet the path or farmland wanted, and can be: under a solid block it would turn back at once. */
    private static boolean turns(Level level, BlockPos pos, BlockState world, BlockState wanted) {
        return WalkFeel.buildGround && (wanted.is(Blocks.DIRT_PATH) || wanted.is(Blocks.FARMLAND))
                && !world.is(wanted.getBlock()) && wanted.canSurvive(level, pos);
    }

    private static boolean isDirtLike(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND);
    }

    /** A door, trapdoor, bed or window: nothing of the kind comes by itself, so somebody put it there. */
    static boolean furnishing(BlockState state) {
        Block block = state.getBlock();
        return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof BedBlock
                || state.is(Blocks.GLASS) || state.is(Blocks.GLASS_PANE) || block instanceof StainedGlassBlock
                || block instanceof StainedGlassPaneBlock || block instanceof TintedGlassBlock
                || state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES);
    }

    /** Upper door halves and bed heads come with their other half. */
    public static boolean placedOnItsOwn(BlockState state) {
        return BlueprintMaterials.itemsPerBlock(state) > 0;
    }

    /** The other half placed together with this one (door top, bed head), or null. */
    @Nullable
    public static BlockPos partner(BlockState state, BlockPos pos) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
            return pos.above();
        }
        if (state.hasProperty(BlockStateProperties.BED_PART) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) {
            return pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        }
        return null;
    }

    /** The other half of the door, tall flower or bed at {@code pos}, when it stands there too; else null. */
    @Nullable
    public static BlockPos otherHalf(Level level, BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            BlockPos other = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState there = level.getBlockState(other);
            return there.is(state.getBlock()) && there.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && there.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != half ? other : null;
        }
        if (state.hasProperty(BlockStateProperties.BED_PART) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            BedPart part = state.getValue(BlockStateProperties.BED_PART);
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            // The head lies the way the bed faces, as in partner().
            BlockPos other = pos.relative(part == BedPart.FOOT ? facing : facing.getOpposite());
            BlockState there = level.getBlockState(other);
            return there.is(state.getBlock()) && there.hasProperty(BlockStateProperties.BED_PART)
                    && there.getValue(BlockStateProperties.BED_PART) != part ? other : null;
        }
        return null;
    }


    /**
     * Items, fluid or power in the block, whatever mod it is from: asked the way a pipe would, from every side.
     * A vanilla {@link Container} answers for itself (its pipe view of a double chest shows the other half too).
     */
    public static boolean holdsAnything(Level level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null) return false;
        boolean container = entity instanceof Container;
        if (container && !((Container) entity).isEmpty()) return true;
        BlockState state = level.getBlockState(pos);
        for (int i = -1; i < Direction.values().length; i++) {
            Direction side = i < 0 ? null : Direction.values()[i];
            IItemHandler items = container ? null : level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, side);
            for (int slot = 0; items != null && slot < items.getSlots(); slot++) {
                if (!items.getStackInSlot(slot).isEmpty()) return true;
            }
            IFluidHandler fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, state, entity, side);
            for (int tank = 0; fluids != null && tank < fluids.getTanks(); tank++) {
                if (!fluids.getFluidInTank(tank).isEmpty()) return true;
            }
            IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, entity, side);
            if (power != null && power.getEnergyStored() > 0) return true;
        }
        return false;
    }
}
