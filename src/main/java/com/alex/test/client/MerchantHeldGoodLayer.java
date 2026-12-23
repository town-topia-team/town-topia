package com.alex.test.client;

import com.alex.test.entity.merchant.DealHand;
import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantFigure;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;
import software.bernie.geckolib.util.RenderUtils;

/**
 * The good a merchant holds a moment (the Tradesman's sale: {@code NpcEntity.holdDisplayItem} puts it in his main hand)
 * drawn in his free left hand: his right holds the cane. The left forearm bone {@code bone} turns at the elbow (y 18);
 * his fist is 6 px below it.
 *
 * <p>Trap (12-21): GeckoLib's {@link BlockAndItemGeoLayer#renderForBone} turns the stack by the bone's rotation, but the
 * renderer has already turned it (layers run inside the bone's own frame). The forearm's bend was applied twice, so
 * with his arm held out the good swung up past the elbow to his shoulder. Here only the move to the elbow is done.
 * The hand placement copies vanilla's {@code ItemInHandLayer} (its y-down model frame is this one turned 180 about z,
 * so its x -90 / y 180 turn is a plain x -90 here, and its offsets carry over unchanged).
 *
 * <p>In a deal that is acted out nothing is in his main hand: there {@link DealHand} says what he has, by the seconds
 * of both clips, and {@link TradeFlight} draws what is on its way between the two.
 */
public final class MerchantHeldGoodLayer<T extends LivingEntity & GeoAnimatable> extends BlockAndItemGeoLayer<T> {

    static final String LEFT_FOREARM = "bone";

    private static final ItemStack PAY = new ItemStack(Items.EMERALD);

    /** Pixels from the middle of his fist to the middle of the thing on his palm; the Large has bigger hands. */
    private static final float ON_PALM = 4.5f, ON_LARGE_PALM = 5f;
    private static final float[] HOLD = new float[4];

    public MerchantHeldGoodLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Override
    protected ItemStack getStackForBone(GeoBone bone, T animatable) {
        if (!LEFT_FOREARM.equals(bone.getName()) || bone.isHidden()) return null;
        ItemStack held = animatable.getMainHandItem();
        return held.isEmpty() ? null : held;
    }

    @Override
    protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, T animatable) {
        return ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }

    @Override
    public void renderForBone(PoseStack pose, T animatable, GeoBone bone, RenderType renderType, MultiBufferSource buffers,
                              VertexConsumer buffer, float partialTick, int light, int overlay) {
        if (LEFT_FOREARM.equals(bone.getName()) && !bone.isHidden()
                && renderDeal(pose, animatable, bone, buffers, light, overlay)) return;
        ItemStack stack = getStackForBone(bone, animatable);
        if (stack == null) return;
        pose.pushPose();
        RenderUtils.translateToPivotPoint(pose, bone);       // the elbow; the frame already carries the forearm's turn
        renderStackForBone(pose, bone, stack, animatable, buffers, partialTick, light, overlay);
        pose.popPose();
    }

    /** His side of a deal that is acted out. False when he is not in one: then his main hand is drawn. */
    private boolean renderDeal(PoseStack pose, T animatable, GeoBone forearm, MultiBufferSource buffers, int light, int overlay) {
        if (!(animatable instanceof MerchantFigure merchant) || merchant.talkGood().isEmpty()) return false;
        var body = animatable.getAnimatableInstanceCache().getManagerForId(animatable.getId()).getAnimationControllers()
                .get(MerchantAnimator.BODY);
        MerchantTalk talk = body instanceof MerchantAnimator<?> animator ? animator.talkNow() : null;
        if (talk == null || !talk.takesGood()) return false;
        float seconds = ((MerchantAnimator<?>) body).talkSeconds();
        pose.pushPose();
        RenderUtils.translateToPivotPoint(pose, forearm);
        float onPalm = merchant.kind() == MerchantKind.LARGE ? ON_LARGE_PALM : ON_PALM;
        pose.translate(0f, -6 / 16f, -onPalm / 16f);
        pose.mulPose(Axis.XP.rotationDegrees(-90));         // upright on the palm as he holds it out
        boolean block = Minecraft.getInstance().getItemRenderer()
                .getModel(merchant.talkGood(), animatable.level(), null, animatable.getId()).isGui3d();
        boolean tool = !block && CookProps.hasHandle(merchant.talkGood(), animatable);     // by its handle, as in the Tradesman's fist
        if (tool) HandleGrip.hold(0f, -onPalm / TradeFlight.FLAT, 0f, HOLD);
        float along = tool ? HOLD[1] * TradeFlight.FLAT / 16f : 0f, lean = tool ? HOLD[3] : 0f;
        TradeFlight.merchant(pose.last().pose(), animatable, merchant, talk, seconds, block, along, lean);      // also while his hand is empty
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
            CookProps.drawItem(pose, good > 0f ? merchant.talkGood() : PAY, animatable, buffers, light, overlay);
        }
        pose.popPose();
        return true;
    }

    @Override
    protected void renderStackForBone(PoseStack pose, GeoBone bone, ItemStack stack, T animatable,
                                      MultiBufferSource buffers, float partialTick, int light, int overlay) {
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        // vanilla's left hand offsets: 1 px sideways, 2 px forward, down to the end of the arm (his fist, 6 px)
        pose.translate(-1 / 16F, 2 / 16F, -6 / 16F);
        super.renderStackForBone(pose, bone, stack, animatable, buffers, partialTick, light, overlay);
    }
}
