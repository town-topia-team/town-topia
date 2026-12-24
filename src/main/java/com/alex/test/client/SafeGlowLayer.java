package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;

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
 * <p>26.3 (GeckoLib 5): on 1.21.1 the glow texture itself was ours and gave one see-through pixel when GeckoLib could not
 * make it. GeckoLib 5's glow texture was not at hand to build on, so the skin and its mask are looked at here first
 * ({@link #fits}), and GeckoLib's layer is only let draw a pair it can take.
 */
public class SafeGlowLayer<T extends Entity & GeoAnimatable> extends AutoGlowingGeoLayer<T, Void, LivingEntityRenderState> {

    /** Per skin: whether GeckoLib can take its mask. Looked at once, and again after every resource reload. */
    private static final Map<Identifier, Boolean> FITS = new HashMap<>();
    /** What {@link #FITS} holds answers for: the game makes this anew at every resource reload. */
    private static Object answeredFor;

    public SafeGlowLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    // PORT-CHECK: stands in for 1.21.1's own glow texture (a subclass of GeckoLib 4's AutoGlowingTexture, not seen in
    // GeckoLib 5). To verify against GeckoLib 5.5.7: (1) the builtin layer makes and draws its glow texture only from
    // submitRenderTask, so that leaving the call out keeps a wrong mask away from GeckoLib; (2) a pack with a sharper
    // skin switched on while the game runs: a glow texture GeckoLib already made is loaded again by GeckoLib itself,
    // past this check (1.21.1's texture caught that too).
    @Override
    public void submitRenderTask(RenderPassInfo<LivingEntityRenderState> renderPassInfo, SubmitNodeCollector renderTasks) {
        if (fits(getTextureResource(renderPassInfo.renderState())))
            super.submitRenderTask(renderPassInfo, renderTasks);
    }

    /** Whether {@code skin} has a mask GeckoLib can take: there, as big as the skin, and marking something. */
    private static boolean fits(Identifier skin) {
        Minecraft mc = Minecraft.getInstance();
        Object loaded = mc.getModelManager().getMissingModels();
        if (loaded != answeredFor) {                              // files may have changed: a pack switched on later is covered too
            answeredFor = loaded;
            FITS.clear();
        }
        return FITS.computeIfAbsent(skin, s -> looksRight(mc.getResourceManager(), s));
    }

    private static boolean looksRight(ResourceManager resources, Identifier skin) {
        try {
            String path = skin.getPath();
            int dot = path.lastIndexOf('.');
            // the name GeckoLib looks for: _glowmask before the file ending
            Identifier mask = skin.withPath(path.substring(0, dot) + "_glowmask" + path.substring(dot));
            Optional<Resource> maskFile = resources.getResource(mask);
            if (maskFile.isEmpty()) return false;                 // nothing marked: no glow, and nothing to warn about
            try (NativeImage skinImage = NativeImage.read(resources.getResourceOrThrow(skin).open());
                 NativeImage maskImage = NativeImage.read(maskFile.get().open())) {
                if (skinImage.getWidth() != maskImage.getWidth() || skinImage.getHeight() != maskImage.getHeight())
                    throw new IllegalStateException("the mask is " + maskImage.getWidth() + " x " + maskImage.getHeight()
                            + ", the skin " + skinImage.getWidth() + " x " + skinImage.getHeight());
                for (int pixel : maskImage.getPixels()) if (pixel != 0) return true;
                throw new IllegalStateException("the mask marks no pixel");
            }
        } catch (IOException | RuntimeException e) {             // another size than the skin, an empty mask, a broken file
            DynamicVillages.LOGGER.warn("[SafeGlowLayer] no glow for {}: {}", skin, e.getMessage());
            return false;
        }
    }
}
