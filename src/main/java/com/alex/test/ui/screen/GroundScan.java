package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ConstructionSiteOutline;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.Foundation;
import com.alex.test.village.villagers.builder.copy.NaturalBlocks;
import com.alex.test.village.villagers.builder.project.BuildProjects;
import com.alex.test.village.villagers.builder.project.BuildSite;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the Builder will have to clear away at a spot, by his own rule ({@link BuildSite#need}): ground he digs
 * out (also where the building is hollow) and other blocks standing there. And what he puts under the building where the
 * ground lies lower ({@link Foundation}). Counted a slice per tick, for the desk's village map and for a plan held in the world.
 */
final class GroundScan {
    /** Blueprint cells checked against the world per tick. */
    private static final int PER_TICK = 24_000;
    /** Columns looked down from per tick. */
    private static final int COLUMNS_PER_TICK = 2_000;

    @Nullable private Blueprint blueprint;
    private BlockPos origin = BlockPos.ZERO;
    /** The next cell, or -1 when done. */
    private int next = -1;
    private int ground, others;
    /** Part of the spot is too far away for this player's game to know its blocks. */
    private boolean unseen;
    /** The blocks to clear that can be seen (one side open), as x, y, z in the blueprint, at most {@link #most}. */
    private final List<int[]> seen = new ArrayList<>();
    private final int most;
    /** What goes under it; {@link #founding}: still being looked at. */
    @Nullable private Foundation foundation;
    private boolean founding;
    private List<BuilderDeskMenu.BuildingRow> buildings = List.of();
    /** The orders it was looked at with: none is built into. */
    private List<BuildOrderPayloads.SiteRow> sites = List.of();

    GroundScan(int most) {
        this.most = most;
    }

    /** Starts over for this (turned) blueprint with its lowest corner here; null: nothing to count. {@code buildings}: the village's. */
    void start(@Nullable Blueprint turned, BlockPos corner, List<BuilderDeskMenu.BuildingRow> buildings) {
        blueprint = turned;
        origin = corner;
        this.buildings = buildings;
        foundation = null;
        founding = turned != null;
        next = turned == null ? -1 : 0;
        ground = others = 0;
        unseen = false;
        seen.clear();
    }

    /** One tick's share; true when that was the last of it. */
    boolean step(ClientLevel world) {
        if (blueprint == null) return false;
        if (sites != ConstructionSiteOutline.sites()) {
            // An order came or went: there may be more or less room under it.
            foundation = null;
            founding = true;
        }
        if (founding) {
            dig(world);
            return !founding && next < 0;
        }
        if (next < 0) return false;
        List<BlockState> palette = blueprint.palette();
        int volume = blueprint.volume(), end = Math.min(volume, next + PER_TICK);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), side = new BlockPos.MutableBlockPos();
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        ChunkAccess chunk = null;
        for (int i = next; i < end; i++) {
            int p = blueprint.paletteIndex(i);
            if (p == Blueprint.VOID) continue;
            int x = blueprint.xOf(i), y = blueprint.yOf(i), z = blueprint.zOf(i);
            at.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
            if (at.getX() >> 4 != chunkX || at.getZ() >> 4 != chunkZ) {
                chunkX = at.getX() >> 4;
                chunkZ = at.getZ() >> 4;
                // Never hasChunkAt: the client's level says yes to every chunk.
                chunk = world.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
            }
            if (chunk == null) {
                unseen = true;
                continue;
            }
            BlockState there = chunk.getBlockState(at);
            if (there.isAir() || BuildSite.need(world, at, palette.get(p), BuildProjects.Project.CLEAR) != BuildSite.Need.CLEAR) {
                continue;
            }
            // Tall grass and snow go too, but nobody would call them in the way.
            if (there.canBeReplaced()) continue;
            if (NaturalBlocks.isGround(there)) {
                ground++;
            } else {
                others++;
            }
            if (seen.size() < most && open(world, at, side)) seen.add(new int[] {x, y, z});
        }
        next = end >= volume ? -1 : end;
        return next < 0;
    }

    /** Looks down from the next columns to the ground, by the rule the order is made with. */
    private void dig(ClientLevel world) {
        if (foundation == null) {
            sites = ConstructionSiteOutline.sites();
            int lowest = Foundation.lowestY(world.getMinBuildHeight(), blueprint, origin, (min, max) ->
                    ConstructionSiteOutline.overlapping(min, max.getX() - min.getX() + 1, 1, max.getZ() - min.getZ() + 1) != null);
            foundation = new Foundation(blueprint, origin, lowest, at -> {
                for (BuilderDeskMenu.BuildingRow row : buildings) if (Foundation.within(at, row.shellMin(), row.shellMax())) return true;
                return false;
            });
        }
        founding = !foundation.step(world, at -> world.getChunkSource().getChunk(at.getX() >> 4, at.getZ() >> 4, ChunkStatus.FULL,
                false) != null, COLUMNS_PER_TICK);
    }

    /** What goes under it; null while that is being looked at. */
    @Nullable
    Foundation foundation() {
        return founding ? null : foundation;
    }

    /** How many blocks go under it, down to the ground; 0 while that is being looked at. */
    int below() {
        return founding || foundation == null ? 0 : foundation.blocks();
    }

    /** "12 spots under it stay open: too deep", or null when none does. */
    @Nullable
    String openLine() {
        int open = founding || foundation == null ? 0 : foundation.open();
        return open == 0 ? null : open == 1 ? Tr.s("screen.dynamicvillages.builder_desk.open_one", "1 spot under it stays open: %s", foundation.why())
                : Tr.s("screen.dynamicvillages.builder_desk.open_many", "%s spots under it stay open: %s", BuilderWords.n(open), foundation.why());
    }

    /** A side of it can be looked at: not wholly inside a hill. */
    private static boolean open(ClientLevel world, BlockPos at, BlockPos.MutableBlockPos side) {
        for (Direction way : Direction.values()) {
            if (!world.getBlockState(side.setWithOffset(at, way)).canOcclude()) return true;
        }
        return false;
    }

    boolean busy() {
        return next >= 0 || founding;
    }

    List<int[]> seen() {
        return seen;
    }

    /** Something has to be cleared away there. */
    boolean any() {
        return ground + others > 0;
    }

    /** "Digs out 340 blocks of ground, 12 more in the way", "Nothing in the way"; while counting, that it is. */
    String line() {
        if (busy()) return Tr.s("screen.dynamicvillages.builder_desk.ground_checking", "Checking the ground...");
        if (ground > 0) {
            String count = BuilderWords.n(ground);
            String dug = ground == 1 ? unseen ? Tr.s("screen.dynamicvillages.builder_desk.digs_least_one", "Digs out at least 1 block of ground") : Tr.s("screen.dynamicvillages.builder_desk.digs_one", "Digs out 1 block of ground")
                    : unseen ? Tr.s("screen.dynamicvillages.builder_desk.digs_least", "Digs out at least %s blocks of ground", count) : Tr.s("screen.dynamicvillages.builder_desk.digs", "Digs out %s blocks of ground", count);
            return others == 0 ? dug : Tr.s("screen.dynamicvillages.builder_desk.digs_more", "%s, %s more in the way", dug, BuilderWords.n(others));
        }
        if (others > 0) {
            String count = BuilderWords.n(others);
            return others == 1 ? unseen ? Tr.s("screen.dynamicvillages.builder_desk.in_way_least_one", "At least 1 block in the way") : Tr.s("screen.dynamicvillages.builder_desk.in_way_one", "1 block in the way")
                    : unseen ? Tr.s("screen.dynamicvillages.builder_desk.in_way_least", "At least %s blocks in the way", count) : Tr.s("screen.dynamicvillages.builder_desk.in_way", "%s blocks in the way", count);
        }
        return unseen ? Tr.s("screen.dynamicvillages.builder_desk.ground_too_far", "Too far away to check the ground") : Tr.s("screen.dynamicvillages.builder_desk.in_way_none", "Nothing in the way");
    }
}
