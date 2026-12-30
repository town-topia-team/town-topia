package com.alex.test.village.villagers.farmer;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.villagers.farmer.crops.CropDefinition;
import com.alex.test.village.villagers.farmer.crops.CropDefinitionRegistry;
import com.alex.test.village.villagers.farmer.crops.CropHarvestStrategy;
import com.alex.test.village.villagers.farmer.crops.CropMaturity;
import com.alex.test.village.villagers.farmer.crops.CropPlantingStrategy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.FarmlandWaterManager;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the world around one {@link FarmSite} and classifies its tiles:
 * hydrated, tillable, tilled, planted, mature and blocked, plus stacked-crop
 * bases, the fruit slot reserved beside each stem, and the crop each empty
 * plot should grow.
 *
 * <p>Server-thread world reads only. Reservations, assignments and job
 * choice stay in {@link FarmerManager}, which also shares the crop and block
 * lookups at the top of this class for job validation.
 */
final class FarmSiteSurvey {

    static final Comparator<BlockPos> POSITION_ORDER = Comparator
            .comparingInt((BlockPos pos) -> pos.getX())
            .thenComparingInt(pos -> pos.getY())
            .thenComparingInt(pos -> pos.getZ());

    private FarmSiteSurvey() {}

    // =========================================================================
    // Crop and block lookups (shared with FarmerManager)
    // =========================================================================

    static FarmerPlanning.Point point(BlockPos pos) {
        return new FarmerPlanning.Point(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Whether {@code block} is the harvestable fruit of any registered attached-fruit crop. */
    static boolean isAnyFruitBlock(Block block) {
        return fruitDefinitionFor(block) != null;
    }

    /** The crop this block is when it is one the farmers sow on farmland, melon and pumpkin stems too. */
    @Nullable
    static CropDefinition fieldCrop(Block block) {
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(block);
        return definition != null && definition.planting() instanceof CropPlantingStrategy.Farmland ? definition : null;
    }

    /** What lies on a plot now, for {@link PlayerVisits}. */
    static PlayerVisits.Lies lies(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet)) return PlayerVisits.Lies.UNKNOWN;
        if (!isOpenFieldGround(level, feet)) return PlayerVisits.Lies.OTHER;
        return level.getBlockState(feet.below()).is(Blocks.FARMLAND) ? PlayerVisits.Lies.PLOT : PlayerVisits.Lies.BARE_SOIL;
    }

