package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Client: the picture a Cursed or a cured villager is drawn with, made from the one it wears anyway ({@link CursedTint}:
 * green skin, or a pale streak in the hair), so it stays the same person in every skin set, job and dirt stage.
 *
 * <p>Each picture is made once, the first time somebody with that look is drawn, and shared by all who wear it; after
 * that a villager costs one look into a map. They go at a resource reload and on leaving the world. A made picture's
 * name begins with its plain one's, so {@link VillagerTheme#setOf} still finds the skin set. Render thread only.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class CursedLook implements ResourceManagerReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** How a villager looks because of the curse. */
    public enum Look { PLAIN, CURSED, CURED }

    private static final Map<ResourceLocation, ResourceLocation> CURSED = new HashMap<>(), CURED = new HashMap<>();
    /** One picture at most in this many milliseconds: a whole village coming into sight at once must not be felt. */
    private static final long BETWEEN = 8;
    private static long nextAt;

    /**
     * What to draw {@code npc} with, whose own picture is {@code plain}. Children never change. A picture that cannot
     * be made (another layout from a resource pack) or is not made yet is the plain one.
     */
    static ResourceLocation texture(NpcEntity npc, ResourceLocation plain, Look look) {
        if (look == Look.PLAIN || npc.getProfession() == Profession.CHILD) return plain;
        Map<ResourceLocation, ResourceLocation> made = look == Look.CURSED ? CURSED : CURED;
        ResourceLocation found = made.get(plain);
        if (found != null) return found;
        if (!RenderSystem.isOnRenderThread() || Util.getMillis() < nextAt) return plain;
        found = make(plain, look);
        made.put(plain, found);
        nextAt = Util.getMillis() + BETWEEN;
        return found;
    }

    private static ResourceLocation make(ResourceLocation plain, Look look) {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        try {
            // A farmer's dirt stage is made by us too and has no file.
            AbstractTexture drawn = textures.getTexture(plain, null);
            NativeImage image;
            if (drawn instanceof DynamicTexture built) {
                image = built.getPixels() == null ? null : tinted(built.getPixels(), look);
            } else {
                Optional<Resource> file = Minecraft.getInstance().getResourceManager().getResource(plain);
                if (file.isEmpty()) return plain;
                try (InputStream in = file.get().open(); NativeImage read = NativeImage.read(in)) {
                    image = tinted(read, look);
                }
            }
            if (image == null) return plain;
            ResourceLocation id = plain.withSuffix(look == Look.CURSED ? "/cursed" : "/cured");
            textures.register(id, new DynamicTexture(image));
            return id;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Cursed look: could not make {} from {}", look, plain, e);
            return plain;
        }
    }

    /** A new picture, null when this one is not laid out as a villager's. */
    private static NativeImage tinted(NativeImage from, Look look) {
        int w = from.getWidth(), h = from.getHeight();
        if (!CursedTint.fits(w, h)) return null;
        int[] pixels = new int[w * h];
        for (int i = 0; i < pixels.length; i++) pixels[i] = swapped(from.getPixelRGBA(i % w, i / w));
        pixels = look == Look.CURSED ? CursedTint.cursed(pixels, w) : CursedTint.cured(pixels, w);
        NativeImage image = new NativeImage(w, h, false);
        for (int i = 0; i < pixels.length; i++) image.setPixelRGBA(i % w, i / w, swapped(pixels[i]));
        return image;
    }

    /** Minecraft keeps red and blue the other way round; the same step there and back. */
    private static int swapped(int p) {
        return p & 0xFF00FF00 | (p & 0xFF) << 16 | p >> 16 & 0xFF;
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        free();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        free();
    }

    private static void free() {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        for (Map<ResourceLocation, ResourceLocation> made : java.util.List.of(CURSED, CURED)) {
            // One that could not be made stands for itself: that is the villager's own, not ours to free.
            made.forEach((plain, id) -> {
                if (!id.equals(plain)) textures.release(id);
            });
            made.clear();
        }
    }
}
