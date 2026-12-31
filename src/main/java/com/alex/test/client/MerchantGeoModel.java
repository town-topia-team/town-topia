package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.HeadLook;
import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantFigure;
import com.alex.test.entity.merchant.MerchantShow;
import com.alex.test.entity.merchant.StallRoutine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

/**
 * A merchant's model ({@code geo/entity/<model>.geo.json}, its texture and clips), by his kind: one model for the test
 * figures and the real merchant alike. GeckoLib's own head turning is off: it would replace the head's keyed turn.
 * Here the look at the player ({@link com.alex.test.entity.merchant.MerchantGaze}) is added on top of the clip's head, eased out while he acts (a beat, unpack, pack-up,
 * a night clip, an answer to a seller: the clip's head wins) and back in after ({@link HeadLook}). The {@code x_}
 * pieces (flat rugs, open lids, item spots, the watch) draw only as {@link MerchantShow} says, every render: models
 * of one geo share their bones.
 */
public final class MerchantGeoModel<T extends LivingEntity & GeoEntity & MerchantFigure> extends GeoModel<T> {

    private static ResourceLocation at(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    @Override
    public ResourceLocation getModelResource(T m) {
        return at("geo/entity/" + m.kind().model() + ".geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(T m) {
        return at("textures/entity/" + m.kind().model() + ".png");
    }

    @Override
    public ResourceLocation getAnimationResource(T m) {
        return at("animations/entity/" + m.kind().model() + ".animation.json");
    }

    /** Posed on every draw: his stall display shares these bones ({@link SharedRigPosing}). */
    @Override
    public void handleAnimations(T m, long instanceId, AnimationState<T> state, float partialTick) {
        SharedRigPosing.alwaysPose(this);
        super.handleAnimations(m, instanceId, state, partialTick);
    }

    @Override
    public void setCustomAnimations(T m, long instanceId, AnimationState<T> state) {
        var manager = m.getAnimatableInstanceCache().getManagerForId(m.getId());
        String beat = null;
        boolean answering = false;
        if (manager != null) {
            answering = MerchantAnimator.answering(manager.getAnimationControllers().get(MerchantAnimator.BODY));
            beat = MerchantAnimator.playingBeat(manager.getAnimationControllers().get(MerchantAnimator.BEAT));
            if (beat == null) beat = MerchantAnimator.playingBeat(manager.getAnimationControllers().get(MerchantAnimator.BODY));
        }
        StallRoutine.Phase phase = m.phase();
        // lying in a guest bed his pack is set down (plan part C): shown as while his goods are out with nothing staying on him
        boolean packDown = "night_lie".equals(m.restClip());
        for (GeoBone bone : getAnimationProcessor().getRegisteredBones()) {
            bone.setHidden(packDown ? !MerchantShow.visible(bone.getName(), StallRoutine.Phase.TRADING, null, m.kind(), null)
                    : !MerchantShow.visible(bone.getName(), phase, beat, m.kind(), m.layout()));
        }

        // his eyes shut under a lid coming down, as the villagers' do
        Eyelids.apply(getAnimationProcessor().getBone(Eyelids.EYES));

        boolean acting = beat != null || answering || m.restClip() != null || switch (phase) {
            case UNPACK, PACK_UP, SIGN_UP, SIGN_DOWN -> true;   // the clip's head wins: he looks at his hands, his sign
            default -> false;
        };
        MerchantFigure.ActingClock clock = m.actingClock();
        if (acting != clock.acting) {
            clock.acting = acting;
            clock.since = m.tickCount;
        }
        float w = HeadLook.lookWeight(acting, clock.since < 0 ? -1 : m.tickCount - clock.since);
        GeoBone head = getAnimationProcessor().getBone("head");
        if (head == null) return;
        float partial = state.getPartialTick();                 // his own soft look, never Minecraft's number (it has no limit)
        head.setRotX(head.getRotX() + w * clock.gaze.pitch(partial) * Mth.DEG_TO_RAD);
        head.setRotY(head.getRotY() - w * clock.gaze.yaw(partial) * Mth.DEG_TO_RAD);
    }
}
