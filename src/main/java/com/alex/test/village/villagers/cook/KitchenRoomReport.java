package com.alex.test.village.villagers.cook;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.KitchenBuilding;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.cook.CookPlanner.Plan;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.cook.settings.CookSettings;
import com.alex.test.village.villagers.cook.settings.CookSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the Kitchen window shows of the room and its cooks (12-26). Where a cook stands, what a
 * stove is good for and what a cook does next all come from the cooks' own rules, so the window
 * never promises something they then do not do. Looking changes nothing. The dishes and tips are
 * {@link KitchenMenu}'s.
 */
public final class KitchenRoomReport {

    private KitchenRoomReport() {}

    /** A stove ({@code heat}) or a crafting table (null), and the tile a cook works it from; null when there is none. */
    public record Station(BlockPos pos, @Nullable HeatSource heat, @Nullable BlockPos stand) {}

    /**
     * The room. {@code floor}: its floor tiles without table tops. {@code blocked}: stoves and tables
     * nobody can work at. Not {@code loaded}: only what the village remembers, without places to stand.
     */
    public record Room(boolean loaded, List<BlockPos> floor, List<Station> stations, List<BlockPos> blocked) {}

    /** Someone at a station of this kitchen now. */
    public record Use(BlockPos station, String name, int entityId) {}

    /** What a cook does now; BREAK is everything but its work and sleep. */
    public enum Doing { COOKING, WORKING, ASLEEP, BREAK }

    /** A dish on a cook's list; {@code ordered}: for a row of the storage room's Stock tab. */
    public record Step(Item dish, int count, boolean ordered) {}

    /**
     * One cook of the village. {@code reason}: why it is not working, with the item that is about;
     * {@code list}: what it makes, the first one now, at most {@link #MOST_STEPS}.
     */
    public record Cook(int entityId, String name, int level, boolean inside, Doing doing, WorkReason reason,
                       @Nullable Item needed, List<Step> list) {}

    /** {@code unseen}: villagers too far away to know their job. */
    public record Staff(List<Cook> cooks, int villagers, int unseen, int kitchens) {}

    /** What keeps a kitchen from cooking, the first thing to put right first. */
    public enum Problem {
        ROOM, WAY, NO_STORAGE, NO_STOVE, ONLY_BLAST_FURNACE, NO_TABLE, BLOCKED, NO_COOK, COOKS_OFF, DISHES_OFF
    }

    public static final int MOST_STEPS = 8;

    // ------------------------------------------------------------- the room

    /** Looks the room over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, KitchenBuilding kitchen) {
        NavGraph graph = village.getGraph();
        Set<BlockPos> tiles = kitchen.getNavMeshBlocks();
        boolean loaded = graph != null && !tiles.isEmpty() && RoomStations.loaded(level, kitchen);

        List<Station> stations = new ArrayList<>();
        Set<BlockPos> blocked = new LinkedHashSet<>();
        for (HeatSource heat : HeatSource.values()) {
            for (BlockPos pos : kitchen.getHeatPositions(heat)) stations.add(station(level, kitchen, graph, loaded, pos, heat));
        }
        for (BlockPos pos : kitchen.getCraftingTablePositions()) stations.add(station(level, kitchen, graph, loaded, pos, null));
        if (loaded) {
            for (Station station : stations) if (station.stand() == null) blocked.add(station.pos());
            blocked.addAll(RoomStations.boxedIn(village, level, kitchen, KitchenRoomReport::isStation));
        }
        return new Room(loaded, RoomStations.floor(level, graph, kitchen, loaded), List.copyOf(stations),
                blocked.stream().sorted().toList());
    }

    private static Station station(ServerLevel level, KitchenBuilding kitchen, @Nullable NavGraph graph, boolean loaded,
                                   BlockPos pos, @Nullable HeatSource heat) {
        // As CookActivity: right beside a stove, but a table may be a few steps away.
        BlockPos stand = !loaded ? null
                : heat != null ? kitchen.getStandBeside(level, pos, graph, kitchen.getDoorPos())
                : kitchen.getWalkTargetNear(pos, graph, kitchen.getDoorPos(), CraftingStation.MAX_STAND_RADIUS);
        return new Station(pos.immutable(), heat, stand == null ? null : stand.immutable());
    }


    private static boolean isStation(BlockState state) {
        for (HeatSource heat : HeatSource.values()) if (KitchenBuilding.isStation(state, heat)) return true;
        return KitchenBuilding.isStation(state, null);
    }


    // ------------------------------------------------------------- who is there

    /** Who holds a station of this kitchen now, by the claim a cook takes on it. */
    public static List<Use> uses(VillageManager village, Room room) {
        List<Use> uses = new ArrayList<>();
        for (Station station : room.stations()) {
            UUID holder = village.getClaims().holder(station.pos());
            VillagerModel model = holder == null ? null : village.getModel(holder);
            NpcEntity body = model == null ? null : model.puppet();
            if (body != null && body.isAlive()) {
                uses.add(new Use(station.pos(), VillageManager.displayName(model), body.getId()));
            }
        }
        return List.copyOf(uses);
    }

