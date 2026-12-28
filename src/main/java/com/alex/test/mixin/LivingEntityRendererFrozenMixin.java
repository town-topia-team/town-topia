package com.alex.test.mixin;

import com.alex.test.village.golem.Frost;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Somebody in the ice does not sway: Minecraft's idle moves go by this clock. Only looks, so it may miss. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererFrozenMixin {

    @Inject(method = "getBob", at = @At("HEAD"), cancellable = true, require = 0)
    private void towntopia$frozen(LivingEntity one, float partialTick, CallbackInfoReturnable<Float> cir) {
        if (Frost.isFrozen(one)) cir.setReturnValue((float) Frost.clock(one));
    }
}
