package com.alex.test.mixin;

import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.OmenRights;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft's own raid, started (or made bigger) by a player with Bad Omen, falls on the occupied village beds and
 * workstations within 64 blocks; when they are an owned village's, that village takes the raid over. A stranger
 * standing just outside the border could start one that way. Not where the village refuses them ({@link OmenRights}): no
 * raid. 1.20.1 asks this every tick and takes the Bad Omen only once the raid starts, so the player simply keeps it
 * (1.21 had already turned it into a Raid Omen and gives it back). Start-of-method hook, {@code require = 0}: should
 * another mod change this method, only this check is lost.
 */
@Mixin(Raids.class)
public abstract class RaidsOmenRightsMixin {

    @Inject(method = "createOrExtendRaid", at = @At("HEAD"), cancellable = true, require = 0)
    private void towntopia$omenRights(ServerPlayer player, CallbackInfoReturnable<Raid> cir) {
        VillageManager village = OmenRights.refusingNear(player, player.serverLevel(), player.blockPosition());
        if (village == null) return;
        cir.setReturnValue(null);
        OmenRights.tellRefused(player, village);
    }
}
