package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.lumberjack.behavior.LumberjackActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/**
 * Now and then a golem goes along with a Lumberjack: it waits a few blocks from his tree, lifts a trunk onto its shoulder when it is down, waits
 * with it at his next trees and walks to the storage beside him ({@link GolemLogs}). The trunk is only drawn. One golem of a village at a time, and
 * never the last one on its feet.
 */
final class GolemLogGoal extends Goal {

    static final int LOOKS_EVERY = 200, REST = 3600, LOOKS_FOR = 48;
    /** From the stump, in blocks: out of the way of his axe and of what comes down. */
    static final int WAITS_NEAR = 5, WAITS_FAR = 9;
    private static final int WALK_TICKS = 700, TURN_TICKS = 40, NO_TREE = 300, IDLE_TICKS = 700, LONGEST = 9000, CARRIES = 4500, ALONE = 6500, LIFTS_AT = 16, LANDS_AT = 42, DOWN_AT = 34;
    /** The middle of the trunk on the ground, in front of it. */
    private static final double TRUNK_AHEAD = 1.25, BESIDE = 2.8;

    private enum Step { COME, WAIT, FETCH, TURN, LIFT, CARRY, DELIVER, DOWN }

    private final IronGolem golem;
    private final VillageGolem own;
    private Step step = Step.COME;
    @Nullable private NpcEntity with;
    /** The tree it waits at, or whose trunk it fetches. */
    @Nullable private BlockPos tree;
    @Nullable private Vec3 spot;
    private Block wood = Blocks.OAK_LOG;
    private float yaw;
    private int ticks, age, idle, nextLook;
    /** Trees he has felled with it there, and the one whose trunk it takes: not the first, or it would stand there with it half the day. */
    private int felled, takes;
    @Nullable private BlockPos counted;
    private boolean over, asked;

    GolemLogGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        nextLook = golem.tickCount + LOOKS_EVERY + golem.getRandom().nextInt(REST);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    // ---- whether --------------------------------------------------------------------------------------------------

