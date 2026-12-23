package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.MerchantFigure;
import com.alex.test.entity.merchant.MerchantTalk;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A deal's good on its way from the Tradesman's fist to the merchant's hand, and the emerald on its way back: over in an
 * arc, once head over heels, from where it last was to where the other one's hand is now. While the two are drawn
 * ({@link CookProps}, {@link MerchantHeldGoodLayer}) their hands are noted here as points in the world, never as bones:
 * those are shared between figures. After all entities what is in the air is drawn. {@link DealFlight} decides.
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT)
public final class TradeFlight {

    /** A picture (and the emerald) is 16 px wide at size 1, a block too: 8 and 6 px, as in both their hands. */
    static final float FLAT = 8 / 16f, BLOCK = 6 / 16f;
    /** A flat thing stands across the merchant's hand like this, or it would be a line from the side. */
    static final float FLAT_TURN = 65f;
    /** Blocks from a figure to its hand; further off it is being drawn in a window, not in the world. */
    private static final double REACH_SQ = 9.0;

    private static final ItemStack PAY = new ItemStack(Items.EMERALD);

    private static final class Deal extends DealFlight {
        LivingEntity merchant;
        ItemStack thing = ItemStack.EMPTY;
        boolean block;
        /** A tool in the merchant's hand: how far along it he has it, and how it is turned ({@link HandleGrip}); 0 for the rest. */
        float along, lean;

        Deal(int seller) { super(seller); }
    }

    /** The deals drawn lately; nearly always none. */
    private static final List<Deal> DEALS = new ArrayList<>();

    private static final Vector3f POINT = new Vector3f();
    private static final Quaternionf TURN = new Quaternionf(), TO = new Quaternionf();
    private static final double[] AT = new double[3];

    private TradeFlight() {}

    /** The merchant's side of the deal this move is; null for every other move. */
    @Nullable
    static MerchantTalk deal(VillagerAnimationState state) {
        return state == VillagerAnimationState.TRADE_DEAL ? MerchantTalk.AGREE
                : state == VillagerAnimationState.TRADE_DEAL_SHORT ? MerchantTalk.AGREE_SHORT : null;
    }

    /** The deal of the Tradesman with this entity id, if it is known. */
    @Nullable
    static DealFlight of(int seller) {
        for (int i = 0; i < DEALS.size(); i++) if (DEALS.get(i).seller == seller) return DEALS.get(i);
        return null;
    }

    private static Deal ofOrNew(int seller) {
        if (of(seller) instanceof Deal known) return known;
        Deal deal = new Deal(seller);
        DEALS.add(deal);
        return deal;
    }

    /**
     * The Tradesman is being drawn. {@code root}: his root frame; {@code good}: his good as it is in his fist now;
     * {@code emerald}: the emerald as it would be in it now.
     */
    static void seller(Matrix4f root, NpcEntity seller, MerchantTalk deal, float seconds, CookPropTracks.Placed good,
                       CookPropTracks.Placed emerald) {
        if (IrisShadowPass.active() || !inWorld(root.transformPosition(emerald.position, POINT), seller)) return;
        Deal known = ofOrNew(seller.getId());
        put(root, emerald, known.fist);
        put(root, good, known.good);
        known.seller(VillagerFrameStats.frame(), deal, seconds);
    }

    /**
     * The merchant is being drawn. {@code palm}: the middle of the thing on his open hand, unturned, at size 1; {@code along},
     * {@code lean}: a tool is moved so far up from there (blocks) and turned so in its plane, 0 for everything else.
     */
    static void merchant(Matrix4f palm, LivingEntity figure, MerchantFigure merchant, MerchantTalk deal, float seconds, boolean block,
                         float along, float lean) {
        int seller = merchant.talkPartnerId();
        if (seller == 0 || IrisShadowPass.active() || !inWorld(palm.getTranslation(POINT), figure)) return;
        Deal known = ofOrNew(seller);
        known.merchant = figure;
        known.thing = merchant.talkGood();
        known.block = block;
        known.along = along;
        known.lean = lean;
        put(palm, POINT, TURN.identity(), 1f, known.palm);
        known.merchant(VillagerFrameStats.frame(), merchant.kind(), deal, seconds);
    }

    private static boolean inWorld(Vector3f fromCamera, LivingEntity figure) {
        Vec3 camera = camera();
        Vector3f at = ViewFrame.toWorld(new Vector3f(fromCamera));
        return figure.distanceToSqr(camera.x + at.x, camera.y + at.y, camera.z + at.z) < REACH_SQ;
    }

