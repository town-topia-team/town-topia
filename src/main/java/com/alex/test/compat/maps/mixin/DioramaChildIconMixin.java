package com.alex.test.compat.maps.mixin;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Diorama: a child's map icon. Diorama picks a radar icon by the villager's skin, and children and jobless villagers
 * wear the same one, so for a child the skin it looks up becomes our own key, "towntopia:map_icon/child", which
 * npc.json maps to an apple. Nothing is drawn with it. Does nothing when Diorama works differently.
 */
@Pseudo
@Mixin(targets = "dev.diorama.render.XaeroRadarIcons", remap = false)
abstract class DioramaChildIconMixin {

    private static final ResourceLocation CHILD = new ResourceLocation("towntopia", "map_icon/child");

    @ModifyVariable(method = "of", at = @At("STORE"), ordinal = 0, remap = false, require = 0)
    private static ResourceLocation towntopia$childIcon(ResourceLocation texture, Entity entity) {
        try {
            if (texture != null && entity instanceof NpcEntity npc && npc.getProfession() == Profession.CHILD) return CHILD;
        } catch (RuntimeException | LinkageError ignored) {
            // the skin as it was
        }
        return texture;
    }
}
