package com.alex.test.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Minecraft's own iron and snow golems get the village's way of walking ({@code village/golem/walk/GolemNavigation}). */
@Mixin(Mob.class)
public interface MobNavigationAccessor {
    @Accessor("navigation")
    void towntopia$setNavigation(PathNavigation navigation);
}
