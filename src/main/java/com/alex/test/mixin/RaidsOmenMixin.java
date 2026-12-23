package com.alex.test.mixin;

import com.alex.test.village.raid.RaidEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft 1.20.1 starts its own raid the moment a Bad Omen player stands near a vanilla village's beds or job
 * sites. Inside one of our villages' borders the Bad Omen raid takes the omen instead (RaidEvents.onPlayerTick, 5 s),
 * as in 1.21, where the mod cleared the Raid Omen's position for the same reason. HEAD, so a mod replacing this
 * method cannot crash the game.
 */
@Mixin(Raids.class)
public abstract class RaidsOmenMixin {

    @Inject(method = "createOrExtendRaid", at = @At("HEAD"), cancellable = true)
    private void towntopia$ourVillagesTakeTheOmen(ServerPlayer player, CallbackInfoReturnable<Raid> cir) {
        if (RaidEvents.isInOurVillage(player)) cir.setReturnValue(null);
    }
}
