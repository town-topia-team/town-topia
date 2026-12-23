package com.alex.test.mixin;

import com.alex.test.entity.NpcEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A witch's potion never does the village's people good (RaidEvents). 1.21's MobEffectEvent.Applicable named the
 * effect's source; Forge 1.20.1's does not, so the check sits where the source is known. HEAD.
 */
@Mixin(LivingEntity.class)
public abstract class WitchPotionMixin {

    @Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"), cancellable = true)
    private void towntopia$noWitchBlessing(MobEffectInstance effect, Entity source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof NpcEntity && source instanceof Witch && effect.getEffect().isBeneficial()) {
            cir.setReturnValue(false);
        }
    }
}
