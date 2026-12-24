package com.alex.test.village.cartography;

import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Finds what a trip was sent for, one small step at a time over the days he is away. Minecraft's own search asks for
 * hundreds of places in one go and can stop the server for seconds; here each {@link #step} looks at one place, or at
 * the height of one spot.
 *
 * <p>The nearest place nobody has been to wins; with none of those the nearest one somebody has. Nothing is loaded or
 * built for it: a place in land nobody has seen yet is worked out from the world's seed, as Minecraft will do itself.
 * Not saved: after a restart the search begins again, and he is out for days.
 */
abstract class WorldSearch {

    /** Ticks somebody spent near a place before it counts as seen. */
    private static final long SEEN_TICKS = 20 * 30;

    @Nullable private int[] best;
    private boolean done;

    /** One small step. */
    final void step(ServerLevel level) {
        if (!done) look(level);
    }

    abstract void look(ServerLevel level);

    boolean isDone() { return done; }

    /** Where it is, {x, z}; null when there is nothing. */
    @Nullable int[] found() { return best; }

    final void finish(@Nullable int[] at) {
        done = true;
        if (at != null) best = at;
    }

    /** Good for want of a better one. */
    final void keep(int[] at) { best = at; }

    static WorldSearch of(ServerLevel level, MapTrip.Goal goal, MapTrip trip, BlockPos hall) {
        return goal == MapTrip.Goal.TOWN_SPOT ? new FreeLand(trip, hall) : new Buildings(level, goal, trip, hall);
    }

    /** Whether this world can have such a place at all. */
    static boolean isPossible(ServerLevel level, MapTrip.Goal goal) {
        if (goal == MapTrip.Goal.TOWN_SPOT) return !level.dimensionType().hasCeiling();
        return !Buildings.setsOf(level, goal).isEmpty();
    }

    // =========================================================================
    // How long somebody was somewhere
    // =========================================================================

    /** Reads how long players were near a chunk, off the server's own thread when it has to come from the disk. */
    private static final class Visits {
        private final CollectFields fields = new CollectFields(new FieldSelector(LongTag.TYPE, "InhabitedTime"));
        @Nullable private final CompletableFuture<Void> reading;
        private final long known;

        Visits(ServerLevel level, ChunkPos chunk) {
            LevelChunk loaded = level.getChunkSource().getChunkNow(chunk.x(), chunk.z());
            known = loaded == null ? 0 : loaded.getInhabitedTime();
            reading = loaded != null ? null : level.getChunkSource().chunkMap.chunkScanner().scanChunk(chunk, fields);
        }

        boolean isThere() { return reading == null || reading.isDone(); }

        long ticks() {
            if (reading == null) return known;
            // A chunk that can't be read is one nobody has been to, as far as anybody can tell.
            return !reading.isCompletedExceptionally() && fields.getResult() instanceof CompoundTag tag ? tag.getLongOr("InhabitedTime", 0L) : 0;
        }
    }

    // =========================================================================
    // Villages, outposts, wrecks, temples
    // =========================================================================

    private static final class Buildings extends WorldSearch {

        /** As far as he walks, in blocks. */
        private static final int RANGE = 4_000;
        /** A place this near a marked one is the marked one. */
        private static final int SAME = 48;

        private record Place(StructureSet set, RandomSpreadStructurePlacement placement, ChunkPos chunk, BlockPos at, double far) {}

        private final MapTrip.Goal goal;
        private final MapTrip trip;
        private final List<Place> places = new ArrayList<>();
        private int next;
        @Nullable private Visits visits;
        @Nullable private BlockPos asked;

        Buildings(ServerLevel level, MapTrip.Goal goal, MapTrip trip, BlockPos hall) {
            this.goal = goal;
            this.trip = trip;
            ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
            for (StructureSet set : setsOf(level, goal)) {
                if (!(set.placement() instanceof RandomSpreadStructurePlacement placement)) continue;
                // One place in every region of this many chunks: where, the seed says.
                int spacing = Math.max(1, placement.spacing()), reach = (RANGE >> 4) / spacing + 1;
                int middleX = Math.floorDiv(hall.getX() >> 4, spacing), middleZ = Math.floorDiv(hall.getZ() >> 4, spacing);
                for (int rx = middleX - reach; rx <= middleX + reach; rx++) {
                    for (int rz = middleZ - reach; rz <= middleZ + reach; rz++) {
                        ChunkPos chunk = placement.getPotentialStructureChunk(state.getLevelSeed(), rx * spacing, rz * spacing);
                        BlockPos at = placement.getLocatePos(chunk);
                        double far = Math.hypot(at.getX() - hall.getX(), at.getZ() - hall.getZ());
                        if (far <= RANGE) places.add(new Place(set, placement, chunk, at, far));
                    }
                }
            }
            places.sort(Comparator.comparingDouble(Place::far));
        }

        static List<StructureSet> setsOf(ServerLevel level, MapTrip.Goal goal) {
            List<StructureSet> sets = new ArrayList<>();
            if (!level.getServer().getWorldGenSettings().options().generateStructures()) return sets;
            for (Holder<StructureSet> set : level.getChunkSource().getGeneratorState().possibleStructureSets()) {
                if (!(set.value().placement() instanceof RandomSpreadStructurePlacement)) continue;
                for (StructureSet.StructureSelectionEntry entry : set.value().structures()) {
                    if (!is(entry.structure(), goal)) continue;
                    sets.add(set.value());
                    break;
                }
            }
            return sets;
        }

        private static boolean is(Holder<Structure> structure, MapTrip.Goal goal) {
            return switch (goal) {
                case VILLAGE -> structure.is(StructureTags.VILLAGE);
                case OUTPOST -> structure.is(BuiltinStructures.PILLAGER_OUTPOST);
                case PORTAL -> structure.is(StructureTags.RUINED_PORTAL);
                case SHIPWRECK -> structure.is(StructureTags.SHIPWRECK);
                case DESERT_TEMPLE -> structure.is(BuiltinStructures.DESERT_PYRAMID);
                case JUNGLE_TEMPLE -> structure.is(BuiltinStructures.JUNGLE_TEMPLE);
                case TOWN_SPOT -> false;
            };
        }

        @Override
        void look(ServerLevel level) {
            if (visits != null) {
                if (!visits.isThere()) return;
                int[] at = {asked.getX(), asked.getZ()};
                boolean seen = visits.ticks() >= SEEN_TICKS;
                visits = null;
                if (!seen) finish(at);
                else if (found() == null) keep(at);
                return;
            }
            if (next >= places.size()) {
                finish(null);
                return;
            }
            Place place = places.get(next++);
            // Inside a village of ours, this one or another, asleep or paused, is nothing to discover.
            if (trip.knows(goal, place.at().getX(), place.at().getZ(), SAME)
                    || VillageManagerRegistry.get(level.getServer()).overlapsAnyVillage(level, place.at().atY(level.getSeaLevel()), 0)) return;
            if (!isBuilt(level, place)) return;
            asked = place.at();
            visits = new Visits(level, place.chunk());
        }

        /**
         * Whether this chunk has, or will get, what he looks for. A set of several buildings draws lots which one is
         * tried first, and the first that can stand there does: the same lots as in the game's own world making.
         */
        private boolean isBuilt(ServerLevel level, Place place) {
            ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
            ChunkPos chunk = place.chunk();
            if (!place.placement().isStructureChunk(state, chunk.x(), chunk.z())) return false;
            List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(place.set().structures());
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
            random.setLargeFeatureSeed(state.getLevelSeed(), chunk.x(), chunk.z());
            int weights = 0;
            for (StructureSet.StructureSelectionEntry entry : left) weights += entry.weight();
            while (!left.isEmpty()) {
                int pick = 0;
                if (left.size() > 1) {
                    int lot = random.nextInt(weights);
                    while (pick < left.size() - 1 && (lot -= left.get(pick).weight()) >= 0) pick++;
                }
                StructureSet.StructureSelectionEntry entry = left.remove(pick);
                weights -= entry.weight();
                StructureCheckResult there = level.structureManager().checkStructurePresence(chunk, entry.structure().value(), place.placement(), false);
                if (there != StructureCheckResult.START_NOT_PRESENT) return is(entry.structure(), goal);
            }
            return false;
        }
    }

    // =========================================================================
    // Land for a second town
    // =========================================================================

    private static final class FreeLand extends WorldSearch {

        /** Far enough that both villages can grow as big as they get, near enough to walk. */
        private static final int NEAREST = 600, FURTHEST = 2_500;
        private static final int GRID = 96;
        /** Chunks each way that have to be free of other villages. */
        private static final int FREE_CHUNKS = 13;
        /** A spot already marked, or one beside it. */
        private static final int SAME = 400;
        /** Blocks of height between the lowest and the highest spot looked at: what counts as flat, and what will do. */
        private static final int FLAT = 4, FAIR = 9;
        /** Somebody lives there. */
        private static final long LIVED_IN_TICKS = 20 * 60 * 10;
        /** Where the height is looked at round the middle: first far apart, so hills are found out soon. */
        private static final int[][] SPOTS = {{0, 0}, {-48, -48}, {48, 48}, {48, -48}, {-48, 48}, {0, -48}, {0, 48}, {-48, 0}, {48, 0},
                {-24, -24}, {24, 24}, {24, -24}, {-24, 24}};

        private final MapTrip trip;
        private final List<int[]> places = new ArrayList<>();
        private int next = -1, spot, lowest, highest, bestRange = FAIR + 1;
        @Nullable private Visits visits;

        FreeLand(MapTrip trip, BlockPos hall) {
            this.trip = trip;
            for (int dx = -FURTHEST; dx <= FURTHEST; dx += GRID) {
                for (int dz = -FURTHEST; dz <= FURTHEST; dz += GRID) {
                    double far = Math.hypot(dx, dz);
                    if (far >= NEAREST && far <= FURTHEST) places.add(new int[] {hall.getX() + dx, hall.getZ() + dz, (int) far});
                }
            }
            places.sort(Comparator.comparingInt(place -> place[2]));
        }

        @Override
        void look(ServerLevel level) {
            if (next < 0 || spot >= SPOTS.length) {
                nextPlace(level);
                return;
            }
            int[] place = places.get(next);
            int x = place[0] + SPOTS[spot][0], z = place[1] + SPOTS[spot][1];
            ChunkGenerator generator = level.getChunkSource().getGenerator();
            RandomState random = level.getChunkSource().randomState();
            int height = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random);
            lowest = spot == 0 ? height : Math.min(lowest, height);
            highest = spot == 0 ? height : Math.max(highest, height);
            // Water counts as ground here: land at the height of the sea is the sea, or its beach.
            // 26.3 keeps no ready climate sampler on RandomState: the world's own look-up asks this generator's biome
            // source with this random state, as the line here did on 1.21.1.
            boolean good = height > generator.getSeaLevel() && highest - lowest < bestRange
                    && (spot > 0 || isPleasant(level.getUncachedNoiseBiome(x >> 2, height >> 2, z >> 2)));
            if (!good) {
                spot = SPOTS.length;
                return;
            }
            if (++spot < SPOTS.length) return;
            visits = new Visits(level, ChunkPos.containing(new BlockPos(place[0], 0, place[1])));
        }

        private void nextPlace(ServerLevel level) {
            if (visits != null) {
                if (!visits.isThere()) return;
                boolean livedIn = visits.ticks() >= LIVED_IN_TICKS;
                visits = null;
                int[] at = {places.get(next)[0], places.get(next)[1]};
                if (!livedIn) {
                    keep(at);
                    bestRange = highest - lowest;
                    if (bestRange <= FLAT) {
                        finish(at);
                        return;
                    }
                }
            }
            if (++next >= places.size()) {
                finish(null);
                return;
            }
            int[] place = places.get(next);
            BlockPos middle = new BlockPos(place[0], level.getSeaLevel(), place[1]);
            boolean taken = trip.knows(MapTrip.Goal.TOWN_SPOT, place[0], place[1], SAME)
                    || VillageManagerRegistry.get(level.getServer()).overlapsAnyVillage(level, middle, FREE_CHUNKS);
            spot = taken ? SPOTS.length : 0;
        }

        /** Not water, and not a wood so thick that no house fits. */
        private static boolean isPleasant(Holder<Biome> biome) {
            return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && !biome.is(BiomeTags.IS_BEACH) && !biome.is(BiomeTags.IS_JUNGLE)
                    && !biome.is(Biomes.DARK_FOREST) && !biome.is(Biomes.MANGROVE_SWAMP) && !biome.is(Biomes.SWAMP) && !biome.is(Biomes.ICE_SPIKES);
        }
    }
}
