package com.alex.test.mixin;

import com.alex.test.village.raid.VillageBell;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every bell that really rings, whoever rings it: a hand, an arrow, a guard, redstone. A click on a bell is not always a ring
 * (its top, a side it does not swing to), and an arrow is no click. All of them end in this one method of Minecraft's.
 */
@Mixin(BellBlock.class)
public abstract class BellBlockRungMixin {

    @Inject(method = "attemptToRing(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z",
            at = @At("RETURN"))
    private void towntopia$rung(@Nullable Entity by, Level level, BlockPos pos, @Nullable Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && level instanceof ServerLevel server) VillageBell.rung(server, pos.immutable(), by);
    }
}
