package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.HeadLook;
import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantFigure;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantShow;
import com.alex.test.entity.merchant.StallRoutine;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.base.RenderPassInfo;

/**
 * A merchant's model ({@code geckolib/models/entity/<model>.geo.json}, its texture and clips), by his kind: one model
 * for the test figures and the real merchant alike. GeckoLib's own head turning is off: it would replace the head's
 * keyed turn. Here the look at the player is added on top of the clip's head, eased out while he acts (a beat, unpack,
 * pack-up, a night clip, an answer to a seller: the clip's head wins) and back in after ({@link HeadLook}). The
 * {@code x_} pieces (flat rugs, open lids, item spots, the watch) draw only as {@link MerchantShow} says, every draw.
 *
 * <p>1.21.11 (GeckoLib 5): a draw is made from a render state with no entity at hand, so the merchant goes into it
 * ({@link #FIGURE}); the head and the pieces are set per draw in {@link #adjustModelBonesForRender}, which his
 * renderer hands on (GeckoLib 5 asks the renderer, 1.21.1 ran the model's {@code setCustomAnimations}).
 */
public final class MerchantGeoModel<T extends LivingEntity & GeoEntity & MerchantFigure> extends GeoModel<T> {

    /** The merchant a render state was made from; read back while drawing in the same frame, on the render thread. */
    static final DataTicket<LivingEntity> FIGURE = DataTicket.create("towntopia_merchant", LivingEntity.class);

    private static Identifier at(String path) {
        return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    /** The merchant of this render state, or null when nobody put one in. */
    @SuppressWarnings("unchecked")
    static <M extends LivingEntity> M figure(GeoRenderState renderState) {
        return (M) renderState.getGeckolibData(FIGURE);
    }

    @Override
    public void addAdditionalStateData(T animatable, @javax.annotation.Nullable Object relatedObject, GeoRenderState renderState) {
        renderState.addGeckolibData(FIGURE, animatable);
    }

    /** His kind; the Mini's files for a render state without a merchant (never drawn, but GeckoLib wants an answer). */
    private static MerchantKind kind(GeoRenderState renderState) {
        return renderState.getGeckolibData(FIGURE) instanceof MerchantFigure m ? m.kind() : MerchantKind.MINI;
    }

    @Override
    public Identifier getModelResource(GeoRenderState renderState) {
        return at("entity/" + kind(renderState).model());
    }

    @Override
    public Identifier getTextureResource(GeoRenderState renderState) {
        return at("textures/entity/" + kind(renderState).model() + ".png");
    }

    @Override
    public Identifier getAnimationResource(T m) {
        return at("entity/" + m.kind().model());
    }

    /**
     * The head's look and the shown pieces of this draw. Called by the merchant renderers from their own
     * {@code adjustModelBonesForRender}, after the clips have posed the model.
     */
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        LivingEntityRenderState state = renderPassInfo.renderState();
        T m = figure(state);
        if (m == null) return;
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
        for (GeoBone bone : renderPassInfo.model().boneLookup().get().values()) {
            boolean hidden = packDown ? !MerchantShow.visible(bone.name(), StallRoutine.Phase.TRADING, null, m.kind(), null)
                    : !MerchantShow.visible(bone.name(), phase, beat, m.kind(), m.layout());
            // with everything under it, as GeckoLib 4's setHidden did (GeckoLib 5's skipRender is the bone's own cubes only)
            if (hidden) snapshots.get(bone).skipRender(true).skipChildrenRender(true);
        }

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
        // on top of the clip's head: a snapshot holds the clip's part of the turn
        snapshots.ifPresent("head", head -> head
                .setRotX(head.getRotX() + w * GeoCompat.headPitch(state) * Mth.DEG_TO_RAD)
                .setRotY(head.getRotY() + w * GeoCompat.netHeadYaw(state) * Mth.DEG_TO_RAD));
    }
}
