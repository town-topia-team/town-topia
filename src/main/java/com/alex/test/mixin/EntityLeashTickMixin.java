package com.alex.test.mixin;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.butcher.behavior.ButcherPreviewAnimal;
import com.alex.test.village.villagers.butcher.lead.LedAnimals;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.PathfinderMob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Leashes held by our villagers skip vanilla's leash physics: the follow, the
 * elastic pull and the 12-block snap that drops a lead item. The villager's
 * {@code LeadWalk} keeps the animal close instead.
 *
 * <p>A leash to a villager that is not in {@link LedAnimals} is stale (a
 * world saved mid-walk, a lead left after a crash) and is taken off without
 * an item: the lead never left the villager's pack. Leashes held by players
 * and fence knots are untouched, and so is a leash whose villager is gone
 * (vanilla drops it as before).
 *
 * <p>26.3: 1.21.1 cancelled {@code PathfinderMob.handleLeashAtDistance}, which no
 * longer exists; the whole leash step is {@code Leashable.tickLeash}, called from
 * {@code Entity.baseTick} on the server only, so the call is skipped there.
 */
// Priority 1100 and require = 0: a mid-method hook (mixin/CLAUDE.md); missing it only means vanilla leash physics.
@Mixin(value = Entity.class, priority = 1100)
public abstract class EntityLeashTickMixin {

    @WrapOperation(method = "baseTick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Leashable;tickLeash(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)V"),
            require = 0)
    private void dynamicvillages$villagerLeash(ServerLevel level, Entity entity, Operation<Void> original) {
        if (entity instanceof PathfinderMob mob) {
            Leashable.LeashData data = mob.getLeashData();
            if (data != null && data.delayedLeashInfo == null
                    && data.leashHolder instanceof NpcEntity holder && holder.canInteractWithLevel()) {
                // A preview's animal stands still on its rope: nobody leads it, and its preview takes the rope off.
                if (!LedAnimals.isLed(mob) && !mob.entityTags().contains(ButcherPreviewAnimal.TAG)) mob.removeLeash();
                return;
            }
        }
        original.call(level, entity);
    }
}
