package com.alex.test.mixin;

import com.alex.test.village.villagers.farmer.FarmGroundWatch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the farmers of every changed block ({@link FarmGroundWatch}). Minecraft calls {@code onBlockStateChange} after
 * each change to keep its own places of interest; it is the one spot buckets, hooves, blasts, pistons, commands and
 * other mods all pass. World generation passes too, on its own threads; the watch lets those go first thing.
 *
 * <p>At HEAD, which is allowed even where another mod replaces the method, and {@code require = 0}: if the hook
 * misses, farmers find changes on their slow round, as before 12-28. In 26.3 the method is called
 * {@code updatePOIOnBlockStateChange}.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelGroundWatchMixin {

    @Inject(method = "onBlockStateChange(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At("HEAD"), require = 0)
    private void dynamicvillages$groundChanged(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        FarmGroundWatch.changed((ServerLevel) (Object) this, pos, before, after);
    }
}
