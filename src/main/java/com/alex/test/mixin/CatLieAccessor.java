package com.alex.test.mixin;

import net.minecraft.world.entity.animal.feline.Cat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * A cat's lie-down blend, which only its own tick moves. The merchants' pets ({@code client.MerchantPets}) are drawn
 * with Minecraft's cat but never ticked, so they move it here.
 */
@Mixin(Cat.class)
public interface CatLieAccessor {
    @Accessor("lieDownAmount") float towntopia$lie();
    @Accessor("lieDownAmount") void towntopia$setLie(float v);
    @Accessor("lieDownAmountO") void towntopia$setLieO(float v);
    @Accessor("lieDownAmountTail") float towntopia$lieTail();
    @Accessor("lieDownAmountTail") void towntopia$setLieTail(float v);
    @Accessor("lieDownAmountOTail") void towntopia$setLieOTail(float v);
}
