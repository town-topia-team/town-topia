package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.village.villagers.cleric.rescue.RescueRules;
import com.alex.test.village.villagers.guard.alert.GuardThreatRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Where a golem takes somebody it has picked up ({@link GolemRescueGoal}): away from the monsters and towards the Cleric, or before a door. */
final class RescueSpots {

    /** Where the golem stands, turned {@code yaw}, to lay him down before it; how long the Cleric runs there. */
    record Spot(Vec3 stands, float yaw, Vec3 lies, int clericTicks) {}

    private static final double[] FAR = {RescueRules.CARRY_LEAST, 12, 16, 21, 27, 34};
    private static final int WAYS = 16, TRIES = 14;
    /** So far up or down from him at most, and this near to a monster on the way is a detour nobody wants. */
    private static final double UP = 8, CLOSE_PAST = 4;
    private static final int PAST_ONE = 80;

    private RescueSpots() {}

    /** Every monster that counts round {@code middle}. */
    static List<Mob> monsters(ServerLevel level, VillageManager village, Vec3 middle, double far) {
        return level.getEntitiesOfClass(Mob.class, AABB.ofSize(middle, far * 2, 24, far * 2), m -> m.isAlive() && GuardThreatRules.isHostileMonster(village, m));
    }

    static double nearest(List<Mob> monsters, Vec3 at) {
        double least = Double.MAX_VALUE;
        for (Mob one : monsters) least = Math.min(least, one.distanceToSqr(at));
        return Math.sqrt(least);
    }

