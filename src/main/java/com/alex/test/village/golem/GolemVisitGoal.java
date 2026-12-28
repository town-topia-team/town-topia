package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.TavernDances;
import com.alex.test.village.building.Building;
import com.alex.test.village.raid.WideMapWalk;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.pathfinder.Path;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The golem goes indoors where it has a reason to: its friend's house by day, the tavern in the evening. It walks up to
 * the door, goes through it ({@link GolemDoorCrossing}), stays a while and comes out again. A golem that is indoors for
 * any reason (a fight broke the visit off, the world was saved) always comes back out through here first.
 * One that a Bard lent a hand with goes to the tavern every evening there is music, and dances to it.
 */
final class GolemVisitGoal extends Goal {

    private static final int WAIT = 5000, RETRY = 600, WALK_TICKS = 400, FAR_WALK_TICKS = 1600, STAYS = 400, STAYS_MORE = 500;
    /** Between two tries to get out, and between two looks whether the fight is out there. */
    private static final int OUT_RETRY = 60, LOOKS_EVERY = 10;

    /** A round of the dance, and how long a dancer stays more. */
    static final int DANCES_MORE = 900, LISTENS_EVERY = 100;

    private enum Step { WALK, IN, STAY, OUT }

    private final IronGolem golem;
    private final VillageGolem own;
    /** Only gets it out, and fast: what it has to fight is outside. Above fighting. */
    private final boolean urgent;
    /** To music from anywhere in the village: Minecraft's own path sees 16 blocks far. */
    private final WideMapWalk wide;
    private boolean fromFar;
    private Step step = Step.WALK;
    @Nullable private Building place;
    @Nullable private GolemDoorWay way;
    @Nullable private GolemDoorCrossing crossing;
    private int ticks, stays, nextAt, outAt, listensAt;
    /** Ticks into the dance, 0 for none; the day it last went to one. */
    private int danced;
    private long dancedOn = -1;
    private boolean over;

