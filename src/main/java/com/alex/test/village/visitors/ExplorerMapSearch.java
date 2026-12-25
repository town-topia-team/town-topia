package com.alex.test.village.visitors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Vanilla's explorer map search ({@code ServerLevel.findNearestMapStructure} with {@code skipKnownStructures}, as in
 * {@code ChunkGenerator.findNearestMapStructure}) cut into small steps, on the server thread: {@link #step} checks
 * candidate places until its time is up or one chunk had to be loaded or made, and carries on from there next tick.
 * Same places in the same order, same result as vanilla.
 */
final class ExplorerMapSearch {

    /** A placement and the structures of the tag that use it; {@code near} only for a ring placement (strongholds). */
    private record Group(StructurePlacement placement, Set<Holder<Structure>> structures, @Nullable List<ChunkPos> near) {}

    private final ServerLevel level;
    private final StructureManager structures;
    private final BlockPos from;
    private final int radius;
    private final long seed;
    private final int cellX, cellZ;
    private final List<Group> rings = new ArrayList<>();
    private final List<Group> spread = new ArrayList<>();

    private int group, index;                 // ring placements: which one, how far down its near-first list
    private int ring = -1;                     // spread placements: ring of cells now searched (-1: not begun)
    private int[][] ringCells;
    private boolean foundInRing;
    @Nullable private BlockPos best;
    private double bestDist = Double.MAX_VALUE;
    private boolean done;
    /** Set by {@link #probe} when it loaded or made a chunk: the step ends there. */
    private boolean fetched;

    private ExplorerMapSearch(ServerLevel level, BlockPos from, int radius) {
        this.level = level;
        this.structures = level.structureManager();
        this.from = from;
        this.radius = radius;
        this.seed = level.getChunkSource().getGeneratorState().getLevelSeed();
        this.cellX = SectionPos.blockToSectionCoord(from.getX());
        this.cellZ = SectionPos.blockToSectionCoord(from.getZ());
    }

    /** A search for the nearest structure of {@code tag} from {@code from}, not begun; already done when there is none to look for. */
    static ExplorerMapSearch of(ServerLevel level, TagKey<Structure> tag, BlockPos from, int radius) {
        ExplorerMapSearch s = new ExplorerMapSearch(level, from, radius);
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            s.done = true;
            return s;
        }
        HolderSet<Structure> set = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getTag(tag).orElse(null);
        if (set == null) {
            s.done = true;
            return s;
        }
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        Map<StructurePlacement, Set<Holder<Structure>>> byPlacement = new LinkedHashMap<>();
        for (Holder<Structure> holder : set)
            for (StructurePlacement p : state.getPlacementsForStructure(holder))
                byPlacement.computeIfAbsent(p, x -> new LinkedHashSet<>()).add(holder);
        for (var e : byPlacement.entrySet()) {
            if (e.getKey() instanceof ConcentricRingsStructurePlacement c) {
                List<ChunkPos> near = new ArrayList<>(state.getRingPositionsFor(c));
                // vanilla keeps the nearest that is there; checked near-first, the first found is that one
                near.sort(Comparator.comparingDouble(s::ringDist));
                s.rings.add(new Group(c, e.getValue(), near));
            } else if (e.getKey() instanceof RandomSpreadStructurePlacement) {
                s.spread.add(new Group(e.getKey(), e.getValue(), null));
            }
        }
        if (s.rings.isEmpty() && s.spread.isEmpty()) s.done = true;
        return s;
    }

    private double ringDist(ChunkPos c) {
        return new BlockPos(SectionPos.sectionToBlockCoord(c.x, 8), 32, SectionPos.sectionToBlockCoord(c.z, 8)).distSqr(from);
    }

    boolean done() {
        return done;
    }

    /** The structure found, once {@link #done}; null when there is none in reach. */
    @Nullable BlockPos result() {
        return best;
    }

    /**
     * Checks candidate places until {@code deadline} ({@link System#nanoTime}) passes or one chunk was loaded or made.
     * At least one place is checked per call. True once the search is done.
     */
    boolean step(long deadline) {
        fetched = false;
        while (!done) {
            next();
            if (fetched || System.nanoTime() >= deadline) break;
        }
        return done;
    }

    /** Checks one candidate place, or moves on to the next ring of cells. */
    private void next() {
        if (group < rings.size()) {                                   // ring placements first, as vanilla
            Group g = rings.get(group);
            if (index >= g.near().size()) {
                group++;
                index = 0;
                return;
            }
            BlockPos found = probe(g, g.near().get(index++));
            if (found != null) {
                keep(found);
                group++;
                index = 0;
            }
            return;
        }
        if (spread.isEmpty()) {
            done = true;
            return;
        }
        if (ring < 0 || group - rings.size() >= spread.size()) {     // this ring of cells searched by every placement
            if (ring >= 0 && foundInRing || ring >= radius) {
                done = true;
                return;
            }
            ring++;
            ringCells = ExplorerMapRules.ringCells(ring);
            group = rings.size();
            index = 0;
            return;
        }
        Group g = spread.get(group - rings.size());
        if (index >= ringCells.length) {
            group++;
            index = 0;
            return;
        }
        RandomSpreadStructurePlacement p = (RandomSpreadStructurePlacement) g.placement();
        int[] cell = ringCells[index++];
        ChunkPos pos = p.getPotentialStructureChunk(seed, cellX + p.spacing() * cell[0], cellZ + p.spacing() * cell[1]);
        BlockPos found = probe(g, pos);
        if (found != null) {                                           // vanilla: the first found in a ring, per placement
            keep(found);
            foundInRing = true;
            group++;
            index = 0;
        }
    }

    private void keep(BlockPos found) {
        double d = from.distSqr(found);
        if (d < bestDist) {
            bestDist = d;
            best = found;
        }
    }

    /**
     * Vanilla's {@code getStructureGeneratingAt}: one of the group's structures starting in {@code chunk} and on no map
     * yet. It is marked as found (on a map now) when it is, as vanilla does.
     */
    @Nullable
    private BlockPos probe(Group g, ChunkPos chunk) {
        for (Holder<Structure> holder : g.structures()) {
            StructureCheckResult check = structures.checkStructurePresence(chunk, holder.value(), g.placement(), true);
            if (check == StructureCheckResult.START_NOT_PRESENT) continue;
            fetched = true;
            ChunkAccess access = level.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS);
            StructureStart start = structures.getStartForStructure(SectionPos.bottomOf(access), holder.value(), access);
            if (start != null && start.isValid() && start.canBeReferenced()) {
                structures.addReference(start);
                return g.placement().getLocatePos(start.getChunkPos());
            }
        }
        return null;
    }
}
