package com.alex.test.village.villagers.farmer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.farmer.crops.CropDefinition;
import com.alex.test.village.villagers.farmer.crops.CropDefinitionRegistry;
import com.alex.test.village.villagers.farmer.crops.CropPlantingStrategy;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import com.alex.test.util.LegacySavedData;

/**
 * Remembers the farmland, crops and field water that sit too deep for the regular farm scan.
 *
 * <p>FarmerManager scans each column from the highest solid block down 12 blocks only, and builds fields only from what that
 * scan finds. The lower floors of a farm tower and every underground farm are never found, so Farmers never till, plant or
 * harvest them.
 *
 * <p>This class sweeps the village's chunks slowly and checks each 16x16x16 section's block palette first. Sections with no
 * farmland, crop or fruit block in their palette, such as air, stone or plain dirt, are skipped without reading a single
 * block. In a section that may hold one, each farm block below the scan window is remembered, together with the space
 * above each farmland tile and the water sources that hydrate it. When FarmerManager finishes scanning a chunk it adds the
 * remembered positions that are still farm blocks, so deep fields become ordinary fields. When a chunk's deep farm blocks
 * change, the chunk is queued for a rescan straight away.
 *
 * <p>Only blocks inside the village's border count, like the regular scan, so random cave crops outside the border are
 * never picked up. Deep farms that belong to a generated structure (vanilla or from another mod), such as a farm room in
 * an underground ruin, are ignored as well, so Farmers aren't drawn into someone else's building.
 *
 * <p>Glow berry vines are the one crop that generates deep underground: lush caves are full of them. A deep vine only
 * counts when a player planted it (the segment they placed and everything that grows below it), so Farmers are never
 * sent into natural caves. Only sugar-cane-style crops bring the water beside them; farmland brings its hydration water.
 *
 * <p>Players can take such a farm over: tilling one tile or planting one crop in it claims the whole connected field, and
 * from then on it counts like any other. Claims are saved per dimension (data/towntopia_farm_claims.dat). The remembered
 * positions themselves aren't saved: the first pass after a world load runs quickly, before the first farm scan.
 */
public final class FarmDepthMemory {
    /** FarmerManager's scan window: from the highest solid block down this many blocks. */
    static final int SURFACE_WINDOW = 12;
    /** Remember a few blocks inside the window too, so a field on the window's edge never falls between the two. */
    private static final int OVERLAP = 4;
    /** Vanilla farmland is hydrated by water up to 4 blocks away horizontally, at its own level or one above. */
    private static final int HYDRATION_RANGE = 4;
    /** Chunks swept per tick until the first full pass after a world load is done. */
    private static final int FIRST_PASS_CHUNKS_PER_TICK = 8;
    /** After the first pass, one chunk every this many ticks. */
    private static final int TICKS_PER_CHUNK = 2;
    /** The most tiles one claim takes over, so a claim can't run away across a huge structure. */
    private static final int MAX_CLAIM_TILES = 4096;
    private static final Predicate<Holder<Structure>> ANY_STRUCTURE = structure -> true;
    private static final long[] NONE = new long[0];

    /** Sorted positions per chunk (ChunkPos.asLong). Water may lie in a neighbouring chunk; see {@link #positions}. */
    private final Long2ObjectOpenHashMap<long[]> byChunk = new Long2ObjectOpenHashMap<>();
    private long[] order = NONE;
    private int cursor;
    private long boundsSignature = Long.MIN_VALUE;
    private boolean firstPassDone;
    private long nextSweepAt = Long.MIN_VALUE;

