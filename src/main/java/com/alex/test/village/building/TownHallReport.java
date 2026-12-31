package com.alex.test.village.building;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.town.MayorBook;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.village.VillageCrowding;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.claims.ClaimLock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server: everything the Town Hall's window shows, by the same rules the Mayor sleeps by. Never loads a chunk. */
public final class TownHallReport {
    private TownHallReport() {}

    /** What a hall bed is. Only the Mayor sleeps here, so once it has a bed the others are spare. BLOCKED: the Mayor's too, but nobody can get into it. */
    public enum BedState { MAYOR, FREE, SPARE, IN_USE, BLOCKED, GONE }

    /** {@code foot}: null while its chunk is not loaded or the bed is gone. {@code owner}: who holds it, else empty. */
    public record Bed(BlockPos head, @Nullable BlockPos foot, BedState state, String owner) {
        /** Whether it can be given to the Mayor. */
        public boolean giveable() { return state == BedState.FREE || state == BedState.SPARE || state == BedState.IN_USE; }
    }

    /** Where the Mayor is. */
    public enum Where { AWAY, IN_HALL, OUT, ASLEEP }

    /** How it spends tonight, as far as it is worth telling. */
    public enum Night { FINE, FLOOR, STANDING }

    /** {@code npcId}: what its bed is held under, null while it is not loaded: only then its bed can't be changed. {@code entityId}: -1 the same way. */
    public record Mayor(String name, int entityId, @Nullable UUID npcId, Where where, Night night) {}

    /** What changes seldom and costs more to find out: looked at every few seconds. {@code fits}: 0 while not measured. */
    public record Room(int fits, int crowded) {}

    /** Everything the window shows. {@code loaded}: all of the hall is in memory. {@code claims}: this world has owners at all. {@code mayGive}: this player may change beds here. {@code way}: whether the Mayor's window opens from here. */
    public record Snapshot(boolean valid, boolean loaded, List<BlockPos> floor, List<Bed> beds, Mayor mayor, String owner,
                           boolean claims, boolean mayGive, int villagers, Room room, List<TownHallTips.Kind> tips, MayorBook.HallWay way) {}

    public static Snapshot look(ServerPlayer viewer, VillageManager village, TownHallBuilding hall) {
        return look(viewer, village, hall, null);
    }

    /** {@code known}: the room as it was looked at a moment ago, or null to look again. */
    public static Snapshot look(ServerPlayer viewer, VillageManager village, TownHallBuilding hall, @Nullable Room known) {
        ServerLevel level = viewer.serverLevel();
        MayorEntity body = HouseRoomMenu.mayorOf(level, village);
        List<Bed> beds = beds(level, village, hall, body);
        List<BlockPos> floor = hall.getNavMeshBlocks().stream()
                .filter(tile -> !level.isLoaded(tile.below()) || !(level.getBlockState(tile.below()).getBlock() instanceof BedBlock))
                .sorted().toList();
        boolean loaded = level.isLoaded(hall.getDoorPos()) && floor.stream().allMatch(level::isLoaded);
        Room room = known != null ? known : room(level, village, hall);
        Mayor mayor = mayor(body, beds, floor);
        int standing = (int) beds.stream().filter(bed -> bed.state() != BedState.GONE).count();
        boolean gone = beds.stream().anyMatch(bed -> bed.state() == BedState.GONE);
        List<TownHallTips.Kind> tips = TownHallTips.of(new TownHallTips.Facts(hall.isValid(), standing, gone,
                beds.stream().anyMatch(bed -> bed.state() == BedState.BLOCKED),
                mayor.night() == Night.FLOOR, mayor.night() == Night.STANDING, room.crowded(),
                hall.getSpace().lowTiles(), hall.getSpace().floorTiles()));
        return new Snapshot(hall.isValid(), loaded, floor, beds, mayor, village.claim().hasOwner() ? village.claim().ownerName() : "",
                VillageManagerRegistry.get(viewer.server).claimsEnabled(), ClaimLock.mayIn(viewer, village, ClaimLock.Act.MANAGE),
                villagers(village), room, tips, MayorBook.wayFromHall(viewer, village, hall, body));
    }

