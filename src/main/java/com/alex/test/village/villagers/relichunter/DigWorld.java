package com.alex.test.village.villagers.relichunter;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.InfestedBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.DyeColor;

/**
 * The Minecraft side of the dig rules: what a block in the pit is to
 * {@link DigOrder} and {@link RefillOrder}, what brushing it gives, and the
 * ladder. Unloaded blocks are never read (reading one would load its chunk):
 * they count as neither soil nor open, so nothing is dug or filled there.
 */
public final class DigWorld implements DigGrid {

    private final ServerLevel level;
    private final boolean brush;
    private final boolean pickaxe;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    /** The pit to a brush alone: {@link #soil} is earth only. */
    public DigWorld(ServerLevel level) {
        this(level, true, false);
    }

    /** The pit to these tools: a brush digs earth, a pickaxe natural stone ({@link #isStone}). */
    public DigWorld(ServerLevel level, boolean brush, boolean pickaxe) {
        this.level = level;
        this.brush = brush;
        this.pickaxe = pickaxe;
    }

    @Nullable
    private BlockState state(int x, int y, int z) {
        pos.set(x, y, z);
        if (!level.isLoaded(pos)) return null;
        return level.getBlockState(pos);
    }

    @Override
    public boolean soil(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && (brush && isSoil(state) || pickaxe && isStone(level, pos, state));
    }

    @Override
    public boolean ground(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && (isSoil(state) || isStone(level, pos, state));
    }

    @Override
    public int standBelow(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && !isSoil(state) ? STONE_STAND_BELOW : EARTH_STAND_BELOW;
    }

    /** How far under a block's own layer the Relic Hunter may stand to brush it, and to cut it. */
    public static final int EARTH_STAND_BELOW = 2, STONE_STAND_BELOW = 3;

    @Override
    public boolean floor(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && isFloor(state.getCollisionShape(level, pos), state);
    }

    @Override
    public boolean falls(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && state.getBlock() instanceof Fallable;
    }

