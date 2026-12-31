package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** A snow golem puts something out with its own snowballs and its own three throws: a friend who burns, also in the middle of a fight; or a fire at a house or field. */
abstract class SnowDouseGoal extends Goal {

    protected final SnowGolem golem;
    protected final VillageSnowGolem own;
    private final SnowThrowRound round;
    private int nextAt;
    /** Its throw has begun; the ball is out of its hand. */
    private boolean begun, thrown = true;

    SnowDouseGoal(SnowGolem golem, VillageSnowGolem own) {
        this.golem = golem;
        this.own = own;
        round = new SnowThrowRound(golem.getRandom());
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    protected ServerLevel level() { return (ServerLevel) golem.level(); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    /** Its hands and feet are its own: not asleep in the magic, not being mended, not in the middle of another throw. */
    protected boolean isFree() {
        return WalkFeel.golemFire && golem.isAlive() && !golem.isPassenger() && own.mendPlace() == null && own.village() != null && !Frost.isFrozen(golem);
    }

    /** The point it throws at, or null for not from here. */
    @Nullable
    protected abstract Vec3 aim();

    protected abstract Snowball ball();

    protected abstract Vec3 leads();

    /** One tick of throwing; {@code true} on the tick the ball leaves its hand. */
    protected boolean throwsNow() {
        Vec3 at = aim();
        if (at == null) return false;
        golem.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
        float yaw = (float) (Mth.atan2(at.z - golem.getZ(), at.x - golem.getX()) * Mth.RAD_TO_DEG) - 90F;
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, 25));
        golem.setYBodyRot(golem.getYRot());
        SnowMove move = own.move();
        if (!begun) {
            if (golem.tickCount < nextAt || !handsFree() || Math.abs(Mth.wrapDegrees(yaw - golem.getYRot())) > 30) return false;
            begun = true;
            thrown = false;
            own.play(round.next());
            return false;
        }
        // Something else has come into it.
        if (!move.isThrow()) begun = !(thrown = true);
        if (thrown || own.elapsed() < move.does) return false;
        begun = false;
        thrown = true;
        nextAt = golem.tickCount + (golem.getTarget() == null ? FireRules.NEXT : FireRules.NEXT_IN_A_FIGHT);
        SnowGolemFightGoal.shoot(golem, ball(), at, leads(), 1.5F, 0.4F);
        return true;
    }

    protected boolean hasThrown() { return thrown; }
    protected boolean isRested() { return golem.tickCount >= nextAt; }

    /** Doing nothing, or only bringing its arm back after a throw. */
    protected boolean handsFree() {
        SnowMove move = own.move();
        return move == SnowMove.NONE || move.isThrow() && own.elapsed() > move.does + 2;
    }

    @Override
    public void start() {
        begun = false;
        thrown = true;
    }

    static void clear() { Friend.LOOKED_AFTER.clear(); }

    // -----------------------------------------------------------------------------------------------------------------

    /** Somebody burns near by. */
    static final class Friend extends SnowDouseGoal {
        /** Turned and thrown by then, or not at all. */
        private static final int LONGEST = 40;
        /** So that not every golem near throws at the same one. */
        private static final Map<LivingEntity, Long> LOOKED_AFTER = new WeakHashMap<>();
        @Nullable private LivingEntity who;
        private boolean done;
        private int began;

        Friend(SnowGolem golem, VillageSnowGolem own) { super(golem, own); }

        @Override
        public boolean canUse() {
            // Every second or fourth tick: in a fight its hands are free for a moment only.
            if (!isRested() || !isFree() || !handsFree() || golem.getTarget() == null && (golem.tickCount + golem.getId()) % 4 > 1) return false;
            long now = level().getGameTime();
            who = null;
            for (LivingEntity one : level().getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(FireRules.SAVES, 6, FireRules.SAVES), one -> one.isOnFire() && SnowDouse.isSaved(golem, one)))
                if ((who == null || golem.distanceToSqr(one) < golem.distanceToSqr(who)) && golem.distanceToSqr(one) <= FireRules.SAVES * FireRules.SAVES
                        && now >= LOOKED_AFTER.getOrDefault(one, 0L) && golem.getSensing().hasLineOfSight(one)) who = one;
            return who != null;
        }

