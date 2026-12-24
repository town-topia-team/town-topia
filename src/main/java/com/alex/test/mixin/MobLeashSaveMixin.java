package com.alex.test.mixin;

import com.alex.test.village.villagers.butcher.lead.LedAnimals;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An animal a villager is leading is saved without its leash. Saved, the
 * leash would come back pointing at the villager's id, and if the villager
 * loaded more than 5 seconds after the animal, vanilla would drop a lead item
 * for it: a second lead, while the villager still has its own.
 *
 * <p>1.21.11 saves through {@code ValueOutput}, which cannot take a key back out, so
 * the leash is simply not written (1.21.1 removed the tag after the save).
 */
@Mixin(Mob.class)
public abstract class MobLeashSaveMixin {

    @WrapOperation(method = "addAdditionalSaveData(Lnet/minecraft/world/level/storage/ValueOutput;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;writeLeashData(Lnet/minecraft/world/level/storage/ValueOutput;Lnet/minecraft/world/entity/Leashable$LeashData;)V"))
    private void dynamicvillages$dropVillagerLeash(Mob self, ValueOutput output, Leashable.LeashData data,
                                                  Operation<Void> original) {
        if (!self.level().isClientSide() && LedAnimals.isLed(self)) return;
        original.call(self, output, data);
    }
}
