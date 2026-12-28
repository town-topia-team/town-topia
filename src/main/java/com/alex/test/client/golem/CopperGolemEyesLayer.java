package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.client.IrisShadowPass;
import com.alex.test.village.golem.copper.CopperAge;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.Locale;

/** The copper golem's eyes shine by themselves, as those of Minecraft's own. In a frozen one they are out. */
final class CopperGolemEyesLayer extends GeoRenderLayer<CopperGolemEntity> {

    private static final RenderType[] EYES = new RenderType[CopperAge.values().length];

    static {
        for (CopperAge age : CopperAge.values()) EYES[age.ordinal()] = RenderType.eyes(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID,
                "textures/entity/copper_golem/" + age.name().toLowerCase(Locale.ROOT) + "_eyes.png"));
    }

    CopperGolemEyesLayer(GeoRenderer<CopperGolemEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poses, CopperGolemEntity golem, BakedGeoModel model, RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer,
                       float partialTick, int light, int overlay) {
        if (golem.isFrozenStiff() || golem.isInvisible() || IrisShadowPass.active()) return;
        RenderType eyes = EYES[golem.age().ordinal()];
        getRenderer().reRender(model, poses, buffers, golem, eyes, buffers.getBuffer(eyes), partialTick, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
    }
}
