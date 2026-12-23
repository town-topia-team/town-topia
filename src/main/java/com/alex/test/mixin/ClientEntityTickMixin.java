package com.alex.test.mixin;

import com.alex.test.compat.EntityTicks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times each entity tick for {@code ClientCostLog} (NeoForge's EntityTickEvent on 1.21). Measuring only: require = 0. */
@Mixin(ClientLevel.class)
public abstract class ClientEntityTickMixin {

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), require = 0)
    private void towntopia$tickStart(Entity entity, CallbackInfo ci) {
        EntityTicks.Listener listener = EntityTicks.client;
        if (listener != null) listener.start(entity);
    }

    @Inject(method = "tickNonPassenger", at = @At("RETURN"), require = 0)
    private void towntopia$tickEnd(Entity entity, CallbackInfo ci) {
        EntityTicks.Listener listener = EntityTicks.client;
        if (listener != null) listener.end(entity);
    }
}
