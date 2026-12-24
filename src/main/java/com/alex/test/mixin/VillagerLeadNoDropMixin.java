package com.alex.test.mixin;

import com.alex.test.entity.NpcEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * A leash held by one of our villagers never drops a lead item when it comes
 * off. The villager's lead is its own and stays in its pack, so any item
 * dropped was an extra one. {@code LedAnimals.release} and the leash mixins
 * already take the leash off without an item; this covers the ways vanilla
 * and other mods end a leash themselves (the animal dies on the lead, the
 * villager dies or is removed, a pet teleports back to its owner).
 *
 * <p>1.21.11: {@code Mob.dropLeash(boolean, boolean)} is gone. Every leash that comes
 * off, with an item ({@code dropLeash()}) or without ({@code removeLeash()}), ends in
 * the private static {@code Leashable.dropLeash(entity, sendPacket, dropLead)}, so the
 * "drop the item" flag is switched off there. That method sits in an interface, hence
 * the interface mixin and the static handler. Mobs only, as in 1.21.1.
 */
// The mod's first hook into an interface (Mixin allows it from Java 9 on, handler private static). It applies:
// seen in the 26.3 test server's log on 12-24.
// A led animal dying leaves no lead item; one a player leads still does (tried 12-24).
@Mixin(Leashable.class)
public interface VillagerLeadNoDropMixin {

    @ModifyVariable(method = "dropLeash(Lnet/minecraft/world/entity/Entity;ZZ)V", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private static boolean dynamicvillages$keepVillagerLead(boolean dropLead, Entity entity) {
        if (dropLead && entity instanceof Mob mob && mob.getLeashHolder() instanceof NpcEntity) return false;
        return dropLead;
    }
}
