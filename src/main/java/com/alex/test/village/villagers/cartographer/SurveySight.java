package com.alex.test.village.villagers.cartographer;

import com.alex.test.village.ChunkHold;
import com.alex.test.village.cartography.MapInk;
import com.alex.test.village.cartography.SurveyGrid;
import com.alex.test.village.cartography.VillageMap;
import com.alex.test.village.cartography.VillageMaps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;

/**
 * One look round from a survey stop. Far from players only the chunk he stands in is loaded, so the ones he looks
 * at are asked for first and held until they are read, at most one chunk a tick.
 */
public final class SurveySight {

    /** Land that is not in after this long is left for another day. */
    private static final int WAIT_TICKS = 20 * 15;

    /** Runs out by itself: a village can fall asleep or be deleted while he looks, and nobody tells him. */
    private final ChunkHold hold = ChunkHold.thatRunsOut();
    private final List<ChunkPos> left = new ArrayList<>();
    private final int chunks;
    private final long since;
    private int read;

    public SurveySight(ServerLevel level, SurveyGrid.Part part) {
        chunks = part.chunks();
        since = level.getGameTime();
        for (int z = part.minZ(); z <= part.maxZ(); z++) {
            for (int x = part.minX(); x <= part.maxX(); x++) left.add(new ChunkPos(x, z));
        }
        // One row more to the north: a map's shade comes from the slope to the block north of it.
        hold.hold(level, ChunkHold.square(part.minX(), part.minZ() - 1, part.maxX(), part.maxZ(), 0));
    }

    /** Reads at most one chunk into the village's notes; true once there is nothing left to read. */
    public boolean look(ServerLevel level, VillageMap map, int townHallY) {
        hold.renew(level);
        if (left.isEmpty()) return true;
        long today = VillageMaps.today(level);
        boolean late = level.getGameTime() - since >= WAIT_TICKS;
        for (int i = 0; i < left.size(); i++) {
            ChunkPos pos = left.get(i);
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            LevelChunk north = level.getChunkSource().getChunkNow(pos.x(), pos.z() - 1);
            if (chunk == null || north == null && !late) continue;
            map.note(pos.x(), pos.z(), MapInk.read(level, chunk, north, townHallY), today);
            left.remove(i);
            read++;
            return left.isEmpty();
        }
        if (!late) return false;
        for (ChunkPos pos : left) map.miss(pos.x(), pos.z(), today);
        left.clear();
        return true;
    }

    /** Lets a few chunks go; true once none are held. */
    public boolean letGo(ServerLevel level) {
        return hold.releaseSome(level, 4);
    }

    public void letAllGo(ServerLevel level) {
        hold.releaseAll(level);
    }

    public int read() { return read; }
    public int chunks() { return chunks; }
}
