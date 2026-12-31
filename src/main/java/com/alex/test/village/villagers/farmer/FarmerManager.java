package com.alex.test.village.villagers.farmer;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerPause;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.StockOrderStatus;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.crops.CropDefinition;
import com.alex.test.village.villagers.farmer.crops.CropDefinitionRegistry;
import com.alex.test.village.villagers.farmer.crops.CropHarvestStrategy;
import com.alex.test.village.villagers.farmer.crops.CropMaturity;
import com.alex.test.village.villagers.farmer.crops.CropPlantingStrategy;
import com.alex.test.village.villagers.farmer.crops.HarvestTool;
import com.alex.test.village.villagers.farmer.settings.FarmerSettings;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Per-village authority for farm discovery, planning and target ownership.
 *
 * <p>Discovered farms, their memory and every in-progress job are saved with
 * the village ({@link #saveState}/{@link #restoreState}), so a reload continues
 * exactly where the farmers left off. Tile classifications are not saved; they
 * are re-read from the world. No chunk is force-loaded and no worker scans the world.
 *
 * <p>This class finds farms (chunk scans and clustering into {@link FarmSite}s),
 * plans jobs, and owns reservations and assignments. Reading and classifying
 * the tiles of one site is {@link FarmSiteSurvey}'s job; the pure geometry
 * rules live in {@link FarmerPlanning}.
 */
public final class FarmerManager {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final int SCAN_INTERVAL_TICKS = 50;
    public static final int VALIDATION_INTERVAL_TICKS = 100;
    /** How long a field that was just read rests before it is read again; a tick more for every 40 plots. */
    private static final int FIELD_REST_TICKS = 20;
    public static final int RESERVATION_TICKS = 20 * 30;
    public static final int UNREACHABLE_RETRY_TICKS = 20 * 60;
    private static final int SUPPLY_RECHECK_TICKS = 100;
    /** How long a farmer that banked fetched planting items unplanted waits before fetching them again. */
    private static final int REFETCH_BLOCK_TICKS = 20 * 60 * 5;
    /**
     * Blocks read down from one above the top motion-blocking block. 12 still
     * reaches farmland under a roof sitting 10 blocks above it (greenhouses).
     */
    private static final int SURFACE_SCAN_DEPTH = 12;

    /** Water sources kept per scanned column, from the top down; see advanceChunkScan. */
    private static final int MAX_WATER_LAYERS = 2;
    private static final int SCAN_COLUMNS_PER_TICK = 2;
    private static final boolean DEBUG = Boolean.getBoolean("dynamicvillages.debug.farms");

    /** Saved by name: safe to add to. */
    public enum JobType {
        HARVEST,
        HARVEST_FRUIT,
        HARVEST_CANE,
        RETILL,
        PLANT,
        PLANT_CANE,
        TILL,
        FETCH_SUPPLIES,
        /** One bone meal on a growing crop, pod or bush. */
        BONEMEAL,
        /** Fill a composter with the carried item, and empty it once ready. */
        COMPOST,
        /** Bone meal (or bones to make it from) from storage. */
        FETCH_BONE_MEAL,
        /** Surplus compostables from storage, for the composter in {@code fruitSpace}. */
        FETCH_COMPOST,
        HARVEST_POD,
        PLANT_POD,
        PICK_BERRIES,
        PLANT_BUSH,
        /** Pick a glow berry vine segment; vines are never planted. */
        PICK_GLOW_BERRIES,
        /** Pull a ripe nether wart and put one back at once. */
        HARVEST_WART,
        /** Nether wart onto bare soul sand of a patch. */
        PLANT_WART;

        public boolean isFetch() {
            return this == FETCH_SUPPLIES || this == FETCH_BONE_MEAL || this == FETCH_COMPOST;
        }

        /** Work on cocoa, berries or nether wart, planned by {@link FarmerPerennials}. */
        public boolean isPerennial() {
            return this == HARVEST_POD || this == PLANT_POD || this == PICK_BERRIES || this == PLANT_BUSH
                    || this == PICK_GLOW_BERRIES || this == HARVEST_WART || this == PLANT_WART;
        }

        /** Jobs that take a crop: everything the Harvesting switch turns off. */
        public boolean isHarvest() {
            return this == HARVEST || this == HARVEST_FRUIT || this == HARVEST_CANE
                    || this == HARVEST_POD || this == PICK_BERRIES || this == PICK_GLOW_BERRIES || this == HARVEST_WART;
        }

        /** Jobs a farmer with no field work (Planting, Harvesting and Tilling all off) still does. */
        public boolean isBoneMealWork() {
            return this == BONEMEAL || this == COMPOST || this == FETCH_BONE_MEAL || this == FETCH_COMPOST;
        }
    }

    /**
     * {@code fruitSpace} is a second reserved cell: the melon/pumpkin slot of
     * a stem planting, or the composter a {@code FETCH_COMPOST} trip is for.
     */
    public record Job(UUID farmId, JobType type, BlockPos target,
                      @Nullable BlockPos interactionPos,
                      @Nullable BlockPos fruitSpace,
                      @Nullable Item plantingItem,
                      int supplyAmount, boolean ordinaryFieldJob,
                      long expiresAt) {}

    /** Saved by ordinal: add new types at the end. */
    private enum ObservationType {
        FARMLAND, CROP, STEM, FRUIT, CANE, WATER, PLAUSIBLE_SOIL, OPEN_WATER, COCOA, BERRY, GLOW_BERRY, WART
    }

    private record Observation(BlockPos pos, ObservationType type, long seenAt) implements FarmNotesByChunk.Note {
        @Override
        public int x() {
            return pos.getX();
        }

        @Override
        public int z() {
            return pos.getZ();
        }

        @Override
        public Kind kind() {
            return switch (type) {
                case WATER -> Kind.WATER;
                case OPEN_WATER -> Kind.OPEN_WATER;
                default -> Kind.LAND;
            };
        }
    }
    private record Reservation(UUID farmerId, long expiresAt) {}
    private record ChunkKey(int x, int z) {}

    public record FarmSnapshot(
            UUID id,
            Set<BlockPos> waterSources,
            Set<BlockPos> hydrationCoverage,
            Set<BlockPos> tillable,
            Set<BlockPos> tilled,
            Set<BlockPos> planted,
            Set<BlockPos> mature,
            Set<BlockPos> blocked,
            Map<BlockPos, BlockPos> fruitSpaces,
            @Nullable UUID assignedFarmer,
            @Nullable Job activeJob,
            long lastScan,
            long lastValidation,
            long lastActivity) {}

    /** What belongs on each plot, and why. Saved; everything else about a field is read from the world. */
    private final CropNotes cropNotes = new CropNotes();
    /** What players are doing in the fields right now. */
    private final PlayerVisits playerVisits = new PlayerVisits(cropNotes);
    /**
     * Where sugar cane and nether wart belong. Not among the notes of the plots: cane on a bank that is hoed later would
     * speak for the field. Only one plant fits each ground, so nothing is guessed from these.
     */
    private final CropNotes plantNotes = new CropNotes();
    private final PlayerVisits plantVisits = new PlayerVisits(plantNotes);
    private final PodVisits podVisits = new PodVisits();
    /** What the chunk scans saw. */
    private final Map<Long, Observation> observations = new LinkedHashMap<>();
    /**
     * {@link #observations} sorted by chunk; read it through {@link #notesByChunk()}, which
     * notices notes added or dropped. Code that changes a note's type must sort them again itself.
     */
    private final FarmNotesByChunk<Observation> notesByChunk = new FarmNotesByChunk<>();
    private final Map<UUID, FarmSite> farms = new LinkedHashMap<>();
    /** The fields to read again, whole, a piece of it each tick ({@link #workOnFields}). */
    private final ReadingOrder<UUID> toRead = new ReadingOrder<>();
    /** The field being read now. */
    @Nullable private FarmSiteSurvey.Look look;
    /** The drawing of all fields under way. */
    @Nullable private Redraw redraw;
    /** The next piece of work is a new drawing, if one is due; else a field is read in between. */
    private boolean drawNext = true;
    /** Chunks whose notes changed since the last drawing: fields that reach into them are read again after it. */
    private final Set<ChunkKey> redrawnFor = new HashSet<>();
    private final Map<Long, Reservation> reservations = new HashMap<>();
    private final Map<UUID, Job> assignments = new HashMap<>();
    private final Map<UUID, UUID> preferredFarm = new HashMap<>();
    /** The cocoa or berry patch each farmer last worked; kept apart from its field. Not saved. */
    private final Map<UUID, UUID> preferredPatch = new HashMap<>();
    /**
     * Farmers whose latest work was a patch, not their field. Between jobs
     * they count as working the patch: counted on the field they would go
     * back to, they made it look crowded and sent the rest to the bushes too.
     */
    private final Set<UUID> lastOnPatch = new HashSet<>();
    private final Map<UUID, Restoration> recentHarvests = new HashMap<>();
    private final Map<UUID, Long> nextSupplyCheck = new HashMap<>();
    /**
     * Planting items each farmer fetched and has planted none of since.
     * Banking one starts a wait in {@link #refetchBlockedUntil}. Not saved.
     */
    private final Map<UUID, Set<Item>> fetchedUnplanted = new HashMap<>();
    /** Per farmer, planting items it may not fetch again until this game time. Not saved. */
    private final Map<UUID, Map<Item, Long>> refetchBlockedUntil = new HashMap<>();
    private final Map<Long, Integer> failures = new HashMap<>();
    private final Map<Long, Long> retryAfter = new HashMap<>();
    private final OutOfReach outOfReach = new OutOfReach();

    /**
     * Farmers whose last work request came back empty, until when they count no field work
     * (docs/features/farmer/2026-12-04-farmer-empty-work-sessions.plan.md round 2). Not saved.
     */
    private record NoJobWait(long until, boolean noStand) {}
    private final Map<UUID, NoJobWait> noJobWaits = new HashMap<>();
    /** Set while one {@link #requestJob} runs: some spot was skipped for having no place to stand. */
    private boolean requestSawNoStand;

    /** The farmer's work session found no job: no field work for {@link #UNREACHABLE_RETRY_TICKS}. */
    public void noteNoJob(UUID farmerId, long now) {
        noJobWaits.put(farmerId, new NoJobWait(now + UNREACHABLE_RETRY_TICKS, requestSawNoStand));
    }

    private boolean inNoJobWait(UUID farmerId, long now) {
        NoJobWait wait = noJobWaits.get(farmerId);
        if (wait == null) return false;
        if (now < wait.until()) return true;
        noJobWaits.remove(farmerId);
        return false;
    }
    private final Map<Item, Integer> supplyClaims = new HashMap<>();
    private final List<ChunkKey> scanChunks = new ArrayList<>();
    private ChunkScan chunkScan;
    private int scanCursor;
    private final FarmDepthMemory depthMemory = new FarmDepthMemory();

    /**
     * {@link #plausibleFarmSoil}'s answer for each water source. Answers are
     * dropped when a chunk scan sees a change in or next to their chunk, when
     * a block change is reported within the 9x9 footprint, when the buildings
     * change (those a building can affect), and all at once every
     * {@link #MEMO_FULL_RESET_TICKS} as a safety net for changes nobody
     * reports (none since {@link FarmGroundWatch}, unless its hook misses).
     */
    private final FarmSoilMemory<BlockPos> soilMemory = new FarmSoilMemory<>();
    /** {@link #buildingsSignature} at the last rebuild; a different one drops the answers buildings can change. */
    private long soilMemoBuildingsSignature = Long.MIN_VALUE;
    /** When the memo was last emptied; {@code Long.MIN_VALUE} until the first rebuild. */
    private long lastMemoFullClearAt = Long.MIN_VALUE;
    /** Ten game minutes: the longest an unreported block change can hide behind a memo entry. */
    private static final int MEMO_FULL_RESET_TICKS = 12000;
    /**
     * Next tick each farmer may try seed crafting. Lives here, not on the
     * activity: a new work session is a new activity, and a per-activity
     * timer reset every session, letting a failed craft loop on the chest.
     */
    private final Map<UUID, Long> nextSeedCraft = new HashMap<>();
    /** Chunks where crops grew outside every known farm; scanned before the round-robin. */
    private final Set<ChunkKey> priorityChunks = new LinkedHashSet<>();
    /** Chunks inside the border nobody has looked at since the game was started, the nearest to the bell first. */
    private final Set<ChunkKey> unseenChunks = new LinkedHashSet<>();
    private long nextUnseenAt = Long.MIN_VALUE;
    /** Chunks where a player just hoed or planted ground no field has yet: looked at after a second of quiet, five at most. */
    private final QuietWait<ChunkKey> newGround = new QuietWait<>(20, 100);
    /** Every place the game changed since the last tick, whoever did it ({@link FarmGroundWatch}). */
    private final ChangedGround changedGround = new ChangedGround(2048);
    /** How many of them are looked at in one tick; a blast or a bucket brings a hundred. */
    private static final int CHANGES_PER_TICK = 256;
    /**
     * Chunks to look at because of such a change. Some never come to rest (ice beside a field, a machine that pours and
     * scoops), and a look that finds something draws every field again: once in ten seconds for the same chunk.
     */
    private final QuietWait<ChunkKey> changedChunks = new QuietWait<>(20, 100, 200);
    /** Cocoa and sweet berry patches, which need no water and live outside the field sites. */
    private final FarmerPerennials perennials = new FarmerPerennials(plantNotes, podVisits);

    /** One farmer's bone meal timer: uses left in this burst, and when the next burst may start. */
    private static final class BoneMealGate {
        int uses;
        long nextBurstAt = Long.MIN_VALUE;
        /** {@link #boneMealWorkDue}'s last answer while a burst waits, so polling stays cheap. */
        long workCheckedAt = Long.MIN_VALUE;
        boolean workFound;
    }

    /** How long a "bone meal is due" answer is reused before the crops are looked at again. */
    private static final int BONE_MEAL_WORK_RECHECK_TICKS = 100;

    private final Map<UUID, BoneMealGate> boneMealGates = new HashMap<>();
    /**
     * Berries each farmer picked and may still plant. Berries are food: a
     * farmer plants only what it picked itself, never berries from storage
     * or its meal reserve. Not saved; after a reload it waits for its next pick.
     */
    private final Map<UUID, Integer> berryPlantAllowance = new HashMap<>();
    /** Next tick each farmer may look for composting work. */
    private final Map<UUID, Long> nextCompostCheck = new HashMap<>();
    /** When a farmer with no hoe goes for one. */
    private final FarmerHoeTrips hoeTrips = new FarmerHoeTrips();
    /**
     * Diary lines from a farmer's last job request: targets it found no spot
     * to stand by, and why composting found nothing. The manager keeps no
     * diary of its own; the farmer takes these right after it asks.
     */
    private final Map<UUID, List<String>> requestNotes = new HashMap<>();
    private static final int COMPOST_CHECK_TICKS = 20 * 30;
    private static final int FOOD_URGENCY_REFRESH_TICKS = 20 * 30;
    private static final int COMPOSTER_REFRESH_TICKS = 20 * 10;
    private double foodUrgency;
    private long foodUrgencyAt = Long.MIN_VALUE;
    private Set<BlockPos> composters = Set.of();
    private long compostersAt = Long.MIN_VALUE;
    private int validationCursor;
    private long fieldsReadBesideBuildings = Long.MIN_VALUE;
    private long nextScanAt = Long.MIN_VALUE;
    private long nextValidationAt = Long.MIN_VALUE;
    private long boundsSignature = Long.MIN_VALUE;
    /** Restored sites still waiting for their first survey; true once surveyed with part of the site unloaded. */
    private final Map<UUID, Boolean> restoredSites = new LinkedHashMap<>();
    /** Restored jobs whose farmer entity has not joined the level yet. */
    private final Set<UUID> restoredAwaitingFarmer = new HashSet<>();
    private int restoredScanCursor = -1;
    private static final class ChunkScan {
        final ChunkKey chunk;
        final long startedAt;
        final Map<Long, Observation> found = new HashMap<>();
        int nextColumn;

        ChunkScan(ChunkKey chunk, long startedAt) {
            this.chunk = chunk;
            this.startedAt = startedAt;
        }
    }
    /** Taken at server shutdown, before this state is cleared and the world is saved. */
    @Nullable private CompoundTag shutdownSnapshot;

    /** Called once per logical-server tick by the owning village. */
    public void tick(ServerLevel level, VillageManager village) {
        if (level == null || level.isClientSide()) return;
        long now = level.getGameTime();
        long startedAt = System.nanoTime();
        stats.reset();
        expireAssignments(village, now);
        long mark = System.nanoTime();
        stats.expireNanos = mark - startedAt;

        // A smaller border cut through a field: its fields are drawn again from the tiles still inside, so the row just
        // outside is no longer handed out as work.
        if (rebuildChunkListIfNeeded(village, now)) drawFieldsAgain(now);
        for (BlockPos changed : depthMemory.tick(level, village)) {
            discoverAt(changed);
        }
        if (!changedGround.isEmpty()) lookAtChangedGround(level, now);
        judgeVisits(level, village, now, false);
        judgePlantVisits(level, village, now, false);
        endWaits(level, village, now);
        for (ChunkKey chunk : newGround.due(now)) {
            if (scanChunks.contains(chunk)) priorityChunks.add(chunk); // else it lies outside this village's border
        }
        for (ChunkKey chunk : changedChunks.due(now)) {
            if (scanChunks.contains(chunk)) priorityChunks.add(chunk);
        }

        readRestoredSites(level);
        stats.restoreNanos = System.nanoTime() - mark;
        mark = System.nanoTime();

        // A drawing under way goes by the notes as they were when it began.
        if (redraw == null) lookAtChunks(level, village, now);
        stats.scanNanos = System.nanoTime() - mark;
        mark = System.nanoTime();

        workOnFields(level, village, now);
        if (perennialRebuildPending) {
            perennialRebuildPending = false;
            // The first tick after a load is heavy enough: don't sort the notes in it.
            rebuildPerennials(level, village, now, observations.values());
        }
        perennials.tick(level, village, now);
        stats.dirtyNanos = System.nanoTime() - mark;
        mark = System.nanoTime();

        if (nextValidationAt == Long.MIN_VALUE) nextValidationAt = now + VALIDATION_INTERVAL_TICKS;
        if (now >= nextValidationAt) {
            nextValidationAt = now + VALIDATION_INTERVAL_TICKS;
            checkOneField(level, village, now);
        }
        stats.validateNanos = System.nanoTime() - mark;

        long total = System.nanoTime() - startedAt;
        if (total >= SLOW_TICK_NANOS) logSlowTick(total);
    }

    // -------------------------------------------------------------------------
    // Slow-tick report: which part of one tick of farm bookkeeping ate the time.
    // -------------------------------------------------------------------------

    /** A farm tick at or over this is logged with its breakdown; the village's own report uses the same. */
    private static final long SLOW_TICK_NANOS = 15_000_000L;

    /** Where the current tick's time went. Reset at the start of every tick. */
    private static final class TickStats {
        long expireNanos, restoreNanos, scanNanos, dirtyNanos, validateNanos;
        /** Time in {@link Redraw}, and what the one that ended this tick was made from (0 while one is under way). */
        long drawNanos;
        int drawnNotes, drawnWater, drawnFields;
        /** Water blocks whose soil answer came from {@link #soilMemory}, and those computed afresh. */
        int soilMemoHits, soilMemoMisses;
        long surveyNanos;
        int surveys;
        long worstSurveyNanos;
        @Nullable FarmSite worstSurveySite;

        void reset() {
            expireNanos = restoreNanos = scanNanos = dirtyNanos = validateNanos = 0L;
            drawNanos = 0L;
            drawnNotes = drawnWater = drawnFields = 0;
            soilMemoHits = soilMemoMisses = 0;
            surveyNanos = 0L;
            surveys = 0;
            worstSurveyNanos = 0L;
            worstSurveySite = null;
        }
    }

    private final TickStats stats = new TickStats();

    /** Reads a whole field at once, for those who cannot wait for {@link #workOnFields}. */
    private void surveySite(ServerLevel level, VillageManager village, FarmSite site, long now) {
        long began = System.nanoTime();
        if (look != null && look.site == site) look = null;
        toRead.done(site.id);
        FarmSiteSurvey.refreshSite(level, village, site, now);
        hasBeenRead(site);
        long took = System.nanoTime() - began;
        stats.surveyNanos += took;
        stats.surveys++;
        if (took > stats.worstSurveyNanos) {
            stats.worstSurveyNanos = took;
            stats.worstSurveySite = site;
        }
    }

    private void logSlowTick(long total) {
        StringBuilder line = new StringBuilder();
        appendPhase(line, "expire", stats.expireNanos);
        appendPhase(line, "restoredSurveys", stats.restoreNanos);
        appendPhase(line, "chunkScan", stats.scanNanos);
        if (stats.drawNanos > 0L) {
            line.append(" (drawFields=").append(stats.drawNanos / 1_000_000L)
                    .append("ms: ").append(stats.drawnNotes).append(" notes, ")
                    .append(stats.drawnWater).append(" water, ")
                    .append(stats.drawnFields).append(" fields, soilMemo=")
                    .append(stats.soilMemoHits).append('/').append(stats.soilMemoMisses).append(')');
        }
        appendPhase(line, "dirtySurvey", stats.dirtyNanos);
        appendPhase(line, "validateOne", stats.validateNanos);
        line.append(" | ").append(stats.surveys).append(" site survey(s) ")
                .append(stats.surveyNanos / 1_000_000L).append(" ms");
        FarmSite worst = stats.worstSurveySite;
        if (worst != null) {
            line.append(", slowest ").append(stats.worstSurveyNanos / 1_000_000L).append(" ms: ")
                    .append(describeSurveyBox(worst));
        }
        LOGGER.info("[FarmerManager] Slow farm tick {} ms:{} | {} site(s) tracked, {} observations",
                total / 1_000_000L, line, farms.size(), observations.size());
    }

    private static void appendPhase(StringBuilder line, String name, long nanos) {
        if (nanos < 1_000_000L) return;
        line.append(' ').append(name).append('=').append(nanos / 1_000_000L).append("ms");
    }

    /** The site's anchor count and the box {@link FarmSiteSurvey#refreshSite} walks for it. */
    private static String describeSurveyBox(FarmSite site) {
        if (site.anchors.isEmpty()) return "0 anchors";
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : site.anchors) {
            minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
            minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
            minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
        }
        // refreshSite pads the box by one on every side.
        int sizeX = maxX - minX + 3, sizeY = maxY - minY + 3, sizeZ = maxZ - minZ + 3;
        return site.anchors.size() + " anchors, box " + sizeX + "x" + sizeY + "x" + sizeZ
                + " (" + ((long) sizeX * sizeY * sizeZ) + " cells) at "
                + minX + "," + minY + "," + minZ;
    }

    /** @return true when the border changed and some of what was seen is outside it now */
    private boolean rebuildChunkListIfNeeded(VillageManager village, long now) {
        AABB bounds = village.borderBounds();
        if (bounds == null) return false;
        long signature = Double.doubleToLongBits(bounds.minX);
        signature = 31L * signature + Double.doubleToLongBits(bounds.maxX);
        signature = 31L * signature + Double.doubleToLongBits(bounds.minZ);
        signature = 31L * signature + Double.doubleToLongBits(bounds.maxZ);
        signature = 31L * signature + village.getBellPos().asLong();
        signature = 31L * signature + village.getGraphChunkRadius();
        if (signature == boundsSignature) return false;

        boundsSignature = signature;
        // Looked at again from the start, if it still lies inside.
        ChunkKey halfSeen = chunkScan == null ? null : chunkScan.chunk;
        chunkScan = null;
        // The fields it goes by may be gone below. What it was to read again is still to be read.
        if (redraw != null) {
            redrawnFor.addAll(redraw.changed);
            drawFieldsAgain(now);
        }
        redraw = null;
        Set<ChunkKey> known = new HashSet<>(scanChunks);
        scanChunks.clear();
        int minChunkX = ((int) Math.floor(bounds.minX)) >> 4;
        int maxChunkX = ((int) Math.floor(bounds.maxX)) >> 4;
        int minChunkZ = ((int) Math.floor(bounds.minZ)) >> 4;
        int maxChunkZ = ((int) Math.floor(bounds.maxZ)) >> 4;
        for (int x = minChunkX; x <= maxChunkX; x++) {
            for (int z = minChunkZ; z <= maxChunkZ; z++) scanChunks.add(new ChunkKey(x, z));
        }
        int originChunkX = village.getBellPos().getX() >> 4;
        int originChunkZ = village.getBellPos().getZ() >> 4;
        scanChunks.sort(Comparator
                .comparingInt((ChunkKey chunk) -> {
                    int dx = chunk.x() - originChunkX;
                    int dz = chunk.z() - originChunkZ;
                    return dx * dx + dz * dz;
                })
                .thenComparingInt(ChunkKey::x)
                .thenComparingInt(ChunkKey::z));
        if (halfSeen != null && scanChunks.contains(halfSeen)) priorityChunks.add(halfSeen);
        unseenChunks.retainAll(scanChunks);
        for (ChunkKey chunk : scanChunks) if (!known.contains(chunk)) unseenChunks.add(chunk);
        scanCursor = restoredScanCursor >= 0 && restoredScanCursor < scanChunks.size()
                ? restoredScanCursor : 0;
        restoredScanCursor = -1;
        boolean cut = observations.entrySet().removeIf(entry -> !inside(bounds, entry.getValue().pos()));
        farms.entrySet().removeIf(entry -> entry.getValue().anchors.stream().noneMatch(pos -> inside(bounds, pos)));
        if (look != null && !farms.containsValue(look.site)) look = null;
        debug("recalculated {} farm-scan chunks", scanChunks.size());
        return cut;
    }

    /**
     * One look at a chunk goes on, or the next begins: where something changed, then where nobody has looked yet (the
     * game was started, the border grew, land was made or loaded for the first time), then the slow round.
     */
    private void lookAtChunks(ServerLevel level, VillageManager village, long now) {
        if (nextScanAt == Long.MIN_VALUE) nextScanAt = now + SCAN_INTERVAL_TICKS;
        if (chunkScan == null) {
            ChunkKey unseen = priorityChunks.isEmpty() ? unseenChunk(level, now) : null;
            if (unseen != null) priorityChunks.add(unseen);
            if (now < nextScanAt && priorityChunks.isEmpty()) return;
            // A look out of turn leaves the slow round its own: where something never comes to rest it would not get on.
            if (priorityChunks.isEmpty()) nextScanAt = now + SCAN_INTERVAL_TICKS;
            beginChunkScan(level, now);
        }
        if (chunkScan != null) advanceChunkScan(level, village);
    }

    /** The nearest chunk nobody has looked at that is loaded, or null. */
    @Nullable
    private ChunkKey unseenChunk(ServerLevel level, long now) {
        if (unseenChunks.isEmpty() || now < nextUnseenAt) return null;
        for (ChunkKey chunk : unseenChunks) {
            if (readyChunk(level, chunk) != null) return chunk;
        }
        nextUnseenAt = now + 20;
        return null;
    }

    /** The chunk, or null while it is not loaded: "has chunk" already says yes while it loads, and asking for it then holds up the server. */
    @Nullable
    private static LevelChunk readyChunk(ServerLevel level, ChunkKey chunk) {
        return level.getChunkSource().getChunkNow(chunk.x(), chunk.z());
    }

    private void beginChunkScan(ServerLevel level, long now) {
        if (scanChunks.isEmpty()) return;
        ChunkKey chosen = null;
        Iterator<ChunkKey> priority = priorityChunks.iterator();
        while (chosen == null && priority.hasNext()) {
            ChunkKey candidate = priority.next();
            priority.remove();
            if (readyChunk(level, candidate) != null) chosen = candidate;
            // On its way: looked at as soon as it is there.
            else unseenChunks.add(candidate);
        }
        for (int checked = 0; chosen == null && checked < scanChunks.size(); checked++) {
            ChunkKey candidate = scanChunks.get(scanCursor++);
            if (scanCursor >= scanChunks.size()) scanCursor = 0;
            if (readyChunk(level, candidate) != null) {
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) return;

        chunkScan = new ChunkScan(chosen, now);
        notesByChunk(); // the first sorting after a load goes here, not in the heavier tick that ends the scan
    }

    private void advanceChunkScan(ServerLevel level, VillageManager village) {
        ChunkScan scan = chunkScan;
        int minX = scan.chunk.x() << 4;
        int minZ = scan.chunk.z() << 4;
        LevelChunk chunk = readyChunk(level, scan.chunk);
        if (chunk == null) {
            unseenChunks.add(scan.chunk);
            chunkScan = null;
            return;
        }
        AABB bounds = village.borderBounds();
        // Nearly every piece of 16 blocks a chunk is made of holds nothing a farmer cares for: its own list of blocks says so.
        LevelChunkSection[] sections = chunk.getSections();
        boolean[] worthALook = new boolean[sections.length];
        boolean any = false;
        for (int i = 0; i < sections.length; i++) {
            any |= worthALook[i] = !sections[i].hasOnlyAir() && sections[i].maybeHas(state -> observationType(state) != null);
        }
        if (!any) scan.nextColumn = 256;
        int end = Math.min(256, scan.nextColumn + SCAN_COLUMNS_PER_TICK * 16);
        for (; scan.nextColumn < end; scan.nextColumn++) {
            int x = minX + scan.nextColumn / 16;
            int z = minZ + scan.nextColumn % 16;
                if (bounds == null || !insideXZ(bounds, x, z)) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
                int bottom = Math.max(level.getMinBuildHeight(), top - SURFACE_SCAN_DEPTH);
                int waterInColumn = 0;
                for (int y = top; y >= bottom; y--) {
                    int section = level.getSectionIndex(y);
                    if (section >= worthALook.length || !worthALook[section]) {
                        y = Math.min(y, SectionPos.sectionToBlockCoord(level.getSectionYFromSectionIndex(section)));
                        continue;
                    }
                    BlockPos pos = new BlockPos(x, y, z);
                    ObservationType type = observationType(level, pos);
                    // Only the top water layers can sit beside a field:
                    // hydration pairs water with soil at the tile's own level
                    // or one below. A lake or sea scanned 12 deep was 146k
                    // water observations, and every site rebuild walked them
                    // all (85 ms a rebuild beside an ocean).
                    if (type == ObservationType.WATER && ++waterInColumn > MAX_WATER_LAYERS) continue;
                    if (type != null) scan.found.put(pos.asLong(),
                            new Observation(pos, type, scan.startedAt));
                }
        }
        if (scan.nextColumn < 256) return;
        for (BlockPos deep : depthMemory.positions(scan.chunk.x(), scan.chunk.z())) {
            if (bounds != null && inside(bounds, deep) && !scan.found.containsKey(deep.asLong())) {
                ObservationType type = observationType(level, deep);
                if (type != null) {
                    scan.found.put(deep.asLong(), new Observation(deep, type, scan.startedAt));
                }
            }
        }
        // Cane and wart keep their row while nothing stands there: a player harvested the last of it.
        for (long spot : plantNotes.cropsIn(scan.chunk.x(), scan.chunk.z())) {
            BlockPos feet = BlockPos.of(spot);
            if (scan.found.containsKey(spot) || bounds != null && !inside(bounds, feet)) continue;
            ObservationType type = notedPlant(level, feet);
            if (type != null) scan.found.put(spot, new Observation(feet, type, scan.startedAt));
        }

        chunkScan = null;
        unseenChunks.remove(scan.chunk);
        Map<Long, Observation> previous = new HashMap<>();
        FarmNotesByChunk<Observation> notes = notesByChunk();
        long chunkKey = FarmNotesByChunk.chunkKey(minX, minZ);
        for (Observation old : notes.inChunk(chunkKey)) {
            long key = old.pos().asLong();
            observations.remove(key);
            previous.put(key, old);
        }
        classifyOpenWater(scan.found, observations);
        observations.putAll(scan.found);
        notes.replace(chunkKey, scan.found.values());
        boolean changed = previous.size() != scan.found.size();
        if (!changed) {
            for (Map.Entry<Long, Observation> entry : scan.found.entrySet()) {
                Observation old = previous.get(entry.getKey());
                if (old == null || old.type() != entry.getValue().type()) {
                    changed = true;
                    break;
                }
            }
        }
        if (changed) {
            // A water block's 9x9 footprint reaches 4 blocks into the next
            // chunk, so answers remembered for the neighbours may have read
            // blocks of this chunk too.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    soilMemory.forgetChunk(FarmNotesByChunk.chunkKey(minX + dx * 16, minZ + dz * 16));
                }
            }
            redrawnFor.add(scan.chunk);
            drawFieldsAgain(level.getGameTime());
        }
    }

    /** What an empty spot still counts as because cane or wart belongs there, or null. */
    @Nullable
    private ObservationType notedPlant(ServerLevel level, BlockPos feet) {
        CropNotes.Note note = plantNotes.get(feet.asLong());
        CropDefinition plant = note == null || note.leavesEmpty() || !level.getBlockState(feet).isAir() ? null : plantFor(level, feet);
        if (plant == null || !plant.id().toString().equals(note.crop())) return null;
        return plant.planting() instanceof CropPlantingStrategy.NearWater ? ObservationType.CANE : ObservationType.WART;
    }

    /** The cane or wart that farmers would plant on this ground, whatever stands on it now, or null. */
    @Nullable
    private static CropDefinition plantFor(ServerLevel level, BlockPos feet) {
        CropDefinition cane = FarmSiteSurvey.stackGround(level, feet);
        if (cane != null) return cane;
        CropDefinition wart = FarmerPerennials.definitionFor(FarmerPerennials.Kind.WART);
        return wart != null && wart.planting() instanceof CropPlantingStrategy.OnPlacedSoil soil
                && soil.matchesSoil(level.getBlockState(feet.below()).getBlock()) ? wart : null;
    }

    /** Whether cane or wart grows on this block, water beside it or not. */
    private static boolean isPlantSoil(ServerLevel level, BlockPos ground) {
        Block block = level.getBlockState(ground).getBlock();
        for (CropDefinition plant : CropDefinitionRegistry.all()) {
            if (plant.planting() instanceof CropPlantingStrategy.NearWater water && water.matchesSoil(block)
                    || plant.planting() instanceof CropPlantingStrategy.OnPlacedSoil soil && soil.matchesSoil(block)) return true;
        }
        return false;
    }

    @Nullable
    private static ObservationType observationType(ServerLevel level, BlockPos pos) {
        return observationType(level.getBlockState(pos));
    }

    @Nullable
    private static ObservationType observationType(BlockState state) {
        if (state.is(Blocks.FARMLAND)) return ObservationType.FARMLAND;
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(state.getBlock());
        if (definition != null) {
            if (definition.planting() instanceof CropPlantingStrategy.OnLog) return ObservationType.COCOA;
            if (definition.planting() instanceof CropPlantingStrategy.OnSoil) return ObservationType.BERRY;
            if (definition.planting() instanceof CropPlantingStrategy.Hanging) return ObservationType.GLOW_BERRY;
            if (definition.planting() instanceof CropPlantingStrategy.OnPlacedSoil) return ObservationType.WART;
            if (definition.maturity() instanceof CropMaturity.AttachedFruit) return ObservationType.STEM;
            if (definition.planting() instanceof CropPlantingStrategy.NearWater) return ObservationType.CANE;
            return ObservationType.CROP;
        }
        if (FarmSiteSurvey.isAnyFruitBlock(state.getBlock())) return ObservationType.FRUIT;
        if (state.getFluidState().is(FluidTags.WATER) && state.getFluidState().isSource()) {
            return ObservationType.WATER;
        }
        return null;
    }

    /** The notes, or what a player wants of the ground, are not what they were. */
    private void drawFieldsAgain(long now) {
        if (!fieldsChanged) fieldsChangedAt = now;
        fieldsChanged = true;
    }

    /** One field often lies in several chunks: all that wait to be looked at are, a second at most, before it is drawn. */
    private boolean isDrawingDue(long now) {
        return fieldsChanged && (chunkScan == null && priorityChunks.isEmpty() || now - fieldsChangedAt >= FIELD_REST_TICKS);
    }

    /** Draws the fields anew, or reads the next one, until this tick's share of work is done. */
    private void workOnFields(ServerLevel level, VillageManager village, long now) {
        int work = FarmerPlanning.WORK_PER_TICK;
        while (work > 0) {
            if (redraw == null && look == null) {
                boolean draw = isDrawingDue(now);
                if (!draw || !drawNext) look = nextToRead(level, village, now);
                if (look == null) {
                    if (!draw) return;
                    redraw = new Redraw(now);
                }
            }
            if (redraw != null) {
                long began = System.nanoTime();
                work = redraw.go(level, village, work, now);
                stats.drawNanos += System.nanoTime() - began;
                if (!redraw.done) return;
                redraw = null;
                drawNext = false;
                continue;
            }
            if (look.landIsGone()) {
                toRead.again(look.site.id);
                look = null;
                continue;
            }
            work = look.go(work, now);
            if (!look.done()) return;
            FarmSite site = look.site;
            look = null;
            drawNext = true;
            hasBeenRead(site);
            if (!restoredSites.containsKey(site.id)) dropWrongJobs(level, site);
        }
    }

    @Nullable
    private FarmSiteSurvey.Look nextToRead(ServerLevel level, VillageManager village, long now) {
        while (true) {
            UUID id = toRead.next(field -> {
                FarmSite site = farms.get(field);
                return site == null || now - site.lastValidation >= FIELD_REST_TICKS + site.anchors.size() / 40;
            });
            if (id == null) return null;
            FarmSite site = farms.get(id);
            if (site != null && site.anchors.stream().anyMatch(level::hasChunkAt)) return new FarmSiteSurvey.Look(level, village, site);
        }
    }

    private void hasBeenRead(FarmSite site) {
        // The save's own jobs wait until all of their field is there to be seen.
        if (site.redrawn && !restoredSites.containsKey(site.id)) {
            site.redrawn = false;
            for (Map.Entry<UUID, Job> entry : new ArrayList<>(site.activeJobs.entrySet())) {
                if (!site.covers(entry.getValue().target())) release(entry.getKey());
            }
        }
        if (site.unknown) {
            site.unknown = false;
            // Farmers who found nothing to do a moment ago look again. Only for a new field: ripe crops in a sealed one
            // would start them, find no place to stand and send them off again, over and over.
            noJobWaits.clear();
        }
    }

    private void dropWrongJobs(ServerLevel level, FarmSite site) {
        for (Map.Entry<UUID, Job> entry : new ArrayList<>(site.activeJobs.entrySet())) {
            if (!validateJob(level, entry.getValue())) release(entry.getKey());
        }
    }

    /**
     * All fields drawn anew from the notes, a piece of work at a time: which ground belongs together, with which water
     * and which fruit. Nothing changes until the last piece, and no chunk is looked at meanwhile: it goes by the notes
     * as they were when it began.
     */
    private final class Redraw {
        /** One field as it lies now, and the one it was. */
        private record Drawn(@Nullable FarmSite prior, UUID id, boolean cropField, Set<BlockPos> ground, Set<BlockPos> water,
                             List<BlockPos> fruits) {}

        private static final int NOTES_AT_ONCE = 500;

        private final long startedAt;
        private final Set<ChunkKey> changed = Set.copyOf(redrawnFor);
        private List<Observation> land;
        private final Map<Long, Observation> agricultural = new HashMap<>();
        private final List<BlockPos> fruits = new ArrayList<>(), water = new ArrayList<>();
        private final List<Long> waterChunks = new ArrayList<>();
        private final List<List<Observation>> waterNotes = new ArrayList<>();
        private int waterNoted;
        private FieldGroups groups;
        private List<Set<Integer>> waterByField, fruitsByField;
        private final List<Set<BlockPos>> grounds = new ArrayList<>();
        private final List<Boolean> cropFields = new ArrayList<>();
        private final Map<UUID, Drawn> drawn = new LinkedHashMap<>();
        private int step, next;
        boolean done;

        Redraw(long now) {
            startedAt = now;
            fieldsChanged = false;
            redrawnFor.clear();
        }

        /** @return the work left over */
        int go(ServerLevel level, VillageManager village, int work, long now) {
            while (!done) {
                int cost = switch (step) {
                    case 0 -> 50;
                    case 1 -> Math.min(NOTES_AT_ONCE, land.size() - next);
                    case 2 -> 50 + land.size() / 8;
                    case 3 -> 1;
                    case 4 -> agricultural.size() / 2;
                    case 5 -> 100;
                    case 6 -> agricultural.size() / 4;
                    case 7 -> agricultural.size() / 4 + water.size() / 2 + fruits.size();
                    case 8, 9 -> next < groups.groups().size() ? groups.groups().get(next).size() : 0;
                    default -> agricultural.size() / 8;
                };
                if (!FarmerPlanning.fits(cost, work)) return 0;
                work -= cost;
                switch (step) {
                    case 0 -> {
                        begin(village);
                        go(1);
                    }
                    case 1 -> {
                        sortNotes();
                        if (next >= land.size()) go(2);
                    }
                    case 2 -> {
                        rebuildPerennials(level, village, now, land);
                        go(3);
                    }
                    case 3 -> {
                        if (next < waterChunks.size()) work -= soilRoundWater(level, village, next++);
                        else go(4);
                    }
                    case 4 -> {
                        List<FarmerPlanning.Point> ground = new ArrayList<>(agricultural.size());
                        for (Observation observation : agricultural.values()) ground.add(FarmSiteSurvey.point(observation.pos()));
                        groups = new FieldGroups(ground, 2, 1);
                        go(5);
                    }
                    case 5 -> {
                        if (groups.go(100)) go(6);
                    }
                    case 6 -> {
                        findWater();
                        go(7);
                    }
                    case 7 -> {
                        shareOutWaterAndFruit();
                        go(8);
                    }
                    case 8 -> {
                        if (next < groups.groups().size()) layOut(next++);
                        else go(9);
                    }
                    case 9 -> {
                        if (next < groups.groups().size()) draw(village, next++);
                        else go(10);
                    }
                    default -> {
                        takeOver(level, now);
                        done = true;
                    }
                }
            }
            return work;
        }

        private void go(int nextStep) {
            step = nextStep;
            next = 0;
        }

        private void begin(VillageManager village) {
            // The soil memory only knows about changes it was told of. A building
            // change (a new room, a rescan moving functional blocks) is not
            // reported per block, so the buildings are fingerprinted here and the
            // answers a building can change are dropped; and every ten minutes
            // everything is thrown away regardless. That full clear is asked
            // first: the buildings always look changed on the first rebuild, and
            // the second one would then throw everything away again.
            long buildings = buildingsSignature(village);
            if (lastMemoFullClearAt == Long.MIN_VALUE
                    || startedAt - lastMemoFullClearAt >= MEMO_FULL_RESET_TICKS) {
                soilMemory.forgetAll();
                lastMemoFullClearAt = startedAt;
            } else if (buildings != soilMemoBuildingsSignature) {
                soilMemory.forgetWhatBuildingsChange();
            }
            soilMemoBuildingsSignature = buildings;
            FarmNotesByChunk<Observation> notes = notesByChunk();
            land = notes.land();
            notes.forEachWaterChunk((chunk, sources) -> {
                waterChunks.add(chunk);
                waterNotes.add(sources);
                waterNoted += sources.size();
            });
        }

        private void sortNotes() {
            for (int end = Math.min(land.size(), next + NOTES_AT_ONCE); next < end; next++) {
                Observation observation = land.get(next);
                switch (observation.type()) {
                    case FRUIT -> fruits.add(observation.pos());
                    // They need no water: they never anchor a field.
                    case COCOA, BERRY, GLOW_BERRY, WART -> {}
                    default -> agricultural.put(observation.pos().asLong(), observation);
                }
            }
        }

        /** @return what it cost on top: soil that has to be looked up anew is dear */
        private int soilRoundWater(ServerLevel level, VillageManager village, int index) {
            List<Observation> sources = waterNotes.get(index);
            int asked = soilMemory.collect(waterChunks.get(index), sources,
                    source -> FarmSoilMemory.key(source.pos().getX(), source.pos().getY(), source.pos().getZ()),
                    source -> plausibleFarmSoil(level, village, source.pos()),
                    soil -> {
                        BlockPos feet = soil.above();
                        agricultural.putIfAbsent(feet.asLong(),
                                new Observation(feet, ObservationType.PLAUSIBLE_SOIL, startedAt));
                    });
            stats.soilMemoMisses += asked;
            stats.soilMemoHits += sources.size() - asked;
            return asked * 2;
        }

        private void findWater() {
            // Of a lake with 20,000 blocks only the chunks a field reaches into matter.
            Set<Long> chunksInReach = new HashSet<>();
            long[] last = new long[4]; // spots come chunk after chunk: nearly always it is the one of the spot before
            Arrays.fill(last, Long.MIN_VALUE);
            for (Observation observation : agricultural.values()) {
                for (int corner = 0; corner < 4; corner++) {
                    long chunk = FarmNotesByChunk.chunkKey(observation.pos().getX() + (corner < 2 ? -4 : 4),
                            observation.pos().getZ() + (corner % 2 == 0 ? -4 : 4));
                    if (chunk == last[corner]) continue;
                    chunksInReach.add(chunk);
                    last[corner] = chunk;
                }
            }
            for (int i = 0; i < waterChunks.size(); i++) {
                if (chunksInReach.contains(waterChunks.get(i))) for (Observation source : waterNotes.get(i)) water.add(source.pos());
            }
        }

        /** Asked once for all: every field by itself, about every water block and fruit, walked whole fields over and over. */
        private void shareOutWaterAndFruit() {
            List<FarmerPlanning.Point> waterPoints = new ArrayList<>(water.size()), fruitPoints = new ArrayList<>(fruits.size());
            for (BlockPos source : water) waterPoints.add(FarmSiteSurvey.point(source));
            for (BlockPos fruit : fruits) fruitPoints.add(FarmSiteSurvey.point(fruit));
            waterByField = FarmerPlanning.waterComponentIndices(groups.groups(), waterPoints);
            fruitsByField = FarmerPlanning.fruitComponentIndices(groups.groups(), fruitPoints);
        }

        private void layOut(int index) {
            Set<BlockPos> ground = new LinkedHashSet<>();
            int farmland = 0;
            boolean planted = false;
            for (FarmerPlanning.Point point : groups.groups().get(index)) {
                BlockPos pos = new BlockPos(point.x(), point.y(), point.z());
                ground.add(pos);
                ObservationType type = agricultural.get(pos.asLong()).type();
                if (type == ObservationType.FARMLAND) farmland++;
                else if (type == ObservationType.CROP || type == ObservationType.STEM) planted = true;
            }
            grounds.add(ground);
            cropFields.add(FarmerPlanning.isRecognizableCropField(planted, farmland));
        }

        private void draw(VillageManager village, int index) {
            Set<BlockPos> ground = grounds.get(index);
            FarmSite prior = bestOverlappingSite(ground);
            BlockPos anchor = ground.stream().min(FarmSiteSurvey.POSITION_ORDER).orElseThrow();
            UUID id = FarmerPlanning.chooseFarmId(prior == null ? null : prior.id,
                    village.getVillageId(), anchor.asLong(), drawn.keySet(), farms.keySet());
            Set<BlockPos> itsWater = new LinkedHashSet<>();
            for (int source : waterByField.get(index)) itsWater.add(water.get(source));
            List<BlockPos> itsFruits = new ArrayList<>();
            for (int fruit : fruitsByField.get(index)) itsFruits.add(fruits.get(fruit));
            drawn.put(id, new Drawn(prior, id, cropFields.get(index), ground, itsWater, itsFruits));
        }

        private void takeOver(ServerLevel level, long now) {
            // First the new ones: half of a field cut in two remembers the field as it was.
            Map<UUID, FarmSite> fields = new LinkedHashMap<>();
            for (Drawn field : drawn.values()) {
                boolean same = field.prior != null && field.prior.id.equals(field.id);
                FarmSite site = same ? field.prior : new FarmSite(field.id, cropNotes, plantNotes);
                if (!same && field.prior != null) site.remember(field.prior);
                fields.put(field.id, site);
            }
            for (Drawn field : drawn.values()) {
                FarmSite site = fields.get(field.id);
                if (site == field.prior && !restoredSites.containsKey(field.id)
                        && site.isStill(field.ground, field.water, field.fruits, field.cropField)) {
                    // Something nobody reported may have changed in there all the same.
                    if (reachesInto(site, changed)) toRead.again(field.id);
                } else {
                    site.unknown |= field.prior == null || field.cropField && !field.prior.cropField;
                    site.redrawn = true;
                    toRead.first(field.id);
                }
            }
            for (Drawn field : drawn.values()) {
                fields.get(field.id).drawnAgain(field.ground, field.water, field.fruits, field.cropField, now);
            }

            // Preserve active ownership only when the rebuilt farm still contains the target.
            for (Map.Entry<UUID, Job> entry : new ArrayList<>(assignments.entrySet())) {
                // Perennial, compost and bone meal fetch work belongs to no field;
                // its own validation re-checks it against the world.
                UUID id = entry.getValue().farmId();
                FarmSite site = fields.get(id);
                if (site == null && !farms.containsKey(id)) continue;
                // One with other ground, or never read since the game started, is asked once it has been read.
                if (site == null || !site.redrawn && !site.unknown && !restoredSites.containsKey(id) && !site.covers(entry.getValue().target())) release(entry.getKey());
                else site.activeJobs.put(entry.getKey(), entry.getValue());
            }
            farms.clear();
            farms.putAll(fields);
            toRead.keepOnly(fields.keySet());
            stats.drawnNotes = observations.size();
            stats.drawnWater = waterNoted;
            stats.drawnFields = fields.size();
            debug("farm discovery now tracks {} site(s) from {} observations", farms.size(), observations.size());
        }
    }

    private static boolean reachesInto(FarmSite site, Set<ChunkKey> chunks) {
        FarmSite.Box box = site.box();
        for (ChunkKey chunk : chunks) {
            if (box.minX() - 6 >> 4 <= chunk.x() && box.maxX() + 6 >> 4 >= chunk.x()
                    && box.minZ() - 6 >> 4 <= chunk.z() && box.maxZ() + 6 >> 4 >= chunk.z()) return true;
        }
        return false;
    }

    /** {@link #observations} by chunk, sorted again first after a load or a border change. */
    private FarmNotesByChunk<Observation> notesByChunk() {
        if (notesByChunk.size() != observations.size()) notesByChunk.sortAgain(observations.values());
        return notesByChunk;
    }

    private void rebuildPerennials(ServerLevel level, VillageManager village, long now,
                                   Collection<Observation> notes) {
        List<BlockPos> pods = new ArrayList<>();
        List<BlockPos> bushes = new ArrayList<>();
        List<BlockPos> vines = new ArrayList<>();
        List<BlockPos> wart = new ArrayList<>();
        for (Observation observation : notes) {
            if (observation.type() == ObservationType.COCOA) pods.add(observation.pos());
            else if (observation.type() == ObservationType.BERRY) bushes.add(observation.pos());
            else if (observation.type() == ObservationType.GLOW_BERRY) vines.add(observation.pos());
            else if (observation.type() == ObservationType.WART) wart.add(observation.pos());
        }
        AABB bounds = village.borderBounds();
        perennials.rebuild(level, village, pods, bushes, vines, wart,
                pos -> bounds == null || inside(bounds, pos), now);
    }

    @Nullable
    private FarmSite bestOverlappingSite(Set<BlockPos> component) {
        FarmSite best = null;
        int bestOverlap = 0;
        FarmSite.Box box = FarmSite.Box.around(component);
        for (FarmSite existing : farms.values()) {
            if (!existing.box().meets(box)) continue;
            int overlap = 0;
            for (BlockPos pos : component) if (existing.anchors.contains(pos)) overlap++;
            if (overlap > bestOverlap) {
                best = existing;
                bestOverlap = overlap;
            }
        }
        return best;
    }

    /**
     * Everything {@link #plausibleFarmSoil} reads from the buildings: which
     * rooms exist, their box (what {@link Building#isNearRoom} tests) and
     * how many functional blocks they have. Per-building values are added,
     * not chained, so the collection's order does not matter.
     */
    private static long buildingsSignature(VillageManager village) {
        // The "Keep clear" areas of the village map are read by the same answers.
        long signature = 17L + village.mapOrders().areas().clearVersion() * 0x632BE59BD9B4E019L;
        for (Building building : village.getBuildings()) {
            UUID frame = building.getItemFrameId();
            AABB box = building.roomBox();
            long one = frame == null ? 0L : frame.hashCode();
            one = 31L * one + building.getNavMeshBlocks().size();
            one = 31L * one + building.getFunctionalBlocks().size();
            one = 31L * one + (long) box.minX;
            one = 31L * one + (long) box.minY;
            one = 31L * one + (long) box.minZ;
            one = 31L * one + (long) box.maxX;
            one = 31L * one + (long) box.maxY;
            one = 31L * one + (long) box.maxZ;
            signature += one * 0x9E3779B97F4A7C15L;
        }
        return signature;
    }

    /**
     * Farmable soil in the water's 9x9 hydration footprint, or {@code null}
     * when part of that footprint is not loaded and the answer must not be
     * remembered. Asked through {@link #soilMemory}. Answers given before any
     * building is looked at are {@link FarmSoilMemory#noLoneSource}.
     */
    @Nullable
    private List<BlockPos> plausibleFarmSoil(
            ServerLevel level, VillageManager village, BlockPos water) {
        if (!level.hasChunkAt(water)) return null;
        if (!level.getFluidState(water).isSource()) return soilMemory.noLoneSource();
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (level.getFluidState(beside.setWithOffset(water, direction)).isSource()) return soilMemory.noLoneSource();
        }
        // Of a hundred buildings none or one stands this near; the rest need not be asked for each of the 80 spots.
        List<Building> buildingsNear = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            BlockPos low = building.shellMin(), high = building.shellMax();
            if (low.getX() <= water.getX() + 4 && high.getX() >= water.getX() - 4
                    && low.getZ() <= water.getZ() + 4 && high.getZ() >= water.getZ() - 4
                    && low.getY() <= water.getY() + 1 && high.getY() >= water.getY() + 1) buildingsNear.add(building);
        }
        List<BlockPos> soil = new ArrayList<>();
        int farmlandAnchors = 0;
        boolean plantedCropAnchor = false;
        // One source hydrates the full vanilla 9x9 footprint. Include that
        // whole footprint so an idle farmer can expand a field outward from
        // its water instead of stopping after the immediately adjacent ring.
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos candidate = water.offset(dx, 0, dz);
                if (!level.hasChunkAt(candidate)) return null;
                BlockState state = level.getBlockState(candidate);
                BlockState above = level.getBlockState(candidate.above());
                boolean clear = above.isAir() || above.getBlock() instanceof CropBlock
                        || CropDefinitionRegistry.byCropBlock(above.getBlock()) != null
                        || FarmSiteSurvey.isClearableCover(above);
                // "Keep clear" on the village map: farmland already there counts, ground that could become it does not.
                // The same for ground a player took out of a field.
                if (!state.is(Blocks.FARMLAND)
                        && (village.keepsClear(candidate) || cropNotes.leftAlone(candidate.above().asLong()))) continue;
                if (clear && (state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
                        || state.is(Blocks.FARMLAND))) {
                    boolean protectedPosition = buildingsNear.stream()
                            .anyMatch(building -> building.isNearRoom(candidate.above())
                                    && !building.getFunctionalBlocks().contains(candidate.above()));
                    if (!protectedPosition) {
                        soil.add(candidate.immutable());
                        if (state.is(Blocks.FARMLAND)) {
                            farmlandAnchors++;
                            plantedCropAnchor |= CropDefinitionRegistry.byCropBlock(above.getBlock()) != null;
                        }
                    }
                }
            }
        }
        // Water plus open dirt is common around rivers, ponds and sugar cane.
        // Expansion is unlocked only by a planted crop or a recognisable
        // tilled patch within the source's vanilla hydration footprint.
        return FarmerPlanning.canExpandHydratedField(
                plantedCropAnchor, farmlandAnchors, soil.size())
                ? soil : List.of();
    }

    /** Grass, ferns or snow on soil to be tilled: cleared first (see {@link FarmSiteSurvey#isClearableCover}). */
    public static boolean isClearableCover(BlockState state) {
        return FarmSiteSurvey.isClearableCover(state);
    }

    /** Uses the exact mapped FarmBlock search volume and NeoForge hydration hook. */
    public static boolean isActuallyHydrated(ServerLevel level, BlockPos farmlandPos) {
        return FarmSiteSurvey.isActuallyHydrated(level, farmlandPos);
    }

    /**
     * Called by a farmer; claims and returns at most one manager-planned job.
     * {@code supplyRoom}: how many more spare items the farmer can carry
     * before its carry limit sends it to deposit. A seed fetch never takes
     * more than its kept reserve plus this room.
     */
    @Nullable
    public Job requestJob(ServerLevel level, VillageManager village, NpcEntity farmer, int supplyRoom) {
        if (level.isClientSide() || farmer.getProfession() != Profession.FARMER) return null;
        FarmerSettings settings = FarmerSettings.of(farmer);
        if (!settings.works()) {
            release(farmer.getNpcId());
            return null;
        }
        long now = level.getGameTime();
        requestNotes.remove(farmer.getNpcId());
        requestSawNoStand = false;
        Job assigned = assignments.get(farmer.getNpcId());
        if (assigned != null) {
            if (!VillagerPause.lapsed(farmer.getNpcId(), assigned.expiresAt(), now) && validateJob(level, assigned)
                    && jobAllowed(assigned, settings, farmer.getInventory())) return assigned;
            release(farmer.getNpcId());
        }

        chooseForBlankFields(level, village, now);
        InventoryManager inventory = farmer.getInventory();
        if (settings.boneMealOnly()) {
            Job job = boneMealJob(level, village, farmer, settings, now, true);
            return job != null ? job : compostJob(level, village, farmer, settings, now, true);
        }
        UUID preferred = preferredFarm.get(farmer.getNpcId());
        UUID main = fieldAt(village.mapOrders().mainField(farmer.getNpcId()));
        Map<UUID, Integer> farmWorkers = farmWorkerCounts(village, farmer.getNpcId(), settings);
        // A planter leaves dirt plots to the village's tillers while they keep up.
        boolean mayTill = tillsNow(level, village, farmer, settings, now);
        noteTillerHandOff(level, village, farmer, settings, now);
        Map<CropDefinition, Boolean> plantableCrops = new HashMap<>();
        // Only says that ground nothing speaks for may be hoed; what is sown there is chosen for the whole field.
        CropDefinition blankCrop = null;
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            boolean canPlant = plantable(definition, settings, inventory);
            plantableCrops.put(definition, canPlant);
            if (canPlant && blankCrop == null && CropDefinitionRegistry.spreads(definition)) blankCrop = definition;
        }
        SowableCrops<CropDefinition> sowable = sowableCrops(level, village, farmer, settings, now);
        Restoration restoration = recentHarvests.get(farmer.getNpcId());
        if (restoration != null && !restorationNeeded(level, settings, restoration, mayTill, now)) {
            recentHarvests.remove(farmer.getNpcId());
            restoration = null;
        }
        if (restoration != null && !inventory.contains(restoration.seed())
                && now >= nextSupplyCheck.getOrDefault(farmer.getNpcId(), 0L)) {
            nextSupplyCheck.put(farmer.getNpcId(), now + SUPPLY_RECHECK_TICKS);
            Job supplies = supplyJob(level, village, farmer, settings, now, restoration.seed(), supplyRoom);
            if (supplies != null) return supplies;
        }
        if (restoration == null) {
            Job boneMeal = boneMealJob(level, village, farmer, settings, now, false);
            if (boneMeal != null) return boneMeal;
        }

        Set<FarmerPerennials.Kind> leftToOthers = leftToSpecialists(village, settings, now);
        Predicate<BlockPos> standFree = standFreeFor(farmer.getNpcId(), now);
        // A tiller tills for what the village's planters can sow, not for its own seeds.
        VillagePlanting forVillage = settings.tillsForVillage() && mayTill
                ? villagePlanting(level, village, now) : null;
        Map<CropDefinition, Boolean> tillCrops = forVillage != null ? forVillage.crops() : plantableCrops;
        CropDefinition tillBlank = forVillage != null ? forVillage.blankCrop() : blankCrop;

        // A blocked stand is cooled down and another candidate is tried. Each
        // pass uses cached survey sets; only the selected tile gets a nav lookup.
        // After STAND_TRIES spots with nowhere to stand, all of that field known to
        // be out of reach rests, so a fenced off corner never costs it the rest. After
        // FIELD_TRIES the field is left out, so a sealed one never costs all the others.
        boolean triedGeneralSupplies = false;
        Map<UUID, Integer> blockedStands = new HashMap<>();
        int blockedPerennials = 0;
        int maxAttempts = FarmerWorkPolicy.FIELD_TRIES * (farms.size() + 1);
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            Candidate best = null;
            int waitingPlots = 0;
            if (forVillage != null) {
                waitingPlots = plotsAwaitingPlanters(level, forVillage, now);
            } else {
                for (FarmSite site : farms.values()) {
                    if (FarmerWorkPolicy.outOfStandTries(blockedStands.getOrDefault(site.id, 0))) continue;
                    waitingPlots += waitingPlots(level, village.getGraph(), site, settings, sowable, now);
                }
            }
            boolean plantAvailable = false;
            boolean retillAvailable = false;
            for (FarmSite site : farms.values()) {
                if (FarmerWorkPolicy.outOfStandTries(blockedStands.getOrDefault(site.id, 0))) continue;
                Candidate harvest = harvestCandidate(level, village.getGraph(), farmer, settings, site, now);
                Candidate plant = plantCandidate(level, village.getGraph(), farmer, site, now, plantableCrops);
                TillCandidates soil = tillCandidates(level, farmer, settings, mayTill, site, now,
                        tillCrops, tillBlank);
                plantAvailable |= plant != null;
                retillAvailable |= soil.retill() != null;
                Candidate siteBest = chooseCandidate(null, harvest, plant,
                        soil.retill(), soil.expand(), waitingPlots);
                best = betterCandidate(best, siteBest, farmer, preferred, main,
                        farmWorkers.getOrDefault(site.id, 0), waitingPlots >= 2);
            }
            Candidate restore = restoration == null ? null
                    : restorationCandidate(level, inventory, restoration, mayTill, now);
            if (!triedGeneralSupplies && restore == null && waitingPlots >= 2
                    && !plantAvailable && !retillAvailable
                    && now >= nextSupplyCheck.getOrDefault(farmer.getNpcId(), 0L)) {
                triedGeneralSupplies = true;
                nextSupplyCheck.put(farmer.getNpcId(), now + SUPPLY_RECHECK_TICKS);
                Job supplies = supplyJob(level, village, farmer, settings, now, null, supplyRoom);
                if (supplies != null) return supplies;
            }
            if (restore != null) best = restore;
            FarmerPerennials.Candidate perennial = restore != null
                    || FarmerWorkPolicy.outOfStandTries(blockedPerennials) ? null
                    : perennials.bestCandidate(farmer.blockPosition(), settings, inventory,
                            target -> available(target, now), mayPlantBerries(farmer), leftToOthers,
                            farmWorkers);
            if (best == null && perennial == null) {
                Job supplies = triedGeneralSupplies ? null
                        : supplyJob(level, village, farmer, settings, now, null, supplyRoom);
                if (supplies == null && waitingPlots == 0 && mayTill && forVillage == null) {
                    supplies = newGroundSupplyJob(level, village, farmer, settings, now, supplyRoom);
                }
                return supplies != null ? supplies
                        : compostJob(level, village, farmer, settings, now, false);
            }
            if (perennial != null && (best == null || perennialScore(perennial, farmer, farmWorkers)
                    > best.score)) {
                BlockPos target = perennial.target();
                BlockPos stand = FarmerPerennials.standFor(level, village.getGraph(),
                        perennial.patch().kind, target, farmer.blockPosition(), standFree);
                if (stand == null) {
                    boolean busy = FarmerPerennials.standFor(level, village.getGraph(),
                            perennial.patch().kind, target, farmer.blockPosition()) != null;
                    skipTarget(perennial.patch().id, target, busy, now);
                    noteSkipped(farmer, perennial.type(), target, busy, "", now);
                    blockedPerennials++;
                    continue;
                }
                for (long spot : outOfReach.reached(perennial.patch().id, target.asLong())) retryAfter.remove(spot);
                Job job = new Job(perennial.patch().id, perennial.type(), target.immutable(), stand,
                        null, perennial.item(), 0, false, now + RESERVATION_TICKS);
                claimLoose(farmer.getNpcId(), job);
                // Its own memory: in preferredFarm a patch replaced the farmer's
                // field, so one berry pick cost it the field it works.
                preferredPatch.put(farmer.getNpcId(), perennial.patch().id);
                lastOnPatch.add(farmer.getNpcId());
                return job;
            }

            boolean ordinaryFieldJob = isOrdinaryFieldJob(best);
            BlockPos stand = interactionPosition(level, village.getGraph(), best.type,
                    best.target, farmer.blockPosition(), ordinaryFieldJob, standFree);
            if (stand == null) {
                boolean busy = interactionPosition(level, village.getGraph(), best.type,
                        best.target, farmer.blockPosition(), ordinaryFieldJob) != null;
                skipTarget(best.site.id, best.target, busy, now);
                noteSkipped(farmer, best.type, best.target, busy,
                        best.site.cropField ? "" : ", notField site", now);
                if (blockedStands.merge(best.site.id, 1, Integer::sum) == FarmerWorkPolicy.STAND_TRIES) {
                    for (long spot : outOfReach.in(best.site.id)) {
                        // One he can stand by again is not left out with the rest: ripe wheat waited behind bare plots for good.
                        if (interactionPosition(level, village.getGraph(), JobType.HARVEST, BlockPos.of(spot),
                                farmer.blockPosition(), true) != null) continue;
                        retryAfter.merge(spot, now + UNREACHABLE_RETRY_TICKS, Math::max);
                    }
                }
                continue;
            }
            for (long spot : outOfReach.reached(best.site.id, best.target.asLong())) retryAfter.remove(spot);
            Job job = new Job(best.site.id, best.type, best.target.immutable(), stand,
                    best.fruitSpace, best.plantingItem, 0, ordinaryFieldJob,
                    now + RESERVATION_TICKS);
            if (best.fruitSpace != null) {
                best.site.fruitSpaces.put(best.target.immutable(), best.fruitSpace.immutable());
                best.site.workChanged();
            }
            claim(farmer.getNpcId(), best.site, job);
            return job;
        }
        // Every try had nowhere to stand. Ending empty here kept composting
        // out of reach for good: each skipped spot is back a minute later, so
        // a farmer with a few it cannot reach never ran out of tries to spend.
        return compostJob(level, village, farmer, settings, now, false);
    }

    /** Diary note for a target given up this request, with how far off it was. */
    private void noteSkipped(NpcEntity farmer, JobType type, BlockPos target, boolean busy, String where, long now) {
        int distance = (int) Math.sqrt(target.distSqr(farmer.blockPosition()));
        note(farmer.getNpcId(), "FARM skipped " + type + " at " + target.toShortString()
                + " (" + distance + " blocks away" + where + "): "
                + (busy ? "every spot by it taken, retry in 2 s" : "no spot to stand by it, retry in "
                + (retryAfter.getOrDefault(target.asLong(), 0L) - now) / 20 + " s"));
    }

    private void note(UUID farmerId, String line) {
        requestNotes.computeIfAbsent(farmerId, ignored -> new ArrayList<>(4)).add(line);
    }

    /** The diary lines the last {@link #requestJob} or {@link #compostAfterFetch} left for this farmer, once. */
    public List<String> takeNotes(UUID farmerId) {
        List<String> notes = requestNotes.remove(farmerId);
        return notes == null ? List.of() : notes;
    }

    /** A plant whose every working spot is taken waits this long, not the unreachable minute. */
    private static final int STAND_BUSY_RETRY_TICKS = 40;

    /**
     * Spots no other farmer's job stands on. Two farmers picking the bushes
     * on both sides of one walkway chose the same cell and stood in each
     * other, as if both were working one bush.
     */
    private Predicate<BlockPos> standFreeFor(UUID farmerId, long now) {
        Set<BlockPos> taken = new HashSet<>();
        for (Map.Entry<UUID, Job> entry : assignments.entrySet()) {
            Job other = entry.getValue();
            if (entry.getKey().equals(farmerId) || other.interactionPos() == null
                    || other.type().isFetch() || VillagerPause.lapsed(entry.getKey(), other.expiresAt(), now)) continue;
            taken.add(other.interactionPos());
        }
        return taken.isEmpty() ? pos -> true : pos -> !taken.contains(pos);
    }

    /**
     * No stand for {@code target} this time. {@code busy}: only because other
     * farmers stand at every spot, so it is tried again in a moment; else it
     * cannot be reached at all and waits a minute, longer each time.
     */
    private void skipTarget(UUID field, BlockPos target, boolean busy, long now) {
        if (busy) {
            retryAfter.put(target.asLong(), now + STAND_BUSY_RETRY_TICKS);
            return;
        }
        requestSawNoStand = true;
        recordFailure(target, now);
        retryAfter.put(target.asLong(), now + outOfReach.missed(field, target.asLong(), UNREACHABLE_RETRY_TICKS));
    }

    /**
     * Per crop kind, the farmers working only perennial crops (berries,
     * cocoa, glow berries) that can pick it now: switched on and carrying the
     * tool. Read once per tick for every farmer that asks.
     */
    private final Map<FarmerPerennials.Kind, Integer> specialistsOnDuty =
            new java.util.EnumMap<>(FarmerPerennials.Kind.class);
    private long specialistsCountedAt = Long.MIN_VALUE;

    /**
     * Crops this farmer leaves to the farmers set to only such crops. A
     * farmer that also grows field crops lets them pick first, and helps only
     * once more than {@link #SPECIALIST_SHARE} per such farmer are ready:
     * every farmer on a shared field preferred a ripe bush to its own crops,
     * so the berry farmers were left with nothing.
     */
    private Set<FarmerPerennials.Kind> leftToSpecialists(VillageManager village, FarmerSettings settings,
                                                         long now) {
        if (!tendsFieldCrops(settings)) return Set.of();
        if (specialistsCountedAt != now) {
            specialistsCountedAt = now;
            specialistsOnDuty.clear();
            for (var model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || !npc.isAlive() || npc.isRemoved()
                        || npc.getProfession() != Profession.FARMER) continue;
                FarmerSettings other = FarmerSettings.of(npc);
                // One that does not harvest (also: no field work at all) covers no crop.
                if (!other.works() || other.turnOffHarvesting() || tendsFieldCrops(other)) continue;
                for (FarmerPerennials.Kind kind : FarmerPerennials.Kind.values()) {
                    CropDefinition definition = FarmerPerennials.definitionFor(kind);
                    if (definition != null && cropAllowed(other, definition)
                            && hasHarvestTool(npc.getInventory(), other, definition.harvestTool())) {
                        specialistsOnDuty.merge(kind, 1, Integer::sum);
                    }
                }
            }
        }
        if (specialistsOnDuty.isEmpty()) return Set.of();
        Set<FarmerPerennials.Kind> left = java.util.EnumSet.noneOf(FarmerPerennials.Kind.class);
        specialistsOnDuty.forEach((kind, count) -> {
            if (perennials.readyCount(kind) <= SPECIALIST_SHARE * count) left.add(kind);
        });
        return left;
    }

    /** Ready plants per specialist before the other farmers help pick. */
    private static final int SPECIALIST_SHARE = 4;

    /**
     * What the village's planting farmers could sow now, for a farmer that
     * tills for them ({@link FarmerSettings#tillsForVillage}): farmland crops a
     * working farmer with Planting on has on Replant, with the seed in its pack
     * or in storage. {@code blankCrop} is picked the way requestJob picks one.
     */
    private record VillagePlanting(Map<CropDefinition, Boolean> crops, @Nullable CropDefinition blankCrop,
                                   int planters) {
        boolean any() {
            return crops.containsValue(true);
        }

        /** {@code crop}: the plot's own, or null for one on which any may go. */
        boolean canSow(@Nullable CropDefinition crop) {
            return crop == null ? blankCrop != null : crops.getOrDefault(crop, false);
        }
    }

    @Nullable private VillagePlanting villagePlanting;
    private long villagePlantingAt = Long.MIN_VALUE;

    /** Read once per tick for every tiller that asks. */
    private VillagePlanting villagePlanting(ServerLevel level, VillageManager village, long now) {
        if (villagePlanting != null && villagePlantingAt == now) return villagePlanting;
        Map<CropDefinition, Boolean> crops = new HashMap<>();
        int planters = 0;
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved()
                    || npc.getProfession() != Profession.FARMER) continue;
            FarmerSettings other = FarmerSettings.of(npc);
            if (!other.works() || other.turnOffPlanting()) continue;
            planters++;
            for (CropDefinition definition : CropDefinitionRegistry.all()) {
                if (!(definition.planting() instanceof CropPlantingStrategy.Farmland)
                        || crops.getOrDefault(definition, false)) continue;
                if (plantAllowed(other, definition) && hasPlantingSupply(level, village, npc, definition, now)) {
                    crops.put(definition, true);
                }
            }
        }
        CropDefinition blankCrop = null;
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (blankCrop == null && crops.getOrDefault(definition, false)
                    && CropDefinitionRegistry.spreads(definition)) blankCrop = definition;
        }
        villagePlanting = new VillagePlanting(crops, blankCrop, planters);
        villagePlantingAt = now;
        return villagePlanting;
    }

    /**
     * Empty farmland the village's planters could sow now, counting up to 2,
     * the same tiles {@link #waitingPlots} counts for a planter. A tiller
     * breaks no new soil while any waits, so it never runs ahead of them.
     */
    private int plotsAwaitingPlanters(ServerLevel level, VillagePlanting planting, long now) {
        int count = 0;
        for (FarmSite site : farms.values()) {
            count += work(level, site, now).count(PlotWork.Kind.SOW, planting::canSow, tile -> !resting(tile, now), 2 - count);
            if (count >= 2) break;
        }
        return count;
    }

    /**
     * Soil this tiller could work now, by the same rules requestJob hands it
     * out: a plot to re-till, or new soil while no empty farmland waits.
     */
    private boolean villageTillingWaiting(ServerLevel level, VillageManager village, NpcEntity farmer,
                                          FarmerSettings settings, long now) {
        VillagePlanting planting = villagePlanting(level, village, now);
        if (!planting.any()) return false;
        int waiting = plotsAwaitingPlanters(level, planting, now);
        boolean mayTill = canTill(settings, farmer.getInventory());
        for (FarmSite site : farms.values()) {
            TillCandidates soil = tillCandidates(level, farmer, settings, mayTill, site, now,
                    planting.crops(), planting.blankCrop());
            if (soil.retill() != null || waiting == 0 && soil.expand() != null) return true;
        }
        return false;
    }

    /**
     * Dirt plots each tiller on duty keeps to itself before the other farmers
     * help till again: the berry pickers' {@link #SPECIALIST_SHARE} rule. One
     * beginner tiller keeps up with about four beginner harvesters, so this
     * is rarely reached. {@code /villager tillshare} changes it until restart;
     * 0 is the old way (every farmer tills its own plots).
     */
    public static final int DEFAULT_TILL_SHARE = 4;
    private static int tillShare = DEFAULT_TILL_SHARE;

    public static int tillShare() {
        return tillShare;
    }

    public static void setTillShare(int plots) {
        tillShare = Math.max(0, plots);
    }

    /** Tillers on duty (switched on, carrying a hoe) and the dirt plots waiting for them. */
    private record TillerDuty(int tillers, int toTill) {
        boolean keepsUp() {
            return tillShare > 0 && tillers > 0 && toTill <= tillShare * tillers;
        }
    }

    @Nullable private TillerDuty tillerDuty;
    private long tillerDutyAt = Long.MIN_VALUE;
    /** Planters tilling again because the tillers fell behind; only for the diary lines. */
    private final Set<UUID> helpingTillers = new HashSet<>();

    /** Read once per tick for every farmer that asks. */
    private TillerDuty tillerDuty(ServerLevel level, VillageManager village, long now) {
        if (tillerDuty != null && tillerDutyAt == now) return tillerDuty;
        int tillers = 0;
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved()
                    || npc.getProfession() != Profession.FARMER) continue;
            FarmerSettings other = FarmerSettings.of(npc);
            if (other.works() && other.tillsForVillage() && canTill(other, npc.getInventory())) tillers++;
        }
        int toTill = tillers == 0 ? 0
                : plotsToTill(level, villagePlanting(level, village, now), tillShare * tillers + 1, now);
        tillerDuty = new TillerDuty(tillers, toTill);
        tillerDutyAt = now;
        return tillerDuty;
    }

    /**
     * Plots gone back to dirt that a tiller could work now (the RETILL soil of
     * {@link #tillCandidates}, for what the planters can sow), counting up to {@code limit}.
     */
    private int plotsToTill(ServerLevel level, VillagePlanting planting, int limit, long now) {
        int count = 0;
        for (FarmSite site : farms.values()) {
            count += work(level, site, now).count(PlotWork.Kind.HOE_AGAIN, planting::canSow,
                    tile -> available(tile, now), limit - count);
            if (count >= limit) break;
        }
        return count;
    }

    /**
     * Whether this farmer may till now: {@link #canTill}, less what a planter
     * leaves to the village's tillers while they keep up.
     */
    private boolean tillsNow(ServerLevel level, VillageManager village, NpcEntity farmer,
                             FarmerSettings settings, long now) {
        if (!canTill(settings, farmer.getInventory())) return false;
        return settings.tillsForVillage() || !tillerDuty(level, village, now).keepsUp();
    }

    /** A diary line when a planter starts helping the tillers, or leaves the tilling to them again. */
    private void noteTillerHandOff(ServerLevel level, VillageManager village, NpcEntity farmer,
                                   FarmerSettings settings, long now) {
        UUID id = farmer.getNpcId();
        TillerDuty duty = tillerDuty(level, village, now);
        if (tillShare == 0 || settings.tillsForVillage() || duty.tillers() == 0
                || !canTill(settings, farmer.getInventory())) {
            helpingTillers.remove(id);
            return;
        }
        int share = tillShare * duty.tillers();
        if (!duty.keepsUp() && helpingTillers.add(id)) {
            note(id, "FARM helping the tiller: " + duty.toTill() + " plots wait to be tilled, more than the "
                    + duty.tillers() + " tiller(s) keep (" + share + ")");
        } else if (duty.keepsUp() && helpingTillers.remove(id)) {
            note(id, "FARM leaving the tilling to the tiller again: " + duty.toTill() + " plots wait");
        }
    }

    /** Diary text: how many planters, what they can sow, and the empty farmland waiting for them. */
    private String describeVillagePlanting(ServerLevel level, VillageManager village, long now) {
        VillagePlanting planting = villagePlanting(level, village, now);
        StringBuilder crops = new StringBuilder();
        planting.crops().forEach((definition, sowable) -> {
            if (!sowable) return;
            if (!crops.isEmpty()) crops.append(',');
            crops.append(definition.representativePlantingItem()
                    .map(item -> BuiltInRegistries.ITEM.getKey(item).getPath()).orElse("?"));
        });
        TillerDuty duty = tillerDuty(level, village, now);
        return planting.planters() + " planters [" + crops + "] waiting=" + plotsAwaitingPlanters(level, planting, now)
                + " toTill=" + duty.toTill() + " tillers=" + duty.tillers() + " share=" + tillShare;
    }

    /** Whether the farmer grows anything outside the perennial patches: farmland crops or cane. */
    private static boolean tendsFieldCrops(FarmerSettings settings) {
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (!definition.planting().perennial() && cropAllowed(settings, definition)) return true;
        }
        return false;
    }

    /**
     * Whether this farmer has any use for a hoe: a farmland crop it does not
     * leave alone (the hoe tills and paces its work, and a tiller tills for
     * those crops). Berries, cocoa, glow berries and cane need none, so a
     * farmer set to only those neither fetches a hoe nor waits for one.
     */
    public static boolean needsHoe(FarmerSettings settings) {
        if (settings.boneMealOnly()) return false;
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (definition.planting() instanceof CropPlantingStrategy.Farmland
                    && cropAllowed(settings, definition)) return true;
        }
        return false;
    }

    /**
     * Whether this farmer may till now: Tilling on and a usable hoe. Every
     * "is there tilling for it" answer asks this, so a farmer with Tilling off
     * counts bare soil the same as one without a hoe.
     */
    public static boolean canTill(FarmerSettings settings, InventoryManager inventory) {
        return settings.tilling() && FarmerHoeUtils.findUsableHoeSlot(inventory, settings) >= 0;
    }

    /** Whether some berry patch has a free spot for a new bush: berries are kept as seeds only then. */
    public boolean berrySpotsOpen() {
        return perennials.berrySpotsOpen();
    }

    /** Bare tiles in the village's soul sand patches: farmers keep wart back for these, and so does the cleric. */
    public int wartSpotsOpen() {
        return perennials.wartSpotsOpen();
    }

    /**
     * Scored like a field job, crowding included: with no penalty here every
     * farmer sharing a field went to the bushes together.
     */
    private double perennialScore(FarmerPerennials.Candidate candidate, NpcEntity farmer,
                                  Map<UUID, Integer> workers) {
        UUID preferred = preferredPatch.get(farmer.getNpcId());
        return FarmerWorkPolicy.fieldScore(candidate.priority(),
                Math.sqrt(candidate.target().distSqr(farmer.blockPosition())),
                candidate.patch().id.equals(preferred),
                workers.getOrDefault(candidate.patch().id, 0), false, false);
    }

    /**
     * Claims a job that belongs to no field site: perennial, compost and
     * bone meal work. A fetch reserves no cell (the storage door is shared),
     * only the composter it is for.
     */
    private void claimLoose(UUID farmerId, Job job) {
        if (!job.type().isFetch()) {
            reservations.put(job.target().asLong(), new Reservation(farmerId, job.expiresAt()));
        }
        if (job.fruitSpace() != null) {
            reservations.put(job.fruitSpace().asLong(), new Reservation(farmerId, job.expiresAt()));
        }
        assignments.put(farmerId, job);
    }

    // -------------------------------------------------------------------------
    // Bone meal
    // -------------------------------------------------------------------------

    private double foodUrgency(ServerLevel level, VillageManager village, long now) {
        if (foodUrgencyAt == Long.MIN_VALUE || now - foodUrgencyAt >= FOOD_URGENCY_REFRESH_TICKS) {
            foodUrgency = FarmerBoneMeal.foodUrgency(level, village);
            foodUrgencyAt = now;
        }
        return foodUrgency;
    }

    /**
     * Bone meal work, if this farmer's timer allows it: one use on the best
     * target, or first a trip for bone meal (or bones to make it).
     * {@code only}: a farmer with no field work, which has no timer.
     */
    @Nullable
    private Job boneMealJob(ServerLevel level, VillageManager village, NpcEntity farmer,
                            FarmerSettings settings, long now, boolean only) {
        if (!settings.useBoneMeal()) return null;
        UUID farmerId = farmer.getNpcId();
        BoneMealGate gate = null;
        if (!only) {
            gate = boneMealGates.computeIfAbsent(farmerId, ignored -> new BoneMealGate());
            if (gate.uses <= 0) {
                double urgency = foodUrgency(level, village, now);
                if (gate.nextBurstAt == Long.MIN_VALUE) {
                    // A farmer just loaded or hired waits a while first.
                    gate.nextBurstAt = now + FarmerBoneMeal.ticksUntilNextBurst(urgency, level.random);
                    return null;
                }
                if (now < gate.nextBurstAt) return null;
                gate.uses = FarmerBoneMeal.burstUses(urgency);
                gate.nextBurstAt = now + FarmerBoneMeal.ticksUntilNextBurst(urgency, level.random);
            }
        }
        BoneMealTarget target = boneMealTarget(level, village, farmer, settings, now);
        if (target == null) {
            if (gate != null) gate.uses = 0;
            return null;
        }
        InventoryManager inventory = farmer.getInventory();
        if (FarmerBoneMeal.carried(inventory) <= 0) FarmerBoneMeal.craftFromBones(farmer, village);
        if (FarmerBoneMeal.carried(inventory) <= 0) {
            Job fetch = boneMealFetch(level, village, farmer, now);
            // Nothing to use anywhere: let this burst go rather than ask every job.
            if (fetch == null && gate != null) gate.uses = 0;
            return fetch;
        }
        Predicate<BlockPos> standFree = standFreeFor(farmerId, now);
        BlockPos stand = target.kind() == null
                ? interactionPosition(level, village.getGraph(), JobType.BONEMEAL, target.pos(),
                        farmer.blockPosition(), target.onFarmland(), standFree)
                : FarmerPerennials.standFor(level, village.getGraph(), target.kind(),
                        target.pos(), farmer.blockPosition(), standFree);
        if (stand == null) {
            boolean busy = (target.kind() == null
                    ? interactionPosition(level, village.getGraph(), JobType.BONEMEAL, target.pos(),
                            farmer.blockPosition(), target.onFarmland())
                    : FarmerPerennials.standFor(level, village.getGraph(), target.kind(),
                            target.pos(), farmer.blockPosition())) != null;
            skipTarget(target.farmId(), target.pos(), busy, now);
            return null;
        }
        Job job = new Job(target.farmId(), JobType.BONEMEAL, target.pos().immutable(), stand, null,
                net.minecraft.world.item.Items.BONE_MEAL, 0, target.onFarmland(), now + RESERVATION_TICKS);
        claimLoose(farmerId, job);
        if (gate != null) gate.uses--;
        return job;
    }

    /**
     * Whether this farmer's bone meal timer is up and there is something to
     * do with it: a growing crop and bone meal (or bones) carried or in
     * storage. Counts as work, so a farmer whose crops are all still growing
     * comes back from its break to bone meal them instead of idling until
     * something ripens. Same timer as {@link #boneMealJob}: once per burst.
     */
    private boolean boneMealWorkDue(ServerLevel level, VillageManager village, NpcEntity farmer,
                                    FarmerSettings settings, long now) {
        if (!settings.useBoneMeal()) return false;
        // requestJob skips bone meal while a harvested plot waits to be
        // replanted; counting it then would start sessions that do nothing.
        Restoration restoration = recentHarvests.get(farmer.getNpcId());
        if (restoration != null && restorationNeeded(level, settings, restoration,
                tillsNow(level, village, farmer, settings, now), now)) return false;
        BoneMealGate gate = boneMealGates.computeIfAbsent(farmer.getNpcId(), ignored -> new BoneMealGate());
        if (gate.uses <= 0) {
            if (gate.nextBurstAt == Long.MIN_VALUE) {
                // First look at a farmer just loaded or hired: it waits a while, as in boneMealJob.
                gate.nextBurstAt = now + FarmerBoneMeal.ticksUntilNextBurst(
                        foodUrgency(level, village, now), level.random);
                return false;
            }
            if (now < gate.nextBurstAt) return false;
        }
        if (gate.workCheckedAt != Long.MIN_VALUE && now - gate.workCheckedAt >= 0
                && now - gate.workCheckedAt < BONE_MEAL_WORK_RECHECK_TICKS) return gate.workFound;
        InventoryManager inventory = farmer.getInventory();
        boolean supplied = FarmerBoneMeal.carried(inventory) > 0
                || countItem(inventory, net.minecraft.world.item.Items.BONE) > 0
                || canFetch(level, village, farmer, net.minecraft.world.item.Items.BONE_MEAL, now)
                || canFetch(level, village, farmer, net.minecraft.world.item.Items.BONE, now);
        boolean found = supplied && boneMealTarget(level, village, farmer, settings, now) != null;
        if (!found) {
            // Nothing to do this burst: let it go, as boneMealJob would, so
            // the crops are not searched again on every poll.
            if (gate.uses <= 0) {
                gate.nextBurstAt = now + FarmerBoneMeal.ticksUntilNextBurst(
                        foodUrgency(level, village, now), level.random);
            }
            gate.uses = 0;
        }
        gate.workCheckedAt = now;
        gate.workFound = found;
        return found;
    }

    private record BoneMealTarget(UUID farmId, BlockPos pos, @Nullable FarmerPerennials.Kind kind,
                                  boolean onFarmland) {}

    /**
     * The growing crop with the most stages left, nearest first among equals.
     * Crops set to "Leave" and crops a druid is working are skipped.
     */
    @Nullable
    private BoneMealTarget boneMealTarget(ServerLevel level, VillageManager village, NpcEntity farmer,
                                          FarmerSettings settings, long now) {
        BoneMealTarget best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        BlockPos from = farmer.blockPosition();
        for (FarmSite site : farms.values()) {
            for (BlockPos tile : site.planted) {
                if (site.mature.contains(tile)) continue;
                double score = boneMealScore(level, village, farmer, settings, tile, from, now);
                if (score > bestScore) {
                    best = new BoneMealTarget(site.id, tile, null,
                            level.getBlockState(tile.below()).is(Blocks.FARMLAND));
                    bestScore = score;
                }
            }
        }
        for (Map.Entry<BlockPos, FarmerPerennials.Kind> entry : perennials.growing(settings).entrySet()) {
            double score = boneMealScore(level, village, farmer, settings, entry.getKey(), from, now);
            if (score > bestScore) {
                best = new BoneMealTarget(village.getVillageId(), entry.getKey(), entry.getValue(), false);
                bestScore = score;
            }
        }
        return best;
    }

    private double boneMealScore(ServerLevel level, VillageManager village, NpcEntity farmer,
                                 FarmerSettings settings, BlockPos tile, BlockPos from, long now) {
        if (!level.hasChunkAt(tile) || !available(tile, now)
                || village.getClaims().isClaimedByOther(tile, farmer.getNpcId())) {
            return Double.NEGATIVE_INFINITY;
        }
        BlockState state = level.getBlockState(tile);
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(state.getBlock());
        if (definition == null || !cropAllowed(settings, definition)
                || !FarmerBoneMeal.isTarget(level, tile, state)) return Double.NEGATIVE_INFINITY;
        return FarmerBoneMeal.stagesLeft(state) * 16.0 - Math.sqrt(tile.distSqr(from));
    }

    /** Bone meal from storage, or else bones to make it from. */
    @Nullable
    private Job boneMealFetch(ServerLevel level, VillageManager village, NpcEntity farmer, long now) {
        int wanted = FarmerBoneMeal.CARRY_TARGET - FarmerBoneMeal.carried(farmer.getInventory());
        if (wanted <= 0) return null;
        Item item = net.minecraft.world.item.Items.BONE_MEAL;
        SupplySource source = supplySource(level, village, farmer, item, now);
        int amount = wanted;
        if (source == null) {
            item = net.minecraft.world.item.Items.BONE;
            source = supplySource(level, village, farmer, item, now);
            amount = FarmerBoneMeal.bonesFor(wanted);
        }
        if (source == null) return null;
        amount = Math.min(amount, source.available());
        if (amount <= 0) return null;
        return fetchJob(farmer, village, JobType.FETCH_BONE_MEAL, source, item, amount, null, now);
    }

    private Job fetchJob(NpcEntity farmer, VillageManager village, JobType type, SupplySource source,
                         Item item, int amount, @Nullable BlockPos forBlock, long now) {
        supplyClaims.merge(item, amount, Integer::sum);
        Job job = new Job(village.getVillageId(), type, source.storage().getDoorPos(), null, forBlock,
                item, amount, false, now + RESERVATION_TICKS);
        claimLoose(farmer.getNpcId(), job);
        return job;
    }

    // -------------------------------------------------------------------------
    // Compost
    // -------------------------------------------------------------------------

    /** Composters by the fields and berry/cocoa patches, plus any inside a storage room. */
    private Set<BlockPos> composters(ServerLevel level, VillageManager village, long now) {
        if (compostersAt != Long.MIN_VALUE && now - compostersAt < COMPOSTER_REFRESH_TICKS) return composters;
        compostersAt = now;
        List<Collection<BlockPos>> areas = new ArrayList<>();
        for (FarmSite site : farms.values()) areas.add(site.anchors);
        for (FarmerPerennials.Patch patch : perennials.patches()) {
            areas.add(patch.region.isEmpty() ? patch.plants : patch.region);
        }
        Set<BlockPos> found = new LinkedHashSet<>(FarmerCompost.findNear(level, areas));
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (BlockPos composter : storage.getComposterPositions()) {
                if (level.hasChunkAt(composter) && level.getBlockState(composter).is(Blocks.COMPOSTER)) {
                    found.add(composter.immutable());
                }
            }
        }
        composters = found;
        return composters;
    }

    /**
     * Composting, checked at most every half minute per farmer: empty a
     * ready composter, or fetch surplus scraps for one that has room.
     */
    @Nullable
    private Job compostJob(ServerLevel level, VillageManager village, NpcEntity farmer,
                           FarmerSettings settings, long now, boolean only) {
        if (!settings.compost()) return null;
        UUID farmerId = farmer.getNpcId();
        if (now < nextCompostCheck.getOrDefault(farmerId, Long.MIN_VALUE)) return null;
        nextCompostCheck.put(farmerId, now + (only ? COMPOST_CHECK_TICKS / 3 : COMPOST_CHECK_TICKS));
        Set<BlockPos> known = composters(level, village, now);
        if (known.isEmpty()) {
            note(farmerId, "COMPOST none: no composter within 8 blocks of a field or patch, or inside a storage room");
            return null;
        }
        List<BlockPos> nearest = FarmerCompost.nearestFirst(known, farmer.blockPosition());
        // A ready composter is emptied first: that bone meal is already made.
        for (BlockPos composter : nearest) {
            if (!available(composter, now) || !level.hasChunkAt(composter)
                    || FarmerCompost.fill(level.getBlockState(composter)) != ComposterBlock.READY
                    || FarmerCompost.hopperBelow(level, composter)) continue;
            Job job = compostAt(level, village, farmer, composter, null, 0, now);
            if (job != null) return job;
        }
        for (BlockPos composter : nearest) {
            if (!available(composter, now) || !level.hasChunkAt(composter)) continue;
            int fill = FarmerCompost.fill(level.getBlockState(composter));
            if (fill < 0 || fill >= ComposterBlock.MAX_LEVEL) continue;
            FarmerCompost.Choice choice = FarmerCompost.pickSurplus(level, village, supplyClaims);
            if (choice == null) {
                note(farmerId, "COMPOST none: nothing spare in storage (keeps 64 of each seed, 16 of anything else)");
                return null;
            }
            SupplySource source = supplySource(level, village, farmer, choice.item(), now);
            int amount = source == null ? 0 : Math.min(Math.min(choice.surplus(), source.available()),
                    FarmerCompost.itemsToFill(fill, choice.item()));
            if (amount <= 0) {
                note(farmerId, "COMPOST none: " + choice.surplus() + " spare "
                        + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(choice.item())
                        + " but none to fetch right now (storage door on retry, or all claimed)");
                return null;
            }
            return fetchJob(farmer, village, JobType.FETCH_COMPOST, source, choice.item(), amount,
                    composter.immutable(), now);
        }
        note(farmerId, "COMPOST none: all " + known.size() + " composters full, taken or unreachable");
        return null;
    }

    @Nullable
    private Job compostAt(ServerLevel level, VillageManager village, NpcEntity farmer, BlockPos composter,
                          @Nullable Item item, int amount, long now) {
        BlockPos stand = interactionPosition(level, village.getGraph(), JobType.COMPOST, composter,
                farmer.blockPosition(), false);
        if (stand == null) {
            recordFailure(composter, now);
            retryAfter.put(composter.asLong(), now + UNREACHABLE_RETRY_TICKS);
            note(farmer.getNpcId(), "COMPOST no spot to stand by the composter at "
                    + composter.toShortString() + ", retry in 60 s");
            return null;
        }
        // The claim covers the walk and every item dropped in, plus the waits
        // for a full composter to turn ready; with only the walk's 30 s a
        // long job lost its claim halfway and a second farmer could join it.
        long workTicks = (long) Math.max(0, amount) * FarmerCompost.TICKS_PER_ITEM
                + 4L * FarmerCompost.READY_WAIT_TICKS;
        Job job = new Job(village.getVillageId(), JobType.COMPOST, composter.immutable(), stand, null,
                item, amount, false, now + RESERVATION_TICKS + workTicks);
        claimLoose(farmer.getNpcId(), job);
        return job;
    }

    /**
     * Straight after a compost fetch: the composting job for what was
     * fetched, before a deposit pass can carry it back to the chest.
     */
    @Nullable
    public Job compostAfterFetch(ServerLevel level, VillageManager village, NpcEntity farmer, Job fetch) {
        BlockPos composter = fetch.fruitSpace();
        Item item = fetch.plantingItem();
        if (composter == null || item == null || !level.hasChunkAt(composter)
                || !available(composter, level.getGameTime())) return null;
        int carried = countItem(farmer.getInventory(), item);
        if (carried <= 0 || FarmerCompost.fill(level.getBlockState(composter)) < 0) return null;
        return compostAt(level, village, farmer, composter, item,
                Math.min(carried, fetch.supplyAmount()), level.getGameTime());
    }

    /** The tool the crop planted by {@code plantingItem} is harvested with, from its crop data. */
    public static HarvestTool harvestToolFor(@Nullable Item plantingItem) {
        CropDefinition definition = plantingItem == null ? null : CropDefinitionRegistry.byPlantingItem(plantingItem);
        return definition == null ? HarvestTool.NONE : definition.harvestTool();
    }

    /** Whether the farmer carries a usable {@code tool} it is allowed to use. */
    public static boolean hasHarvestTool(InventoryManager inventory, FarmerSettings settings, HarvestTool tool) {
        return switch (tool) {
            case NONE -> true;
            case SHEARS -> settings.allowShears() && FarmerShearsUtils.findUsableShearsSlot(inventory) >= 0;
            case AXE -> FarmerAxeUtils.findUsableAxeSlot(inventory, settings) >= 0;
        };
    }

    /**
     * Whether this farmer has crops to harvest that need {@code tool}: what
     * sends it for shears or an axe, and what the blacksmith counts. Based on
     * what grows (plots and patches), not on what is ripe this minute, so
     * the farmer does not fetch and bank the tool over and over.
     */
    public boolean wantsHarvestTool(NpcEntity farmer, HarvestTool tool) {
        if (tool == HarvestTool.NONE) return false;
        FarmerSettings settings = FarmerSettings.of(farmer);
        // Harvesting off (which includes no field work at all): no shears or axe trips.
        if (!settings.works() || settings.turnOffHarvesting()) return false;
        if (tool == HarvestTool.SHEARS && !settings.allowShears()) return false;
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (definition.harvestTool() != tool || !cropAllowed(settings, definition)) continue;
            if (definition.planting().perennial()) {
                if (perennials.grows(definition)) return true;
                // Just loaded, patches not rebuilt yet (a dormant village never
                // ticks, so all through its catch-up): what was saved counts.
                if (perennialRebuildPending && savedPerennial(definition)) return true;
                continue;
            }
            for (FarmSite site : farms.values()) {
                if (site.inferredCrop.containsValue(definition) || !site.fruits.isEmpty()) return true;
            }
        }
        return false;
    }

    /** Whether the saved scans or pod memory hold plants of this perennial crop. */
    private boolean savedPerennial(CropDefinition definition) {
        if (definition == FarmerPerennials.definitionFor(FarmerPerennials.Kind.COCOA)) {
            return perennials.awayPodSpots() > 0;
        }
        if (definition == FarmerPerennials.definitionFor(FarmerPerennials.Kind.BERRY)) {
            return awayBerryBushes() > 0;
        }
        if (definition == FarmerPerennials.definitionFor(FarmerPerennials.Kind.GLOW_BERRY)) {
            return observations.values().stream().anyMatch(o -> o.type() == ObservationType.GLOW_BERRY);
        }
        return false;
    }

    /**
     * Sweet berry bushes the scans found inside the border. The scans are
     * saved, so a village restarted while nobody was near knows them.
     */
    public int awayBerryBushes() {
        int count = 0;
        for (Observation observation : observations.values()) {
            if (observation.type() == ObservationType.BERRY) count++;
        }
        return count;
    }

    /** Whether something ripe is waiting that only {@code tool} can harvest. */
    public boolean hasRipeNeeding(HarvestTool tool) {
        if (tool == HarvestTool.NONE) return false;
        if (perennials.ripeNeeding(tool) > 0) return true;
        if (tool != HarvestTool.AXE) return false;
        for (FarmSite site : farms.values()) if (!site.fruits.isEmpty()) return true;
        return false;
    }

    /** Whether this farmer, or any job type, may do {@code job} right now. */
    public static boolean jobAllowed(Job job, FarmerSettings settings,
                                     InventoryManager inventory) {
        if (settings.boneMealOnly() && !job.type().isBoneMealWork()) return false;
        if (settings.turnOffHarvesting() && job.type().isHarvest()) return false;
        switch (job.type()) {
            case BONEMEAL -> {
                return settings.useBoneMeal() && FarmerBoneMeal.carried(inventory) > 0;
            }
            case FETCH_BONE_MEAL -> {
                return settings.useBoneMeal();
            }
            case COMPOST, FETCH_COMPOST -> {
                return settings.compost();
            }
            case HARVEST_POD, PICK_BERRIES, PICK_GLOW_BERRIES, HARVEST_FRUIT, HARVEST_WART -> {
                return job.plantingItem() != null && settings.isPlantEnabled(job.plantingItem())
                        && hasHarvestTool(inventory, settings, harvestToolFor(job.plantingItem()));
            }
            case PLANT_POD, PLANT_BUSH, PLANT_WART -> {
                return job.plantingItem() != null && settings.shouldPlant(job.plantingItem());
            }
            default -> {
            }
        }
        if ((job.type() == JobType.TILL || job.type() == JobType.RETILL)
                && !canTill(settings, inventory)) return false;
        if (job.plantingItem() == null) return true;
        return switch (job.type()) {
            case PLANT, PLANT_CANE, FETCH_SUPPLIES -> settings.shouldPlant(job.plantingItem());
            default -> settings.isPlantEnabled(job.plantingItem());
        };
    }

    @Nullable
    private static Candidate betterCandidate(@Nullable Candidate current,
                                             @Nullable Candidate candidate,
                                             NpcEntity farmer, @Nullable UUID preferred, @Nullable UUID main,
                                             int otherWorkers, boolean plantingBacklog) {
        if (candidate == null) return current;
        double score = FarmerWorkPolicy.fieldScore(candidate.priority,
                Math.sqrt(candidate.target.distSqr(farmer.blockPosition())),
                candidate.site.id.equals(preferred), otherWorkers,
                plantingBacklog && (candidate.type == JobType.PLANT
                        || candidate.type == JobType.PLANT_CANE),
                plantingBacklog && candidate.type == JobType.RETILL)
                + (candidate.site.id.equals(main) ? FarmerWorkPolicy.MAIN_FIELD_BONUS : 0);
        return current == null || score > current.score ? candidate.withScore(score) : current;
    }

    /**
     * Count live farmers committed to each field and each perennial patch
     * (keyed by its id), including those between jobs. Only farmers doing
     * some of the same work count: a tiller and a planter share a field.
     */
    private Map<UUID, Integer> farmWorkerCounts(VillageManager village, UUID requestingFarmer,
                                                FarmerSettings requesting) {
        Map<UUID, Integer> counts = new HashMap<>();
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved()
                    || npc.getProfession() != Profession.FARMER
                    || npc.getNpcId().equals(requestingFarmer)) continue;
            FarmerSettings other = FarmerSettings.of(npc);
            if (!other.works() || !shareFieldWork(requesting, other)) continue;
            Job active = assignments.get(npc.getNpcId());
            UUID farmId = active != null && active.type() != JobType.FETCH_SUPPLIES
                    ? active.farmId()
                    : lastOnPatch.contains(npc.getNpcId())
                            ? preferredPatch.get(npc.getNpcId()) : preferredFarm.get(npc.getNpcId());
            if (farmId == null) continue;
            counts.merge(farmId, 1, Integer::sum);
        }
        return counts;
    }

    /**
     * Whether two farmers do some of the same field work. A tiller that only
     * tills (Harvesting off too) shares nothing with a farmer that does not
     * till for the village, so neither avoids the field the other is on.
     */
    private static boolean shareFieldWork(FarmerSettings a, FarmerSettings b) {
        boolean aOnlyTills = a.tillsForVillage() && a.turnOffHarvesting();
        boolean bOnlyTills = b.tillsForVillage() && b.turnOffHarvesting();
        return !aOnlyTills && !bOnlyTills || a.tillsForVillage() && b.tillsForVillage();
    }

    /** Work existing plots before expanding; a short planting backlog preempts harvesting. */
    @Nullable
    private static Candidate chooseCandidate(@Nullable Candidate restore, @Nullable Candidate harvest,
                                             @Nullable Candidate plant, @Nullable Candidate retill,
                                             @Nullable Candidate expand, int waitingPlots) {
        return switch (FarmerWorkPolicy.choose(restore != null, harvest != null,
                plant != null, retill != null, expand != null, waitingPlots)) {
            case RESTORE -> restore;
            case HARVEST -> harvest;
            case PLANT -> plant;
            case RETILL -> retill;
            case EXPAND -> expand;
            case NONE -> null;
        };
    }

    private record Restoration(UUID farmId, BlockPos target, Item seed) {}

    /**
     * Whether the plot this farmer just harvested still waits for it. Soil the
     * harvest turned to dirt waits only for a farmer that may till now
     * ({@link #tillsNow}: a hoe, Tilling on, no tiller keeping up): kept for one
     * that cannot, the plot could never be redone and held off its bone meal for good.
     */
    private boolean restorationNeeded(ServerLevel level, FarmerSettings settings,
                                      Restoration restoration, boolean mayTill, long now) {
        FarmSite site = farms.get(restoration.farmId());
        BlockPos tile = restoration.target();
        if (site == null || !level.hasChunkAt(tile) || !settings.shouldPlant(restoration.seed())) return false;
        PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
        CropDefinition crop = work.crop(tile);
        return (crop == null || crop.representativePlantingItem().filter(restoration.seed()::equals).isPresent())
                && (work.has(PlotWork.Kind.SOW, tile) || mayTill && work.has(PlotWork.Kind.HOE_AGAIN, tile));
    }

    @Nullable
    private Candidate restorationCandidate(ServerLevel level, InventoryManager inventory, Restoration restoration,
                                           boolean mayTill, long now) {
        FarmSite site = farms.get(restoration.farmId());
        if (site == null || !available(restoration.target(), now)
                || !inventory.contains(restoration.seed())) return null;
        BlockPos tile = restoration.target();
        PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
        if (work.has(PlotWork.Kind.SOW, tile)) {
            return new Candidate(site, JobType.PLANT, tile, null, restoration.seed(), 500, 0);
        }
        if (mayTill && work.has(PlotWork.Kind.HOE_AGAIN, tile)) {
            return new Candidate(site, JobType.RETILL, tile, null, null, 450, 0);
        }
        return null;
    }

    /**
     * What waits in this field, for every question about it: a stem with no room for its fruit is no work, unless the
     * player had it there.
     */
    static PlotWork<BlockPos, CropDefinition> work(ServerLevel level, FarmSite site, long now) {
        return site.work(now, (tile, crop) -> crop == null || fruitSpaceAvailable(level, site, tile, crop)
                || site.stoodHere(tile, crop));
    }

    /**
     * Empty plots of this site waiting to be planted, counting up to 2. A cane
     * spot no farmer can work is left out (step 1's check): two such spots
     * anywhere in the village kept the count at 2 for good, so no field was
     * ever extended and planting always went ahead of harvesting. The same for
     * a plot whose seed cannot be had ({@link SowableCrops}).
     */
    private int waitingPlots(ServerLevel level, @Nullable NavGraph graph, FarmSite site,
                             FarmerSettings settings, SowableCrops<CropDefinition> sowable, long now) {
        if (settings.turnOffPlanting()) return 0;
        int count = 0;
        for (Map.Entry<BlockPos, CropDefinition> entry : site.stackPlantable.entrySet()) {
            if (sowable.plotWaits(entry.getValue())
                    && caneSpotWorkable(level, graph, entry.getKey(), now)) count++;
            if (count >= 2) return count;
        }
        PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
        // Not one nobody could get to a moment ago: a single plot behind a fence kept every field from growing.
        Predicate<BlockPos> reachable = tile -> !resting(tile, now);
        count += work.count(PlotWork.Kind.SOW, sowable::plotWaits, reachable, 2 - count);
        return count + work.count(PlotWork.Kind.HOE_AGAIN, sowable::plotWaits, reachable, 2 - count);
    }

    /** What this farmer could sow, with the seed he carries or can get. Good for one question: it remembers its answers. */
    private SowableCrops<CropDefinition> sowableCrops(ServerLevel level, VillageManager village, NpcEntity farmer,
                                                      FarmerSettings settings, long now) {
        // What may go on a plot without a crop of its own: never one that does not spread, like a torchflower.
        List<CropDefinition> anywhere = CropDefinitionRegistry.all().stream().filter(CropDefinitionRegistry::spreads).toList();
        return new SowableCrops<>(anywhere,
                crop -> plantAllowed(settings, crop) && hasPlantingSupply(level, village, farmer, crop, now));
    }

    private record Candidate(FarmSite site, JobType type, BlockPos target,
                             @Nullable BlockPos fruitSpace, @Nullable Item plantingItem,
                             int priority, double score) {
        private Candidate withScore(double value) {
            return new Candidate(site, type, target, fruitSpace, plantingItem, priority, value);
        }
    }

    private record SupplySource(StorageBuilding storage, int available) {}

    @Nullable
    private Candidate harvestCandidate(ServerLevel level, @Nullable NavGraph graph, NpcEntity farmer,
                                       FarmerSettings settings, FarmSite site, long now) {
        Candidate[] best = {null};
        visitRipe(level, graph, farmer, settings, site, now, ripe -> {
            best[0] = nearer(best[0], ripe, farmer.blockPosition());
            return true;
        });
        return best[0];
    }

    /**
     * Shows {@code next} everything ripe in this field that the farmer may cut now, as the job it would be, until it says
     * false. For the job he gets and for whether there is work at all: the two had rules of their own, and a farmer who was
     * told yes by the one and no by the other came and left every 20 seconds
     * (docs/features/farmer/2026-12-04-farmer-empty-work-sessions.plan.md round 2).
     */
    private void visitRipe(ServerLevel level, @Nullable NavGraph graph, NpcEntity farmer, FarmerSettings settings,
                           FarmSite site, long now, Predicate<Candidate> next) {
        if (settings.turnOffHarvesting()) return;
        // Melons and pumpkins come off with the tool their crop data names (an axe).
        for (BlockPos fruit : site.fruits) {
            if (!level.hasChunkAt(fruit) || !available(fruit, now) || !FarmSiteSurvey.isAttachedFruit(level, fruit)) continue;
            CropDefinition definition = FarmSiteSurvey.fruitDefinitionFor(level.getBlockState(fruit).getBlock());
            Item representative = definition == null
                    ? null : definition.representativePlantingItem().orElse(null);
            if (representative == null || !cropAllowed(settings, definition)
                    || !hasHarvestTool(farmer.getInventory(), settings, definition.harvestTool())) continue;
            if (!next.test(new Candidate(site, JobType.HARVEST_FRUIT, fruit, null, representative, 600, 0))) return;
        }
        for (Map.Entry<BlockPos, CropDefinition> entry : site.stackBases.entrySet()) {
            BlockPos base = entry.getKey();
            CropDefinition definition = entry.getValue();
            Item representative = definition.representativePlantingItem().orElse(null);
            if (representative == null || !level.hasChunkAt(base) || !available(base, now) || !cropAllowed(settings, definition)
                    || !isCaneGround(level.getBlockState(base.below()))) continue;
            Block cropBlock = level.getBlockState(base).getBlock();
            if (cropBlock == level.getBlockState(base.above()).getBlock() && caneBaseReachable(level, graph, base)
                    && !next.test(new Candidate(site, JobType.HARVEST_CANE, base, null, representative, 600, 0))) return;
        }
        for (BlockPos tile : site.mature) {
            if (!level.hasChunkAt(tile) || !available(tile, now)) continue;
            CropDefinition definition = CropDefinitionRegistry.byCropBlock(level.getBlockState(tile).getBlock());
            if (definition == null || !(definition.harvest() instanceof CropHarvestStrategy.BreakAndReplant)) {
                continue;
            }
            Item representative = definition.representativePlantingItem().orElse(null);
            if (representative == null || !cropAllowed(settings, definition)) continue;
            if (!next.test(new Candidate(site, JobType.HARVEST, tile, null, representative, 600, 0))) return;
        }
    }

    @Nullable
    private Candidate plantCandidate(ServerLevel level, @Nullable NavGraph graph, NpcEntity farmer,
                                     FarmSite site, long now,
                                     Map<CropDefinition, Boolean> plantableCrops) {
        Candidate cane = null;
        for (Map.Entry<BlockPos, CropDefinition> entry : site.stackPlantable.entrySet()) {
            BlockPos tile = entry.getKey();
            CropDefinition definition = entry.getValue();
            Item representative = definition.representativePlantingItem().orElse(null);
            if (representative == null || !plantableCrops.getOrDefault(definition, false)
                    || !caneSpotWorkable(level, graph, tile, now)) continue;
            cane = nearer(cane, new Candidate(site, JobType.PLANT_CANE, tile,
                    null, representative, 400, 0), farmer.blockPosition());
        }
        PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
        Candidate[] best = {cane, null};
        // A plot without a crop gets none here: what goes on a field nobody planted is chosen for all of it.
        work.visit(PlotWork.Kind.SOW, crop -> crop != null && plantableCrops.getOrDefault(crop, false), tile -> {
            CropDefinition definition = work.crop(tile);
            Item seed = definition.representativePlantingItem().orElse(null);
            if (seed == null || !available(tile, now)) return true;
            Candidate plant = new Candidate(site, JobType.PLANT, tile, fruitSpaceForCrop(level, site, tile, definition), seed, 400, 0);
            best[0] = nearer(best[0], plant, farmer.blockPosition());
            // A field fills from what stands in it outward, so the player sees at once what he makes of it.
            if (nearer(best[1], plant, farmer.blockPosition()) == plant && besidePlant(site, tile)) best[1] = plant;
            return true;
        });
        return best[1] != null ? best[1] : best[0];
    }

    private static boolean besidePlant(FarmSite site, BlockPos tile) {
        for (Direction side : Direction.Plane.HORIZONTAL) if (site.planted.contains(tile.relative(side))) return true;
        return false;
    }

    private record TillCandidates(@Nullable Candidate retill, @Nullable Candidate expand) {}

    /** {@code mayTill}: {@link #tillsNow} for a planter, {@link #canTill} for a tiller. */
    private TillCandidates tillCandidates(ServerLevel level, NpcEntity farmer,
                                         FarmerSettings settings, boolean mayTill,
                                         FarmSite site, long now,
                                         Map<CropDefinition, Boolean> plantableCrops,
                                         @Nullable CropDefinition blankCrop) {
        if (!mayTill) return new TillCandidates(null, null);
        PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
        // Never make more bare farmland than can be planted (by this worker,
        // or by the village's planters for a tiller), and none for a crop
        // this farmer is set to leave alone.
        Predicate<CropDefinition> wanted = crop -> {
            CropDefinition desired = crop == null ? blankCrop : plantableCrops.getOrDefault(crop, false) ? crop : null;
            return desired != null && cropAllowed(settings, desired);
        };
        BlockPos from = farmer.blockPosition();
        Candidate[] found = {null, null};
        work.visit(PlotWork.Kind.HOE_AGAIN, wanted, tile -> {
            if (available(tile, now)) found[0] = nearer(found[0], new Candidate(site, JobType.RETILL, tile, null, null, 350, 0), from);
            return true;
        });
        work.visit(PlotWork.Kind.HOE_NEW, wanted, tile -> {
            if (available(tile, now) && (found[1] == null || NewGround.startsBefore(
                    site.inferredCrop.containsKey(tile), reach(tile, from),
                    site.inferredCrop.containsKey(found[1].target), reach(found[1].target, from)))) {
                found[1] = new Candidate(site, JobType.TILL, tile, null, null, 300, 0);
            }
            return true;
        });
        return new TillCandidates(found[0], found[1]);
    }

    private record SeedNeed(Map<Item, Integer> established, Map<BlockPos, FarmSite> blankTiles) {}

    /**
     * Plots {@code seed} could be planted on right now: its established
     * plots plus the blank ones its crop fits. Zero when not set to replant.
     */
    public int plotsNeeding(ServerLevel level, VillageManager village, FarmerSettings settings, Item seed) {
        CropDefinition definition = CropDefinitionRegistry.byPlantingItem(seed);
        if (definition == null || !plantAllowed(settings, definition)) return 0;
        SeedNeed need = seedNeed(level, village.getGraph(), settings, true, level.getGameTime(), tile -> true);
        int count = need.established().getOrDefault(seed, 0);
        if (CropDefinitionRegistry.spreads(definition)) count += blankNeed(level, need.blankTiles(), definition);
        return count;
    }

    /**
     * {@code canTill} false leaves out soil that needs tilling first: no seeds are fetched for it without a hoe or with
     * Tilling off. {@code counts}: the plots that count.
     */
    private SeedNeed seedNeed(ServerLevel level, @Nullable NavGraph graph, FarmerSettings settings,
                              boolean canTill, long now, Predicate<BlockPos> counts) {
        Map<Item, Integer> establishedNeed = new LinkedHashMap<>();
        Map<BlockPos, FarmSite> blankTiles = new LinkedHashMap<>();
        for (FarmSite site : farms.values()) {
            PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
            countSeeds(settings, site, work, PlotWork.Kind.SOW, counts, establishedNeed, blankTiles);
            for (Map.Entry<BlockPos, CropDefinition> entry : site.stackPlantable.entrySet()) {
                CropDefinition definition = entry.getValue();
                if (!plantAllowed(settings, definition)
                        || !caneSpotWorkable(level, graph, entry.getKey(), now)) continue;
                definition.representativePlantingItem()
                        .ifPresent(item -> establishedNeed.merge(item, 1, Integer::sum));
            }
            if (canTill) countSeeds(settings, site, work, PlotWork.Kind.HOE_AGAIN, counts, establishedNeed, blankTiles);
        }
        // Empty pod spots and berry rows want beans and berries the same way.
        perennials.plantingNeed(settings, counts).forEach((item, count) -> establishedNeed.merge(item, count, Integer::sum));
        return new SeedNeed(establishedNeed, blankTiles);
    }

    private static void countSeeds(FarmerSettings settings, FarmSite site, PlotWork<BlockPos, CropDefinition> work,
                                   PlotWork.Kind kind, Predicate<BlockPos> counts,
                                   Map<Item, Integer> established, Map<BlockPos, FarmSite> blankTiles) {
        work.visit(kind, crop -> crop == null || plantAllowed(settings, crop), tile -> {
            if (!counts.test(tile)) return true;
            CropDefinition crop = work.crop(tile);
            if (crop == null) blankTiles.put(tile, site);
            else crop.representativePlantingItem().ifPresent(item -> established.merge(item, 1, Integer::sum));
            return true;
        });
    }

    /**
     * Whether an empty cane spot can be planted now: not waiting out a skip,
     * and with a place to stand by the plant job's own check. Cane keeps no
     * pack reserve, so cane fetched for a spot no farmer could reach went
     * back to storage at the end of the shift and was fetched again, forever.
     */
    private boolean caneSpotWorkable(ServerLevel level, @Nullable NavGraph graph, BlockPos tile, long now) {
        return available(tile, now)
                && interactionPosition(level, graph, JobType.PLANT_CANE, tile, tile, false) != null;
    }

    /**
     * Ground a cane base is cut on: whatever vanilla cane grows on (the dirt
     * and sand tags). Only {@code minecraft:sand} counted until 0.1.3, so a
     * row planted on a grassy bank was a known farm that nobody ever cut
     * (bug #130: no cane, no paper, no books for the Enchanter). Planting new
     * cane still wants the sand of the crop file: wet dirt is a field to till.
     */
    public static boolean isCaneGround(BlockState ground) {
        return ground.is(net.minecraft.tags.BlockTags.SAND) || ground.is(net.minecraft.tags.BlockTags.DIRT);
    }

    /**
     * Whether a farmer has a place to stand beside this cane base, by the
     * harvest job's own check. Ripe wild cane nobody could reach was offered
     * as work every minute, and made {@link #hasWork} say yes, so a farmer
     * with nothing else to do started session after empty session instead of
     * refilling cauldrons. The cane stays a farm: tool trips and notes see it.
     */
    private static boolean caneBaseReachable(ServerLevel level, @Nullable NavGraph graph, BlockPos base) {
        return interactionPosition(level, graph, JobType.HARVEST_CANE, base, base, false) != null;
    }

    @Nullable
    private Job supplyJob(ServerLevel level, VillageManager village, NpcEntity farmer,
                          FarmerSettings settings, long now, @Nullable Item preferredItem,
                          int supplyRoom) {
        // Not for a plot another farmer is on his way to, nor for one nobody can get to for now: hasWork counts neither.
        SeedNeed need = seedNeed(level, village.getGraph(), settings,
                tillsNow(level, village, farmer, settings, now), now, tile -> available(tile, now));
        Map<Item, Integer> establishedNeed = need.established();
        Map<BlockPos, FarmSite> blankTiles = need.blankTiles();
        if (preferredItem != null && settings.shouldPlant(preferredItem))
            establishedNeed.merge(preferredItem, 1, Integer::sum);

        Item selected = null;
        int selectedNeed = -1;
        SupplySource selectedSource = null;
        for (Map.Entry<Item, Integer> entry : establishedNeed.entrySet()) {
            if (preferredItem != null && entry.getKey() != preferredItem) continue;
            if (refetchBlocked(farmer.getNpcId(), entry.getKey(), now)) continue;
            int carried = countItem(farmer.getInventory(), entry.getKey());
            int shortage = Math.max(0, entry.getValue() - carried);
            if (shortage <= 0) continue;
            SupplySource source = supplySource(level, village, farmer, entry.getKey(), now);
            if (source != null && shortage > selectedNeed) {
                selected = entry.getKey();
                selectedNeed = shortage;
                selectedSource = source;
            }
        }
        // A different crop is only eligible for a genuinely blank plot. If an
        // established plot's item is absent from both inventory and storage,
        // leave that plot empty rather than mixing in whatever happens to be
        // available.
        if (preferredItem == null && selected == null && !blankTiles.isEmpty()) {
            for (CropDefinition definition : CropDefinitionRegistry.all()) {
                if (!CropDefinitionRegistry.spreads(definition)) continue;
                Item candidate = definition.representativePlantingItem().orElse(null);
                if (candidate == null || !plantAllowed(settings, definition)
                        || refetchBlocked(farmer.getNpcId(), candidate, now)) continue;
                // Same rule as established plots: what this crop can really
                // use, minus what is already carried.
                int shortage = blankNeed(level, blankTiles, definition)
                        - countItem(farmer.getInventory(), candidate);
                if (shortage <= 0) continue;
                SupplySource source = supplySource(level, village, farmer, candidate, now);
                if (source != null && (selectedSource == null
                        || source.available() > selectedSource.available())) {
                    selected = candidate;
                    selectedNeed = shortage;
                    selectedSource = source;
                }
            }
        }
        if (selected == null || selectedSource == null) return null;
        return fetchJob(village, farmer, selected, selectedNeed, selectedSource, supplyRoom, now);
    }

    /**
     * Seed for ground nobody hoed yet, once nothing else is left to do. He hoes such ground only for a seed in his
     * pack, and {@link #seedNeed} asks for old plots only: a farmer whose pack ran out stopped for good beside a full
     * storage. Never more than the reserve he keeps when he empties his pack, so no seed goes back and forth.
     */
    @Nullable
    private Job newGroundSupplyJob(ServerLevel level, VillageManager village, NpcEntity farmer,
                                   FarmerSettings settings, long now, int supplyRoom) {
        Map<Item, Integer> spots = new LinkedHashMap<>();
        for (FarmSite site : farms.values()) {
            PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
            work.visit(PlotWork.Kind.HOE_NEW, crop -> crop != null && plantAllowed(settings, crop), tile -> {
                if (available(tile, now)) {
                    work.crop(tile).representativePlantingItem().ifPresent(seed -> spots.merge(seed, 1, Integer::sum));
                }
                return true;
            });
        }
        Item seed = NewGround.seedToFetch(spots, item -> countItem(farmer.getInventory(), item),
                item -> !refetchBlocked(farmer.getNpcId(), item, now)
                        && supplySource(level, village, farmer, item, now) != null).orElse(null);
        if (seed == null) return null;
        SupplySource stored = supplySource(level, village, farmer, seed, now);
        int mayTake = NewGround.mayTake(stored.available(), com.alex.test.village.tokens.VillageItemOwnership
                .isVillagerFood(new net.minecraft.world.item.ItemStack(seed)));
        return fetchJob(village, farmer, seed, Math.min(spots.get(seed), FarmerInventory.PLANTING_RESERVE_PER_CROP),
                new SupplySource(stored.storage(), mayTake), supplyRoom, now);
    }

    /** The walk to the storage for {@code selectedNeed} more of a planting item, with the pack's reserve filled up. */
    @Nullable
    private Job fetchJob(VillageManager village, NpcEntity farmer, Item selected, int selectedNeed,
                         SupplySource selectedSource, int supplyRoom, long now) {
        int carried = countItem(farmer.getInventory(), selected);
        int stackLimit = new net.minecraft.world.item.ItemStack(selected).getMaxStackSize();
        // Sugar cane keeps no reserve: only the spots waiting for it are fetched.
        int reserve = FarmerInventory.keepsPlantingReserve(selected)
                ? FarmerInventory.PLANTING_RESERVE_PER_CROP : 0;
        int desired = Math.min(stackLimit, Math.max(reserve, carried + selectedNeed));
        // A deposit pass keeps one reserve of a planting item; anything past
        // that counts toward the carry limit. Fetching more than both left
        // the farmer at the limit, and the very next check walked it back to
        // the chest it had just emptied with the rest.
        int keepable = reserve + Math.max(0, supplyRoom) + Math.max(0, carried - reserve);
        desired = Math.min(desired, keepable);
        int amount = Math.min(desired - carried, selectedSource.available());
        if (amount <= 0) return null;
        supplyClaims.merge(selected, amount, Integer::sum);
        UUID farmId = farms.keySet().stream().findFirst().orElse(village.getVillageId());
        Job job = new Job(farmId, JobType.FETCH_SUPPLIES, selectedSource.storage().getDoorPos(),
                null, null, selected, amount, false, now + RESERVATION_TICKS);
        assignments.put(farmer.getNpcId(), job);
        FarmSite site = farms.get(farmId);
        if (site != null) site.activeJobs.put(farmer.getNpcId(), job);
        return job;
    }

    @Nullable
    private SupplySource supplySource(ServerLevel level, VillageManager village, NpcEntity farmer,
                                      Item item, long now) {
        int claimed = supplyClaims.getOrDefault(item, 0);
        StorageBuilding nearest = null;
        int nearestCount = 0;
        double nearestDistance = Double.MAX_VALUE;
        int total = 0;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()
                    || storage.getFunctionalBlocks().isEmpty()
                    || !available(storage.getDoorPos(), now)) continue;
            int count = storage.countItem(level, item);
            if (count <= 0 || !reachesOne(village, farmer, storage.findChestsWithItem(level, new ItemStack(item)), now)) continue;
            total += count;
            double distance = storage.getDoorPos().distSqr(farmer.blockPosition());
            if (distance < nearestDistance) {
                nearest = storage;
                nearestCount = count;
                nearestDistance = distance;
            }
        }
        int available = nearest == null ? 0 : Math.min(Math.min(nearestCount, total - claimed), freeToTake(level, village, item));
        return nearest == null || available <= 0 ? null : new SupplySource(nearest, available);
    }

    private static int countItem(InventoryManager inventory, Item item) {
        int count = 0;
        for (var stack : inventory.getSlots()) {
            if (inventory.mayUse(stack) && stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    @Nullable
    private static Candidate nearer(@Nullable Candidate current, Candidate candidate, BlockPos from) {
        if (current == null) return candidate;
        return reach(candidate.target, from) < reach(current.target, from) ? candidate : current;
    }

    /** How far off a tile is (squared); the one he stands on comes after those beside it, since he works from beside a tile. */
    private static double reach(BlockPos target, BlockPos from) {
        double off = target.distSqr(from);
        return target.getX() == from.getX() && target.getZ() == from.getZ() ? off + 1.5 : off;
    }

    private static boolean cropAllowed(FarmerSettings settings, CropDefinition definition) {
        return definition.representativePlantingItem().map(settings::isPlantEnabled).orElse(false);
    }

    private static boolean plantAllowed(FarmerSettings settings, CropDefinition definition) {
        return definition.representativePlantingItem().map(settings::shouldPlant).orElse(false);
    }

    private static boolean plantable(CropDefinition definition, FarmerSettings settings, InventoryManager inventory) {
        return plantAllowed(settings, definition)
                && definition.representativePlantingItem().map(inventory::contains).orElse(false);
    }

    @Nullable
    private static BlockPos fruitSpaceForCrop(ServerLevel level, FarmSite site, BlockPos stem,
                                              CropDefinition definition) {
        if (!(definition.maturity() instanceof CropMaturity.AttachedFruit)) return null;
        BlockPos planned = site.fruitSpaces.get(stem);
        if (canGrowFruitAt(level, stem, planned)) return planned.immutable();

        Set<BlockPos> claimed = new HashSet<>(site.fruitSpaces.values());
        for (Job active : site.activeJobs.values()) {
            if (active.fruitSpace() != null) claimed.add(active.fruitSpace());
        }
        // Same ranking as the survey, so an unplanned stem still keeps its
        // fruit on untilled soil and never claims another pair's stem tile.
        Set<BlockPos> otherStems = new HashSet<>(site.fruitSpaces.keySet());
        otherStems.remove(stem);
        return FarmSiteSurvey.chooseFruitSpace(level, site, stem, null, claimed, otherStems, FieldNumbers.NONE);
    }

    /** Non-fruit crops always pass; a stem needs somewhere for its fruit to grow. */
    private static boolean fruitSpaceAvailable(ServerLevel level, FarmSite site, BlockPos tile,
                                               CropDefinition definition) {
        return !(definition.maturity() instanceof CropMaturity.AttachedFruit)
                || fruitSpaceForCrop(level, site, tile, definition) != null;
    }

    /** Blank tiles {@code definition} could be planted on, capped at one stack. */
    private static int blankNeed(ServerLevel level, Map<BlockPos, FarmSite> blankTiles,
                                 CropDefinition definition) {
        if (!(definition.maturity() instanceof CropMaturity.AttachedFruit)) return blankTiles.size();
        int count = 0;
        for (Map.Entry<BlockPos, FarmSite> entry : blankTiles.entrySet()) {
            if (fruitSpaceAvailable(level, entry.getValue(), entry.getKey(), definition)
                    && ++count >= 64) break;
        }
        return count;
    }


    private static boolean canGrowFruitAt(ServerLevel level, BlockPos stem,
                                          @Nullable BlockPos candidate) {
        if (candidate == null || !FarmSiteSurvey.isHorizontalNeighbour(stem, candidate)
                || !level.getBlockState(candidate).isAir()) return false;
        BlockState below = level.getBlockState(candidate.below());
        return below.is(Blocks.DIRT) || below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.FARMLAND);
    }

    private static boolean isOrdinaryFieldJob(Candidate candidate) {
        return switch (candidate.type()) {
            case HARVEST -> true;
            case PLANT -> candidate.fruitSpace() == null;
            case TILL, RETILL -> {
                CropDefinition inferred = candidate.site().inferredCrop.get(candidate.target());
                yield inferred == null || !(inferred.maturity() instanceof CropMaturity.AttachedFruit);
            }
            case HARVEST_FRUIT, HARVEST_CANE, PLANT_CANE, FETCH_SUPPLIES,
                 BONEMEAL, COMPOST, FETCH_BONE_MEAL, FETCH_COMPOST,
                 HARVEST_POD, PLANT_POD, PICK_BERRIES, PLANT_BUSH, PICK_GLOW_BERRIES, HARVEST_WART, PLANT_WART -> false;
        };
    }

    @Nullable
    private static BlockPos interactionPosition(ServerLevel level, @Nullable NavGraph graph,
                                                JobType type, BlockPos target, BlockPos from,
                                                boolean ordinaryFieldJob) {
        return interactionPosition(level, graph, type, target, from, ordinaryFieldJob, pos -> true);
    }

    /**
     * As above; a spot beside the target is used only if {@code standFree}
     * allows it (no other farmer works from it). Standing on the target tile
     * itself needs no check: the target is claimed.
     */
    @Nullable
    private static BlockPos interactionPosition(ServerLevel level, @Nullable NavGraph graph,
                                                JobType type, BlockPos target, BlockPos from,
                                                boolean ordinaryFieldJob, Predicate<BlockPos> standFree) {
        if (graph == null) return null;
        boolean targetIsTilled = level.getBlockState(target.below()).is(Blocks.FARMLAND);
        // Field work is done from the tile beside the target: tilling on tilled land when there is some, planting,
        // harvesting and bone meal on one knee, best where nothing grows; the target itself is only the last
        // resort, when no tile beside it can be stood on.
        boolean tilling = type == JobType.TILL || type == JobType.RETILL;
        boolean kneeling = type == JobType.PLANT || type == JobType.PLANT_CANE
                || ordinaryFieldJob && targetIsTilled && (type == JobType.HARVEST || type == JobType.BONEMEAL);
        boolean fieldScoring = ordinaryFieldJob || tilling;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = target.relative(direction);
            if (!standFree.test(candidate)) continue;
            NavNode node = graph.nodeAt(candidate.getX(), candidate.getY(), candidate.getZ());
            if (node == null || !node.isRoutable() || node.degree() == 0) continue;
            BlockState standing = level.getBlockState(candidate);
            BlockState ground = level.getBlockState(candidate.below());
            boolean crossesCrops = standing.getBlock() instanceof CropBlock
                    || CropDefinitionRegistry.byCropBlock(standing.getBlock()) != null;
            // Ordinary crop work stays on the tilled field when it can. Prefer
            // an empty farmland tile over a planted one, then a nearby path if
            // no farmland node is reachable. Fruit and cane keep their safer
            // path-first positioning.
            boolean here = candidate.getX() == from.getX() && candidate.getZ() == from.getZ();
            double score = kneeling
                    // Never round the block to its other side when he is beside it already (planting what he just harvested).
                    ? here ? -1.0 : candidate.distSqr(from) + (crossesCrops ? 2.0 : 0.0) + (ground.is(Blocks.FARMLAND) ? 0.0 : 4.0)
                    : candidate.distSqr(from)
                    + (fieldScoring
                        ? (ground.is(Blocks.FARMLAND) ? 0.0 : 100_000.0)
                            + (crossesCrops ? 1_000.0 : 0.0)
                        : (crossesCrops ? 100_000.0 : 0.0)
                            + (ground.is(Blocks.FARMLAND) ? 10_000.0 : 0.0));
            if (score < bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        if (best == null && (tilling || kneeling)) {
            NavNode targetNode = graph.nodeAt(target.getX(), target.getY(), target.getZ());
            if (targetNode != null && targetNode.isRoutable() && targetNode.degree() > 0) return target.immutable();
        }
        return best;
    }

    public boolean validateJob(ServerLevel level, Job job) {
        if (!level.hasChunkAt(job.target())) return false;
        BlockState state = level.getBlockState(job.target());
        switch (job.type()) {
            case BONEMEAL -> {
                return FarmerBoneMeal.isTarget(level, job.target(), state);
            }
            case COMPOST -> {
                return state.is(Blocks.COMPOSTER);
            }
            case FETCH_BONE_MEAL, FETCH_COMPOST -> {
                return job.plantingItem() != null;
            }
            case HARVEST_POD, PLANT_POD, PICK_BERRIES, PLANT_BUSH, PICK_GLOW_BERRIES, HARVEST_WART, PLANT_WART -> {
                return perennials.validate(level, job);
            }
            default -> {
            }
        }
        FarmSite site = farms.get(job.farmId());
        if (site == null) return false;
        return switch (job.type()) {
            case HARVEST -> isMatureCrop(state);
            case HARVEST_FRUIT -> FarmSiteSurvey.fruitDefinitionFor(state.getBlock()) != null
                    && FarmSiteSurvey.isAttachedFruit(level, job.target());
            case HARVEST_CANE -> {
                CropDefinition definition = FarmSiteSurvey.stackDefinitionForBlock(state.getBlock());
                yield definition != null
                        && isCaneGround(level.getBlockState(job.target().below()))
                        && level.getBlockState(job.target().above()).getBlock() == state.getBlock();
            }
            // A tile can become a fruit slot after its job was handed out
            // (the plan is refreshed while the farmer walks over), so both
            // soil jobs re-check the reservation right before acting.
            // A field not read since the game started (seconds) says nothing yet: the job was good when it was saved.
            case PLANT -> (site.unknown || site.canBeSown(job.target())) && !site.staysEmpty(job.target())
                    && level.getBlockState(job.target().below()).is(Blocks.FARMLAND) && state.isAir()
                    && validFruitSpaceForPlant(level, site, job);
            case PLANT_CANE -> FarmSiteSurvey.matchingStackDefinition(level, job.target()) != null
                    && !plantNotes.staysEmpty(job.target().asLong());
            case TILL, RETILL -> (site.unknown || site.tillable.contains(job.target())) && !site.staysEmpty(job.target())
                    && (level.getBlockState(job.target().below()).is(Blocks.DIRT)
                    || level.getBlockState(job.target().below()).is(Blocks.GRASS_BLOCK))
                    && (state.isAir() || FarmSiteSurvey.isClearableCover(state));
            case FETCH_SUPPLIES -> job.plantingItem() != null;
            // Answered above.
            case BONEMEAL, COMPOST, FETCH_BONE_MEAL, FETCH_COMPOST,
                 HARVEST_POD, PLANT_POD, PICK_BERRIES, PLANT_BUSH, PICK_GLOW_BERRIES, HARVEST_WART, PLANT_WART -> false;
        };
    }

    private static boolean validFruitSpaceForPlant(ServerLevel level, FarmSite site, Job job) {
        CropDefinition definition = job.plantingItem() == null
                ? null : CropDefinitionRegistry.byPlantingItem(job.plantingItem());
        if (definition == null || !(definition.maturity() instanceof CropMaturity.AttachedFruit)) return true;
        if (job.fruitSpace() == null) return site.stoodHere(job.target(), definition);
        return job.fruitSpace().equals(site.fruitSpaces.get(job.target()))
                && canGrowFruitAt(level, job.target(), job.fruitSpace());
    }

    /**
     * The worked tile is re-read at once, so it is never offered again as
     * stale work (a failed retry would blacklist it for a minute). The rest of
     * the field is re-surveyed through the dirty-site cooldown, so a busy field
     * costs one full survey a second instead of one per finished job. A supply
     * fetch changes no field block and triggers neither.
     */
    public void reportSuccess(ServerLevel level, VillageManager village, UUID farmerId, Job job) {
        FarmSite site = farms.get(job.farmId());
        // Before the spot is read again, as for the plots below.
        if (job.type() == JobType.PLANT_CANE || job.type() == JobType.PLANT_WART) notePlanted(job);
        if (site != null && job.type() != JobType.FETCH_SUPPLIES) {
            site.lastActivity = level.getGameTime();
            CropDefinition goesHere = null;
            if (job.type() == JobType.HARVEST && job.plantingItem() != null) {
                CropDefinition harvested = CropDefinitionRegistry.byPlantingItem(job.plantingItem());
                if (harvested != null) {
                    CropDefinition next = harvested;
                    if (harvested.planting() instanceof CropPlantingStrategy.Farmland) {
                        cropNotes.harvested(job.target().asLong(), harvested.id().toString(),
                                site.plan == null ? null : site.plan.at(job.target().asLong()));
                        CropNotes.Note note = cropNotes.get(job.target().asLong());
                        CropDefinition noted = note.leavesEmpty() ? null : cropById(note.crop());
                        if (noted != null) next = noted;
                    }
                    goesHere = next;
                }
            }
            // Before the tile is read again, or it would look like a plant nobody knows the reason of.
            if (job.type() == JobType.PLANT && job.plantingItem() != null) {
                CropDefinition sown = CropDefinitionRegistry.byPlantingItem(job.plantingItem());
                if (sown != null) cropNotes.sown(job.target().asLong(), sown.id().toString());
            }
            // Hoed for this crop: until the next look at the field nothing else says so.
            if (job.type() == JobType.TILL) {
                goesHere = site.cropFor(job.target());
                cropNotes.farmerHoed(job.target().asLong());
            }
            CropDefinition crop = goesHere;
            bookTile(level, village, site, job, crop);
            // A look at the field under way may have passed this tile before.
            if (look != null && look.site == site) look.again(() -> bookTile(level, village, site, job, crop));
            toRead.again(site.id);
        }
        if (job.type().isPerennial() || job.type() == JobType.BONEMEAL) perennials.onWorked(level, job.target());
        if (job.type() == JobType.PLANT_BUSH) {
            berryPlantAllowance.computeIfPresent(farmerId, (id, left) -> left <= 1 ? null : left - 1);
        }
        failures.remove(job.target().asLong());
        retryAfter.remove(job.target().asLong());
        if (!job.type().isFetch() && job.type() != JobType.COMPOST
                && !job.farmId().equals(village.getVillageId())) {
            if (farms.containsKey(job.farmId())) {
                preferredFarm.put(farmerId, job.farmId());
                lastOnPatch.remove(farmerId);
            } else if (job.type().isPerennial()) {
                preferredPatch.put(farmerId, job.farmId());
                lastOnPatch.add(farmerId);
            }
        }
        if (job.type() == JobType.HARVEST && job.plantingItem() != null) {
            recentHarvests.put(farmerId,
                    new Restoration(job.farmId(), job.target().immutable(), job.plantingItem()));
        } else if (job.type() == JobType.PLANT) {
            Restoration pending = recentHarvests.get(farmerId);
            if (pending != null && pending.target().equals(job.target())) recentHarvests.remove(farmerId);
        }
        if (job.type().isFetch() && job.plantingItem() != null)
            com.alex.test.village.golem.copper.errand.GolemCollect.fetched(farmerId, job.plantingItem(), level.getGameTime());
        if (job.type() == JobType.FETCH_SUPPLIES && job.plantingItem() != null) {
            fetchedUnplanted.computeIfAbsent(farmerId, id -> new HashSet<>()).add(job.plantingItem());
        } else if (isPlanting(job.type()) && job.plantingItem() != null) {
            Set<Item> unplanted = fetchedUnplanted.get(farmerId);
            if (unplanted != null && unplanted.remove(job.plantingItem()) && unplanted.isEmpty()) {
                fetchedUnplanted.remove(farmerId);
            }
        }
        release(farmerId);
    }

    /** The tile just worked goes where it belongs now; {@code crop} is what goes there next, where the job says so. */
    private static void bookTile(ServerLevel level, VillageManager village, FarmSite site, Job job, @Nullable CropDefinition crop) {
        BlockPos tile = job.target().immutable();
        if (crop != null && job.type() == JobType.HARVEST) {
            site.inferredCrop.put(tile, crop);
            if (crop.planting() instanceof CropPlantingStrategy.Farmland
                    && !(crop.maturity() instanceof CropMaturity.AttachedFruit)) site.lastGrown.put(tile, crop);
        } else if (crop != null) site.inferredCrop.putIfAbsent(tile, crop);
        FarmSiteSurvey.refreshTile(level, village, site, tile);
        // A harvest can turn farmland back to dirt. The single-tile refresh
        // removes it from planted but waits for the next survey to discover
        // tillable soil, so expose this known former plot immediately.
        if (job.type() == JobType.HARVEST && site.everFarmland.contains(tile) && site.canBeSown(tile)
                && level.getBlockState(tile).isAir()
                && (level.getBlockState(tile.below()).is(Blocks.DIRT)
                    || level.getBlockState(tile.below()).is(Blocks.GRASS_BLOCK))) {
            site.tillable.add(tile);
        }
        site.workChanged();
    }

    private static boolean isPlanting(JobType type) {
        return type == JobType.PLANT || type == JobType.PLANT_CANE
                || type == JobType.PLANT_POD || type == JobType.PLANT_BUSH || type == JobType.PLANT_WART;
    }

    /**
     * A farmer banked {@code item}. When it fetched that item to plant and has
     * planted none since, it does not fetch it again for five minutes: cane
     * (no farmer keeps any) fetched for a spot it never got to went back to
     * the chest at the end of each shift and was fetched again, over and over.
     * Returns true when that wait starts.
     */
    public boolean onDeposited(UUID farmerId, Item item, long now) {
        Set<Item> unplanted = fetchedUnplanted.get(farmerId);
        if (unplanted == null || !unplanted.remove(item)) return false;
        if (unplanted.isEmpty()) fetchedUnplanted.remove(farmerId);
        refetchBlockedUntil.computeIfAbsent(farmerId, id -> new HashMap<>()).put(item, now + REFETCH_BLOCK_TICKS);
        return true;
    }

    private boolean refetchBlocked(UUID farmerId, Item item, long now) {
        Map<Item, Long> blocked = refetchBlockedUntil.get(farmerId);
        Long until = blocked == null ? null : blocked.get(item);
        if (until == null) return false;
        if (until > now) return true;
        blocked.remove(item);
        if (blocked.isEmpty()) refetchBlockedUntil.remove(farmerId);
        return false;
    }

    /** The same job from another side of its block than { tried}, or null when no other can be stood on. */
    @Nullable
    public Job fromAnotherSide(ServerLevel level, VillageManager village, NpcEntity farmer, Job job, Set<BlockPos> tried) {
        long now = level.getGameTime();
        Predicate<BlockPos> free = standFreeFor(farmer.getNpcId(), now);
        BlockPos stand = interactionPosition(level, village.getGraph(), job.type(), job.target(), farmer.blockPosition(),
                job.ordinaryFieldJob(), pos -> !tried.contains(pos) && free.test(pos));
        if (stand == null) return null;
        Job other = new Job(job.farmId(), job.type(), job.target(), stand, job.fruitSpace(), job.plantingItem(),
                job.supplyAmount(), job.ordinaryFieldJob(), now + RESERVATION_TICKS);
        return renewClaim(farmer.getNpcId(), other, now) ? other : null;
    }

    /** No side of it could be worked from: it waits a minute, as when no spot is found at all. */
    public void noSideToWorkFrom(UUID farmerId, Job job, long now) {
        recordFailure(job.target(), now);
        retryAfter.put(job.target().asLong(), now + UNREACHABLE_RETRY_TICKS);
        release(farmerId);
    }

    public void reportFailure(UUID farmerId, Job job, long now) {
        recordFailure(job.target(), now);
        release(farmerId);
    }

    private void recordFailure(BlockPos target, long now) {
        long key = target.asLong();
        int count = failures.merge(key, 1, Integer::sum);
        if (count >= 2) retryAfter.put(key, now + UNREACHABLE_RETRY_TICKS);
    }

    private boolean available(BlockPos target, long now) {
        Reservation reservation = reservations.get(target.asLong());
        return (reservation == null || VillagerPause.lapsed(reservation.farmerId(), reservation.expiresAt(), now))
                && !resting(target, now);
    }

    /** Left alone for a minute, after walks there that failed. */
    private boolean resting(BlockPos target, long now) {
        return retryAfter.getOrDefault(target.asLong(), 0L) > now;
    }

    private void claim(UUID farmerId, FarmSite site, Job job) {
        reservations.put(job.target().asLong(), new Reservation(farmerId, job.expiresAt()));
        if (job.fruitSpace() != null) {
            reservations.put(job.fruitSpace().asLong(), new Reservation(farmerId, job.expiresAt()));
        }
        assignments.put(farmerId, job);
        site.activeJobs.put(farmerId, job);
        preferredFarm.put(farmerId, site.id);
        lastOnPatch.remove(farmerId);
    }

    /**
     * For a farmer whose body is not loaded: a job restored from the save is left to
     * {@code expireAssignments}, which keeps it until the body loads or the job runs out.
     */
    public void releaseUnloaded(UUID farmerId) {
        if (restoredAwaitingFarmer.contains(farmerId)) return;
        release(farmerId);
    }

    /** Where the farmer's job in hand is, or null when it has none. */
    @Nullable
    public BlockPos jobTarget(UUID farmerId) {
        Job job = assignments.get(farmerId);
        return job == null ? null : job.target();
    }

    public void release(UUID farmerId) {
        restoredAwaitingFarmer.remove(farmerId);
        Job job = assignments.remove(farmerId);
        if (job == null) return;
        Reservation reservation = reservations.get(job.target().asLong());
        if (reservation != null && reservation.farmerId().equals(farmerId)) {
            reservations.remove(job.target().asLong());
        }
        if (job.fruitSpace() != null) {
            Reservation fruitReservation = reservations.get(job.fruitSpace().asLong());
            if (fruitReservation != null && fruitReservation.farmerId().equals(farmerId)) {
                reservations.remove(job.fruitSpace().asLong());
            }
        }
        FarmSite site = farms.get(job.farmId());
        if (site != null) site.activeJobs.remove(farmerId);
        if (job.type().isFetch() && job.plantingItem() != null) {
            supplyClaims.computeIfPresent(job.plantingItem(),
                    (item, count) -> count <= job.supplyAmount() ? null : count - job.supplyAmount());
        }
    }

    /**
     * Keeps a farmer's claim on the job it is still walking to or working.
     * A claim used to last {@link #RESERVATION_TICKS} from the moment it was
     * handed out and then lapse while the farmer was still on its way (or be
     * dropped by a block change there, unknown to the farmer), so a second
     * farmer took the same plant and both worked it. A lapsed claim is taken
     * back while the spot is free. Returns false when another farmer holds
     * it now: the caller gives the job up.
     */
    public boolean renewClaim(UUID farmerId, Job job, long now) {
        if (job.type().isFetch()) return true;
        if (heldByOther(job.target(), farmerId, now)
                || job.fruitSpace() != null && heldByOther(job.fruitSpace(), farmerId, now)) return false;
        Job current = assignments.get(farmerId);
        if (current != null && (current.type() != job.type() || !current.target().equals(job.target()))) {
            release(farmerId);
        }
        Job renewed = new Job(job.farmId(), job.type(), job.target(), job.interactionPos(), job.fruitSpace(),
                job.plantingItem(), job.supplyAmount(), job.ordinaryFieldJob(), now + RESERVATION_TICKS);
        FarmSite site = farms.get(job.farmId());
        // Field jobs were claimed on their site; perennial, bone meal and compost work loose.
        boolean fieldJob = !job.type().isPerennial() && !job.type().isBoneMealWork();
        if (fieldJob && site != null) claim(farmerId, site, renewed);
        else claimLoose(farmerId, renewed);
        return true;
    }

    private boolean heldByOther(BlockPos pos, UUID farmerId, long now) {
        Reservation holder = reservations.get(pos.asLong());
        return holder != null && !holder.farmerId().equals(farmerId)
                && !VillagerPause.lapsed(holder.farmerId(), holder.expiresAt(), now);
    }

    /** Work that puts something where nothing grew before. */
    public static boolean breaksNewGround(JobType type) {
        return type == JobType.TILL || type == JobType.PLANT_CANE || type == JobType.PLANT_BUSH || type == JobType.PLANT_WART;
    }

    /** A "Keep clear" area was drawn or rubbed out, or a field taken away: the fields are drawn again on the next tick. */
    private boolean fieldsChanged;
    private long fieldsChangedAt;

    /** The map's areas changed: new ground now marked "Keep clear" is let go at once, and every field is looked at again. */
    public void onKeepClearChanged(VillageManager village) {
        drawFieldsAgain(village.getLevel().getGameTime());
        for (UUID field : farms.keySet()) toRead.again(field);
        perennialRebuildPending = true;
        for (Map.Entry<UUID, Job> entry : new ArrayList<>(assignments.entrySet())) {
            Job job = entry.getValue();
            if (breaksNewGround(job.type()) && village.keepsClear(job.target())) release(entry.getKey());
        }
    }

    /** The world as {@link PlayerVisits} sees it. */
    private static PlayerVisits.Ground ground(ServerLevel level) {
        return new PlayerVisits.Ground() {
            @Override
            public PlayerVisits.Lies lies(long spot) {
                return FarmSiteSurvey.lies(level, BlockPos.of(spot));
            }

            @Override
            @Nullable
            public String stands(long spot) {
                CropDefinition crop = FarmSiteSurvey.fieldCrop(level.getBlockState(BlockPos.of(spot)).getBlock());
                return crop == null ? null : crop.id().toString();
            }
        };
    }

    /**
     * A player's own hand is breaking this block, which still stands. Only ever for a real player: blasts, mobs, trampling,
     * machines and villagers change what stands on a plot, never what belongs there.
     *
     * @return what to tell the farmers: at once, or when the village's map has been drawn and the block is long gone
     */
    public Runnable playerBreaks(ServerLevel level, BlockPos pos, BlockState state) {
        CaneCut cane = caneCut(level, pos, state);
        return () -> onPlayerBroke(level, pos, state, cane);
    }

    private void onPlayerBroke(ServerLevel level, BlockPos pos, BlockState state, @Nullable CaneCut cane) {
        long now = level.getGameTime();
        BlockPos above = pos.above();
        playerBrokePlant(level, pos, state, cane, now);
        CropDefinition crop = FarmSiteSurvey.fieldCrop(state.getBlock());
        if (crop != null) {
            boolean upperHalf = state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
            // A stem gives its fruit beside it: cutting the stem itself is never a harvest.
            boolean ripe = !(crop.maturity() instanceof CropMaturity.AttachedFruit) && CropDefinitionRegistry.isMature(state, crop);
            cropNotes.atWork.touched(pos.asLong(), now);
            playerVisits.cut((upperHalf ? pos.below() : pos).asLong(), crop.id().toString(), ripe, ground(level), now);
        } else if (state.is(Blocks.FARMLAND)
                || (state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)) && cropNotes.get(above.asLong()) != null) {
            cropNotes.atWork.touched(pos.asLong(), now);
            playerVisits.tookGround(above.asLong(), ground(level), now);
        } else {
            playerVisits.touched(pos.asLong(), now);
            playerVisits.touched(above.asLong(), now);
        }
    }

    /**
     * A player's own hand put this block here, hoed it or changed it with something else in the hand; the new block is
     * already in the world. Bone meal comes past here too, so a crop only counts as planted where another block was.
     */
    public void onPlayerPlaced(ServerLevel level, BlockPos pos, BlockState previous) {
        long now = level.getGameTime();
        BlockPos above = pos.above();
        BlockState placed = level.getBlockState(pos);
        // A tall plant's note is that of its lower half.
        if (placed.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && placed.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return;
        playerPlacedPlant(level, pos, placed, previous, now);
        CropDefinition crop = FarmSiteSurvey.fieldCrop(placed.getBlock()), before = FarmSiteSurvey.fieldCrop(previous.getBlock());
        if (crop == null && before != null) {
            // Nothing can be built where a crop stands: bone meal has made it something else (a torchflower's flower).
            playerVisits.touched(pos.asLong(), now);
        } else if (crop != null && before != crop) {
            cropNotes.atWork.touched(pos.asLong(), now);
            cropNotes.planted(pos.asLong(), crop.id().toString());
            playerVisits.planted(pos.asLong(), crop.id().toString(), now);
        } else if (placed.is(Blocks.FARMLAND)) {
            cropNotes.playerHoed(above.asLong(), cropNotes.atWork.touched(pos.asLong(), now));
            playerVisits.touched(above.asLong(), now);
        } else if (crop == null && !FarmSiteSurvey.isAnyFruitBlock(placed.getBlock())
                && (level.getBlockState(pos.below()).is(Blocks.FARMLAND) || cropNotes.get(pos.asLong()) != null)) {
            playerVisits.tookGround(pos.asLong(), ground(level), now);
        } else if (cropNotes.get(above.asLong()) != null && !placed.is(Blocks.DIRT) && !placed.is(Blocks.GRASS_BLOCK)) {
            playerVisits.tookGround(above.asLong(), ground(level), now);
        } else {
            playerVisits.touched(pos.asLong(), now);
            playerVisits.touched(above.asLong(), now);
        }
    }

    /**
     * The ground of cane and wart as {@link PlayerVisits} sees it. Bare sand is no plot, or a row of cane would be as big
     * as its beach: only where a plant stands or a note says one belongs.
     */
    private PlayerVisits.Ground plantGround(ServerLevel level) {
        return new PlayerVisits.Ground() {
            @Override
            public PlayerVisits.Lies lies(long spot) {
                BlockPos feet = BlockPos.of(spot);
                if (!level.hasChunkAt(feet)) return PlayerVisits.Lies.UNKNOWN;
                if (stands(spot) != null) return PlayerVisits.Lies.PLOT;
                return plantNotes.get(spot) != null && level.getBlockState(feet).isAir() && isPlantSoil(level, feet.below())
                        ? PlayerVisits.Lies.PLOT : PlayerVisits.Lies.OTHER;
            }

            @Override
            @Nullable
            public String stands(long spot) {
                BlockPos feet = BlockPos.of(spot);
                CropDefinition plant = level.hasChunkAt(feet) ? plantFor(level, feet) : null;
                return plant != null && plant.matchesCropBlock(level.getBlockState(feet).getBlock()) ? plant.id().toString() : null;
            }
        };
    }

    /** A cane somebody cuts: its lowest piece, and whether it is ripe. The world says so only while it stands. */
    private record CaneCut(BlockPos base, boolean ripe) {}

    /** The cane this block is part of, where farmers would plant it too, or null. */
    @Nullable
    private static CaneCut caneCut(ServerLevel level, BlockPos pos, BlockState state) {
        CropDefinition plant = CropDefinitionRegistry.byCropBlock(state.getBlock());
        if (plant == null || !(plant.planting() instanceof CropPlantingStrategy.NearWater)) return null;
        BlockPos base = pos;
        while (level.getBlockState(base.below()).is(state.getBlock())) base = base.below();
        if (FarmSiteSurvey.stackGround(level, base) != plant) return null;
        // Cane is ripe from two high. Who cuts it from the top down harvests too, though the last piece stands alone.
        return new CaneCut(base, !base.equals(pos) || level.getBlockState(pos.above()).is(state.getBlock()));
    }

    /** {@link #playerBreaks} for what needs no farmland. */
    private void playerBrokePlant(ServerLevel level, BlockPos pos, BlockState state, @Nullable CaneCut cane, long now) {
        CropDefinition plant = CropDefinitionRegistry.byCropBlock(state.getBlock());
        CropPlantingStrategy planting = plant == null ? null : plant.planting();
        if (planting instanceof CropPlantingStrategy.OnLog) {
            podVisits.pulled(pos.asLong(), CropDefinitionRegistry.isMature(state, plant), now);
        } else if (planting instanceof CropPlantingStrategy.NearWater) {
            if (cane != null) plantVisits.cut(cane.base().asLong(), plant.id().toString(), cane.ripe(), plantGround(level), now);
        } else if (planting instanceof CropPlantingStrategy.OnPlacedSoil) {
            plantVisits.cut(pos.asLong(), plant.id().toString(), CropDefinitionRegistry.isMature(state, plant), plantGround(level), now);
        } else {
            long above = pos.above().asLong();
            PlayerVisits.Ground ground = plantGround(level);
            if (plantNotes.get(above) != null || ground.stands(above) != null) plantVisits.tookGround(above, ground, now);
            else {
                plantVisits.touched(pos.asLong(), now);
                plantVisits.touched(above, now);
            }
        }
    }

    /** {@link #onPlayerPlaced} for what needs no farmland. */
    private void playerPlacedPlant(ServerLevel level, BlockPos pos, BlockState placed, BlockState previous, long now) {
        CropDefinition plant = CropDefinitionRegistry.byCropBlock(placed.getBlock());
        CropPlantingStrategy planting = plant == null ? null : plant.planting();
        BlockPos above = pos.above();
        if (planting instanceof CropPlantingStrategy.NearWater || planting instanceof CropPlantingStrategy.OnPlacedSoil) {
            // A cane put on top of another one is no new plant, and bone meal comes past here too.
            if (previous.is(placed.getBlock()) || plantFor(level, pos) != plant) return;
            plantNotes.planted(pos.asLong(), plant.id().toString());
            plantVisits.planted(pos.asLong(), plant.id().toString(), now);
        } else if (plantNotes.get(pos.asLong()) != null) {
            plantVisits.tookGround(pos.asLong(), plantGround(level), now);
        } else if (isPlantSoil(level, pos)) {
            // Sand or soul sand put (back) by hand: made for plants, whatever was dug out here before. The water may come later.
            plantNotes.isFarmland(above.asLong());
            plantVisits.touched(above.asLong(), now);
        } else {
            plantVisits.touched(pos.asLong(), now);
            plantVisits.touched(above.asLong(), now);
        }
    }

    /** A farmer planted cane or wart here. */
    private void notePlanted(Job job) {
        CropDefinition plant = job.plantingItem() == null ? null : CropDefinitionRegistry.byPlantingItem(job.plantingItem());
        if (plant != null) plantNotes.sown(job.target().asLong(), plant.id().toString());
    }

    /** {@link #judgeVisits} for cane, wart and cocoa pods. */
    private void judgePlantVisits(ServerLevel level, @Nullable VillageManager village, long now, boolean atOnce) {
        if (plantVisits.isEmpty() && podVisits.isEmpty()) return;
        Set<Long> over = new HashSet<>(plantNotes.held());
        over.addAll(podVisits.held());
        plantVisits.judge(plantGround(level), now, atOnce);
        CropDefinition cocoa = FarmerPerennials.definitionFor(FarmerPerennials.Kind.COCOA);
        perennials.forgetPods(podVisits.judge(spot -> {
            BlockPos pod = BlockPos.of(spot);
            return !level.hasChunkAt(pod) ? PodVisits.Now.UNKNOWN
                    : cocoa != null && cocoa.matchesCropBlock(level.getBlockState(pod).getBlock()) ? PodVisits.Now.POD : PodVisits.Now.EMPTY;
        }, now, atOnce));
        over.removeAll(plantNotes.held());
        over.removeAll(podVisits.held());
        if (over.isEmpty() || village == null) return;
        // Read at once, for the reason notesChanged gives.
        for (FarmSite site : List.copyOf(farms.values())) {
            for (long spot : over) {
                if (!site.box().reaches(BlockPos.of(spot), 2, 2)) continue;
                readNow(level, village, site, now);
                break;
            }
        }
        perennials.readNow(level, village, over, now);
        noJobWaits.clear();
        village.markPersistentDataDirty();
    }

    /** What the player did in a field counts once they have left it alone for a while ({@link PlayerVisits}). */
    private void judgeVisits(ServerLevel level, @Nullable VillageManager village, long now, boolean atOnce) {
        if (playerVisits.isEmpty()) return;
        int underWay = playerVisits.size();
        notesChanged(level, village, now, playerVisits.judge(ground(level), now, atOnce));
        if (playerVisits.size() == underWay) return;
        // Perhaps a field was taken away for the new bed a player made before.
        notesChanged(level, village, now, MovedFields.lay(cropNotes, ground(level), now));
        // What waited for the player to finish is work again.
        noJobWaits.clear();
        if (village != null) village.markPersistentDataDirty();
    }

    /** The day it was when last looked, to see a new one begin; -1 before the first look. */
    private long today = -1;

    /** What was left alone for a player's sake is work again once the player has gone, or the wait is over. */
    private void endWaits(ServerLevel level, VillageManager village, long now) {
        long day = level.getDayTime() / 24_000L;
        boolean morning = today >= 0 && day != today;
        today = day;
        if (morning) cropNotes.morning = now;
        boolean free = cropNotes.atWork.letGo(now);
        if (free) {
            Set<Long> laid = MovedFields.lay(cropNotes, ground(level), now);
            notesChanged(level, village, now, laid);
            if (!laid.isEmpty()) village.markPersistentDataDirty();
        }
        for (FarmSite site : List.copyOf(farms.values())) {
            if (now < site.lookAgainAt && !(morning && !site.waiting.isEmpty())) continue;
            site.lookAgainAt = Long.MAX_VALUE;
            // Before a farmer asks: one who still finds nothing does not ask again for a minute.
            readNow(level, village, site, now);
            free = true;
        }
        if (free) noJobWaits.clear();
    }

    private void readNow(ServerLevel level, VillageManager village, FarmSite site, long now) {
        if (site.anchors.stream().noneMatch(level::hasChunkAt)) return;
        surveySite(level, village, site, now);
    }

    /** What belongs on these spots is something else now: the fields around them are read again. */
    private void notesChanged(ServerLevel level, @Nullable VillageManager village, long now, Set<Long> changed) {
        Set<FarmSite> touched = new LinkedHashSet<>();
        for (long spot : changed) {
            BlockPos feet = BlockPos.of(spot);
            for (FarmSite site : farms.values()) {
                if (!site.box().reaches(feet, 2, 2)) continue;
                site.forget(feet);
                touched.add(site);
            }
            if (!cropNotes.leftAlone(spot)) continue;
            soilMemory.forgetAround(feet.getX(), feet.getY(), feet.getZ());
            drawFieldsAgain(now);
        }
        // Read at once, not in a second: until then nobody knows what goes there, and a quick farmer sows the wrong seed.
        // Not when the game closes ({@code village} null): every field is read after the next start anyway.
        if (village != null) for (FarmSite site : touched) {
            // Even when it was read in this very tick: that was with the old notes.
            if (site.anchors.stream().noneMatch(level::hasChunkAt)) continue;
            surveySite(level, village, site, now);
            dropWrongJobs(level, site);
        }
    }

    /** Before the time the village slept is worked out: the player who left has long finished. */
    public void settleVisits(ServerLevel level, VillageManager village) {
        long now = level.getGameTime();
        judgeVisits(level, village, now, false);
        judgePlantVisits(level, village, now, false);
        endWaits(level, village, now);
        for (FarmSite site : farms.values()) if (site.blank) {
            site.waiting.clear();
            site.workChanged();
        }
        chooseForBlankFields(level, village, now);
    }

    /**
     * A hoed field in which nobody planted anything gets one crop: one that is waited for on the Stock tab, else the
     * food the village has least of, with seed enough ({@link BlankField}). A plant of the player's own ends that.
     */
    private void chooseForBlankFields(ServerLevel level, VillageManager village, long now) {
        List<BlankField.Crop> crops = null;
        for (FarmSite site : List.copyOf(farms.values())) {
            if (plotsWithoutCrop(level, site, now) == 0) continue;
            // Hoed a moment ago: only a look at the whole field can say what goes there.
            if (toRead.waits(site.id) || look != null && look.site == site) readNow(level, village, site, now);
            int plots = site.blank && site.plan != null ? plotsWithoutCrop(level, site, now) : 0;
            if (plots == 0) continue;
            if (crops == null) crops = cropsForBlankField(level, village, now);
            String crop = BlankField.choose(crops, plots);
            if (crop == null) return; // no seed that may be sown
            cropNotes.choose(site.plan.blank(), crop);
            // The soil around it and the places for its fruit go by that crop too.
            readNow(level, village, site, now);
        }
    }

    /** Plots, hoed or gone back to dirt, that could be sown if only somebody knew with what. */
    private static int plotsWithoutCrop(ServerLevel level, FarmSite site, long now) {
        PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
        return work.need(PlotWork.Kind.SOW).getOrDefault(null, 0) + work.need(PlotWork.Kind.HOE_AGAIN).getOrDefault(null, 0);
    }

    private List<BlankField.Crop> cropsForBlankField(ServerLevel level, VillageManager village, long now) {
        Map<CropDefinition, Boolean> plantable = villagePlanting(level, village, now).crops();
        if (!plantable.containsValue(true)) return List.of();
        List<StorageBuilding> storages = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) storages.add(storage);
        }
        Map<Item, Integer> ordered = new HashMap<>();
        StockReserves reserves = StockReserves.get(level.getServer());
        for (StockReserves.Row row : reserves.rows(village.getVillageId())) {
            int units = row.once() ? row.toMake() : reserves.shortfall(village, level, row.item);
            if (units <= 0) continue;
            ordered.merge(row.item, units, Integer::sum);
            StockOrderStatus.unitCost(row.item).forEach((item, count) -> ordered.merge(item, units * count, Integer::sum));
        }
        Set<Item> cooked = new HashSet<>();
        CookActivity.recipes().forEach(recipe -> cooked.addAll(recipe.inputsPerBatch().keySet()));
        List<BlankField.Crop> crops = new ArrayList<>();
        for (Map.Entry<CropDefinition, Boolean> may : plantable.entrySet()) {
            CropDefinition crop = may.getKey();
            Item seed = crop.representativePlantingItem().orElse(null);
            if (!may.getValue() || seed == null || !CropDefinitionRegistry.spreads(crop)) continue;
            Item product = productOf(level, crop, seed);
            int seeds = 0, has = 0;
            for (StorageBuilding storage : storages) {
                seeds += storage.countItem(level, seed);
                has += storage.countItem(level, product);
            }
            seeds = Math.min(seeds, freeToTake(level, village, seed));
            for (var model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc != null && npc.isAlive() && npc.getProfession() == Profession.FARMER) seeds += countItem(npc.getInventory(), seed);
            }
            // Melon and pumpkin seeds can be made of the fruit.
            if (FarmerSeedCrafting.fruitFor(seed) != null) seeds += FarmerSeedCrafting.seedsFrom(seed, Math.min(has, freeToTake(level, village, FarmerSeedCrafting.fruitFor(seed))));
            for (FarmSite site : farms.values()) for (CropDefinition grown : site.lastGrown.values()) if (grown == crop) has++;
            // Melons and pumpkins take twice the ground and an empty plot beside every stem: only when somebody waits for them.
            boolean food = !(crop.maturity() instanceof CropMaturity.AttachedFruit) && (cooked.contains(product)
                    || com.alex.test.village.tokens.VillageItemOwnership.isVillagerFood(new net.minecraft.world.item.ItemStack(product)));
            crops.add(new BlankField.Crop(crop.id().toString(), ordered.getOrDefault(product, 0), food, has, seeds));
        }
        return crops;
    }

    /** What is harvested besides the seed; the seed itself for a carrot or potato. */
    private static Item productOf(ServerLevel level, CropDefinition crop, Item seed) {
        Item fruit = FarmerSeedCrafting.fruitFor(seed);
        if (fruit != null) return fruit;
        // Before the drops are asked: now and then a potato plant gives a poisonous one too.
        if (com.alex.test.village.tokens.VillageItemOwnership.isVillagerFood(new net.minecraft.world.item.ItemStack(seed))) return seed;
        if (!(seed instanceof net.minecraft.world.item.BlockItem planted)
                || !(planted.getBlock() instanceof net.minecraft.world.level.block.CropBlock block)) return seed;
        for (net.minecraft.world.item.ItemStack drop : net.minecraft.world.level.block.Block.getDrops(
                block.getStateForAge(block.getMaxAge()), level, BlockPos.ZERO, null)) if (!drop.is(seed)) return drop.getItem();
        return seed;
    }

    /**
     * What was done on this plot while nobody was near, for its note.
     *
     * @param stood what stood there when the player left
     * @param sown  the first crop sown there since
     * @param cut   the last crop cut ripe there since
     */
    public void workedAway(BlockPos plot, @Nullable CropDefinition stood, @Nullable CropDefinition sown,
                           @Nullable CropDefinition cut) {
        if (stood != null) cropNotes.found(plot.asLong(), stood.id().toString());
        if (sown != null) cropNotes.sown(plot.asLong(), sown.id().toString());
        if (cut != null) cropNotes.harvested(plot.asLong(), cut.id().toString());
    }

    /** How many plots there are of each kind of note, for the test kit. */
    public Map<String, Integer> noteCounts() {
        return cropNotes.count();
    }

    /** The same for sugar cane and nether wart. */
    public Map<String, Integer> plantNoteCounts() {
        return plantNotes.count();
    }

    /** Immediately invalidates ownership touched by a live block-change event. */
    public void onBlockChanged(BlockPos pos) {
        onBlockChanged(null, pos);
    }

    /**
     * A block-place event; the new block is already in the world. A bush or
     * pod placed on its own patch's spot only updates that spot. A farmer's
     * own planting fires this too, and re-surveyed the whole patch each time.
     * Break events stay on {@link #onBlockChanged(BlockPos)}: they fire
     * before the block is gone, so the spot cannot be read yet.
     */
    public void onBlockPlaced(@Nullable ServerLevel level, BlockPos pos) {
        onBlockChanged(level, pos);
        if (level != null) noteNewGround(level, pos);
    }

    /**
     * Farmland or a crop where no field has any yet: the chunk is looked at soon, instead of when the slow round comes
     * by (minutes). The place event covers a player's hoe as well as seeds; it also fires for a farmer's own
     * planting, without a player, so his ground must count as known. A farm too deep for the scan is
     * {@link FarmDepthMemory}'s.
     */
    private void noteNewGround(ServerLevel level, BlockPos pos) {
        noteNewGround(level, pos, newGround);
    }

    private void noteNewGround(ServerLevel level, BlockPos pos, QuietWait<ChunkKey> looks) {
        ObservationType type = observationType(level, pos);
        if (type == null || type == ObservationType.WATER || type == ObservationType.FRUIT) return;
        boolean needsWater = type == ObservationType.FARMLAND || type == ObservationType.CROP
                || type == ObservationType.STEM || type == ObservationType.CANE;
        if (needsWater ? inKnownField(type, pos) : perennials.covers(pos)) return;
        if (!inScanDepth(level, pos)) return;
        long now = level.getGameTime();
        looks.note(new ChunkKey(pos.getX() >> 4, pos.getZ() >> 4), now);
        if (!needsWater) return;
        // Its water may lie across a chunk border, and may have been there unseen.
        for (int dx = -4; dx <= 4; dx += 8) {
            for (int dz = -4; dz <= 4; dz += 8) {
                looks.note(new ChunkKey(pos.getX() + dx >> 4, pos.getZ() + dz >> 4), now);
            }
        }
    }

    /** Whether a look at the chunk would see this block at all. */
    private static boolean inScanDepth(ServerLevel level, BlockPos pos) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) + 1;
        return pos.getY() <= top && pos.getY() >= top - SURFACE_SCAN_DEPTH;
    }

    /**
     * The game changed this block; who did it is not known. It may come in the middle of a farmer's own work or of any
     * loop here, so it is only written down. What it means is asked on the next tick ({@link #lookAtChangedGround}).
     */
    public void noteChangedGround(BlockPos pos, GroundChange change) {
        changedGround.note(pos.getX(), pos.getY(), pos.getZ(), change);
    }

    /**
     * Marks what lies round the changed places to be looked at again, sooner than the slow round would. Only that: no
     * job is taken from a farmer (his own hoeing and cutting comes past here too, a tick after {@link #reportSuccess}
     * booked it), and what the look finds is decided as ever.
     */
    private void lookAtChangedGround(ServerLevel level, long now) {
        for (long key : changedGround.takeChunks()) {
            ChunkKey chunk = new ChunkKey((int) (key >> 32), (int) key);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    soilMemory.forgetChunk(FarmNotesByChunk.chunkKey(chunk.x() + dx << 4, chunk.z() + dz << 4));
                }
            }
            for (FarmSite site : farms.values()) {
                if (reachesInto(site, Set.of(chunk))) toRead.again(site.id);
            }
            changedChunks.note(chunk, now);
        }
        for (ChangedGround.Place place : changedGround.take(CHANGES_PER_TICK)) {
            BlockPos pos = BlockPos.of(place.pos());
            if (!level.hasChunkAt(pos)) continue; // the slow round comes by once it is loaded
            boolean water = place.change() == GroundChange.WATER;
            boolean nearField = false;
            for (FarmSite site : farms.values()) {
                // A field reads two blocks past its plants, and those are wet up to four from their water.
                if (!mayAffectSite(pos, site, water ? 6 : 2, 2)) continue;
                toRead.again(site.id);
                nearField = true;
            }
            if (perennials.covers(pos) || perennials.isTendedLog(pos)) perennials.onBlockPlaced(level, pos);
            // A crop that is gone leaves the soil's answer standing, or a tiny field would be let go between the
            // harvest and the next seed.
            if (water || nearField && place.change() == GroundChange.BUILT) {
                soilMemory.forgetAround(pos.getX(), pos.getY(), pos.getZ());
            }
            ChunkKey chunk = new ChunkKey(pos.getX() >> 4, pos.getZ() >> 4);
            if (newGround.holds(chunk)) continue; // a player's own hand, told by its event as well
            if (!water) {
                if (!growsOn(level, pos)) noteNewGround(level, pos, changedChunks);
            } else if ((nearField || hoedNear(level, pos)) && inScanDepth(level, pos)) {
                changedChunks.note(chunk, now);
            }
        }
    }

    /** The next piece of a cane or a vine: growth has its own event, and unlooked-after cane grows all the time. */
    private static boolean growsOn(ServerLevel level, BlockPos pos) {
        CropDefinition plant = CropDefinitionRegistry.byCropBlock(level.getBlockState(pos).getBlock());
        if (plant == null) return false;
        BlockPos from = plant.planting() instanceof CropPlantingStrategy.NearWater ? pos.below()
                : plant.planting() instanceof CropPlantingStrategy.Hanging ? pos.above() : null;
        return from != null && plant.matchesCropBlock(level.getBlockState(from).getBlock());
    }

    /** Hoed soil that water here would wet, in a field or not. */
    private static boolean hoedNear(ServerLevel level, BlockPos water) {
        BlockPos.MutableBlockPos soil = new BlockPos.MutableBlockPos();
        for (int dx = -FarmSoilMemory.REACH; dx <= FarmSoilMemory.REACH; dx++) {
            for (int dz = -FarmSoilMemory.REACH; dz <= FarmSoilMemory.REACH; dz++) {
                for (int dy = -1; dy <= 0; dy++) {
                    soil.setWithOffset(water, dx, dy, dz);
                    if (level.hasChunkAt(soil) && level.getBlockState(soil).is(Blocks.FARMLAND)) return true;
                }
            }
        }
        return false;
    }

    /** Exactly this tile, not "near a field": a new bed is often laid out beside an old one. */
    private boolean inKnownField(ObservationType type, BlockPos pos) {
        // Farmland is noted by its own block, everything else by the block that stands on it.
        BlockPos feet = type == ObservationType.FARMLAND ? pos.above() : pos;
        for (FarmSite site : farms.values()) {
            if (site.stackPlantable.containsKey(feet)) return true;
            if (!site.cropField && type != ObservationType.CANE) continue; // a lone hoed block is no field yet
            if (site.anchors.contains(feet) || site.anchors.contains(feet.below())
                    || site.everFarmland.contains(feet)) return true;
        }
        return false;
    }

    private void onBlockChanged(@Nullable ServerLevel placedIn, BlockPos pos) {
        for (Map.Entry<UUID, Job> entry : new ArrayList<>(assignments.entrySet())) {
            Job job = entry.getValue();
            if (job.type().isFetch()) continue; // its target is the storage door
            if (job.target().equals(pos) || job.target().below().equals(pos)
                    || pos.equals(job.fruitSpace())) release(entry.getKey());
        }
        if (placedIn != null) perennials.onBlockPlaced(placedIn, pos);
        else perennials.onBlockChanged(pos);
        // A broken composter leaves the cached list at once; a new one is
        // found on the next refresh.
        if (composters.contains(pos)) compostersAt = Long.MIN_VALUE;
        soilMemory.forgetAround(pos.getX(), pos.getY(), pos.getZ());
        markNearbySitesDirty(pos, true);
    }

    /** A farmer picked {@code count} sweet berries: it may plant that many. */
    public void onBerriesPicked(UUID farmerId, int count) {
        if (count > 0) berryPlantAllowance.merge(farmerId, count, Integer::sum);
    }

    /**
     * Whether the farmer still carries berries it picked itself. The
     * allowance never exceeds what it carries: picked berries it ate or
     * deposited cannot be made up from food it fetched later.
     */
    private boolean mayPlantBerries(NpcEntity farmer) {
        Integer allowance = berryPlantAllowance.get(farmer.getNpcId());
        if (allowance == null) return false;
        int carried = countItem(farmer.getInventory(), net.minecraft.world.item.Items.SWEET_BERRIES);
        int left = Math.min(allowance, carried);
        if (left <= 0) berryPlantAllowance.remove(farmer.getNpcId());
        else if (left < allowance) berryPlantAllowance.put(farmer.getNpcId(), left);
        return left > 0;
    }

    /** True for cocoa and sweet berries: crops {@link FarmerPerennials} looks after. */
    public static boolean isPerennialCrop(BlockState state) {
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(state.getBlock());
        return definition != null && definition.planting().perennial();
    }

    /**
     * A pod or bush grew; one outside every patch is a new patch to discover.
     * Only where the chunk scan can see it: glow berry vines deep in a cave
     * grow all the time, and each growth queued a priority scan that found
     * nothing and held back the normal scan.
     */
    public void onPerennialGrow(ServerLevel level, BlockPos pos, BlockState state) {
        if (perennials.onGrow(pos, state)) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) + 1;
        if (pos.getY() <= top && pos.getY() >= top - SURFACE_SCAN_DEPTH) discoverAt(pos);
    }

    /** A log a farmer's cocoa hangs on: lumberjacks must leave its tree standing. */
    public boolean isTendedCocoaLog(BlockPos pos) {
        return perennials.isTendedLog(pos);
    }

    @Nullable
    public net.minecraft.core.Direction podFacing(BlockPos pod) {
        return perennials.podFacing(pod);
    }

    /** Growth changes harvest work without invalidating a farmer's reservation. */
    public void onCropMatured(BlockPos pos) {
        if (!markNearbySitesDirty(pos, false)) discoverAt(pos);
    }

    /**
     * Any melon/pumpkin stem growth. A stem inside a known farm only matters
     * once it attaches (fruit placed); one outside every farm means a field
     * the round-robin scan has not reached yet, so its chunk jumps the queue.
     */
    public void onStemGrow(BlockPos pos, boolean attached) {
        if (attached) onCropMatured(pos);
        else if (farms.values().stream().noneMatch(site -> mayAffectSite(pos, site))) discoverAt(pos);
    }

    private void discoverAt(BlockPos pos) {
        priorityChunks.add(new ChunkKey(pos.getX() >> 4, pos.getZ() >> 4));
    }

    /**
     * An age crop reaching full growth changes exactly one known tile from
     * planted to mature, so that tile is updated in place rather than paying
     * for a survey of the whole field. Anything the site did not already know
     * as planted falls back to the survey.
     */
    public void onCropMatured(BlockPos pos, BlockState state) {
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(state.getBlock());
        if (definition == null || !CropDefinitionRegistry.isMature(state, definition)) {
            onCropMatured(pos);
            return;
        }
        boolean updated = false;
        for (FarmSite site : farms.values()) {
            if (!site.cropField || !site.planted.contains(pos)) continue;
            BlockPos plant = pos.immutable();
            site.mature.add(plant);
            // A look at the field under way may have passed it before.
            if (look != null && look.site == site) look.again(() -> {
                if (site.planted.contains(plant)) site.mature.add(plant);
            });
            updated = true;
        }
        if (!updated) onCropMatured(pos);
    }

    public boolean seedCraftDue(UUID farmerId, long now) {
        return now >= nextSeedCraft.getOrDefault(farmerId, 0L);
    }

    public void delaySeedCraft(UUID farmerId, long until) {
        nextSeedCraft.put(farmerId, until);
    }

    /** Returns whether any known site covers {@code pos}. */
    private boolean markNearbySitesDirty(BlockPos pos, boolean validateUnknownChange) {
        boolean found = false;
        for (FarmSite site : farms.values()) {
            if (!mayAffectSite(pos, site)) continue;
            toRead.again(site.id);
            found = true;
        }
        // Keep the old fallback for changes before the relevant site is discovered.
        if (!found && validateUnknownChange) nextValidationAt = 0L;
        return found;
    }

    /** Includes the hydration footprint and divider columns around a site's water. */
    private static boolean mayAffectSite(BlockPos pos, FarmSite site) {
        return mayAffectSite(pos, site, 8, 3);
    }

    /** @param side how far from a plant or plot still counts, up to 8 */
    private static boolean mayAffectSite(BlockPos pos, FarmSite site, int side, int height) {
        // Asked for every changed block of the village. A field's water lies within 4 of an anchor, so it is inside too.
        if (!site.box().reaches(pos, 8, 3)) return false;
        for (BlockPos anchor : site.anchors) {
            if (Math.abs(pos.getX() - anchor.getX()) <= side
                    && Math.abs(pos.getZ() - anchor.getZ()) <= side
                    && Math.abs(pos.getY() - anchor.getY()) <= height) return true;
        }
        for (BlockPos water : site.water) {
            if (Math.abs(pos.getX() - water.getX()) <= 4
                    && Math.abs(pos.getZ() - water.getZ()) <= 4
                    && Math.abs(pos.getY() - water.getY()) <= 2) return true;
        }
        return false;
    }

    public void clearAssignments() {
        reservations.clear();
        assignments.clear();
        supplyClaims.clear();
        recentHarvests.clear();
        nextSupplyCheck.clear();
        fetchedUnplanted.clear();
        refetchBlockedUntil.clear();
        restoredAwaitingFarmer.clear();
        for (FarmSite site : farms.values()) site.activeJobs.clear();
    }

    public void clear() {
        startOver();
        cropNotes.clear();
        plantNotes.clear();
    }

    /**
     * Forgets all that is read from the world, for a village whose map is drawn anew (its Town Hall's sign was moved).
     * What belongs on the plots cannot be read again and stays.
     */
    public void startOver() {
        clearAssignments();
        playerVisits.clear();
        plantVisits.clear();
        podVisits.clear();
        newGround.clear();
        changedGround.clear();
        changedChunks.clear();
        observations.clear();
        notesByChunk.sortAgain(List.of());
        farms.clear();
        toRead.clear();
        look = null;
        redraw = null;
        redrawnFor.clear();
        fieldsChanged = false;
        priorityChunks.clear();
        unseenChunks.clear();
        scanChunks.clear();
        chunkScan = null;
        soilMemory.forgetAll();
        soilMemoBuildingsSignature = Long.MIN_VALUE;
        lastMemoFullClearAt = Long.MIN_VALUE;
        failures.clear();
        retryAfter.clear();
        outOfReach.clear();
        preferredFarm.clear();
        preferredPatch.clear();
        lastOnPatch.clear();
        restoredSites.clear();
        perennials.clear();
        perennialRebuildPending = false;
        boneMealGates.clear();
        berryPlantAllowance.clear();
        storagePresence.clear();
        nextCompostCheck.clear();
        hoeTrips.clear();
        requestNotes.clear();
        helpingTillers.clear();
        tillerDuty = null;
        tillerDutyAt = Long.MIN_VALUE;
        composters = Set.of();
        compostersAt = Long.MIN_VALUE;
        foodUrgencyAt = Long.MIN_VALUE;
        scanCursor = 0;
        validationCursor = 0;
        restoredScanCursor = -1;
        nextScanAt = Long.MIN_VALUE;
        nextValidationAt = Long.MIN_VALUE;
        boundsSignature = Long.MIN_VALUE;
        shutdownSnapshot = null;
    }

    /**
     * Server shutdown clears runtime state before the world is saved. Keep
     * what {@link #saveState} would have written, including jobs that farmer
     * entities release while unloading, so the save still carries it.
     *
     * @return whether a player was still busy in a field, so the notes have changed
     */
    public boolean clearForShutdown(@Nullable ServerLevel level) {
        boolean judged = level != null && !(playerVisits.isEmpty() && plantVisits.isEmpty() && podVisits.isEmpty());
        if (judged) {
            judgeVisits(level, null, level.getGameTime(), true);
            judgePlantVisits(level, null, level.getGameTime(), true);
        }
        CompoundTag snapshot = saveState();
        clear();
        shutdownSnapshot = snapshot;
        return judged;
    }

    private void expireAssignments(VillageManager village, long now) {
        for (Map.Entry<UUID, Job> entry : new ArrayList<>(assignments.entrySet())) {
            NpcEntity npc = findFarmer(village, entry.getKey());
            Job job = entry.getValue();
            // A job restored from the save waits for its farmer to load back
            // in, instead of being dropped on the first tick after a reload.
            if (npc == null && restoredAwaitingFarmer.contains(entry.getKey())
                    && job.expiresAt() > now) continue;
            if (npc != null) restoredAwaitingFarmer.remove(entry.getKey());
            if (VillagerPause.lapsed(entry.getKey(), job.expiresAt(), now) || npc == null || !npc.isAlive() || npc.isRemoved()
                    || npc.getProfession() != Profession.FARMER
                    || !village.getLevel().hasChunkAt(job.target())) release(entry.getKey());
        }
        reservations.entrySet().removeIf(entry ->
                VillagerPause.lapsed(entry.getValue().farmerId(), entry.getValue().expiresAt(), now));
        retryAfter.entrySet().removeIf(entry -> entry.getValue() <= now);
    }

    @Nullable
    private static NpcEntity findFarmer(VillageManager village, UUID id) {
        // One map lookup, not a walk of every villager for each job each tick (same answer: ids are keys).
        VillagerModel model = village.getModel(id);
        return model != null ? model.puppet() : null;
    }

    /** The longest a change nobody reports (a mod's sprinkler, a crop that grows its own way) stays unseen, about. */
    private static final int READ_ANYWAY_TICKS = 1_200;

    private void checkOneField(ServerLevel level, VillageManager village, long now) {
        if (farms.isEmpty()) return;
        // A new room, or ground marked "Keep clear": no block changed, but what may be hoed did.
        long buildings = buildingsSignature(village);
        if (buildings != fieldsReadBesideBuildings) for (UUID field : farms.keySet()) toRead.again(field);
        fieldsReadBesideBuildings = buildings;
        List<FarmSite> values = new ArrayList<>(farms.values());
        if (validationCursor >= values.size()) validationCursor = 0;
        FarmSite site = values.get(validationCursor++);
        if (site.anchors.stream().noneMatch(level::hasChunkAt)) return;
        if (site.partlyUnread || now - site.lastValidation >= READ_ANYWAY_TICKS) toRead.again(site.id);
        else if (!site.unknown && !restoredSites.containsKey(site.id)) dropWrongJobs(level, site);
    }

    /** Whether {@code farmerId} holds a job, e.g. one restored from the save. */
    public boolean hasAssignment(UUID farmerId) {
        return assignments.containsKey(farmerId);
    }

    public FarmerHoeTrips hoeTrips() {
        return hoeTrips;
    }

    /**
     * Diary line for a request that came back empty: what the manager could
     * see, so a farmer that keeps dropping out of work leaves a reason.
     */
    public String describeNoJob(ServerLevel level, VillageManager village, NpcEntity farmer) {
        FarmerSettings settings = FarmerSettings.of(farmer);
        long now = level.getGameTime();
        boolean shears = hasHarvestTool(farmer.getInventory(), settings, HarvestTool.SHEARS);
        boolean axe = hasHarvestTool(farmer.getInventory(), settings, HarvestTool.AXE);
        int fruits = 0, fruitsFree = 0, fruitsAllowed = 0, stems = 0, mature = 0, tilled = 0;
        for (FarmSite site : farms.values()) {
            for (BlockPos pos : site.planted) {
                CropDefinition d = CropDefinitionRegistry.byCropBlock(level.getBlockState(pos).getBlock());
                if (d != null && d.maturity() instanceof CropMaturity.AttachedFruit) stems++;
            }
            for (BlockPos fruit : site.fruits) {
                fruits++;
                if (available(fruit, now)) fruitsFree++;
                CropDefinition d = FarmSiteSurvey.fruitDefinitionFor(level.getBlockState(fruit).getBlock());
                if (d != null && cropAllowed(settings, d)) fruitsAllowed++;
            }
            mature += site.mature.size();
            tilled += site.tilled.size();
        }
        long stemObservations = observations.values().stream()
                .filter(o -> o.type() == ObservationType.STEM).count();
        StringBuilder sites = new StringBuilder();
        for (FarmSite site : farms.values()) {
            BlockPos anchor = site.anchors.stream().min(FarmSiteSurvey.POSITION_ORDER).orElse(null);
            sites.append(' ').append(anchor == null ? "?" : anchor.toShortString())
                    .append(site.cropField ? "" : "(notField)");
        }
        return "FARM no job: farms=" + farms.size() + " stems=" + stems + " fruits=" + fruits
                + " (free=" + fruitsFree + " allowed=" + fruitsAllowed + ") axe=" + axe + " shears=" + shears
                + (!axe && fruits > 0 ? " [ripe melons/pumpkins wait: no axe]" : "")
                + (!shears && perennials.ripeNeeding(HarvestTool.SHEARS) > 0
                    ? " [" + perennials.ripeNeeding(HarvestTool.SHEARS) + " ripe berries/pods/glow berries wait: no shears]" : "")
                + " mature=" + mature + " emptyFarmland=" + tilled
                + " | stemsSeenByScan=" + stemObservations + " scan=" + scanCursor + "/" + scanChunks.size()
                + " queued=" + priorityChunks.size() + " | sites:" + sites
                + " | " + perennials.describe()
                + " leftToSpecialists=" + leftToSpecialists(village, settings, now)
                + " | planting=" + (settings.turnOffPlanting() ? "off" : "on")
                + " harvesting=" + (settings.turnOffHarvesting() ? "off" : "on")
                + " tilling=" + (settings.tilling() ? "on" : "off")
                + (settings.tillsForVillage() ? " tillsFor=" + describeVillagePlanting(level, village, now)
                    : tillerDuty(level, village, now).tillers() > 0
                        ? " leftToTiller=" + !tillsNow(level, village, farmer, settings, now)
                            + " toTill=" + tillerDuty(level, village, now).toTill() : "")
                + " boneMeal=" + (settings.boneMealOnly() ? "only " : "") + (settings.useBoneMeal() ? "on" : "off")
                + " carried=" + FarmerBoneMeal.carried(farmer.getInventory())
                + " compost=" + (settings.compost() ? "on" : "off") + " composters=" + composters.size()
                + skippedCounts(level, farmer, settings, now);
    }

    /**
     * Why the ripe crops and empty plots were no job, counted by the picker's own rules
     * (docs/features/farmer/2026-12-04-farmer-empty-work-sessions.plan.md round 1). Diary only.
     */
    private String skippedCounts(ServerLevel level, NpcEntity farmer, FarmerSettings settings, long now) {
        int[] ripe = new int[6];
        int[] empty = new int[6];
        int[] bare = new int[6];
        Set<UUID> holders = new HashSet<>();
        int heldPastTime = 0;
        for (FarmSite site : farms.values()) {
            for (BlockPos tile : site.mature) {
                CropDefinition d = level.hasChunkAt(tile) ? CropDefinitionRegistry.byCropBlock(level.getBlockState(tile).getBlock()) : null;
                int why = !level.hasChunkAt(tile) ? 5
                        : d == null || !cropAllowed(settings, d) ? 4
                        : d.representativePlantingItem().isEmpty() ? 3 : skipKind(tile, farmer, now, holders);
                ripe[why]++;
            }
            PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
            for (PlotWork.Kind kind : PlotWork.Kind.values()) {
                int[] counts = kind == PlotWork.Kind.SOW ? empty : bare;
                work.visit(kind, crop -> true, tile -> ++counts[!level.hasChunkAt(tile) ? 5 : skipKind(tile, farmer, now, holders)] > 0);
            }
        }
        for (Reservation reservation : reservations.values()) {
            if (reservation.expiresAt() <= now) heldPastTime++;
        }
        return " | ripe free=" + ripe[0] + " taken=" + ripe[1] + " waiting=" + ripe[2] + " noItem=" + ripe[3]
                + " notAllowed=" + ripe[4] + " unloaded=" + ripe[5]
                + " | emptyPlots free=" + empty[0] + " taken=" + empty[1] + " waiting=" + empty[2] + " unloaded=" + empty[5]
                + " | bareSoil free=" + bare[0] + " taken=" + bare[1] + " waiting=" + bare[2]
                + " canTill=" + canTill(settings, farmer.getInventory())
                + " | claims=" + reservations.size() + " by " + holders.size() + " farmer(s), pastTime=" + heldPastTime
                + " retryWaits=" + retryAfter.size();
    }

    /** 0 free, 1 claimed by another farmer (noted in {@code holders}), 2 waiting after failed walks or a busy stand. */
    private int skipKind(BlockPos tile, NpcEntity farmer, long now, Set<UUID> holders) {
        Reservation reservation = reservations.get(tile.asLong());
        if (reservation != null && !VillagerPause.lapsed(reservation.farmerId(), reservation.expiresAt(), now)) {
            holders.add(reservation.farmerId());
            return 1;
        }
        return retryAfter.getOrDefault(tile.asLong(), 0L) > now ? 2 : 0;
    }

    /**
     * The irrigation water of every known farm, as last surveyed: where a
     * farmer fills a bucket for a cauldron first.
     */
    public List<BlockPos> waterPositions() {
        List<BlockPos> out = new ArrayList<>();
        for (FarmSite site : farms.values()) out.addAll(site.water);
        return out;
    }

    public boolean hasWork(ServerLevel level, VillageManager village, NpcEntity farmer) {
        if (farmer.getProfession() != Profession.FARMER) return false;
        FarmerSettings settings = FarmerSettings.of(farmer);
        if (!settings.works()) return false;
        Job assignment = assignments.get(farmer.getNpcId());
        if (assignment != null && assignment.expiresAt() > level.getGameTime()) return true;
        // Its last request came back empty: no field work for a minute, the same wait every spot
        // it skipped got. A free spot with no place to stand (a sealed field) is something this
        // check cannot see, and the farmer started, found nothing and left every ~20 s.
        if (inNoJobWait(farmer.getNpcId(), level.getGameTime())) return false;
        if (settings.boneMealOnly()) return boneMealOnlyHasWork(level, village, farmer, settings);
        if (farms.isEmpty() && perennials.isEmpty()) return false;
        // Only work requestJob can really hand out. A ripe crop set to Leave,
        // or empty farmland with no seed to plant, started sessions that
        // found nothing and quit at once, over and over, and kept the farmer
        // from refilling cauldrons (its fallback work when it has none).
        // The same for bare soil without a hoe, with Tilling off, or left to a
        // tiller that keeps up: requestJob never tills then.
        long now = level.getGameTime();
        boolean planting = !settings.turnOffPlanting();
        boolean canTill = tillsNow(level, village, farmer, settings, now);
        // A tiller: the soil requestJob would hand it, judged by the village's planters.
        if (canTill && settings.tillsForVillage()
                && villageTillingWaiting(level, village, farmer, settings, now)) return true;
        SowableCrops<CropDefinition> sowable = sowableCrops(level, village, farmer, settings, now);
        // Only plots the job picker would hand out: not another farmer's, not in a wait
        // after failed walks (docs/features/farmer/2026-12-04-farmer-empty-work-sessions.plan.md).
        Predicate<BlockPos> free = tile -> available(tile, now);
        boolean newGround = false;
        for (FarmSite site : farms.values()) {
            boolean[] ripe = {false};
            visitRipe(level, village.getGraph(), farmer, settings, site, now, found -> !(ripe[0] = true));
            if (ripe[0]) return true;
            if (!planting) continue;
            PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
            if (work.count(PlotWork.Kind.SOW, sowable::plotWaits, free, 1) > 0) return true;
            if (!canTill) continue;
            if (work.count(PlotWork.Kind.HOE_AGAIN, sowable::plotWaits, free, 1) > 0) return true;
            newGround = newGround || work.count(PlotWork.Kind.HOE_NEW,
                    crop -> newGroundWaits(level, village, farmer, settings, crop, now), free, 1) > 0;
        }
        // No field grows while a plot waits anywhere, be it one somebody else is on his way to.
        if (newGround && farms.values().stream()
                .allMatch(site -> waitingPlots(level, village.getGraph(), site, settings, sowable, now) == 0)) return true;
        if (perennials.hasWork(settings, farmer.getInventory(), target -> available(target, now),
                mayPlantBerries(farmer), leftToSpecialists(village, settings, now))) return true;
        if (planting && plantsToFetch(level, village, farmer, settings, now)) return true;
        if (boneMealWorkDue(level, village, farmer, settings, now)) return true;
        return settings.compost() && level.getGameTime() >= nextCompostCheck.getOrDefault(
                farmer.getNpcId(), Long.MIN_VALUE) && compostWorkAvailable(level, village);
    }

    /**
     * Why {@link #hasWork} said no, for the villager screen (round 6 and round F of
     * docs/features/village-life/2026-12-04-why-not-working-every-job.plan.md). Asked only after
     * it said no; reads, never changes anything. Gold reasons the player can fix come first, then
     * grey ones (a task switched off, crops growing). NONE when there is nothing to say.
     */
    public WorkReason whyNoWork(ServerLevel level, VillageManager village, NpcEntity farmer) {
        whySeed = null;
        FarmerSettings settings = FarmerSettings.of(farmer);
        if (!settings.works()) return WorkReason.WORK_SWITCHED_OFF;
        long now = level.getGameTime();
        if (settings.boneMealOnly()) {
            // Crops to feed, but no bone meal or bones carried or stored.
            if (!settings.useBoneMeal() || boneMealTarget(level, village, farmer, settings, now) == null) {
                return WorkReason.NONE;
            }
            InventoryManager inventory = farmer.getInventory();
            boolean supplied = FarmerBoneMeal.carried(inventory) > 0
                    || countItem(inventory, net.minecraft.world.item.Items.BONE) > 0
                    || storageHas(level, village, net.minecraft.world.item.Items.BONE_MEAL, now)
                    || storageHas(level, village, net.minecraft.world.item.Items.BONE, now);
            return supplied ? WorkReason.NONE : WorkReason.NEEDS_BONE_MEAL;
        }
        if (farms.isEmpty() && perennials.isEmpty()) return WorkReason.NO_FARMLAND;
        // Its last try found work it had no place to stand by (empty-sessions plan round 3).
        NoJobWait wait = noJobWaits.get(farmer.getNpcId());
        if (wait != null && now < wait.until() && wait.noStand()) return WorkReason.WORK_UNREACHABLE;
        // Ripe plants only a tool can pick, and the tool is missing (hasWork would have gone for one it can get).
        InventoryManager inventory = farmer.getInventory();
        if (hasRipeNeeding(HarvestTool.AXE) && !hasHarvestTool(inventory, settings, HarvestTool.AXE)
                && wantsHarvestTool(farmer, HarvestTool.AXE)) return WorkReason.NEEDS_AXE;
        if (hasRipeNeeding(HarvestTool.SHEARS) && !hasHarvestTool(inventory, settings, HarvestTool.SHEARS)
                && wantsHarvestTool(farmer, HarvestTool.SHEARS)) return WorkReason.NEEDS_SHEARS;
        boolean planting = !settings.turnOffPlanting();
        Map<CropDefinition, Boolean> seeds = new HashMap<>();
        boolean emptyNoSeed = false, bareWithSeed = false, bareNoSeed = false, emptyFarmland = false;
        boolean ripe = false, growing = false;
        for (FarmSite site : farms.values()) {
            if (!site.mature.isEmpty()) ripe = true;
            if (!site.planted.isEmpty()) growing = true;
            if (!site.tilled.isEmpty()) emptyFarmland = true;
            if (!planting) continue;
            PlotWork<BlockPos, CropDefinition> work = work(level, site, now);
            for (CropDefinition crop : work.crops(PlotWork.Kind.SOW)) {
                if (emptyNoSeed) break;
                if (Boolean.FALSE.equals(seedFor(level, village, farmer, settings, crop, seeds))) emptyNoSeed = true;
            }
            if (!settings.tilling()) continue;
            for (PlotWork.Kind bare : List.of(PlotWork.Kind.HOE_AGAIN, PlotWork.Kind.HOE_NEW)) {
                for (CropDefinition crop : work.crops(bare)) {
                    if (bareWithSeed && bareNoSeed) break;
                    Boolean seed = seedFor(level, village, farmer, settings, crop, seeds);
                    if (Boolean.TRUE.equals(seed)) bareWithSeed = true;
                    else if (seed != null) bareNoSeed = true;
                }
            }
        }
        // Bare soil it has seeds for: only the hoe is missing (unless a tiller keeps up for it).
        if (bareWithSeed && FarmerHoeUtils.findUsableHoeSlot(inventory, settings) < 0
                && (settings.tillsForVillage() || !tillerDuty(level, village, now).keepsUp())) {
            return WorkReason.NEEDS_HOE;
        }
        if (emptyNoSeed || bareNoSeed) {
            whySeed = oneMissingSeed(seeds);
            return WorkReason.NEEDS_SEEDS;
        }
        if (ripeAllTaken(level, farmer, settings, now)) return WorkReason.WORK_TAKEN;
        for (HarvestTool tool : HarvestTool.values()) {
            if (perennials.ripeNeeding(tool) > 0) ripe = true;
        }
        // Grey: work waits, but the player switched that task off. A tiller leaves sowing to the planters on purpose.
        if (settings.turnOffHarvesting() && ripe) return WorkReason.TASK_SWITCHED_OFF;
        if (!planting && !settings.tillsForVillage() && emptyFarmland) return WorkReason.TASK_SWITCHED_OFF;
        if (growing || !perennials.isEmpty()) return WorkReason.CROPS_GROWING;
        return WorkReason.NONE;
    }

    /**
     * Ripe crops it may harvest wait, and every one is claimed by another farmer (none free, none
     * in a wait after failed walks): "Others have it covered" (empty-sessions plan round 3).
     */
    private boolean ripeAllTaken(ServerLevel level, NpcEntity farmer, FarmerSettings settings, long now) {
        if (settings.turnOffHarvesting()) return false;
        Set<UUID> holders = new HashSet<>();
        boolean taken = false;
        for (FarmSite site : farms.values()) {
            for (BlockPos tile : site.mature) {
                if (!level.hasChunkAt(tile)) continue;
                CropDefinition crop = CropDefinitionRegistry.byCropBlock(level.getBlockState(tile).getBlock());
                if (crop == null || !cropAllowed(settings, crop)) continue;
                int kind = skipKind(tile, farmer, now, holders);
                if (kind != 1) return false;
                taken = true;
            }
        }
        return taken && !holders.contains(farmer.getNpcId());
    }

    /** The seed {@link #whyNoWork} found missing when only one kind is (round E), else null. Server thread only. */
    @Nullable private Item whySeed;

    @Nullable public Item whySeed() {
        return whySeed;
    }

    /** The planting item of the one crop with no seed, or null when none or several lack one. */
    @Nullable
    private static Item oneMissingSeed(Map<CropDefinition, Boolean> seeds) {
        Item found = null;
        for (Map.Entry<CropDefinition, Boolean> entry : seeds.entrySet()) {
            if (entry.getValue()) continue;
            Item seed = entry.getKey().representativePlantingItem().orElse(null);
            if (seed == null) continue;
            if (found != null && found != seed) return null;
            found = seed;
        }
        return found;
    }

    /**
     * Whether a seed for this crop (null: for any) is in the pack or storage, or fruit to make one from (even
     * while the seed making waits its turn): null when no crop it may plant fits (the player's own choice),
     * else true or false. Answers kept per crop in {@code seeds}.
     */
    @Nullable
    private Boolean seedFor(ServerLevel level, VillageManager village, NpcEntity farmer, FarmerSettings settings,
                            @Nullable CropDefinition crop, Map<CropDefinition, Boolean> seeds) {
        if (crop != null) {
            if (!plantAllowed(settings, crop)) return null;
            return seeds.computeIfAbsent(crop, c -> hasSeedOrFruit(level, village, farmer, c));
        }
        Boolean any = null;
        for (CropDefinition blank : CropDefinitionRegistry.all()) {
            if (!CropDefinitionRegistry.spreads(blank) || !plantAllowed(settings, blank)) continue;
            if (seeds.computeIfAbsent(blank, c -> hasSeedOrFruit(level, village, farmer, c))) return true;
            any = false;
        }
        return any;
    }

    /** {@link #hasPlantingSupply} without the seed-making wait: fruit to make seeds from counts at any time. */
    private boolean hasSeedOrFruit(ServerLevel level, VillageManager village, NpcEntity farmer, CropDefinition crop) {
        Item seed = crop.representativePlantingItem().orElse(null);
        if (seed == null) return false;
        long now = level.getGameTime();
        InventoryManager inventory = farmer.getInventory();
        if (inventory.contains(seed) || storageHas(level, village, seed, now) && freeToTake(level, village, seed) > 0) return true;
        Item fruit = FarmerSeedCrafting.fruitFor(seed);
        return fruit != null && (inventory.contains(fruit)
                || storageHas(level, village, fruit, now) && freeToTake(level, village, fruit) > 0);
    }

    /**
     * Whether cane, wart or cocoa beans wait in the storage, or in the farmer's own pack, for an empty spot of theirs.
     * {@link #supplyJob} always knew those spots; without this a row cut down whole was never planted again, unless
     * something else had the farmer at work with the plant in the pack.
     */
    private boolean plantsToFetch(ServerLevel level, VillageManager village, NpcEntity farmer, FarmerSettings settings, long now) {
        for (FarmSite site : farms.values()) {
            for (Map.Entry<BlockPos, CropDefinition> spot : site.stackPlantable.entrySet()) {
                Item plant = spot.getValue().representativePlantingItem().orElse(null);
                if (plant == null || !settings.shouldPlant(plant) || !canGetPlant(level, village, farmer, plant, now)) break;
                if (caneSpotWorkable(level, village.getGraph(), spot.getKey(), now)) return true;
            }
        }
        for (Item plant : perennials.plantingNeed(settings, spot -> available(spot, now)).keySet()) {
            // What is carried already was judged spot by spot, by perennials.hasWork.
            if (!farmer.getInventory().contains(plant) && canGetPlant(level, village, farmer, plant, now)) return true;
        }
        return false;
    }

    private boolean canGetPlant(ServerLevel level, VillageManager village, NpcEntity farmer, Item plant, long now) {
        return farmer.getInventory().contains(plant)
                || !refetchBlocked(farmer.getNpcId(), plant, now) && canFetch(level, village, farmer, plant, now);
    }

    /**
     * Something to plant {@code crop} with: its seed carried or in storage,
     * or, for melon and pumpkin, fruit to make seeds from when that is due.
     */
    private boolean hasPlantingSupply(ServerLevel level, VillageManager village, NpcEntity farmer,
                                      CropDefinition crop, long now) {
        Item seed = crop.representativePlantingItem().orElse(null);
        if (seed == null) return false;
        InventoryManager inventory = farmer.getInventory();
        // Fetched in vain a moment ago: he will not go for it again yet.
        if (inventory.contains(seed) || !refetchBlocked(farmer.getNpcId(), seed, now)
                && canFetch(level, village, farmer, seed, now)) return true;
        Item fruit = FarmerSeedCrafting.fruitFor(seed);
        // Seeds are made only while no storage holds one, be it one he cannot get at.
        return fruit != null && seedCraftDue(farmer.getNpcId(), now) && !storageHas(level, village, seed, now)
                && (inventory.contains(fruit)
                    || storageHas(level, village, fruit, now) && freeToTake(level, village, fruit) > 0);
    }

    /**
     * Whether requestJob would hoe ground for {@code crop} (null: any crop): seed carried, or one {@link #newGroundSupplyJob} goes for.
     * No seed is made of a fruit for it, and ground without a crop wants one in the pack.
     */
    private boolean newGroundWaits(ServerLevel level, VillageManager village, NpcEntity farmer, FarmerSettings settings,
                                   @Nullable CropDefinition crop, long now) {
        if (crop != null) {
            Item seed = crop.representativePlantingItem().orElse(null);
            return seed != null && plantAllowed(settings, crop) && canGetPlant(level, village, farmer, seed, now);
        }
        return CropDefinitionRegistry.all().stream().anyMatch(any -> CropDefinitionRegistry.spreads(any)
                && plantable(any, settings, farmer.getInventory()));
    }

    /** The chests with an item, by the door of their storage. */
    private record StoragePresence(Map<BlockPos, List<BlockPos>> chests, long at) {}

    /** Where each item lies, re-read at most every 10 s per item for all farmers. */
    private final Map<Item, StoragePresence> storagePresence = new HashMap<>();
    private static final int STORAGE_PRESENCE_TICKS = 200;

    private Map<BlockPos, List<BlockPos>> storedAt(ServerLevel level, VillageManager village, Item item, long now) {
        StoragePresence cached = storagePresence.get(item);
        if (cached != null && now - cached.at() >= 0 && now - cached.at() < STORAGE_PRESENCE_TICKS) return cached.chests();
        Map<BlockPos, List<BlockPos>> chests = new LinkedHashMap<>();
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid() || storage.getFunctionalBlocks().isEmpty()) continue;
            List<BlockPos> found = storage.findChestsWithItem(level, new ItemStack(item));
            if (!found.isEmpty()) chests.put(storage.getDoorPos(), found);
        }
        storagePresence.put(item, new StoragePresence(chests, now));
        return chests;
    }

    /** Whether any storage holds {@code item}, whoever can get at it. */
    private boolean storageHas(ServerLevel level, VillageManager village, Item item, long now) {
        return !storedAt(level, village, item, now).isEmpty();
    }

    /**
     * Whether {@link #supplySource} would send this farmer for {@code item}. After a failed walk a farmer leaves the
     * chest alone for three minutes, and nobody is sent to that storage for one: with {@link #storageHas} he came to
     * the field again and again meanwhile, and was handed nothing.
     */
    private boolean canFetch(ServerLevel level, VillageManager village, NpcEntity farmer, Item item, long now) {
        for (Map.Entry<BlockPos, List<BlockPos>> storage : storedAt(level, village, item, now).entrySet()) {
            if (available(storage.getKey(), now) && reachesOne(village, farmer, storage.getValue(), now)) {
                return freeToTake(level, village, item) > 0;
            }
        }
        return false;
    }

    /**
     * How many of {@code item} the Stock tab leaves for a farmer to take, by the same rule as the walk to the chest. A potato held back
     * for a dish sent him there once a minute, and no other seed was fetched meanwhile.
     */
    static int freeToTake(ServerLevel level, VillageManager village, Item item) {
        return StockReserves.get(level.getServer()).free(village, level, item);
    }

    /** False when this farmer gave up on every one of these chests a moment ago. */
    private static boolean reachesOne(VillageManager village, NpcEntity farmer, List<BlockPos> chests, long now) {
        VillagerModel model = village.getModel(farmer.getNpcId());
        VillagerBrain brain = model == null || model.puppet() != farmer ? null : model.brain();
        return chests.stream().anyMatch(chest -> brain == null || !brain.isChestUnreachable(chest, now));
    }

    private boolean compostAvailable;
    private long compostAvailableAt = Long.MIN_VALUE;

    /**
     * Whether any composter could use a visit: one ready to empty, or one
     * with room while storage holds scraps to spare. Shared by every farmer
     * and re-read at most every half minute, since it reads all the chests.
     */
    private boolean compostWorkAvailable(ServerLevel level, VillageManager village) {
        long now = level.getGameTime();
        if (compostAvailableAt != Long.MIN_VALUE && now - compostAvailableAt < COMPOST_CHECK_TICKS) {
            return compostAvailable;
        }
        compostAvailableAt = now;
        compostAvailable = false;
        boolean room = false;
        for (BlockPos composter : composters(level, village, now)) {
            if (!level.hasChunkAt(composter)) continue;
            int fill = FarmerCompost.fill(level.getBlockState(composter));
            if (fill == ComposterBlock.READY && !FarmerCompost.hopperBelow(level, composter)) {
                compostAvailable = true;
                return true;
            }
            room |= fill >= 0 && fill < ComposterBlock.MAX_LEVEL;
        }
        compostAvailable = room && FarmerCompost.pickSurplus(level, village, supplyClaims) != null;
        return compostAvailable;
    }

    /**
     * Something to bone meal, and bone meal to do it with: carried, in
     * storage, as bones, or a composter to make it in.
     */
    private boolean boneMealOnlyHasWork(ServerLevel level, VillageManager village, NpcEntity farmer,
                                        FarmerSettings settings) {
        long now = level.getGameTime();
        if (!settings.useBoneMeal()) {
            // Fertilizing is off too: composting is all that is left, and when that is
            // off as well there is no work, so no empty sessions start.
            return settings.compost()
                    && now >= nextCompostCheck.getOrDefault(farmer.getNpcId(), Long.MIN_VALUE)
                    && compostWorkAvailable(level, village);
        }
        if (boneMealTarget(level, village, farmer, settings, now) == null) return false;
        InventoryManager inventory = farmer.getInventory();
        if (FarmerBoneMeal.carried(inventory) > 0 || countItem(inventory, net.minecraft.world.item.Items.BONE) > 0) {
            return true;
        }
        if (supplySource(level, village, farmer, net.minecraft.world.item.Items.BONE_MEAL, now) != null
                || supplySource(level, village, farmer, net.minecraft.world.item.Items.BONE, now) != null) {
            return true;
        }
        // Only real composting work: any composter at all started a session
        // that found nothing to do, every time the 10 s compost check came round.
        return settings.compost()
                && now >= nextCompostCheck.getOrDefault(farmer.getNpcId(), Long.MIN_VALUE)
                && compostWorkAvailable(level, village);
    }

    /**
     * What the away calculator ({@code economy/away/AwayFarm}) reads of
     * the farms: copies, from what is saved and what the latest scans saw.
     *
     * @param tiles       crop tiles (the crop's own cell, soil below): farmland ever tilled, crops and stems
     *                    seen; the cells kept empty for fruit are left out
     * @param crops       the crop last grown on a tile, for tiles empty now
     * @param fruitSpaces melon and pumpkin stem to the cell its fruit grows in
     * @param cane        every sugar cane block the scans saw (bases have no cane below)
     * @param berries     sweet berry bushes the scans saw
     * @param glowBerries glow berry vines the scans saw
     * @param wart        nether wart the scans saw, and the bare spots of its patches
     * @param bareWart    those of them farmers may plant when nothing stands there
     * @param pods        cocoa spots a farmer can reach, with the face of the log each hangs from
     */
    public record AwayField(Set<BlockPos> tiles, Map<BlockPos, CropDefinition> crops,
                            Map<BlockPos, BlockPos> fruitSpaces, Set<BlockPos> cane, Set<BlockPos> berries,
                            Set<BlockPos> glowBerries, Set<BlockPos> wart, Set<BlockPos> bareWart,
                            Map<BlockPos, Direction> pods) {}

    public AwayField awayField(VillageManager village) {
        Set<BlockPos> tiles = new LinkedHashSet<>();
        Map<BlockPos, CropDefinition> crops = new HashMap<>();
        Map<BlockPos, BlockPos> fruitSpaces = new LinkedHashMap<>();
        Set<BlockPos> keptForFruit = new HashSet<>(), waiting = new HashSet<>();
        for (FarmSite site : farms.values()) {
            waiting.addAll(site.waiting);
            tiles.addAll(site.everFarmland);
            tiles.addAll(site.tilled);
            tiles.addAll(site.planted);
            tiles.addAll(site.mature);
            tiles.addAll(site.inferredCrop.keySet());
            tiles.addAll(site.fruitSpaces.keySet());
            crops.putAll(site.inferredCrop);
            fruitSpaces.putAll(site.fruitSpaces);
            keptForFruit.addAll(site.heldSoil);
            keptForFruit.addAll(site.fruitSpaces.values());
        }
        tiles.removeAll(keptForFruit);
        // What the farmers leave alone when somebody is there: ground walled off since, and past the border.
        for (FarmSite site : farms.values()) tiles.removeAll(site.walledOff);
        AABB border = village.borderBounds();
        if (border != null) tiles.removeIf(tile -> !inside(border, tile));
        // Plots a player wants empty; what stands on one all the same is cut like any other.
        tiles.removeIf(tile -> (waiting.contains(tile) || cropNotes.staysEmpty(tile.asLong()))
                && farms.values().stream().noneMatch(site -> site.planted.contains(tile)));
        Set<BlockPos> cane = new LinkedHashSet<>();
        Set<BlockPos> berries = new LinkedHashSet<>();
        Set<BlockPos> glowBerries = new LinkedHashSet<>();
        Set<BlockPos> bareWart = perennials.awayWartSpots();
        Set<BlockPos> wart = new LinkedHashSet<>(bareWart);
        for (Observation observation : observations.values()) {
            switch (observation.type()) {
                case CANE -> cane.add(observation.pos());
                case BERRY -> berries.add(observation.pos());
                case GLOW_BERRY -> glowBerries.add(observation.pos());
                case WART -> wart.add(observation.pos());
                default -> { }
            }
        }
        wart.removeAll(perennials.wartOutOfReach());
        wart.removeIf(spot -> plantNotes.staysEmpty(spot.asLong()));
        return new AwayField(tiles, crops, fruitSpaces, cane, berries, glowBerries, wart, bareWart,
                perennials.awayPods());
    }

    /**
     * One field or patch as the village map and the druids read it. These are the live sets, not copies: read them at
     * once and keep none of them. {@code stacks} are the lowest blocks of stacked crops (sugar cane).
     */
    public record FieldLook(UUID id, Set<BlockPos> tilled, Set<BlockPos> planted, Set<BlockPos> mature,
                            Set<BlockPos> watered, Set<BlockPos> stacks,
                            Map<BlockPos, CropDefinition> grown, Map<BlockPos, CropDefinition> meant,
                            Set<UUID> workers) {}

    /** The field this block of soil belongs to now, or null when it is no field any more. */
    @Nullable
    public UUID fieldAt(@Nullable BlockPos soil) {
        if (soil == null) return null;
        for (FarmSite site : farms.values()) {
            if (site.planted.contains(soil) || site.tilled.contains(soil)) return site.id;
        }
        // Trampled or being dug: still the ground of its field.
        for (FarmSite site : farms.values()) if (site.everFarmland.contains(soil)) return site.id;
        return null;
    }

    /** A block of soil that stands for this field: the one nearest to {@code near}; null when there is no such field. */
    @Nullable
    public BlockPos soilOf(UUID field, int nearX, int nearZ) {
        FarmSite site = farms.get(field);
        if (site == null) return null;
        BlockPos best = null;
        long bestDist = Long.MAX_VALUE;
        for (Set<BlockPos> soil : List.of(site.planted, site.tilled)) {
            for (BlockPos pos : soil) {
                long dx = pos.getX() - nearX, dz = pos.getZ() - nearZ;
                if (dx * dx + dz * dz < bestDist) {
                    bestDist = dx * dx + dz * dz;
                    best = pos;
                }
            }
        }
        return best;
    }

    public boolean hasFields() {
        return !farms.isEmpty();
    }

    /** Shows every field and patch to {@code reader},
 without copying anything ({@link #snapshots} copies it all). */
    public void lookAtFields(java.util.function.Consumer<FieldLook> reader) {
        fieldLooks().forEach(reader);
    }

    /** {@link #lookAtFields} as a list, for a loop that ends early. */
    public List<FieldLook> fieldLooks() {
        List<FieldLook> looks = new ArrayList<>(farms.size());
        for (FarmSite site : farms.values()) {
            looks.add(new FieldLook(site.id, site.tilled, site.planted, site.mature, site.hydration,
                    site.stackBases.keySet(), site.lastGrown, site.inferredCrop, site.activeJobs.keySet()));
        }
        return looks;
    }

    public Collection<FarmSnapshot> snapshots() {
        List<FarmSnapshot> result = new ArrayList<>();
        for (FarmSite site : farms.values()) {
            Map.Entry<UUID, Job> active = site.activeJobs.entrySet().stream().findFirst().orElse(null);
            result.add(new FarmSnapshot(site.id, Set.copyOf(site.water), Set.copyOf(site.hydration),
                    Set.copyOf(site.tillable), Set.copyOf(site.tilled), Set.copyOf(site.planted),
                    Set.copyOf(site.mature), Set.copyOf(site.blocked), Map.copyOf(site.fruitSpaces),
                    active != null ? active.getKey() : null, active != null ? active.getValue() : null,
                    site.lastScan, site.lastValidation, site.lastActivity));
        }
        return List.copyOf(result);
    }

    // =========================================================================
    // Persistence
    // =========================================================================

    private static final String TAG_OBSERVED_POS = "observedPos";
    private static final String TAG_OBSERVED_TYPE = "observedType";
    private static final String TAG_OBSERVED_AT = "observedAt";
    private static final String TAG_FARMS = "farms";
    private static final String TAG_ID = "id";
    private static final String TAG_CROP_FIELD = "cropField";
    private static final String TAG_ANCHORS = "anchors";
    private static final String TAG_WATER = "water";
    private static final String TAG_FRUITS = "fruits";
    private static final String TAG_EVER_FARMLAND = "everFarmland";
    private static final String TAG_WALLED_OFF = "walledOff";
    private static final String TAG_FRUIT_STEMS = "fruitStems";
    private static final String TAG_FRUIT_SPACES = "fruitSpaces";
    private static final String TAG_INFERRED_CROPS = "inferredCrops";
    private static final String TAG_LAST_GROWN = "lastGrown";
    private static final String TAG_CROP = "crop";
    private static final String TAG_TILES = "tiles";
    private static final String TAG_LAST_SCAN = "lastScan";
    private static final String TAG_LAST_VALIDATION = "lastValidation";
    private static final String TAG_LAST_ACTIVITY = "lastActivity";
    private static final String TAG_ASSIGNMENTS = "assignments";
    private static final String TAG_FARMER = "farmer";
    private static final String TAG_FARM = "farm";
    private static final String TAG_TYPE = "type";
    private static final String TAG_TARGET = "target";
    private static final String TAG_STAND = "stand";
    private static final String TAG_FRUIT_SPACE = "fruitSpace";
    private static final String TAG_ITEM = "item";
    private static final String TAG_SUPPLY_AMOUNT = "supplyAmount";
    private static final String TAG_ORDINARY = "ordinaryFieldJob";
    private static final String TAG_EXPIRES_AT = "expiresAt";
    private static final String TAG_PREFERRED = "preferredFarms";
    private static final String TAG_RESTORATIONS = "restorations";
    private static final String TAG_FAILURE_POS = "failurePos";
    private static final String TAG_FAILURE_COUNT = "failureCount";
    private static final String TAG_RETRY_POS = "retryPos";
    private static final String TAG_RETRY_AT = "retryAt";
    private static final String TAG_SCAN_CURSOR = "scanCursor";
    private static final String TAG_VALIDATION_CURSOR = "validationCursor";
    private static final String TAG_PERENNIALS = "perennials";
    private static final String TAG_NOTES = "cropNotes";
    private static final String TAG_PLANT_NOTES = "plantNotes";
    private static final String TAG_CROPS = "crops";
    private static final String TAG_SPOTS = "spots";
    private static final String TAG_SAYS = "says";
    private static final String TAG_LEFT_ALONE = "leftAlone";
    /** Plots a player hoed in the last three days, and the first tick of the visit each belongs to. */
    private static final String TAG_HOED = "hoed", TAG_HOED_AT = "hoedAt", TAG_FARMERS_OWN = "farmersOwn";
    /** The new bed that got the crops of a field taken away. */
    private static final String TAG_LAID_ON = "laidOn";
    private static final String TAG_TAKEN_AWAY = "takenAway";
    private static final String TAG_AT = "at";

    /**
     * Everything needed to continue after a reload exactly where the farms
     * left off: discovered tiles, each farm's memory (reverted farmland,
     * intended crops, what last grew on each tile, fruit slots), what belongs
     * on each plot, and each farmer's in-progress job. The farms' own memory
     * stays whole beside the notes: after loading, the fields are known from
     * it before anything is read, and an older version still finds them.
     */
    public CompoundTag saveState() {
        if (shutdownSnapshot != null) return shutdownSnapshot.copy();
        CompoundTag tag = new CompoundTag();
        long[] observedPos = new long[observations.size()];
        byte[] observedType = new byte[observations.size()];
        long[] observedAt = new long[observations.size()];
        int index = 0;
        for (Observation observation : observations.values()) {
            observedPos[index] = observation.pos().asLong();
            observedType[index] = (byte) observation.type().ordinal();
            observedAt[index] = observation.seenAt();
            index++;
        }
        tag.putLongArray(TAG_OBSERVED_POS, observedPos);
        tag.putByteArray(TAG_OBSERVED_TYPE, observedType);
        tag.putLongArray(TAG_OBSERVED_AT, observedAt);

        ListTag farmsTag = new ListTag();
        for (FarmSite site : farms.values()) farmsTag.add(writeSite(site));
        tag.put(TAG_FARMS, farmsTag);
        tag.put(TAG_NOTES, writeNotes(cropNotes.save()));
        tag.put(TAG_PLANT_NOTES, writeNotes(plantNotes.save()));

        ListTag jobsTag = new ListTag();
        for (Map.Entry<UUID, Job> entry : assignments.entrySet()) {
            CompoundTag jobTag = writeJob(entry.getValue());
            jobTag.putUUID(TAG_FARMER, entry.getKey());
            jobsTag.add(jobTag);
        }
        tag.put(TAG_ASSIGNMENTS, jobsTag);

        ListTag preferredTag = new ListTag();
        for (Map.Entry<UUID, UUID> entry : preferredFarm.entrySet()) {
            CompoundTag preferred = new CompoundTag();
            preferred.putUUID(TAG_FARMER, entry.getKey());
            preferred.putUUID(TAG_FARM, entry.getValue());
            preferredTag.add(preferred);
        }
        tag.put(TAG_PREFERRED, preferredTag);

        ListTag restorationTag = new ListTag();
        for (Map.Entry<UUID, Restoration> entry : recentHarvests.entrySet()) {
            Restoration restoration = entry.getValue();
            CompoundTag pending = new CompoundTag();
            pending.putUUID(TAG_FARMER, entry.getKey());
            pending.putUUID(TAG_FARM, restoration.farmId());
            pending.putLong(TAG_TARGET, restoration.target().asLong());
            pending.putString(TAG_ITEM, BuiltInRegistries.ITEM.getKey(restoration.seed()).toString());
            restorationTag.add(pending);
        }
        tag.put(TAG_RESTORATIONS, restorationTag);

        long[] failurePos = new long[failures.size()];
        int[] failureCount = new int[failures.size()];
        index = 0;
        for (Map.Entry<Long, Integer> entry : failures.entrySet()) {
            failurePos[index] = entry.getKey();
            failureCount[index++] = entry.getValue();
        }
        tag.putLongArray(TAG_FAILURE_POS, failurePos);
        tag.putIntArray(TAG_FAILURE_COUNT, failureCount);
        long[] retryPos = new long[retryAfter.size()];
        long[] retryAt = new long[retryAfter.size()];
        index = 0;
        for (Map.Entry<Long, Long> entry : retryAfter.entrySet()) {
            retryPos[index] = entry.getKey();
            retryAt[index++] = entry.getValue();
        }
        tag.putLongArray(TAG_RETRY_POS, retryPos);
        tag.putLongArray(TAG_RETRY_AT, retryAt);
        tag.putInt(TAG_SCAN_CURSOR, scanCursor);
        tag.putInt(TAG_VALIDATION_CURSOR, validationCursor);
        tag.put(TAG_PERENNIALS, perennials.save());
        return tag;
    }

    /**
     * Drops saved water observations below the top {@link #MAX_WATER_LAYERS}
     * of their column. Saves from before that limit hold the whole 12-deep
     * scan; without this, the first rescan of every such chunk would look
     * like a change and rebuild every site, chunk after chunk.
     */
    private void trimDeepWater() {
        Map<Long, List<Integer>> waterYByColumn = new HashMap<>();
        for (Observation observation : observations.values()) {
            if (!isWater(observation)) continue;
            BlockPos pos = observation.pos();
            waterYByColumn.computeIfAbsent(ChunkPos.asLong(pos.getX(), pos.getZ()),
                    ignored -> new ArrayList<>()).add(pos.getY());
        }
        for (Map.Entry<Long, List<Integer>> entry : waterYByColumn.entrySet()) {
            List<Integer> ys = entry.getValue();
            if (ys.size() <= MAX_WATER_LAYERS) continue;
            ys.sort(Comparator.reverseOrder());
            int x = ChunkPos.getX(entry.getKey());
            int z = ChunkPos.getZ(entry.getKey());
            for (int i = MAX_WATER_LAYERS; i < ys.size(); i++) {
                observations.remove(BlockPos.asLong(x, ys.get(i), z));
            }
        }
    }

    private static boolean isWater(@Nullable Observation observation) {
        return observation != null && (observation.type() == ObservationType.WATER
                || observation.type() == ObservationType.OPEN_WATER);
    }

    /**
     * Re-types each {@code WATER} observation in {@code scanned} as
     * {@code OPEN_WATER} when every other position in its 9x9 at its own level
     * is a known water source too, and back when not.
     *
     * <p>Such water can neither border a field nor hydrate one: hydration
     * pairs water with soil within 4 blocks at the water's level or the one
     * below, and both the soil and the tile above it would be non-water
     * positions inside that 9x9. {@link #plausibleFarmSoil} rejects it as
     * well, since it has source neighbours. So site rebuilds skip it. Beside
     * an ocean that is nearly all the water; only the shore band is left. A
     * position nobody has scanned counts as not water, so unknown ground
     * never hides real shore.
     *
     * @param others observations outside {@code scanned}, or null if
     *               {@code scanned} is all of them
     */
    private static void classifyOpenWater(Map<Long, Observation> scanned,
                                          @Nullable Map<Long, Observation> others) {
        List<Observation> retyped = new ArrayList<>();
        for (Observation observation : scanned.values()) {
            if (!isWater(observation)) continue;
            BlockPos pos = observation.pos();
            boolean open = true;
            for (int dx = -4; dx <= 4 && open; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    long key = BlockPos.asLong(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                    Observation near = scanned.get(key);
                    if (near == null && others != null) near = others.get(key);
                    if (!isWater(near)) {
                        open = false;
                        break;
                    }
                }
            }
            ObservationType type = open ? ObservationType.OPEN_WATER : ObservationType.WATER;
            if (observation.type() != type) {
                retyped.add(new Observation(pos, type, observation.seenAt()));
            }
        }
        for (Observation observation : retyped) scanned.put(observation.pos().asLong(), observation);
    }

    /**
     * Replaces all state with a {@link #saveState} snapshot. Restored jobs
     * are reserved again, so each farmer's next {@link #requestJob} hands back
     * the job it was busy with. An empty tag (older save) leaves the manager empty.
     */
    public void restoreState(@Nullable CompoundTag tag) {
        clear();
        if (tag == null || tag.isEmpty()) return;
        long[] observedPos = tag.getLongArray(TAG_OBSERVED_POS);
        byte[] observedType = tag.getByteArray(TAG_OBSERVED_TYPE);
        long[] observedAt = tag.getLongArray(TAG_OBSERVED_AT);
        ObservationType[] types = ObservationType.values();
        int observed = Math.min(observedPos.length, Math.min(observedType.length, observedAt.length));
        for (int i = 0; i < observed; i++) {
            int ordinal = observedType[i];
            if (ordinal < 0 || ordinal >= types.length) continue;
            observations.put(observedPos[i],
                    new Observation(BlockPos.of(observedPos[i]), types[ordinal], observedAt[i]));
        }
        trimDeepWater();
        classifyOpenWater(observations, null);
        // Saved between a look at a chunk and the drawing, the fields are behind the notes, and no later look would find a difference.
        if (!observations.isEmpty()) drawFieldsAgain(0L);

        ListTag farmsTag = tag.getList(TAG_FARMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < farmsTag.size(); i++) {
            FarmSite site = readSite(farmsTag.getCompound(i));
            if (site == null || site.anchors.isEmpty()) continue;
            farms.put(site.id, site);
            restoredSites.put(site.id, false);
        }
        if (tag.contains(TAG_NOTES)) cropNotes.load(readNotes(tag.getCompound(TAG_NOTES)));
        else for (FarmSite site : farms.values()) firstNotes(site);
        // None in an older save: the first look at the rows and patches writes them.
        if (tag.contains(TAG_PLANT_NOTES)) plantNotes.load(readNotes(tag.getCompound(TAG_PLANT_NOTES)));

        ListTag jobsTag = tag.getList(TAG_ASSIGNMENTS, Tag.TAG_COMPOUND);
        for (int i = 0; i < jobsTag.size(); i++) {
            CompoundTag jobTag = jobsTag.getCompound(i);
            if (!jobTag.hasUUID(TAG_FARMER)) continue;
            Job job = readJob(jobTag);
            if (job == null) continue;
            UUID farmerId = jobTag.getUUID(TAG_FARMER);
            FarmSite site = farms.get(job.farmId());
            if (job.type() == JobType.FETCH_SUPPLIES) {
                assignments.put(farmerId, job);
                if (site != null) site.activeJobs.put(farmerId, job);
                if (job.plantingItem() != null) {
                    supplyClaims.merge(job.plantingItem(), job.supplyAmount(), Integer::sum);
                }
            } else if (site != null) {
                claim(farmerId, site, job);
            } else {
                continue;
            }
            restoredAwaitingFarmer.add(farmerId);
        }

        ListTag preferredTag = tag.getList(TAG_PREFERRED, Tag.TAG_COMPOUND);
        for (int i = 0; i < preferredTag.size(); i++) {
            CompoundTag preferred = preferredTag.getCompound(i);
            if (preferred.hasUUID(TAG_FARMER) && preferred.hasUUID(TAG_FARM)) {
                preferredFarm.put(preferred.getUUID(TAG_FARMER), preferred.getUUID(TAG_FARM));
            }
        }
        ListTag restorationTag = tag.getList(TAG_RESTORATIONS, Tag.TAG_COMPOUND);
        for (int i = 0; i < restorationTag.size(); i++) {
            CompoundTag pending = restorationTag.getCompound(i);
            if (!pending.hasUUID(TAG_FARMER) || !pending.hasUUID(TAG_FARM)
                    || !pending.contains(TAG_TARGET) || !pending.contains(TAG_ITEM)) continue;
            UUID farmId = pending.getUUID(TAG_FARM);
            ResourceLocation itemId = ResourceLocation.tryParse(pending.getString(TAG_ITEM));
            Item seed = itemId == null ? null : BuiltInRegistries.ITEM.getOptional(itemId).orElse(null);
            if (farms.containsKey(farmId) && seed != null) {
                recentHarvests.put(pending.getUUID(TAG_FARMER),
                        new Restoration(farmId, BlockPos.of(pending.getLong(TAG_TARGET)), seed));
            }
        }
        long[] failurePos = tag.getLongArray(TAG_FAILURE_POS);
        int[] failureCount = tag.getIntArray(TAG_FAILURE_COUNT);
        for (int i = 0; i < Math.min(failurePos.length, failureCount.length); i++) {
            failures.put(failurePos[i], failureCount[i]);
        }
        long[] retryPos = tag.getLongArray(TAG_RETRY_POS);
        long[] retryAt = tag.getLongArray(TAG_RETRY_AT);
        for (int i = 0; i < Math.min(retryPos.length, retryAt.length); i++) {
            retryAfter.put(retryPos[i], retryAt[i]);
        }
        restoredScanCursor = tag.getInt(TAG_SCAN_CURSOR);
        validationCursor = tag.getInt(TAG_VALIDATION_CURSOR);
        perennials.restore(tag.getCompound(TAG_PERENNIALS));
        // Patches are rebuilt from the pod memory and the saved observations
        // once the first chunk scan reports a change; ask for one now.
        if (observations.values().stream().anyMatch(o -> o.type() == ObservationType.COCOA
                || o.type() == ObservationType.BERRY || o.type() == ObservationType.GLOW_BERRY || o.type() == ObservationType.WART) || !tag.getCompound(TAG_PERENNIALS).isEmpty()) {
            perennialRebuildPending = true;
        }
    }

    /** Set on load: rebuild the perennial patches on the first tick the village can survey. */
    private boolean perennialRebuildPending;

    /**
     * A restored site has its memory but none of its tile sets until the
     * world around it is read again. Survey it as soon as part of it is
     * loaded, and once more when all of it is, so restored jobs validate.
     */
    private void readRestoredSites(ServerLevel level) {
        if (restoredSites.isEmpty()) return;
        Iterator<Map.Entry<UUID, Boolean>> iterator = restoredSites.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Boolean> entry = iterator.next();
            FarmSite site = farms.get(entry.getKey());
            if (site == null) {
                iterator.remove();
                continue;
            }
            boolean anyLoaded = false;
            boolean allLoaded = true;
            for (BlockPos anchor : site.anchors) {
                if (level.hasChunkAt(anchor)) anyLoaded = true;
                else allLoaded = false;
            }
            if (!allLoaded && (!anyLoaded || entry.getValue())) continue;
            site.unknown = true;
            toRead.first(site.id);
            // One begun while part of it was missing would judge the jobs in there.
            if (look != null && look.site == site) look = null;
            if (allLoaded) iterator.remove();
            else entry.setValue(true);
        }
    }

    private static CompoundTag writeSite(FarmSite site) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(TAG_ID, site.id);
        tag.putBoolean(TAG_CROP_FIELD, site.cropField);
        tag.putLongArray(TAG_ANCHORS, positions(site.anchors));
        tag.putLongArray(TAG_WATER, positions(site.water));
        tag.putLongArray(TAG_FRUITS, positions(site.fruitsSeen));
        tag.putLongArray(TAG_EVER_FARMLAND, positions(site.everFarmland));
        // Known before the first look: the village may be left, or never seen, before there is one.
        if (!site.walledOff.isEmpty()) tag.putLongArray(TAG_WALLED_OFF, positions(site.walledOff));
        tag.putLongArray(TAG_FRUIT_STEMS, positions(site.fruitSpaces.keySet()));
        tag.putLongArray(TAG_FRUIT_SPACES, positions(site.fruitSpaces.values()));
        tag.put(TAG_INFERRED_CROPS, writeCropTiles(site.inferredCrop));
        tag.put(TAG_LAST_GROWN, writeCropTiles(site.lastGrown));
        tag.putLong(TAG_LAST_SCAN, site.lastScan);
        tag.putLong(TAG_LAST_VALIDATION, site.lastValidation);
        tag.putLong(TAG_LAST_ACTIVITY, site.lastActivity);
        return tag;
    }

    private static CompoundTag writeNotes(CropNotes.Saved notes) {
        CompoundTag tag = writeCropSpots(notes.crops(), notes.spots(), notes.says());
        tag.putLongArray(TAG_LEFT_ALONE, notes.leftAlone());
        tag.putLongArray(TAG_HOED, notes.hoed());
        tag.putLongArray(TAG_HOED_AT, notes.hoedAt());
        tag.putLongArray(TAG_FARMERS_OWN, notes.farmersOwn());
        ListTag takenAway = new ListTag();
        for (CropNotes.TakenAway field : notes.takenAway()) {
            List<String> crops = new ArrayList<>(new LinkedHashSet<>(field.crops().values()));
            long[] spots = new long[field.crops().size()];
            int[] says = new int[spots.length];
            int next = 0;
            for (Map.Entry<Long, String> plot : field.crops().entrySet()) {
                spots[next] = plot.getKey();
                says[next++] = crops.indexOf(plot.getValue());
            }
            CompoundTag fieldTag = writeCropSpots(crops, spots, says);
            fieldTag.putLong(TAG_AT, field.at());
            fieldTag.putLongArray(TAG_LAID_ON, field.laidOn().stream().mapToLong(Long::longValue).toArray());
            takenAway.add(fieldTag);
        }
        tag.put(TAG_TAKEN_AWAY, takenAway);
        return tag;
    }

    private static CompoundTag writeCropSpots(List<String> crops, long[] spots, int[] says) {
        CompoundTag tag = new CompoundTag();
        ListTag names = new ListTag();
        for (String crop : crops) names.add(StringTag.valueOf(crop));
        tag.put(TAG_CROPS, names);
        tag.putLongArray(TAG_SPOTS, spots);
        tag.putIntArray(TAG_SAYS, says);
        return tag;
    }

    private static CropNotes.Saved readNotes(CompoundTag tag) {
        List<CropNotes.TakenAway> takenAway = new ArrayList<>();
        ListTag fields = tag.getList(TAG_TAKEN_AWAY, Tag.TAG_COMPOUND);
        for (int i = 0; i < fields.size(); i++) {
            CompoundTag field = fields.getCompound(i);
            List<String> crops = readCropNames(field);
            long[] spots = field.getLongArray(TAG_SPOTS);
            int[] says = field.getIntArray(TAG_SAYS);
            Map<Long, String> plots = new HashMap<>();
            for (int plot = 0; plot < Math.min(spots.length, says.length); plot++) {
                if (says[plot] >= 0 && says[plot] < crops.size()) plots.put(spots[plot], crops.get(says[plot]));
            }
            Set<Long> laidOn = new HashSet<>();
            for (long spot : field.getLongArray(TAG_LAID_ON)) laidOn.add(spot);
            takenAway.add(new CropNotes.TakenAway(field.getLong(TAG_AT), plots, laidOn));
        }
        return new CropNotes.Saved(readCropNames(tag), tag.getLongArray(TAG_SPOTS), tag.getIntArray(TAG_SAYS),
                tag.getLongArray(TAG_LEFT_ALONE), takenAway, tag.getLongArray(TAG_HOED), tag.getLongArray(TAG_HOED_AT),
                tag.getLongArray(TAG_FARMERS_OWN));
    }

    private static List<String> readCropNames(CompoundTag tag) {
        List<String> crops = new ArrayList<>();
        ListTag names = tag.getList(TAG_CROPS, Tag.TAG_STRING);
        for (int i = 0; i < names.size(); i++) crops.add(names.getString(i));
        return crops;
    }

    /**
     * A world from before the notes: what is known to have grown on a plot belongs there. What stands there now is
     * noted when it is read. Spots kept free for a melon or pumpkin stay free, whatever grew there once.
     */
    private void firstNotes(FarmSite site) {
        Set<BlockPos> keptForFruit = new HashSet<>(site.fruitSpaces.values());
        site.lastGrown.forEach((tile, crop) -> {
            if (!keptForFruit.contains(tile)) cropNotes.found(tile.asLong(), crop.id().toString());
        });
    }

    @Nullable
    private FarmSite readSite(CompoundTag tag) {
        if (!tag.hasUUID(TAG_ID)) return null;
        FarmSite site = new FarmSite(tag.getUUID(TAG_ID), cropNotes, plantNotes);
        site.cropField = tag.getBoolean(TAG_CROP_FIELD);
        for (long pos : tag.getLongArray(TAG_ANCHORS)) site.anchors.add(BlockPos.of(pos));
        for (long pos : tag.getLongArray(TAG_WATER)) site.water.add(BlockPos.of(pos));
        for (long pos : tag.getLongArray(TAG_FRUITS)) {
            site.fruitsSeen.add(BlockPos.of(pos));
            // A village asleep since the game started never looks: away farmers take an axe for these.
            site.fruits.add(BlockPos.of(pos));
        }
        for (long pos : tag.getLongArray(TAG_EVER_FARMLAND)) site.everFarmland.add(BlockPos.of(pos));
        for (long pos : tag.getLongArray(TAG_WALLED_OFF)) site.walledOff.add(BlockPos.of(pos));
        long[] stems = tag.getLongArray(TAG_FRUIT_STEMS);
        long[] spaces = tag.getLongArray(TAG_FRUIT_SPACES);
        for (int i = 0; i < Math.min(stems.length, spaces.length); i++) {
            site.fruitSpaces.put(BlockPos.of(stems[i]), BlockPos.of(spaces[i]));
        }
        readCropTiles(tag.getList(TAG_INFERRED_CROPS, Tag.TAG_COMPOUND), site.inferredCrop);
        readCropTiles(tag.getList(TAG_LAST_GROWN, Tag.TAG_COMPOUND), site.lastGrown);
        site.lastScan = tag.getLong(TAG_LAST_SCAN);
        site.lastValidation = tag.getLong(TAG_LAST_VALIDATION);
        site.lastActivity = tag.getLong(TAG_LAST_ACTIVITY);
        return site;
    }

    /** Tiles grouped by crop id, so a field of one crop saves as one entry. */
    private static ListTag writeCropTiles(Map<BlockPos, CropDefinition> crops) {
        Map<ResourceLocation, List<BlockPos>> tilesByCrop = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, CropDefinition> entry : crops.entrySet()) {
            tilesByCrop.computeIfAbsent(entry.getValue().id(), id -> new ArrayList<>()).add(entry.getKey());
        }
        ListTag cropsTag = new ListTag();
        for (Map.Entry<ResourceLocation, List<BlockPos>> entry : tilesByCrop.entrySet()) {
            CompoundTag cropTag = new CompoundTag();
            cropTag.putString(TAG_CROP, entry.getKey().toString());
            cropTag.putLongArray(TAG_TILES, positions(entry.getValue()));
            cropsTag.add(cropTag);
        }
        return cropsTag;
    }

    /** Crops that no longer exist (a removed mod or data pack) are skipped. */
    private static void readCropTiles(ListTag cropsTag, Map<BlockPos, CropDefinition> into) {
        for (int i = 0; i < cropsTag.size(); i++) {
            CompoundTag cropTag = cropsTag.getCompound(i);
            CropDefinition definition = cropById(cropTag.getString(TAG_CROP));
            if (definition == null) continue;
            for (long pos : cropTag.getLongArray(TAG_TILES)) into.put(BlockPos.of(pos), definition);
        }
    }

    private static CompoundTag writeJob(Job job) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(TAG_FARM, job.farmId());
        tag.putString(TAG_TYPE, job.type().name());
        tag.putLong(TAG_TARGET, job.target().asLong());
        if (job.interactionPos() != null) tag.putLong(TAG_STAND, job.interactionPos().asLong());
        if (job.fruitSpace() != null) tag.putLong(TAG_FRUIT_SPACE, job.fruitSpace().asLong());
        if (job.plantingItem() != null) {
            tag.putString(TAG_ITEM, BuiltInRegistries.ITEM.getKey(job.plantingItem()).toString());
        }
        tag.putInt(TAG_SUPPLY_AMOUNT, job.supplyAmount());
        tag.putBoolean(TAG_ORDINARY, job.ordinaryFieldJob());
        tag.putLong(TAG_EXPIRES_AT, job.expiresAt());
        return tag;
    }

    @Nullable
    private static Job readJob(CompoundTag tag) {
        if (!tag.hasUUID(TAG_FARM) || !tag.contains(TAG_TARGET)) return null;
        JobType type;
        try {
            type = JobType.valueOf(tag.getString(TAG_TYPE));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
        Item item = null;
        if (tag.contains(TAG_ITEM)) {
            ResourceLocation itemId = ResourceLocation.tryParse(tag.getString(TAG_ITEM));
            item = itemId == null ? null : BuiltInRegistries.ITEM.getOptional(itemId).orElse(null);
            if (item == null) return null;
        }
        return new Job(tag.getUUID(TAG_FARM), type, BlockPos.of(tag.getLong(TAG_TARGET)),
                tag.contains(TAG_STAND) ? BlockPos.of(tag.getLong(TAG_STAND)) : null,
                tag.contains(TAG_FRUIT_SPACE) ? BlockPos.of(tag.getLong(TAG_FRUIT_SPACE)) : null,
                item, tag.getInt(TAG_SUPPLY_AMOUNT), tag.getBoolean(TAG_ORDINARY),
                tag.getLong(TAG_EXPIRES_AT));
    }

    @Nullable
    private static CropDefinition cropById(String id) {
        for (CropDefinition definition : CropDefinitionRegistry.all()) {
            if (definition.id().toString().equals(id)) return definition;
        }
        return null;
    }

    private static long[] positions(Collection<BlockPos> positions) {
        long[] result = new long[positions.size()];
        int index = 0;
        for (BlockPos pos : positions) result[index++] = pos.asLong();
        return result;
    }

    static boolean inside(AABB bounds, BlockPos pos) {
        return insideXZ(bounds, pos.getX(), pos.getZ());
    }

    private static boolean insideXZ(AABB bounds, int x, int z) {
        return x >= Math.floor(bounds.minX) && x <= Math.floor(bounds.maxX)
                && z >= Math.floor(bounds.minZ) && z <= Math.floor(bounds.maxZ);
    }

    /**
     * Position-independent maturity check for ordinary (non-stacked) crops,
     * resolved generically through the live {@link CropDefinitionRegistry}
     * instead of a hard-coded {@code CropBlock}/pitcher-plant special case.
     */
    public static boolean isMatureCrop(BlockState state) {
        CropDefinition definition = CropDefinitionRegistry.byCropBlock(state.getBlock());
        return definition != null && CropDefinitionRegistry.isMature(state, definition);
    }

    private static void debug(String message, Object... args) {
        if (DEBUG) LOGGER.info("[FarmerManager] " + message, args);
    }
}
