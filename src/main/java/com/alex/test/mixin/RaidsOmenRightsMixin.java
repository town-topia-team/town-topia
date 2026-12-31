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
 * stranger standing just outside the border could start one that way. In a village of ours it is the Toller who comes. Not where the village refuses them
 * ({@link OmenRights}): no raid, and the Bad Omen comes back. Start-of-method hook, {@code require = 0}: should another
 * mod change this method, only this check is lost.
 */
@Mixin(Raids.class)
public abstract class RaidsOmenRightsMixin {

    @Inject(method = "createOrExtendRaid", at = @At("HEAD"), cancellable = true, require = 0)
    private void towntopia$omenRights(ServerPlayer player, BlockPos pos, CallbackInfoReturnable<Raid> cir) {
        VillageManager village = OmenRights.refusingNear(player, player.serverLevel(), pos);
        if (village == null) {
            // One of Minecraft's that is on already grows as it always did.
            if (player.serverLevel().getRaidAt(pos) != null) return;
            village = OmenRights.near(player.serverLevel(), pos);
            // Too small for him, or raids are off: the village says why, and the Bad Omen comes back.
            if (village == null) village = OmenRights.under(player.serverLevel(), pos);
            if (village == null) return;
            cir.setReturnValue(null);
            MobEffectInstance taken = player.getEffect(MobEffects.RAID_OMEN);
            // None with Minecraft's own command /raid start: that only fails here.
            if (taken != null) OmenRights.calls(player, village, RaidOmenMath.clampLevel(taken.getAmplifier() + 1));
            return;
        }
        cir.setReturnValue(null);
        OmenRights.tellRefused(player, village);
        MobEffectInstance omen = player.getEffect(MobEffects.RAID_OMEN);
        if (omen != null) OmenRights.giveBack(player, RaidOmenMath.clampLevel(omen.getAmplifier() + 1));
    }
}
