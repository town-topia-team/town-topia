package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallDisplayLife;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.manager.AnimatableManager;

/**
 * A merchant's sign on the outside wall beside a room stall's door ({@code geo/entity/<model>_sign.geo.json}): its
 * nail at the entity's position plus one block up, its face toward the entity's facing (yaw). Hangs from when he puts
 * it up until he has taken it down ({@link StallDisplayLife#signShouldStay}).
 */
public class StallSignEntity extends MerchantPropEntity {

    public StallSignEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    protected boolean shouldStay(boolean ownerPresent, StallRoutine.Phase ownerPhase) {
        return StallDisplayLife.signShouldStay(ownerPresent, ownerPhase);
    }

    /**
     * Whether it draws this frame (client): only from when his hand reaches the wall in his hang move until it does in
     * his take-down move, timed by the clip his client plays (it starts a tick and a blend after the server's phase),
     * not by the server's tick. Shown when he is out of the client's sight.
     */
    public boolean drawnNow() {
        StallMerchant m = ownerHere();
        return m == null || m.signOnWallNow();
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
}
