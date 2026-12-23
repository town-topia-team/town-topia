package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.mojang.blaze3d.pipeline.RenderCall;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.texture.AutoGlowingTexture;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

import java.io.IOException;

/**
 * GeckoLib's glow layer ({@code <skin>_glowmask.png} marks what stays bright at night), safe with resource packs. GeckoLib
 * stops the game when the skin and its mask are not the same size, which a pack with a sharper skin and no mask of its own
 * brings about; here the glow is left out instead. Every glowing mob uses this, not {@link AutoGlowingGeoLayer} itself.
 */
public class SafeGlowLayer<T extends Entity & GeoAnimatable> extends AutoGlowingGeoLayer<T> {

    public SafeGlowLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Nullable
    @Override
    protected RenderType getRenderType(T mob) {
        Glow.prepare(getTextureResource(mob));
        return super.getRenderType(mob);
    }

    /** The glow texture itself: GeckoLib keeps the first one registered under the mask's name, so ours goes in before it asks. */
    static final class Glow extends AutoGlowingTexture {

        private Glow(ResourceLocation skin, ResourceLocation mask) {
            super(skin, mask);
        }

        static void prepare(ResourceLocation skin) {
            ResourceLocation mask = appendToPath(skin, "_glowmask");
            generateTexture(mask, textures -> textures.register(mask, new Glow(skin, mask)));
        }

        /** Runs at the first drawing and again at every resource reload, so a pack switched on later is covered too. */
        @Override
        protected RenderCall loadTexture(ResourceManager resources, Minecraft mc) {
            RenderCall glow = null;
            try {
                glow = super.loadTexture(resources, mc);
            } catch (IOException | RuntimeException e) {         // another size than the skin, an empty mask, a broken file
                DynamicVillages.LOGGER.warn("[SafeGlowLayer] no glow for {}: {}", textureBase, e.getMessage());
            }
            // one see-through pixel: Minecraft's glow shader draws nothing of it
            return glow != null ? glow : () -> uploadSimple(getId(), new NativeImage(1, 1, true), false, false);
        }
    }
}
