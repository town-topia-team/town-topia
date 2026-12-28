package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.sculptor.settings.SculptorSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Where a hurt golem sits down in a Golem Workshop: on the plinth, or beside it when a statue or another golem has that.
 *
 * @param workshop the item frame of the workshop
 * @param seat     the tile it sits on
 * @param front    the way it looks, toward the Sculptor
 * @param way      the door it goes in by, or null for a yard or when it is inside already
 */
public record MendPlace(UUID workshop, BlockPos seat, Direction front, @Nullable GolemDoorWay way) {

    /** How far from the plinth the ones who wait may sit. */
    private static final int BESIDE = 4;

    /** The tile the Sculptor mends it from. */
    public BlockPos stand() {
        return seat.relative(front);
    }

    Vec3 middle() {
        return Vec3.atBottomCenterOf(seat);
    }

    /** The nearest place for this golem, or null when the village has nobody who mends or no room. */
    @Nullable
    static MendPlace find(ServerLevel level, VillageManager village, AbstractGolem golem) {
        if (!hasMender(village)) return null;
        List<GolemWorkshopBuilding> workshops = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            if (building instanceof GolemWorkshopBuilding one && one.isValid() && one.plinth() != null && level.isLoaded(one.plinth())) workshops.add(one);
        }
        workshops.sort(java.util.Comparator.comparingDouble(w -> w.plinth().distSqr(golem.blockPosition())));
        // A snow golem is no wider than a villager: it opens the door and walks in.
        VillageGolem.Indoors indoors = golem instanceof IronGolem iron ? VillageGolem.of(iron).indoors() : null;
        for (GolemWorkshopBuilding workshop : workshops) {
            GolemDoorWay way = null;
            boolean inside = indoors != null && indoors.door().equals(workshop.getDoorPos());
            if (indoors != null && !inside) continue;                 // out of the other room first
            if (golem instanceof IronGolem && !workshop.isYard() && !inside) {
                way = GolemDoorWay.into(level, workshop);
                if (way == null && golem.getScale() == 1) continue;
            }
            // Too big for the door: it sits down before the workshop, and the Sculptor comes out.
            boolean before = golem.getScale() > 1 && !workshop.isYard();
            MendPlace place = before ? beforeTheDoor(level, village, workshop, golem) : seatIn(level, village, workshop, golem, way);
            if (place != null) return place;
        }
        return null;
    }

    /** The plinth itself, for an upgrade: free all round, with a way in for it; else null. A Colossus is too big for a door. */
    @Nullable
    public static MendPlace forFitting(ServerLevel level, VillageManager village, GolemWorkshopBuilding workshop, IronGolem golem) {
        BlockPos plinth = workshop.plinth();
        if (plinth == null || !workshop.isValid() || !level.isLoaded(plinth)) return null;
        VillageGolem own = VillageGolem.of(golem);
        own.isStillIndoors(level);
        VillageGolem.Indoors indoors = own.indoors();
        boolean inside = indoors != null && indoors.door().equals(workshop.getDoorPos());
        if (indoors != null && !inside) return null;
        GolemDoorWay way = null;
        if (!workshop.isYard() && !inside) {
            way = GolemDoorWay.into(level, workshop);
            if (way == null || golem.getScale() != 1) return null;
        }
        if (!StandClaims.isFreeFor(level, plinth, golem.getUUID()) || isNear(plinth, GolemBook.get(level.getServer()).statues(village.getVillageId()), level)
                || isTaken(plinth, golem, level) || !GolemDoorWay.fits(level, Vec3.atBottomCenterOf(plinth))) return null;
        NavGraph graph = village.getGraph();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos stand = plinth.relative(side);
            if (!BuildingAccess.isUsableNode(graph.nodeAt(stand.getX(), stand.getY(), stand.getZ()))) return null;
        }
        Direction in = workshop.getInteriorDirection();
        return new MendPlace(workshop.getItemFrameId(), plinth, workshop.isYard() ? in : in.getOpposite(), way);
    }

    /** Around a golem that cannot walk: the Sculptor comes to where it stands. Null when he has no floor there. */
    @Nullable
    public static MendPlace whereItStands(VillageManager village, GolemWorkshopBuilding workshop, AbstractGolem golem) {
        // On a path or a slab its body is a little lower than the floor the map means.
        BlockPos seat = NavGraph.feetCell(golem);
        Direction front = frontAt(village.getGraph(), seat, golem.getDirection());
        return front == null ? null : new MendPlace(workshop.getItemFrameId(), seat, front, null);
    }

    /** Whether a Golem Sculptor lives here who may mend. */
    public static boolean hasMender(VillageManager village) {
        for (VillagerModel villager : village.getVillagers()) {
            if (villager.brain().profession() != Profession.SCULPTOR) continue;
            NpcEntity npc = villager.puppet();
            if (npc == null) continue;
            ProfessionSettings settings = SculptorSettingsSchema.of(npc);
            if (settings.getBool(SculptorSettingsSchema.WORK_ENABLED) && settings.getBool(SculptorSettingsSchema.MEND_GOLEMS)) return true;
        }
        return false;
    }

    @Nullable
    private static MendPlace seatIn(ServerLevel level, VillageManager village, GolemWorkshopBuilding workshop, AbstractGolem golem, @Nullable GolemDoorWay way) {
        BlockPos plinth = workshop.plinth();
        List<GolemStatue> statues = GolemBook.get(level.getServer()).statues(village.getVillageId());
        Direction in = workshop.getInteriorDirection(), wanted = workshop.isYard() ? in : in.getOpposite();
        List<BlockPos> seats = new ArrayList<>();
        for (int x = -BESIDE; x <= BESIDE; x++) for (int z = -BESIDE; z <= BESIDE; z++) seats.add(plinth.offset(x, 0, z));
        seats.sort(java.util.Comparator.comparingDouble(s -> s.distSqr(plinth)));
        NavGraph graph = village.getGraph();
        for (BlockPos seat : seats) {
            if (!seat.equals(plinth) && !workshop.isInRoom(seat)) continue;
            if (!StandClaims.isFreeFor(level, seat, golem.getUUID()) || isNear(seat, statues, level) || isTaken(seat, golem, level)
                    || !GolemDoorWay.fits(level, Vec3.atBottomCenterOf(seat), golem.getScale())) continue;
            Direction front = frontAt(graph, seat, wanted);
            if (front != null) return new MendPlace(workshop.getItemFrameId(), seat, front, way);
        }
        return null;
    }

    /** The side of the seat somebody can stand at, the wanted one if possible. */
    @Nullable
    private static Direction frontAt(NavGraph graph, BlockPos seat, Direction wanted) {
        for (Direction front : new Direction[]{wanted, wanted.getClockWise(), wanted.getCounterClockWise(), wanted.getOpposite()}) {
            BlockPos stand = seat.relative(front);
            if (isUsable(graph, stand)) return front;
        }
        return null;
    }

    private static boolean isUsable(NavGraph graph, BlockPos at) {
        return BuildingAccess.isUsableNode(graph.nodeAt(at.getX(), at.getY(), at.getZ()));
    }

    /** How near the workshop's door nobody sits, and how far off a ceremony may be; a Colossus is mended as far off too, or one could be made that is never healed. */
    private static final int DOOR_CLEAR = 3, CEREMONY_WITHIN = 18;

    @Nullable
    private static MendPlace beforeTheDoor(ServerLevel level, VillageManager village, GolemWorkshopBuilding workshop, AbstractGolem golem) {
        List<GolemStatue> statues = GolemBook.get(level.getServer()).statues(village.getVillageId());
        Direction out = workshop.getInteriorDirection().getOpposite();
        BlockPos door = workshop.getDoorPos() != null ? workshop.getDoorPos() : workshop.plinth();
        for (BlockPos seat : floorsRound(village.getGraph(), door, CEREMONY_WITHIN)) {
            if (seat.distSqr(door) < DOOR_CLEAR * DOOR_CLEAR || !isOpenGround(level, village, seat, golem, statues)) continue;
            Direction front = frontAt(village.getGraph(), seat, out);
            if (front != null) return new MendPlace(workshop.getItemFrameId(), seat, front, null);
        }
        return null;
    }

    /** Under the open sky, on ground nobody has sown, with room for a Colossus. */
    private static boolean isOpenGround(ServerLevel level, VillageManager village, BlockPos seat, AbstractGolem golem, List<GolemStatue> statues) {
        return level.canSeeSky(seat.above()) && !isSown(level, seat) && StandClaims.isFreeFor(level, seat, golem.getUUID()) && !isNear(seat, statues, level) && !isTaken(seat, golem, level)
                && GolemDoorWay.fits(level, Vec3.atBottomCenterOf(seat), 1 + SculptorBalance.COLOSSUS_SCALE);
    }

    private static boolean isSown(ServerLevel level, BlockPos at) {
        return level.getBlockState(at.below()).is(Blocks.FARMLAND) || level.getBlockState(at).is(Blocks.FARMLAND);
    }

    /** The map's floors round a spot, nearest first, at most two blocks up or down. */
    private static List<BlockPos> floorsRound(NavGraph graph, BlockPos middle, int reach) {
        List<BlockPos> all = new ArrayList<>();
        for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) for (int y : new int[]{0, 1, -1, 2, -2}) {
            BlockPos at = middle.offset(x, y, z);
            if (!isUsable(graph, at)) continue;
            all.add(at);
            break;
        }
        all.sort(java.util.Comparator.comparingDouble(at -> at.distSqr(middle)));
        return all;
    }

    /**
     * Where a golem can be made a Colossus: outdoors, for grown it would never get out of a door again, near the workshop, with even
     * ground for the ring of eight round it. Null when there is no such place.
     *
     * @param ring where they stand ({@link GolemFitting#ringTile})
     * @param not  spots it could not get to
     */
    @Nullable
    public static MendPlace forCeremony(ServerLevel level, VillageManager village, GolemWorkshopBuilding workshop, IronGolem golem, int[][] ring, java.util.Set<BlockPos> not) {
        BlockPos plinth = workshop.plinth();
        if (plinth == null || !workshop.isValid() || !level.isLoaded(plinth)) return null;
        List<GolemStatue> statues = GolemBook.get(level.getServer()).statues(village.getVillageId());
        NavGraph graph = village.getGraph();
        Direction in = workshop.getInteriorDirection(), front = workshop.isYard() ? in : in.getOpposite();
        spots:
        for (BlockPos seat : floorsRound(graph, workshop.isYard() || workshop.getDoorPos() == null ? plinth : workshop.getDoorPos(), CEREMONY_WITHIN)) {
            if (not.contains(seat) || !isOpenGround(level, village, seat, golem, statues)) continue;
            for (int[] step : ring) {
                BlockPos tile = GolemFitting.ringTile(seat, front, step);
                if (!isUsable(graph, tile) || isSown(level, tile) || !level.canSeeSky(tile.above()) || !StandClaims.isFreeFor(level, tile, golem.getUUID())) continue spots;
            }
            return new MendPlace(workshop.getItemFrameId(), seat, front, null);
        }
        return null;
    }

    /** Whether a hurt golem sits here or is on its way to: no statue is begun around it. */
    public static boolean isSeatNear(ServerLevel level, BlockPos plinth) {
        for (AbstractGolem golem : level.getEntitiesOfClass(AbstractGolem.class, new net.minecraft.world.phys.AABB(plinth).inflate(128), AbstractGolem::isAlive)) {
            MendPlace place = of(golem);
            if (place != null && Math.abs(place.seat().getX() - plinth.getX()) <= 2 && Math.abs(place.seat().getZ() - plinth.getZ()) <= 2
                    && Math.abs(place.seat().getY() - plinth.getY()) <= 3) return true;
        }
        return false;
    }

    /** Where this golem is being mended or on its way to be, or null. */
    @Nullable
    public static MendPlace of(AbstractGolem golem) {
        return golem instanceof IronGolem iron ? VillageGolem.of(iron).mendPlace() : SmallGolem.of(golem) instanceof SmallGolem small ? small.mendPlace() : null;
    }

    /** Somebody has built a statue on this seat meanwhile. */
    boolean isBuiltOver(ServerLevel level, VillageManager village) {
        return isNear(seat, GolemBook.get(level.getServer()).statues(village.getVillageId()), level);
    }

    /** A statue there, also one that has only its legs yet: its arms still have to go up. */
    private static boolean isNear(BlockPos seat, List<GolemStatue> statues, ServerLevel level) {
        for (GolemStatue statue : statues) {
            if (statue.dimension().equals(level.dimension()) && Math.abs(statue.base().getX() - seat.getX()) <= 2
                    && Math.abs(statue.base().getZ() - seat.getZ()) <= 2 && Math.abs(statue.base().getY() - seat.getY()) <= 3) return true;
        }
        return false;
    }

    /** Another golem has chosen a seat too close to this one. */
    private static boolean isTaken(BlockPos seat, AbstractGolem golem, ServerLevel level) {
        for (AbstractGolem other : level.getEntitiesOfClass(AbstractGolem.class, new net.minecraft.world.phys.AABB(seat).inflate(24), g -> g != golem && g.isAlive())) {
            MendPlace theirs = of(other);
            if (theirs != null && (theirs.seat().distSqr(seat) < 4 || theirs.stand().equals(seat))) return true;
        }
        return false;
    }
}
