package com.alex.test.mixin;

import com.alex.test.village.raid.toller.Toller;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/** While his arrival is filmed for a player, their game knows the Toller however far off they are ({@link Toller#isFilmedFor}). */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityFilmMixin {

    @Shadow @Final ServerEntity serverEntity;
    @Shadow @Final Entity entity;
    @Shadow @Final private Set<ServerPlayerConnection> seenBy;

    @Inject(method = "updatePlayer", at = @At("HEAD"), cancellable = true, require = 0)
    private void dv$filmed(ServerPlayer player, CallbackInfo ci) {
        if (!(entity instanceof Toller toller) || !toller.isFilmedFor(player)) return;
        if (seenBy.add(player.connection)) serverEntity.addPairing(player);
        ci.cancel();
    }
}
