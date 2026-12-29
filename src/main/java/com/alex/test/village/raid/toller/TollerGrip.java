package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Two dead hands out of the ground (the Grave, {@link GraveRules}). They hold the feet of the one they came up under; one blow breaks them.
 * Low, so that whoever is held still reaches everything else with the crosshair. Drawn by client/TollerDeadHands.
 */
public final class TollerGrip extends Entity {

    /** What the client shows. */
    public static final byte COMES = 0, BROKEN = 1, SINKS = 2;
    public static final ResourceLocation HELD = ResourceLocation.fromNamespaceAndPath("towntopia", "dead_hands");

    private static final EntityDataAccessor<Long> DATA_BEGAN = SynchedEntityData.defineId(TollerGrip.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(TollerGrip.class, EntityDataSerializers.BYTE);
    /** So long it stays in the world after its end, for every client to hear of it (ticks). */
    private static final int LINGERS = 20;

    @Nullable private Toller from;
    /** Under whom it came up, and whether it has them. */
    @Nullable private LivingEntity whom;
    private boolean holds;
    private int late, until, endedAt = -1;

    public TollerGrip(EntityType<? extends TollerGrip> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Under {@code whom}, on the ground there; null: nothing to come out of. */
    @Nullable
    static TollerGrip under(ServerLevel level, Toller from, LivingEntity whom) {
        double ground = new TollerGround(level).floor(whom.getX(), whom.getZ(), whom.getY(), 3);
        TollerGrip grip = Double.isNaN(ground) ? null : DynamicVillages.TOLLER_GRIP.get().create(level);
        if (grip == null) return null;
        grip.from = from;
        grip.whom = whom;
        grip.late = TollerBlows.judgedAfter(Toller.delayOf(whom));
        grip.moveTo(whom.getX(), ground, whom.getZ(), whom.getYRot(), 0);
        grip.entityData.set(DATA_BEGAN, level.getGameTime());
        level.addFreshEntity(grip);
        return grip;
    }

    /** The world's time at which the ground began to shake. */
    public long began() {
        return entityData.get(DATA_BEGAN);
    }

    public byte state() {
        return entityData.get(DATA_STATE);
    }

    /** Somebody is held by one right now. */
    public static boolean isHeld(LivingEntity one) {
        AttributeInstance speed = one.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(HELD);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            com.alex.test.client.TollerDeadHands.follow(this);
            return;
        }
        if (endedAt >= 0) {
            if (tickCount - endedAt > LINGERS) discard();
            return;
        }
        int age = (int) (level().getGameTime() - began());
        if (from == null || from.isRemoved() || from.clip().kin() == TollerClip.BEATEN || whom == null || whom.isRemoved() || !whom.isAlive()
                || whom.level() != level() || age > GraveRules.CLOSES + late + GraveRules.HOLDS + 20) {
            end(SINKS);
        } else if (!holds) {
            if (GraveRules.isMoment(age, late) && !closes(whom)) end(SINKS);
        } else if (tickCount >= until || !Toller.canBeMeant(whom) || whom instanceof NpcEntity npc && npc.knockedDown() != null
                || whom.position().subtract(position()).horizontalDistance() > GraveRules.TORN || Math.abs(whom.getY() - getY()) > GraveRules.TORN) {
            end(SINKS);
        }
    }

    private boolean closes(LivingEntity one) {
        Vec3 off = one.position().subtract(position());
        if (from == null || !Toller.canBeMeant(one) || isHeld(one) || !GraveRules.catches(off.horizontalDistance(), off.y)) return false;
        if (one instanceof NpcEntity npc && from.guards().isHolding(npc)) return false;
        from.hits(one, GraveRules.HURTS, Toller.GRAVE, this, Vec3.ZERO, 0, 0);
        if (!one.isAlive() || one instanceof NpcEntity npc && npc.knockedDown() != null) return false;
        one.stopRiding();
        holds = true;
        until = tickCount + GraveRules.HOLDS;
        ties(one, Attributes.MOVEMENT_SPEED);
        ties(one, Attributes.JUMP_STRENGTH);
        return true;
    }

    /** Never saved: whoever leaves the game in it comes back free. */
    private static void ties(LivingEntity one, net.minecraft.core.Holder<Attribute> what) {
        AttributeInstance it = one.getAttribute(what);
        if (it != null) it.addOrUpdateTransientModifier(new AttributeModifier(HELD, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private void letsGo() {
        if (!holds || whom == null) return;
        holds = false;
        for (var what : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
            AttributeInstance it = whom.getAttribute(what);
            if (it != null) it.removeModifier(HELD);
        }
    }

    void end(byte how) {
        if (endedAt >= 0) return;
        endedAt = tickCount;
        letsGo();
        entityData.set(DATA_STATE, how);
    }

    /** One blow or arrow of anybody but him, once they are out of the ground. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || endedAt >= 0 || source.getEntity() == null || source.getEntity() instanceof Toller || level().getGameTime() - began() < GraveRules.SHAKES) return false;
        end(BROKEN);
        return true;
    }

    /** Also when its land goes to sleep: nobody may stay tied. */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (level().isClientSide) com.alex.test.client.TollerDeadHands.sinks(getId());
        else letsGo();
    }

    @Override
    public boolean isPickable() {
        return state() == COMES && level().getGameTime() - began() >= GraveRules.SHAKES;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_BEGAN, 0L);
        builder.define(DATA_STATE, COMES);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