    GolemVisitGoal(IronGolem golem, VillageGolem own, boolean urgent) {
        this.golem = golem;
        this.own = own;
        this.urgent = urgent;
        this.wide = new WideMapWalk(golem, own::village);
        nextAt = golem.tickCount + 1200 + golem.getRandom().nextInt(WAIT);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (!(golem.level() instanceof ServerLevel level) || golem.isPassenger() || golem.isLeashed()) return false;
        if (own.isStillIndoors(level)) {
            LivingEntity target = golem.getTarget();
            if (golem.tickCount < outAt || urgent != (target != null)) return false;
            outAt = golem.tickCount + LOOKS_EVERY;
            if (urgent && (!isOutOfReach(target) || canWalkTo(target.blockPosition(), 1))) return false;
            way = own.indoors().again(level);
            if (way != null) return true;
            own.foundNoWayOut();
            outAt = golem.tickCount + OUT_RETRY;
            return false;
        }
        // In a room it never went into by itself (built round it, put there): it learns the door, and next time comes out by it.
        if (!urgent && golem.getScale() == 1 && golem.getTarget() == null && golem.tickCount >= outAt) {
            outAt = golem.tickCount + OUT_RETRY;
            VillageManager here = own.village();
            if (here != null && here.getBuildings().stream().anyMatch(b -> b.getNavMeshBlocks().contains(golem.blockPosition()))) own.wokeUp(level, here);
        }
        if (golem.getScale() != 1) return false;                      // the doorways are measured for one of the usual size
        boolean asked = own.wishes(VillageGolem.Wish.VISIT);
        Building music = urgent || asked || golem.tickCount < listensAt ? null : music(level);
        if (urgent || !asked && music == null && golem.tickCount < nextAt || golem.getTarget() != null || golem.hurtTime > 0) return false;
        if (music == null) nextAt = golem.tickCount + RETRY;
        else listensAt = golem.tickCount + RETRY;                    // if this comes to nothing, not again at once
        VillageManager village = own.village();
        if (village == null || GuardAlertSystem.isVillageAlarmed(village, level)
                || SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false)) return false;
        place = asked ? nearest(level, village) : music != null ? music : choose(level, village);
        if (place == null) return false;
        way = GolemDoorWay.into(level, place);
        if (way == null || way.isTaken(level, golem)) return false;
        fromFar = music != null && !isNear(way.outside());
        return fromFar || canWalkTo(way.outside());
    }

    private boolean isNear(net.minecraft.world.phys.Vec3 spot) {
        double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ();
        return dx * dx + dz * dz <= 9 * 9;
    }

    /** The tavern where a Bard plays right now, for a golem that dances and has not been to one today. */
    @Nullable
    private Building music(ServerLevel level) {
        if (own.helper() != GolemHelper.BARD) return null;
        listensAt = golem.tickCount + LISTENS_EVERY;
        VillageManager village = own.village();
        if (village == null || dancedOn == level.getDayTime() / 24000) return null;
        for (Building building : village.getBuildings()) if (building instanceof TavernBuilding && building.isValid() && TavernDances.musicPlaying(level, building.getItemFrameId())) return building;
        return null;
    }

    private boolean canWalkTo(net.minecraft.world.phys.Vec3 spot) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        return map != null ? map.canWalkTo(spot) : canWalkTo(before(spot), 0);
    }

    private boolean canWalkTo(net.minecraft.core.BlockPos spot, int near) {
        Path path = golem.getNavigation().createPath(spot, near);
        return path != null && path.canReach();
    }

    private boolean isOutOfReach(LivingEntity target) {
        return target.isAlive() && !golem.isWithinMeleeAttackRange(target);
    }

    @Nullable
    private Building choose(ServerLevel level, VillageManager village) {
        int hour = (int) (level.getDayTime() % 24000);
        if (hour > 11000 && hour < 13500) {
            for (Building building : village.getBuildings()) if (building instanceof TavernBuilding && building.isValid()) return building;
            return null;
        }
        if (hour > 11000 || own.friend() == null) return null;
        // Its friend's house, when the friend is home.
        if (!(level.getEntity(own.friend()) instanceof NpcEntity friend) || friend.isSleeping()) return null;
        for (Building building : village.getBuildings())
            if (building.isValid() && building.livingBeds() > 0 && building.isInRoom(friend.blockPosition())) return building;
        return null;
    }

    /** For a test: the nearest building with a door it fits through. */
    @Nullable
    private Building nearest(ServerLevel level, VillageManager village) {
        return village.getBuildings().stream().filter(b -> b.isValid() && GolemDoorWay.into(level, b) != null)
                .min(java.util.Comparator.comparingDouble(b -> b.getDoorPos().distSqr(golem.blockPosition()))).orElse(null);
    }

    @Override
    public void start() {
        own.wish(VillageGolem.Wish.NONE);
        ticks = 0;
        over = false;
        danced = 0;
        crossing = null;
        if (own.indoors() != null) {
            step = Step.OUT;
        } else {
            step = Step.WALK;
            wide.drop();
            if (!fromFar || GolemNavigation.onTheMap(golem) != null) walkTo(way.outside());
        }
    }

    /**
     * The block to walk to for a spot close to a wall. Minecraft takes a body this wide to stand on two by two blocks
     * from here on, so the spot's own block would count as inside the wall. The last bit it goes by itself.
     */
    static net.minecraft.core.BlockPos before(net.minecraft.world.phys.Vec3 spot) {
        return new net.minecraft.core.BlockPos((int) Math.round(spot.x - 1), net.minecraft.util.Mth.floor(spot.y + 0.01), (int) Math.round(spot.z - 1));
    }

    /**
     * Minecraft calls a path of a body this wide done up to 1.4 blocks beside the spot, and asked again it has no further
     * to go: from there it walks straight at the spot. True while it does.
     */
    static boolean lastSteps(IronGolem golem, net.minecraft.world.phys.Vec3 spot, double pace) {
        double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ();
        if (!golem.getNavigation().isDone() || dx * dx + dz * dz > 2 * 2 || Math.abs(golem.getY() - spot.y) >= 0.6
                // Something stands in between: no pushing at it.
                || !golem.level().noCollision(golem, golem.getBoundingBox().move(0, Math.max(0, spot.y - golem.getY()), 0).deflate(0.05).expandTowards(dx, 0, dz))) return false;
        golem.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, pace);
        return true;
    }

    private void walkTo(net.minecraft.world.phys.Vec3 spot) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map != null) {
            map.walkTo(spot, own.pace());
            return;
        }
        golem.getNavigation().moveTo(golem.getNavigation().createPath(before(spot), 0), own.pace());
        com.alex.test.village.VanillaNavCount.note(com.alex.test.village.VanillaNavCount.Site.GOLEM, golem);
    }

    private boolean isAt(net.minecraft.world.phys.Vec3 spot) {
        double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ();
        return dx * dx + dz * dz < 1.0 && Math.abs(golem.getY() - spot.y) < 0.6;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    /** Once in the doorway it goes through to the other side, whatever happens around it. */
    @Override
    public boolean isInterruptable() {
        return crossing == null || !crossing.underWay();
    }

    @Override
    public boolean canContinueToUse() {
        if (over || !golem.isAlive()) return false;
        if (crossing != null && crossing.underWay()) return true;
        if (golem.isLeashed() || golem.isPassenger()) return false;
        LivingEntity target = golem.getTarget();
        // The enemy came up to the door while it waited there: fight.
        return urgent ? target != null && isOutOfReach(target) : target == null;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        ticks++;
        switch (step) {
            case WALK -> {
                if (isAt(way.outside())) {
                    crossing = new GolemDoorCrossing(golem, own, way, true, false);
                    step = Step.IN;
                } else if (ticks > (fromFar ? FAR_WALK_TICKS : WALK_TICKS)) {
                    // No way there from here: not again and again the whole evening.
                    if (fromFar) dancedOn = level.getDayTime() / 24000;
                    over = true;
                } else if (ticks % 20 == 0 && way.isTaken(level, golem)) {
                    over = true;
                } else if (fromFar && !isNear(way.outside()) && GolemNavigation.onTheMap(golem) == null && wide.tick(net.minecraft.core.BlockPos.containing(way.outside()), own.pace(), WideMapWalk.Goal.PLACE)) {
                    return;
                } else if (lastSteps(golem, way.outside(), own.pace())) {
                    return;
                } else if (golem.getNavigation().isDone() && ticks % 20 == 0) {
                    walkTo(way.outside());
                }
            }
            case IN -> {
                switch (crossing.tick()) {
                    case DONE -> {
                        crossing = null;
                        step = Step.STAY;
                        ticks = 0;
                        stays = STAYS + golem.getRandom().nextInt(STAYS_MORE);
                        if (own.helper() == GolemHelper.BARD && place instanceof TavernBuilding) {
                            stays += DANCES_MORE;
                            dancedOn = level.getDayTime() / 24000;
                        }
                    }
                    case FAILED -> over = true;
                    default -> { }
                }
            }
            case STAY -> {
                golem.getNavigation().stop();
                dance(level);
                if (danced == 0 && ticks % 40 == 0) lookRound(level);
                if (ticks >= stays && danced == 0) {
                    step = Step.OUT;
                    ticks = 0;
                }
            }
            case OUT -> leave(level);
        }
    }

    /** While there is music it dances, round after round; it is only let go where a round ends, or it would jump. */
    private void dance(ServerLevel level) {
        boolean music = own.helper() == GolemHelper.BARD && place instanceof TavernBuilding && ticks < stays && TavernDances.musicPlaying(level, place.getItemFrameId());
        if (danced == 0) {
            if (!music || own.move() != null || ticks % LOOKS_EVERY != 0 || !golem.onGround()) return;
            own.play(GolemMove.DANCE);
            danced = 1;
            return;
        }
        if (own.move() != GolemMove.DANCE) {
            danced = 0;
        } else if (danced < 0) {                                         // let go: it comes to rest
            if (++danced == 0) own.stop();
        } else if (++danced > GolemMove.DANCE.reached() && GolemMove.isDanceRoundOver(danced) && !music) {
            own.release();
            danced = -GolemMove.DANCE.back();
        }
    }

    private void lookRound(ServerLevel level) {
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(6, 1, 6))) {
            if (golem.getRandom().nextInt(3) == 0 || npc.getUUID().equals(own.friend())) {
                golem.getLookControl().setLookAt(npc, 10, 20);
                return;
            }
        }
    }

    private void leave(ServerLevel level) {
        if (crossing == null) {
            if (isAt(way.inside())) {
                crossing = new GolemDoorCrossing(golem, own, way, false, urgent);
            } else if (ticks > WALK_TICKS || golem.getNavigation().isDone() && ticks % 20 == 1 && !canWalkTo(way.inside())) {
                noWayOut();
            } else if (lastSteps(golem, way.inside(), own.pace())) {
                return;
            } else if (golem.getNavigation().isDone() && ticks % 20 == 1) {
                walkTo(way.inside());
            }
            return;
        }
        GolemDoorCrossing.State now = crossing.tick();
        if (now == GolemDoorCrossing.State.DONE) over = true;
        else if (now == GolemDoorCrossing.State.FAILED) noWayOut();
    }

    /** Furniture, a pet asleep in the doorway: it does something else for a moment and tries again. */
    private void noWayOut() {
        own.foundNoWayOut();
        outAt = golem.tickCount + OUT_RETRY;
        over = true;
    }

    @Override
    public void stop() {
        if (crossing != null) crossing.breakOff();
        if (step == Step.WALK && fromFar) golem.getNavigation().stop();
        wide.drop();
        if (danced != 0) own.stop();
        danced = 0;
        crossing = null;
        way = null;
        place = null;
        nextAt = golem.tickCount + WAIT + golem.getRandom().nextInt(WAIT);
    }
}
