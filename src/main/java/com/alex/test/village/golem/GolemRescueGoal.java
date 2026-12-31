package com.alex.test.village.golem;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.building.Building;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.village.villagers.cleric.behavior.Tending;
import com.alex.test.village.villagers.cleric.rescue.RescueRules;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Carries somebody a monster struck down out of the fight, to a quiet place where the Cleric can get him up; and once all is quiet again one who was
 * saved today to the Infirmary's door. One golem of a village at a time, and only while others fight on. What counts is in {@link RescueRules};
 * what becomes of him in {@link KnockedDown}, who is put where he belongs every tick and is never a passenger.
 */
public final class GolemRescueGoal extends Goal {

    /** The golem stands behind his back and he looks the way it does ({@code RESCUE_*_A}), or before him, face to face ({@code _B}). */
    static final boolean A = true, B = false;
    /** How far before the golem he lies when it takes him up and lays him down, blocks (tools/golem, GolemRescue.AHEAD). */
    static final double AHEAD = 18.5 / 16;
    private static final double PACE = 1.1;
    private static final int LOOKS_EVERY = 5, RESTS = 60, TURNS = 25, STUCK = 40, SHOVES_FROM = 10;
    /** From when he is off the ground: his body is where the golem is, and no longer before it. */
    private static final int UP_AT = 18;
    /** Laid down the way {@link #A} it stands where the Cleric has to kneel: it gets up, and steps back so far. */
    private static final int BACK_TICKS = 24;
    private static final double BACK = 1.3;
    /** To the Infirmary: looked for so often, from this near, and only when it is this far to go; he was saved within so many ticks. */
    private static final int RIDES_EVERY = 60, SAVED_WITHIN = 6000;
    private static final double RIDE_FROM = 32, RIDE_FAR = 14, SINKS_AT = 16;
    /** No room for it at the Infirmary's door, or he sat down and it could not take him up: a golem asks him again after so many ticks. No room for him to sit just there: sooner. */
    private static final int NO_RIDE_RESTS = 1200, NO_SEAT_RESTS = 400;
    private static final String TAG_RIDE = "GolemRideDay";

    /** Who is at it in each village, until when: one golem at a time. */
    private record Busy(UUID golem, long until) {}
    private static final Map<UUID, Busy> BUSY = new HashMap<>();
    /** Nobody could be fetched there a moment ago. */
    private final Map<UUID, Long> notNow = new HashMap<>();
    /**
     * Who is not asked to ride to the Infirmary, until when: by no golem (he cannot sit down there, or sat down for nothing), and by this one (it found
     * no way to him or to the door). Not {@link #notNow}: struck down again he is fetched at once.
     */
    private static final Map<UUID, Long> NO_RIDE = new HashMap<>();
    private final Map<UUID, Long> noRide = new HashMap<>();

    private enum Step { COME, SINK, LIFT, RUN, TURN, LAY, BACK }

    private final IronGolem golem;
    private final VillageGolem own;
    private Step step = Step.COME;
    private int ticks, nextLook, nextRide, stuck, again;
    private double leastWay;
    private boolean over, from, laid, ride;
    /** It had him off the ground; and it did not get through with him and lays him down where it stands. */
    private boolean lifted, blocked;
    /** Whom it goes for; the one not down yet it takes to the Infirmary. */
    @Nullable private KnockedDown one;
    @Nullable private NpcEntity rider;
    /** Where it stands to take him up, and which way it looks there. */
    @Nullable private Vec3 stands;
    private float yaw;
    @Nullable private RescueSpots.Spot goal;

    GolemRescueGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    static Vec3 ahead(Vec3 at, float yaw) {
        return at.add(Vec3.directionFromRotation(0, yaw).scale(AHEAD));
    }

    /** Which way he looks before a golem that looks {@code yaw}. */
    static float lies(float yaw, boolean from) {
        return from == A ? yaw : Mth.wrapDegrees(yaw + 180);
    }

    // ---- whether --------------------------------------------------------------------------------------------------

    /** Fit for it at all: nobody on its shoulder, its own size, free hands, out of doors and well enough. */
    private static boolean isFit(IronGolem golem, VillageGolem own, ServerLevel level) {
        return own.move() == null && golem.onGround() && isAble(golem, own, level);
    }

