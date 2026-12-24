package com.alex.test.mixin;

import net.minecraft.world.entity.animal.fox.Fox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A fox's sleeping flag (package-private in Minecraft), for the Large Merchant's pet fox ({@code client.MerchantPets}). */
@Mixin(Fox.class)
public interface FoxSleepInvoker {
    @Invoker("setSleeping") void towntopia$setSleeping(boolean sleeping);
}
