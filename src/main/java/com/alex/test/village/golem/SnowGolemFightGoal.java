package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * How a snow golem of the village fights: from a distance. It throws snowballs that slow, now and then an ice block that
 * freezes, and backs away slowly with its face to the enemy when one comes near. In place of Minecraft's ranged attack,
 * which walks toward the enemy. What the throws do is in {@link SnowThrows}.
 */
final class SnowGolemFightGoal extends Goal {

    /** Nearer than this it backs away; farther than this it comes closer. */
    private static final double NEAR = 6.5, FAR = 11, REACH = 15;
    private static final double ICE_FROM = 2.5, ICE_TO = 11;
    private static final float BACK = 0.9F, TURN = 20F;
    /** The ways it can step while it looks at its enemy, ahead and to the left. Forward only past others at its back. */
    private static final float[][] WAYS = {{-1, 0}, {-0.7F, 0.7F}, {-0.7F, -0.7F}, {0, 1}, {0, -1}, {0.7F, 0.7F}, {0.7F, -0.7F}};
    private static final SnowMove[] THROWS = {SnowMove.THROW_OVER, SnowMove.THROW_UNDER, SnowMove.THROW_TURN};

    private final SnowGolem golem;
    private final VillageSnowGolem own;
    private int ballAt, iceAt, unseen, way = -1, wayUntil, throwsLeft;
    /** Away from everybody who is near, the nearest counting most; zero when nobody is. */
    private Vec3 away = Vec3.ZERO;
    private boolean thrown;
    private final SnowMove[] round = THROWS.clone();

    SnowGolemFightGoal(SnowGolem golem, VillageSnowGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = golem.getTarget();
        return target != null && target.isAlive() && !golem.isPassenger() && GolemFightGoal.isFoe(golem, target, target);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        unseen = 0;
        way = -1;
        // A throw still going on is not one of its own: it puts out a friend in the middle of a fight.
        thrown = true;
        // Not all of them at once.
        ballAt = golem.tickCount + 6 + golem.getRandom().nextInt(14);
        iceAt = Math.max(iceAt, golem.tickCount + 30);
    }

    @Override
    public void stop() {
        golem.getNavigation().stop();
        golem.setZza(0);
        golem.setXxa(0);
    }

    @Override
    public void tick() {
        LivingEntity target = golem.getTarget();
        if (target == null) return;
        ServerLevel level = (ServerLevel) golem.level();
        if (golem.tickCount % 5 == 0) target = lookRound(level, target);
        double far = golem.distanceTo(target);
        boolean sees = golem.getSensing().hasLineOfSight(target);
        unseen = sees ? 0 : unseen + 1;
        golem.getLookControl().setLookAt(target, 30, 30);
        SnowMove move = own.move();
        walk(target, far, move);
        if (move == SnowMove.NONE) begin(target, far, sees);
        else if (!thrown && move.does > 0 && own.elapsed() >= move.does) {
            thrown = true;
            SnowThrows.go(level, golem, own, target, move == SnowMove.ICE);
        }
    }

