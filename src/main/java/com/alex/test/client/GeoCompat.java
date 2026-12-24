package com.alex.test.client;

import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.GeckoLibResources;
import software.bernie.geckolib.cache.model.BakedGeoModel;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.cache.model.cuboid.CuboidGeoBone;
import software.bernie.geckolib.cache.model.cuboid.GeoCube;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * GeckoLib 4.8.4 bone reads the villager layers were written with, on GeckoLib 5 (1.21.11 port).
 *
 * <p>GeckoLib 4 kept a bone's pose on the bone: {@code getRotX()} was the whole rotation (rest + clip),
 * {@code getPosY()} the clip's offset. GeckoLib 5 keeps the clip's part in a per-draw {@link BoneSnapshot}
 * ({@code bone.frameSnapshot}, set only inside {@code RenderPassInfo.renderPosed}), on top of the bone's rest
 * rotation. These give the old totals back. The baked geometry itself is in the same frame as before (pivots and
 * vertices in model space, x mirrored), so anything measured against it still holds.
 */
public final class GeoCompat {
    private GeoCompat() {
    }

    /** GeckoLib 5.5's {@code RenderUtil.optionalRotateZYX} (5.4 has none): turn by z, then y, then x, skipping zeros. */
    public static void optionalRotateZYX(PoseStack poseStack, double z, double y, double x) {
        if (z == 0 && y == 0 && x == 0) return;
        org.joml.Quaternionf quat = new org.joml.Quaternionf();
        if (x == 0 && y == 0) quat.rotationZ((float) z);
        else if (x == 0 && z == 0) quat.rotationY((float) y);
        else if (y == 0 && z == 0) quat.rotationX((float) x);
        else quat.rotationZYX((float) z, (float) y, (float) x);
        poseStack.mulPose(quat);
    }

    public static float rotX(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return bone.baseRotX() + (s == null ? 0 : s.getRotX());
    }

    public static float rotY(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return bone.baseRotY() + (s == null ? 0 : s.getRotY());
    }

    public static float rotZ(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return bone.baseRotZ() + (s == null ? 0 : s.getRotZ());
    }

    public static float posX(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s == null ? 0 : s.getTranslateX();
    }

    public static float posY(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s == null ? 0 : s.getTranslateY();
    }

    public static float posZ(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s == null ? 0 : s.getTranslateZ();
    }

    public static float scaleX(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s == null ? 1 : s.getScaleX();
    }

    public static float scaleY(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s == null ? 1 : s.getScaleY();
    }

    public static float scaleZ(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s == null ? 1 : s.getScaleZ();
    }

    /**
     * GeckoLib 4's {@code EntityModelData.netHeadYaw()}: the head's turn off the body, which GeckoLib 4 handed over with a
     * minus sign (4.8.4 {@code GeoEntityRenderer.actuallyRender}). The 1.21.11 render state holds it without (GeckoLib 5.5.7
     * fills it as vanilla does), and bones turn the same way round in both (x and y negated at load), so the minus goes here.
     */
    public static float netHeadYaw(LivingEntityRenderState state) {
        return -state.yRot;
    }

    /** GeckoLib 4's {@code EntityModelData.headPitch()}: minus the look's pitch, so positive when looking up. See {@link #netHeadYaw}. */
    public static float headPitch(LivingEntityRenderState state) {
        return -state.xRot;
    }

    public static boolean isHidden(GeoBone bone) {
        BoneSnapshot s = bone.frameSnapshot;
        return s != null && s.isHidden();
    }

    public static List<GeoCube> cubes(@Nullable GeoBone bone) {
        return bone instanceof CuboidGeoBone cuboid ? List.of(cuboid.cubes) : List.of();
    }

    public static @Nullable GeoBone bone(BakedGeoModel model, String name) {
        return model.getBone(name).orElse(null);
    }

    /** A loaded model by its GeckoLib 5 id ({@code towntopia:bard_bass}), or null before the first resource load. */
    public static @Nullable BakedGeoModel model(Identifier id) {
        var cache = GeckoLibResources.getBakedModels();
        return cache == null ? null : cache.cache().get(id);
    }

    /** A bone's cubes at the stack's frame (GeckoLib 4's {@code renderCube} for each). */
    public static void drawCubes(PoseStack poseStack, List<GeoCube> cubes, VertexConsumer buffer,
                                 int packedLight, int packedOverlay, int colour) {
        for (GeoCube cube : cubes) {
            poseStack.pushPose();
            cube.render(poseStack, buffer, packedLight, packedOverlay, colour);
            poseStack.popPose();
        }
    }

    /** {@link #drawCubes} submitted for later in the frame, as 1.21.11 draws everything. */
    public static void submitCubes(SubmitNodeCollector renderTasks, PoseStack poseStack, RenderType renderType,
                                   List<GeoCube> cubes, int packedLight, int packedOverlay, int colour) {
        if (cubes.isEmpty()) return;
        renderTasks.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
            PoseStack at = new PoseStack();
            at.last().set(pose);
            drawCubes(at, cubes, buffer, packedLight, packedOverlay, colour);
        });
    }

    /**
     * An item drawn as Minecraft draws it for {@code entity} in {@code context} at the stack's frame (GeckoLib 4's
     * {@code ItemRenderer.renderStatic}). 1.21.11 resolves the item into a state first, a new one each time: the
     * submitted item keeps its parts until it is drawn later in the frame.
     */
    public static void submitItem(PoseStack poseStack, SubmitNodeCollector renderTasks, LivingEntity entity,
                                  ItemStack stack, ItemDisplayContext context, int packedLight, int packedOverlay) {
        if (stack.isEmpty()) return;
        ItemStackRenderState state = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForLiving(state, stack, context, entity);
        state.submit(poseStack, renderTasks, packedLight, packedOverlay, 0);
    }
}
