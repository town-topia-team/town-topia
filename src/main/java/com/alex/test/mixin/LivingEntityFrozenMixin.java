package com.alex.test.mixin;

import com.alex.test.village.golem.Frost;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A monster frozen by a snow golem stands still like a dead one: Minecraft asks this before every step of its mind. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityFrozenMixin {

    @Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
    private void towntopia$frozen(CallbackInfoReturnable<Boolean> cir) {
        if (Frost.isFrozen((LivingEntity) (Object) this)) cir.setReturnValue(true);
    }
}
