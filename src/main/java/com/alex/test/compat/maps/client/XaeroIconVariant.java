package com.alex.test.compat.maps.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.Locale;

/**
 * Xaero's Minimap calls this (named as "variantMethod" in assets/xaerominimap/entity/icon/definition/towntopia/npc.json)
 * to tell villagers apart by job, so the icon does not depend on which skin set the villager wears. Diorama reads the
 * same file but matches skins instead.
 */
public final class XaeroIconVariant {

    private XaeroIconVariant() {}

    public static Object of(ResourceLocation texture, EntityRenderer<?> renderer, Entity entity) {
        if (entity instanceof NpcEntity npc && npc.getProfession() != null) return npc.getProfession().name().toLowerCase(Locale.ROOT);
        return texture;
    }
}
