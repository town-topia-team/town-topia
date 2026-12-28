package com.alex.test.village.raid.toller;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** The Toller's bell, to be hit on its own: a box half as big again as the bell, moved along with the clip every tick. */
public final class TollerBell extends PartEntity<Toller> {

    private static final EntityDimensions SIZE =
            EntityDimensions.fixed((float) TollerMath.BELL_WIDTH, (float) TollerMath.BELL_HEIGHT);

    TollerBell(Toller toller) {
        super(toller);
        refreshDimensions();
    }

    /** Puts its middle there. */
    void hangAt(Vec3 middle) {
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        setPos(middle.x, middle.y - TollerMath.BELL_HEIGHT / 2, middle.z);
    }

    /** An arrow, or a blow sent past our own message (another mod's attack). */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return !level().isClientSide && getParent().bellHurt(source);
    }

    @Override
    public boolean isPickable() {
        return !getParent().isRemoved();
    }

    @Override
    public ItemStack getPickResult() {
        return ItemStack.EMPTY;
    }

    /** Minecraft asks a part this for "is that him": glowing, teams, an attacker's own parts. */
    @Override
    public boolean is(Entity entity) {
        return this == entity || getParent() == entity;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return SIZE;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
