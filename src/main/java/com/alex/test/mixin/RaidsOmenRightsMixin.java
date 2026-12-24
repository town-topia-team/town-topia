package com.alex.test.mixin;

import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.OmenRights;
import com.alex.test.village.raid.RaidOmenMath;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft's own raid, started (or made bigger) by a player's Raid Omen running out, falls on the occupied village
 * beds and workstations within 64 blocks; when they are an owned village's, that village takes the raid over. A
 * stranger standing just outside the border could start one that way. Not where the village refuses them
 * ({@link OmenRights}): no raid, and the Bad Omen comes back. Start-of-method hook, {@code require = 0}: should another
 * mod change this method, only this check is lost.
 */
@Mixin(Raids.class)
public abstract class RaidsOmenRightsMixin {

    @Inject(method = "createOrExtendRaid", at = @At("HEAD"), cancellable = true, require = 0)
    private void towntopia$omenRights(ServerPlayer player, BlockPos pos, CallbackInfoReturnable<Raid> cir) {
        VillageManager village = OmenRights.refusingNear(player, player.level(), pos);
        if (village == null) return;
        cir.setReturnValue(null);
        OmenRights.tellRefused(player, village);
        MobEffectInstance omen = player.getEffect(MobEffects.RAID_OMEN);
        OmenRights.giveBack(player, RaidOmenMath.clampLevel(omen != null ? omen.getAmplifier() + 1 : 1));
    }
}
