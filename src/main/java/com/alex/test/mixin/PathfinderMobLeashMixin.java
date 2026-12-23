package com.alex.test.mixin;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.butcher.behavior.ButcherPreviewAnimal;
import com.alex.test.village.villagers.butcher.lead.LedAnimals;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Leashes held by our villagers skip vanilla's leash physics: the straight
 * line follow, the elastic pull and the 10-block snap that drops a lead item.
 * The villager's {@code LeadWalk} keeps the animal close instead.
 *
 * <p>A leash to a villager that is not in {@link LedAnimals} is stale (a
 * world saved mid-walk, a lead left after a crash) and is taken off without
 * an item: the lead never left the villager's pack. Leashes held by players
 * and fence knots are untouched.
 */
@Mixin(PathfinderMob.class)
public abstract class PathfinderMobLeashMixin {

    /**
     * 1.20.1 has the distance rules inline in {@code tickLeash}, after Mob's own (dead holder: lead dropped);
     * 1.21 split them into {@code handleLeashAtDistance}. So the hook skips the rest right after Mob's part.
     */
    @Inject(method = "tickLeash", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;tickLeash()V",
            shift = At.Shift.AFTER), cancellable = true)
    private void dynamicvillages$villagerLeash(CallbackInfo ci) {
        PathfinderMob self = (PathfinderMob) (Object) this;
        Entity holder = self.getLeashHolder();
        if (!(holder instanceof NpcEntity)) return;
        if (self.level().isClientSide) return;
        // A preview's animal stands still on its rope: nobody leads it, and its preview takes the rope off.
        if (!LedAnimals.isLed(self) && !self.getTags().contains(ButcherPreviewAnimal.TAG)) self.dropLeash(true, false);
        ci.cancel();
    }
}