        @Override
        public boolean canContinueToUse() {
            // Not to be seen any more: no standing about for that, least of all in a fight.
            return !done && who != null && isFree() && golem.tickCount - began < LONGEST && golem.distanceToSqr(who) < 20 * 20
                    && (!hasThrown() || SnowDouse.isSaved(golem, who) && golem.getSensing().hasLineOfSight(who));
        }

        @Override
        public void start() {
            super.start();
            done = false;
            began = golem.tickCount;
            golem.getNavigation().stop();
            LOOKED_AFTER.put(who, level().getGameTime() + 40);
        }

        @Override
        public void tick() { done |= throwsNow(); }

        @Override
        public void stop() { who = null; }

        @Override protected Vec3 aim() { return who == null || !golem.getSensing().hasLineOfSight(who) && hasThrown() ? null : who.position().add(0, who.getBbHeight() * 0.55, 0); }
        @Override protected Snowball ball() { return SnowDouse.ball(level(), golem, null); }
        @Override protected Vec3 leads() { return who.position().subtract(who.xo, who.yo, who.zo); }
    }

    /** A fire at a building or field of its village. */
    static final class Fire extends SnowDouseGoal {
        private static final int LET_BE = 1200, TOO_LONG = 400, NO_WAY = 60, RESTS = 500;
        @Nullable private BlockPos fire;
        private final Map<BlockPos, Long> letBe = new HashMap<>();
        private int began, stands;
        /** Flames in a row it could not get at. After two it goes about its other things for a while. */
        private int failed, restsUntil;

        Fire(SnowGolem golem, VillageSnowGolem own) { super(golem, own); }

        @Override
        public boolean canUse() {
            if ((golem.tickCount + golem.getId()) % 10 != 0 || golem.tickCount < restsUntil || golem.isLeashed() || golem.getTarget() != null || !isFree() || own.isCalled() || own.move() != SnowMove.NONE) return false;
            fire = next();
            return fire != null;
        }

        @Nullable
        private BlockPos next() {
            VillageManager village = own.village();
            if (village == null) return null;
            letBe.values().removeIf(until -> level().getGameTime() >= until);
            return VillageFires.nearest(level(), village, golem.getId(), golem.blockPosition(), letBe);
        }

        @Override
        public boolean canContinueToUse() { return fire != null && golem.getTarget() == null && !golem.isLeashed() && isFree() && !own.isCalled(); }

        @Override
        public void start() {
            super.start();
            began = golem.tickCount;
            stands = 0;
        }

        @Override
        public void stop() {
            fire = null;
            golem.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (!VillageFires.isOne(level(), fire) && hasThrown()) {
                // That one is out: the next flame, or done.
                failed = 0;
                fire = next();
                if (fire == null) return;
                start();
            }
            VillageFires.isAt(level(), fire, golem.getId());
            if (golem.tickCount - began > TOO_LONG || stands > NO_WAY) {
                letBe.put(fire, level().getGameTime() + LET_BE);
                if (++failed >= 2) {
                    failed = 0;
                    restsUntil = golem.tickCount + RESTS;
                }
                fire = null;
                return;
            }
            double away = Math.sqrt(golem.distanceToSqr(Vec3.atBottomCenterOf(fire)));
            boolean sees = sees();
            if (!hasThrown() || FireRules.throwsFrom(away, sees) && !FireRules.goesNearer(away, sees)) {
                golem.getNavigation().stop();
                stands = 0;
                throwsNow();
                return;
            }
            if (!FireRules.goesNearer(away, sees)) {
                golem.getNavigation().stop();
                stands++;
                return;
            }
            if (golem.getNavigation().isDone()) stands++;
            if (golem.tickCount % 10 == 0) golem.getNavigation().moveTo(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, 1.2);
        }

        private boolean sees() {
            Vec3 at = middle(), from = golem.getEyePosition();
            HitResult hit = level().clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, golem));
            return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(at) < 0.8 * 0.8;
        }

        private Vec3 middle() { return Vec3.atBottomCenterOf(fire).add(0, 0.15, 0); }

        @Override protected Vec3 aim() { return fire == null ? null : middle(); }
        @Override protected Snowball ball() { return SnowDouse.ball(level(), golem, fire); }
        @Override protected Vec3 leads() { return Vec3.ZERO; }
    }
}
