package com.alex.test.village.golem;

import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.raid.warlord.RaidWarlord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A golem's own moves in a fight: the charge, the slam, the sweep and the throw ({@link GolemBlow}). One move at a
 * time; {@link GolemMeleeGoal} does the chasing and Minecraft's swing between them. It hits monsters only, never a
 * creeper, a villager, a pet or a player. Never through {@code doHurtTarget}: that would play the swing on every client.
 */
final class GolemFightGoal extends Goal {

    private static final int LOOKS_EVERY = 5;
    private static final float TURN = 14F, TURN_RUNNING = 5F;
    /** Farther from its place than this the held one has got away (an enderman). */
    private static final double SLIPPED = 2.5;

    private final IronGolem golem;
    private final VillageGolem own;
    final GolemBlows blows;
    private final Set<UUID> hit = new HashSet<>();
    @Nullable private GolemBlow asked, now;
    @Nullable private LivingEntity target;
    private int tick, liftedAt, nextLook;
    private long restsUntil;
    private boolean over;
    private float way;
    /** When each one held was last held, by any golem: two never pull at the same one. */
    private static final Map<Mob, Long> CARRIED = new WeakHashMap<>();
    /** The one in its hands, or in the air from them. */
    @Nullable private Mob held, thrown;
    /** Somebody sat on its shoulder when this move began: the players see the move made for that, to its end. */
    private boolean carrying;
    private int thrownAt;

    GolemFightGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        this.blows = new GolemBlows(golem.getRandom()::nextInt, blow -> switch (blow) {
            case BASH -> own.has(GolemUpgrade.SHIELD);
            case STOMP -> own.has(GolemUpgrade.COLOSSUS);
            default -> true;
        });
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    boolean isResting() {
        return golem.level().getGameTime() < restsUntil;
    }

    boolean isAsked() {
        return asked != null;
    }

    /** The one it chases is within its reach: true if its next move is the plain swing. */
    boolean swingsNow(LivingEntity at) {
        if (!isFree(at) || golem.level().getGameTime() - lastSwing < SWING_EVERY) return true;
        // One stands frozen before it: its slam comes now, if this round of the pile still has it, and breaks the ice.
        boolean ice = Frost.isFrozen(at) && blows.has(GolemBlow.SLAM) && fits(GolemBlow.SLAM, at) && blows.take(GolemBlow.SLAM);
        GolemBlow next = ice ? GolemBlow.SLAM : blows.draw(blow -> fits(blow, at));
        if (next == GolemBlow.SWING) {
            lastSwing = golem.level().getGameTime();
            return true;
        }
        asked = next;
        return false;
    }

    /** Minecraft swings once in 20 ticks; asked in between, nothing is drawn. */
    private static final int SWING_EVERY = 20;
    private long lastSwing = Long.MIN_VALUE / 2;

    private boolean isFree(LivingEntity at) {
        return at.isAlive() && at instanceof Enemy && golem.onGround() && !golem.isPassenger() && !golem.isLeashed()
                && own.move() == null && own.indoors() == null && !VillageGolem.isInDoorway(golem);
    }

    private boolean fits(GolemBlow blow, LivingEntity at) {
        return switch (blow) {
            case SWING, SWEEP, SLAM -> true;
            case CHARGE -> false;                                      // begins from farther off, see canUse
            case THROW -> canLift(at);
            case BASH -> own.has(GolemUpgrade.SHIELD);
            case STOMP -> own.has(GolemUpgrade.COLOSSUS);
        };
    }

    /** 1, or how much bigger a Colossus is: its arms reach as much farther. */
    private double size() {
        return golem.getScale();
    }