    /** The same, in the middle of a blow or a hop: free in a moment. */
    private static boolean isAble(IronGolem golem, VillageGolem own, ServerLevel level) {
        return golem.isAlive() && VillageGolem.isIronGolem(golem) && golem.getScale() == 1 && !own.has(GolemUpgrade.SEAT) && !own.has(GolemUpgrade.COLOSSUS)
                && !golem.isLeashed() && !golem.isPassenger() && !golem.isVehicle() && !golem.isInWaterOrBubble()
                && golem.getHealth() > golem.getMaxHealth() * RescueRules.GOLEM_FIT && !own.isInADoorway() && !own.isStillIndoors(level)
                && GolemNavigation.onTheMap(golem) != null;
    }

    /** Somebody was struck down too far from any Cleric ({@code clericOff}): whether a golem near could bring the two together in time. */
    public static boolean couldSave(ServerLevel level, VillageManager village, NpcEntity fallen, double clericOff) {
        if (!WalkFeel.golemRescue || clericOff == Double.MAX_VALUE) return false;
        int left = fallen.knockedDown() == null ? RescueRules.GROUND_TICKS : fallen.knockedDown().left(), before = fallen.knockedDown() == null ? 0 : fallen.knockedDown().borneFor();
        for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, fallen.getBoundingBox().inflate(RescueRules.GOLEM_COMES, 16, RescueRules.GOLEM_COMES))) {
            VillageGolem own = VillageGolem.of(golem);
            // Struck this moment: whether the others can do without it is seen when it sets out.
            if (own.village() == village && isAble(golem, own, level) && isFreeFor(village, golem) && (fallen.knockedDown() == null || isSpared(level, village, golem, fallen.position())) && RescueRules.golemAndClericSave(left, golem.distanceTo(fallen), clericOff, before)) return true;
        }
        return false;
    }


    private static boolean isFreeFor(VillageManager village, IronGolem golem) {
        Busy busy = BUSY.get(village.getVillageId());
        return busy == null || busy.golem.equals(golem.getUUID()) || busy.until < golem.level().getGameTime();
    }

    /** The others fight on without it. */
    static boolean isSpared(ServerLevel level, VillageManager village, IronGolem golem, Vec3 round) {
        int golems = 0, defenders = 0;
        for (IronGolem other : level.getEntitiesOfClass(IronGolem.class, golem.getBoundingBox().inflate(48, 24, 48)))
            if (other != golem && other.isAlive() && VillageGolem.of(other).village() == village && !SculptorBalance.shouldGoHome(other.getHealth(), other.getMaxHealth(), true)) golems++;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null && npc.isAlive() && npc.getProfession().isDefender() && npc.knockedDown() == null && !npc.isSleeping()) defenders++;
        }
        return RescueRules.canBeSpared(!RescueSpots.monsters(level, village, round, 24).isEmpty(), golems, defenders);
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextLook || !WalkFeel.golemRescue || !(golem.level() instanceof ServerLevel level)) return false;
        nextLook = golem.tickCount + LOOKS_EVERY;
        VillageManager village = own.village();
        if (village == null) return false;
        List<KnockedDown> down = KnockedDown.of(village, level);
        if (down.isEmpty()) return golem.tickCount >= nextRide && wantsRide(level, village);
        if (!isFreeFor(village, golem) || !isFit(golem, own, level)) return false;
        long now = level.getGameTime();
        notNow.values().removeIf(until -> until <= now);
        List<KnockedDown> can = new ArrayList<>();
        for (KnockedDown each : down) {
            if (notNow.containsKey(each.who().getUUID()) || golem.distanceTo(each.who()) > RescueRules.GOLEM_COMES || !each.mayBeTakenBy(golem) || !each.needsGolem(level, village)) continue;
            can.add(each);
        }
        can.sort(Comparator.comparingDouble(each -> golem.distanceToSqr(each.who())));
        for (KnockedDown each : can) {
            // That changes with every blow: asked again in a moment.
            if (!isSpared(level, village, golem, each.who().position())) continue;
            if (findPlace(level, each)) {
                goal = RescueSpots.find(level, village, golem, each, each.who().position(), each.left(), null);
                if (goal != null) {
                    one = each;
                    ride = false;
                    return true;
                }
            }
            // Struck this moment he is still off the ground, and nobody can stand "beside him" up there.
            if (each.isLying()) notNow.put(each.who().getUUID(), now + RESTS);
        }
        return false;
    }

    /** Where it can stand to take him up: behind him or before him, whichever comes first; the nearer one only when the other is blocked. */
    private boolean findPlace(ServerLevel level, KnockedDown each) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null) return false;
        boolean first = golem.getRandom().nextBoolean();
        for (boolean way : new boolean[]{first, !first}) {
            float looks = way == A ? each.yaw() : Mth.wrapDegrees(each.yaw() + 180);
            Vec3 at = each.who().position().subtract(Vec3.directionFromRotation(0, looks).scale(AHEAD));
            if (!GolemDoorWay.fits(level, at) || !map.canWalkTo(at)) continue;
            from = way;
            yaw = looks;
            stands = at;
            return true;
        }
        return false;
    }

    // ---- to the Infirmary -----------------------------------------------------------------------------------------

    /** All is quiet, and somebody saved today drags himself across the village. */
    private boolean wantsRide(ServerLevel level, VillageManager village) {
        nextRide = golem.tickCount + RIDES_EVERY + golem.getRandom().nextInt(20);
        if (golem.getTarget() != null || !isFreeFor(village, golem) || !isFit(golem, own, level)
                || SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false) || !isQuiet(level, village)) return false;
        rider = null;
        long now = level.getGameTime();
        NO_RIDE.values().removeIf(until -> until <= now);
        noRide.values().removeIf(until -> until <= now);
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(RIDE_FROM, 12, RIDE_FROM))) {
            if (NO_RIDE.containsKey(npc.getUUID()) || noRide.containsKey(npc.getUUID()) || !mayRide(level, village, npc)) continue;
            if (rider == null || golem.distanceToSqr(npc) < golem.distanceToSqr(rider)) rider = npc;
        }
        if (rider == null) return false;
        ride = true;
        one = null;
        goal = null;
        return true;
    }

    private static boolean isQuiet(ServerLevel level, VillageManager village) {
        return !village.raids().inProgress() && !GuardAlertSystem.isVillageAlarmed(village, level);
    }

    private static boolean mayRide(ServerLevel level, VillageManager village, NpcEntity npc) {
        if (!npc.isAlive() || npc.knockedDown() != null || npc.isSleeping() || npc.isPassenger() || !npc.onGround() || npc.isInWaterOrBubble() || npc.getNpcId() == null || Tending.isPatient(npc)
                || npc.getProfession() == Profession.CLERIC || village.getModel(npc.getNpcId()) == null || !KnockedDown.savedWithin(npc, SAVED_WITHIN)
                || npc.getHealth() >= npc.getMaxHealth() * 0.75F || !level.canSeeSky(npc.blockPosition())
                || npc.getBrainData().getLong(TAG_RIDE) == day(level)) return false;
        Building infirmary = RescueSpots.infirmary(village, npc.position());
        return infirmary != null && !infirmary.getDoorPos().closerToCenterThan(npc.position(), RIDE_FAR);
    }

    /** Never 0, which is what somebody has who never rode. */
    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000 + 1;
    }

    // ---- the way --------------------------------------------------------------------------------------------------

    @Override
    public void start() {
        over = laid = lifted = blocked = false;
        again = 0;
        next(Step.COME);
        if (ride) golem.getNavigation().moveTo(rider, PACE);
        else walk(stands);
        claim();
    }

    private void next(Step now) {
        step = now;
        ticks = stuck = 0;
        leastWay = Double.MAX_VALUE;
    }

    private void claim() {
        VillageManager village = own.village();
        if (village != null) BUSY.put(village.getVillageId(), new Busy(golem.getUUID(), golem.level().getGameTime() + 10));
        if (one != null && !laid) one.golemComes(golem);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !over && golem.isAlive() && WalkFeel.golemRescue && !golem.isLeashed() && !golem.isPassenger();
    }

    private void walk(@Nullable Vec3 to) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (to == null || map == null || !map.walkTo(to, PACE)) stuck += 20;
    }

    /** On its way to {@code to}; true once it stands there. {@link #stuck} counts the ticks it has come no nearer. */
    private boolean hasCome(Vec3 to, double near) {
        double way = Math.hypot(to.x - golem.getX(), to.z - golem.getZ());
        if (way < near && Math.abs(golem.getY() - to.y) < 0.6 && golem.onGround()) return true;
        if (way < leastWay - 0.2) {
            leastWay = way;
            stuck = 0;
        } else if (Math.hypot(golem.getX() - golem.xo, golem.getZ() - golem.zo) < 0.05) stuck++;      // walking round a house it gets no nearer, and yet gets on
        if (!GolemVisitGoal.lastSteps(golem, to, PACE) && golem.getNavigation().isDone() && ticks % 10 == 0) walk(to);
        return false;
    }

    private void standStill(float turned) {
        golem.getNavigation().stop();
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), turned, 20));
        golem.yBodyRot = golem.yHeadRot = golem.getYRot();
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        VillageManager village = own.village();
        if (village == null) {
            over = true;
            return;
        }
        ticks++;
        claim();
        switch (step) {
            case COME -> {
                if (ride) comeToRider(level, village);
                else come(level);
            }
            case SINK -> sink(level);
            case LIFT -> lift();
            case RUN -> run(level, village);
            case TURN -> {
                hold(golem.position());
                if (over) return;
                standStill(goal.yaw());
                if (Math.abs(Mth.wrapDegrees(golem.getYRot() - goal.yaw())) < 1 || ticks > TURNS) {
                    yaw = golem.getYRot();
                    own.play(from == A ? GolemMove.RESCUE_LAY_A : GolemMove.RESCUE_LAY_B);
                    next(Step.LAY);
                }
            }
            case LAY -> lay(level);
            case BACK -> back(level);
        }
    }

    private void come(ServerLevel level) {
        // Up already, or the Cleric is at him: then it fights beside them.
        if (!one.mayBeTakenBy(golem) || one.isClericThere()) {
            over = true;
            return;
        }
        if (stuck > SHOVES_FROM && stuck % 10 == 0) shove(level, own.village());
        if (hasCome(stands, 0.25)) {
            take(level);
        } else if (stuck > STUCK * 2 || ticks > RescueRules.golemTicks(RescueRules.GOLEM_COMES) + 60) {
            notNow.put(one.who().getUUID(), level.getGameTime() + RESTS / 2);
            over = true;
        }
    }

    /** Turns to him, and as soon as it does takes him up. */
    private void take(ServerLevel level) {
        standStill(yaw);
        if (Math.abs(Mth.wrapDegrees(golem.getYRot() - yaw)) > 1 || !one.isLying()) return;
        own.play(from == A ? GolemMove.RESCUE_LIFT_A : GolemMove.RESCUE_LIFT_B);
        lifted = true;
        if (ride) one.who().getBrainData().putLong(TAG_RIDE, day(level));
        sound(level, SoundEvents.IRON_GOLEM_STEP, 0.8F, 0.7F);
        next(Step.LIFT);
        one.note(level, "KNOCKED DOWN: a golem picks it up" + (ride ? " to bring it to the Infirmary"
                : String.format(java.util.Locale.ROOT, " and carries it %.0f blocks, %d s left", goal.lies().distanceTo(golem.position()), one.left() / 20)));
    }

    /** Every tick from the first touch: he is before it while he goes up and down, and else where it is. */
    private void hold(Vec3 at) {
        VillagerAnimationState shows = switch (step) {
            case LIFT -> from == A ? VillagerAnimationState.DOWN_LIFTED_A : VillagerAnimationState.DOWN_LIFTED_B;
            case LAY -> from == A ? VillagerAnimationState.DOWN_LAID_A : VillagerAnimationState.DOWN_LAID_B;
            default -> from == A ? VillagerAnimationState.DOWN_CARRIED_A : VillagerAnimationState.DOWN_CARRIED_B;
        };
        // On his feet again, saved by somebody else or dead: it lets go.
        if (!one.bear(golem, shows, at, lies(golem.getYRot(), from), goal == null ? null : goal.lies())) over = true;
    }

    private void lift() {
        standStill(yaw);
        if (own.move() != (from == A ? GolemMove.RESCUE_LIFT_A : GolemMove.RESCUE_LIFT_B) && ticks < RescueRules.GOLEM_LIFT) {
            over = true;
            return;
        }
        hold(ticks < UP_AT ? ahead(golem.position(), yaw) : golem.position());
        if (over) return;
        if (ticks < RescueRules.GOLEM_LIFT) return;
        own.play(from == A ? GolemMove.RESCUE_CARRY_A : GolemMove.RESCUE_CARRY_B);
        next(Step.RUN);
        walk(goal.stands());
    }

    private void run(ServerLevel level, VillageManager village) {
        hold(golem.position());
        if (!one.isCarriedBy(golem)) {
            over = true;
            return;
        }
        if (ticks % 10 == 0 && !ride && again < 3 && one.borneFor() < RescueRules.CARRIED_TICKS - 80) {
            // Others were there before them. Those that come after the golem do so wherever it goes: it lays him down and turns on them.
            List<Mob> monsters = RescueSpots.monsters(level, village, goal.lies(), RescueRules.NEAR);
            monsters.removeIf(each -> each.distanceTo(golem) < RescueRules.NEAR || each.getTarget() == golem);
            if (RescueSpots.nearest(monsters, goal.lies()) < RescueRules.NEAR) elsewhere(level, village);
        }
        if (stuck > SHOVES_FROM && stuck % 10 == 0) shove(level, village);
        if (hasCome(goal.stands(), 0.5)) {
            next(Step.TURN);
        } else if (stuck > STUCK && !ride && again < 3 && one.borneFor() < RescueRules.CARRIED_TICKS - 60 && elsewhere(level, village)) {
            return;
        } else if (stuck > STUCK || ride && ticks % 10 == 0 && isNeeded(level, village) || (ride ? ticks > 1200 : one.borneFor() > RescueRules.CARRIED_TICKS - RescueRules.GOLEM_LAY - 10)) {
            // No getting there: here, then, if there is room for it.
            Float turn = golem.onGround() ? RescueSpots.room(level, one, golem.position(), golem.getYRot(), from) : null;
            if (turn != null) {
                blocked = !ride && stuck > STUCK;
                goal = new RescueSpots.Spot(golem.position(), turn, ahead(golem.position(), turn), 0);
                next(Step.TURN);
            } else if (stuck > STUCK * 5 || one.borneFor() > RescueRules.CARRIED_TICKS + 200 && !ride) over = true;
        }
    }

    /** A fight has begun, or somebody else lies there: that comes before a ride. */
    private boolean isNeeded(ServerLevel level, VillageManager village) {
        return !isQuiet(level, village) || KnockedDown.of(village, level).stream().anyMatch(each -> each != one);
    }

    private boolean elsewhere(ServerLevel level, VillageManager village) {
        again++;
        RescueSpots.Spot other = ride ? null : RescueSpots.find(level, village, golem, one, golem.position(), one.left() + RescueRules.CARRIED_TICKS - one.borneFor(),
                stuck > STUCK ? goal.stands() : null);
        if (other == null) return false;
        goal = other;
        next(Step.RUN);
        walk(goal.stands());
        return true;
    }

    /** They stand in its way and it has no hand free: its shoulder moves them. */
    private void shove(ServerLevel level, VillageManager village) {
        for (Mob each : RescueSpots.monsters(level, village, golem.position(), 2.2)) {
            Vec3 off = each.position().subtract(golem.position()).multiply(1, 0, 1);
            if (off.lengthSqr() < 1.0E-4 || each.distanceToSqr(golem) > 2.2 * 2.2) continue;
            off = off.normalize();
            each.knockback(0.7, -off.x, -off.z);
        }
    }

    private void lay(ServerLevel level) {
        standStill(yaw);
        Vec3 at = ahead(golem.position(), yaw);
        if (!laid) {
            if (!one.isCarriedBy(golem) || own.move() != (from == A ? GolemMove.RESCUE_LAY_A : GolemMove.RESCUE_LAY_B)) {
                over = true;
                return;
            }
            hold(ticks < RescueRules.GOLEM_LAY - UP_AT / 2 ? golem.position() : at);
            if (ticks >= RescueRules.GOLEM_LAY) {
                laid = true;
                one.laid(golem, at, lies(yaw, from), from == A && !ride ? GolemMove.RESCUE_LAY_A.reached() - RescueRules.GOLEM_LAY + BACK_TICKS : 0, blocked);
                sound(level, SoundEvents.IRON_GOLEM_STEP, 0.6F, 0.8F);
                if (ride) one.getsUpNow();
            }
        }
        if (ticks < GolemMove.RESCUE_LAY_A.reached()) return;
        if (from == A && !ride && one.isLying()) next(Step.BACK);
        else over = true;
    }

    /** One step back from him, its eyes on him: where it stood the Cleric kneels. */
    private void back(ServerLevel level) {
        Vec3 to = golem.position().subtract(Vec3.directionFromRotation(0, yaw).scale(0.4));
        double off = Math.hypot(golem.getX() - one.who().getX(), golem.getZ() - one.who().getZ());
        if (off > AHEAD + BACK || ticks > BACK_TICKS || !GolemDoorWay.fits(level, new Vec3(to.x, golem.getY(), to.z))) {
            one.madeRoom();
            over = true;
            return;
        }
        Vec3 way = Vec3.directionFromRotation(0, yaw).scale(-0.09);
        golem.getNavigation().stop();
        golem.setDeltaMovement(way.x, golem.getDeltaMovement().y, way.z);
        golem.setYRot(yaw);
        golem.yBodyRot = golem.yHeadRot = yaw;
    }

    // ---- to the Infirmary -----------------------------------------------------------------------------------------

    private void comeToRider(ServerLevel level, VillageManager village) {
        if (over) return;
        if (ticks > 400 || ticks % 5 == 0 && (!mayRide(level, village, rider) || !isQuiet(level, village) || golem.getTarget() != null)) {
            nextRide = golem.tickCount + 400;
            over = true;
            return;
        }
        if (golem.distanceToSqr(rider) > SINKS_AT * SINKS_AT || !golem.getSensing().hasLineOfSight(rider)) {
            if (ticks % 20 == 1) golem.getNavigation().moveTo(rider, PACE);
            return;
        }
        golem.getNavigation().stop();
        golem.getLookControl().setLookAt(rider, 30, 30);
        if (!rider.onGround()) return;                                            // in the middle of a hop: in a moment
        VillagerModel model = village.getModel(rider.getNpcId());
        over = true;
        nextRide = golem.tickCount + 400;
        if (model == null) return;
        // All of it is looked for before he sinks down: nobody sits down for nothing. Today's ride is used up once it takes him up.
        KnockedDown sinks = KnockedDown.wouldSink(rider, model, level);
        Building infirmary = RescueSpots.infirmary(village, rider.position());
        RescueSpots.Spot door = sinks == null || infirmary == null ? null : RescueSpots.before(level, village, golem, sinks, infirmary.getDoorPos());
        if (door == null || !findPlace(level, sinks)) {
            if (sinks == null) NO_RIDE.put(rider.getUUID(), level.getGameTime() + NO_SEAT_RESTS);
            else noRide.put(rider.getUUID(), level.getGameTime() + NO_RIDE_RESTS);
            return;
        }
        sinks.sinksDown(golem, village, model, level);
        one = sinks;
        goal = door;
        over = false;
        next(Step.SINK);
        walk(stands);
    }

    private void sink(ServerLevel level) {
        if (!one.mayBeTakenBy(golem) || stuck > STUCK || ticks > 180) over = true;
        else if (hasCome(stands, 0.25)) take(level);
    }

    @Override
    public void stop() {
        GolemMove now = own.move();
        if (now != null && now.clip.startsWith("rescue")) own.stop();
        golem.getNavigation().stop();
        if (one != null) {
            if (ride && !lifted) NO_RIDE.put(one.who().getUUID(), golem.level().getGameTime() + NO_RIDE_RESTS);
            if (one.isCarriedBy(golem) && golem.level() instanceof ServerLevel level) {
                one.putDownEarly(golem, level);
                // Another golem may take him up at once; this one was kept from it a moment ago.
                if (!ride) notNow.put(one.who().getUUID(), level.getGameTime() + RESTS);
            }
            // It did not get through with him: a rest before it tries again, from now on, when it is free.
            if (blocked && laid) notNow.put(one.who().getUUID(), golem.level().getGameTime() + RESTS);
            one.golemGivesUp(golem);
            one.madeRoom();
        }
        VillageManager village = own.village();
        if (village != null) BUSY.computeIfPresent(village.getVillageId(), (id, busy) -> busy.golem.equals(golem.getUUID()) ? null : busy);
        one = null;
        rider = null;
        goal = null;
        stands = null;
        nextLook = golem.tickCount + LOOKS_EVERY;
    }

    private void sound(ServerLevel level, net.minecraft.sounds.SoundEvent what, float loud, float pitch) {
        level.playSound(null, golem.getX(), golem.getY(), golem.getZ(), what, SoundSource.NEUTRAL, loud, pitch);
    }

    /** The server stops: the next world begins with nobody at it. */
    static void clearAll() {
        BUSY.clear();
        NO_RIDE.clear();
    }

    /** For a test and the workshop's window: what it is about, or null. */
    @Nullable
    static String at(IronGolem golem) {
        for (Map.Entry<UUID, Busy> e : BUSY.entrySet()) if (e.getValue().golem.equals(golem.getUUID()) && e.getValue().until >= golem.level().getGameTime()) return "rescue";
        return null;
    }

    String state() {
        return one == null && rider == null ? "none" : step + " " + ticks + (from == A ? " a" : " b") + (ride ? " ride" : "") + " stuck " + stuck;
    }
}
