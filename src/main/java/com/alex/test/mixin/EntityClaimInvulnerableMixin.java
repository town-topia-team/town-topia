package com.alex.test.mixin;

import com.alex.test.village.claims.ClaimLock;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NeoForge 1.21's EntityInvulnerabilityCheckEvent, which Forge 1.20.1 lacks: it fired at the end of
 * {@code Entity.isInvulnerableTo}, which every entity's hurt asks (item frames, paintings, armour stands,
 * carts, mobs). RETURN, so a mod replacing the method cannot crash the game.
 */
@Mixin(Entity.class)
public abstract class EntityClaimInvulnerableMixin {

    @Inject(method = "isInvulnerableTo", at = @At("RETURN"), cancellable = true)
    private void towntopia$claimedLand(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        Entity self = (Entity) (Object) this;
        if (ClaimLock.invulnerableTo(self, source) || com.alex.test.village.tokens.TokenFrameGuard.invulnerableTo(self, source)) {
            cir.setReturnValue(true);
        }
    }
}