    /** The definition whose adjacent-fruit block matches, if any. */
    @Nullable
    static CropDefinition fruitDefinitionFor(Block block) {
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (definition.harvest() instanceof CropHarvestStrategy.AdjacentFruit adjacentFruit
                    && adjacentFruit.fruitBlock().matches(block)) return definition;
        }
        return null;
    }

    /**
     * A stem beside {@code fruit} is attached to it: a grown crop, not a
     * melon or pumpkin someone placed, or one a village generated. A
     * neighbour in an unloaded chunk cannot be read, so the fruit is kept
     * until it can; the job re-checks right before cutting.
     */
    static boolean isAttachedFruit(ServerLevel level, BlockPos fruit) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos stem = fruit.relative(direction);
            if (!level.hasChunkAt(stem)) return true;
            BlockState state = level.getBlockState(stem);
            if (state.getBlock() instanceof AttachedStemBlock
                    && state.getValue(AttachedStemBlock.FACING) == direction.getOpposite()) return true;
        }
        return false;
    }

    /** The stacked-crop definition (near-water planting) that {@code block} represents, if any. */
    @Nullable
    static CropDefinition stackDefinitionForBlock(Block block) {
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(block);
        return definition != null && definition.planting() instanceof CropPlantingStrategy.NearWater
                ? definition : null;
    }

    /** Sugar-cane-style spot check, generalized to any {@code NearWater} crop definition. */
    @Nullable
    static CropDefinition matchingStackDefinition(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet).isAir() ? stackGround(level, feet) : null;
    }

    /** The stacked crop farmers plant on this ground by the water, whatever stands on it now, or null. */
    @Nullable
    static CropDefinition stackGround(ServerLevel level, BlockPos feet) {
        BlockPos ground = feet.below();
        Block groundBlock = level.getBlockState(ground).getBlock();
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (!(definition.planting() instanceof CropPlantingStrategy.NearWater nearWater)) continue;
            if (!nearWater.matchesSoil(groundBlock)) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (level.getFluidState(ground.relative(direction)).is(FluidTags.WATER)) return definition;
            }
        }
        return null;
    }

    /** Whether cane belongs on this empty spot and could still grow there. */
    static boolean keepsStack(ServerLevel level, CropNotes plantNotes, BlockPos feet) {
        CropNotes.Note note = plantNotes.get(feet.asLong());
        if (note == null || note.leavesEmpty()) return false;
        CropDefinition fits = matchingStackDefinition(level, feet);
        return fits != null && fits.id().toString().equals(note.crop());
    }

    static boolean isHorizontalNeighbour(BlockPos first, BlockPos second) {
        return first.getY() == second.getY()
                && Math.abs(first.getX() - second.getX()) + Math.abs(first.getZ() - second.getZ()) == 1;
    }

    /** Uses the exact mapped FarmBlock search volume and NeoForge hydration hook. */
    static boolean isActuallyHydrated(ServerLevel level, BlockPos farmlandPos) {
        return isActuallyHydrated(level, farmlandPos, null);
    }

    private static boolean isActuallyHydrated(ServerLevel level, BlockPos farmlandPos,
                                              @Nullable FluidGrid fluids) {
        BlockState farmland = Blocks.FARMLAND.defaultBlockState();
        // The water that reached the tile before this one mostly reaches this one too. Any water will do, so it is
        // asked first: one look in place of up to 162, and no block is read that the search would not have read.
        if (fluids != null && fluids.lastWaterReaches(farmlandPos)
                && farmland.canBeHydrated(level, farmlandPos, fluids.get(level, fluids.lastWater), fluids.lastWater)) {
            return true;
        }
        BlockPos.MutableBlockPos water = new BlockPos.MutableBlockPos();
        for (int y = farmlandPos.getY(); y <= farmlandPos.getY() + 1; y++) {
            for (int z = farmlandPos.getZ() - 4; z <= farmlandPos.getZ() + 4; z++) {
                if (fluids != null && fluids.isDryRow(farmlandPos.getX(), y, z)) continue;
                boolean dry = true;
                for (int x = farmlandPos.getX() - 4; x <= farmlandPos.getX() + 4; x++) {
                    water.set(x, y, z);
                    FluidState fluid = fluids == null ? level.getFluidState(water) : fluids.get(level, water);
                    // An empty fluid can never hydrate; skip the hook's call chain for it.
                    if (fluid.isEmpty()) continue;
                    dry = false;
                    if (farmland.canBeHydrated(level, farmlandPos, fluid, water)) {
                        if (fluids != null) fluids.lastWater = water;
                        return true;
                    }
                }
                if (dry && fluids != null) fluids.noteDryRow(farmlandPos.getX(), y, z);
            }
        }
        return FarmlandWaterManager.hasBlockWaterTicket(level, farmlandPos);
    }

    /**
     * Fluid states of one survey's box, read lazily on first use so a survey
     * touches exactly the blocks it did with a map, without allocating a
     * {@code BlockPos} and hashing it for each of the 162 probes per tile.
     * Positions outside the box are read straight from the level.
     */
    private static final class FluidGrid {
        /** Beyond this a merged giant site falls back to direct reads. */
        private static final int MAX_CELLS = 1 << 18;

        private final int minX, minY, minZ, sizeX, sizeY, sizeZ;
        @Nullable private final FluidState[] states;
        /** Middles of the rows of nine, along x, that were read and hold no fluid: the next tile asks for most of them again. */
        @Nullable private final boolean[] dryRows;
        /** The last water found to reach a tile. */
        @Nullable private BlockPos lastWater;

        /** Whether that water lies in the space a tile of farmland looks for water in. */
        boolean lastWaterReaches(BlockPos farmland) {
            return lastWater != null && Math.abs(lastWater.getX() - farmland.getX()) <= 4
                    && Math.abs(lastWater.getZ() - farmland.getZ()) <= 4
                    && (lastWater.getY() == farmland.getY() || lastWater.getY() == farmland.getY() + 1);
        }

        FluidGrid(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.sizeX = maxX - minX + 1;
            this.sizeY = maxY - minY + 1;
            this.sizeZ = maxZ - minZ + 1;
            long cells = (long) sizeX * sizeY * sizeZ;
            this.states = cells > 0 && cells <= MAX_CELLS ? new FluidState[(int) cells] : null;
            this.dryRows = states == null ? null : new boolean[states.length];
        }

        boolean isDryRow(int x, int y, int z) {
            int cell = cell(x, y, z);
            return cell >= 0 && dryRows[cell];
        }

        void noteDryRow(int x, int y, int z) {
            int cell = cell(x, y, z);
            if (cell >= 0) dryRows[cell] = true;
        }

        /** The spot's place in the lists, or -1 when it lies outside them. */
        private int cell(int posX, int posY, int posZ) {
            int x = posX - minX, y = posY - minY, z = posZ - minZ;
            return states == null || x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ ? -1
                    : (y * sizeZ + z) * sizeX + x;
        }

        FluidState get(ServerLevel level, BlockPos pos) {
            int index = cell(pos.getX(), pos.getY(), pos.getZ());
            if (index < 0) return level.getFluidState(pos);
            FluidState state = states[index];
            if (state == null) {
                state = level.getFluidState(pos);
                states[index] = state;
            }
            return state;
        }
    }

    // =========================================================================
    // Survey
    // =========================================================================

    /**
     * What one check of a field has read, so that no block and no crop is looked up twice in it. Made for one check
     * and thrown away after it: the world does not change in between.
     */
    private static final class Reading {
        final ServerLevel level;
        final VillageManager village;
        final FarmSite site;
        final List<CropDefinition> crops = CropDefinitionRegistry.all();
        private final Map<Block, Integer> cropNumbers = new IdentityHashMap<>();
        private final Map<String, CropDefinition> cropsById = new HashMap<>();
        /** Soil that may be hoed, as far as the tile itself says. */
        final Set<BlockPos> candidateTillable = new LinkedHashSet<>();
        /** Melon and pumpkin stems. */
        final List<BlockPos> stems = new ArrayList<>();
        /** The ground the whole check is about, two blocks past the anchors; empty for a single tile. */
        final int minX, minY, minZ, maxX, maxY, maxZ;
        /** Tiles seen to be field ground with nothing in the way (see {@link #isOpenFieldGround}). */
        final FieldBox open;
        @Nullable private List<Building> buildingsNear;
        @Nullable private final AABB border;

        /** For one tile. */
        Reading(ServerLevel level, VillageManager village, FarmSite site) {
            this(level, village, site, 0, 0, 0, -1, -1, -1);
        }

        Reading(ServerLevel level, VillageManager village, FarmSite site,
                int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.level = level;
            this.village = village;
            this.site = site;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.open = box();
            this.border = village.borderBounds();
        }

        /** A check looks a spot or two past the plants, so past the border as well: what lies there is not the village's. */
        boolean inBorder(BlockPos feet) {
            return border == null || FarmerManager.inside(border, feet);
        }

        FieldBox box() {
            return new FieldBox(minX, minY, minZ, maxX, maxY, maxZ);
        }

        /** The number of the crop this block is, or -1. */
        int cropNumber(Block block) {
            Integer known = cropNumbers.get(block);
            if (known == null) {
                known = numberOf(CropDefinitionRegistry.byCropBlock(block));
                cropNumbers.put(block, known);
            }
            return known;
        }

        int numberOf(@Nullable CropDefinition definition) {
            if (definition == null) return -1;
            for (int crop = 0; crop < crops.size(); crop++) if (crops.get(crop) == definition) return crop;
            // One remembered from before the data packs were loaded again: the same crop by name.
            for (int crop = 0; crop < crops.size(); crop++) if (crops.get(crop).id().equals(definition.id())) return crop;
            return -1;
        }

        /** The crop this plot's note names; null without a note, for a plot left empty and for a crop no data pack has any more. */
        @Nullable CropDefinition noted(BlockPos feet) {
            CropNotes.Note note = site.notes.get(feet.asLong());
            return note == null || note.leavesEmpty() ? null : byId(note.crop());
        }

        @Nullable CropDefinition byId(@Nullable String id) {
            if (cropsById.isEmpty()) for (CropDefinition crop : crops) cropsById.put(crop.id().toString(), crop);
            return cropsById.get(id);
        }

        /** The crop this plot's note names, else the one that grew here. */
        @Nullable CropDefinition ownCrop(BlockPos feet) {
            CropDefinition noted = noted(feet);
            return noted != null ? noted : site.lastGrown.get(feet);
        }

        /** The crops as {@link PlotPlan} counts them: only those a field can be made of say something about it. */
        PlotPlan.Crops asClues() {
            return new PlotPlan.Crops() {
                @Override
                public int number(String id) {
                    CropDefinition crop = byId(id);
                    return crop != null && CropDefinitionRegistry.spreads(crop) ? numberOf(crop) + 1 : 0;
                }

                @Override
                public boolean stem(int number) {
                    return crops.get(number - 1).maturity() instanceof CropMaturity.AttachedFruit;
                }

                @Override
                public String id(int number) {
                    return crops.get(number - 1).id().toString();
                }
            };
        }

        /** A player pulled out what stood here: nothing is meant for it until a player plants again. */
        boolean leftEmpty(BlockPos feet) {
            CropNotes.Note note = site.notes.get(feet.asLong());
            return note != null && note.leavesEmpty();
        }

        /** The village's buildings that say anything about this ground, in the village's order. */
        List<Building> buildingsNear() {
            if (maxX < minX) return List.copyOf(village.getBuildings());
            if (buildingsNear == null) {
                buildingsNear = new ArrayList<>();
                for (Building building : village.getBuildings()) if (isNear(building)) buildingsNear.add(building);
            }
            return buildingsNear;
        }

        private boolean isNear(Building building) {
            BlockPos low = building.shellMin(), high = building.shellMax();
            if (low.getX() <= maxX && high.getX() >= minX && low.getZ() <= maxZ && high.getZ() >= minZ
                    && low.getY() <= maxY && high.getY() >= minY) return true;
            for (BlockPos block : building.getFunctionalBlocks()) {
                if (block.getX() >= minX && block.getX() <= maxX && block.getZ() >= minZ && block.getZ() <= maxZ
                        && block.getY() >= minY - 1 && block.getY() <= maxY) return true;
            }
            return false;
        }
    }

    /** Re-reads every tile around {@code site}'s anchors and refills its tile sets, in one go. */
    static void refreshSite(ServerLevel level, VillageManager village, FarmSite site, long now) {
        new Look(level, village, site).go(Integer.MAX_VALUE, now);
    }

    /**
     * One check of a field, a piece of work at a time so that a big field can take several ticks. Until it is through
     * everybody goes by what the check before it found. One unit of work is one spot asked for water and read, a bit
     * under a microsecond.
     */
    static final class Look {
        final FarmSite site;
        private final FarmSite found;
        private final ServerLevel level;
        private final VillageManager village;
        private final Reading reading;
        /** The ground the field was seen on, as bits. */
        private final FieldBox anchors;
        private final FluidGrid fluids;
        private final FieldBox.Walk layout;
        private boolean layoutRead;
        private int step;
        private FieldNumbers plots;
        /** What farmers did in the field meanwhile: done again on what the check finds. */
        private final List<Runnable> after = new ArrayList<>();
        private boolean done;
        /** The chunks it may ask: those that were there when it began. */
        private final List<ChunkPos> land = new ArrayList<>();

        Look(ServerLevel level, VillageManager village, FarmSite site) {
            this.level = level;
            this.village = village;
            this.site = site;
            this.found = site.sheet();
            // Any melon or pumpkin within two blocks of the field used to count,
            // decorations included; only fruit a stem grew is the farm's.
            found.fruits.removeIf(pos -> level.hasChunkAt(pos)
                    && (!isAnyFruitBlock(level.getBlockState(pos).getBlock()) || !isAttachedFruit(level, pos)));
            FarmSite.Box box = site.anchors.isEmpty() ? new FarmSite.Box(0, 0, 0, 0, 0, 0) : site.box();
            // Behind a free row the field goes on: one spot farther to look.
            int more = site.freeRows.isEmpty() ? 0 : 1, wide = 5 + more;
            this.reading = new Reading(level, village, found, box.minX() - 2 - more, box.minY() - 1, box.minZ() - 2 - more,
                    box.maxX() + 2 + more, box.maxY() + 1, box.maxZ() + 2 + more);
            this.anchors = reading.box();
            for (BlockPos anchor : site.anchors) anchors.add(anchor.getX(), anchor.getY(), anchor.getZ());
            this.fluids = new FluidGrid(box.minX() - wide, box.minY() - 2, box.minZ() - wide, box.maxX() + wide, box.maxY() + 1, box.maxZ() + wide);
            this.layout = layoutTiles(site, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()).walk();
            for (int x = box.minX() - wide >> 4; x <= box.maxX() + wide >> 4; x++) {
                for (int z = box.minZ() - wide >> 4; z <= box.maxZ() + wide >> 4; z++) if (level.hasChunk(x, z)) land.add(new ChunkPos(x, z));
            }
        }

        /** Part of the field was unloaded since it began: going on would load it on the spot. */
        boolean landIsGone() {
            for (ChunkPos chunk : land) if (!level.hasChunk(chunk.x, chunk.z)) return true;
            return false;
        }

        boolean done() {
            return done;
        }

        /** Done again once the check is through: it may have read that spot before. */
        void again(Runnable change) {
            after.add(change);
        }

        /** Goes on with the check for this much work, or a little more. @return the work left over */
        int go(int work, long now) {
            while (!layoutRead) {
                if (work <= 0) return work;
                work--;
                if (layout.next()) readSpot(layout.x(), layout.y(), layout.z());
                else layoutRead = true;
            }
            for (; step < STEP_WORK.length; step++) {
                int cost = site.anchors.size() * STEP_WORK[step] / 100;
                if (!FarmerPlanning.fits(cost, work)) return 0;
                work -= cost;
                finish(step, now);
            }
            site.takeOver(found);
            site.lastValidation = now;
            done = true;
            for (Runnable change : after) change.run();
            return work;
        }

        private void readSpot(int x, int y, int z) {
            BlockPos soil = new BlockPos(x, y - 1, z);
            if (!level.hasChunkAt(soil)) {
                found.partlyUnread = true;
                return;
            }
            if (!isActuallyHydrated(level, soil, fluids)) return;
            BlockPos feet = soil.above();
            found.hydration.add(feet);
            classifyTile(reading, feet);
        }

        /** What each step after the reading costs: hundredths of a unit for each spot of the field (measured 12-28). */
        private static final int[] STEP_WORK = {90, 3, 30, 50, 70, 25, 5};

        private void finish(int step, long now) {
            switch (step) {
                case 0 -> readDryGround();
                case 1 -> keepClearOfCane();
                case 2 -> findSoil();
                case 3 -> rememberCrops();
                case 4 -> {
                    planField(reading);
                    if (found.mainCrop == null) found.mainCrop = mainStem(reading);
                }
                case 5 -> sayWhatGoesWhere(now);
                // Fruit space is part of the plot plan, not just a transient planting
                // job. Plan pairs for empty stem tiles as well as already-planted
                // stems, and retain valid pairs across validation passes so another
                // farmer cannot fill a pumpkin/melon fruit slot in the meantime.
                default -> assignFruitSpaces(level, found, reading.stems, site.fruitSpaces, plots);
            }
        }

        /** The field's ground out of the water's reach. */
        private void readDryGround() {
            for (BlockPos anchor : site.anchors) {
                if (!level.hasChunkAt(anchor)) {
                    found.partlyUnread = true;
                    continue;
                }
                // Hydrated anchors were classified in the bounded scan above.
                if (found.hydration.contains(anchor)) continue;
                classifyTile(reading, anchor);
            }
            // Plots out of the water's reach that a crop stood on. Once cut they are bare soil no look at the chunk names,
            // so they are asked for here. A field just cut in two still remembers its other half: that is too far off.
            // A melon's plot is known by its note: what a stem stood on was never cut.
            Set<BlockPos> stoodOn = new LinkedHashSet<>(found.lastGrown.keySet());
            for (BlockPos plot : found.everFarmland) {
                if (found.hydration.contains(plot) || stoodOn.contains(plot) || !level.hasChunkAt(plot)) continue;
                CropDefinition noted = reading.noted(plot);
                if (noted != null && noted.maturity() instanceof CropMaturity.AttachedFruit && isOpenFieldGround(level, plot)) stoodOn.add(plot);
            }
            List<BlockPos> dryPlots = new ArrayList<>();
            for (BlockPos plot : stoodOn) {
                if (found.hydration.contains(plot) || site.anchors.contains(plot) || !level.hasChunkAt(plot)
                        || !anchors.hasNear(plot.getX(), plot.getY(), plot.getZ(), 2, 1)) continue;
                dryPlots.add(plot);
            }
            for (BlockPos plot : dryPlots) classifyTile(reading, plot);
            // Ground a player took out of the field is no old farmland any more, and no way for the field to grow along.
            found.everFarmland.removeIf(pos -> found.notes.leftAlone(pos.asLong())
                    || !anchors.hasNear(pos.getX(), pos.getY(), pos.getZ(), 2, 1));
        }

        /** The cane of the field, its water, and the soil beside it that is not the field's. */
        private Set<BlockPos> stackRow = Set.of();
        private final Set<BlockPos> stackWater = new HashSet<>();

        private void keepClearOfCane() {
            // A dirt block only becomes tillable when an unbroken chain of valid
            // dirt/farmland tiles connects it back to a water source. Anything in
            // between that is not part of that walkable set - fence, path,
            // crop-less obstruction, whatever it is - blocks that particular
            // route without ruling out an alternate one around it.
            // A nearby crop field can share a discovered site with cane. Keep the
            // cane's water and immediate surroundings out of the ordinary field.
            // Water only claims soil on its own side of anything built between
            // them - fence, wall, slab, trapdoor, full block - so a field divided
            // from the cane is still tilled right up to the divider.
            stackRow = found.stackRow();
            if (!stackRow.isEmpty()) {
                FieldBox bases = reading.box();
                for (BlockPos base : stackRow) {
                    bases.add(base.getX(), base.getY(), base.getZ());
                    for (Direction direction : Direction.Plane.HORIZONTAL) {
                        BlockPos beside = base.below().relative(direction);
                        if (found.water.contains(beside)) stackWater.add(beside);
                    }
                }
                Map<BlockPos, Set<BlockPos>> openFootprints = new HashMap<>();
                // A plot of the field that a harvest left as dirt is the field's, whoever else drinks from its water.
                reading.candidateTillable.removeIf(tile -> reading.noted(tile) == null
                        && (bases.hasNear(tile.getX(), tile.getY(), tile.getZ(), 1, 0)
                        || nearestWaterIsForStack(level, tile, found.water, stackWater, openFootprints)));
            }
        }

        private void findSoil() {
            List<FarmerPlanning.Point> fieldWater = new ArrayList<>();
            for (BlockPos water : found.water) if (!stackWater.contains(water)) fieldWater.add(point(water));
            addReachableTiles(reading, fieldWater);
            // Only new ground needs a way over soil to the water. Where a crop stood it goes back: on a dry plot, one that
            // drinks from the cane's water, one behind a path. A harvest leaves dirt, and such a plot stayed dirt for good.
            // But a fence or a wall says the player wants it for something else: a pen, a shed, a house. Not where the plot
            // still lies against a living one: then the wall is round the water, or the field is in a greenhouse.
            Map<BlockPos, Set<BlockPos>> openFootprints = new HashMap<>();
            for (BlockPos tile : reading.candidateTillable) {
                if (found.tillable.contains(tile)) continue;
                boolean wet = found.hydration.contains(tile);
                if (wet && reading.noted(tile) == null) continue;
                if (!isBesidePlot(tile)
                        && (isFloor(reading.buildingsNear(), tile) || wet && !isOpenToWater(tile, openFootprints))) {
                    found.walledOff.add(tile);
                } else {
                    found.tillable.add(tile);
                }
            }
            if (!stackRow.isEmpty()) {
                for (BlockPos feet : found.hydration) {
                    if (found.planted.contains(feet) || found.plantNotes.staysEmpty(feet.asLong())) continue;
                    CropDefinition match = matchingStackDefinition(level, feet);
                    if (match != null && reading.inBorder(feet) && !village.keepsClear(feet)) {
                        found.stackPlantable.put(feet.immutable(), match);
                    }
                }
                found.tillable.removeAll(found.stackPlantable.keySet());
            }
        }

        private boolean isBesidePlot(BlockPos tile) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    BlockPos beside = tile.offset(x, 0, z);
                    if (found.planted.contains(beside) || found.tilled.contains(beside)) return true;
                }
            }
            return false;
        }

        /**
         * Whether nothing standing is between {@code tile} and some water it drinks from. A path lies flat, and beds that
         * touch at a corner only are open to each other: a closed ring of walls is closed at its corners too.
         */
        private boolean isOpenToWater(BlockPos tile, Map<BlockPos, Set<BlockPos>> openFootprints) {
            for (int[] spot : WATER_NEAREST_FIRST) {
                for (int y = tile.getY() - 1; y <= tile.getY(); y++) {
                    BlockPos source = new BlockPos(tile.getX() + spot[0], y, tile.getZ() + spot[1]);
                    if (found.water.contains(source)
                            && openFootprints.computeIfAbsent(source, key -> openFootprint(level, key, true))
                                    .contains(new BlockPos(tile.getX(), y, tile.getZ()))) return true;
                }
            }
            return false;
        }

        private void rememberCrops() {
            plots = plotNumbers(reading);
            // Ground that is gone (dug up, built over, made a path) forgets its crop. Bare dirt does not: the farmer's own
            // harvest leaves it more often than not, and a plot that forgot was planted with whatever stood around it.
            found.lastGrown.keySet().removeIf(tile -> {
                if (found.tilled.contains(tile) || found.planted.contains(tile) || !level.hasChunkAt(tile)) return false;
                return !FarmerPlanning.keepsItsCrop(false, found.everFarmland.contains(tile), isBareSoil(level, tile));
            });
            found.mainCrop = NewGround.mainCrop(countById(found.lastGrown.values()))
                    .map(FarmSiteSurvey::cropById).orElse(null);
        }

        private void sayWhatGoesWhere(long now) {
            for (BlockPos tile : found.tilled) {
                if (reading.leftEmpty(tile)) continue;
                // What the plot's note says goes here, then what grew here. The plan of the field only decides for
                // a plot that has neither.
                CropDefinition own = reading.ownCrop(tile), crop = own != null ? own : planned(reading, tile);
                // Ground a farmer hoed apart from the rest, where no pattern reaches: what he hoed it for.
                if (crop == null && found.notes.hoedByFarmer(tile.asLong()) && !found.heldSoil.contains(tile)
                        && !(found.plan != null && found.plan.isBlank(tile.asLong()))) {
                    crop = site.inferredCrop.getOrDefault(tile, found.mainCrop);
                }
                if (crop != null) found.inferredCrop.put(tile, crop);
            }
            // Untilled soil bordering a plot is also given an intended crop, so
            // a pumpkin/melon plot can be laid out as stem/fruit pairs before
            // any of that soil is tilled. What grew there still counts first.
            for (BlockPos tile : found.tillable) {
                if (reading.leftEmpty(tile)) continue;
                CropDefinition own = reading.ownCrop(tile), crop = own != null ? own : planned(reading, tile);
                if (crop == null) continue;
                boolean beside = own != null || plotAt(plots, tile) != 0 || adjacentPlot(tile, plots) != 0;
                (beside ? found.inferredCrop : found.farCrop).put(tile, crop);
            }
            waitForPlayer(reading, now);
            // A tile in an unloaded chunk was not re-read, so it gives no new
            // evidence. Keep its intent rather than forgetting the plot plan while
            // part of a farm is still loading (e.g. just after a reload).
            for (Map.Entry<BlockPos, CropDefinition> entry : site.inferredCrop.entrySet()) {
                if (!level.hasChunkAt(entry.getKey())) found.inferredCrop.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
    }

    /**
     * Re-reads the one tile a farmer just worked and moves it to the set it
     * now belongs in (harvested out of mature, tilled into tilled, planted out
     * of tilled, ...). Everything derived from the whole field - reachable
     * soil, plots, crop intent, fruit slots - is left for the next full
     * {@link #refreshSite}, which the caller schedules.
     */
    static void refreshTile(ServerLevel level, VillageManager village, FarmSite site, BlockPos feet) {
        if (!level.hasChunkAt(feet)) return;
        BlockPos tile = feet.immutable();
        boolean wasTillable = site.tillable.remove(tile);
        boolean wasStackPlantable = site.stackPlantable.remove(tile) != null;
        site.tilled.remove(tile);
        site.planted.remove(tile);
        site.mature.remove(tile);
        site.blocked.remove(tile);
        site.stackBases.remove(tile);
        site.stackNoted.remove(tile);
        if (!isAnyFruitBlock(level.getBlockState(tile).getBlock()) || !isAttachedFruit(level, tile)) {
            site.fruits.remove(tile);
        }
        // The full survey only classifies tiles that can be sown and anchors; match it.
        if (!site.canBeSown(tile) && !site.anchors.contains(tile)) return;

        Reading reading = new Reading(level, village, site);
        classifyTile(reading, tile);
        // Reachability from water is a whole-field question; a tile keeps
        // its tillable status only if it had it and is still plain soil.
        if (wasTillable && reading.candidateTillable.contains(tile)) site.tillable.add(tile);
        if (wasStackPlantable && !site.plantNotes.staysEmpty(tile.asLong())) {
            CropDefinition match = matchingStackDefinition(level, tile);
            if (match != null) site.stackPlantable.put(tile, match);
        }
    }

    /**
     * Groups every farmland tile into physically touching plots so crop
     * inference for one field never gets diluted or overridden by a
     * different, merely-nearby field that happens to share the same
     * hydrated farm site (e.g. two rows split by a path or a canal).
     */
    private static FieldNumbers plotNumbers(Reading reading) {
        FieldBox farmland = reading.box();
        for (BlockPos pos : reading.site.everFarmland) farmland.add(pos.getX(), pos.getY(), pos.getZ());
        return FarmerPlanning.numberPlots(farmland);
    }

    /** The plot this tile is in, 0 for none. */
    private static int plotAt(FieldNumbers plots, BlockPos tile) {
        return plots.get(tile.getX(), tile.getY(), tile.getZ());
    }

    /** The soil that may be hoed and that a way over dirt and farmland joins to {@code fieldWater} becomes tillable. */
    private static void addReachableTiles(Reading reading, List<FarmerPlanning.Point> fieldWater) {
        FarmSite site = reading.site;
        if (reading.candidateTillable.isEmpty() || fieldWater.isEmpty()) return;
        // In the order of this map: it decides which of two equally good spots the farmer hoes first.
        Map<FarmerPlanning.Point, BlockPos> byPoint = new HashMap<>();
        FieldBox walkable = reading.box();
        for (BlockPos pos : reading.candidateTillable) {
            byPoint.put(point(pos), pos);
            walkable.add(pos.getX(), pos.getY(), pos.getZ());
        }
        // Old farmland is field ground only while it lies open. Carpet or a
        // trapdoor laid on it, or its soil swapped for another block, makes it
        // a border like any other: it used to let the field grow straight past
        // a border built on its own edge. Unloaded tiles were not re-read: kept.
        for (BlockPos pos : site.everFarmland) {
            if (reading.open.has(pos.getX(), pos.getY(), pos.getZ()) || !reading.level.hasChunkAt(pos)
                    || isOpenFieldGround(reading.level, pos)) walkable.add(pos.getX(), pos.getY(), pos.getZ());
        }

        FieldBox reachable = FarmerPlanning.reachableFromWater(walkable, fieldWater);
        for (BlockPos tile : byPoint.values()) {
            if (reachable.has(tile.getX(), tile.getY(), tile.getZ())) site.tillable.add(tile);
        }
    }

    /** Dirt or grass with nothing on it, or only grass and the like to clear: a plot that went back to soil. */
    private static boolean isBareSoil(ServerLevel level, BlockPos feet) {
        BlockState soil = level.getBlockState(feet.below());
        if (!soil.is(Blocks.DIRT) && !soil.is(Blocks.GRASS_BLOCK)) return false;
        BlockState cover = level.getBlockState(feet);
        return cover.isAir() || isClearableCover(cover);
    }

    /** Farmland, dirt or grass with nothing on it but a crop, its fruit, or grass to clear. */
    private static boolean isOpenFieldGround(ServerLevel level, BlockPos feet) {
        BlockState soil = level.getBlockState(feet.below());
        if (!soil.is(Blocks.FARMLAND) && !soil.is(Blocks.DIRT) && !soil.is(Blocks.GRASS_BLOCK)) return false;
        BlockState cover = level.getBlockState(feet);
        Block block = cover.getBlock();
        return cover.isAir() || isClearableCover(cover)
                || CropDefinitionRegistry.byCropBlock(block) != null || isAnyFruitBlock(block);
    }

    /**
     * Short grass, ferns, tall grass, dead bushes and snow: what a block
     * placed there would simply replace. A hoe needs open air above the soil,
     * so a farmer clears these first, as a player would. They used to leave
     * grassy soil beside a field untilled for good, and snowy fields never
     * grew. Flowers stay: they count as a border like any other block.
     */
    static boolean isClearableCover(BlockState state) {
        if (state.isAir() || !state.canBeReplaced() || !state.getFluidState().isEmpty()) return false;
        return state.getBlock() instanceof BushBlock || state.is(Blocks.SNOW);
    }

    /** The 9x9 around a tile that its water can lie in, nearest first: x, z, distance squared. */
    private static final int[][] WATER_NEAREST_FIRST = nearestFirst();

    private static int[][] nearestFirst() {
        List<int[]> spots = new ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) spots.add(new int[] {x, z, x * x + z * z});
        spots.sort(Comparator.comparingInt(spot -> spot[2]));
        return spots.toArray(new int[0][]);
    }

    /**
     * Assign overlapping hydration footprints to their nearest water source.
     * A source walled off from the tile by any block does not compete for it.
     * Of several equally near, one that is the cane's is enough.
     */
    private static boolean nearestWaterIsForStack(ServerLevel level, BlockPos tile, Set<BlockPos> water,
                                                   Set<BlockPos> stackWater,
                                                   Map<BlockPos, Set<BlockPos>> openFootprints) {
        if (stackWater.isEmpty()) return false;
        int nearest = Integer.MAX_VALUE;
        for (int[] spot : WATER_NEAREST_FIRST) {
            if (spot[2] > nearest) return false;
            for (int y = tile.getY() - 1; y <= tile.getY(); y++) {
                BlockPos source = new BlockPos(tile.getX() + spot[0], y, tile.getZ() + spot[1]);
                if (!water.contains(source)) continue;
                boolean forStack = stackWater.contains(source);
                if ((spot[2] < nearest || forStack)
                        && openFootprints.computeIfAbsent(source, key -> openFootprint(level, key, false))
                                .contains(new BlockPos(tile.getX(), y, tile.getZ()))) {
                    if (forStack) return true;
                    nearest = spot[2];
                }
            }
        }
        return false;
    }

    /**
     * Columns of {@code water}'s 9x9 hydration footprint reachable from it
     * without crossing a divider, keyed at the water's own Y. Without
     * {@code corners} straight steps only, so two diagonal blocks still close
     * a corner. An unloaded column is not read and never blocks.
     */
    private static Set<BlockPos> openFootprint(ServerLevel level, BlockPos water, boolean corners) {
        Set<BlockPos> reached = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        reached.add(water.immutable());
        queue.add(water.immutable());
        while (!queue.isEmpty()) {
            BlockPos current = queue.removeFirst();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (!corners && dx != 0 && dz != 0) continue;
                BlockPos next = current.offset(dx, 0, dz);
                if (Math.abs(next.getX() - water.getX()) > 4 || Math.abs(next.getZ() - water.getZ()) > 4
                        || reached.contains(next)) continue;
                if (level.hasChunkAt(next) && isDividerColumn(level, next)) continue;
                reached.add(next);
                queue.addLast(next);
            }
        }
        return reached;
    }

    /**
     * Anything solid standing on the water's ground level divides the
     * footprint: fence, wall, slab, trapdoor, full block, raised ground.
     * Crops, cane and fruit are the farm itself, and a gate counts even
     * while open. At the water's own level (the soil of a flat field) only
     * a fence, wall or gate can be told apart from ground.
     */
    private static boolean isDividerColumn(ServerLevel level, BlockPos column) {
        if (isFenceLike(level.getBlockState(column).getBlock())) return true;
        BlockPos above = column.above();
        BlockState state = level.getBlockState(above);
        Block block = state.getBlock();
        if (isFenceLike(block)) return true;
        if (CropDefinitionRegistry.byCropBlock(block) != null || isAnyFruitBlock(block)) return false;
        return !state.getCollisionShape(level, above).isEmpty();
    }

    private static boolean isFenceLike(Block block) {
        return block instanceof FenceBlock || block instanceof WallBlock || block instanceof FenceGateBlock;
    }

    /**
     * The tiles a check looks at: every anchor with all 26 spots around it, and what was farmland before. A row kept free
     * beside a plot is no end of the field: the spots behind it too, or a field on a canal stopped at its free row.
     */
    private static FieldBox layoutTiles(FarmSite site, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        int ring = site.freeRows.isEmpty() ? 1 : 2;
        FieldBox layout = new FieldBox(minX - ring, minY - 1, minZ - ring, maxX + ring, maxY + 1, maxZ + ring);
        for (BlockPos pos : site.everFarmland) layout.add(pos.getX(), pos.getY(), pos.getZ());
        for (BlockPos anchor : site.anchors) {
            for (int x = anchor.getX() - 1; x <= anchor.getX() + 1; x++) {
                for (int z = anchor.getZ() - 1; z <= anchor.getZ() + 1; z++) {
                    for (int y = anchor.getY() - 1; y <= anchor.getY() + 1; y++) layout.add(x, y, z);
                }
            }
        }
        for (BlockPos free : site.freeRows) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (site.everFarmland.contains(free.relative(side))) {
                    BlockPos behind = free.relative(side.getOpposite());
                    for (int y = behind.getY() - 1; y <= behind.getY() + 1; y++) layout.add(behind.getX(), y, behind.getZ());
                }
            }
        }
        return layout;
    }

    /** Puts one tile into the sets of its field it belongs in, by what lies and stands there now. */
    private static void classifyTile(Reading reading, BlockPos feet) {
        if (!reading.inBorder(feet)) return;
        ServerLevel level = reading.level;
        FarmSite site = reading.site;
        BlockPos soil = feet.below();
        BlockState ground = level.getBlockState(soil);
        BlockState cropState = level.getBlockState(feet);
        int cropNumber = reading.cropNumber(cropState.getBlock());
        CropDefinition planted = cropNumber < 0 ? null : reading.crops.get(cropNumber);
        if (planted != null && planted.planting() instanceof CropPlantingStrategy.NearWater) {
            CropDefinition stackDefinition = planted;
            site.planted.add(feet.immutable());
            if (ground.getBlock() != cropState.getBlock()) {
                site.stackBases.put(feet.immutable(), stackDefinition);
                if (stackGround(level, feet) == stackDefinition) site.plantNotes.found(feet.asLong(), stackDefinition.id().toString());
                if (CropDefinitionRegistry.isMature(level, feet, cropState, stackDefinition)) {
                    site.mature.add(feet.immutable());
                }
            }
            return;
        }
        if (cropState.isAir() && keepsStack(level, site.plantNotes, feet)) site.stackNoted.add(feet.immutable());
        if (ground.is(Blocks.FARMLAND)) {
            if (!site.cropField) {
                site.blocked.add(feet.immutable());
                return;
            }
            site.everFarmland.add(feet.immutable());
            site.notes.isFarmland(feet.asLong());
            if (cropState.isAir()) {
                site.tilled.add(feet.immutable());
                reading.open.add(feet.getX(), feet.getY(), feet.getZ());
                rememberNoted(reading, feet);
            }
            // A berry bush on farmland is the berry patch's, never a field crop.
            else if (planted != null && !planted.planting().perennial()) {
                site.planted.add(feet.immutable());
                reading.open.add(feet.getX(), feet.getY(), feet.getZ());
                if (planted.planting() instanceof CropPlantingStrategy.Farmland
                        && site.notes.get(feet.asLong()) == null) {
                    site.notes.found(feet.asLong(), planted.id().toString());
                }
                // Stems are left to the fruit-slot plan, which pairs them with their fruit tiles.
                if (planted.maturity() instanceof CropMaturity.AttachedFruit) {
                    site.lastGrown.remove(feet);
                    reading.stems.add(feet.immutable());
                } else site.lastGrown.put(feet.immutable(), planted);
                if (CropDefinitionRegistry.isMature(level, feet, cropState, planted)) {
                    site.mature.add(feet.immutable());
                }
            } else site.blocked.add(feet.immutable());
            return;
        }
        boolean plot = site.cropField && (ground.is(Blocks.DIRT) || ground.is(Blocks.GRASS_BLOCK)) && reading.noted(feet) != null;
        if (site.cropField && (plot || site.canBeSown(feet))
                && (ground.is(Blocks.DIRT) || ground.is(Blocks.GRASS_BLOCK))
                && (cropState.isAir() || isClearableCover(cropState))
                && !site.notes.leftAlone(feet.asLong()) && !isProtected(reading, feet)) {
            if (plot) {
                // Also one of a field that has grown together with this one: its note is all that is left of it.
                site.everFarmland.add(feet.immutable());
                rememberNoted(reading, feet);
            }
            reading.candidateTillable.add(feet.immutable());
            reading.open.add(feet.getX(), feet.getY(), feet.getZ());
        } else if (site.anchors.contains(feet)) {
            site.blocked.add(feet.immutable());
        }
    }

    /** A bare plot counts as grown with what its note names. */
    private static void rememberNoted(Reading reading, BlockPos feet) {
        CropDefinition noted = reading.noted(feet);
        if (noted != null && !(noted.maturity() instanceof CropMaturity.AttachedFruit)) {
            reading.site.lastGrown.put(feet.immutable(), noted);
        }
    }

    /** Whether {@code feet} is inside a room of the village and no part of what the building itself grows. */
    static boolean isFloor(Collection<Building> buildings, BlockPos feet) {
        for (Building building : buildings) {
            if (building.isInRoom(feet) && !building.getFunctionalBlocks().contains(feet)) return true;
        }
        return false;
    }

    private static boolean isProtected(Reading reading, BlockPos feet) {
        // Existing/reverted farmland is allowed to recover. New dirt inside any
        // registered room, road-adjacent workspace or functional block remains untouched.
        if (reading.site.everFarmland.contains(feet)) return false;
        // Marked "Keep clear" on the village map: no new ground, below the line above so a field already there lives on.
        if (reading.village.keepsClear(feet)) return true;
        for (Building building : reading.buildingsNear()) {
            // Generic migration bridge: an old agricultural enclosure exposes
            // its soil through the shared functional-block API. Farmers do not
            // require, select, navigate to, or otherwise depend on that marker,
            // but existing save fields remain safe to maintain.
            if (building.getFunctionalBlocks().contains(feet)) return false;
            if (building.isNearRoom(feet) || building.getFunctionalBlocks().contains(feet)
                    || building.getFunctionalBlocks().contains(feet.below())) return true;
        }
        return false;
    }

    // =========================================================================
    // What belongs where, and fruit slots
    // =========================================================================

    /** Three minutes: how long a field without any plant waits for its player. */
    private static final int BLANK_WAIT_TICKS = 3_600;
    private static final int DAY_TICKS = 24_000;


    /**
     * What a field of melons or pumpkins only has most of: {@code lastGrown} leaves stems out. Without it, new ground
     * that touches such a field at a corner only was hoed and then nobody knew what goes there.
     */
    @Nullable
    private static CropDefinition mainStem(Reading reading) {
        List<CropDefinition> crops = new ArrayList<>();
        for (BlockPos plot : reading.site.everFarmland) {
            CropDefinition own = reading.ownCrop(plot);
            if (own == null && reading.site.plan != null) own = reading.byId(reading.site.plan.at(plot.asLong()));
            if (own != null) crops.add(own);
        }
        return NewGround.mainCrop(countById(crops)).map(FarmSiteSurvey::cropById).orElse(null);
    }

    /** Works out {@link FarmSite#plan} when some plot or soil has no crop of its own, or only a guess that may change. */
    private static void planField(Reading reading) {
        FarmSite site = reading.site;
        boolean asked = false;
        for (Set<BlockPos> ground : List.of(site.tilled, site.tillable)) {
            for (BlockPos tile : ground) if (reading.ownCrop(tile) == null && !reading.leftEmpty(tile)) asked = true;
        }
        List<Long> plots = new ArrayList<>(site.everFarmland.size()), soil = new ArrayList<>();
        for (BlockPos plot : site.everFarmland) {
            CropNotes.Note note = site.notes.get(plot.asLong());
            asked |= note != null && note.why() == CropNotes.Why.GUESS;
            plots.add(plot.asLong());
        }
        if (!asked) {
            site.plan = null;
            return;
        }
        for (BlockPos tile : site.tillable) if (!site.everFarmland.contains(tile)) soil.add(tile.asLong());
        Set<Long> fruits = new HashSet<>();
        for (BlockPos fruit : site.fruits) fruits.add(fruit.asLong());
        site.plan = PlotPlan.read(plots, soil, fruits, site.notes, reading.asClues(), site.plan);
    }

    /** What the plan says about a plot or soil without a crop of its own; a free row is held at once. */
    @Nullable
    private static CropDefinition planned(Reading reading, BlockPos tile) {
        FarmSite site = reading.site;
        if (site.plan == null) return null;
        if (site.plan.staysFree(tile.asLong())) {
            site.freeRows.add(tile);
            site.heldSoil.add(tile);
        }
        return reading.byId(site.plan.at(tile.asLong()));
    }

    /**
     * Leaves ground alone that a player seems to come back for: every second row or the whole border planted today and
     * the rest bare, until the next morning; a field without any plant for three minutes.
     */
    private static void waitForPlayer(Reading reading, long now) {
        FarmSite site = reading.site;
        CropNotes notes = site.notes;
        site.waiting.clear();
        site.lookAgainAt = Long.MAX_VALUE;
        site.blank = false;
        long morning = Math.max(notes.morning, now - DAY_TICKS), until = Long.MIN_VALUE;
        List<Long> today = new ArrayList<>();
        for (BlockPos plot : site.everFarmland) {
            long hoed = notes.hoedAt(plot.asLong());
            if (hoed != CropNotes.LONG_AGO && hoed >= morning) today.add(plot.asLong());
        }
        if (!today.isEmpty()) {
            for (long plot : PlotPlan.unfinished(today, notes, reading.asClues(), morning)) {
                site.waiting.add(BlockPos.of(plot));
                site.lookAgainAt = Math.min(site.lookAgainAt, notes.hoedAt(plot) + DAY_TICKS + 1);
            }
        }
        List<BlockPos> bare = new ArrayList<>();
        if (site.plan != null) for (Set<BlockPos> ground : List.of(site.tilled, site.tillable)) for (BlockPos plot : ground) {
            if (reading.ownCrop(plot) != null || !site.plan.isBlank(plot.asLong())) continue;
            bare.add(plot);
            long hoed = notes.hoedAt(plot.asLong());
            if (hoed != CropNotes.LONG_AGO) until = Math.max(until, notes.atWork.lastTouch(hoed) + BLANK_WAIT_TICKS);
        }
        site.blank = !bare.isEmpty();
        if (site.blank && until > now) {
            site.waiting.addAll(bare);
            site.lookAgainAt = Math.min(site.lookAgainAt, until);
        }
        // Nor does the field grow meanwhile.
        if (!site.waiting.isEmpty()) for (BlockPos tile : site.tillable) if (site.isNewGround(tile)) site.waiting.add(tile);
    }

    /** How many plots remember each crop a field can be made of, by crop id. */
    private static Map<String, Integer> countById(Collection<CropDefinition> grown) {
        Map<CropDefinition, Integer> counts = new IdentityHashMap<>();
        for (CropDefinition crop : grown) if (CropDefinitionRegistry.spreads(crop)) counts.merge(crop, 1, Integer::sum);
        Map<String, Integer> byId = new HashMap<>();
        counts.forEach((crop, count) -> byId.merge(crop.id().toString(), count, Integer::sum));
        return byId;
    }

    @Nullable
    private static CropDefinition cropById(String id) {
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (definition.id().toString().equals(id)) return definition;
        }
        return null;
    }

    /** The plot a soil tile would join once tilled: that of a horizontally touching farmland tile. 0 for none. */
    private static int adjacentPlot(BlockPos tile, FieldNumbers plots) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int plot = plots.get(tile.getX() + direction.getStepX(), tile.getY(), tile.getZ() + direction.getStepZ());
            if (plot != 0) return plot;
        }
        return 0;
    }

    private static List<BlockPos> plannedStemTiles(FarmSite site, Collection<BlockPos> tiles) {
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos tile : tiles) {
            CropDefinition definition = site.inferredCrop.get(tile);
            if (definition != null && definition.maturity() instanceof CropMaturity.AttachedFruit) {
                result.add(tile);
            }
        }
        result.sort(POSITION_ORDER);
        return result;
    }

    private static void assignFruitSpaces(ServerLevel level, FarmSite site, List<BlockPos> stems,
                                          Map<BlockPos, BlockPos> previous, FieldNumbers plotOf) {
        Set<BlockPos> claimed = new HashSet<>();
        Set<BlockPos> reservedStems = new HashSet<>();
        stems.sort(POSITION_ORDER);

        // A pair reaching into an unloaded chunk cannot be re-checked yet;
        // keep it as planned so no loaded stem claims its slot meanwhile.
        for (Map.Entry<BlockPos, BlockPos> pair : previous.entrySet()) {
            if (!level.hasChunkAt(pair.getKey()) || !level.hasChunkAt(pair.getValue())) {
                reserveFruitPair(site, pair.getKey(), pair.getValue(), claimed, reservedStems);
            }
        }

        // Bind live fruit first. An existing pumpkin/melon is authoritative
        // and must not lose its stem association merely because a previously
        // planned empty slot sorts earlier.
        for (BlockPos stem : stems) {
            CropDefinition definition = CropDefinitionRegistry.byCropBlock(level.getBlockState(stem).getBlock());
            if (definition == null
                    || !(definition.harvest() instanceof CropHarvestStrategy.AdjacentFruit adjacentFruit)) continue;
            BlockPos chosen = matchingFruit(level, stem, adjacentFruit, claimed);
            if (chosen != null) {
                site.fruits.add(chosen.immutable());
                reserveFruitPair(site, stem, chosen, claimed, reservedStems);
            }
        }

        // Every live stem without fruit gets a stable empty fruit slot.
        for (BlockPos stem : stems) {
            if (site.fruitSpaces.containsKey(stem)) continue;
            BlockPos chosen = chooseFruitSpace(level, site, stem, knownSide(site, stem, previous),
                    claimed, reservedStems, plotOf);
            if (chosen != null) reserveFruitPair(site, stem, chosen, claimed, reservedStems);
        }

        // Then lay out future stems in inferred pumpkin/melon plots. Because
        // fruit slots are stored in site.fruitSpaces immediately, the normal
        // plant and till planners treat them as protected before any stem is
        // actually placed.
        for (BlockPos stem : plannedStemTiles(site, site.tilled)) {
            if (claimed.contains(stem) || reservedStems.contains(stem)) continue;
            BlockPos chosen = chooseFruitSpace(level, site, stem, knownSide(site, stem, previous),
                    claimed, reservedStems, plotOf);
            if (chosen != null) reserveFruitPair(site, stem, chosen, claimed, reservedStems);
        }

        // Finally pair up the untilled soil bordering the plot, before the
        // till planner reaches it. Tilling soil one tile at a time and only
        // then looking for a fruit slot is what used to leave bare farmland
        // in front of stems: by the time a freshly tilled tile looked, its
        // soil neighbours were already farmland. A soil tile that cannot get
        // a partner of its own is held as soil too - tilled, it could only
        // ever become an unplantable stem tile. One the player had there goes
        // back all the same.
        for (BlockPos stem : plannedStemTiles(site, site.tillable)) {
            if (claimed.contains(stem) || reservedStems.contains(stem)) continue;
            BlockPos chosen = chooseFruitSpace(level, site, stem, knownSide(site, stem, previous),
                    claimed, reservedStems, plotOf);
            if (chosen != null) reserveFruitPair(site, stem, chosen, claimed, reservedStems);
            else if (!site.stoodHere(stem, site.cropFor(stem))) site.heldSoil.add(stem.immutable());
        }
    }

    /** The side the last look gave this stem, else the one in its note: a field that grew into another loses its looks. */
    @Nullable
    private static BlockPos knownSide(FarmSite site, BlockPos stem, Map<BlockPos, BlockPos> previous) {
        BlockPos side = previous.get(stem);
        if (side != null) return side;
        CropNotes.Note note = site.notes.get(stem.asLong());
        return note == null || note.side() == CropNotes.NO_SIDE ? null : stem.relative(Direction.from2DDataValue(note.side()));
    }

    /**
     * The fruit {@code stem} actually grew: only an attached stem owns one,
     * the one it faces. A plain stem that merely touches a neighbour's fruit
     * used to take it as its own, so it never reserved an empty slot and a
     * new stem got planted into the space it still needed.
     */
    @Nullable
    private static BlockPos matchingFruit(ServerLevel level, BlockPos stem,
                                          CropHarvestStrategy.AdjacentFruit adjacentFruit,
                                          Set<BlockPos> claimed) {
        BlockState state = level.getBlockState(stem);
        if (!(state.getBlock() instanceof AttachedStemBlock)) return null;
        BlockPos fruit = stem.relative(state.getValue(AttachedStemBlock.FACING));
        if (claimed.contains(fruit)
                || !adjacentFruit.fruitBlock().matches(level.getBlockState(fruit).getBlock())) return null;
        return fruit.immutable();
    }

    /**
     * Picks the empty neighbour of {@code stem} its fruit should grow into.
     * {@code preferred} (the slot from the previous pass) is kept unless a
     * strictly better-ranked slot is now free, so a reservation does not
     * wander between equally good tiles as the field changes around it.
     */
    @Nullable
    static BlockPos chooseFruitSpace(ServerLevel level, FarmSite site, BlockPos stem,
                                     @Nullable BlockPos preferred, Set<BlockPos> claimed,
                                     Set<BlockPos> reservedStems, FieldNumbers plotOf) {
        BlockPos chosen = null;
        int bestRank = Integer.MAX_VALUE;
        // Only a stem still to be planted steps aside; a live one keeps the
        // best side it has.
        boolean planning = level.getBlockState(stem).isAir();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = stem.relative(direction);
            if (!isUsableFruitSpace(level, site, stem, candidate, claimed, reservedStems, plotOf, planning)) continue;
            int rank = fruitSpaceRank(level, site, candidate);
            if (rank < bestRank || rank == bestRank
                    && (chosen == null || POSITION_ORDER.compare(candidate, chosen) < 0)) {
                chosen = candidate;
                bestRank = rank;
            }
        }
        if (isUsableFruitSpace(level, site, stem, preferred, claimed, reservedStems, plotOf, planning)
                && fruitSpaceRank(level, site, preferred) <= bestRank) {
            return preferred.immutable();
        }
        return chosen == null ? null : chosen.immutable();
    }

    /**
     * Lower is better. Untilled soil inside the field is the ideal fruit
     * slot: reserving it is exactly what stops the till planner from turning
     * the spot a pumpkin/melon will grow into into farmland. Already-tilled
     * farmland in the plot is the fallback for a solid field that has no
     * soil left, and loose soil outside the field is the last resort so
     * fruit is not pushed onto surrounding paths while the plot has room.
     * After all of those comes a spot where another plant has its place.
     * Before all of them the row the player keeps free for it.
     */
    private static int fruitSpaceRank(ServerLevel level, FarmSite site, BlockPos candidate) {
        if (site.freeRows.contains(candidate)) return -1;
        int taken = site.notes.roomForFruit(candidate.asLong()) == CropNotes.Room.FREE ? 0 : 3;
        boolean farmland = level.getBlockState(candidate.below()).is(Blocks.FARMLAND);
        if (!farmland && (site.hydration.contains(candidate) || site.everFarmland.contains(candidate))) {
            return taken;
        }
        return taken + (farmland ? 1 : 2);
    }

    private static boolean isUsableFruitSpace(ServerLevel level, FarmSite site, BlockPos stem,
                                               @Nullable BlockPos candidate,
                                               Set<BlockPos> claimed, Set<BlockPos> reservedStems,
                                               FieldNumbers plotOf, boolean planning) {
        if (candidate == null || !isHorizontalNeighbour(stem, candidate)
                || claimed.contains(candidate) || reservedStems.contains(candidate)
                || !leavesRoom(site, candidate)
                || !level.getBlockState(candidate).isAir()) return false;
        int stemPlot = plotAt(plotOf, stem), candidatePlot = plotAt(plotOf, candidate);
        if (stemPlot != 0 && candidatePlot != 0 && stemPlot != candidatePlot) return false;
        BlockState below = level.getBlockState(candidate.below());
        if (!below.is(Blocks.DIRT) && !below.is(Blocks.GRASS_BLOCK) && !below.is(Blocks.FARMLAND)) return false;
        return !planning || !bordersUntrackedStem(level, site, stem, candidate);
    }

    /**
     * Whether what belongs on {@code tile} lets a fruit lie there: never where a plant of the player's stood. A stem took the
     * gap of a lost one beside it, or the harvested wheat, and that plant never came back.
     */
    private static boolean leavesRoom(FarmSite site, BlockPos tile) {
        return switch (site.notes.roomForFruit(tile.asLong())) {
            case FREE -> true;
            case NONE -> false;
            case LAST -> !site.notes.stoodHere(tile.asLong());
        };
    }

    /**
     * True when a stem this site does not track - on dry farmland outside
     * the hydrated survey, another farm's, a player's - also borders
     * {@code candidate}. Vanilla grows fruit into any free side, so that
     * older stem would take the slot and leave the new one without room.
     */
    private static boolean bordersUntrackedStem(ServerLevel level, FarmSite site, BlockPos stem,
                                                BlockPos candidate) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbour = candidate.relative(direction);
            if (neighbour.equals(stem) || site.planted.contains(neighbour)
                    || !level.hasChunkAt(neighbour)) continue;
            CropDefinition definition = CropDefinitionRegistry.byCropBlock(level.getBlockState(neighbour).getBlock());
            if (definition != null && definition.maturity() instanceof CropMaturity.AttachedFruit) return true;
        }
        return false;
    }

    private static void reserveFruitPair(FarmSite site, BlockPos stem, BlockPos fruit,
                                         Set<BlockPos> claimed, Set<BlockPos> reservedStems) {
        site.fruitSpaces.put(stem.immutable(), fruit.immutable());
        if (isHorizontalNeighbour(stem, fruit)) {
            site.notes.freeSide(stem.asLong(), Direction.fromDelta(fruit.getX() - stem.getX(), 0, fruit.getZ() - stem.getZ()).get2DDataValue());
        }
        claimed.add(fruit.immutable());
        reservedStems.add(stem.immutable());
    }
}
