package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ARGB;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.RenderUtil;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * GeckoLib's glow layer ({@code <skin>_glowmask.png} marks what stays bright at night), safe with resource packs. GeckoLib
 * stops the game when the skin and its mask are not the same size, which a pack with a sharper skin and no mask of its own
 * brings about; here the glow is left out instead. Every glowing mob uses this, not {@link AutoGlowingGeoLayer} itself.
 *
 * <p>1.21.11: GeckoLib 5 draws the mask file as it is, where GeckoLib 4 used it as a stencil: the skin's own pixels, as
 * see-through as the mask's. So the glow picture is made here ({@link #cut}), one per skin, and handed to GeckoLib's
 * layer as the texture to draw.
 */
public class SafeGlowLayer<T extends Entity & GeoAnimatable> extends AutoGlowingGeoLayer<T, Void, LivingEntityRenderState> {

    /** Per skin: the name its glow picture is registered under; empty when it has none. Made once, and again after every resource reload. */
    private static final Map<Identifier, Optional<Identifier>> GLOWS = new HashMap<>();
    /** What {@link #GLOWS} holds pictures for: the game makes this anew at every resource reload. */
    private static Object madeFor;

    public SafeGlowLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    /** The skin whose mask ({@code _glowmask} before the file ending) says what glows. */
    protected Identifier skin(LivingEntityRenderState renderState) {
        return this.renderer.getTextureLocation(renderState);
    }

    /** The glow picture. Only asked when there is one: {@link #submitRenderTask} leaves the layer out otherwise. */
    @Override
    protected final Identifier getTextureResource(LivingEntityRenderState renderState) {
        return glow(skin(renderState)).orElseThrow();
    }

    @Override
    public void submitRenderTask(RenderPassInfo<LivingEntityRenderState> renderPassInfo, SubmitNodeCollector renderTasks) {
        if (glow(skin(renderPassInfo.renderState())).isPresent()) super.submitRenderTask(renderPassInfo, renderTasks);
    }

    private static Optional<Identifier> glow(Identifier skin) {
        Minecraft mc = Minecraft.getInstance();
        Object loaded = mc.getModelManager().getMissingBlockStateModel();
        if (loaded != madeFor) {                                  // files may have changed: a pack switched on later is covered too
            madeFor = loaded;
            GLOWS.clear();
        }
        return GLOWS.computeIfAbsent(skin, s -> make(mc, s));
    }

    private static Optional<Identifier> make(Minecraft mc, Identifier skin) {
        ResourceManager resources = mc.getResourceManager();
        try {
            Optional<Resource> mask = resources.getResource(RenderUtil.getEmissiveResource(skin));
            if (mask.isEmpty()) return Optional.empty();          // nothing marked: no glow, and nothing to warn about
            try (NativeImage skinImage = NativeImage.read(resources.getResourceOrThrow(skin).open());
                 NativeImage maskImage = NativeImage.read(mask.get().open())) {
                Identifier id = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "glow/" + skin.getNamespace() + "/" + skin.getPath());
                mc.getTextureManager().register(id, new DynamicTexture(id::toString, cut(skinImage, maskImage)));
                return Optional.of(id);
            }
        } catch (IOException | RuntimeException e) {              // another size than the skin, an empty mask, a broken file
            DynamicVillages.LOGGER.warn("[SafeGlowLayer] no glow for {}: {}", skin, e.getMessage());
            return Optional.empty();
        }
    }

    /** The skin's pixels where the mask marks them, as see-through as the mask is there; the rest empty. */
    private static NativeImage cut(NativeImage skin, NativeImage mask) {
        if (skin.getWidth() != mask.getWidth() || skin.getHeight() != mask.getHeight())
            throw new IllegalStateException("the mask is " + mask.getWidth() + " x " + mask.getHeight()
                    + ", the skin " + skin.getWidth() + " x " + skin.getHeight());
        NativeImage glow = new NativeImage(skin.getWidth(), skin.getHeight(), true);
        boolean any = false;
        for (int y = 0; y < skin.getHeight(); y++) {
            for (int x = 0; x < skin.getWidth(); x++) {
                int alpha = ARGB.alpha(mask.getPixel(x, y));
                if (alpha == 0) continue;
                glow.setPixel(x, y, ARGB.color(alpha, skin.getPixel(x, y)));
                any = true;
            }
        }
        if (!any) {
            glow.close();
            throw new IllegalStateException("the mask marks no pixel");
        }
        return glow;
    }
}