    /** The village's cooks, by name, and how many people they feed. */
    public static Staff staff(VillageManager village, ServerLevel level, KitchenBuilding kitchen) {
        List<Cook> cooks = new ArrayList<>();
        int unseen = 0, kitchens = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null) {
                // One out on a trip is not here to cook, whatever its job.
                if (!village.isOnTrip(model.npcId)) unseen++;
            } else if (npc.getProfession() == Profession.COOK) cooks.add(cook(level, kitchen, model, npc));
        }
        for (Building building : village.getBuildings()) if (building instanceof KitchenBuilding k && k.isValid()) kitchens++;
        cooks.sort(Comparator.comparing(Cook::name).thenComparingInt(Cook::entityId));
        return new Staff(List.copyOf(cooks), village.getVillagers().size(), unseen, kitchens);
    }

    private static Cook cook(ServerLevel level, KitchenBuilding kitchen, VillagerModel model, NpcEntity npc) {
        Doing doing = npc.isSleeping() ? Doing.ASLEEP
                : !(model.brain().currentActivity() instanceof CookActivity work) ? Doing.BREAK
                : work.isProcessingBatch() ? Doing.COOKING : Doing.WORKING;
        boolean works = CookSettings.of(npc).works();
        // Switched off a moment ago: the brain says so only at its next look.
        WorkReason reason = works ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
        List<Step> list = new ArrayList<>();
        if (works || doing == Doing.COOKING) {
            for (Plan plan : KitchenBoard.list(npc.getNpcId(), level.getGameTime())) {
                if (list.size() < MOST_STEPS) list.add(new Step(plan.recipe().result(), plan.output(), plan.order() != null));
            }
        }
        BlockPos at = npc.blockPosition();
        Set<BlockPos> tiles = kitchen.getNavMeshBlocks();
        boolean inside = tiles.contains(at) || tiles.contains(at.above()) || tiles.contains(at.below());
        return new Cook(npc.getId(), VillageManager.displayName(model), model.brain().cookSkillLevel(), inside, doing,
                reason, WorkTrouble.itemFor(npc, reason), List.copyOf(list));
    }

    // ------------------------------------------------------------- what is wrong

    /**
     * What keeps the village's cooks from cooking here. A stove or table this room lacks is only wrong when no
     * other kitchen has one: the cooks work all kitchens as one ({@link VillageKitchens}).
     */
    public static List<Problem> problems(VillageManager village, KitchenBuilding kitchen, Room room, Staff staff) {
        List<Problem> problems = new ArrayList<>();
        if (!kitchen.isShapeValid()) problems.add(Problem.ROOM);
        else if (!kitchen.isValid()) problems.add(Problem.WAY);
        if (village.getBuildings().stream().noneMatch(b -> b instanceof StorageBuilding && b.isValid())) {
            problems.add(Problem.NO_STORAGE);
        }
        VillageKitchens kitchens = VillageKitchens.of(village);
        if (kitchens != null) {
            boolean stove = false;
            for (HeatSource heat : HeatSource.values()) {
                if (heat != HeatSource.BLAST_FURNACE && kitchens.getHeatPos(heat) != null) stove = true;
            }
            if (!stove) {
                problems.add(kitchens.getHeatPos(HeatSource.BLAST_FURNACE) != null
                        ? Problem.ONLY_BLAST_FURNACE : Problem.NO_STOVE);
            }
            if (kitchens.getCraftingTablePos() == null) problems.add(Problem.NO_TABLE);
        }
        if (!room.blocked().isEmpty()) problems.add(Problem.BLOCKED);
        if (staff.cooks().isEmpty()) {
            // Somebody too far away to see may be the cook.
            if (staff.unseen() == 0) problems.add(Problem.NO_COOK);
        } else if (staff.unseen() == 0 && staff.cooks().stream().allMatch(c -> c.reason() == WorkReason.WORK_SWITCHED_OFF)) {
            problems.add(Problem.COOKS_OFF);
        }
        if (dishesOff(village).size() == CookSettingsSchema.dishIds().size()) problems.add(Problem.DISHES_OFF);
        return List.copyOf(problems);
    }

    /** The dishes that are OFF on the Menu all cooks share. */
    public static List<Item> dishesOff(VillageManager village) {
        CookSettings settings = CookSettings.shared(village);
        return dishes().stream().filter(dish -> !settings.allowsRecipe(dish)).toList();
    }

    /** Every dish on the Menu. */
    public static Collection<Item> dishes() {
        return CookActivity.recipes().stream().map(CookActivity.Recipe::result).toList();
    }
}
