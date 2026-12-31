package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.TableTops;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.villagers.bard.behavior.BardActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.visitors.TravelerCamp;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a tavern has for its evenings, for the window its token opens (12-21). Everything is counted by the evening's own
 * rules ({@link TavernTables}, {@link SocializeActivity#chairsInside}, the band's places), so the window never promises
 * something the guests then do not do. Nothing here changes the room or tonight.
 */
public final class TavernRoomReport {

    /** Chairs outside count up to this far from the door. */
    public static final int OUTSIDE_REACH = EveningActivity.TAVERN_OUTDOOR_CHAIRS;

    private TavernRoomReport() {}

    /**
     * The room. {@code floor}: its floor tiles without table tops. {@code stages}: note blocks and jukeboxes.
     * {@code stage}: the one in use; {@code picked}: the one the player picked (maybe gone now), or null. {@code band}: where a full band would stand. {@code chairs}: inside and usable; {@code stuckChairs}: with no free floor to sit down
     * from. {@code outsideChairs}: near the door, used when the inside is full. {@code barTiles}: floor beside a counter.
     * {@code standing}: guests that find standing room on an ordinary night. {@code beds}: guest beds (head halves);
     * {@code villagerBeds}: beds in the room that belong to a villager. {@code chest}: where guests leave their thanks.
     */
    public record Room(boolean loaded, List<BlockPos> floor, List<BlockPos> stages, @Nullable BlockPos stage,
                       @Nullable BlockPos picked, List<BlockPos> band,
                       List<BlockPos> chairs, List<BlockPos> stuckChairs, int outsideChairs, List<BlockPos> barTiles,
                       int standing, List<BlockPos> toastChairs, int toastPairs, List<BlockPos> wrestleTables, int wrestleSpots,
                       List<BlockPos> diceBlocks, int diceTables, List<BlockPos> beds, int villagerBeds,
                       @Nullable BlockPos chest) {
        /** The room as known without looking at its blocks (its area is not loaded, or it has no map yet). */
        static Room unknown(TavernBuilding tavern) {
            return new Room(false, sorted(tavern.getNavMeshBlocks()), sorted(tavern.getFunctionalBlocks()),
                    tavern.getStagePos(), tavern.chosenStage(), List.of(), List.of(), List.of(), 0, List.of(), 0, List.of(), 0, List.of(), 0, List.of(), 0, List.of(), 0, null);
        }
    }

    /** Someone in the room now; {@code name} is empty for a visitor (its own name is known to the player's game). */
    public record Person(int entityId, String name, Profession job, boolean villager, boolean seated) {}

    /** Whether tonight's guests are known: not decided yet, decided without this tavern, the whole list, or only who comes. */
    public enum ListState { NOT_YET, WITHOUT, WHOLE, COMING_ONLY }

    /** Where a villager goes who was turned away from the tavern. */
    public enum Instead { NOTHING, LIBRARY, VISIT }

    /**
     * A villager on tonight's list; {@code entityId} is -1 when it is not loaded. {@code job} is null when they are too far away to know it; {@code here}: in the room
     * now; {@code instead}: for one turned away.
     */
    public record Guest(int entityId, String name, @Nullable Profession job, boolean here, Instead instead) {}

    /** Tonight's guest list of one tavern. Visitors and the bards who play are not on it. */
    public record Tonight(ListState state, List<Guest> coming, List<Guest> away) {}

    /** A guest bed taken for tonight; {@code name} is empty for a visitor without a name of its own. */
    public record BedGuest(BlockPos bed, boolean merchant, String name) {}

    /**
     * Who comes tonight, from the village's own list ({@link NightVenues}). Looking never makes that list: it is made when
     * the first villager's work ends. It is not saved, so after the world was closed during the evening only those who come
     * are known, from each villager's own saved plan.
     */
    public static Tonight tonight(VillageManager village, ServerLevel level, TavernBuilding tavern, List<Person> people) {
        long day = EveningSchedule.dayIndex(level.getDayTime());
        Set<Integer> here = new HashSet<>();
        for (Person person : people) here.add(person.entityId());
        List<Guest> coming = new ArrayList<>(), away = new ArrayList<>();
        NightVenues.Night night = NightVenues.known(village, day);
        if (night != null) {
            NightVenues.GuestList list = night.guestLists.get(tavern.getItemFrameId());
            if (list == null) return new Tonight(ListState.WITHOUT, List.of(), List.of());
            Set<UUID> comes = new HashSet<>(list.coming()), refused = new HashSet<>(list.away());
            for (VillagerModel model : village.getVillagers()) {
                if (comes.contains(model.npcId)) coming.add(guest(model, here, Instead.NOTHING));
                else if (refused.contains(model.npcId)) away.add(guest(model, here, insteadOf(night.assigned(model.npcId))));
            }
            return new Tonight(ListState.WHOLE, byName(coming), byName(away));
        }
        List<TavernBuilding> taverns = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            if (building instanceof TavernBuilding t && t.isValid()) taverns.add(t);
        }
        boolean planned = false;
        for (VillagerModel model : village.getVillagers()) {
            EveningState evening = model.brain().eveningState();
            if (evening.plan() == null || evening.day() != day) continue;
            planned = true;
            if (evening.plan() == EveningPlanner.Plan.TAVERN && NightVenues.nearest(village, model, taverns) == tavern) {
                coming.add(guest(model, here, Instead.NOTHING));
            }
        }
        return new Tonight(planned ? ListState.COMING_ONLY : ListState.NOT_YET, byName(coming), List.of());
    }

    private static Guest guest(VillagerModel model, Set<Integer> here, Instead instead) {
        NpcEntity npc = model.puppet();
        return new Guest(npc == null ? -1 : npc.getId(), VillageManager.displayName(model), npc == null ? null : npc.getProfession(),
                npc != null && here.contains(npc.getId()), instead);
    }

    private static Instead insteadOf(@Nullable NightVenues.Assigned assigned) {
        if (assigned == null) return Instead.NOTHING;
        return switch (assigned.plan()) {
            case LIBRARY -> Instead.LIBRARY;
            case VISIT -> Instead.VISIT;
            default -> Instead.NOTHING;
        };
    }

    private static List<Guest> byName(List<Guest> guests) {
        guests.sort(java.util.Comparator.comparing(Guest::name));
        return List.copyOf(guests);
    }

    /** Tonight's guests of this tavern's beds. */
    public static List<BedGuest> bedGuests(VillageManager village, ServerLevel level, TavernBuilding tavern) {
        List<BedGuest> guests = new ArrayList<>();
        for (TravelerCamp.TakenBed taken : village.travelerCamp().takenBeds()) {
            if (!tavern.holdsGuestBed(taken.bed())) continue;
            Entity visitor = level.getEntity(taken.visitor());
            guests.add(new BedGuest(taken.bed(), taken.merchant(),
                    visitor != null && visitor.getCustomName() != null ? visitor.getCustomName().getString() : ""));
        }
        return guests;
    }

    /** Bards of this village, or -1: none seen, but some villagers are too far away to know their job. */
    public static int bards(VillageManager village) {
        int bards = 0;
        boolean unknown = false;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null) unknown = true;
            else if (npc.getProfession() == Profession.BARD) bards++;
        }
        return bards == 0 && unknown ? -1 : bards;
    }

    /** Everyone in the room now, villagers first, in a fixed order so an unchanged room compares equal. */
    public static List<Person> people(VillageManager village, ServerLevel level, TavernBuilding tavern) {
        Map<UUID, VillagerModel> villagers = new HashMap<>();
        for (VillagerModel model : village.getVillagers()) {
            if (model.puppet() != null) villagers.put(model.puppet().getUUID(), model);
        }
        Set<BlockPos> tiles = tavern.getNavMeshBlocks();
        List<Person> people = new ArrayList<>();
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, tavern.roomBox().inflate(1),
                e -> e.isAlive() && !e.isInvisible() && isIn(tiles, e))) {
            VillagerModel model = villagers.get(npc.getUUID());
            people.add(new Person(npc.getId(), model == null ? "" : VillageManager.displayName(model), npc.getProfession(),
                    model != null, npc.isChairSeated()));
        }
        people.sort(java.util.Comparator.comparing((Person p) -> !p.villager()).thenComparing(Person::name)
                .thenComparingInt(Person::entityId));
        return people;
    }

    /** On one of the room's tiles (half a step up or down counts), or on a chair beside one. */
    private static boolean isIn(Set<BlockPos> tiles, NpcEntity npc) {
        BlockPos at = npc.isChairSeated() && npc.seatedChairPos() != null ? npc.seatedChairPos() : npc.blockPosition();
        if (tiles.contains(at) || tiles.contains(at.above()) || tiles.contains(at.below())) return true;
        if (!npc.isChairSeated()) return false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (tiles.contains(at.relative(d))) return true;
        }
        return false;
    }

    /** Looks the room over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, TavernBuilding tavern) {
        NavGraph graph = village.getGraph();
        Set<BlockPos> tiles = tavern.getNavMeshBlocks();
        if (graph == null || tiles.isEmpty() || !loaded(level, tavern)) return Room.unknown(tavern);

        List<BlockPos> floor = new ArrayList<>();
        for (BlockPos t : tiles) if (!TableTops.isTop(level, graph, t)) floor.add(t);

        List<VillageChairs.Chair> usable = SocializeActivity.chairsInside(level, graph, tavern);
        Set<BlockPos> chairs = new LinkedHashSet<>();
        for (VillageChairs.Chair c : usable) chairs.add(c.pos());
        TavernTables.Spots spots = TavernTables.spots(level, tavern);
        Set<BlockPos> stuck = new HashSet<>();
        for (BlockPos c : spots.chairs()) {
            if (!chairs.contains(c) && VillageChairs.chairAt(level, graph, c) == null) stuck.add(c);
        }
        int outside = 0;
        for (VillageChairs.Chair c : VillageChairs.findNear(level, graph, tavern.getDoorPos(), OUTSIDE_REACH)) {
            if (!chairs.contains(c.pos())) outside++;
        }

        List<BlockPos> beds = new ArrayList<>();
        int villagerBeds = 0;
        for (BlockPos bed : tavern.guestBeds(level)) {
            if (village.isVillagerBed(bed)) villagerBeds++;
            else beds.add(bed);
        }
        int standing = TavernTables.standingPlaces(TavernTables.openFloor(level, graph, tavern, usable), 0);
        return new Room(true, sorted(floor), sorted(tavern.getFunctionalBlocks()), tavern.getStagePos(), tavern.chosenStage(),
                List.copyOf(BardActivity.bandPlaces(level, graph, tavern)), sorted(chairs), sorted(stuck), outside,
                sorted(TavernTables.barTiles(level, graph, tavern)), standing,
                sorted(spots.toastChairs()), spots.sideBySide() + spots.across(),
                sorted(spots.wrestleTables()), spots.wrestle(), sorted(spots.diceBlocks()), spots.diceTables(),
                sorted(beds), villagerBeds, tavern.containerInside(level));
    }

    /** Every chunk the counts read is loaded: the room's box and the chairs outside its door. */
    private static boolean loaded(ServerLevel level, TavernBuilding tavern) {
        BlockPos door = tavern.getDoorPos();
        int r = OUTSIDE_REACH + 1;
        net.minecraft.world.phys.AABB box = tavern.roomBox().inflate(2);
        return level.hasChunksAt(door.offset(-r, 0, -r), door.offset(r, 0, r))
                && level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    private static List<BlockPos> sorted(Collection<BlockPos> cells) {
        return cells.stream().map(BlockPos::immutable).sorted().toList();
    }
}