    @Override
    public boolean canUse() {
        LivingEntity at = golem.getTarget();
        if (at == null || !isFree(at)) {
            asked = null;
            return false;
        }
        if (asked != null) return true;
        if (golem.tickCount < nextLook || isResting() || !blows.has(GolemBlow.CHARGE)) return false;
        nextLook = golem.tickCount + LOOKS_EVERY;
        double distance = flat(at.position().subtract(golem.position())).length();
        if (distance < GolemBlow.CHARGE_FROM || distance > GolemBlow.CHARGE_TO || !golem.getSensing().hasLineOfSight(at) || !isWayFree(at)
                || !blows.take(GolemBlow.CHARGE)) return false;
        asked = GolemBlow.CHARGE;
        return true;
    }

    @Override
    public void start() {
        now = asked;
        asked = null;
        target = golem.getTarget();
        tick = 0;
        liftedAt = -1;
        ringFrom = null;
        over = false;
        held = thrown = null;
        carrying = golem.isVehicle();
        hit.clear();
        golem.getNavigation().stop();
        way = golem.getYRot();
        own.play(GolemMove.valueOf(now.name()));
    }

    @Override
    public boolean canContinueToUse() {
        return !over && golem.isAlive() && !golem.isPassenger() && !golem.isLeashed();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        golem.getNavigation().stop();
        tick++;
        switch (now) {
            case SLAM -> slam(level);
            case SWEEP -> sweep(level);
            case CHARGE -> charge(level);
            case THROW -> toss(level);
            case BASH -> bash(level);
            case STOMP -> stomp(level);
            default -> over = true;
        }
    }

    @Override
    public void stop() {
        held = null;
        land(null);
        GolemMove move = own.move();
        if (move != null && now != null && move.name().equals(now.name())) own.stop();
        now = null;
        target = null;
        restsUntil = golem.level().getGameTime() + GolemBlow.PAUSE;
    }

    // ---- the moves ------------------------------------------------------------------------------------------------

