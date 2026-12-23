package com.alex.test.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 1.21 names attribute modifiers by ResourceLocation; 1.20.1 by UUID (plus a display name). The UUID is made from
 * the name, the same every run, so a saved modifier is found again and never stacked twice.
 */
public final class Modifiers {

    private Modifiers() {}

    public static UUID uuid(ResourceLocation id) {
        return UUID.nameUUIDFromBytes(("towntopia attribute modifier " + id).getBytes(StandardCharsets.UTF_8));
    }

    public static AttributeModifier create(ResourceLocation id, double amount, AttributeModifier.Operation operation) {
        return new AttributeModifier(uuid(id), id.toString(), amount, operation);
    }

    public static boolean has(AttributeInstance instance, ResourceLocation id) {
        return instance.getModifier(uuid(id)) != null;
    }

    @Nullable
    public static AttributeModifier get(AttributeInstance instance, ResourceLocation id) {
        return instance.getModifier(uuid(id));
    }

    public static void remove(AttributeInstance instance, ResourceLocation id) {
        instance.removeModifier(uuid(id));
    }
}
