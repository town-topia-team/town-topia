package com.alex.test.village;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.village.building.Building;
import com.alex.test.village.cartography.BorderPosts;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import javax.annotation.Nullable;

/**
 * Making a village's border bigger or smaller: the one place that says whether it may be, and the one that does it.
 * Asked by {@code /village size} and by the Cartographer's border orders.
 */
public final class VillageBorder {

    private static final Logger LOGGER = LogUtils.getLogger();

    private VillageBorder() {}

    /** Whether the village can't change its size for the moment, whoever asks: paused or just waking up; else null. */
    @Nullable
    public static Component busy(VillageManager village) {
        ServerLevel level = village.getLevel();
        if (level == null || VillageManagerRegistry.get(level.getServer()).isVillageInactive(village.getVillageId())) {
            // A paused village doesn't tick: its new map would never be drawn, and its new land would stay loaded.
            return Tr.c("chat.dynamicvillages.size.paused",
                    "The village is paused (its Town Hall is gone). Put the Town Hall back first.");
        }
        if (village.isDeferredBuildStarted()) {
            // Its map is being drawn at the old size right now.
            return Tr.c("chat.dynamicvillages.size.waking", "The village is waking up. Try again in a few seconds.");
        }
        return null;
    }

    /** Why the border can't be this many chunks each way, or null when it can. */
    @Nullable
    public static Component refusal(VillageManager village, int chunks) {
        Component busy = busy(village);
        if (busy != null) return busy;
        int min = Config.villageSizeMin();
        int max = Config.villageSizeMax();
        if (chunks < min || chunks > max) {
            return Tr.c("chat.dynamicvillages.size.range", "Pick a size from %1$s to %2$s chunks each way.", min, max);
        }
        int old = village.getGraphChunkRadius();
        if (chunks == old) {
            return Tr.c("chat.dynamicvillages.size.same", "The border is already %s chunks each way.", chunks);
        }
        if (chunks < old) {
            int needed = chunksNeeded(village);
            if (chunks < needed) {
                return Tr.c("chat.dynamicvillages.size.buildings_outside",
                        "That would leave buildings or guard posts outside the border. The smallest it can be is %s.",
                        needed);
            }
        }
        VillageManager blocker = VillageManagerRegistry.get(village.getLevel().getServer()).resizeBlockedBy(village, chunks);
        if (blocker != null) {
            return Tr.c("chat.dynamicvillages.size.overlap",
                    "That border would reach into %s's land.", VillageNames.get(blocker, VillageNames.Form.TITLE));
        }
        return null;
    }

    /** Changes the border ({@link #refusal} said nothing) and writes it down; answers the line for everybody to read. */
    public static Component change(VillageManager village, int chunks, String who) {
        int old = village.getGraphChunkRadius();
        if (com.alex.test.village.villagers.cartographer.CartographerSwitch.ON) {
            village.mapOrders().border().reach(old);
            village.mapOrders().border().reach(chunks);
        }
        village.resize(chunks);
        LOGGER.info("[Village size] {} changed village {} at {} from {} to {} chunks each way", who,
                village.getVillageId(), village.getBellPos(), old, chunks);
        if (chunks < old) BorderPosts.shrunk(village, chunks);
        Component line = chunks > old
                ? Tr.c("chat.dynamicvillages.size.grown_line",
                        "%1$s made the village bigger: %2$s chunks each way (%3$s x %3$s blocks).", who, chunks, blocks(chunks))
                : Tr.c("chat.dynamicvillages.size.shrunk_line",
                        "%1$s made the village smaller: %2$s chunks each way (%3$s x %3$s blocks).", who, chunks, blocks(chunks));
        if (((Object) village.getLevel()) instanceof ServerLevel level) {
            BlockPos at = village.getBellPos() != null ? village.getBellPos() : BlockPos.ZERO;
            VillageLog.record(village, level, VillageLog.Kind.TOWN_HALL, line, null, at);
        }
        village.markPersistentDataDirty();
        return line;
    }

    /** How many blocks a border of this many chunks each way is across. */
    public static int blocks(int chunks) {
        return (chunks * 2 + 1) * 16;
    }

    /**
     * The smallest border, in chunks each way, that still holds every building and guard post of the village. A
     * village asleep or paused has no running buildings: its saved ones (frame and door) count then.
     */
    private static int chunksNeeded(VillageManager village) {
        BlockPos center = village.getBellPos();
        int cx = center.getX() >> 4;
        int cz = center.getZ() >> 4;
        int needed = 0;
        for (Building building : village.getBuildings()) {
            needed = Math.max(needed, reach(building.getItemFramePos(), cx, cz));
            needed = Math.max(needed, reach(building.shellMin(), cx, cz));
            needed = Math.max(needed, reach(building.shellMax(), cx, cz));
        }
        for (VillageManager.SavedBuilding saved : village.getSavedBuildings()) {
            needed = Math.max(needed, reach(saved.itemFramePos(), cx, cz));
            needed = Math.max(needed, reach(saved.doorPos(), cx, cz));
        }
        if (((Object) village.getLevel()) instanceof ServerLevel level) {
            for (BlockPos post : GuardPostRegistry.get(level).postPositionsInside(level, village)) {
                needed = Math.max(needed, reach(post, cx, cz));
            }
        }
        return needed;
    }

    private static int reach(@Nullable BlockPos pos, int cx, int cz) {
        if (pos == null) return 0;
        return Math.max(Math.abs((pos.getX() >> 4) - cx), Math.abs((pos.getZ() >> 4) - cz));
    }
}
