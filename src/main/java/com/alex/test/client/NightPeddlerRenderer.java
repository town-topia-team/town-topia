package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.HeadLook;
import com.alex.test.entity.peddler.NightPeddlerEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * The Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md R1): his own copy of the nomad's hooded
 * rig ({@code geo/entity/night_peddler.geo.json}, own file so no bones are shared with nomads), his own skin and clips.
 * His clips show and hide the bundle, blanket and wares themselves (by scale: sit_down throws the bundle down and
 * unrolls the blanket, stand_up grabs it back). Only the blanket's painted bottle, book and skull are hidden here (12-21):
 * his real wares lie there instead ({@link PeddlerBlanketLayer}). His crow is {@link PeddlerCrow}; what
 * {@code night_peddler_glowmask.png} marks (the lanterns' glass) stays bright at night; tools/peddler/PeddlerBuild writes it beside his
 * skin. No light is drawn round the lanterns: a halo was tried 12-21 and turned down as fake.
 */
public final class NightPeddlerRenderer extends GeoEntityRenderer<NightPeddlerEntity> {

    public NightPeddlerRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        this.shadowRadius = 0.45F;
        addRenderLayer(new SafeGlowLayer<>(this));
        addRenderLayer(new PeddlerBlanketLayer(this));
        addRenderLayer(new PeddlerCrow(this, context));
    }

    static final class Model extends GeoModel<NightPeddlerEntity> {
        private static final ResourceLocation GEO = new ResourceLocation(DynamicVillages.MODID,
                "geo/entity/night_peddler.geo.json");
        private static final ResourceLocation SKIN = new ResourceLocation(DynamicVillages.MODID,
                "textures/entity/night_peddler.png");
        private static final ResourceLocation CLIPS = new ResourceLocation(DynamicVillages.MODID,
                "animations/entity/night_peddler.animation.json");
        /** Furthest his head turns from his body, and nods up or down (degrees). */
        private static final float MAX_YAW = 75f, MAX_PITCH = 40f;
        /** The blanket's painted goods: never drawn, but their scales in his clips still pop his real wares in and out. */
        private static final String[] PAINTED_WARES = {"blanket_bottle", "blanket_book", "blanket_skull"};

        @Override public ResourceLocation getModelResource(NightPeddlerEntity p) { return GEO; }
        @Override public ResourceLocation getTextureResource(NightPeddlerEntity p) { return SKIN; }
        @Override public ResourceLocation getAnimationResource(NightPeddlerEntity p) { return CLIPS; }

        /**
         * His look (at a player near him) on top of the clip's head keys (every clip keys the head, so adding never
         * piles up). Eased out while sit_down, stand_up or glance owns the head ({@link HeadLook}), back in after.
         */
        @Override
        public void setCustomAnimations(NightPeddlerEntity p, long instanceId, AnimationState<NightPeddlerEntity> state) {
            for (String painted : PAINTED_WARES) {
                GeoBone b = (GeoBone) getAnimationProcessor().getBone(painted);
                if (b != null) b.setHidden(true);
            }
            GeoBone head = (GeoBone) getAnimationProcessor().getBone("head");
            EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (head == null || data == null) return;
            boolean acting = headActing(p);
            if (acting != p.headActing) {
                p.headActing = acting;
                p.headActingSince = p.tickCount;
            }
            float w = HeadLook.lookWeight(acting, p.headActingSince < 0 ? -1 : p.tickCount - p.headActingSince);
            float yaw = Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -MAX_YAW, MAX_YAW);
            float pitch = Mth.clamp(data.headPitch(), -MAX_PITCH, MAX_PITCH);
            head.setRotX(head.getRotX() + w * pitch * Mth.DEG_TO_RAD);
            head.setRotY(head.getRotY() + w * yaw * Mth.DEG_TO_RAD);
        }

        private static boolean headActing(NightPeddlerEntity p) {
            var manager = p.getAnimatableInstanceCache().getManagerForId(p.getId());
            if (manager == null) return false;
            AnimationController<?> body = manager.getAnimationControllers().get("body");
            if ("sit_down".equals(playing(body))) return true;
            AnimationController<?> beat = manager.getAnimationControllers().get("beat");
            String b = beat != null && beat.isPlayingTriggeredAnimation() ? playing(beat) : null;
            return "stand_up".equals(b) || "glance".equals(b);
        }

        private static String playing(AnimationController<?> c) {
            return c == null || c.getCurrentAnimation() == null ? null : c.getCurrentAnimation().animation().name();
        }
    }
}