    @Override
    public boolean canUse() {
        asked = own.wishes(VillageGolem.Wish.LOGS);
        if (!asked && golem.tickCount < nextLook || !(golem.level() instanceof ServerLevel level)) return false;
        nextLook = golem.tickCount + LOOKS_EVERY + golem.getRandom().nextInt(LOOKS_EVERY);
        // The chair for an Archer is on the shoulder the trunk goes on.
        if (!WalkFeel.golemLogs || own.move() != null || !isCalm() || golem.getScale() != 1 || own.has(GolemUpgrade.SEAT) || own.isStillIndoors(level)) return false;
        VillageManager village = own.village();
        if (village == null || GolemNavigation.onTheMap(golem) == null || GolemLogs.isOneOut(village, level.getGameTime())
                || GuardAlertSystem.isVillageAlarmed(village, level) || !isAnotherOnItsFeet(level, village)) return false;
        with = null;
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(LOOKS_FOR, 16, LOOKS_FOR))) {
            if (npc.getProfession() != Profession.LUMBERJACK || !village.contains(npc.blockPosition())) continue;
            LumberjackActivity job = job(npc);
            if (job == null || job.treeAt() == null || job.hasFelled()) continue;
            if (with == null || golem.distanceToSqr(npc) < golem.distanceToSqr(with)) with = npc;
        }
        if (with == null) return false;
        tree = job(with).treeAt();
        spot = waitingPlace(level, village, tree);
        return spot != null;
    }

    private boolean isCalm() {
        return golem.getTarget() == null && golem.hurtTime == 0 && !golem.isLeashed() && !golem.isPassenger() && !golem.isVehicle()
                && !golem.isInWater() && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false);
    }

    /** One stays free to look after the village. */
    private boolean isAnotherOnItsFeet(ServerLevel level, VillageManager village) {
        return !level.getEntities(EntityType.IRON_GOLEM, other -> other != golem && other.isAlive() && VillageGolem.of(other).village() == village
                && !SculptorBalance.shouldGoHome(other.getHealth(), other.getMaxHealth(), false)).isEmpty();
    }

    @Nullable
    private Activity doing(NpcEntity npc) {
        VillageManager village = own.village();
        VillagerModel model = village == null || npc.getNpcId() == null ? null : village.getModel(npc.getNpcId());
        return model != null && model.puppet() == npc ? model.brain().currentActivity() : null;
    }

    @Nullable
    private LumberjackActivity job(NpcEntity npc) {
        return doing(npc) instanceof LumberjackActivity job ? job : null;
    }

    private boolean isBanking(NpcEntity npc) {
        Activity doing = doing(npc);
        return doing instanceof DepositActivity || doing instanceof LumberjackActivity job && job.isBanking();
    }

    // ---- where ----------------------------------------------------------------------------------------------------

    /** A few blocks from the tree, on the side it comes from. */
    @Nullable
    private Vec3 waitingPlace(ServerLevel level, VillageManager village, BlockPos tree) {
        return place(level, village, tree, WAITS_NEAR, WAITS_FAR, false);
    }

    /** The nearest spot round {@code middle} it can stand on and walk to; {@code trunk}: with room before it, towards the middle, for the trunk to lie. */
    @Nullable
    private Vec3 place(ServerLevel level, VillageManager village, BlockPos middle, double near, double far, boolean trunk) {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null) return null;
        List<Vec3> spots = new ArrayList<>();
        int r = Mth.ceil(far);
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double away = Math.sqrt(x * x + z * z);
            if (away < near || away > far) continue;
            for (int y = 2; y >= -3; y--) {
                BlockPos at = middle.offset(x, y, z);
                if (!level.isLoaded(at) || !village.contains(at)) break;
                Vec3 stand = Vec3.atBottomCenterOf(at);
                if (!GolemDoorWay.fits(level, stand)) continue;
                if (!trunk || hasRoomForTheTrunk(level, stand, yawTo(stand, Vec3.atBottomCenterOf(middle)))) spots.add(stand);
                break;
            }
        }
        spots.sort(Comparator.comparingDouble(golem::distanceToSqr));
        for (int i = 0; i < Math.min(spots.size(), 12); i++) if (map.canWalkTo(spots.get(i))) return spots.get(i);
        return null;
    }

    private static Vec3 ahead(Vec3 at, float yaw, double far) {
        double turn = yaw * Mth.DEG_TO_RAD;
        return at.add(-Math.sin(turn) * far, 0, Math.cos(turn) * far);
    }

    private static boolean hasRoomForTheTrunk(ServerLevel level, Vec3 at, float yaw) {
        Vec3 lies = ahead(at, yaw, TRUNK_AHEAD);
        return level.noBlockCollision(null, AABB.ofSize(lies.add(0, 0.6, 0), 1.1, 1.1, 1.1)) && !level.noBlockCollision(null, AABB.ofSize(lies.add(0, -0.1, 0), 0.4, 0.15, 0.4));
    }

    private static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90;
    }

    /** Before the door of the nearest storage. */
    @Nullable
    private Vec3 storagePlace(ServerLevel level, VillageManager village) {
        Building nearest = null;
        for (Building building : village.getBuildings())
            if (building instanceof StorageBuilding && building.isValid() && building.getDoorPos() != null
                    && (nearest == null || golem.blockPosition().distSqr(building.getDoorPos()) < golem.blockPosition().distSqr(nearest.getDoorPos()))) nearest = building;
        return nearest == null ? null : place(level, village, nearest.getDoorPos(), 2.5, 6, true);
    }

    // ---- the trip -------------------------------------------------------------------------------------------------

    @Override
    public void start() {
        if (asked) own.wish(VillageGolem.Wish.NONE);
        over = false;
        if (golem.level() instanceof ServerLevel level && own.village() != null) GolemLogs.helps(with.getNpcId(), golem.getUUID(), own.village(), level.getGameTime(), false);
        age = idle = felled = 0;
        counted = null;
        takes = 2 + golem.getRandom().nextInt(2);
        next(Step.COME);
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
        if (over || !golem.isAlive() || with == null || !with.isAlive() || with.isRemoved() || !isCalm() || !WalkFeel.golemLogs) return false;
        VillageManager village = own.village();
        return village != null && !((golem.tickCount + golem.getId()) % 10 == 0 && GuardAlertSystem.isVillageAlarmed(village, (ServerLevel) golem.level()));
    }

    private void walk() {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null || !map.walkTo(spot, own.pace())) ticks = WALK_TICKS + 1;
    }

    /** True once it stands there. Past its time {@code ticks} is over {@link #WALK_TICKS}. */
    private boolean hasCome(double near) {
        double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ();
        if (dx * dx + dz * dz < near * near && Math.abs(golem.getY() - spot.y) < 0.6 && golem.onGround()) return true;
        if (!GolemVisitGoal.lastSteps(golem, spot, own.pace()) && golem.getNavigation().isDone() && ticks % 20 == 0) walk();
        return false;
    }

    private boolean isLate() {
        return ticks > WALK_TICKS;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        VillageManager village = own.village();
        if (village == null) return;
        ticks++;
        age++;
        GolemLogs.helps(with.getNpcId(), golem.getUUID(), village, level.getGameTime(), step == Step.CARRY ? ticks < CARRIES : step != Step.COME || spot != null && golem.distanceToSqr(spot) < 256);
        LumberjackActivity job = job(with);
        switch (step) {
            case COME, WAIT -> comeAndWait(level, village, job);
            case FETCH -> {
                if (hasCome(0.2)) {
                    yaw = yawTo(spot, Vec3.atBottomCenterOf(tree));
                    next(Step.TURN);
                } else if (isLate()) over = true;
            }
            case TURN -> {
                standStill();
                boolean turned = Math.abs(Mth.wrapDegrees(golem.getYRot() - yaw)) < 1;
                Vec3 lies = ahead(golem.position(), yaw, TRUNK_AHEAD);
                // He has not cleared it all away yet, or stands just there.
                boolean free = with.distanceToSqr(lies) > 1.7 * 1.7 && hasRoomForTheTrunk(level, golem.position(), yaw);
                if (turned && free) {
                    own.carry(wood);
                    own.play(GolemMove.LOG_CARRY);
                    next(Step.LIFT);
                } else if (ticks > TURN_TICKS * 5) over = true;
            }
            case LIFT -> {
                standStill();
                if (ticks == LIFTS_AT) woodSound(level, ahead(golem.position(), yaw, TRUNK_AHEAD), 0.7F);
                if (ticks == LANDS_AT) woodSound(level, golem.position().add(0, 2.2, 0), 0.5F);
                if (own.move() != GolemMove.LOG_CARRY) over = true;
                else if (ticks >= GolemMove.LOG_CARRY.reached()) next(Step.CARRY);
            }
            case CARRY -> carry(level, village, job);
            case DELIVER -> {
                if (own.move() != GolemMove.LOG_CARRY) over = true;
                else if (hasCome(0.6) || isLate()) putDown();
            }
            case DOWN -> {
                standStill();
                if (ticks == DOWN_AT) woodSound(level, ahead(golem.position(), golem.getYRot(), TRUNK_AHEAD), 0.8F);
                if (ticks >= GolemMove.LOG_CARRY.back() || own.move() != GolemMove.LOG_CARRY) over = true;
            }
        }
    }

    private void comeAndWait(ServerLevel level, VillageManager village, @Nullable LumberjackActivity job) {
        BlockPos his = job == null ? null : job.treeAt();
        if (job != null && his != null && his.equals(tree) && job.hasFelled()) {
            if (!tree.equals(counted)) {
                counted = tree;
                felled++;
            }
            if (felled < takes) {
                golem.getLookControl().setLookAt(with, 20, 20);
                return;
            }
            if (job.wood() != null) wood = job.wood();
            spot = place(level, village, tree, 1.9, 4, true);
            if (spot == null) {
                over = true;
                return;
            }
            next(Step.FETCH);
            walk();
            return;
        }
        if (his != null && !his.equals(tree)) {                         // called to another one before it fell
            tree = his;
            spot = waitingPlace(level, village, his);
            if (spot == null) over = true;
            else {
                next(Step.COME);
                walk();
            }
            return;
        }
        idle = his == null ? idle + 1 : 0;
        if (idle > NO_TREE || age > LONGEST) over = true;
        else if (step == Step.COME) {
            if (hasCome(1)) next(Step.WAIT);
            else if (isLate()) over = true;
        } else {
            golem.getNavigation().stop();
            golem.getLookControl().setLookAt(with, 20, 20);
        }
    }

    /** With the trunk on its shoulder: along with him, a few blocks off while he fells the next one. */
    private void carry(ServerLevel level, VillageManager village, @Nullable LumberjackActivity job) {
        if (own.move() != GolemMove.LOG_CARRY) {
            over = true;
            return;
        }
        if (ticks % 5 != 0) return;
        BlockPos his = job == null ? null : job.treeAt();
        boolean banks = isBanking(with), sheltered = village.getBuildings().stream().anyMatch(b -> b instanceof StorageBuilding && b.isInRoom(with.blockPosition()));
        idle = his != null || banks ? 0 : idle + 5;
        // After CARRIES he goes home with what he has, as he does without it, and it walks along. Here: he is in the storage, has gone off to
        // something else, or still fells for a pack that is nowhere near full. Or it is the only one left in the village.
        if (banks && (sheltered || isNearHisStorage(village)) || idle > IDLE_TICKS || ticks > ALONE || ticks % 200 == 0 && !isAnotherOnItsFeet(level, village)) {
            spot = storagePlace(level, village);
            if (spot == null || idle > 0 && golem.distanceToSqr(spot) > 64 * 64) putDown();
            else {
                next(Step.DELIVER);
                walk();
            }
            return;
        }
        if (his != null) {
            if (!his.equals(tree)) {
                tree = his;
                spot = waitingPlace(level, village, his);
            }
            // No good place there: where it stands, as long as that is not under the tree.
            if (spot != null && golem.distanceToSqr(spot) > 1) {
                if (golem.getNavigation().isDone() && !GolemVisitGoal.lastSteps(golem, spot, own.pace())) {
                    GolemNavigation map = GolemNavigation.onTheMap(golem);
                    if (map != null && ticks % 20 == 0) map.walkTo(spot, own.pace());
                }
                return;
            }
            golem.getNavigation().stop();
            golem.getLookControl().setLookAt(with, 20, 20);
            return;
        }
        tree = null;
        if (golem.distanceToSqr(with) < 3.5 * 3.5) {
            golem.getLookControl().setLookAt(with, 20, 20);
            if (!banks) golem.getNavigation().stop();
        }
        if (ticks % 10 != 0 || !banks && golem.distanceToSqr(with) < 25) return;
        double turn = with.getYRot() * Mth.DEG_TO_RAD, side = (golem.getId() & 1) == 0 ? 1 : -1;
        Vec3 beside = with.position().add(-Math.cos(turn) * side * BESIDE + Math.sin(turn), 0, -Math.sin(turn) * side * BESIDE - Math.cos(turn));
        if (golem.position().distanceToSqr(beside) < 1.2) return;
        if (!golem.getNavigation().moveTo(beside.x, beside.y, beside.z, own.pace()) && golem.distanceToSqr(with) > 16) golem.getNavigation().moveTo(with, own.pace());
    }

    private boolean isNearHisStorage(VillageManager village) {
        for (Building building : village.getBuildings())
            if (building instanceof StorageBuilding && building.isValid() && building.getDoorPos() != null && with.blockPosition().distSqr(building.getDoorPos()) < 9) return true;
        return false;
    }

    private void putDown() {
        golem.getNavigation().stop();
        yaw = golem.getYRot();
        own.release();
        next(Step.DOWN);
    }

    private void standStill() {
        golem.getNavigation().stop();
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, 10));
        golem.yBodyRot = golem.yHeadRot = golem.getYRot();
    }

    private void woodSound(ServerLevel level, Vec3 at, float loud) {
        level.playSound(null, at.x, at.y, at.z, wood.defaultBlockState().getSoundType(level, BlockPos.containing(at), golem).getPlaceSound(), SoundSource.NEUTRAL, loud, 0.75F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wood.defaultBlockState()), at.x, at.y + 0.2, at.z, 8, 0.4, 0.1, 0.4, 0.03);
    }

    @Override
    public void stop() {
        if (own.move() == GolemMove.LOG_CARRY) {
            // Called away in the middle of it: the trunk drops.
            if (!own.isReleased() && golem.isAlive() && golem.level() instanceof ServerLevel level) woodSound(level, golem.position().add(0, 0.5, 0), 0.9F);
            own.stop();
        }
        if (with != null) GolemLogs.noMore(with.getNpcId(), golem.getUUID());
        golem.getNavigation().stop();
        nextLook = golem.tickCount + REST + golem.getRandom().nextInt(REST);
        with = null;
        tree = null;
        spot = null;
    }

    /** For a test. */
    String state() {
        return with == null ? "none" : step + " " + ticks;
    }
}