    /** Something to step onto: solid, no higher than a block (not a fence or a wall), dry. */
    public static boolean isFloor(VoxelShape shape, BlockState state) {
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) <= 1.0 && state.getFluidState().isEmpty();
    }

    @Override
    public boolean open(int x, int y, int z) {
        BlockState state = state(x, y, z);
        if (state == null) return false;
        if (!state.getFluidState().isEmpty()) return false;
        // A rung has a collision plate, but the column under it is still
        // open pit: read as solid, the ladder column stopped at its first rung.
        if (state.getBlock() instanceof LadderBlock) return true;
        return state.getCollisionShape(level, pos).isEmpty();
    }

    @Override
    public boolean hazard(int x, int y, int z) {
        BlockState state = state(x, y, z);
        return state != null && !state.getFluidState().isEmpty();
    }

    /** Blocks a Relic Hunter brushes: earth, sand, gravel, clay and mud. Never stone or anything built. */
    public static boolean isSoil(BlockState state) {
        Block block = state.getBlock();
        return state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(BlockTags.SAND) || block == Blocks.GRAVEL
                || block == Blocks.SUSPICIOUS_GRAVEL || block == Blocks.CLAY
                || block == Blocks.MUDDY_MANGROVE_ROOTS;
    }

    /**
     * Natural stone a Relic Hunter cuts with a pickaxe (2026-12-21): the stones caves are made of,
     * ore, sandstone, a silverfish's stone (it breaks to nothing), and in the badlands the bands of
     * terracotta. Never cobblestone, bricks or anything else only a builder puts down.
     */
    public static boolean isStone(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) return false;
        Block block = state.getBlock();
        if (block instanceof InfestedBlock infested) state = infested.getHostBlock().defaultBlockState();
        if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Tags.Blocks.ORES)
                || block == Blocks.SANDSTONE || block == Blocks.RED_SANDSTONE) return true;
        return BADLANDS_BANDS.contains(block) && level.getBiome(pos).is(BiomeTags.IS_BADLANDS);
    }

    /** The terracotta the badlands' hills are striped with; anywhere else somebody built with it. */
    private static final Set<Block> BADLANDS_BANDS = Set.of(Blocks.TERRACOTTA, dyed(DyeColor.WHITE), dyed(DyeColor.ORANGE),
            dyed(DyeColor.YELLOW), dyed(DyeColor.BROWN), dyed(DyeColor.RED), dyed(DyeColor.LIGHT_GRAY));

    /** 26.3 keeps the sixteen dyed terracottas as one set, picked by colour. */
    private static Block dyed(DyeColor colour) {
        return Blocks.DYED_TERRACOTTA.pick(colour);
    }

    /**
     * What one brushed block gives on its own, before any find: the plain
     * block (its kind as {@code keep_finds} names it), or clay balls. Empty
     * for a kind the player unticked: brushed to dust.
     */
    public static ItemStack blockItem(BlockState state, com.alex.test.village.villagers.settings.ProfessionSettings settings) {
        Block block = state.getBlock();
        if (block == Blocks.CLAY) return new ItemStack(Items.CLAY_BALL, 4);
        String kind;
        Item item;
        if (block == Blocks.RED_SAND) { kind = RelicHunterSettingsSchema.RED_SAND; item = Items.RED_SAND; }
        else if (state.is(BlockTags.SAND)) { kind = RelicHunterSettingsSchema.SAND; item = Items.SAND; }
        else if (block == Blocks.GRAVEL || block == Blocks.SUSPICIOUS_GRAVEL) {
            kind = RelicHunterSettingsSchema.GRAVEL; item = Items.GRAVEL;
        } else if (block == Blocks.MUD || block == Blocks.MUDDY_MANGROVE_ROOTS) {
            kind = RelicHunterSettingsSchema.MUD; item = Items.MUD;
        } else { kind = RelicHunterSettingsSchema.DIRT; item = Items.DIRT; }
        if (!settings.isAllowed(RelicHunterSettingsSchema.KEEP_FINDS, kind)) return ItemStack.EMPTY;
        return new ItemStack(item);
    }

    /**
     * What one cut block of stone gives, as to a player with that pickaxe (Fortune works, Silk Touch
     * does not, as for the Miner): cobblestone, sandstone, the ore's own drop. Plain stone is dropped
     * when the player unticked it; ore is always kept. Ore a player placed gives nothing, as for the Miner.
     *
     * @param tool the pickaxe as it works now ({@code PlayerGear.effective})
     */
    public static List<ItemStack> stoneItems(ServerLevel level, BlockPos pos, BlockState state,
                                             @Nullable LivingEntity cutter, ItemStack tool,
                                             com.alex.test.village.villagers.settings.ProfessionSettings settings) {
        if (com.alex.test.village.villagers.miner.PlacedOre.givesNothing(level, pos)) return List.of();
        if (!state.is(Tags.Blocks.ORES)
                && !settings.isAllowed(RelicHunterSettingsSchema.KEEP_FINDS, RelicHunterSettingsSchema.STONE)) {
            return List.of();
        }
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack drop : com.alex.test.village.villagers.miner.behavior.MinerActivity
                .yieldOf(level, pos, state, cutter, tool)) {
            if (!drop.isEmpty()) items.add(drop);
        }
        return items;
    }

    /** Suspicious sand and gravel hide something for sure: they roll twice. */
    public static boolean isSuspicious(BlockState state) {
        return state.is(Blocks.SUSPICIOUS_SAND) || state.is(Blocks.SUSPICIOUS_GRAVEL);
    }

    /** Vanilla's own brushing sound for the block. */
    public static SoundEvent brushSound(BlockState state) {
        if (state.is(BlockTags.SAND)) return SoundEvents.BRUSH_SAND;
        if (state.is(Blocks.GRAVEL) || state.is(Blocks.SUSPICIOUS_GRAVEL)) return SoundEvents.BRUSH_GRAVEL;
        return SoundEvents.BRUSH_GENERIC;
    }

    public static SoundEvent brushDoneSound(BlockState state) {
        if (state.is(Blocks.GRAVEL) || state.is(Blocks.SUSPICIOUS_GRAVEL)) return SoundEvents.BRUSH_GRAVEL_COMPLETED;
        return SoundEvents.BRUSH_SAND_COMPLETED;
    }

    /**
     * Takes a brushed block away: no drops, and a flower or grass tuft on top
     * goes with it rather than popping off as an item. The map hears of both
     * soon ({@link VillageManager#markDugSoon}).
     */
    public static void removeBrushed(ServerLevel level, VillageManager village, BlockPos block) {
        BlockPos above = block.above();
        BlockState top = level.getBlockState(above);
        if (!top.isAir() && !(top.getBlock() instanceof LadderBlock) && top.getFluidState().isEmpty()
                && top.getCollisionShape(level, above).isEmpty() && top.canBeReplaced()) {
            level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(block, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        com.alex.test.village.villagers.miner.PlacedOre.noteRemoved(level, block);
        village.markDugSoon(block);
        village.markDugSoon(above);
    }

    // ---- the ladder ---------------------------------------------------------

    /**
     * Cells of the ladder column that should hold a rung and do not: from the
     * rim ground down to just above the column's floor, each with a solid wall
     * behind it. Top first, so a ladder is always hung from the top down.
     */
    public static List<BlockPos> missingRungs(ServerLevel level, DigSiteBuilding site) {
        List<BlockPos> missing = new ArrayList<>();
        Direction facing = site.ladderFacing();
        if (facing == null) return missing;
        DigWorld grid = new DigWorld(level);
        int x = site.ladderX(), z = site.ladderZ();
        int floor = DigOrder.topBlock(grid, x, z, site.rimY() - 1, site.digLimitY() - 1);
        if (floor == Integer.MIN_VALUE) return missing;
        for (int y = site.rimY() - 1; y > floor; y--) {
            BlockPos cell = new BlockPos(x, y, z);
            if (!level.isLoaded(cell)) return missing;
            BlockState here = level.getBlockState(cell);
            if (here.getBlock() instanceof LadderBlock) continue;
            BlockPos wall = cell.relative(facing.getOpposite());
            if (!level.getBlockState(wall).isFaceSturdy(level, wall, facing)) break;
            if (!here.isAir() && !here.canBeReplaced()) break;
            missing.add(cell);
        }
        return missing;
    }

    /**
     * The way out for {@link DigOrder}: the ladder column and the lowest y a
     * rung can hang at, the wall behind solid all the way up from the rim
     * ground, and the rim itself. The wall is a rim column, never brushed, so the away view reads
     * the real blocks too. No ladder side (rim gone): nothing below the rim ground. Something hung in the
     * column by hand (a torch) ends it as well: no rung goes there, and {@link #missingRungs} stops at it.
     */
    public static DigOrder.Ladder ladder(ServerLevel level, DigSiteBuilding site) {
        long column = site.ladderColumn();
        Direction facing = site.ladderFacing();
        int top = site.rimY() - 1;
        Set<Long> rim = rimFromEntrance(site);
        if (facing == null) return new DigOrder.Ladder(column, top + 1, rim);
        int x = site.ladderX(), z = site.ladderZ();
        BlockPos.MutableBlockPos wall = new BlockPos.MutableBlockPos();
        int reach = top + 1;
        for (int y = top; y >= site.digLimitY(); y--) {
            wall.set(x, y, z).move(facing.getOpposite());
            if (!level.isLoaded(wall) || !level.getBlockState(wall).isFaceSturdy(level, wall, facing)) break;
            wall.set(x, y, z);
            if (!level.isLoaded(wall)) break;
            BlockState here = level.getBlockState(wall);
            if (!here.isAir() && !(here.getBlock() instanceof LadderBlock) && !here.canBeReplaced()
                    && here.getCollisionShape(level, wall).isEmpty()) break;
            reach = y;
        }
        return new DigOrder.Ladder(column, reach, rim);
    }

    /** Rim ground that can be walked to from the entrance or the ladder's top, corners included. */
    private static Set<Long> rimFromEntrance(DigSiteBuilding site) {
        Set<Long> all = new HashSet<>();
        for (BlockPos tile : site.rimTiles()) all.add(Columns.key(tile.getX(), tile.getZ()));
        Set<Long> reached = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        BlockPos entry = site.entryTile(), top = site.ladderTop();
        for (BlockPos start : top == null ? new BlockPos[] {entry} : new BlockPos[] {entry, top}) {
            long key = Columns.key(start.getX(), start.getZ());
            if (all.contains(key) && reached.add(key)) queue.add(key);
        }
        while (!queue.isEmpty()) {
            long cell = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long next = Columns.key(Columns.x(cell) + dx, Columns.z(cell) + dz);
                    if (all.contains(next) && reached.add(next)) queue.add(next);
                }
            }
        }
        return reached;
    }

    /** Pit columns a player or a villager is in now, for {@link DigOrder}: nobody is cut off. */
    public static Set<Long> peopleIn(ServerLevel level, DigSiteBuilding site) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long cell : site.pitCells()) {
            minX = Math.min(minX, Columns.x(cell));
            maxX = Math.max(maxX, Columns.x(cell));
            minZ = Math.min(minZ, Columns.z(cell));
            maxZ = Math.max(maxZ, Columns.z(cell));
        }
        if (minX > maxX) return Set.of();
        Set<Long> cells = new HashSet<>();
        AABB box = new AABB(minX, site.digLimitY() - 1, minZ, maxX + 1, site.rimY(), maxZ + 1);
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator()
                && (e instanceof Player || e instanceof com.alex.test.entity.NpcEntity))) {
            if (site.isPitCell(body.getBlockX(), body.getBlockZ())) cells.add(Columns.key(body.getBlockX(), body.getBlockZ()));
        }
        return cells;
    }

    /** Hangs one rung; false if the cell or its wall no longer allows it. */
    public static boolean placeRung(ServerLevel level, VillageManager village, DigSiteBuilding site, BlockPos cell) {
        Direction facing = site.ladderFacing();
        if (facing == null) return false;
        BlockState rung = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing);
        if (!rung.canSurvive(level, cell)) return false;
        BlockState here = level.getBlockState(cell);
        if (!here.isAir() && !here.canBeReplaced()) return false;
        level.setBlock(cell, rung, Block.UPDATE_ALL);
        village.markDugSoon(cell);
        return true;
    }

    // ---- land kind for the druid's refill --------------------------------------

    /** The kind of land a site sits in, for {@link SoilMix}. */
    public static SoilMix.Land landAt(ServerLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        if (biome.is(Biomes.DESERT) || biome.is(Biomes.BEACH)) return SoilMix.Land.DESERT;
        if (biome.is(BiomeTags.IS_BADLANDS)) return SoilMix.Land.BADLANDS;
        if (biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP)) return SoilMix.Land.SWAMP;
        if (biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_OCEAN)) return SoilMix.Land.WET;
        return SoilMix.Land.PLAIN;
    }

    /** The block for a {@link SoilMix.Soil}. */
    public static BlockState soilBlock(SoilMix.Soil soil) {
        return switch (soil) {
            case DIRT -> Blocks.DIRT.defaultBlockState();
            case GRAVEL -> Blocks.GRAVEL.defaultBlockState();
            case CLAY -> Blocks.CLAY.defaultBlockState();
            case SAND -> Blocks.SAND.defaultBlockState();
            case RED_SAND -> Blocks.RED_SAND.defaultBlockState();
            case MUD -> Blocks.MUD.defaultBlockState();
            case STONE -> Blocks.STONE.defaultBlockState();
            case DEEPSLATE -> Blocks.DEEPSLATE.defaultBlockState();
            case SANDSTONE -> Blocks.SANDSTONE.defaultBlockState();
            case RED_SANDSTONE -> Blocks.RED_SANDSTONE.defaultBlockState();
        };
    }

    /**
     * What a druid grows back at {@code pos}: the land's soil for its depth, and in the pit's lowest layers
     * its stone while the site's stone is cut ({@link SoilMix#STONE_DEPTH}). Over an open cell (a cave under the
     * pit) plain dirt, which does not fall.
     */
    public static BlockState refillBlock(ServerLevel level, DigSiteBuilding site, BlockPos pos,
                                         boolean stoneCut, boolean openBelow) {
        int depth = RelicHunterBalance.depth(pos.getY(), site.rimY());
        SoilMix.Land land = landAt(level, pos);
        if (stoneCut && depth >= SoilMix.STONE_DEPTH) return soilBlock(SoilMix.stone(land, pos.getY() < 0));
        return soilBlock(openBelow ? SoilMix.Soil.DIRT : SoilMix.pick(land, depth, level.getRandom().nextDouble()));
    }
}
