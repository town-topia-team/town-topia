package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * The pictures and the body of {@link HisDead}: Minecraft's own villager and its clothes, made pale ({@link HisDeadTint}), so a resource
 * pack's villagers are his too. Each picture is made once, when the first of that look is about to come, and goes at a reload and on
 * leaving the world. Render thread only.
 */
@EventBusSubscriber(value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class HisDeadLook {

    private static final ResourceLocation PLAIN = ResourceLocation.withDefaultNamespace("textures/entity/villager/villager.png");
    private static final ResourceLocation[] MADE = new ResourceLocation[HisDeadBody.PEOPLE.length];
    @Nullable private static HisDeadBody body;

    private HisDeadLook() {}

    @SubscribeEvent
    public static void onReloaders(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> free());
    }

    static HisDeadBody body() {
        if (body == null) body = new HisDeadBody(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.VILLAGER));
        return body;
    }

    /** Null: not made yet. */
    @Nullable
    static ResourceLocation picture(int who) {
        return MADE[who];
    }

    static void make(int who) {
        HisDeadBody.Person one = HisDeadBody.PEOPLE[who];
        int[][] layers = new int[3][];
        int[] widths = new int[3];
        try {
            read(PLAIN, 0, layers, widths);
            read(PLAIN.withPath("textures/entity/villager/type/" + one.clothes() + ".png"), 1, layers, widths);
            if (!one.job().isEmpty()) read(PLAIN.withPath("textures/entity/villager/profession/" + one.job() + ".png"), 2, layers, widths);
            if (layers[0] == null) throw new IOException("no villager to make it from");
            int width = Math.max(widths[0], Math.max(widths[1], widths[2]));
            int[] pixels = HisDeadTint.made(layers, widths, width, one.hat());
            NativeImage image = new NativeImage(width, width, false);
            for (int i = 0; i < pixels.length; i++) image.setPixelRGBA(i % width, i / width, swapped(pixels[i]));
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "toller/his_dead_" + who);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            MADE[who] = id;
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("His Dead: could not make picture {}", who, e);
            MADE[who] = PLAIN;
        }
    }

    /** A picture that is missing or laid out in another way is left out. */
    private static void read(ResourceLocation from, int layer, int[][] layers, int[] widths) throws IOException {
        Optional<Resource> file = Minecraft.getInstance().getResourceManager().getResource(from);
        if (file.isEmpty()) return;
        try (InputStream in = file.get().open(); NativeImage image = NativeImage.read(in)) {
            int w = image.getWidth();
            if (!HisDeadTint.fits(w, image.getHeight())) return;
            int[] pixels = new int[w * w];
            for (int i = 0; i < pixels.length; i++) pixels[i] = swapped(image.getPixelRGBA(i % w, i / w));
            layers[layer] = pixels;
            widths[layer] = w;
        }
    }

    /** Minecraft keeps red and blue the other way round; the same step there and back. */
    private static int swapped(int p) {
        return p & 0xFF00FF00 | (p & 0xFF) << 16 | p >> 16 & 0xFF;
    }

    static void free() {
        body = null;
        for (int i = 0; i < MADE.length; i++) {
            if (MADE[i] != null && MADE[i] != PLAIN) Minecraft.getInstance().getTextureManager().release(MADE[i]);
            MADE[i] = null;
        }
    }
}