    private static List<Bed> beds(ServerLevel level, VillageManager village, TownHallBuilding hall, @Nullable MayorEntity body) {
        Map<UUID, BlockPos> claims = new HashMap<>(village.buildingBedClaims(hall.getItemFrameId()));
        // What an earlier Mayor still holds comes free at bedtime: not this one's bed.
        if (body != null) claims.keySet().retainAll(Set.of(body.getNpcId()));
        Map<BlockPos, UUID> owners = new HashMap<>();
        claims.forEach((sleeper, bed) -> owners.put(bed, sleeper));
        boolean taken = !claims.isEmpty();
        List<Bed> beds = new ArrayList<>();
        for (BlockPos head : hall.getBeds()) {
            boolean loaded = level.isLoaded(head);
            BlockState state = loaded ? level.getBlockState(head) : null;
            boolean there = state == null || state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
            UUID owner = owners.remove(head);
            if (owner == null && !there) continue;
            BedState is = owner != null ? there ? BedState.MAYOR : BedState.GONE
                    : taken ? BedState.SPARE : state != null && state.getValue(BedBlock.OCCUPIED) ? BedState.IN_USE : BedState.FREE;
            BlockPos foot = there && state != null ? head.relative(BedBlock.getConnectedDirection(state)) : null;
            beds.add(new Bed(head, foot, is, owner == null ? "" : nameOf(village, body, owner)));
        }
        // A bed the last look at the room did not find: broken, or with something on every side.
        owners.forEach((bed, owner) -> beds.add(lost(level, hall, bed, nameOf(village, body, owner))));
        return List.copyOf(beds);
    }

    private static Bed lost(ServerLevel level, TownHallBuilding hall, BlockPos head, String owner) {
        // Not known to be gone.
        if (!level.isLoaded(head)) return new Bed(head, null, BedState.MAYOR, owner);
        BlockState state = level.getBlockState(head);
        if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART) != BedPart.HEAD) return new Bed(head, null, BedState.GONE, owner);
        // A room that is not ready has no tiles to judge by.
        boolean reached = !hall.isValid() || hall.canGetInto(level, head);
        return new Bed(head, head.relative(BedBlock.getConnectedDirection(state)), reached ? BedState.MAYOR : BedState.BLOCKED, owner);
    }

    /** The Mayor is none of the village's villagers, so a bed nobody here holds is its. */
    private static String nameOf(VillageManager village, @Nullable MayorEntity body, UUID owner) {
        if (body != null && body.getNpcId().equals(owner)) return body.titledName();
        VillagerModel model = village.getModel(owner);
        return model != null ? VillageManager.displayName(model) : "";
    }

    private static Mayor mayor(@Nullable MayorEntity body, List<Bed> beds, List<BlockPos> floor) {
        if (body == null) return new Mayor("", -1, null, Where.AWAY, Night.FINE);
        Where where = body.isSleeping() ? Where.ASLEEP : isIn(body.blockPosition(), floor) ? Where.IN_HALL : Where.OUT;
        // A floor spot first: it keeps its bed on a night it cannot get to it.
        Night night = !body.isInNight() ? Night.FINE
                : body.hallSleepSpot() != null && !body.isSleeping() ? Night.FLOOR
                : body.isSleeping() || beds.stream().anyMatch(bed -> bed.state() == BedState.MAYOR || bed.state() == BedState.BLOCKED) ? Night.FINE : Night.STANDING;
        return new Mayor(body.titledName(), body.getId(), body.getNpcId(), where, night);
    }

    /** On a tile of the hall or one step beside: a stair is no tile of the room. As the window draws it. */
    private static boolean isIn(BlockPos at, List<BlockPos> floor) {
        return floor.stream().anyMatch(tile -> Math.abs(tile.getX() - at.getX()) <= 1 && Math.abs(tile.getZ() - at.getZ()) <= 1 && Math.abs(tile.getY() - at.getY()) <= 1);
    }

    private static Room room(ServerLevel level, VillageManager village, TownHallBuilding hall) {
        int crowded = 0;
        for (VillageCrowding.Incident incident : village.crowding().recentIncidents(village, level.getGameTime())) {
            if (incident.buildingId().equals(hall.getItemFrameId())) crowded = Math.max(crowded, incident.bodies());
        }
        return new Room(hall.getSpace().fits(), crowded);
    }

    /** As the Mayor's Overview counts them. */
    private static int villagers(VillageManager village) {
        int count = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc.isAlive() && !npc.isRemoved()) count++;
        }
        return count;
    }
}
