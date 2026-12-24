package com.alex.test.village.cartography;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.ChunkHold;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.MapRoomBuilding;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.VillagerVillageLink;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import com.alex.test.village.villagers.cartographer.settings.CartographerSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sending a Cartographer out into the world ({@link MapTrip}): who may ask for it and what it takes, the moment he is
 * gone, and the moment he is home again.
 *
 * <p>His body stays the whole time, or the village would look for it, free his bed and give his name away. It waits
 * below the world ({@link NpcEntity#isOnTrip}) and the village has no puppet of him, so everybody treats him like a
 * villager whose body is not loaded. Whether he is away is the trip's word alone: a body that waits though no trip
 * says so comes up by itself ({@link #checkBody}), after a deleted village as after a crash between two saves.
 */
public final class VillageTrips {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** One thing he packs. What is used up is gone when he found something; the rest he brings home. */
    public record Supply(Item item, int count, boolean usedUp) {}

    public static final List<Supply> SUPPLIES = List.of(
            new Supply(Items.BREAD, 6, true), new Supply(Items.PAPER, 3, true), new Supply(Items.COMPASS, 1, false));

    /** Set on his body when he is home: his next errand pays him what the trip taught him. */
    public static final String TAG_BACK = "CartographerBackFromTrip";

    private static final int CHECK_TICKS = 20;
    /** His body stands where he comes back this long before it is shown: nobody sees it fly there. */
    private static final int SHOW_TICKS = 10;
    /** Looks in a row at the loaded place his body waited, before it counts as gone. */
    private static final int GONE_LOOKS = 15;
    /** One step of the search every so many ticks while he is out; so much time each tick once he should be home. */
    private static final int SEARCH_TICKS = 5;
    private static final long HURRY_NANOS = 2_000_000L;

    /** The ground held loaded for one coming home, and how often his body was not on it. Not saved. */
    private static final class Fetch {
        /** Runs out by itself, should the village be deleted while it waits for him. */
        final ChunkHold hold = ChunkHold.thatRunsOut();
        int misses;
    }

    private static final Map<UUID, Fetch> FETCHES = new HashMap<>();
    /** What each village's traveller has looked at so far. */
    private static final Map<UUID, WorldSearch> SEARCHES = new HashMap<>();

    private VillageTrips() {}

    // =========================================================================
    // Asking for a trip
    // =========================================================================

    public static int levelFor(MapTrip.Goal goal) {
        return goal == MapTrip.Goal.TOWN_SPOT ? CartographerBalance.TOWN_SPOT_LEVEL : CartographerBalance.TRIP_LEVEL;
    }

    public static MapDrawing.Answer order(ServerPlayer player, VillageManager village, MapTrip.Goal goal) {
        MapDrawing.Answer refused = MapDrawing.refusal(player, village);
        MapTrip trip = village.mapOrders().trip();
        if (refused == null && trip.stage() == MapTrip.Stage.AWAY) refused = MapDrawing.Answer.no(oneAtATime());
        if (refused == null) refused = MapDrawing.tooEarly(village, levelFor(goal));
        if (refused != null) return refused;
        ServerLevel level = player.level();
        if (!WorldSearch.isPossible(level, goal)) return MapDrawing.Answer.no(notHere(goal));
        Supply missing = missing(village, level, null);
        if (missing != null) return MapDrawing.Answer.no(lacks(missing));
        trip.order(goal, player.getUUID());
        village.markPersistentDataDirty();
        return MapDrawing.Answer.yes(Tr.c("screen.dynamicvillages.village_map.trip.ordered",
                "The Cartographer will look for %s and leaves once everything is packed.", TripWords.one(goal)));
    }

    /** While he is still here. */
    public static MapDrawing.Answer callOff(ServerPlayer player, VillageManager village) {
        MapDrawing.Answer refused = MapDrawing.refusal(player, village);
        if (refused != null) return refused;
        MapTrip trip = village.mapOrders().trip();
        if (trip.stage() != MapTrip.Stage.ORDERED) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.trip.no.call_off", "The Cartographer has left already."));
        }
        trip.callOff();
        village.markPersistentDataDirty();
        return MapDrawing.Answer.yes(Tr.c("screen.dynamicvillages.village_map.trip.called_off", "Called off. The Cartographer stays home."));
    }

    public static Component oneAtATime() {
        return Tr.c("screen.dynamicvillages.village_map.trip.no.busy", "The Cartographer is on a trip already. One at a time.");
    }

    public static Component notHere(MapTrip.Goal goal) {
        return goal == MapTrip.Goal.TOWN_SPOT ? Tr.c("screen.dynamicvillages.village_map.trip.no.land", "There is no open land here to found a town on.")
                : Tr.c("screen.dynamicvillages.village_map.trip.no.such_place", "This world has no place of that kind.");
    }

    public static Component lacks(Supply missing) {
        return Tr.c("screen.dynamicvillages.village_map.trip.no.supplies", "Storage has too little for the trip: %1$s x %2$s.",
                missing.count(), com.alex.test.util.Legacy.itemName(missing.item()));
    }

    /** The first thing the storage has too little of for a trip, with what {@code npc} carries; null when all is there. */
    @Nullable
    public static Supply missing(VillageManager village, ServerLevel level, @Nullable NpcEntity npc) {
        for (Supply supply : SUPPLIES) {
            int has = npc == null ? 0 : carried(npc, supply.item());
            if (has < supply.count()) has += stored(village, level, supply.item());
            if (has < supply.count()) return supply;
        }
        return null;
    }

    /** What the storage has of it that nobody else's order is waiting for. */
    public static int stored(VillageManager village, ServerLevel level, Item item) {
        StockReserves reserves = StockReserves.get(level.getServer());
        return Math.max(0, Math.min(reserves.villageTotal(village, level, item), reserves.free(village, level, item, Profession.CARTOGRAPHER)));
    }

    /** Why the trip somebody asked for has not begun; the best a village has decides. */
    static WorldView.Waits waits(VillageManager village, ServerLevel level) {
        MapTrip trip = village.mapOrders().trip();
        if (trip.goal() == null) return WorldView.Waits.NOTHING;
        WorldView.Waits waits = WorldView.Waits.NOBODY;
        NpcEntity goes = null;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.getProfession() != Profession.CARTOGRAPHER) continue;
            if (!ProfessionSettings.of(npc, CartographerSettingsSchema.SCHEMA).getBool(CartographerSettingsSchema.WORK_ENABLED)) {
                if (waits == WorldView.Waits.NOBODY) waits = WorldView.Waits.SWITCHED_OFF;
            } else if (model.brain().cartographerSkillLevel() < levelFor(trip.goal())) {
                if (goes == null) waits = WorldView.Waits.LEVEL;
            } else {
                goes = npc;
                waits = WorldView.Waits.NOTHING;
            }
        }
        if (goes == null) return waits;
        if (village.raids().inProgress()) return WorldView.Waits.RAID;
        if (missing(village, level, goes) != null) return WorldView.Waits.SUPPLIES;
        return level.getOverworldClockTime() % 24_000L > CartographerBalance.TRIP_LEAVE_UNTIL ? WorldView.Waits.MORNING : WorldView.Waits.NOTHING;
    }

    public static int carried(NpcEntity npc, Item item) {
        InventoryManager pack = npc.getInventory();
        int count = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (stack.is(item) && pack.mayUseAsMaterial(stack)) count += stack.getCount();
        }
        return count;
    }

    private static void useUp(NpcEntity npc) {
        InventoryManager pack = npc.getInventory();
        for (Supply supply : SUPPLIES) {
            int left = supply.usedUp() ? supply.count() : 0;
            for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
                ItemStack stack = pack.getSlot(i);
                if (!stack.is(supply.item()) || !pack.mayUseAsMaterial(stack)) continue;
                int some = Math.min(left, stack.getCount());
                if (pack.reduceSlot(i, some)) left -= some;
            }
        }
    }

    // =========================================================================
    // As time goes by
    // =========================================================================

    public static long now(ServerLevel level) {
        return VillageDays.villageTime(level.getServer().overworld().getOverworldClockTime());
    }

    /** Every tick of a village that is awake. */
    public static void tick(VillageManager village, ServerLevel level) {
        MapTrip trip = village.mapOrders().trip();
        if (trip.stage() == MapTrip.Stage.ORDERED && trip.ready() != null) {
            leave(village, level, trip);
            return;
        }
        if (trip.stage() != MapTrip.Stage.AWAY) return;
        if (trip.arrivedAt() != MapTrip.NOT_YET) {
            if (level.getGameTime() - trip.arrivedAt() >= SHOW_TICKS || level.getGameTime() < trip.arrivedAt()) showUp(village, level, trip);
            return;
        }
        boolean back = trip.isBack(now(level));
        if (!trip.searched()) {
            search(village, level, trip, back);
            return;
        }
        // Nobody walks home into a raid.
        if (back && level.getGameTime() % CHECK_TICKS == 0 && !village.raids().inProgress()) comeHome(village, level, trip);
    }

    /**
     * A little of the search. He is gone for days, so there is time; only when his days went by in one go, over nights
     * slept through or while the village was asleep, the rest is looked at faster, before he shows up.
     */
    private static void search(VillageManager village, ServerLevel level, MapTrip trip, boolean back) {
        BlockPos hall = village.getBellPos();
        if (hall == null || trip.goal() == null || !back && level.getGameTime() % SEARCH_TICKS != 0) return;
        WorldSearch search = null;
        try {
            search = SEARCHES.computeIfAbsent(village.getVillageId(), id -> WorldSearch.of(level, trip.goal(), trip, hall));
            long until = System.nanoTime() + HURRY_NANOS;
            do search.step(level); while (back && !search.isDone() && System.nanoTime() < until);
            if (!search.isDone()) return;
        } catch (RuntimeException broken) {
            // Another mod's land or buildings can go wrong here: the trip finds nothing, the village goes on.
            LOGGER.warn("[Trips] The search for {} of village {} broke off.", trip.goal(), village.getVillageId().toString().substring(0, 8), broken);
            search = null;
        }
        int[] at = search == null ? null : search.found();
        SEARCHES.remove(village.getVillageId());
        trip.searched(at);
        village.markPersistentDataDirty();
        LOGGER.info("[Trips] The search for {} of village {} is over: {}", trip.goal(), village.getVillageId().toString().substring(0, 8),
                at == null ? "nothing in reach" : at[0] + ", " + at[1]);
    }

    /** He stands at the edge with everything packed: off he goes, and out of sight. */
    private static void leave(VillageManager village, ServerLevel level, MapTrip trip) {
        UUID who = trip.ready();
        trip.readyToLeave(null);
        VillagerModel model = village.getModel(who);
        NpcEntity npc = model == null ? null : model.puppet();
        if (npc == null || !npc.isAlive() || trip.goal() == null || village.raids().inProgress()) return;
        long now = now(level);
        int days = 2 + level.getRandom().nextInt(2);
        // Any time of day he may be seen walking in, evenings left out.
        long due = MapTrip.dueAt(now, days, MapTrip.BACK_FROM + 500 + level.getRandom().nextInt(MapTrip.BACK_TO - MapTrip.BACK_FROM - 2_000));
        BlockPos edge = NavGraph.feetCell(npc);
        Component name = npc.getName();
        model.brain().onLeftForTrip();
        model.brain().saveNow(npc);
        village.unbindVillager(npc);
        BlockPos home = home(village);
        BlockPos waits = home != null && level.isLoaded(home) ? home : edge;
        SEARCHES.remove(village.getVillageId());
        trip.leave(who, npc.getUUID(), name.getString(), edge.asLong(), waits.asLong(), now, due);
        npc.setOnTrip(true);
        npc.snapTo(waits.getX() + 0.5, waits.getY(), waits.getZ() + 0.5, npc.getYRot(), 0f);
        npc.waitBelowWorld();
        model.noteBodyAt(null, npc.blockPosition());
        village.markPersistentDataDirty();
        LOGGER.info("[Trips] {} of village {} left at {} for {}; due back at {} (now {}).", name.getString(),
                village.getVillageId().toString().substring(0, 8), edge.toShortString(), trip.goal(), due, now);
        VillageLog.record(village, level, VillageLog.Kind.MAP, Tr.c("log.dynamicvillages.trip.left", "%1$s left to look for %2$s", name, TripWords.one(trip.goal())),
                Tr.c("log.dynamicvillages.trip.left.detail", "Trips take 2 to 3 days."), edge);
        tell(village, level, trip.orderedBy(), Tr.c("chat.dynamicvillages.trip.left",
                "%1$s left to look for %2$s. Back in 2 to 3 days.", name, TripWords.one(trip.goal())));
    }

    /** His days are over: his body goes where he comes in, unseen for a moment more. */
    private static void comeHome(VillageManager village, ServerLevel level, MapTrip trip) {
        if (village.getGraph() == null || trip.body() == null) return;
        if (!(level.getEntity(trip.body()) instanceof NpcEntity npc) || !npc.isAlive()) {
            fetch(village, level, trip);
            return;
        }
        BlockPos place = wayIn(village, level, trip, npc);
        npc.snapTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5, npc.getYRot(), 0f);
        trip.arrived(level.getGameTime());
    }

    /** The land his body waits under is not loaded, or the body is not there any more. */
    private static void fetch(VillageManager village, ServerLevel level, MapTrip trip) {
        BlockPos waits = BlockPos.of(trip.waits());
        Fetch fetch = FETCHES.computeIfAbsent(village.getVillageId(), id -> new Fetch());
        if (fetch.hold.isEmpty()) fetch.hold.hold(level, List.of(ChunkPos.containing(waits)));
        fetch.hold.renew(level);
        if (!level.areEntitiesLoaded(ChunkPos.pack(waits))) return;
        if (++fetch.misses < GONE_LOOKS) return;
        LOGGER.warn("[Trips] {} of village {} did not come back: no body waits under {}.", trip.whoName(),
                village.getVillageId().toString().substring(0, 8), waits.toShortString());
        letGo(village, level);
        // From here on he is a member whose body is missing, and the village looks for it as for any other.
        if (trip.who() != null) trip.forget(trip.who());
        village.markPersistentDataDirty();
    }

    private static void letGo(VillageManager village, ServerLevel level) {
        Fetch fetch = FETCHES.remove(village.getVillageId());
        if (fetch != null) fetch.hold.releaseAll(level);
    }

    /** The village is deleted: nobody is waited for and nothing looked for any more. */
    public static void forget(VillageManager village, @Nullable ServerLevel level) {
        if (level != null) letGo(village, level);
        FETCHES.remove(village.getVillageId());
        SEARCHES.remove(village.getVillageId());
    }

    /** At the edge where he left, when he is on time and somebody may see it; else he is simply home. */
    private static BlockPos wayIn(VillageManager village, ServerLevel level, MapTrip trip, NpcEntity npc) {
        BlockPos edge = BlockPos.of(trip.edge());
        NavNode node = village.getGraph().nodeAt(edge.getX(), edge.getY(), edge.getZ());
        if (now(level) - trip.dueAt() <= MapTrip.LATE && level.isPositionEntityTicking(edge) && node != null && node.isRoutable()) return edge;
        return above(village, level, npc);
    }

    /** Beside the map table, or at the Town Hall; over the place he waits when those are not loaded. */
    private static BlockPos above(@Nullable VillageManager village, ServerLevel level, NpcEntity npc) {
        BlockPos home = village == null ? null : home(village);
        return home != null && level.isLoaded(home) ? home
                : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, npc.blockPosition());
    }

    @Nullable
    private static BlockPos home(VillageManager village) {
        NavGraph graph = village.getGraph();
        BlockPos hall = village.getBellPos();
        if (graph == null) return null;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof MapRoomBuilding room) || !room.isValid()) continue;
            for (BlockPos table : room.getTables()) {
                BlockPos stand = room.getWalkTargetBeside(table, graph, table);
                if (stand != null) return stand;
            }
        }
        NavNode near = hall == null ? null : graph.nearestRoutable(hall, 12, 6, node -> !node.portal);
        return near == null ? null : near.feetPos();
    }

    private static void showUp(VillageManager village, ServerLevel level, MapTrip trip) {
        NpcEntity npc = level.getEntity(trip.body()) instanceof NpcEntity body && body.isAlive() ? body : null;
        VillagerModel model = trip.who() == null ? null : village.getModel(trip.who());
        MapTrip.Goal goal = trip.goal();
        if (npc == null || model == null || goal == null) {
            trip.arrived(MapTrip.NOT_YET);
            return;
        }
        UUID asked = trip.orderedBy();
        Component name = npc.getName();
        BlockPos at = npc.blockPosition();
        MapTrip.Find find = trip.comeBack(VillageMaps.today(level));
        npc.setOnTrip(false);
        npc.getBrainData().putBoolean(TAG_BACK, true);
        if (find != null) useUp(npc);
        village.bindVillager(npc);
        // He slept on the way: no night without a bed to remember.
        model.brain().livedNightsAway(npc, true);
        letGo(village, level);
        village.markPersistentDataDirty();
        DiaryWork.count(new Activity.Context(model.brain(), model, village, level, npc), find == null ? "TRIP_NOTHING" : "TRIP_" + goal.name(), 1);
        LOGGER.info("[Trips] {} of village {} is back at {}: {}", name.getString(), village.getVillageId().toString().substring(0, 8),
                at.toShortString(), find == null ? "found nothing" : goal + " at " + find.x() + ", " + find.z());
        tellOfIt(village, level, asked, name, goal, find, at);
    }

    private static void tellOfIt(VillageManager village, ServerLevel level, @Nullable UUID asked, Component name,
                                 MapTrip.Goal goal, @Nullable MapTrip.Find find, BlockPos at) {
        BlockPos hall = village.getBellPos() == null ? at : village.getBellPos();
        if (find == null) {
            VillageLog.record(village, level, VillageLog.Kind.MAP, Tr.c("log.dynamicvillages.trip.nothing", "%1$s came back without finding %2$s", name, TripWords.one(goal)), null, at);
            tell(village, level, asked, Tr.c("chat.dynamicvillages.trip.nothing",
                    "%1$s is back and did not find %2$s. The bread and the paper go back to storage.", name, TripWords.one(goal)));
            return;
        }
        Component way = TripWords.way(hall, find.x(), find.z());
        VillageLog.record(village, level, VillageLog.Kind.MAP, Tr.c("log.dynamicvillages.trip.found", "%1$s found %2$s", name, TripWords.one(goal)),
                Tr.c("log.dynamicvillages.trip.found.detail", "%1$s, at X %2$s, Z %3$s. It is on the World page of the village map.", way, find.x(), find.z()), at);
        tell(village, level, asked, Tr.c("chat.dynamicvillages.trip.found",
                "%1$s is back and found %2$s, %3$s. It is on the World page of the village map.", name, TripWords.one(goal), way));
    }

    /** Everybody in the village, and whoever asked for the trip wherever they are. */
    private static void tell(VillageManager village, ServerLevel level, @Nullable UUID asked, Component line) {
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.getUUID().equals(asked) || player.level() == level && village.contains(player.blockPosition())) player.sendSystemMessage(line);
        }
    }

    // =========================================================================
    // The body that waits
    // =========================================================================

    /** His body was loaded while he is away: the village knows of it, and has no puppet of him. */
    public static void keepAway(VillageManager village, VillagerModel model, NpcEntity npc) {
        MapTrip trip = village.mapOrders().trip();
        if (model.puppet() != null) model.unbind(model.puppet());
        // A save from before he left: it goes down by its own check, never while its chunk is loading.
        if (trip.isAway(npc.getNpcId())) npc.setOnTrip(true);
        model.noteBodyAt(null, npc.blockPosition());
    }

    /** Asked by a waiting body every few seconds: is it still away? */
    public static void checkBody(NpcEntity npc) {
        if (!(npc.level() instanceof ServerLevel level) || level.getServer() == null) return;
        VillagerVillageLink link = npc.getVillageLink();
        VillageManager village = link == null ? null : VillageManagerRegistry.get(level.getServer()).get(link.villageId());
        MapTrip trip = village == null ? null : village.mapOrders().trip();
        if (trip != null && trip.isAway(npc.getNpcId())) {
            if (npc.isBelowWorld() || trip.arrivedAt() != MapTrip.NOT_YET) return;
            npc.waitBelowWorld();
            trip.waitsAt(npc.blockPosition().asLong());
            trip.bodyIs(npc.getUUID());
            village.markPersistentDataDirty();
            return;
        }
        BlockPos up = above(village, level, npc);
        LOGGER.info("[Trips] {} waited for a trip nobody knows of; it is up again at {}.", npc.getName().getString(), up.toShortString());
        npc.snapTo(up.getX() + 0.5, up.getY(), up.getZ() + 0.5, npc.getYRot(), 0f);
        npc.setOnTrip(false);
        if (village != null) village.bindVillager(npc);
    }

    /** The holds belong to the world that just closed. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FETCHES.clear();
        SEARCHES.clear();
    }
}