    private void slam(ServerLevel level) {
        if (tick < GolemBlow.SLAM_HITS - 3) turnTo(target, TURN);
        if (tick == GolemBlow.SLAM_HITS) {
            Vec3 at = golem.position().add(ahead().scale(GolemBlow.SLAM_AHEAD * size()));
            BlockState ground = ground(level, at);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, 40, 0.7, 0.1, 0.7, 0.2);
            for (int i = 0; i < 28; i++) {
                double a = i * Math.PI * 2 / 28, out = GolemBlow.SLAM_RADIUS * size() * (0.55 + 0.4 * level.random.nextDouble());
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x + Math.cos(a) * out, at.y + 0.1, at.z + Math.sin(a) * out, 2, 0.15, 0.05, 0.15, 0.12);
            }
            sound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 0.9F, 0.8F);
            for (LivingEntity foe : foes(at, GolemBlow.SLAM_RADIUS * size())) {
                strike(foe);
                Frost.shatter(level, golem, foe, now.damage(golem.getAttributeValue(Attributes.ATTACK_DAMAGE), foe == target, 0.5));
                push(foe, flat(foe.position().subtract(golem.position())), 0.75, 0.42);
                hit.add(foe.getUUID());
            }
            ringFrom = own.has(GolemUpgrade.RUNES) ? at : null;
            if (ringFrom != null) sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.6F, 0.7F);
        }
        if (ringFrom != null) ring(level, tick - GolemBlow.SLAM_HITS);
        if (tick >= GolemMove.SLAM.reached()) over = true;
    }

    /** Where the ring of its rune fists runs out from; null when it has none. */
    @Nullable private Vec3 ringFrom;

    /** Runs outwards over the ground and takes everybody once whom the slam itself did not reach. */
    private void ring(ServerLevel level, int age) {
        double out = 1 + age * GolemBlow.RING_PACE;
        if (out > SculptorBalance.RING_REACH + 0.4) {
            ringFrom = null;
            return;
        }
        int dots = (int) (out * 9);
        for (int i = 0; i < dots; i++) {
            double a = (i + (age % 2) * 0.5) * Math.PI * 2 / dots;
            level.sendParticles(i % 3 == 0 ? ParticleTypes.WITCH : RING, ringFrom.x + Math.cos(a) * out, ringFrom.y + 0.15, ringFrom.z + Math.sin(a) * out, 1, 0.05, 0.06, 0.05, 0);
        }
        for (LivingEntity foe : foes(ringFrom, out)) {
            if (!hit.add(foe.getUUID())) continue;
            foe.hurt(golem.damageSources().mobAttack(golem), SculptorBalance.RING_DAMAGE);
            push(foe, flat(foe.position().subtract(ringFrom)), SculptorBalance.RING_PUSH, 0.3);
        }
    }

    private static final DustParticleOptions RING = new DustParticleOptions(new org.joml.Vector3f(0.75F, 0.45F, 1.0F), 1.3F);

    private void bash(ServerLevel level) {
        if (tick < GolemBlow.BASH_HITS - 2) turnTo(target, TURN);
        if (tick == GolemBlow.BASH_HITS - 2) sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.5F);
        if (tick == GolemBlow.BASH_HITS) {
            Vec3 ahead = ahead();
            boolean any = false;
            for (LivingEntity foe : foes(golem.position(), GolemBlow.BASH_REACH * size())) {
                Vec3 to = flat(foe.position().subtract(golem.position()));
                if (Math.toDegrees(Math.acos(Mth.clamp(to.normalize().dot(ahead), -1, 1))) > GolemBlow.BASH_HALF_ANGLE) continue;
                strike(foe);
                push(foe, ahead.scale(2).add(to.normalize()), GolemBlow.BASH_PUSH, 0.32);
                foe.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, GolemBlow.BASH_SLOWS, 1), golem);
                any = true;
            }
            if (any) {
                sound(SoundEvents.SHIELD_BLOCK, 1.3F, 0.6F);
                sound(SoundEvents.IRON_GOLEM_ATTACK, 0.9F, 0.8F);
                Vec3 at = golem.position().add(ahead.scale(1.6 * size()));
                level.sendParticles(ParticleTypes.CRIT, at.x, at.y + 1.4, at.z, 14, 0.4, 0.5, 0.4, 0.3);
            }
        }
        if (tick >= GolemMove.BASH.reached()) over = true;
    }

    private void stomp(ServerLevel level) {
        if (tick < GolemBlow.STOMP_HITS - 4) turnTo(target, TURN);
        if (tick == GolemBlow.STOMP_HITS) {
            Vec3 at = golem.position().add(ahead().scale(0.5));
            BlockState ground = ground(level, at);
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI * 2 / 40, out = GolemBlow.STOMP_REACH * (0.25 + 0.7 * level.random.nextDouble());
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x + Math.cos(a) * out, at.y + 0.1, at.z + Math.sin(a) * out, 3, 0.15, 0.05, 0.15, 0.2);
            }
            sound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.2F, 0.55F);
            for (LivingEntity foe : foes(at, GolemBlow.STOMP_REACH)) {
                // In the air already it does not feel the ground shake.
                if (foe != target && !foe.onGround()) continue;
                strike(foe);
                Frost.shatter(level, golem, foe, now.damage(golem.getAttributeValue(Attributes.ATTACK_DAMAGE), foe == target, 0.5));
                push(foe, flat(foe.position().subtract(golem.position())), 0.35, 0.55);
                foe.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, GolemBlow.STOMP_SLOWS, 1), golem);
            }
        }
        if (tick >= GolemMove.STOMP.reached()) over = true;
    }

    private void sweep(ServerLevel level) {
        if (tick < GolemBlow.SWEEP_HITS - 3) turnTo(target, TURN);
        if (tick == GolemBlow.SWEEP_HITS - 2) sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.6F);
        if (tick == GolemBlow.SWEEP_HITS) {
            Vec3 ahead = ahead(), left = new Vec3(ahead.z, 0, -ahead.x);
            boolean any = false;
            for (LivingEntity foe : foes(golem.position(), GolemBlow.SWEEP_REACH * size())) {
                Vec3 to = flat(foe.position().subtract(golem.position()));
                double off = Math.toDegrees(Math.acos(Mth.clamp(to.normalize().dot(ahead), -1, 1)));
                if (!GolemBlow.inSweep(to.length() / size(), off, foe.getBbWidth() / 2)) continue;
                strike(foe);
                push(foe, left.add(to.normalize().scale(0.8)), 0.95, 0.25);
                any = true;
            }
            if (any) sound(SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.8F);
        }
        if (tick >= GolemMove.SWEEP.reached()) over = true;
    }

    private void charge(ServerLevel level) {
        if (liftedAt < 0) {
            if (tick <= GolemBlow.CHARGE_WINDS_UP) {
                turnTo(target, TURN);
                return;
            }
            if (target != null && target.isAlive()) turnTo(target, TURN_RUNNING);
            Vec3 ahead = ahead();
            double speed = GolemBlow.CHARGE_SPEED * (own.has(GolemUpgrade.STRIDERS) ? 1 + SculptorBalance.STRIDER_PACE : 1);
            boolean there = target == null || !target.isAlive() || gap(target) < GolemBlow.CHARGE_REACH * size() + GolemBlow.CHARGE_LIFTS * speed;
            boolean blocked = tick > GolemBlow.CHARGE_WINDS_UP + 2 && golem.horizontalCollision || !isGround(level, golem.position().add(ahead.scale(1.2 * size())))
                    || isInTheWay(level, golem.position(), ahead, 2);
            golem.setDeltaMovement(ahead.x * speed, golem.getDeltaMovement().y, ahead.z * speed);
            if ((tick - GolemBlow.CHARGE_WINDS_UP) % 6 == 0) {
                sound(SoundEvents.IRON_GOLEM_STEP, 1.0F, 0.7F);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground(level, golem.position())), golem.getX(), golem.getY() + 0.1, golem.getZ(), 8, 0.4, 0.05, 0.4, 0.1);
            }
            for (LivingEntity foe : foes(golem.position().add(ahead.scale(0.6)), 1.3 * size())) if (foe != target) ram(foe, ahead, 0.7);
            // The clip cannot lift its shoulder before it is down: until then it stands where it would hit.
            boolean ready = tick >= GolemMove.CHARGE.reached();
            if (!ready && (there || blocked)) golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
            if (ready && (there || blocked || tick > GolemBlow.CHARGE_MOST)) {
                liftedAt = tick;
                own.release();
            }
            if (blocked) golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
            return;
        }
        int since = tick - liftedAt;
        if (since == GolemBlow.CHARGE_LIFTS) {
            for (LivingEntity foe : foes(golem.position().add(ahead().scale(1.2 * size())), GolemBlow.CHARGE_REACH * size() - 0.4)) ram(foe, ahead(), foe == target ? 1.25 : 0.8);
            golem.setDeltaMovement(golem.getDeltaMovement().multiply(0.3, 1, 0.3));
        }
        if (since >= GolemMove.CHARGE.back()) over = true;
    }

    private void ram(LivingEntity foe, Vec3 ahead, double far) {
        if (!hit.add(foe.getUUID())) return;
        strike(foe);
        push(foe, ahead.scale(1.5).add(flat(foe.position().subtract(golem.position())).normalize()), far, 0.45);
        sound(SoundEvents.IRON_GOLEM_ATTACK, 1.1F, 0.7F);
    }

    private void toss(ServerLevel level) {
        if (tick < GolemBlow.GRABS) {
            turnTo(target, TURN);
            return;
        }
        if (tick == GolemBlow.GRABS) {
            if (!(target instanceof Mob mob) || !mob.isAlive() || gap(mob) > GolemBlow.GRAB_REACH * size() || !canLift(mob)) {
                over = true;                                           // it got away: the arms sink again
                return;
            }
            held = mob;
            way = golem.getYRot();
            sound(SoundEvents.IRON_GOLEM_ATTACK, 0.8F, 1.2F);
        }
        if (held != null) {
            if (tick == GolemBlow.LIFTED) {
                way = throwsTowards(level);
                if (Float.isNaN(way)) {                                // nowhere to throw it without hitting somebody: puts it down again
                    over = true;
                    return;
                }
            }
            if (tick >= GolemBlow.LIFTED) turn(way, TURN);
            // Its feet never go into the ground: a street lies lower than the grass beside it, and a skeleton is taller than the hands are high.
            Vec3 at = golem.position().add(ahead().scale(GolemBlow.heldAhead(tick + GolemBlow.AHEAD, carrying) * size())).add(0, Math.max(0.07, GolemBlow.heldUp(tick + GolemBlow.AHEAD, carrying) * size() - held.getBbHeight() / 2), 0);
            boolean blocked = tick >= GolemBlow.LIFTED && !level.noCollision(held, held.getDimensions(held.getPose()).makeBoundingBox(at).deflate(0.05));
            if (blocked || !held.isAlive() || held.isPassenger() || held.level() != level || tick > GolemBlow.GRABS && held.position().distanceTo(at) > SLIPPED) {
                over = true;                                           // it slipped away
                return;
            }
            if (tick < GolemBlow.TOSSES - GolemBlow.AHEAD) carry(held, at);
            else {
                Vec3 ahead = ahead();
                held.setDeltaMovement(ahead.x * GolemBlow.THROW_SPEED, GolemBlow.THROW_UP, ahead.z * GolemBlow.THROW_SPEED);
                held.hasImpulse = true;
                held.hurtMarked = true;
                thrown = held;
                thrownAt = tick;
                held = null;
                hit.add(thrown.getUUID());
                sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.5F);
            }
        }
        fly(level);
        if (tick >= GolemMove.THROW.reached()) over = true;
    }

    private static void carry(Mob mob, Vec3 at) {
        mob.getNavigation().stop();
        mob.setPos(at);
        mob.setDeltaMovement(Vec3.ZERO);
        mob.hasImpulse = true;                                         // every player hears of it each tick, or it trails behind the hands
        mob.fallDistance = 0;
        CARRIED.put(mob, mob.level().getGameTime());
    }

    /** The thrown one knocks over whom it meets, and takes its own share where it comes down. */
    private void fly(ServerLevel level) {
        if (thrown == null) return;
        if (!thrown.isAlive()) {
            thrown = null;
            return;
        }
        thrown.fallDistance = 0;                                       // no trampled fields
        for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, thrown.getBoundingBox().inflate(0.4), this::isFoe)) {
            if (!hit.add(foe.getUUID())) continue;
            strike(foe);
            push(foe, flat(thrown.getDeltaMovement()), 0.6, 0.3);
        }
        if (tick - thrownAt > 2 && (thrown.onGround() || thrown.horizontalCollision || thrown.isInWater())) land(level);
    }

    private void land(@Nullable ServerLevel level) {
        if (thrown == null) return;
        Mob down = thrown;
        thrown = null;
        if (!down.isAlive()) return;
        down.fallDistance = 0;
        down.hurt(golem.damageSources().mobAttack(golem), GolemBlow.THROW.damage(golem.getAttributeValue(Attributes.ATTACK_DAMAGE), true, golem.getRandom().nextDouble()));
        if (level != null) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground(level, down.position())), down.getX(), down.getY() + 0.1, down.getZ(), 20, 0.4, 0.1, 0.4, 0.15);
    }

    /** At the nearest other enemy; otherwise ahead, or beside that, where no villager or player stands. */
    private float throwsTowards(ServerLevel level) {
        LivingEntity best = null;
        for (LivingEntity foe : foes(golem.position(), GolemBlow.THROW_AIMS_WITHIN)) {
            if (foe == held || gap(foe) < 2.5) continue;
            if (isInTheWay(level, golem.position(), flat(foe.position().subtract(golem.position())).normalize(), gap(foe) + 3)) continue;
            if (Math.abs(Mth.wrapDegrees(yaw(foe) - golem.getYRot())) > 140) continue;            // it cannot turn that far in time
            if (best == null || golem.distanceToSqr(foe) < golem.distanceToSqr(best)) best = foe;
        }
        if (best != null) return yaw(best);
        for (int off : new int[]{0, 45, -45, 90, -90, 135, -135}) {
            float yaw = golem.getYRot() + off;
            if (!isInTheWay(level, golem.position(), Vec3.directionFromRotation(0, yaw), GolemBlow.THROW_AIMS_WITHIN)) return yaw;
        }
        return Float.NaN;
    }

    // ---- whom, where ----------------------------------------------------------------------------------------------

    private boolean isFoe(LivingEntity one) {
        return one != held && one != thrown && isFoe(golem, target, one);
    }

    /** Whom a golem of either kind fights: monsters, never a creeper, a player or a thief nobody has noticed. */
    static boolean isFoe(AbstractGolem golem, @Nullable LivingEntity target, LivingEntity one) {
        if (one == golem || !one.isAlive() || one instanceof Player || one instanceof Creeper) return false;
        if (one instanceof RaidThief thief && thief.isUnseen()) return false;
        return one == target || one instanceof Enemy && !isTame(one) && golem.canAttack(one);
    }

    /** A monster of another mod that belongs to somebody, as long as it is after nobody but other monsters. */
    static boolean isTame(LivingEntity one) {
        return one instanceof OwnableEntity pet && pet.getOwnerUUID() != null && !(pet.getOwner() instanceof Enemy) && !(one instanceof Mob mob && mob.getTarget() != null && !(mob.getTarget() instanceof Enemy));
    }

    private List<LivingEntity> foes(Vec3 round, double reach) {
        List<LivingEntity> found = new ArrayList<>();
        for (LivingEntity one : golem.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(round.add(0, 1.2, 0), reach * 2 + 1, 4, reach * 2 + 1), this::isFoe))
            if (flat(one.position().subtract(round)).length() - one.getBbWidth() / 2 <= reach && golem.getSensing().hasLineOfSight(one)) found.add(one);
        return found;
    }

    private void strike(LivingEntity foe) {
        foe.hurt(golem.damageSources().mobAttack(golem), now.damage(golem.getAttributeValue(Attributes.ATTACK_DAMAGE), foe == target, golem.getRandom().nextDouble()));
    }

    /** The rune of an Enchanter also works in Minecraft's own swing, which knows only how high it throws. */
    void runePush(LivingEntity foe) {
        double gives = 1 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        if (own.helper() != GolemHelper.ENCHANTER || gives <= 0 || Frost.isFrozen(foe)) return;
        Vec3 to = flat(foe.position().subtract(golem.position()));
        foe.setDeltaMovement(foe.getDeltaMovement().add((to.lengthSqr() < 1e-6 ? ahead() : to.normalize()).scale(SculptorBalance.RUNE_PUSH * gives)));
        foe.hasImpulse = true;
    }

    private void push(LivingEntity foe, Vec3 where, double far, double up) {
        double gives = 1 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        // Ice holds it where it is.
        if (gives <= 0 || Frost.isFrozen(foe)) return;
        Vec3 to = where.lengthSqr() < 1e-6 ? ahead() : where.normalize();
        if (own.helper() == GolemHelper.ENCHANTER) far += SculptorBalance.RUNE_PUSH;
        foe.setDeltaMovement(to.x * far * gives, up * gives, to.z * far * gives);
        foe.hasImpulse = true;
    }

    /** Only what is smaller than itself and nothing special; and there must be room over its head. */
    private boolean canLift(LivingEntity one) {
        return one instanceof Mob mob && isFoe(mob) && !Frost.isFrozen(mob) && mob.getBbWidth() <= 1.0F && mob.getBbHeight() <= 2.3F && !mob.isPassenger() && !mob.isVehicle()
                && golem.level().getGameTime() - CARRIED.getOrDefault(mob, Long.MIN_VALUE / 2) > 3
                && !(mob instanceof RaidWarlord) && !mob.getType().is(Tags.EntityTypes.BOSSES) && mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 0.8
                && golem.level().noCollision(golem, AABB.ofSize(golem.position().add(0, 3.6 * size(), 0), 1.6 * size(), 1.9 * size(), 1.6 * size()));
    }

    /** Level open ground all the way to it, and nobody who should not be run over. */
    private boolean isWayFree(LivingEntity at) {
        if (Math.abs(at.getY() - golem.getY()) > 1.2) return false;
        ServerLevel level = (ServerLevel) golem.level();
        Vec3 to = flat(at.position().subtract(golem.position())), ahead = to.normalize(), across = new Vec3(-ahead.z, 0, ahead.x).scale(GolemBlow.CHARGE_WAY * size());
        for (double d = 0.5; d < to.length() - 0.5; d += 0.5) {
            Vec3 middle = golem.position().add(ahead.scale(d));
            if (!isGround(level, middle)) return false;
            for (int side = -1; side <= 1; side++) for (int up = 0; up < golem.getBbHeight(); up++) {
                BlockPos pos = BlockPos.containing(middle.add(across.scale(side)).add(0, up + 0.1, 0));
                if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() || !level.getFluidState(pos).isEmpty()) return false;
            }
        }
        return !isInTheWay(level, golem.position(), ahead, to.length());
    }

    private static boolean isGround(ServerLevel level, Vec3 at) {
        for (int down = 1; down <= 2; down++) {
            BlockPos pos = BlockPos.containing(at.x, at.y + 0.1 - down, at.z);
            if (!level.getFluidState(pos).isEmpty()) return false;
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }

    /** A villager, a player or somebody's pet stands on that line. */
    private boolean isInTheWay(ServerLevel level, Vec3 from, Vec3 ahead, double far) {
        AABB box = new AABB(from, from.add(ahead.scale(far))).inflate(1.5, 1, 1.5);
        return !level.getEntitiesOfClass(LivingEntity.class, box, one -> {
            if (one == golem || one instanceof Enemy && !isTame(one) || !one.isAlive() || one.isSpectator()) return false;
            if (!(one instanceof Player || one instanceof com.alex.test.entity.NpcEntity || one instanceof AbstractVillager
                    || one instanceof OwnableEntity pet && pet.getOwnerUUID() != null)) return false;
            Vec3 to = flat(one.position().subtract(from));
            double along = to.dot(ahead);
            return along > 0 && along < far + 1 && to.subtract(ahead.scale(along)).length() < 1.3;
        }).isEmpty();
    }

    // ---- small things ---------------------------------------------------------------------------------------------

    private static Vec3 flat(Vec3 v) {
        return new Vec3(v.x, 0, v.z);
    }

    private double gap(LivingEntity one) {
        return flat(one.position().subtract(golem.position())).length();
    }

    private Vec3 ahead() {
        return Vec3.directionFromRotation(0, golem.getYRot());
    }

    private float yaw(LivingEntity one) {
        return (float) (Mth.atan2(one.getZ() - golem.getZ(), one.getX() - golem.getX()) * Mth.RAD_TO_DEG) - 90F;
    }

    private void turnTo(@Nullable LivingEntity one, float most) {
        turn(one != null && one.isAlive() && gap(one) > 0.3 ? yaw(one) : golem.getYRot(), most);
    }

    private void turn(float to, float most) {
        float yaw = Mth.approachDegrees(golem.getYRot(), to, most);
        golem.setYRot(yaw);
        golem.setYBodyRot(yaw);
        golem.setYHeadRot(yaw);
    }

    private static BlockState ground(ServerLevel level, Vec3 at) {
        return level.getBlockState(BlockPos.containing(at.x, at.y - 0.3, at.z));
    }

    private void sound(SoundEvent sound, float loud, float high) {
        golem.level().playSound(null, golem.getX(), golem.getY() + 1, golem.getZ(), sound, SoundSource.NEUTRAL, loud, high * (0.95F + golem.getRandom().nextFloat() * 0.1F));
    }
}
