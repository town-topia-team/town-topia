package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The pale ring that flies from the Toller's bell: straight on, until a wall, a player or {@link TollerBlows#BOLT_FAR} blocks end
 * it. Both sides fly it by themselves. Who is hit is asked by where the ring was on that player's own screen.
 */
public final class TollerBolt extends Entity {

    /** So much wider than the player it takes (blocks to each side). */
    private static final double WIDE = 0.3;
    /** Longest a slow line is waited for after its end (ticks). */
    private static final int WAITS = TollerBlows.judgedAfter(TollClock.MOST_DELAY_MS);

    private final List<Vec3> path = new ArrayList<>();
    /** How slow each one's line was when it flew off. */
    private final Map<UUID, Integer> late = new HashMap<>();
    private Toller from;
    private int endedAt = -1;
    private double flown;

    public TollerBolt(EntityType<? extends TollerBolt> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static void fly(ServerLevel level, Toller from, Vec3 start, Vec3 to) {
        TollerBolt bolt = DynamicVillages.TOLLER_BOLT.get().create(level);
        if (bolt == null) return;
        Vec3 way = to.subtract(start);
        if (way.lengthSqr() < 1.0e-4) way = Vec3.directionFromRotation(0, from.getYRot());
        way = way.normalize();
        bolt.from = from;
        bolt.moveTo(start.x, start.y, start.z, (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90, (float) -(Math.asin(way.y) * Mth.RAD_TO_DEG));
        bolt.setDeltaMovement(way.scale(TollerBlows.BOLT_SPEED));
        level.addFreshEntity(bolt);
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        setDeltaMovement(packet.getXa(), packet.getYa(), packet.getZa());
    }

    /** It has met a wall or flown its way. */
    public boolean isOver() {
        return endedAt >= 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (path.isEmpty()) path.add(position());
        if (!isOver()) flyOn();
        if (level() instanceof ServerLevel level) {
            if (from != null) for (LivingEntity foe : from.foes(level)) if (meets(foe) && hit(level, foe)) return;
            if (isOver() && tickCount - endedAt > WAITS) discard();
        }
    }

    private void flyOn() {
        Vec3 here = position(), next = here.add(getDeltaMovement());
        BlockHitResult wall = level().clip(new ClipContext(here, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS) next = wall.getLocation();
        flown += next.distanceTo(here);
        setPos(next);
        path.add(next);
        if (wall.getType() == HitResult.Type.MISS && flown < TollerBlows.BOLT_FAR) return;
        endedAt = tickCount;
        if (level().isClientSide) {
            for (int i = 0; i < 14; i++) level().addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, next.x, next.y, next.z,
                    random.nextGaussian() * 0.6, random.nextGaussian() * 0.6, random.nextGaussian() * 0.6);
        }
    }

    /** Where it was a slow line ago, against where they are now: what they did on seeing it has only just come here. */
    private boolean meets(LivingEntity player) {
        int at = tickCount - late.computeIfAbsent(player.getUUID(), id -> TollerBlows.judgedAfter(Toller.delayOf(player)));
        if (at < 1 || at >= path.size()) return false;
        AABB box = player.getBoundingBox().inflate(WIDE);
        Vec3 before = path.get(at - 1), now = path.get(at);
        return box.contains(now) || box.contains(before) || box.clip(before, now).isPresent();
    }

    private boolean hit(ServerLevel level, LivingEntity player) {
        Vec3 way = getDeltaMovement().normalize();
        // A shield asks where it came from: not from the far side of the player, where it may be by now.
        setPos(player.getX() - way.x, player.getEyeY(), player.getZ() - way.z);
        level.playSound(null, player.getX(), player.getY() + 1, player.getZ(), ModSounds.TOLLER_RING_HIT.get(), SoundSource.HOSTILE, 1.2F, 1);
        from.hits(player, TollerHarder.hurts(TollerBlows.BOLT_HURTS, 6, from.step()), Toller.RING, this, way, TollerBlows.BOLT_PUSH, TollerBlows.BOLT_LIFT);
        discard();
        return true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96 * 96;
    }
}
