package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallDisplayLife;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import com.alex.test.animation.FastController;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.object.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * A merchant's goods once laid out (docs/features/visitors/2026-12-07-merchant-stall-layouts.plan.md): his own model,
 * only its stall pieces drawn ({@link MerchantShow#onDisplay}), at his stand and facing, held in the last frame of his
 * layout's unpack ({@code held_<layout>}): the hand-off from him to it cannot snap. Stays while his goods are out
 * ({@link StallDisplayLife#shouldStay}).
 */
public class StallDisplayEntity extends MerchantPropEntity {

    private static final EntityDataAccessor<String> DATA_LAYOUT =
            SynchedEntityData.defineId(StallDisplayEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_VARIANT =
            SynchedEntityData.defineId(StallDisplayEntity.class, EntityDataSerializers.STRING);

    public StallDisplayEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LAYOUT, "full");
        builder.define(DATA_VARIANT, "");
    }

    public void setLayout(StallLayout layout, String variant) {
        entityData.set(DATA_LAYOUT, layout.name());
        entityData.set(DATA_VARIANT, variant == null ? "" : variant);
    }

    /** His layout (the fallback when the name is not one of his). */
    public StallLayout layout() {
        String name = entityData.get(DATA_LAYOUT);
        for (StallLayout l : StallLayouts.of(kind())) if (l.name().equals(name)) return l;
        return StallLayouts.FALLBACK;
    }

    public String variant() {
        String v = entityData.get(DATA_VARIANT);
        return v.isEmpty() ? null : v;
    }

    public String heldClip() { return StallLayouts.heldClip(layout(), variant()); }

    @Override
    protected boolean shouldStay(boolean ownerPresent, StallRoutine.Phase ownerPhase) {
        return StallDisplayLife.shouldStay(ownerPresent, ownerPhase);
    }

    /**
     * Whether it draws this frame (client): only while its merchant, as the client sees him, has his goods out. The
     * server adds and removes it at once but sends his phase a tick later, so going by his phase here makes the hand-off
     * land in the same frame both ways: no tick where both draw the goods (they flickered) or neither does. His goods
     * also show while he is out of the client's sight.
     */
    public boolean drawnNow() {
        StallMerchant m = ownerHere();
        return m == null || m.goodsOut();
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new FastController<>(this, "held", 0, state -> {
            state.controller().setAnimation(RawAnimation.begin().thenLoop(heldClip()));
            return PlayState.CONTINUE;
        }));
    }
}
