package com.alex.test.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's jump, called by the village walkers (public in 1.21, protected in 1.20.1). */
@Mixin(LivingEntity.class)
public interface LivingEntityJumpInvoker {

    @Invoker("jumpFromGround")
    void towntopia$jumpFromGround();
}
