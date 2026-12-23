package com.alex.test.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.FenceGateBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * A fence gate's own open and close sounds (public in 1.21, private in 1.20.1), for RouteDoorHandler. Forge's
 * own fields (its patch adds them), so their names are the same in production: not remapped.
 */
@Mixin(FenceGateBlock.class)
public interface FenceGateSoundAccessor {

    @Accessor(value = "openSound", remap = false)
    SoundEvent towntopia$openSound();

    @Accessor(value = "closeSound", remap = false)
    SoundEvent towntopia$closeSound();
}
