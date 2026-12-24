package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallDisplayLife;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Something a merchant sets up and leaves standing (his laid-out goods, his sign): no body to bump or push, no
 * gravity, never saved, gone as soon as its life rule says (its merchant gone, or past the phases it belongs to).
 */
public abstract class MerchantPropEntity extends Entity implements GeoEntity {

    private static final EntityDataAccessor<Integer> DATA_KIND =
            SynchedEntityData.defineId(MerchantPropEntity.class, EntityDataSerializers.INT);
    /** Its merchant's network id (-1: none), so the client can match it to his phase as the client sees it. */
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
            SynchedEntityData.defineId(MerchantPropEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);
    private UUID owner;

    protected MerchantPropEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_KIND, 0);
        builder.define(DATA_OWNER_ID, -1);
    }

    public MerchantKind kind() { return MerchantKind.values()[entityData.get(DATA_KIND)]; }

    public void setOwner(Entity owner, MerchantKind kind) {
        this.owner = owner.getUUID();
        entityData.set(DATA_OWNER_ID, owner.getId());
        entityData.set(DATA_KIND, kind.ordinal());
    }

    /** Its merchant as this side sees him (on the client: with the phase the client has), or null. */
    public StallMerchant ownerHere() {
        int id = entityData.get(DATA_OWNER_ID);
        return id >= 0 && level().getEntity(id) instanceof StallMerchant m ? m : null;
    }

    /** Whether it belongs out this tick, its merchant there or not ({@code null} phase: gone). */
    protected abstract boolean shouldStay(boolean ownerPresent, StallRoutine.Phase ownerPhase);

    private int pastTimeFor;

    /**
     * Gone at once with its merchant; otherwise it lingers {@link StallDisplayLife#LINGER_TICKS} past its time, unseen
     * (its renderer goes by his client-side phase), so his phase reaches the client before the removal does.
     */
    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) return;
        Entity o = owner == null ? null : server.getEntity(owner);
        boolean present = o instanceof StallMerchant && o.isAlive();
        StallRoutine.Phase phase = present ? ((StallMerchant) o).phase() : StallRoutine.Phase.NONE;
        pastTimeFor = shouldStay(present, phase) ? 0 : pastTimeFor + 1;
        if (!present || pastTimeFor > StallDisplayLife.LINGER_TICKS) discard();
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean isPushable() { return false; }

    /** Nothing hurts it: what 1.21.1's plain entity answered, and 1.21.11 leaves to each entity. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (!isInvulnerableToBase(source)) markHurt();
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {}

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return animatableCache; }
}
