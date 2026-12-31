package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Taking a building down again (round 19 of the 12-28 plan): which blocks of the world are still the Builder's, what has to
 * go along with one of them, and what comes back for it. Only cells he filled himself ({@link PlacedCells}), only while his
 * block stands there, and never one that something of somebody else's hangs on.
 */
public final class TakeDown {
    private TakeDown() {}

    /** Most blocks that go along with one (a long vine); with more it stays. */
    private static final int MOST_ALONG = 256;
    /** A fall this deep hurts: nobody is let down so far, he himself neither. */
    public static final int DEEP = 4;

    // =========================================================================
    // Still his
    // =========================================================================

    /** The block he put here still stands. */
    public static boolean stands(Level level, BlockPos pos, BlockState wanted) {
        return same(level.getBlockState(pos), wanted);
    }

    /**
     * The same block, however it was turned, opened or grown since; not one that more was put on (a second slab, another
     * candle). Dirt and what grows on it are one, copper is when it went green or was waxed, and so is his water as ice.
     */
    static boolean same(BlockState world, BlockState wanted) {
        if (BuildItems.isWater(wanted)) return BuildItems.isWater(world) || world.is(Blocks.ICE);
        if (world.isAir()) return false;
        if (world.is(wanted.getBlock())) {
            int there = BlueprintMaterials.itemsPerBlock(world);
            return there > 0 && there <= BlueprintMaterials.itemsPerBlock(wanted);
        }
        if (earth(wanted)) return earth(world);
        return BuildSite.samePlant(world, wanted) || copper(world, wanted)
                || wanted.is(Blocks.CAULDRON) && world.is(Blocks.WATER_CAULDRON);
    }

    private static boolean earth(BlockState state) {
        return state.is(Blocks.DIRT) || BuildItems.isGround(state);
    }

    private static boolean copper(BlockState world, BlockState wanted) {
        Block own = unwaxed(wanted.getBlock());
        return own instanceof WeatheringCopper
                && WeatheringCopper.getFirst(own) == WeatheringCopper.getFirst(unwaxed(world.getBlock()));
    }

    private static Block unwaxed(Block block) {
        return HoneycombItem.WAX_OFF_BY_BLOCK.get().getOrDefault(block, block);
    }

    /** The first pass leaves these: walls and floors, which the rest hangs on, and the ladders he still climbs. */
    static boolean later(BlockState wanted) {
        return BuildSite.solid(wanted) || wanted.is(BlockTags.CLIMBABLE);
    }

    // =========================================================================
    // What goes when he takes one out
    // =========================================================================

    /**
     * Taking out one block.
     *
     * @param cells the block, its other half, and what would fall off without them, each after what holds it
     * @param frame the empty item frame on it that he had hung for the building's token
     * @param why   why it has to stay; null when it can go
     */
    public record Load(List<BlockPos> cells, @Nullable ItemFrame frame, @Nullable PutOff why) {
        public static Load stays(PutOff why) {
            return new Load(List.of(), null, why);
        }
    }

    /** What goes with his block at {@code pos}, or why it stays. */
    public static Load load(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, BlockPos pos) {
        Set<BlockPos> gone = new LinkedHashSet<>();
        List<BlockPos> next = new ArrayList<>();
        add(level, gone, next, pos.immutable());
        WithoutBlocks without = new WithoutBlocks(level, gone);
        for (int i = 0; i < next.size(); i++) {
            BlockPos at = next.get(i);
            BlockState state = level.getBlockState(at);
            boolean own = his(project, blueprint, at, state);
            if (own || BuildSite.otherHalf(level, at, state) != null) {
                if (holdsAnything(level, at)) return Load.stays(PutOff.HOLDS_SOMETHING);
                if (state.hasProperty(BlockStateProperties.OCCUPIED) && state.getValue(BlockStateProperties.OCCUPIED)) {
                    return Load.stays(PutOff.IN_USE);
                }
            }
            boolean water = own && (BuildItems.isWater(state) || state.is(Blocks.ICE));
            for (Direction side : Direction.values()) {
                BlockPos beside = at.relative(side);
                if (gone.contains(beside) || !level.hasChunkAt(beside)) continue;
                BlockState there = level.getBlockState(beside);
                if (water && water(project, blueprint, beside, there)) {
                    // His whole pool at once: between two sources a new one would come by itself.
                    add(level, gone, next, beside.immutable());
                    continue;
                }
                // Sand and anvils stand anywhere, and come down once nothing is under them.
                boolean drops = side == Direction.UP && there.getBlock() instanceof Fallable;
                if (there.isAir() || !drops && without.holds(there, beside)) continue;
                // It would fall. His own comes along, and what grew there; anything else is somebody's, and keeps its hold.
                if (!his(project, blueprint, beside, there) && !grows(there) && !there.canBeReplaced()
                        || next.size() >= MOST_ALONG) return Load.stays(PutOff.HOLDS_UP);
                add(level, gone, next, beside.immutable());
            }
        }
        ItemFrame frame = null;
        AABB around = new AABB(pos);
        for (BlockPos at : next) around = around.minmax(new AABB(at));
        for (BlockAttachedEntity thing : level.getEntitiesOfClass(BlockAttachedEntity.class, around.inflate(1))) {
            if (next.stream().noneMatch(at -> hangsOn(thing, at))) continue;
            if (!(thing instanceof ItemFrame own) || !own.getItem().isEmpty() || !own.getPos().equals(project.token.hungAt)) {
                return Load.stays(PutOff.HOLDS_UP);
            }
            frame = own;
        }
        return new Load(List.copyOf(next), frame, null);
    }

