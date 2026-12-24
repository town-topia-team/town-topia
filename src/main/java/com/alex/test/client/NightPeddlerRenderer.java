package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.HeadLook;
import com.alex.test.entity.peddler.NightPeddlerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.object.PlayState;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * The Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md R1): his own copy of the nomad's hooded
 * rig ({@code geckolib/models/entity/night_peddler.geo.json}, own file so no bones are shared with nomads), his own skin and clips.
 * His clips show and hide the bundle, blanket and wares themselves (by scale: sit_down throws the bundle down and
 * unrolls the blanket, stand_up grabs it back). Only the blanket's painted bottle, book and skull are hidden here (12-21):
 * his real wares lie there instead ({@link PeddlerBlanketLayer}). His crow is {@link PeddlerCrow}; what
 * {@code night_peddler_glowmask.png} marks (the lanterns' glass) stays bright at night; tools/peddler/PeddlerBuild writes it beside his
 * skin. No light is drawn round the lanterns: a halo was tried 12-21 and turned down as fake.
 *
 * <p>26.3 (GeckoLib 5): a draw is made from a render state with no entity at hand, so he goes into it ({@link #PEDDLER})
 * for his bones and his layers.
 */
public final class NightPeddlerRenderer extends GeoEntityRenderer<NightPeddlerEntity, LivingEntityRenderState> {

    /** The peddler a render state was made from; read back while drawing in the same frame, on the render thread. */
    static final DataTicket<NightPeddlerEntity> PEDDLER = DataTicket.create("towntopia_night_peddler", NightPeddlerEntity.class);

    private final PeddlerCrow crow;

    public NightPeddlerRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        withRenderLayer(new SafeGlowLayer<>(this));
        withRenderLayer(new PeddlerBlanketLayer(this));
        crow = new PeddlerCrow(this, context);
        withRenderLayer(crow);
    }

    /** The peddler of this draw, or null when nobody put one in. */
    static @Nullable NightPeddlerEntity peddler(RenderPassInfo<LivingEntityRenderState> renderPassInfo) {
        return renderPassInfo.getOrDefaultGeckolibData(PEDDLER, null);
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 0.45F;
    }

    @Override
    public void addRenderData(NightPeddlerEntity animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState,
                              float partialTick) {
        renderState.addGeckolibData(PEDDLER, animatable);
    }

    /** GeckoLib 5 asks the renderer for what 1.21.1's model did in {@code setCustomAnimations}: handed on to his model. */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        ((Model) getGeoModel()).adjustModelBonesForRender(renderPassInfo, snapshots);
    }

    /**
     * What has to be on screen for him to be drawn. 1.21.1 asked the peddler himself; 26.3 asks here, so the answer is
     * handed on: his box also covers what is drawn with him (his blanket and the wares on it), which else vanished
     * whenever his body went out of view.
     */
    @Override
    protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(NightPeddlerEntity entity, float partialTicks) {
        return entity.getBoundingBoxForCulling();
    }

    /** His crow is placed from his feet: their frame is noted before anything of him is posed ({@link PeddlerCrow#noteFeet}). */
    @Override
    public void submit(LivingEntityRenderState renderState, PoseStack poseStack, SubmitNodeCollector renderTasks, CameraRenderState cameraState) {
        crow.noteFeet(poseStack);
        super.submit(renderState, poseStack, renderTasks, cameraState);
    }

    static final class Model extends DefaultedEntityGeoModel<NightPeddlerEntity> {
        /** Furthest his head turns from his body, and nods up or down (degrees). */
        private static final float MAX_YAW = 75f, MAX_PITCH = 40f;
        /** The blanket's painted goods: never drawn, but their scales in his clips still pop his real wares in and out. */
        private static final String[] PAINTED_WARES = {"blanket_bottle", "blanket_book", "blanket_skull"};

        Model() {
            super(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "night_peddler"));
        }

        /**
         * His look (at a player near him) on top of the clip's head keys (every clip keys the head, so adding never
         * piles up). Eased out while sit_down, stand_up or glance owns the head ({@link HeadLook}), back in after.
         */
        void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
            for (String painted : PAINTED_WARES) {
                GeoBone b = GeoCompat.bone(renderPassInfo.model(), painted);
                // with everything under it, as GeckoLib 4's setHidden did (GeckoLib 5's skipRender is the bone's own cubes only)
                if (b != null) snapshots.get(b).skipRender(true).skipChildrenRender(true);
            }
            NightPeddlerEntity p = peddler(renderPassInfo);
            if (p == null) return;
            boolean acting = headActing(p);
            if (acting != p.headActing) {
                p.headActing = acting;
                p.headActingSince = p.tickCount;
            }
            float w = HeadLook.lookWeight(acting, p.headActingSince < 0 ? -1 : p.tickCount - p.headActingSince);
            LivingEntityRenderState state = renderPassInfo.renderState();
            // PORT-CHECK: 1.21.1 read the look from GeckoLib 4's netHeadYaw() / headPitch(); the port's rule is the render
            // state's yRot / xRot (the Warlord's and the merchants' heads). Check in game that his head turns toward the
            // player he looks at, not away.
            float yaw = Mth.clamp(Mth.wrapDegrees(state.yRot), -MAX_YAW, MAX_YAW);
            float pitch = Mth.clamp(state.xRot, -MAX_PITCH, MAX_PITCH);
            snapshots.ifPresent("head", head -> head
                    .setRotX(head.getRotX() + w * pitch * Mth.DEG_TO_RAD)
                    .setRotY(head.getRotY() + w * yaw * Mth.DEG_TO_RAD));
        }

        private static boolean headActing(NightPeddlerEntity p) {
            var manager = p.getAnimatableInstanceCache().getManagerForId(p.getId());
            if (manager == null) return false;
            AnimationController<?> body = manager.getAnimationControllers().get("body");
            if ("sit_down".equals(playing(body))) return true;
            AnimationController<?> beat = manager.getAnimationControllers().get("beat");
            // PORT-CHECK: stands in for GeckoLib 4's isPlayingTriggeredAnimation(), which was not seen in GeckoLib 5. On
            // this track every clip is a triggered one and the track stops when it ends (as the merchants' beat track,
            // MerchantAnimator.playsTriggered). Check in game that his look comes back after stand_up and glance.
            String b = beat != null && beat.getPlayState() != PlayState.STOP ? playing(beat) : null;
            return "stand_up".equals(b) || "glance".equals(b);
        }

        private static String playing(AnimationController<?> c) {
            var point = c == null ? null : c.getCurrentAnimationPoint();
            return point == null ? null : point.animation().name();
        }
    }
}
