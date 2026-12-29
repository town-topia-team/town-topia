package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * His staff, left standing in the ground where the bell tore off it: only to be looked at, nothing touches it. It stands there from the
 * start of that move, unseen until his hand lets go of it on this player's own screen. He keeps it ({@link Toller#saveForRaid}) and it goes with him.
 */
public final class TollerStaff extends Entity {

    /** His number, and whether he tore the bell off himself (then its crook splits later). */
    private static final EntityDataAccessor<Integer> DATA_HIS = SynchedEntityData.defineId(TollerStaff.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_OWN = SynchedEntityData.defineId(TollerStaff.class, EntityDataSerializers.BOOLEAN);

    private Toller his;

    public TollerStaff(EntityType<? extends TollerStaff> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static TollerStaff plant(ServerLevel level, Toller his, Vec3 at, float yaw, boolean own) {
        TollerStaff staff = DynamicVillages.TOLLER_STAFF.get().create(level);
        if (staff == null) return null;
        staff.his = his;
        staff.entityData.set(DATA_HIS, his.getId());
        staff.entityData.set(DATA_OWN, own);
        staff.moveTo(at.x, at.y, at.z, yaw, 0);
        return level.addFreshEntity(staff) ? staff : null;
    }

    /** Whether it stands there by itself on this screen yet. Clients only. */
    public boolean isLeft(float partialTick) {
        return !(level().getEntity(entityData.get(DATA_HIS)) instanceof Toller toller) || !toller.show().clip().isTear()
                || toller.show().clipTime(toller.tickCount + partialTick) >= TollerClip.STAFF_LEFT;
    }

    /** Whether the end of its crook has split off, with the bell. Clients only. */
    public boolean isSplit(float partialTick) {
        return !entityData.get(DATA_OWN) || !(level().getEntity(entityData.get(DATA_HIS)) instanceof Toller toller) || toller.show().clip() != TollerClip.TEAR_OWN
                || toller.show().clipTime(toller.tickCount + partialTick) >= TollerClip.TEAR_OWN.splits();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (his == null || his.isRemoved())) discard();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_HIS, 0);
        builder.define(DATA_OWN, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    /** As with him: what is not saved is only hidden when its land goes, so it goes with it and he puts up another one. */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!isRemoved() && level() instanceof ServerLevel level) level.getServer().tell(new TickTask(level.getServer().getTickCount(), this::discard));
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96 * 96;
    }
}
