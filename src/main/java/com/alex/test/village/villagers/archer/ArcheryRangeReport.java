package com.alex.test.village.villagers.archer;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.ArcheryRangeBuilding;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Archer;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Doing;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Hold;
import com.alex.test.village.villagers.archer.behavior.ArcheryLanes;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

/**
 * What the Archery Range's window shows of the range and who practises there (12-28). The lanes are those the archers use
 * ({@link ArcheryRangeBuilding#getLanes}), who is at one comes from their own claims ({@link ArcheryLanes#holder}).
 * Looking changes nothing.
 */
public final class ArcheryRangeReport {

    private ArcheryRangeReport() {}

    /** How far above a floor tile things of the range are looked for, as the building does. */
    private static final int ABOVE = 3;

    /** {@code stand}: where one stands to shoot at it, null when nobody can. */
    public record Target(BlockPos pos, @Nullable BlockPos stand) {}

    /** Not {@code loaded}: only what the village remembers, so without the hay. */
    public record Room(boolean loaded, boolean indoor, List<BlockPos> floor, List<Target> targets, List<BlockPos> tables, List<BlockPos> hay) {
        public int usable() { return (int) targets.stream().filter(target -> target.stand() != null).count(); }
    }

    /** {@code archers}: all of the village, and the mages at a target here. {@code unseen}: villagers too far away to know what they do; {@code dark}: too dark to practise. */
    public record People(List<Archer> archers, int unseen, boolean dark) {}

    /** What keeps the range from being used, the first thing to put right first. */
    public enum Problem { ROOM, WAY, NO_TARGET, BLOCKED, NO_ARCHER, ARCHERS_OFF }

    /** Looks the range over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, ArcheryRangeBuilding range) {
        boolean loaded = village.getGraph() != null && !range.getNavMeshBlocks().isEmpty() && RoomStations.loaded(level, range);
        List<Target> targets = new ArrayList<>();
        for (BlockPos pos : range.getTargets()) {
            ArcheryRangeBuilding.Lane lane = range.laneFor(pos);
            targets.add(new Target(pos, lane == null ? null : lane.stand().immutable()));
        }
        return new Room(loaded, range.isIndoor(), RoomStations.floor(level, village.getGraph(), range, loaded), List.copyOf(targets),
                range.getFletchingTables().stream().sorted().toList(), loaded ? hay(level, range) : List.of());
    }

    /** The bales the building counts, with their places. */
    private static List<BlockPos> hay(ServerLevel level, ArcheryRangeBuilding range) {
        TreeSet<BlockPos> found = new TreeSet<>();
        for (BlockPos tile : range.getNavMeshBlocks()) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int up = 0; up <= ABOVE; up++) {
                    BlockPos pos = tile.relative(dir).above(up);
                    if (level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.HAY_BLOCK)) found.add(pos);
                }
            }
        }
        return List.copyOf(found);
    }

    public static People people(VillageManager village, ServerLevel level, ArcheryRangeBuilding range) {
        Map<UUID, BlockPos> held = new HashMap<>();
        for (BlockPos target : range.getTargets()) {
            UUID holder = ArcheryLanes.holder(level, target);
            if (holder != null) held.put(holder, target);
        }
        List<Archer> archers = new ArrayList<>();
        int unseen = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            // One out on a trip is not here to practise.
            if (npc == null && !village.isOnTrip(model.npcId)) unseen++;
            BlockPos target = npc == null ? null : held.get(model.npcId);
            Profession job = model.brain().profession();
            if (job != Profession.ARCHER && !(job == Profession.MAGE && target != null)) continue;
            Archer archer = ArcherRoster.look(village, level, model, npc != null && RoomStations.isInside(range, npc));
            // In a fight or asleep it may hold the lane for a moment longer.
            if (target != null && archer.doing() != Doing.FIGHTING && archer.doing() != Doing.ASLEEP) {
                archer = archer.at(archer.inside() ? Doing.PRACTISING : Doing.COMING, target);
            }
            archers.add(archer);
        }
        return new People(ArcherRoster.sorted(archers), unseen, VillagerBrain.isNight(level));
    }

    public static List<Problem> problems(ArcheryRangeBuilding range, Room room, People people) {
        List<Problem> problems = new ArrayList<>();
        if (!range.isShapeValid()) problems.add(Problem.ROOM);
        else if (!range.isValid()) problems.add(Problem.WAY);
        if (range.isShapeValid() && room.targets().isEmpty()) problems.add(Problem.NO_TARGET);
        if (room.usable() < room.targets().size()) problems.add(Problem.BLOCKED);
        if (people.archers().isEmpty()) problems.add(Problem.NO_ARCHER);
        else if (people.archers().stream().allMatch(one -> one.doing() != Doing.FAR && !one.mage()
                && (one.hold() == Hold.OFF || one.reason() == WorkReason.WORK_SWITCHED_OFF))) problems.add(Problem.ARCHERS_OFF);
        return List.copyOf(problems);
    }

    public static List<RangeTips.Kind> tips(Room room, People people) {
        return room.loaded() ? RangeTips.of(room.usable(), room.tables().size(), room.hay().size(), (int) people.archers().stream().filter(one -> !one.mage()).count()) : List.of();
    }
}
