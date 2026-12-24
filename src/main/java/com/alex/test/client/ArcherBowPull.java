package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.client.renderer.item.properties.numeric.UseDuration;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterConditionalItemModelPropertyEvent;
import net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent;
import org.jspecify.annotations.Nullable;

/**
 * Bends the bow an archer draws. Vanilla picks the bow's pulling models from its holder's use of the item
 * ({@code minecraft:using_item}, then {@code minecraft:use_duration} scaled by 0.05 = 1.21.1's {@code pull}), and an
 * archer never uses its bow: it plays the shot clip and the server fires the arrow. So both properties are wrapped:
 * for a villager mid-shot they come from {@link NpcEntity#bowDraw()}, which follows the drawing hand in the clip; for
 * anyone else (players, skeletons, the inventory screen) vanilla answers as before.
 *
 * <p>26.3 (1.21.4+) item models read named property types from the item model JSON instead of per-item functions,
 * so the wrappers are registered as {@code towntopia:archer_pulling} and {@code towntopia:archer_pull}, and the bow's
 * item model ({@code assets/minecraft/items/bow.json}) must name them in place of vanilla's two.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class ArcherBowPull {
    public static final Identifier PULLING = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "archer_pulling");
    public static final Identifier PULL = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "archer_pull");

    private ArcherBowPull() {}

    @SubscribeEvent
    static void registerPulling(RegisterConditionalItemModelPropertyEvent event) {
        event.register(PULLING, Pulling.MAP_CODEC);
    }

    @SubscribeEvent
    static void registerPull(RegisterRangeSelectItemModelPropertyEvent event) {
        event.register(PULL, Pull.MAP_CODEC);
    }

    /** {@code minecraft:using_item}, or true for an archer drawing this bow. */
    public record Pulling() implements ConditionalItemModelProperty {
        public static final MapCodec<Pulling> MAP_CODEC = MapCodec.unit(new Pulling());

        @Override
        public boolean get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner, int seed,
                           ItemDisplayContext displayContext) {
            if (drawnBy(owner, stack) >= 0f) return true;
            return owner != null && owner.isUsingItem() && owner.getUseItem() == stack;
        }

        @Override
        public MapCodec<Pulling> type() {
            return MAP_CODEC;
        }
    }

    /** {@code minecraft:use_duration} (ticks), or an archer's draw in the same ticks (draw 1 = 20 ticks = full pull). */
    public record Pull() implements RangeSelectItemModelProperty {
        public static final MapCodec<Pull> MAP_CODEC = MapCodec.unit(new Pull());
        private static final UseDuration VANILLA = new UseDuration(false);

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            float drawn = drawnBy(owner == null ? null : owner.asLivingEntity(), stack);
            if (drawn >= 0f) return drawn * 20f;
            return VANILLA.get(stack, level, owner, seed);
        }

        @Override
        public MapCodec<Pull> type() {
            return MAP_CODEC;
        }
    }

    /** How far {@code entity} has drawn {@code stack}, or -1 if it is not drawing it. */
    private static float drawnBy(@Nullable LivingEntity entity, ItemStack stack) {
        if (!(entity instanceof NpcEntity npc) || stack != npc.getMainHandItem()) return -1f;
        return npc.bowDraw();
    }
}
