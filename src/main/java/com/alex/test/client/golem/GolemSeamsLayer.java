package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.network.GolemStatePayload;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import javax.annotation.Nullable;
import java.io.IOException;

/**
 * A golem that was put together again keeps its old cracks, filled with gold: more of them for every time. The cracks are
 * read from the game's own pictures (or the player's resource pack) and only coloured here.
 */
final class GolemSeamsLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    private static final String[] MUCH = {"low", "medium", "high"};
    /** Dark to bright, the gold of Minecraft's own gold block. */
    private static final int[] GOLD = {0xB26411, 0xDC9613, 0xFAD64A, 0xFFF08A};
    private static boolean made;

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;

    GolemSeamsLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer) {
        super(renderer);
        golems = renderer;
    }

    private static ResourceLocation seams(int much) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_seams_" + MUCH[much]);
    }

    /** The seams on this golem, or null. */
    @Nullable
    static ResourceLocation of(IronGolem golem) {
        GolemStatePayload state = GolemStates.of(golem);
        if (state == null || state.seams() <= 0) return null;
        if (!made) {
            made = true;
            for (int much = 0; much < MUCH.length; much++) Minecraft.getInstance().getTextureManager().register(seams(much), new Gilded(MUCH[much]));
        }
        return seams(Math.min(state.seams(), MUCH.length) - 1);
    }

    @Override
    public void render(PoseStack poseStack, VillageGolemAnimatable animatable, BakedGeoModel body, RenderType renderType,
                       MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null || golem.isInvisible()) return;
        ResourceLocation seams = of(golem);
        if (seams == null) return;
        RenderType type = RenderType.entityCutoutNoCull(seams);
        getRenderer().reRender(body, poseStack, buffers, animatable, type, buffers.getBuffer(type), partialTick, light, overlay, -1);
    }

    /** The game's crack picture in gold; read again whenever resources are. */
    private static final class Gilded extends SimpleTexture {

        Gilded(String much) {
            super(ResourceLocation.withDefaultNamespace("textures/entity/iron_golem/iron_golem_crackiness_" + much + ".png"));
        }

        @Override
        protected TextureImage getTextureImage(ResourceManager resources) {
            TextureImage read = super.getTextureImage(resources);
            try {
                NativeImage picture = read.getImage();
                for (int x = 0; x < picture.getWidth(); x++) for (int y = 0; y < picture.getHeight(); y++) {
                    int pixel = picture.getPixelRGBA(x, y);
                    if ((pixel >>> 24) < 26) continue;
                    // Uneven, as poured metal is, and the same every time.
                    int gold = GOLD[(x * 7 + y * 13 + (x ^ y)) % 7 % GOLD.length];
                    picture.setPixelRGBA(x, y, 0xFF000000 | (gold & 0xFF) << 16 | gold & 0xFF00 | gold >> 16 & 0xFF);
                }
            } catch (IOException missing) {
                return read;                                          // the game shows its missing picture and says so
            }
            return read;
        }
    }
}
