package com.alex.test.client;

import com.alex.test.village.raid.warlord.RaidWarlord;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Draws the Illager Warlord: a vanilla-sized illager rig drawn {@link #MODEL_SCALE}
 * times bigger (as the Giant is a big zombie), with glowing eyes. Its hit box is
 * the entity type's, not this scale.
 */
public final class RaidWarlordRenderer extends GeoEntityRenderer<RaidWarlord, LivingEntityRenderState> {

    /** Same as MODEL_SCALE in tools/art/generate_warlord.py. */
    public static final float MODEL_SCALE = 1.7F;

    /** The head turns to where it looks, but only so far: 25 degrees either way and never tipped up. */
    private static final float MAX_YAW = RaidWarlord.MAX_HEAD_YAW;
    private static final float MAX_PITCH_DOWN = 40.0F;

    /** Enraged: the eyes glow red ({@link WarlordEyesLayer}). */
    static final DataTicket<Boolean> ENRAGED = DataTicket.create("towntopia_warlord_enraged", Boolean.class);

    public RaidWarlordRenderer(EntityRendererProvider.Context context) {
        super(context, new RaidWarlordModel());
        withScale(MODEL_SCALE);
        withRenderLayer(new WarlordEyesLayer(this));
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 1.4F;
    }

    @Override
    public void addRenderData(RaidWarlord animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState,
                              float partialTick) {
        renderState.addGeckolibData(ENRAGED, animatable.isEnraged());
    }

    /** Blended by the rules of 1.21.1: {@link com.alex.test.animation.TrackPosing}. */
    @Override
    public void applyAnimationControllers(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots boneSnapshots) {
        if (!com.alex.test.animation.TrackPosing.apply(renderPassInfo, boneSnapshots)) super.applyAnimationControllers(renderPassInfo, boneSnapshots);
    }

    /**
     * The head turn, clamped: the helmet would swing into the banner standing 3 pixels off its back (looking down
     * only swings it away). As 1.21.1 it reads GeckoLib 4's head angles, which are minus the look's (GeoCompat): the
     * old 26.3 version took them without the minus, so his head turned away from what he looked at.
     */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        LivingEntityRenderState state = renderPassInfo.renderState();
        snapshots.ifPresent("head", head -> head
                .setRotX(Mth.clamp(GeoCompat.headPitch(state), 0.0F, MAX_PITCH_DOWN) * Mth.DEG_TO_RAD)
                .setRotY(Mth.clamp(GeoCompat.netHeadYaw(state), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD));
    }

    /** No vanilla sideways tip when it dies: the death clip kneels and falls forward. */
    @Override
    protected float getDeathMaxRotation(GeoRenderState renderState) {
        return 0.0F;
    }

    /**
     * The body recorded now and handed over without its back faces (26.3 draws mobs with no culling; 1.21.11 culls
     * anyway, so there it changes nothing): the flag is a
     * flat piece whose two sides lie on one plane, and with both drawn they fought ("z fighting on the flag", QA
     * 11-29). The same as the villagers ({@link VillagerGeoRenderer#cullsBackFaces}).
     */
    @Override
    public void submitRenderTasks(RenderPassInfo<LivingEntityRenderState> renderPassInfo, OrderedSubmitNodeCollector renderTasks,
                                  @Nullable RenderType renderType) {
        if (renderType == null || !VillagerGeoRenderer.cullsBackFaces(renderPassInfo)) {
            super.submitRenderTasks(renderPassInfo, renderTasks, renderType);
            return;
        }
        RecordedVertices body = new RecordedVertices();
        renderPassInfo.renderPosed(() -> renderPassInfo.model().render(renderPassInfo, body, renderPassInfo.packedLight(),
                renderPassInfo.packedOverlay(), renderPassInfo.renderColor()));
        body.cullBackFaces();
        if (body.size() > 0)
            renderTasks.submitCustomGeometry(renderPassInfo.poseStack(), renderType, (pose, buffer) -> body.replay(buffer));
    }
}
