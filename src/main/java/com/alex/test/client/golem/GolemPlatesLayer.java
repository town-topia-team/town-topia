package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.network.GolemStatePayload;
import com.alex.test.village.golem.GolemHelper;
import com.alex.test.village.golem.GolemUpgrade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.EnumMap;
import java.util.Map;

/** A Blacksmith's plates ({@link GolemPlates}) on the golem, each on the part it is riveted to. */
final class GolemPlatesLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    static final RenderType TYPE = RenderType.entityCutoutNoCull(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/golem/golem_plates.png"));
    static final Map<GolemPlates.On, ModelPart> PLATES = make();

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;

    GolemPlatesLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer) {
        super(renderer);
        golems = renderer;
    }

    private static Map<GolemPlates.On, ModelPart> make() {
        Map<GolemPlates.On, ModelPart> made = new EnumMap<>(GolemPlates.On.class);
        for (GolemPlates.On on : GolemPlates.On.values()) {
            CubeListBuilder boxes = CubeListBuilder.create();
            for (GolemPlates.Box b : GolemPlates.BOXES)
                if (b.on() == on) boxes.texOffs(b.u(), b.v()).addBox(b.x(), b.y(), b.z(), b.w(), b.h(), b.d(), new CubeDeformation(b.more()));
            MeshDefinition mesh = new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("plates", boxes, PartPose.ZERO);
            made.put(on, LayerDefinition.create(mesh, GolemPlates.WIDTH, GolemPlates.HEIGHT).bakeRoot());
        }
        return made;
    }

    static boolean has(IronGolem golem) {
        GolemStatePayload state = GolemStates.of(golem);
        return state != null && state.helper() == GolemHelper.BLACKSMITH.ordinal();
    }

    /** An upgrade sits where this plate was. */
    static boolean isInTheWay(IronGolem golem, GolemPlates.On on) {
        GolemStatePayload state = GolemStates.of(golem);
        return on == GolemPlates.On.RIGHT_ARM && GolemPartsLayer.stage(state, GolemUpgrade.SEAT) > 0
                || (on == GolemPlates.On.LEFT_SHIN || on == GolemPlates.On.RIGHT_SHIN) && GolemPartsLayer.stage(state, GolemUpgrade.STRIDERS) > 0;
    }

    @Override
    public void renderForBone(PoseStack poseStack, VillageGolemAnimatable animatable, GeoBone bone, RenderType renderType,
                              MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        GolemPlates.On on = null;
        for (GolemPlates.On one : PLATES.keySet()) if (one.bone.equals(bone.getName())) on = one;
        if (on == null) return;
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null || golem.isInvisible() || !has(golem) || isInTheWay(golem, on)) return;
        poseStack.pushPose();
        // From the way GeckoLib draws to the way Minecraft's own models are measured.
        poseStack.translate(0, 1.5F, 0);
        poseStack.scale(-1, -1, 1);
        PLATES.get(on).render(poseStack, buffers.getBuffer(TYPE), light, overlay);
        poseStack.popPose();
        buffers.getBuffer(renderType);              // back to the golem's own skin for the bones that follow
    }
}
