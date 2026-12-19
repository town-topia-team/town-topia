package com.alex.test.mixin;

import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What a trapdoor is made of: whether a hand opens it, and its sounds. */
@Mixin(TrapDoorBlock.class)
public interface TrapDoorBlockAccessor {
    @Invoker("getType")
    BlockSetType towntopia$type();
}
