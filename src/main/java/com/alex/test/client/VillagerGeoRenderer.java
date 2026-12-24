package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.util.RenderUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.jspecify.annotations.Nullable;

/**
 * What every villager-shaped renderer shares on GeckoLib 5 (26.3 port): villagers, the Mayor, merchants, nomads.
 *
 * <ul>
 *   <li>The villager goes in its render state ({@link VillagerRenderData}) so the model and layers can read it
 *       while drawing.</li>
 *   <li>A child is the adult rig drawn at {@link #CHILD_SCALE}.</li>
 *   <li>Which hats, outfit pieces and props show ({@link VillagerGeoModel#applyVisibility}), set per draw on
 *       GeckoLib 5's per-pass bone snapshots: no bone is shared between villagers any more, so the 1.21.1
 *       re-apply-every-frame workarounds are gone.</li>
 *   <li>The thought or speech bubble after the body ({@link ThoughtBubbleRenderer}).</li>
 * </ul>
 *
 * <p>The body is GeckoLib's bone walk with arms and legs drawn by {@link BentLimb} (curved elbows and knees), drawn
 * right away into {@link RecordedVertices} and copied into the frame's buffer later: the held-item, shield and armor
 * layers run right after and place themselves on the bend BentLimb just worked out, as on 1.21.1.
 *
 * <p>Not yet on 26.3 (were GeckoLib 4.8.4 internals): the crowd speed-ups (fast cube writer, stand-ins, pose rate, face masks, crowd batching).
 */
public class VillagerGeoRenderer<T extends NpcEntity> extends GeoEntityRenderer<T, LivingEntityRenderState> {

    /**
     * How big a child is next to an adult. Applied at render time rather than by scaling the entity: the villager
     * rig, its animations and its held-item placements are all authored against the adult proportions.
     */
    static final float CHILD_SCALE = 0.6F;

    /** {@code /villagerfps hide on}: no villager drawn at all, to read the frame's cost without them. */
    public static volatile boolean hidden;

    private final BentLimb.Dispatcher bend = new BentLimb.Dispatcher(this);

