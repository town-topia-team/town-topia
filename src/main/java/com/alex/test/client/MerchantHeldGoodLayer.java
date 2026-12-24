package com.alex.test.client;

import com.alex.test.entity.merchant.DealHand;
import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantFigure;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/**
 * The good a merchant holds a moment (the Tradesman's sale: {@code NpcEntity.holdDisplayItem} puts it in his main hand)
 * drawn in his free left hand: his right holds the cane. The left forearm bone {@code bone} turns at the elbow (y 18);
 * his fist is 6 px below it.
 *
 * <p>Trap (12-21): GeckoLib 4's {@code BlockAndItemGeoLayer.renderForBone} turned the stack by the bone's rotation, but
 * the renderer had already turned it (layers ran inside the bone's own frame). The forearm's bend was applied twice, so
 * with his arm held out the good swung up past the elbow to his shoulder. So only the move to the elbow was done there.
 * 1.21.11: a GeckoLib 5 per-bone draw starts at the elbow with the forearm's turn in it, so nothing is done first.
 * The hand placement copies vanilla's {@code ItemInHandLayer} (its y-down model frame is this one turned 180 about z,
 * so its x -90 / y 180 turn is a plain x -90 here, and its offsets carry over unchanged).
 *
 * <p>In a deal that is acted out nothing is in his main hand: there {@link DealHand} says what he has, by the seconds
 * of both clips, and {@link TradeFlight} draws what is on its way between the two.
 */
public final class MerchantHeldGoodLayer<T extends LivingEntity & GeoAnimatable> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    static final String LEFT_FOREARM = "bone";

    /** Whose hand a render state shows (GeckoLib 5 draws from the state, with no entity at hand). */
    private static final DataTicket<LivingEntity> HOLDER = DataTicket.create("towntopia_merchant_hand", LivingEntity.class);

    /**
     * How Minecraft lays the good in his hand. 1.21.1 asked for the left hand's way and GeckoLib 4 never had it
     * mirrored, which for every item without a left-hand way of its own (flat goods, blocks) was the right hand's way
     * as it is. 1.21.11 mirrors a left-hand way by itself, so the right hand's is asked for: the same picture.
     */
    // An item with a left-hand way of its own (tools, swords: item/handheld) came out turned over on 1.21.1
    // (its left-hand entry unmirrored); 1.21.11 cannot draw that, here it lies as a player holds it.
    private static final ItemDisplayContext HELD_AS = ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;

    /** Pixels from the middle of his fist to the middle of the thing on his palm; the Large has bigger hands. */
    private static final float ON_PALM = 4.5f, ON_LARGE_PALM = 5f;
    private static final float[] HOLD = new float[4];

    public MerchantHeldGoodLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    @Override
    public void addRenderData(T animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState, float partialTick) {
        renderState.addGeckolibData(HOLDER, animatable);
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        @SuppressWarnings("unchecked")
        T animatable = (T) renderPassInfo.renderState().getGeckolibData(HOLDER);
        GeoBone forearm = animatable == null ? null : GeoCompat.bone(renderPassInfo.model(), LEFT_FOREARM);
        if (forearm == null) return;
        consumer.accept(forearm, (pass, bone, renderTasks) -> {
            if (!MerchantStockLayer.shows(bone)) return;
            PoseStack pose = pass.poseStack();      // at the elbow; the frame already carries the forearm's turn
            if (submitDeal(pose, renderTasks, animatable, pass.cameraState().initialized, pass.packedLight(),
                    pass.packedOverlay())) return;
            ItemStack held = animatable.getMainHandItem();
            if (held.isEmpty()) return;
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            // vanilla's left hand offsets: 1 px sideways, 2 px forward, down to the end of the arm (his fist, 6 px)
            pose.translate(-1 / 16F, 2 / 16F, -6 / 16F);
            GeoCompat.submitItem(pose, renderTasks, animatable, held, HELD_AS, pass.packedLight(), pass.packedOverlay());
            pose.popPose();
        });
    }

    /**
     * His side of a deal that is acted out. False when he is not in one: then his main hand is drawn.
     * {@code inWorld}: drawn in the world, not in a screen's picture (only there the frame is told from the camera).
     */
    private boolean submitDeal(PoseStack pose, SubmitNodeCollector renderTasks, T animatable, boolean inWorld, int light,
                               int overlay) {
        if (!(animatable instanceof MerchantFigure merchant) || merchant.talkGood().isEmpty()) return false;
        var body = animatable.getAnimatableInstanceCache().getManagerForId(animatable.getId()).getAnimationControllers()
                .get(MerchantAnimator.BODY);
        MerchantTalk talk = body instanceof MerchantAnimator<?> animator ? animator.talkNow() : null;
        if (talk == null || !talk.takesGood()) return false;
        float seconds = ((MerchantAnimator<?>) body).talkSeconds();
        pose.pushPose();
        float onPalm = merchant.kind() == MerchantKind.LARGE ? ON_LARGE_PALM : ON_PALM;
        pose.translate(0f, -6 / 16f, -onPalm / 16f);
        pose.mulPose(Axis.XP.rotationDegrees(-90));         // upright on the palm as he holds it out
        // a block or a flat picture: asked as CookProps asks it of the Tradesman's good, so both hands say the same
        boolean block = CookProps.ask(merchant.talkGood(), ItemDisplayContext.NONE, animatable, null).hasBody();
        boolean tool = !block && CookProps.hasHandle(merchant.talkGood(), animatable);     // by its handle, as in the Tradesman's fist
        if (tool) HandleGrip.hold(0f, -onPalm / TradeFlight.FLAT, 0f, HOLD);
        float along = tool ? HOLD[1] * TradeFlight.FLAT / 16f : 0f, lean = tool ? HOLD[3] : 0f;
        if (inWorld) TradeFlight.merchant(pose.last().pose(), animatable, merchant, talk, seconds, block, along, lean);      // also while his hand is empty
        DealFlight deal = TradeFlight.of(merchant.talkPartnerId());
        int frame = VillagerFrameStats.frame();
        MerchantKind kind = merchant.kind();
        float good = deal == null ? DealHand.good(kind, talk, seconds, seconds, false) : deal.goodInPalm(frame, kind, talk, seconds);
        if (good > 0f || (deal == null ? DealHand.emerald(kind, talk, seconds, seconds, false) : deal.emeraldInPalm(frame, kind, talk, seconds))) {
            boolean flat = good <= 0f || !block;
            float size = good <= 0f ? TradeFlight.FLAT : good * (block ? TradeFlight.BLOCK : TradeFlight.FLAT);
            if (flat) pose.mulPose(Axis.YP.rotationDegrees(TradeFlight.FLAT_TURN));
            if (tool && good > 0f) {
                pose.translate(0f, along, 0f);
                pose.mulPose(Axis.ZP.rotation(lean));
            }
            pose.scale(size, size, size);
            CookProps.drawItem(pose, good > 0f ? merchant.talkGood() : DisplayStacks.of(Items.EMERALD), animatable, renderTasks,
                    light, overlay);
        }
        pose.popPose();
        return true;
    }
}
