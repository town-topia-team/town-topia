package com.alex.test.mixin;

import com.alex.test.compat.ItemData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.extensions.IForgeItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.OptionalInt;

/**
 * Makes 1.20.1 honour the per-stack values 1.21 kept as item components ({@link ItemData}): a cook's dish eats
 * as the cook made it and stacks as far as he set, a token glows, and a bound item shows its village name without
 * counting as a player's rename.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackDataMixin implements IForgeItemStack {

    @Inject(method = "getMaxStackSize", at = @At("HEAD"), cancellable = true)
    private void towntopia$maxStackSize(CallbackInfoReturnable<Integer> cir) {
        OptionalInt own = ItemData.maxStackOverride((ItemStack) (Object) this);
        if (own.isPresent()) cir.setReturnValue(own.getAsInt());
    }

    @Inject(method = "hasFoil", at = @At("HEAD"), cancellable = true)
    private void towntopia$glint(CallbackInfoReturnable<Boolean> cir) {
        Boolean glint = ItemData.glint((ItemStack) (Object) this);
        if (glint != null) cir.setReturnValue(glint);
    }

    @Inject(method = "getHoverName", at = @At("HEAD"), cancellable = true)
    private void towntopia$itemName(CallbackInfoReturnable<Component> cir) {
        ItemStack self = (ItemStack) (Object) this;
        if (self.hasCustomHoverName()) return;
        Component name = ItemData.itemName(self);
        if (name != null) cir.setReturnValue(name);
    }

    /** Forge's stack-aware food lookup (a default method on IForgeItemStack), with the stack's own values first. */
    @Override
    @Nullable
    // raw food data: this is the lookup itself, which VillageItemOwnership's checks read through.
    public FoodProperties getFoodProperties(@Nullable LivingEntity entity) {
        ItemStack self = (ItemStack) (Object) this;
        FoodProperties own = ItemData.foodOverride(self);
        // raw food data: the item's own values when the stack has none.
        return own != null ? own : self.getItem().getFoodProperties(self, entity);
    }
}