    private static void add(ServerLevel level, Set<BlockPos> gone, List<BlockPos> next, BlockPos pos) {
        if (gone.add(pos)) next.add(pos);
        BlockPos other = BuildSite.otherHalf(level, pos, level.getBlockState(pos));
        if (other != null && gone.add(other)) next.add(other);
    }

    /** He filled this cell, and his block is what stands there. */
    public static boolean his(BuildProjects.Project project, Blueprint blueprint, BlockPos pos, BlockState world) {
        BlockState wanted = BuildSite.wanted(blueprint, pos.subtract(project.origin));
        return wanted != null && project.placed.has(cell(project, blueprint, pos)) && same(world, wanted);
    }

    private static boolean water(BuildProjects.Project project, Blueprint blueprint, BlockPos pos, BlockState world) {
        BlockState wanted = BuildSite.wanted(blueprint, pos.subtract(project.origin));
        return wanted != null && BuildItems.isWater(wanted) && his(project, blueprint, pos, world);
    }

    /** Items, fluid or power, a book on the lectern, food on the fire, bees at home. */
    private static boolean holdsAnything(Level level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity instanceof LecternBlockEntity lectern) return lectern.hasBook();
        if (entity instanceof CampfireBlockEntity fire) return fire.getItems().stream().anyMatch(food -> !food.isEmpty());
        if (entity instanceof BeehiveBlockEntity hive) return !hive.isEmpty();
        return entity != null && BuildSite.holdsAnything(level, pos);
    }

    /** Came by itself out of what he planted, or is a harvest on his ground: it goes along, and to the village. */
    private static boolean grows(BlockState state) {
        Block block = state.getBlock();
        return block instanceof CropBlock || block instanceof StemBlock || block instanceof AttachedStemBlock
                || block instanceof NetherWartBlock || block instanceof CocoaBlock || block instanceof SweetBerryBushBlock
                || block instanceof SugarCaneBlock || block instanceof CactusBlock || block instanceof BambooStalkBlock
                || block instanceof GrowingPlantBlock;
    }

    /** The picture, frame or leash would come off without this block (as in {@code HangingEntity.survives}). */
    private static boolean hangsOn(BlockAttachedEntity thing, BlockPos pos) {
        if (!(thing instanceof HangingEntity hanging)) return thing.getPos().equals(pos);
        Direction out = hanging.getDirection();
        return hanging.getBoundingBox().move(-0.5 * out.getStepX(), -0.5 * out.getStepY(), -0.5 * out.getStepZ()).deflate(1.0E-7)
                .intersects(new AABB(pos));
    }

    // =========================================================================
    // What comes back
    // =========================================================================

    /**
     * What his block here had cost: stone stays stone and glass glass. Copper comes back as it looks now. Nothing for water
     * (its bucket went back when he poured it) and for a cake somebody ate from.
     */
    static List<ItemStack> gives(BlockState world, BlockState wanted) {
        if (BuildItems.isWater(wanted)) return List.of();
        if (world.hasProperty(BlockStateProperties.BITES) && world.getValue(BlockStateProperties.BITES) > 0) return List.of();
        BlockState paid = world.is(wanted.getBlock()) || copper(world, wanted) ? world : wanted;
        List<ItemStack> out = new ArrayList<>();
        Item item = BuildItems.of(paid), plant = BuildItems.plant(paid);
        if (item != Items.AIR) out.add(new ItemStack(item, BuildItems.count(paid, item)));
        if (plant != Items.AIR) out.add(new ItemStack(plant));
        return out;
    }

    /** What is ripe on his plant, or grew on his ground: {@code paid} of it is his own seed, which comes back by itself. */
    private static List<ItemStack> harvest(ServerLevel level, BlockPos pos, BlockState state, List<ItemStack> paid) {
        if (!grows(state) || !paid.isEmpty() && !ripe(state)) return List.of();
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack drop : Block.getDrops(state, level, pos, level.getBlockEntity(pos))) {
            for (ItemStack seed : paid) if (drop.is(seed.getItem())) drop.shrink(seed.getCount());
            if (!drop.isEmpty()) out.add(drop);
        }
        return out;
    }

    /** Something that comes back, and whose it is. */
    public record Back(ItemStack stack, PlacedCells.Payer whose, BlockPos at) {}

    /** What taking this out brings: what his blocks had cost, to whoever paid for them, and the harvest and his frame to the village. */
    public static List<Back> brings(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, Load load) {
        List<Back> out = new ArrayList<>();
        for (BlockPos at : load.cells()) {
            BlockState state = level.getBlockState(at);
            List<ItemStack> paid = List.of();
            if (his(project, blueprint, at, state)) {
                paid = gives(state, BuildSite.wanted(blueprint, at.subtract(project.origin)));
                PlacedCells.Payer whose = project.placed.payer(cell(project, blueprint, at));
                if (!whose.free()) for (ItemStack stack : paid) out.add(new Back(stack, whose, at));
            }
            for (ItemStack grown : harvest(level, at, state, paid)) out.add(new Back(grown, PlacedCells.Payer.VILLAGE, at));
        }
        if (load.frame() != null) out.add(new Back(new ItemStack(SiteTally.FRAME), PlacedCells.Payer.VILLAGE, load.frame().getPos()));
        return out;
    }

    private static int cell(BuildProjects.Project project, Blueprint blueprint, BlockPos pos) {
        BlockPos local = pos.subtract(project.origin);
        return blueprint.index(local.getX(), local.getY(), local.getZ());
    }

    /**
     * Out of the world with all of it. First every block and only then their neighbours are told: a torch or a door's other
     * half would else fall off as an item. {@code changed} hears of each place, before the order forgets that it was his.
     */
    public static void takeOut(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, Load load, Consumer<BlockPos> changed) {
        if (load.frame() != null) load.frame().discard();
        List<BlockState> were = new ArrayList<>(), left = new ArrayList<>();
        List<Integer> own = new ArrayList<>();
        for (BlockPos at : load.cells()) {
            BlockState state = level.getBlockState(at), wanted = BuildSite.wanted(blueprint, at.subtract(project.origin));
            if (his(project, blueprint, at, state)) own.add(cell(project, blueprint, at));
            were.add(state);
            // Water a player let into his fence stays, as when they break it. What the blueprint had in it goes too.
            boolean theirs = !BuildItems.isWater(state) && !state.getFluidState().isEmpty()
                    && (wanted == null || wanted.getFluidState().isEmpty());
            left.add(theirs ? state.getFluidState().createLegacyBlock() : Blocks.AIR.defaultBlockState());
        }
        for (int i = 0; i < were.size(); i++) {
            level.setBlock(load.cells().get(i), left.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (int i = 0; i < were.size(); i++) {
            BlockPos at = load.cells().get(i);
            level.updateNeighborsAt(at, were.get(i).getBlock());
            were.get(i).updateIndirectNeighbourShapes(level, at, Block.UPDATE_CLIENTS);
            left.get(i).updateNeighbourShapes(level, at, Block.UPDATE_CLIENTS);
            changed.accept(at);
        }
        for (int cell : own) project.placed.remove(cell);
    }

    private static boolean ripe(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock crop) return crop.isMaxAge(state);
        if (block instanceof NetherWartBlock) return state.getValue(NetherWartBlock.AGE) == NetherWartBlock.MAX_AGE;
        if (block instanceof CocoaBlock) return state.getValue(CocoaBlock.AGE) == CocoaBlock.MAX_AGE;
        return block instanceof SweetBerryBushBlock && state.getValue(SweetBerryBushBlock.AGE) > 1;
    }

    // =========================================================================
    // Nobody falls
    // =========================================================================

    /** How many empty places in his pack this takes, at most. */
    public static int slots(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, Load load) {
        Set<Item> kinds = new HashSet<>();
        for (Back back : brings(level, project, blueprint, load)) {
            if (back.whose().equals(PlacedCells.Payer.VILLAGE)) kinds.add(back.stack().getItem());
        }
        // A harvest is thrown like dice: another look may bring a kind more.
        return kinds.size() + (load.cells().stream().anyMatch(at -> grows(level.getBlockState(at))) ? 1 : 0);
    }

    /** How far whoever stands on this block comes down when it goes; {@link #DEEP} for that and anything more. */
    public static int fall(Level level, BlockPos floor) {
        int down = 1;
        for (BlockPos at = floor.below(); down < DEEP; at = at.below(), down++) {
            if (!level.getFluidState(at).isEmpty() || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) break;
        }
        return down;
    }

    /** No place to stand while he takes things down: on a high floor of the building, which goes under his feet. */
    public static boolean highFloor(Level level, BuildProjects.Project project, Blueprint blueprint, BlockPos feet) {
        // On a slab his feet are in its own cell.
        for (BlockPos floor : List.of(feet, feet.below())) {
            BlockPos local = floor.subtract(project.origin);
            if (!blueprint.contains(local.getX(), local.getY(), local.getZ())
                    || !project.placed.has(blueprint.index(local.getX(), local.getY(), local.getZ())) || !level.hasChunkAt(floor)) continue;
            if (his(project, blueprint, floor, level.getBlockState(floor))
                    && !level.getBlockState(floor).getCollisionShape(level, floor).isEmpty() && fall(level, floor) >= DEEP) return true;
        }
        return false;
    }
}