    /**
     * Sweeps the next chunk or chunks. Returns one position in each chunk whose deep farm blocks changed, so FarmerManager
     * can queue that chunk for a rescan.
     */
    List<BlockPos> tick(ServerLevel level, VillageManager village) {
        AABB bounds = village.borderBounds();
        if (bounds == null) {
            this.reset();
            return List.of();
        }
        this.refreshOrder(bounds, village.getBellPos());
        long now = level.getGameTime();
        if (this.order.length == 0 || now < this.nextSweepAt) {
            return List.of();
        }
        this.nextSweepAt = this.firstPassDone ? now + TICKS_PER_CHUNK : now;

        List<BlockPos> changed = new ArrayList<>();
        int chunks = this.firstPassDone ? 1 : Math.min(FIRST_PASS_CHUNKS_PER_TICK, this.order.length);
        for (int i = 0; i < chunks; i++) {
            long key = this.order[this.cursor];
            if (++this.cursor >= this.order.length) {
                this.cursor = 0;
                this.firstPassDone = true;
            }
            int chunkX = ChunkPos.getX(key);
            int chunkZ = ChunkPos.getZ(key);
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                continue;   // not loaded: keep what was remembered until it is loaded again
            }
            long[] found = sweep(level, chunk, bounds);
            long[] before = found.length == 0 ? this.byChunk.remove(key) : this.byChunk.put(key, found);
            if (!Arrays.equals(before == null ? NONE : before, found)) {
                changed.add(new BlockPos(chunk.getPos().getMiddleBlockX(), level.getMinY(), chunk.getPos().getMiddleBlockZ()));
            }
            if (this.firstPassDone) {
                break;
            }
        }
        return changed;
    }

    /** The remembered positions inside one chunk, including field water that a neighbouring chunk's farmland needs. */
    List<BlockPos> positions(int chunkX, int chunkZ) {
        List<BlockPos> result = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                long[] stored = this.byChunk.get(ChunkPos.pack(chunkX + dx, chunkZ + dz));
                if (stored == null) {
                    continue;
                }
                for (long packed : stored) {
                    int x = BlockPos.getX(packed);
                    int z = BlockPos.getZ(packed);
                    if (x >> 4 == chunkX && z >> 4 == chunkZ) {
                        result.add(BlockPos.of(packed));
                    }
                }
            }
        }
        return result;
    }

    void reset() {
        this.byChunk.clear();
        this.order = NONE;
        this.cursor = 0;
        this.boundsSignature = Long.MIN_VALUE;
        this.firstPassDone = false;
        this.nextSweepAt = Long.MIN_VALUE;
    }

    /** The chunks inside the border, nearest the bell first, like FarmerManager's own scan order. */
    private void refreshOrder(AABB bounds, BlockPos bell) {
        long signature = Double.doubleToLongBits(bounds.minX);
        signature = 31L * signature + Double.doubleToLongBits(bounds.maxX);
        signature = 31L * signature + Double.doubleToLongBits(bounds.minZ);
        signature = 31L * signature + Double.doubleToLongBits(bounds.maxZ);
        signature = 31L * signature + bell.asLong();
        if (signature == this.boundsSignature) {
            return;
        }
        this.boundsSignature = signature;
        int minChunkX = (int) Math.floor(bounds.minX) >> 4;
        int maxChunkX = (int) Math.floor(bounds.maxX) >> 4;
        int minChunkZ = (int) Math.floor(bounds.minZ) >> 4;
        int maxChunkZ = (int) Math.floor(bounds.maxZ) >> 4;
        int bellX = bell.getX() >> 4;
        int bellZ = bell.getZ() >> 4;
        List<long[]> chunks = new ArrayList<>();
        for (int x = minChunkX; x <= maxChunkX; x++) {
            for (int z = minChunkZ; z <= maxChunkZ; z++) {
                long distance = (long) (x - bellX) * (x - bellX) + (long) (z - bellZ) * (z - bellZ);
                chunks.add(new long[] {distance, x, z});
            }
        }
        chunks.sort((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : a[1] != b[1] ? Long.compare(a[1], b[1]) : Long.compare(a[2], b[2]));
        LongOpenHashSet keep = new LongOpenHashSet();
        this.order = new long[chunks.size()];
        for (int i = 0; i < this.order.length; i++) {
            this.order[i] = ChunkPos.pack((int) chunks.get(i)[1], (int) chunks.get(i)[2]);
            keep.add(this.order[i]);
        }
        for (LongIterator stored = this.byChunk.keySet().iterator(); stored.hasNext(); ) {
            if (!keep.contains(stored.nextLong())) {
                stored.remove();
            }
        }
        this.cursor = 0;
        this.firstPassDone = false;
        this.nextSweepAt = Long.MIN_VALUE;
    }

    /** Farm blocks in one chunk that lie below the scan window, plus their crop spaces and water, sorted. */
    private static long[] sweep(ServerLevel level, LevelChunk chunk, AABB bounds) {
        LongOpenHashSet found = new LongOpenHashSet();
        LongOpenHashSet waterChecked = new LongOpenHashSet();
        LevelChunkSection[] sections = chunk.getSections();
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean structuresHere = !chunk.getAllReferences().isEmpty();   // no structure touches this chunk: skip the checks
        Claims claims = structuresHere ? Claims.get(level) : null;

        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(FarmDepthMemory::isFarmBlock)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int localY = 0; localY < 16; localY++) {
                for (int localZ = 0; localZ < 16; localZ++) {
                    for (int localX = 0; localX < 16; localX++) {
                        BlockState state = section.getBlockState(localX, localY, localZ);
                        if (!isFarmBlock(state)) {
                            continue;
                        }
                        int x = minX + localX;
                        int y = baseY + localY;
                        int z = minZ + localZ;
                        if (!insideXZ(bounds, x, z) || !belowScanWindow(level, x, y, z)) {
                            continue;
                        }
                        pos.set(x, y, z);
                        CropDefinition crop = state.is(Blocks.FARMLAND) ? null : CropDefinitionRegistry.byCropBlock(state.getBlock());
                        if (crop != null && crop.planting() instanceof CropPlantingStrategy.Hanging) {
                            // glow berry vines fill natural lush caves: only vines a player planted count
                            if (claims == null) {
                                claims = Claims.get(level);
                            }
                            if (!claims.plantedVine(level, pos, crop)) {
                                continue;
                            }
                        } else if (structuresHere && inStructure(level, pos) && !claims.covers(pos, state)) {
                            continue;   // part of a generated structure that no player has taken over
                        }
                        found.add(pos.asLong());
                        if (state.is(Blocks.FARMLAND)) {
                            found.add(BlockPos.asLong(x, y + 1, z));   // the crop space, planted or not
                            addFarmlandWater(level, pos, found, waterChecked);
                        } else if (crop != null && crop.planting() instanceof CropPlantingStrategy.NearWater) {
                            addCaneWater(level, pos, found, waterChecked);   // only sugar-cane-style crops need water
                        }
                    }
                }
            }
        }
        if (found.isEmpty()) {
            return NONE;
        }
        long[] result = found.toLongArray();
        Arrays.sort(result);
        return result;
    }

    /** True for the blocks FarmerManager's scan builds fields from (water aside): farmland, crops and fruit. */
    private static boolean isFarmBlock(BlockState state) {
        return state.is(Blocks.FARMLAND)
            || CropDefinitionRegistry.byCropBlock(state.getBlock()) != null
            || FarmSiteSurvey.isAnyFruitBlock(state.getBlock());
    }

    /** Below the part of the column FarmerManager scans (with a small overlap), so the regular scan never sees it. */
    private static boolean belowScanWindow(ServerLevel level, int x, int y, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
        return y < top - SURFACE_WINDOW + OVERLAP;
    }

    /** Water sources that hydrate this farmland: up to 4 blocks away, at its own level or one above (vanilla's rule). */
    private static void addFarmlandWater(ServerLevel level, BlockPos farmland, LongOpenHashSet found, LongOpenHashSet checked) {
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = -HYDRATION_RANGE; dx <= HYDRATION_RANGE; dx++) {
                for (int dz = -HYDRATION_RANGE; dz <= HYDRATION_RANGE; dz++) {
                    addIfWaterSource(level, farmland.offset(dx, dy, dz), found, checked);
                }
            }
        }
    }

    /** Sugar cane and other near-water crops: the water next to the block they stand on. */
    private static void addCaneWater(ServerLevel level, BlockPos crop, LongOpenHashSet found, LongOpenHashSet checked) {
        BlockPos ground = crop.below();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            addIfWaterSource(level, ground.relative(side), found, checked);
        }
    }

    private static void addIfWaterSource(ServerLevel level, BlockPos pos, LongOpenHashSet found, LongOpenHashSet checked) {
        if (!checked.add(pos.asLong()) || !level.isLoaded(pos)) {
            return;
        }
        FluidState fluid = level.getFluidState(pos);
        if (fluid.is(FluidTags.WATER) && fluid.isSource()) {
            found.add(pos.asLong());
        }
    }

    /** The same border test FarmerManager uses. */
    private static boolean insideXZ(AABB bounds, int x, int z) {
        return x >= Math.floor(bounds.minX) && x <= Math.floor(bounds.maxX) && z >= Math.floor(bounds.minZ) && z <= Math.floor(bounds.maxZ);
    }

    /** Inside one of a generated structure's pieces (its rooms), not just its outer box. Any mod's structures count. */
    private static boolean inStructure(ServerLevel level, BlockPos pos) {
        return level.structureManager().getStructureWithPieceAt(pos, ANY_STRUCTURE).isValid();
    }

    /**
     * Claims the connected field around a tile a player tilled or planted, if it lies in a generated structure. Farmland
     * fields are claimed by their farmland tiles (crops on them follow); other crops such as sugar cane or berry bushes by
     * the connected plants themselves.
     */
    static void claimField(ServerLevel level, BlockPos start, boolean farmland) {
        if (!level.isLoaded(start) || !inStructure(level, start)) {
            return;   // outside structures every field counts already
        }
        LongOpenHashSet field = new LongOpenHashSet();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        field.add(start.asLong());
        open.add(start.immutable());
        while (!open.isEmpty() && field.size() < MAX_CLAIM_TILES) {
            BlockPos at = open.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = at.relative(side);
                if (field.contains(next.asLong()) || !level.isLoaded(next)) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                boolean same = farmland
                    ? state.is(Blocks.FARMLAND)
                    : CropDefinitionRegistry.byCropBlock(state.getBlock()) != null;
                if (same) {
                    field.add(next.asLong());
                    open.add(next);
                }
            }
        }
        Claims.get(level).add(field);
    }

    /**
     * Fields players have taken over inside generated structures, and the glow berry vines players planted deep down,
     * saved per dimension.
     */
    static final class Claims extends SavedData {
        private static final String NAME = "towntopia_farm_claims";
        private static final String TAG_CLAIMED = "claimed";
        private static final String TAG_VINES = "planted_vines";
        /** The longest vine column walked up when looking for a planted segment. */
        private static final int MAX_VINE_LENGTH = 64;
        private static final SavedDataType<Claims> FACTORY = LegacySavedData.type(NAME, Claims::new, Claims::load, Claims::save);

        private final LongOpenHashSet claimed = new LongOpenHashSet();
        /** Vine segments a player placed. A vine grows down from its tip, so everything below a planted segment counts too. */
        private final LongOpenHashSet plantedVines = new LongOpenHashSet();

        static Claims get(ServerLevel level) {
            return LegacySavedData.get(level, FACTORY);
        }

        private static Claims load(CompoundTag tag, HolderLookup.Provider registries) {
            Claims claims = new Claims();
            for (long packed : tag.getLongArray(TAG_CLAIMED).orElse(new long[0])) {
                claims.claimed.add(packed);
            }
            for (long packed : tag.getLongArray(TAG_VINES).orElse(new long[0])) {
                claims.plantedVines.add(packed);
            }
            return claims;
        }

        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putLongArray(TAG_CLAIMED, this.claimed.toLongArray());
            tag.putLongArray(TAG_VINES, this.plantedVines.toLongArray());
            return tag;
        }

        void vinePlanted(BlockPos pos) {
            if (this.plantedVines.add(pos.asLong())) {
                this.setDirty();
            }
        }

        void vineRemoved(BlockPos pos) {
            if (this.plantedVines.remove(pos.asLong())) {
                this.setDirty();
            }
        }

        /** True when this vine segment, or one above it in the same hanging column, was placed by a player. */
        boolean plantedVine(ServerLevel level, BlockPos pos, CropDefinition vine) {
            if (this.plantedVines.isEmpty()) {
                return false;
            }
            BlockPos.MutableBlockPos at = pos.mutable();
            for (int i = 0; i < MAX_VINE_LENGTH; i++) {
                if (this.plantedVines.contains(at.asLong())) {
                    return true;
                }
                at.move(Direction.UP);
                if (!level.isLoaded(at) || !vine.matchesCropBlock(level.getBlockState(at).getBlock())) {
                    return false;
                }
            }
            return false;
        }

        void add(LongOpenHashSet tiles) {
            if (this.claimed.addAll(tiles)) {
                this.setDirty();
            }
        }

        /**
         * True when this farm block belongs to a claimed field: the tile itself, the farmland under a crop, or for a melon
         * or pumpkin, the stem's farmland next to it.
         */
        boolean covers(BlockPos pos, BlockState state) {
            if (this.claimed.contains(pos.asLong()) || this.claimed.contains(pos.below().asLong())) {
                return true;
            }
            if (FarmSiteSurvey.isAnyFruitBlock(state.getBlock())) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (this.claimed.contains(pos.relative(side).below().asLong())) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /** A player tilling or planting in a structure's farm claims it for the village; a planted glow berry is remembered. */
    @EventBusSubscriber(modid = "towntopia")
    public static final class Events {
        private Events() {
        }

        /**
         * 26.3 has no tool event for a hoe (it tills through its block transformer): the hoe's own use on a block is
         * caught instead, at the moment 1.21.1 sent the tilling event. Last, so a use another mod cancels claims nothing.
         */
        // PORT-CHECK: a tilling tool of another mod counts only if it carries Minecraft's hoe transformer or is tagged #minecraft:hoes
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onTill(UseItemOnBlockEvent event) {
            Player player = event.getPlayer();
            if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.ITEM_AFTER_BLOCK || player == null || !isHoe(event.getItemStack())) {
                return;
            }
            if (event.getLevel() instanceof ServerLevel level) {
                // 1.21.1 never let an adventure-mode player's hoe get as far as tilling; 26.3 checks that after this event
                if (!player.getAbilities().mayBuild
                        && !event.getItemStack().canPlaceOnBlockInAdventureMode(new BlockInWorld(level, event.getPos(), false))) {
                    return;
                }
                claimField(level, event.getPos(), true);   // still dirt now; its farmland neighbours join the claim
            }
        }

        private static boolean isHoe(ItemStack stack) {
            Holder<BlockTransformer> transformer = stack.get(DataComponents.BLOCK_TRANSFORMER);
            return transformer != null && (transformer.is(BlockTransformers.HOE) || stack.is(ItemTags.HOES));
        }

        @SubscribeEvent
        public static void onPlant(BlockEvent.EntityPlaceEvent event) {
            if (!(event.getEntity() instanceof Player) || !(event.getLevel() instanceof ServerLevel level)) {
                return;
            }
            BlockState placed = event.getPlacedBlock();
            CropDefinition crop = CropDefinitionRegistry.byCropBlock(placed.getBlock());
            if (crop == null) {
                return;
            }
            if (crop.planting() instanceof CropPlantingStrategy.Hanging) {
                Claims.get(level).vinePlanted(event.getPos());   // anywhere, not only in structures
                return;
            }
            BlockPos below = event.getPos().below();
            if (level.getBlockState(below).is(Blocks.FARMLAND)) {
                claimField(level, below, true);
            } else {
                claimField(level, event.getPos(), false);
            }
        }

        @SubscribeEvent
        public static void onBreak(BreakBlockEvent event) {
            if (event.getLevel() instanceof ServerLevel level) {
                CropDefinition crop = CropDefinitionRegistry.byCropBlock(event.getState().getBlock());
                if (crop != null && crop.planting() instanceof CropPlantingStrategy.Hanging) {
                    Claims.get(level).vineRemoved(event.getPos());
                }
            }
        }
    }
}
