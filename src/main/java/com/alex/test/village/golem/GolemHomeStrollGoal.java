package com.alex.test.village.golem;

import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.walk.GolemNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Set;

/**
 * Takes the place of the golem's own wandering. With a home village it
 * wanders to spots inside that border, now and then toward the Town Hall;
 * without one it wanders exactly as before (the vanilla goal it wraps).
 */
final class GolemHomeStrollGoal extends Goal {

    /** The same pause between walks as the vanilla golem stroll. */
    private static final int INTERVAL = 240;
    /** Chance a walk heads toward the Town Hall instead of anywhere nearby. */
    private static final float TOWARD_CENTRE_CHANCE = 0.3F;
    private static final int TRIES = 4;
    /** Tiles looked at for the way to a spot a dozen blocks off; one that takes more is too far round for a stroll. */
    private static final int LOOKS_AT = 800;

    private final PathfinderMob golem;
    private final GolemHome home;
    private final Goal vanilla;
    /** Whether the running walk is the vanilla one. */
    private boolean usingVanilla;
    @Nullable private Vec3 target;

    GolemHomeStrollGoal(PathfinderMob golem, GolemHome home, Goal vanilla) {
        this.golem = golem;
        this.home = home;
        this.vanilla = vanilla;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        VillageManager village = home.current();
        if (village == null) {
            usingVanilla = true;
            return vanilla.canUse();
        }
        usingVanilla = false;
        if (golem.isVehicle() || golem.isPassenger() || golem.getRandom().nextInt(reducedTickDelay(INTERVAL)) != 0) return false;
        target = spotInside(village);
        return target != null;
    }

    @Nullable
    private Vec3 spotInside(VillageManager village) {
        if (golem.getNavigation() instanceof GolemNavigation own && own.isOnTheMap()) {
            boolean home = golem.getRandom().nextFloat() < TOWARD_CENTRE_CHANCE;
            for (int i = 0; i < TRIES; i++) {
                BlockPos spot = own.strollSpot(home ? 12 : 10, home ? village.getBellPos() : null);
                if (spot == null) return null;
                if (!isBehindADoor(village, own, spot)) return Vec3.atBottomCenterOf(spot);
            }
            return null;
        }
        for (int i = 0; i < TRIES; i++) {
            Vec3 spot = golem.getRandom().nextFloat() < TOWARD_CENTRE_CHANCE
                    ? LandRandomPos.getPosTowards(golem, 12, 7, Vec3.atBottomCenterOf(village.getBellPos()))
                    : LandRandomPos.getPos(golem, 10, 7);
            if (spot != null && village.contains(BlockPos.containing(spot))) return spot;
        }
        return null;
    }

    /** The spots are ones a villager gets to; a small golem on a stroll opens nothing and would stand before the shut door until it gives up. */
    private boolean isBehindADoor(VillageManager village, GolemNavigation own, BlockPos spot) {
        NavGraph graph = village.getGraph();
        // A big golem's spots are on its own map already, which has no doors.
        if (graph == null || golem instanceof IronGolem) return false;
        RouteRules rules = RouteRules.raider(village, graph, own.mayOpenDoors() || isInARoom(village));
        AStarPathfinder.Route route = AStarPathfinder.findRouteOrNear(graph, golem.blockPosition(), spot, false, Set.of(), rules, LOOKS_AT);
        if (route == null || route.tiles().isEmpty()) return false;
        return route.tiles().get(route.tiles().size() - 1).feetPos().distManhattan(spot) > 2;
    }

    /** Then it may open the door to get out, as {@link GolemNavigation} has it. */
    private boolean isInARoom(VillageManager village) {
        BlockPos at = golem.blockPosition();
        return !golem.level().canSeeSky(at) && village.getBuildings().stream().anyMatch(b -> b.isInRoom(at));
    }

    @Override
    public void start() {
        if (usingVanilla) vanilla.start();
        else golem.getNavigation().moveTo(target.x, target.y, target.z, home.pace());
    }

    @Override
    public boolean canContinueToUse() {
        return usingVanilla ? vanilla.canContinueToUse()
                : !golem.getNavigation().isDone() && !golem.isVehicle();
    }

    @Override
    public void tick() {
        if (usingVanilla) vanilla.tick();
    }

    @Override
    public void stop() {
        if (usingVanilla) vanilla.stop();
        else golem.getNavigation().stop();
    }
}
