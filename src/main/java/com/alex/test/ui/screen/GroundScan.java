package com.alex.test.ui.screen;

import com.alex.test.village.villagers.builder.blueprint.Blueprint;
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
 * out (also where the building is hollow) and other blocks standing there. Counted a slice per tick, for the
 * desk's village map and for a plan held in the world.
 */
final class GroundScan {
    /** Blueprint cells checked against the world per tick. */
    private static final int PER_TICK = 24_000;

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

    GroundScan(int most) {
        this.most = most;
    }

    /** Starts over for this (turned) blueprint with its lowest corner here; null: nothing to count. */
    void start(@Nullable Blueprint turned, BlockPos corner) {
        blueprint = turned;
        origin = corner;
        next = turned == null ? -1 : 0;
        ground = others = 0;
        unseen = false;
        seen.clear();
    }

    /** One tick's share; true when that was the last of it. */
    boolean step(ClientLevel world) {
        if (blueprint == null || next < 0) return false;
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

    /** A side of it can be looked at: not wholly inside a hill. */
    private static boolean open(ClientLevel world, BlockPos at, BlockPos.MutableBlockPos side) {
        for (Direction way : Direction.values()) {
            if (!world.getBlockState(side.setWithOffset(at, way)).canOcclude()) return true;
        }
        return false;
    }

    boolean busy() {
        return next >= 0;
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
        if (busy()) return "Checking the ground...";
        String least = unseen ? "at least " : "";
        if (ground > 0) {
            String dug = String.format(Locale.ROOT, "Digs out %s%,d %s of ground", least, ground, ground == 1 ? "block" : "blocks");
            return others == 0 ? dug : String.format(Locale.ROOT, "%s, %,d more in the way", dug, others);
        }
        if (others > 0) {
            String way = String.format(Locale.ROOT, "%s%,d %s in the way", least, others, others == 1 ? "block" : "blocks");
            return Character.toUpperCase(way.charAt(0)) + way.substring(1);
        }
        return unseen ? "Too far away to check the ground" : "Nothing in the way";
    }
}