    /** The quiet place that has him in the Cleric's hands first; without one the Infirmary's door, else the bell; null when nothing does it in time. */
    @Nullable
    static Spot find(ServerLevel level, VillageManager village, IronGolem golem, KnockedDown one, Vec3 from, int left, @Nullable Vec3 notThere) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null) return null;
        List<Mob> monsters = monsters(level, village, from, FAR[FAR.length - 1] + RescueRules.QUIET);
        record Try(Vec3 at, int cleric, double cost) {}
        List<Try> tries = new ArrayList<>();
        double toHim = one.isCarried() ? 0 : Math.sqrt(golem.distanceToSqr(from));
        // Put down on the way before: how long they had him. In its arms already that is in {@code left}.
        int before = one.isCarried() ? 0 : one.borneFor();
        for (double far : FAR) for (int i = 0; i < WAYS; i++) {
            double angle = Mth.TWO_PI * i / WAYS;
            BlockPos on = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(from.x + Math.cos(angle) * far, from.y, from.z + Math.sin(angle) * far));
            Vec3 at = Vec3.atBottomCenterOf(on);
            if (Math.abs(at.y - from.y) > UP || !village.contains(on) || nearest(monsters, at) < RescueRules.QUIET) continue;
            // That way it did not get through.
            if (notThere != null && way(from, at).dot(way(from, notThere)) > 0.5) continue;
            int cleric = clericTicks(one, village, at);
            if (!RescueRules.golemMakesIt(left, toHim, far, cleric, before)) continue;
            int golemThere = RescueRules.golemTicks(toHim) + RescueRules.GOLEM_LIFT + RescueRules.golemTicks(far);
            double cost = Math.max(golemThere, cleric);
            for (Mob m : monsters) if (past(from, at, m.position())) cost += PAST_ONE;
            tries.add(new Try(at, cleric, cost + golemThere * 0.2));
        }
        tries.sort(Comparator.comparingDouble(Try::cost));
        for (int i = 0; i < Math.min(TRIES, tries.size()); i++) {
            Try t = tries.get(i);
            Spot spot = standing(level, map, one, t.at, t.cleric);
            if (spot != null) return spot;
        }
        Building infirmary = infirmary(village, from);
        Spot door = infirmary == null ? null : before(level, village, golem, one, infirmary.getDoorPos());
        if (door == null || !inTime(door, left, toHim, from, before)) door = before(level, village, golem, one, village.getBellPos());
        return door == null || !inTime(door, left, toHim, from, before) || nearest(monsters, door.lies) < RescueRules.CLEAR ? null : door;
    }

    private static boolean inTime(Spot spot, int left, double toHim, Vec3 from, int before) {
        return RescueRules.golemMakesIt(left, toHim, spot.lies.distanceTo(from), spot.clericTicks, before);
    }

    private static int clericTicks(KnockedDown one, VillageManager village, Vec3 at) {
        double cleric = one.clericFrom(village, at);
        return cleric == Double.MAX_VALUE ? Integer.MAX_VALUE / 4 : RescueRules.routeTicks(cleric);
    }

    private static Vec3 way(Vec3 from, Vec3 to) {
        return new Vec3(to.x - from.x, 0, to.z - from.z).normalize();
    }

    /** The straight way from {@code a} to {@code b} leads right past {@code m}; where it sets out they stand anyway. */
    private static boolean past(Vec3 a, Vec3 b, Vec3 m) {
        Vec3 way = new Vec3(b.x - a.x, 0, b.z - a.z), to = new Vec3(m.x - a.x, 0, m.z - a.z);
        double along = to.dot(way) / way.lengthSqr();
        return along > 0.2 && along < 1 && to.subtract(way.scale(along)).lengthSqr() < CLOSE_PAST * CLOSE_PAST;
    }

    @Nullable
    static Building infirmary(VillageManager village, Vec3 from) {
        Building best = null;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof InfirmaryBuilding) || !building.isValid() || building.getDoorPos() == null) continue;
            if (best == null || building.getDoorPos().distToCenterSqr(from) < best.getDoorPos().distToCenterSqr(from)) best = building;
        }
        return best;
    }

    /** A few blocks from a door or the bell, not right in the way. */
    @Nullable
    static Spot before(ServerLevel level, VillageManager village, IronGolem golem, KnockedDown one, @Nullable BlockPos middle) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null || middle == null || !level.isLoaded(middle)) return null;
        List<Vec3> at = new ArrayList<>();
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            double away = Math.sqrt(x * x + z * z);
            if (away < 3 || away > 7) continue;
            for (int y = 2; y >= -3; y--) {
                BlockPos pos = middle.offset(x, y, z);
                if (!level.isLoaded(pos) || !village.contains(pos)) break;
                Vec3 stand = Vec3.atBottomCenterOf(pos);
                if (!GolemDoorWay.fits(level, stand) || !level.canSeeSky(pos)) continue;
                at.add(stand);
                break;
            }
        }
        Vec3 door = Vec3.atBottomCenterOf(middle);
        at.sort(Comparator.comparingDouble(door::distanceToSqr));
        for (int i = 0; i < Math.min(TRIES, at.size()); i++) {
            Spot spot = standing(level, map, one, at.get(i), clericTicks(one, village, at.get(i)));
            if (spot != null) return spot;
        }
        return null;
    }

    /** It can walk there and has room to lay him down one way or another. */
    @Nullable
    private static Spot standing(ServerLevel level, GolemNavigation map, KnockedDown one, Vec3 at, int cleric) {
        Vec3 stands = null;
        for (int up = 1; up >= -1 && stands == null; up--) if (GolemDoorWay.fits(level, at.add(0, up, 0))) stands = at.add(0, up, 0);
        if (stands == null || !map.canWalkTo(stands)) return null;
        Float yaw = room(level, one, stands, 0, GolemRescueGoal.A);
        return yaw == null ? null : new Spot(stands, yaw, GolemRescueGoal.ahead(stands, yaw), cleric);
    }

    /** The way to turn at {@code stands}, nearest to {@code now}, with room before it for him, whichever way he lies, and for the Cleric beside him. */
    @Nullable
    static Float room(ServerLevel level, KnockedDown one, Vec3 stands, float now, boolean from) {
        for (int i = 0; i < 16; i++) {
            float yaw = now + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 22.5F;
            if (one.hasRoom(level, GolemRescueGoal.ahead(stands, yaw), GolemRescueGoal.lies(yaw, from))) return Mth.wrapDegrees(yaw);
        }
        return null;
    }
}
