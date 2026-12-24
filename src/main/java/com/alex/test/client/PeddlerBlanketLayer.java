package com.alex.test.client;

import com.alex.test.entity.peddler.NightPeddlerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractSkullBlock;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * The Night Peddler's real wares on his blanket (docs/features/visitors/2026-12-21-night-peddler-wares-crow-letter.md):
 * one of each he still has ({@link NightPeddlerEntity#shownWare}), a sold-out spot bare. They replace the painted bottle, book
 * and skull of his model, whose boxes {@code NightPeddlerRenderer.Model} hides; those bones stay, because his clips pop them
 * out and pack them up by scale, and each ware here borrows the scale of one of them.
 *
 * <p>Drawn in the blanket bone's own frame (GeckoLib has already moved and scaled it, unrolling included), so places are
 * plain model px. GeckoLib turns the file's x round: file x 8 (his left) is drawn at -8/16.
 */
public final class PeddlerBlanketLayer extends GeoRenderLayer<NightPeddlerEntity, Void, LivingEntityRenderState> {

    /** One ware's place: the bone whose scale it follows, its middle on the cloth (file px), how far it lies askew (degrees). */
    private record Spot(String pops, float x, float z, float askew) {}

    /** Two loose rows on his right and middle; the lantern and the crow keep his left side ({@link PeddlerCrow}). */
    private static final List<Spot> SPOTS = List.of(
            new Spot("blanket_skull", -7.6F, -14.0F, 9F),
            new Spot("blanket_bottle", -7.0F, -23.2F, -7F),
            new Spot("blanket_book", 1.0F, -22.4F, 6F),
            new Spot("blanket_lantern", 0.6F, -14.2F, -10F));

    /** The cloth's top (file px), and a hair above it so nothing flickers in it. */
    private static final float CLOTH = 0.5F / 16F + 0.002F;
    /** Width of a flat ware; a skull is 8 px at size 1, the banner 14.7 px long at 1. */
    private static final float FLAT = 7F / 16F, SKULL = 0.68F, BANNER = 0.62F;
    /** Below this a bone counts as packed away. */
    private static final float GONE = 0.02F;

    public PeddlerBlanketLayer(GeoRenderer<NightPeddlerEntity, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        NightPeddlerEntity p = NightPeddlerRenderer.peddler(renderPassInfo);
        GeoBone blanket = GeoCompat.bone(renderPassInfo.model(), "blanket");
        if (p == null || blanket == null) return;
        consumer.accept(blanket, (pass, bone, renderTasks) -> {
            if (GeoCompat.scaleX(bone) < GONE || GeoCompat.scaleZ(bone) < GONE) return;
            PoseStack pose = pass.poseStack();
            bone.translateAwayFromPivotPoint(pose);                     // from the pivot, where GeckoLib 5 hands the frame, to the model's origin
            for (int i = 0; i < SPOTS.size(); i++) {
                ItemStack ware = p.shownWare(i);
                Spot spot = SPOTS.get(i);
                float grown = ware.isEmpty() ? 0 : scaleOf(bone, spot.pops());
                if (grown < GONE) continue;
                pose.pushPose();
                pose.translate(-spot.x() / 16F, CLOTH, spot.z() / 16F);
                pose.mulPose(Axis.YP.rotationDegrees(spot.askew()));
                pose.scale(grown, grown, grown);
                lay(pose, ware);
                // a state of its own for each: a submitted item keeps its parts until it is drawn later in the frame
                ItemStackRenderState item = new ItemStackRenderState();
                Minecraft.getInstance().getItemModelResolver().updateForTopItem(item, ware, ItemDisplayContext.FIXED, p.level(), null,
                        p.getId() + i);
                item.submit(pose, renderTasks, pass.packedLight(), OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
            }
        });
    }

    /**
     * From a spot on the cloth to where Minecraft's item frame view (FIXED) of {@code ware} sits right on it. That view looks
     * toward the customer (-z): a quarter turn lays it down face up, its top toward him, upright to the customer.
     */
    // The skull's and the banner's numbers were measured on 1.21.1's item frame view of them; 1.21.11 draws
    // both through its new item models. They still lie right (seen 12-24).
    private static void lay(PoseStack pose, ItemStack ware) {
        if (ware.getItem() instanceof BlockItem b && b.getBlock() instanceof AbstractSkullBlock) {
            pose.translate(0, SKULL / 4, 0);                            // stands: that view centres the half-block skull
            pose.scale(SKULL, SKULL, SKULL);
            return;
        }
        if (ware.getItem() instanceof BannerItem) {                     // lies on its pole, the cloth on top
            pose.translate(0, BANNER / 48, -BANNER * 5 / 24);           // half the pole's thickness; its middle on the spot
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(BANNER, BANNER, BANNER);
            return;
        }
        pose.translate(0, FLAT / 32, 0);                                // a flat item is 1/16 thick
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.scale(FLAT, FLAT, FLAT);
    }

    /** The scale his clip gives {@code child} now (0: no such bone). */
    private static float scaleOf(GeoBone blanket, String child) {
        for (GeoBone b : blanket.children()) if (b.name().equals(child)) return GeoCompat.scaleX(b);
        return 0;
    }
}
