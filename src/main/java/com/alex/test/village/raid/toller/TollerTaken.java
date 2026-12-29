package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.ChunkHold;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.VillagerVillageLink;
import com.alex.test.village.NavGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Villagers the Toller takes along, and brings back in his next raid. Nobody is ever stored as a copy: the body stays and
 * waits unseen below the world, as a Cartographer's does on a trip, and {@link HeldList} alone says who is away. Server only.
 */
public final class TollerTaken {

    /** The land a body waits under was in so often without it: it is gone. */
    private static final int GONE_LOOKS = 15;

    private static final class Fetch {
        final ChunkHold hold = ChunkHold.thatRunsOut();
        int misses;
    }

    /** By the villager's own id. */
    private static final Map<UUID, Fetch> FETCHES = new HashMap<>();

    /** What became of asking for a body. */
    public enum Coming { UP, NOT_YET, GONE }

    private TollerTaken() {}

    public static void clearAll() {
        FETCHES.clear();
    }

    /** The village's people without those he holds under the ground: what its size is to him. */
    public static int atHome(VillageManager village) {
        int away = 0;
        for (HeldList.Held one : village.raids().tollerHeld().all()) if (!one.marches() && village.getModel(one.who) != null) away++;
        return Math.max(0, village.getVillagers().size() - away);
    }

    /** The same without the children: what his share of the goods goes by. */
    public static int grownAtHome(VillageManager village) {
        int grown = 0;
        for (VillagerModel model : village.getVillagers()) if (!village.raids().tollerHeld().isAway(model.npcId) && (model.brain() == null || model.brain().profession() != Profession.CHILD)) grown++;
        return grown;
    }

    /** The trade of one he holds, whose body nobody can ask; null: he holds nobody of that name. */
    @Nullable
    public static Profession job(VillageManager village, UUID who) {
        HeldList.Held held = village.raids().tollerHeld().get(who);
        if (held == null || held.marches()) return null;
        for (Profession one : Profession.values()) if (one.name().equals(held.job())) return one;
        return null;
    }

    /** He goes, and this one with him. False: it cannot be taken now and stays. */
    public static boolean take(VillageManager village, ServerLevel level, NpcEntity npc) {
        UUID who = npc.getNpcId();
        VillagerModel model = village.getModel(who);
        // One that lies struck down stays where it is.
        if (model == null || model.puppet() != npc || !npc.isAlive() || npc.level() != level || npc.isOnTrip() || npc.knockedDown() != null) return false;
        BlockPos from = NavGraph.feetCell(npc);
        if (npc.isSleeping()) npc.stopSleeping();
        // Before it is moved: getting off puts it beside the boat again.
        npc.stopRiding();
        model.brain().onLeftForTrip();
        model.brain().saveNow(npc);
        village.unbindVillager(npc);
        BlockPos hall = village.getBellPos();
        // Under the Town Hall, where the land is in whenever the village is.
        BlockPos waits = hall != null && level.isLoaded(hall) ? hall : from;
        village.raids().tollerHeld().take(who, npc.getUUID(), npc.getName().getString(), waits.asLong()).worksAs(npc.getProfession().name());
        npc.setOnTrip(true);
        npc.moveTo(waits.getX() + 0.5, waits.getY(), waits.getZ() + 0.5, npc.getYRot(), 0f);
        npc.waitBelowWorld();
        model.noteBodyAt(null, npc.blockPosition());
        village.markPersistentDataDirty();
        DynamicVillages.LOGGER.info("[Toller] takes {} of village {} along", npc.getName().getString(), shortId(village));
        return true;
    }

    /** Its body stands at {@code at} again. {@code marches}: for his raid only, he still holds it; else it is home. Ask until it is not {@link Coming#NOT_YET}. */
    public static Coming bringUp(VillageManager village, ServerLevel level, UUID who, BlockPos at, boolean marches) {
        HeldList list = village.raids().tollerHeld();
        HeldList.Held held = list.get(who);
        if (held == null) return Coming.GONE;
        if (held.body() == null || !(level.getEntity(held.body()) instanceof NpcEntity npc) || !npc.isAlive()) return fetch(village, level, held);
        letGo(level, who);
        // The list first: the village only takes a body in that is not away.
        if (marches) list.marches(who);
        else list.free(who);
        up(village, npc, at);
        village.markPersistentDataDirty();
        return Coming.UP;
    }

    private static void up(@Nullable VillageManager village, NpcEntity npc, BlockPos at) {
        npc.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, npc.getYRot(), 0f);
        npc.setOnTrip(false);
        if (village != null) village.bindVillager(npc);
    }

    private static Coming fetch(VillageManager village, ServerLevel level, HeldList.Held held) {
        BlockPos waits = BlockPos.of(held.waits());
        Fetch fetch = FETCHES.computeIfAbsent(held.who, id -> new Fetch());
        if (fetch.hold.isEmpty()) fetch.hold.hold(level, List.of(new ChunkPos(waits)));
        fetch.hold.renew(level);
        if (!level.areEntitiesLoaded(ChunkPos.asLong(waits)) || ++fetch.misses < GONE_LOOKS) return Coming.NOT_YET;
        letGo(level, held.who);
        DynamicVillages.LOGGER.warn("[Toller] {} of village {} did not come back: no body waits under {}", held.name(), shortId(village), waits.toShortString());
        // From here on a member whose body is missing: the village looks for it as for any other.
        village.raids().tollerHeld().free(held.who);
        village.markPersistentDataDirty();
        return Coming.GONE;
    }

    private static void letGo(ServerLevel level, UUID who) {
        Fetch fetch = FETCHES.remove(who);
        if (fetch != null) fetch.hold.releaseAll(level);
    }

    /** Dead, or not of the village any more. */
    public static void forget(VillageManager village, UUID who) {
        FETCHES.remove(who);
        if (village.raids().tollerHeld().free(who)) village.markPersistentDataDirty();
    }

    /**
     * Asked by a waiting body every few seconds. True: he holds it, it waits on (and goes down again, if a save from before
     * brought it up). False: not his, somebody else may know why it waits.
     */
    public static boolean keeps(NpcEntity npc) {
        if (!(npc.level() instanceof ServerLevel level) || level.getServer() == null) return false;
        VillagerVillageLink link = npc.getVillageLink();
        VillageManager village = link == null ? null : VillageManagerRegistry.get(level.getServer()).get(link.villageId());
        HeldList.Held held = village == null ? null : village.raids().tollerHeld().get(npc.getNpcId());
        if (held == null) return false;
        if (held.marches()) {
            // Saved below the world while the village already had it up.
            up(village, npc, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, npc.blockPosition()));
            return true;
        }
        if (npc.isBelowWorld() && npc.getUUID().equals(held.body())) return true;
        npc.waitBelowWorld();
        held.waitsAt(npc.getUUID(), new BlockPos(npc.getBlockX(), level.getMinBuildHeight(), npc.getBlockZ()).asLong());
        village.markPersistentDataDirty();
        return true;
    }

    private static String shortId(VillageManager village) {
        return village.getVillageId().toString().substring(0, 8);
    }
}
