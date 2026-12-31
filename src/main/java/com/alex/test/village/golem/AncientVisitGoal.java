package com.alex.test.village.golem;

import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.relichunter.Columns;
import com.alex.test.village.villagers.relichunter.DigSites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/**
 * Once a day the old golem goes back to the Dig Site it was dug up from, kneels at its edge and puts a hand on the ground. The next block a
 * Delver digs there surely holds something. A ring with a gate is no way in for it: then it kneels just outside. Never in the pit, nor where
 * the Delvers go in or climb down.
 */
final class AncientVisitGoal extends Goal {

    private static final int LOOKS_EVERY = 200, RETRY = 1200, WALK_TICKS = 2400, TURN_TICKS = 40, ROUND_THE_SITE = 4, KEEPS_CLEAR = 3;

    private enum Step { WALK, TURN, KNEEL }

    private final IronGolem golem;
    private final VillageGolem own;
    private Step step = Step.WALK;
    @Nullable private DigSiteBuilding site;
    @Nullable private Vec3 spot;
    private GolemMove way = GolemMove.EARTH_LISTEN;
    private float yaw;
    private int ticks, nextLook;
    private boolean over;

    AncientVisitGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        nextLook = golem.tickCount + 100 + golem.getRandom().nextInt(LOOKS_EVERY);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (!own.isAncient() || golem.tickCount < nextLook || !(golem.level() instanceof ServerLevel level)) return false;
        nextLook = golem.tickCount + LOOKS_EVERY;
        long time = level.getDayTime(), hour = time % 24000;
        if (!WalkFeel.ancientGolem || own.isAtTheDigSiteOn(VillageDays.dayIndex(time)) || hour < AncientVisit.FIRST_HOUR || hour > AncientVisit.LAST_HOUR
                || own.move() != null || !isCalm() || golem.getScale() != 1 || own.isStillIndoors(level)) return false;
        VillageManager village = own.village();
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (village == null || map == null || GuardAlertSystem.isVillageAlarmed(village, level)) return false;
        site = null;
        for (Building building : village.getBuildings())
            if (building instanceof DigSiteBuilding one && one.isValid() && DigSites.huntersAt(one, level.getGameTime()) > 0
                    && (site == null || golem.distanceToSqr(Vec3.atCenterOf(one.getDoorPos())) < golem.distanceToSqr(Vec3.atCenterOf(site.getDoorPos())))) site = one;
        if (site == null) return false;
        nextLook = golem.tickCount + RETRY;
        spot = findSpot(level, village, map, site);
        return spot != null;
    }

    private boolean isCalm() {
        return golem.getTarget() == null && golem.hurtTime == 0 && !golem.isLeashed() && !golem.isPassenger() && !golem.isVehicle()
                && !golem.isInWater() && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false);
    }

    // ---- where ----------------------------------------------------------------------------------------------------

    private record Place(Vec3 at, double toPit) {}

    /** On the rim, as near to the pit as it gets; where no way leads into the ring, outside it. */
    @Nullable
    private Vec3 findSpot(ServerLevel level, VillageManager village, GolemNavigation map, DigSiteBuilding site) {
        int minX = Integer.MAX_VALUE, minZ = minX, maxX = Integer.MIN_VALUE, maxZ = maxX;
        for (long column : site.rimColumns()) {
            minX = Math.min(minX, Columns.x(column));
            maxX = Math.max(maxX, Columns.x(column));
            minZ = Math.min(minZ, Columns.z(column));
            maxZ = Math.max(maxZ, Columns.z(column));
        }
        if (minX > maxX || site.pitCells().isEmpty()) return null;
        List<Place> places = new ArrayList<>();
        for (int x = minX - ROUND_THE_SITE; x <= maxX + ROUND_THE_SITE; x++) for (int z = minZ - ROUND_THE_SITE; z <= maxZ + ROUND_THE_SITE; z++) {
            if (site.isRingHole(x, z)) continue;
            Vec3 at = stand(level, village, site, x, z);
            if (at == null) continue;
            Vec3 pit = pit(site, at);
            float faces = yawTo(at, pit);
            if (hasRoomForItsHand(level, at, faces, GolemMove.EARTH_LISTEN) && hasRoomForItsHand(level, at, faces, GolemMove.EARTH_STROKE))
                places.add(new Place(at, Math.hypot(pit.x - at.x, pit.z - at.z)));
        }
        // Not to the very same blade of grass every day.
        places.sort(Comparator.comparingDouble(p -> p.toPit + golem.getRandom().nextFloat() * 1E-3));
        List<Place> open = new ArrayList<>();
        int tried = 0;
        for (Place place : places) {
            if (!open.isEmpty() && place.toPit > open.get(0).toPit + 1.5 || open.size() >= 4 || tried > 64) break;
            tried++;
            if (map.canWalkTo(place.at)) open.add(place);
        }
        return open.isEmpty() ? null : open.get(golem.getRandom().nextInt(open.size())).at;
    }

    @Nullable
    private static Vec3 stand(ServerLevel level, VillageManager village, DigSiteBuilding site, int x, int z) {
        BlockPos gate = site.getDoorPos(), ladder = site.ladderTop();
        if (Math.max(Math.abs(x - gate.getX()), Math.abs(z - gate.getZ())) < KEEPS_CLEAR
                || ladder != null && Math.max(Math.abs(x - ladder.getX()), Math.abs(z - ladder.getZ())) < KEEPS_CLEAR) return null;
        for (int y = site.rimY() + 2; y >= site.rimY() - 2; y--) {
            BlockPos at = new BlockPos(x, y, z);
            if (!level.isLoaded(at) || !village.contains(at)) return null;
            if (GolemDoorWay.fits(level, Vec3.atBottomCenterOf(at))) return Vec3.atBottomCenterOf(at);
        }
        return null;
    }

    private static Vec3 pit(DigSiteBuilding site, Vec3 from) {
        Vec3 best = from;
        double nearest = Double.MAX_VALUE;
        for (long cell : site.pitCells()) {
            double x = Columns.x(cell) + 0.5, z = Columns.z(cell) + 0.5, far = (x - from.x) * (x - from.x) + (z - from.z) * (z - from.z);
            if (far >= nearest) continue;
            nearest = far;
            best = new Vec3(x, from.y, z);
        }
        return best;
    }

    private static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90;
    }

    private static Vec3 hand(Vec3 at, float yaw, GolemMove way) {
        double turn = yaw * Mth.DEG_TO_RAD, ahead = AncientVisit.AHEAD, aside = AncientVisit.aside(way);
        return at.add(-Math.sin(turn) * ahead - Math.cos(turn) * aside, 0, Math.cos(turn) * ahead - Math.sin(turn) * aside);
    }

    /** Ground under its hand, not the air over the pit, and no fence where its arm and its head come down. */
    private static boolean hasRoomForItsHand(ServerLevel level, Vec3 at, float yaw, GolemMove way) {
        Vec3 hand = hand(at, yaw, way);
        return !level.noBlockCollision(null, AABB.ofSize(hand.add(0, -0.1, 0), 0.2, 0.15, 0.2))
                && level.noBlockCollision(null, new AABB(hand.x - 0.25, hand.y + 0.05, hand.z - 0.25, hand.x + 0.25, hand.y + 1.8, hand.z + 0.25));
    }

    // ---- the visit ------------------------------------------------------------------------------------------------

    @Override
    public void start() {
        over = false;
        own.setOffToTheDigSite(true);
        yaw = yawTo(spot, pit(site, spot));
        next(Step.WALK);
        walk();
    }

    private void next(Step now) {
        step = now;
        ticks = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (over || !golem.isAlive() || site == null || spot == null || !site.isValid() || !isCalm()) return false;
        VillageManager village = own.village();
        return village != null && !((golem.tickCount + golem.getId()) % 10 == 0 && GuardAlertSystem.isVillageAlarmed(village, (ServerLevel) golem.level()));
    }

    private void walk() {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null || !map.walkTo(spot, own.pace())) over = true;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        ticks++;
        if (step == Step.WALK) {
            double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ();
            if (dx * dx + dz * dz < 0.15 * 0.15 && Math.abs(golem.getY() - spot.y) < 0.6 && golem.onGround()) next(Step.TURN);
            else if (ticks > WALK_TICKS) over = true;
            else if (!GolemVisitGoal.lastSteps(golem, spot, own.pace()) && golem.getNavigation().isDone() && ticks % 20 == 0) walk();
            return;
        }
        golem.getNavigation().stop();
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, 10));
        golem.yBodyRot = golem.yHeadRot = golem.getYRot();
        if (step == Step.TURN) {
            boolean turned = Math.abs(Mth.wrapDegrees(golem.getYRot() - yaw)) < 1;
            if (!turned && ticks < TURN_TICKS) return;
            // Somebody has built or dug there while it was on its way.
            way = AncientVisit.way(golem.getUUID().getLeastSignificantBits(), VillageDays.dayIndex(level.getDayTime()));
            if (!turned || !GolemDoorWay.fits(level, golem.position()) || !hasRoomForItsHand(level, golem.position(), yaw, way)) {
                over = true;
                return;
            }
            own.play(way);
            next(Step.KNEEL);
            return;
        }
        for (int touch : AncientVisit.touches(way)) if (ticks == touch) touch(level);
        if (ticks == AncientVisit.FELT_AT) feel(level);
        if (own.move() != way) over = true;
    }

    private void touch(ServerLevel level) {
        Vec3 hand = hand(golem.position(), yaw, way);
        BlockState ground = level.getBlockState(BlockPos.containing(hand.x, hand.y - 0.1, hand.z));
        if (ground.isAir()) return;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), hand.x, hand.y + 0.1, hand.z, 7, 0.15, 0.03, 0.15, 0.02);
        level.playSound(null, hand.x, hand.y, hand.z, ground.getSoundType(level, BlockPos.containing(hand), golem).getHitSound(), SoundSource.NEUTRAL, way == GolemMove.EARTH_KNOCK ? 0.7F : 0.4F, 0.7F);
    }

    private void feel(ServerLevel level) {
        VillageManager village = own.village();
        if (village == null) return;
        own.wasAtTheDigSite(VillageDays.dayIndex(level.getDayTime()));
        village.digSiteBook().promise(site.getItemFrameId());
        village.markPersistentDataDirty();
    }

    @Override
    public void stop() {
        own.setOffToTheDigSite(false);
        if (step == Step.KNEEL && own.move() == way) own.stop();
        if (step == Step.WALK) golem.getNavigation().stop();
        site = null;
        spot = null;
    }
}