    /** Who is near and which way is away from them all. It turns to the nearest, or one would beat it from behind. */
    private LivingEntity lookRound(ServerLevel level, LivingEntity target) {
        Vec3 sum = Vec3.ZERO;
        LivingEntity nearest = target;
        double least = golem.distanceTo(target);
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(NEAR, 3, NEAR), one -> GolemFightGoal.isFoe(golem, target, one))) {
            Vec3 from = golem.position().subtract(one.position()).multiply(1, 0, 1);
            double far = Math.max(0.3, from.length());
            if (far > NEAR || Frost.isFrozen(one) || !golem.getSensing().hasLineOfSight(one)) continue;
            sum = sum.add(from.scale(1 / (far * far)));
            // Clearly nearer, so that it does not turn to and fro between two.
            if (far < least - 1.5 && !thrownAt()) {
                nearest = one;
                least = far;
            }
        }
        away = sum.lengthSqr() < 1e-4 ? Vec3.ZERO : sum.normalize();
        if (nearest != target) golem.setTarget(nearest);
        return nearest;
    }

    /** In the middle of a throw: that one still goes where it was aimed. */
    private boolean thrownAt() {
        return own.move().does > 0 && !thrown;
    }

    private void begin(LivingEntity target, double far, boolean sees) {
        if (!sees || far > REACH) return;
        if (golem.tickCount >= iceAt && far >= ICE_FROM && far <= ICE_TO && Frost.canFreeze(target)) {
            iceAt = golem.tickCount + SculptorBalance.ICE_EVERY;
            ballAt = golem.tickCount + SculptorBalance.SNOWBALL_EVERY + SnowMove.ICE.ticks;
            begin(SnowMove.ICE);
            golem.level().playSound(null, golem.blockPosition(), SoundEvents.POWDER_SNOW_PLACE, SoundSource.NEUTRAL, 1F, 0.7F);
        } else if (golem.tickCount >= ballAt) {
            ballAt = golem.tickCount + SculptorBalance.SNOWBALL_EVERY + golem.getRandom().nextInt(6);
            begin(next());
        }
    }

    private void begin(SnowMove move) {
        thrown = false;
        own.play(move);
    }

    /** Every way of throwing as often as the others, dealt out in shuffled rounds. */
    private SnowMove next() {
        if (throwsLeft == 0) {
            for (int i = round.length - 1; i > 0; i--) {
                int with = golem.getRandom().nextInt(i + 1);
                SnowMove kept = round[i];
                round[i] = round[with];
                round[with] = kept;
            }
            throwsLeft = round.length;
        }
        return round[--throwsLeft];
    }

    // ---- keeping its distance ---------------------------------------------------------------------------------------

    private void walk(LivingEntity target, double far, SnowMove move) {
        if (move != SnowMove.ICE && com.alex.test.village.golem.walk.GolemNavigation.wadesAshore(golem, 1.1)) return;
        // The big one it throws from a firm stand.
        if (move == SnowMove.ICE) {
            golem.getNavigation().stop();
            face(target);
            return;
        }
        if (away != Vec3.ZERO) {
            golem.getNavigation().stop();
            face(target);
            if (golem.tickCount >= wayUntil || way >= 0 && !isFree(way)) {
                way = freeWay();
                wayUntil = golem.tickCount + 10;
            }
            if (way >= 0) golem.getMoveControl().strafe(WAYS[way][0] * BACK, WAYS[way][1] * BACK);
            return;
        }
        way = -1;
        if (far > FAR || unseen > 10) {
            VillageManager village = own.village();
            // It guards its village: nobody is followed out of it.
            if (village != null && !village.contains(target.blockPosition())) golem.getNavigation().stop();
            else if (golem.tickCount % 10 == 0) golem.getNavigation().moveTo(target, 1.1);
            return;
        }
        golem.getNavigation().stop();
        face(target);
    }

    private void face(LivingEntity target) {
        float yaw = (float) (Mth.atan2(target.getZ() - golem.getZ(), target.getX() - golem.getX()) * Mth.RAD_TO_DEG) - 90F;
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, TURN));
        golem.setYBodyRot(golem.getYRot());
    }

    private int freeWay() {
        int best = -1;
        double most = -0.3;
        for (int i = 0; i < WAYS.length; i++) {
            // Two that are as good: not always the same one.
            double good = step(i).dot(away) + golem.getRandom().nextDouble() * 0.1;
            if (good > most && isFree(i)) {
                most = good;
                best = i;
            }
        }
        return best;
    }

    /** That way in the world, a block long. */
    private Vec3 step(int one) {
        float yaw = golem.getYRot() * Mth.DEG_TO_RAD;
        double ahead = WAYS[one][0], left = WAYS[one][1];
        return new Vec3(left * Mth.cos(yaw) - ahead * Mth.sin(yaw), 0, ahead * Mth.cos(yaw) + left * Mth.sin(yaw)).normalize();
    }

    /** Firm ground a step that way, dry unless it stands in water itself, no higher and at most a block lower, inside the village if it stands in it. */
    private boolean isFree(int one) {
        Vec3 step = step(one);
        VillageManager village = own.village();
        boolean inside = village != null && village.contains(golem.blockPosition());
        for (double d = 0.6; d <= 1.3; d += 0.7) {
            Vec3 at = golem.position().add(step.scale(d));
            AABB body = golem.getDimensions(golem.getPose()).makeBoundingBox(at).deflate(0.02);
            if (!golem.level().noCollision(golem, body) || !golem.isInWater() && golem.level().containsAnyLiquid(body.expandTowards(0, -1, 0))) return false;
            if (golem.level().noCollision(golem, body.move(0, -1.1, 0))) return false;
            if (inside && !village.contains(BlockPos.containing(at))) return false;
            if (!com.alex.test.village.golem.walk.GolemNavigation.mayStand(golem, at)) return false;
        }
        return true;
    }

    /** Aims so that it comes down on somebody who keeps walking. */
    static void shoot(SnowGolem golem, Snowball ball, LivingEntity target, float speed) {
        shoot(golem, ball, target.position().add(0, target.getBbHeight() * 0.55, 0), target.position().subtract(target.xo, target.yo, target.zo), speed, 1.5F);
    }

    /** @param walks how far what it aims at goes in a tick */
    static void shoot(SnowGolem golem, Snowball ball, Vec3 to, Vec3 walks, float speed, float astray) {
        Vec3 from = ball.position();
        double ticks = Math.min(20, from.distanceTo(to) / speed);
        to = to.add(walks.x * ticks, 0, walks.z * ticks);
        // What gravity takes off on the way.
        double drops = 0.5 * ball.getGravity() * ticks * ticks;
        ball.shoot(to.x - from.x, to.y - from.y + drops, to.z - from.z, speed, astray);
        golem.level().addFreshEntity(ball);
    }

    static Snowball ball(ServerLevel level, SnowGolem golem, boolean ice, boolean clear) {
        Snowball ball = new Snowball(level, golem);
        if (ice) ball.setItem(new ItemStack(clear ? Items.BLUE_ICE : Items.ICE));
        Vec3 ahead = Vec3.directionFromRotation(0, golem.getYRot());
        ball.setPos(golem.getX() + ahead.x * 0.45, golem.getY() + (ice ? 2.05 : 1.45), golem.getZ() + ahead.z * 0.45);
        return ball;
    }
}
