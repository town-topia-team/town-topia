package com.alex.test.village.villagers.blacksmith;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.ForgeBuilding;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing;
import com.alex.test.village.villagers.blacksmith.behavior.BlacksmithActivity;
import com.alex.test.village.villagers.blacksmith.behavior.BlacksmithActivity.Making;
import com.alex.test.village.villagers.blacksmith.settings.BlacksmithSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the Forge window shows of the room, its smiths and everybody's gear (12-27). Where a smith stands, what he
 * makes next and what would have him make more all come from the smiths' own rules ({@link SmithPlace},
 * {@link BlacksmithActivity#look}, {@link ForgeOrderBook#gear}), so the window never promises something they then do
 * not do. Looking changes nothing.
 */
public final class ForgeRoomReport {

    private ForgeRoomReport() {}

    public enum Kind { ANVIL, BLAST_FURNACE, FURNACE, SMITHING_TABLE }

    /** A block smiths work at, and the tile one works it from; null when there is none. */
    public record Station(BlockPos pos, Kind kind, @Nullable BlockPos stand) {}

    /**
     * The room. {@code floor}: its floor tiles without table tops. {@code blocked}: anvils, furnaces and tables nobody
     * can work at. Not {@code loaded}: only what the village remembers, without places to stand.
     */
    public record Room(boolean loaded, List<BlockPos> floor, List<Station> stations, List<BlockPos> blocked) {}

    /** Someone at a station of this forge now. */
    public record Use(BlockPos station, String name, int entityId) {}

    /** What a smith does now; BREAK is everything but its work and sleep. */
    public enum Doing { FORGING, SMELTING, WORKING, ASLEEP, BREAK }

    /** One smith of the village. {@code reason}: why it is not working, with the item that is about; {@code list}: what it makes, the first one now. */
    public record Smith(int entityId, String name, int level, boolean inside, Doing doing, WorkReason reason,
                        @Nullable Item needed, List<Making> list) {}

    /** {@code unseen}: villagers too far away to know their job. */
    public record Staff(List<Smith> smiths, int unseen, int forges) {}

    /** How somebody stands with a thing it uses, the worst first. BETTER: one of iron, which the smith can make, would be. */
    public enum State { MISSING, WORN, BETTER, GOOD }

    /**
     * {@code has}: null when it has none; {@code left}: how much of its life is left, in percent; {@code mended}: worn,
     * and its owner goes to the smith with it.
     */
    public record Piece(Thing thing, @Nullable Item has, int left, boolean enchanted, State state, boolean mended) {}

    /** Somebody the smiths make gear for. */
    public record Person(String name, Profession job, List<Piece> gear) {
        public int count(State state) {
            return (int) gear.stream().filter(piece -> piece.state() == state).count();
        }
    }

    /**
     * What the village's best smith would do and what would help him. {@code saving}: the iron piece he keeps iron for,
     * {@code iron} of {@code needed}; {@code jobs}: which of those that bring him something the village has. Empty
     * without a smith, {@code people} aside; all empty while the storage is not {@code counted}.
     */
    public record Outlook(boolean counted, List<Making> next, @Nullable Item saving, int iron, int needed,
                          List<ForgeTips.Tip> tips, List<Person> people, Set<Profession> jobs) {
        public static final Outlook UNKNOWN = new Outlook(false, List.of(), null, 0, 0, List.of(), List.of(), Set.of());
    }

    /** What keeps a forge from working, the first thing to put right first. */
    public enum Problem { ROOM, WAY, NO_STORAGE, NO_ANVIL, NO_FURNACE, BLOCKED, NO_SMITH, SMITHS_OFF, PRODUCTS_OFF }

    /** Who brings iron, coal, stone and diamonds, wood, and leather. */
    private static final Set<Profession> BRINGERS =
            EnumSet.of(Profession.MINER, Profession.LUMBERJACK, Profession.BUTCHER, Profession.RANCHER);

    // ------------------------------------------------------------- the room

    /** Looks the room over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, ForgeBuilding forge) {
        NavGraph graph = village.getGraph();
        boolean loaded = graph != null && !forge.getNavMeshBlocks().isEmpty() && RoomStations.loaded(level, forge);
        List<Station> stations = new ArrayList<>();
        for (BlockPos pos : forge.getAnvils()) stations.add(station(level, forge, graph, loaded, pos, Kind.ANVIL));
        for (BlockPos pos : forge.getFurnaces()) {
            stations.add(station(level, forge, graph, loaded, pos, forge.isBlastFurnace(pos) ? Kind.BLAST_FURNACE : Kind.FURNACE));
        }
        for (BlockPos pos : forge.getSmithingTables()) stations.add(station(level, forge, graph, loaded, pos, Kind.SMITHING_TABLE));
        Set<BlockPos> blocked = new LinkedHashSet<>();
        if (loaded) {
            for (Station station : stations) if (station.stand() == null) blocked.add(station.pos());
            blocked.addAll(RoomStations.boxedIn(village, level, forge, ForgeBuilding::isStation));
        }
        return new Room(loaded, RoomStations.floor(level, graph, forge, loaded), List.copyOf(stations),
                blocked.stream().sorted().toList());
    }

    private static Station station(ServerLevel level, ForgeBuilding forge, @Nullable NavGraph graph, boolean loaded,
                                   BlockPos pos, Kind kind) {
        BlockPos stand = loaded ? forge.getStandBeside(level, pos, graph, forge.getDoorPos()) : null;
        return new Station(pos.immutable(), kind, stand == null ? null : stand.immutable());
    }

    // ------------------------------------------------------------- who is there

    /** Who holds a station of this forge now, by the claim a smith takes on it. */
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

    /** The village's smiths, by name. */
    public static Staff staff(VillageManager village, ForgeBuilding forge) {
        List<Smith> smiths = new ArrayList<>();
        int unseen = 0, forges = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null) {
                // One out on a trip is not here to work, whatever its job.
                if (!village.isOnTrip(model.npcId)) unseen++;
            } else if (npc.getProfession() == Profession.BLACKSMITH) smiths.add(smith(forge, model, npc));
        }
        for (Building building : village.getBuildings()) if (building instanceof ForgeBuilding f && f.isValid()) forges++;
        smiths.sort(Comparator.comparing(Smith::name).thenComparingInt(Smith::entityId));
        return new Staff(List.copyOf(smiths), unseen, forges);
    }

    private static Smith smith(ForgeBuilding forge, VillagerModel model, NpcEntity npc) {
        BlacksmithActivity work = model.brain().currentActivity() instanceof BlacksmithActivity activity ? activity : null;
        Doing doing = npc.isSleeping() ? Doing.ASLEEP : work == null ? Doing.BREAK
                : !work.isAtStation() ? Doing.WORKING : work.isSmelting() ? Doing.SMELTING : Doing.FORGING;
        // Switched off a moment ago: the brain says so only at its next look.
        WorkReason reason = works(npc) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
        BlockPos at = npc.blockPosition();
        Set<BlockPos> tiles = forge.getNavMeshBlocks();
        boolean inside = tiles.contains(at) || tiles.contains(at.above()) || tiles.contains(at.below());
        return new Smith(npc.getId(), VillageManager.displayName(model), model.brain().blacksmithSkillLevel(), inside, doing,
                reason, WorkTrouble.itemFor(npc, reason), work == null ? List.of() : List.copyOf(work.making()));
    }

    private static boolean works(NpcEntity smith) {
        return ProfessionSettings.of(smith, BlacksmithSettingsSchema.SCHEMA).getBool(BlacksmithSettingsSchema.WORK_ENABLED);
    }

    // ------------------------------------------------------------- what they would do, and for whom

    /** Counts the storage and everybody's gear, and asks the best smith's own planner. Not every tick. */
    public static Outlook outlook(VillageManager village, ServerLevel level) {
        if (!RoomStations.storageLoaded(village, level)) return Outlook.UNKNOWN;
        VillagerModel best = null;
        int smiths = 0;
        Set<Profession> jobs = EnumSet.noneOf(Profession.class);
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive()) continue;
            if (BRINGERS.contains(npc.getProfession())) jobs.add(npc.getProfession());
            if (npc.getProfession() != Profession.BLACKSMITH || !works(npc)) continue;
            smiths++;
            if (best == null || model.brain().blacksmithSkillLevel() > best.brain().blacksmithSkillLevel()) best = model;
        }
        BlacksmithActivity.Look look = best == null ? null : BlacksmithActivity.look(
                new Activity.Context(best.brain(), best, village, level, best.puppet()), smiths);
        List<Person> people = new ArrayList<>();
        for (ForgeOrderBook.Worker worker : ForgeOrderBook.stock(village, level).workers()) {
            List<Piece> gear = new ArrayList<>();
            for (ForgeOrderBook.Held held : ForgeOrderBook.gear(worker, village, level)) gear.add(piece(held, look));
            if (!gear.isEmpty()) {
                people.add(new Person(VillageManager.displayName(worker.model()), worker.model().puppet().getProfession(), List.copyOf(gear)));
            }
        }
        // Those who lack most first.
        people.sort(Comparator.comparingInt((Person person) -> -person.count(State.MISSING))
                .thenComparingInt(person -> -person.count(State.WORN))
                .thenComparingInt(person -> -person.count(State.BETTER)).thenComparing(Person::name));
        if (look == null) return new Outlook(true, List.of(), null, 0, 0, List.of(), List.copyOf(people), jobs);
        return new Outlook(true, List.copyOf(look.next()), look.saving(), look.iron(), look.needed(),
                List.copyOf(look.tips()), List.copyOf(people), jobs);
    }

    private static Piece piece(ForgeOrderBook.Held held, @Nullable BlacksmithActivity.Look look) {
        ItemStack stack = held.stack();
        if (stack.isEmpty()) return new Piece(held.thing(), null, 0, false, State.MISSING, false);
        int left = !stack.isDamageableItem() ? 100
                : Math.max(1, Math.round(100f * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage()));
        Item iron = ironOf(held.thing());
        State state = ForgeOrderBook.isWorn(stack) ? State.WORN
                : look != null && held.wants().test(iron) && look.makes().test(iron) ? State.BETTER : State.GOOD;
        return new Piece(held.thing(), stack.getItem(), left, stack.isEnchanted(), state, held.mended());
    }

    /** The thing as the smith makes it of iron. */
    public static Item ironOf(Thing thing) {
        return switch (thing) {
            case PICKAXE -> Items.IRON_PICKAXE;
            case AXE -> Items.IRON_AXE;
            case HOE -> Items.IRON_HOE;
            case SWORD -> Items.IRON_SWORD;
            case SHIELD -> Items.SHIELD;
            case CHESTPLATE -> Items.IRON_CHESTPLATE;
            case LEGGINGS -> Items.IRON_LEGGINGS;
            case BOOTS -> Items.IRON_BOOTS;
            case HELMET -> Items.IRON_HELMET;
        };
    }

    // ------------------------------------------------------------- what is wrong

    /** What keeps the village's smiths from working here. */
    public static List<Problem> problems(VillageManager village, ForgeBuilding forge, Room room, Staff staff) {
        List<Problem> problems = new ArrayList<>();
        if (!forge.isShapeValid()) problems.add(Problem.ROOM);
        else if (!forge.isValid()) problems.add(Problem.WAY);
        if (village.getBuildings().stream().noneMatch(b -> b instanceof StorageBuilding && b.isValid())) {
            problems.add(Problem.NO_STORAGE);
        }
        if (forge.isShapeValid()) {
            if (forge.getAnvils().isEmpty()) problems.add(Problem.NO_ANVIL);
            if (forge.getFurnaces().isEmpty()) problems.add(Problem.NO_FURNACE);
        }
        if (!room.blocked().isEmpty()) problems.add(Problem.BLOCKED);
        if (staff.smiths().isEmpty()) {
            // Somebody too far away to see may be the smith.
            if (staff.unseen() == 0) problems.add(Problem.NO_SMITH);
        } else if (staff.unseen() == 0 && staff.smiths().stream().allMatch(s -> s.reason() == WorkReason.WORK_SWITCHED_OFF)) {
            problems.add(Problem.SMITHS_OFF);
        } else if (staff.unseen() == 0 && makesNothing(village)) problems.add(Problem.PRODUCTS_OFF);
        return List.copyOf(problems);
    }

    /** Every smith has everything on its Products page switched off. */
    private static boolean makesNothing(VillageManager village) {
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc.getProfession() != Profession.BLACKSMITH) continue;
            ProfessionSettings settings = ProfessionSettings.of(npc, BlacksmithSettingsSchema.SCHEMA);
            if (BlacksmithSettingsSchema.PRODUCT_IDS.stream()
                    .anyMatch(id -> settings.isAllowed(BlacksmithSettingsSchema.PRODUCTS, id))) return false;
        }
        return true;
    }
}
