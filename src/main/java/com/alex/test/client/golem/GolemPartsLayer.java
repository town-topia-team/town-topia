package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.network.GolemStatePayload;
import com.alex.test.village.golem.GolemUpgrade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BellRenderer;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/** The parts villagers fitted to a golem, each on the bone it is strapped to; one that is being fitted as far as it has got. */
final class GolemPartsLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    private static final RenderType TYPE = RenderType.entityCutoutNoCull(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/golem/golem_parts.png"));
    private static final BlockState[] GROWS = Arrays.stream(GolemParts.PLANTS)
            .map(plant -> BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(plant.block())).defaultBlockState()).toArray(BlockState[]::new);
    private static final int[][] LOOKS = looks();
    private static final Map<GolemParts.On, ModelPart[]> BOXES = make();
    /** One for each of {@link GolemParts#OLD}. */
    private static final ModelPart[] OLD = Arrays.stream(GolemParts.OLD).map(b -> bake(CubeListBuilder.create()
            .texOffs(b.u(), b.v()).addBox(b.x(), b.y(), b.z(), b.w(), b.h(), b.d(), new CubeDeformation(b.more())))).toArray(ModelPart[]::new);

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;
    private final ModelPart bell, shield;
    /** The stack at the golem's own spot, before it is turned and posed: the renderer sets it for every golem. */
    private final Matrix4f spot = new Matrix4f();

    Matrix4f spot() { return spot; }

    GolemPartsLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer, EntityModelSet models) {
        super(renderer);
        golems = renderer;
        bell = models.bakeLayer(ModelLayers.BELL).getChild("bell_body");
        shield = models.bakeLayer(ModelLayers.SHIELD).getChild("plate");
    }

    void standsAt(PoseStack poseStack) {
        spot.set(poseStack.last().pose());
    }

    /** Upgrade and day of every separate piece. */
    private static int[][] looks() {
        int[][] all = new int[GolemUpgrade.values().length * 3][];
        for (int i = 0; i < all.length; i++) all[i] = new int[]{i / 3, i % 3 + 1};
        return all;
    }

    private static Map<GolemParts.On, ModelPart[]> make() {
        Map<GolemParts.On, ModelPart[]> made = new EnumMap<>(GolemParts.On.class);
        for (GolemParts.On on : GolemParts.On.values()) for (int i = 0; i < LOOKS.length; i++) {
            CubeListBuilder boxes = CubeListBuilder.create();
            boolean any = false;
            for (GolemParts.Box b : GolemParts.BOXES) {
                if (b.on() != on || b.from() != LOOKS[i][1] || GolemUpgrade.byName(b.of()).ordinal() != LOOKS[i][0]) continue;
                boxes.texOffs(b.u(), b.v()).addBox(b.x(), b.y(), b.z(), b.w(), b.h(), b.d(), new CubeDeformation(b.more()));
                any = true;
            }
            if (any) made.computeIfAbsent(on, x -> new ModelPart[LOOKS.length])[i] = bake(boxes);
        }
        return made;
    }

    private static ModelPart bake(CubeListBuilder boxes) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("parts", boxes, PartPose.ZERO);
        return LayerDefinition.create(mesh, GolemParts.WIDTH, GolemParts.HEIGHT).bakeRoot();
    }

    /** How much of it is on: 0 none, 3 all. */
    static int stage(GolemStatePayload state, GolemUpgrade one) {
        return state == null ? 0 : (state.upgrades() & one.bit()) != 0 ? 3 : state.fitting() == one.ordinal() ? state.stage() : 0;
    }

    static boolean hasAny(GolemStatePayload state) {
        return state != null && (state.upgrades() != 0 || state.fitting() >= 0 || state.ancient());
    }

    @Override
    public void renderForBone(PoseStack poseStack, VillageGolemAnimatable animatable, GeoBone bone, RenderType renderType,
                              MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null || golem.isInvisible()) return;
        GolemStatePayload state = GolemStates.of(golem);
        if (!hasAny(state)) return;
        for (GolemParts.On on : GolemParts.On.values()) {
            if (!on.bone.equals(bone.getName())) continue;
            poseStack.pushPose();
            // From the way GeckoLib draws to the way Minecraft's own models are measured.
            poseStack.translate(0, 1.5F, 0);
            poseStack.scale(-1, -1, 1);
            draw(on, state, golem, swayOf(bone), poseStack, buffers, partialTick, light, overlay);
            poseStack.popPose();
            buffers.getBuffer(renderType);          // back to the golem's own skin for the bones that follow
        }
    }

    /** How the bell hangs, radians: the thigh behind it pushes it out, the hips throw it. */
    private float swayOf(GeoBone hips) {
        if (!hips.getName().equals("hips")) return 0;
        float thigh = 0;
        for (GeoBone child : hips.getChildBones()) if (child.getName().equals("left_leg")) thigh = child.getRotX();
        return Math.max(0, thigh) + hips.getRotX();
    }

    /** Everything on this bone. The stack stands in Minecraft's golem model. */
    void draw(GolemParts.On on, GolemStatePayload state, IronGolem golem, float sway, PoseStack poseStack, MultiBufferSource buffers, float partialTick, int light, int overlay) {
        ModelPart[] boxes = BOXES.get(on);
        if (boxes != null) for (int i = 0; i < LOOKS.length; i++)
            if (boxes[i] != null && stage(state, GolemUpgrade.byNumber(LOOKS[i][0])) >= LOOKS[i][1]) boxes[i].render(poseStack, buffers.getBuffer(TYPE), light, overlay);
        if (state.ancient()) old(on, state, golem, poseStack, buffers, partialTick, light, overlay);
        if (on == GolemParts.On.HIPS && stage(state, GolemUpgrade.BELL) == 3) bell(golem, sway, poseStack, buffers, partialTick, light, overlay);
        if (on == GolemParts.On.BODY && stage(state, GolemUpgrade.SEAT) >= 2) seat(golem, poseStack);
        if (on == GolemParts.On.BODY && stage(state, GolemUpgrade.GARDEN) >= 2) garden(stage(state, GolemUpgrade.GARDEN), poseStack, buffers, light, overlay);
        if (on == GolemParts.On.LEFT_FOREARM && stage(state, GolemUpgrade.SHIELD) == 3) shield(poseStack, buffers, light, overlay);
    }

    /** Moss and vines of the old golem, the thick lumps only until they fall off it in its first waking. */
    private static void old(GolemParts.On on, GolemStatePayload state, IronGolem golem, PoseStack poseStack, MultiBufferSource buffers, float partialTick, int light, int overlay) {
        double woke = GolemMotion.of(golem).ticksInto("wake_ancient", golem.tickCount + partialTick);
        for (int i = 0; i < OLD.length; i++) {
            GolemParts.Box box = GolemParts.OLD[i];
            if (box.on() != on || box.from() > 0 && (woke < 0 || woke >= GolemParts.FALLS[box.from()])) continue;
            GolemUpgrade instead = box.of().isEmpty() ? null : GolemUpgrade.byName(box.of());
            if (instead == null || stage(state, instead) == 0) OLD[i].render(poseStack, buffers.getBuffer(TYPE), light, overlay);
        }
    }

    /** Minecraft's own flowers, small, rooted in the moss. */
    private void garden(int stage, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        for (int i = 0; i < GolemParts.PLANTS.length; i++) {
            GolemParts.Plant plant = GolemParts.PLANTS[i];
            if (plant.from() > stage) continue;
            poseStack.pushPose();
            poseStack.translate(plant.x() / 16, plant.y() / 16, plant.z() / 16);
            poseStack.mulPose(Axis.XP.rotationDegrees(-plant.lean()));
            poseStack.scale(plant.size(), -plant.size(), -plant.size());
            poseStack.translate(-0.5F, 0, -0.5F);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(GROWS[i], poseStack, buffers, light, overlay, ModelData.EMPTY, null);
            poseStack.popPose();
        }
    }

    /** The chair itself is boxes ({@link GolemParts}); here only the place of the one who sits on it. */
    private void seat(IronGolem golem, PoseStack poseStack) {
        poseStack.pushPose();
        poseStack.translate(GolemParts.SEAT_X / 16, GolemParts.SEAT_TOP / 16, GolemParts.SEAT_MIDDLE / 16);
        GolemRider.seen(golem, spot, poseStack.last().pose());
        poseStack.popPose();
    }

    /** Minecraft's own shield, strapped to the outside of the left forearm. */
    private void shield(PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        poseStack.pushPose();
        poseStack.translate(GolemParts.SHIELD_X / 16, GolemParts.SHIELD_Y / 16, 0);
        poseStack.mulPose(Axis.YP.rotationDegrees(-90));
        poseStack.scale(GolemParts.SHIELD_SIZE, GolemParts.SHIELD_SIZE, GolemParts.SHIELD_SIZE);
        shield.render(poseStack, ModelBakery.NO_PATTERN_SHIELD.buffer(buffers, RenderType::entitySolid), light, overlay);
        poseStack.popPose();
    }

    /** Minecraft's own bell, small, on its bar before the left thigh. */
    private void bell(IronGolem golem, float sway, PoseStack poseStack, MultiBufferSource buffers, float partialTick, int light, int overlay) {
        float swing = GolemMotion.of(golem).bellSwing(golem.tickCount + partialTick);
        poseStack.pushPose();
        poseStack.translate(4.5F / 16, 6.5F / 16, -6.3F / 16);
        poseStack.mulPose(Axis.XP.rotation(-Mth.clamp(sway, 0, 1.2F)));
        poseStack.mulPose(Axis.ZP.rotation(swing));
        poseStack.scale(0.7F, -0.7F, -0.7F);
        // Its own pivot is its top; ours is the bar.
        poseStack.translate(-8 / 16F, -13 / 16F, -8 / 16F);
        bell.setRotation(0, 0, 0);
        bell.render(poseStack, BellRenderer.BELL_RESOURCE_LOCATION.buffer(buffers, RenderType::entitySolid), light, overlay);
        poseStack.popPose();
    }
}