    public VillagerGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new VillagerGeoModel<T>());
    }

    @SuppressWarnings("unchecked")
    protected VillagerGeoModel<T> villagerModel() {
        return (VillagerGeoModel<T>) getGeoModel();
    }

    @Override
    public void addRenderData(T animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState, float partialTick) {
        renderState.addGeckolibData(VillagerRenderData.ENTITY, animatable);
        animatable.lastDrawnTick = animatable.tickCount;
    }

    @Override
    public void scaleModelForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, float widthScale, float heightScale) {
        NpcEntity npc = VillagerRenderData.entity(renderPassInfo.renderState());
        if (npc != null && npc.getProfession() == Profession.CHILD) {
            widthScale *= CHILD_SCALE;
            heightScale *= CHILD_SCALE;
        }
        super.scaleModelForRender(renderPassInfo, widthScale, heightScale);
    }

    /** Blended by the rules of 1.21.1: {@link com.alex.test.animation.TrackPosing}. */
    @Override
    public void applyAnimationControllers(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots boneSnapshots) {
        if (!com.alex.test.animation.TrackPosing.apply(renderPassInfo, boneSnapshots)) super.applyAnimationControllers(renderPassInfo, boneSnapshots);
    }

    /**
     * A villager's bones for this draw are set by its model: what is laid over the clips by hand (the enchanter's look
     * out of its trance, a talker's gaze, the Builder's eyes and arm on what he threw), then which pieces show. On
     * 1.21.1 GeckoLib ran that itself ({@code setCustomAnimations}); GeckoLib 5 asks the renderer. The Mayor and the
     * nomads are drawn with the same model and go the same way.
     */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        villagerModel().adjustModelBonesForRender(renderPassInfo, snapshots);
    }

    /**
     * What has to be on screen for the villager to be drawn. 1.21.1 asked the villager itself; 26.3 asks here, so the
     * answer is handed on: its box also covers what is drawn with it (a block the Builder threw, the things on a
     * worker's block, the Merchant's notice board), which else vanished whenever the body went out of view.
     */
    @Override
    protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(T entity, float partialTicks) {
        return entity.getBoundingBoxForCulling();
    }

    /** The body: drawn now (posed, limbs bent), handed to the frame as a copy (see the class notes). */
    @Override
    public void submitRenderTasks(RenderPassInfo<LivingEntityRenderState> renderPassInfo, OrderedSubmitNodeCollector renderTasks,
                                  @Nullable RenderType renderType) {
        if (renderType == null) return;
        BakedGeoModel model = renderPassInfo.model();
        if (model.isMissingno()) {
            super.submitRenderTasks(renderPassInfo, renderTasks, renderType);
            return;
        }
        int light = renderPassInfo.packedLight();
        int overlay = renderPassInfo.packedOverlay();
        int colour = renderPassInfo.renderColor();
        PoseStack poseStack = renderPassInfo.poseStack();
        RecordedVertices body = new RecordedVertices();
        bend.current = VillagerRenderData.entity(renderPassInfo.renderState());
        BentLimb.projectionM11 = renderPassInfo.cameraState().projectionMatrix.m11();
        try {
            renderPassInfo.renderPosed(() -> {
                for (GeoBone bone : model.topLevelBones())
                    walk(renderPassInfo, poseStack, bone, body, light, overlay, colour);
            });
        } finally {
            bend.current = null;
        }
        // Back faces out, as 1.21.1's SkinFaces did, in the world pass only (the camera at the positions' origin):
        // never in a screen's portrait, the shader shadow pass, or with the camera inside the villager.
        if (cullsBackFaces(renderPassInfo))
            body.cullBackFaces();
        if (body.size() > 0)
            renderTasks.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> body.replay(buffer));
    }

    /** GeckoLib 5's walk ({@code GeoBone.positionAndRender}), with the limbs handed to {@link BentLimb}. */
    private void walk(RenderPassInfo<?> renderPassInfo, PoseStack poseStack, GeoBone bone, VertexConsumer out,
                      int light, int overlay, int colour) {
        poseStack.pushPose();
        RenderUtil.prepMatrixForBoneAndUpdateListeners(poseStack, bone, renderPassInfo);
        if (!bend.handled(poseStack, bone, out, light, overlay, colour))
            bone.render(renderPassInfo, poseStack, out, light, overlay, colour);
        if (bone.frameSnapshot == null || !bone.frameSnapshot.areChildrenHidden()) {
            for (GeoBone child : bone.children())
                walk(renderPassInfo, poseStack, child, out, light, overlay, colour);
        }
        poseStack.popPose();
    }

    /** No name tag on any of our villagers while a screen builds its portrait ({@link NpcGeoRenderer#namesOff}). */
    @Override
    public boolean shouldShowName(T animatable, double distToCameraSq) {
        return !NpcGeoRenderer.namesOff && super.shouldShowName(animatable, distToCameraSq);
    }

    /** Closer than this (blocks) the camera could be inside the villager: every face is drawn. */
    private static final double BACK_FACES_NEAR = 1.5;

    /**
     * Whether a body recorded for this pass may leave its back faces out ({@link RecordedVertices#cullBackFaces}):
     * the world pass only (a screen's portrait has no initialized camera), never the shader shadow pass, and not with
     * the camera close enough to be inside the mob.
     */
    static boolean cullsBackFaces(RenderPassInfo<? extends LivingEntityRenderState> renderPassInfo) {
        return renderPassInfo.cameraState().initialized && !IrisShadowPass.active()
                && renderPassInfo.renderState().distanceToCameraSq > BACK_FACES_NEAR * BACK_FACES_NEAR;
    }

    @Override
    public void submit(LivingEntityRenderState renderState, PoseStack poseStack, SubmitNodeCollector renderTasks, CameraRenderState cameraState) {
        if (hidden) return;
        super.submit(renderState, poseStack, renderTasks, cameraState);
    }

    /**
     * After the model and Minecraft's name tag: the bubble, from the entity's own origin in world axes (GeckoLib has
     * popped the model's pose by now), so it never picks up the villager's body yaw.
     */
    @Override
    public void postRenderPass(RenderPassInfo<LivingEntityRenderState> renderPassInfo, SubmitNodeCollector renderTasks) {
        super.postRenderPass(renderPassInfo, renderTasks);
        NpcEntity npc = VillagerRenderData.entity(renderPassInfo.renderState());
        if (npc != null)
            ThoughtBubbleRenderer.submit(npc, renderPassInfo.poseStack(), renderTasks, renderPassInfo.cameraState(),
                    renderPassInfo.renderState().partialTick);
    }
}
