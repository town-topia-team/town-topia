package com.alex.test.client.golem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Crackiness;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Minecraft's own cracks over the golem's skin, at the health players know them from. */
final class GolemCracksLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    private static final ResourceLocation LOW = cracks("low"), MEDIUM = cracks("medium"), HIGH = cracks("high");

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;

    GolemCracksLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer) {
        super(renderer);
        golems = renderer;
    }

    private static ResourceLocation cracks(String much) {
        return ResourceLocation.withDefaultNamespace("textures/entity/iron_golem/iron_golem_crackiness_" + much + ".png");
    }

    @Override
    public void render(PoseStack poseStack, VillageGolemAnimatable animatable, BakedGeoModel body, RenderType renderType,
                       MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null || golem.isInvisible() || golem.getCrackiness() == Crackiness.Level.NONE) return;
        RenderType type = RenderType.entityCutoutNoCull(switch (golem.getCrackiness()) {
            case LOW -> LOW;
            case MEDIUM -> MEDIUM;
            default -> HIGH;
        });
        getRenderer().reRender(body, poseStack, buffers, animatable, type, buffers.getBuffer(type), partialTick, light, overlay, -1);
    }
}