    private static void put(Matrix4f root, CookPropTracks.Placed placed, DealFlight.Spot into) {
        put(root, root.transformPosition(placed.position, POINT), TURN.set(placed.turn), placed.size, into);
    }

    /** {@code frame}: whose directions and size {@code turn} and {@code size} are in; {@code fromCamera}: the place. */
    private static void put(Matrix4f frame, Vector3f fromCamera, Quaternionf turn, float size, DealFlight.Spot into) {
        Vec3 camera = camera();
        Vector3f at = ViewFrame.toWorld(new Vector3f(fromCamera));
        into.x = camera.x + at.x;
        into.y = camera.y + at.y;
        into.z = camera.z + at.z;
        ViewFrame.turnInWorld(frame, TO).mul(turn);
        into.turnX = TO.x;
        into.turnY = TO.y;
        into.turnZ = TO.z;
        into.turnW = TO.w;
        into.size = size * (float) Math.sqrt(frame.m10() * frame.m10() + frame.m11() * frame.m11() + frame.m12() * frame.m12());
    }

    private static Vec3 camera() { return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(); }

    // =========================================================================
    // In the air
    // =========================================================================

    /** Late in its stage: the villagers ({@link CrowdBatching}) are sent first, so nothing see-through in the air hides one. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void afterEntities(RenderLevelStageEvent event) {
        if (DEALS.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShadowPass.active()) return;
        int frame = VillagerFrameStats.frame();
        for (int i = DEALS.size() - 1; i >= 0; i--) {
            Deal deal = DEALS.get(i);
            float good = deal.goodInAir(frame), emerald = deal.emeraldInAir(frame);
            if (good >= 0f) draw(event, deal, deal.thing, good, true, deal.block);
            if (emerald >= 0f) draw(event, deal, PAY, emerald, false, false);
            deal.close(frame);
            if (deal.forgotten(frame)) DEALS.remove(i);
        }
    }

    /** {@code over}: how far over it is; {@code there}: to the merchant, or back. */
    private static void draw(RenderLevelStageEvent event, Deal deal, ItemStack thing, float over, boolean there, boolean block) {
        LivingEntity merchant = deal.merchant;
        if (merchant == null || thing.isEmpty()) return;
        DealFlight.Spot from = there ? deal.goodFrom : deal.emeraldFrom, to = there ? deal.palm : deal.fist;
        DealFlight.between(from, to, over, there ? DealFlight.GOOD_RISE : DealFlight.EMERALD_RISE, AT);
        turnOf(to, there, block, TO);
        if (there && deal.lean != 0f) {         // a tool: its handle comes into his hand
            TO.transform(POINT.set(0f, deal.along * to.size * over, 0f));
            AT[0] += POINT.x;
            AT[1] += POINT.y;
            AT[2] += POINT.z;
            TO.rotateZ(deal.lean);
        }
        turnOf(from, !there, false, TURN).slerp(TO, over);
        float onPalm = block ? BLOCK : FLAT, size = there ? from.size + (to.size * onPalm - from.size) * over
                : from.size * onPalm + (to.size - from.size * onPalm) * over;
        float x = (float) (to.x - from.x), z = (float) (to.z - from.z), far = (float) Math.sqrt(x * x + z * z);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(AT[0] - camera.x, AT[1] - camera.y, AT[2] - camera.z);
        if (far > 1e-3f) pose.mulPose(new Quaternionf().rotationAxis((float) (2 * Math.PI) * over, z / far, 0f, -x / far));     // forward over
        pose.mulPose(TURN);
        pose.scale(size, size, size);
        // The game's own buffers, as for the things in their hands: whatever shimmer another mod has put in is known there.
        // Items and shimmer stay in them until the game sends them, later this frame; the crowd's villagers are not in them.
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        CookProps.drawItem(pose, thing, merchant, buffers,
                LevelRenderer.getLightColor(merchant.level(), BlockPos.containing(AT[0], AT[1], AT[2])), OverlayTexture.NO_OVERLAY);
        pose.popPose();
        buffers.endLastBatch();         // the few that go through the shared buffer (a decorated pot)
    }

    private static Quaternionf turnOf(DealFlight.Spot spot, boolean onPalm, boolean block, Quaternionf into) {
        into.set(spot.turnX, spot.turnY, spot.turnZ, spot.turnW);
        return onPalm && !block ? into.mul(Axis.YP.rotationDegrees(FLAT_TURN)) : into;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) DEALS.clear();
    }
}
