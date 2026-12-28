package com.alex.test.village.golem;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The tower shield against archers: it goes down behind it for a moment, turned to the one who shoots, and what arrows come from there
 * fall to the ground before it, those meant for somebody close behind it too. Then it goes for them again.
 */
public final class GolemShieldGoal extends Goal {

    private static final int LOOKS_EVERY = 5, UP_AFTER = 5;
    private static final double NOT_NEARER = 5, SWORD_NEAR = 3.2, HALF_WIDE = 1.35;
    private static final float TURN = 18F;

    private final IronGolem golem;
    private final VillageGolem own;
    private int nextLook, ticks;
    private long againAt = Long.MIN_VALUE / 2;
    @Nullable private LivingEntity shooter;
    private boolean released;

    GolemShieldGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextLook) return false;
        nextLook = golem.tickCount + LOOKS_EVERY;
        if (!own.has(GolemUpgrade.SHIELD) || golem.level().getGameTime() < againAt || !golem.isAlive() || !golem.onGround() || golem.isPassenger() || golem.isLeashed()
                || own.move() != null || own.indoors() != null || VillageGolem.isInDoorway(golem) || isSwordNear()) return false;
        shooter = nearestShooter();
        return shooter != null;
    }

    private boolean isSwordNear() {
        return !golem.level().getEntitiesOfClass(Mob.class, golem.getBoundingBox().inflate(SWORD_NEAR, 1, SWORD_NEAR),
                one -> one instanceof Enemy && one.isAlive() && !isShooter(one)).isEmpty();
    }

    private static boolean isShooter(Mob one) {
        return one.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem);
    }

    /** One with a bow who is after it, or after somebody it could stand before. */
    @Nullable
    private LivingEntity nearestShooter() {
        LivingEntity best = null;
        double far = SculptorBalance.SHIELD_FROM;
        for (Mob one : golem.level().getEntitiesOfClass(Mob.class, golem.getBoundingBox().inflate(far, 8, far), one -> one instanceof Enemy && one.isAlive() && isShooter(one))) {
            LivingEntity at = one.getTarget();
            double distance = golem.distanceTo(one);
            if (at == null || distance > far || distance < NOT_NEARER || at != golem && !isCovered(at, one.position())) continue;
            if (best != null && distance >= golem.distanceTo(best) || !golem.getSensing().hasLineOfSight(one)) continue;
            best = one;
        }
        return best;
    }

    /** Close behind it, seen from there. */
    private boolean isCovered(LivingEntity one, Vec3 from) {
        Vec3 to = one.position().subtract(golem.position()), way = from.subtract(golem.position());
        return to.horizontalDistance() <= SculptorBalance.SHIELD_COVERS && to.x * way.x + to.z * way.z < 0;
    }

    @Override
    public void start() {
        golem.getNavigation().stop();
        ticks = 0;
        released = false;
        own.play(GolemMove.COVER);
    }

    @Override
    public boolean canContinueToUse() {
        return golem.isAlive() && own.move() == GolemMove.COVER && ticks < SculptorBalance.SHIELD_STANDS + GolemMove.COVER.back() && !golem.isPassenger();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        golem.getNavigation().stop();
        ticks++;
        if (shooter != null && shooter.isAlive() && !released) {
            float want = (float) (Mth.atan2(shooter.getZ() - golem.getZ(), shooter.getX() - golem.getX()) * Mth.RAD_TO_DEG) - 90F, yaw = Mth.approachDegrees(golem.getYRot(), want, TURN);
            golem.setYRot(yaw);
            golem.setYBodyRot(yaw);
            golem.setYHeadRot(yaw);
        }
        if (!released && ticks > GolemMove.COVER.reached() && (ticks >= SculptorBalance.SHIELD_STANDS || shooter == null || !shooter.isAlive() || isSwordNear())) {
            released = true;
            own.release();
            ticks = SculptorBalance.SHIELD_STANDS;
        }
        if (!isUp(own)) return;
        // Those that would fly past close beside it are caught at the shield, not behind its back.
        Vec3 ahead = Vec3.directionFromRotation(0, golem.getYRot());
        for (AbstractArrow arrow : golem.level().getEntitiesOfClass(AbstractArrow.class, golem.getBoundingBox().inflate(4.5, 1, 4.5))) {
            if (!isFromTheFront(golem, arrow)) continue;
            Vec3 now = arrow.position().subtract(golem.position()), then = now.add(arrow.getDeltaMovement());
            double before = now.x * ahead.x + now.z * ahead.z, after = then.x * ahead.x + then.z * ahead.z, share = (before - 0.9) / (before - after);
            if (before < 0.9 || after > 0.9) continue;
            Vec3 at = now.lerp(then, share);
            double beside = Math.abs(at.x * ahead.z - at.z * ahead.x);
            if (beside > HALF_WIDE || at.y < -0.2 || at.y > 2.9) continue;
            arrow.setPos(golem.position().add(at));
            stop(golem, arrow);
        }
    }

    @Override
    public void stop() {
        againAt = golem.level().getGameTime() + SculptorBalance.SHIELD_AGAIN;
        if (own.move() == GolemMove.COVER) own.stop();
        shooter = null;
    }

    private static boolean isUp(VillageGolem own) {
        return own.move() == GolemMove.COVER && own.moveAge() >= UP_AFTER && !own.isReleased();
    }

    private static boolean isFromTheFront(IronGolem golem, AbstractArrow arrow) {
        Vec3 ahead = Vec3.directionFromRotation(0, golem.getYRot()), flies = arrow.getDeltaMovement();
        double pace = flies.horizontalDistance();
        return arrow.getOwner() instanceof Enemy && pace > 0.3 && (flies.x * ahead.x + flies.z * ahead.z) / pace < -0.35;
    }

    private static void stop(IronGolem golem, AbstractArrow arrow) {
        Vec3 flies = arrow.getDeltaMovement();
        arrow.setDeltaMovement(flies.x * -0.08, 0.12, flies.z * -0.08);
        arrow.hasImpulse = true;
        arrow.hurtMarked = true;
        if (golem.level() instanceof ServerLevel level) level.playSound(null, golem.getX(), golem.getY() + 1.2, golem.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.NEUTRAL, 0.9F, 0.7F + level.random.nextFloat() * 0.2F);
    }

    /** One that got to its mark all the same: the golem itself, or somebody who stands behind it. */
    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || !(arrow.level() instanceof ServerLevel level) || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(arrow.getOwner() instanceof Enemy) || hit.getEntity() instanceof Enemy) return;
        Entity at = hit.getEntity();
        double far = SculptorBalance.SHIELD_COVERS;
        for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, at.getBoundingBox().inflate(far, 1, far), VillageGolem::isIronGolem)) {
            VillageGolem own = VillageGolem.of(golem);
            if (!isUp(own) || !isFromTheFront(golem, arrow)) continue;
            Vec3 ahead = Vec3.directionFromRotation(0, golem.getYRot()), to = at.position().subtract(golem.position());
            if (at != golem && (to.horizontalDistance() > far || to.x * ahead.x + to.z * ahead.z > 0)) continue;
            event.setCanceled(true);
            stop(golem, arrow);
            return;
        }
    }
}
