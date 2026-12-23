package com.alex.test.client;

import com.alex.test.entity.peddler.NightPeddlerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractSkullBlock;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.List;

/**
 * The Night Peddler's real wares on his blanket (docs/features/visitors/2026-12-21-night-peddler-wares-crow-letter.md):
 * one of each he still has ({@link NightPeddlerEntity#shownWare}), a sold-out spot bare. They replace the painted bottle, book
 * and skull of his model, whose boxes {@code NightPeddlerRenderer.Model} hides; those bones stay, because his clips pop them
 * out and pack them up by scale, and each ware here borrows the scale of one of them.
 *
 * <p>Drawn in the blanket bone's own frame (GeckoLib has already moved and scaled it, unrolling included), so places are
 * plain model px. GeckoLib turns the file's x round: file x 8 (his left) is drawn at -8/16.
 */
public final class PeddlerBlanketLayer extends GeoRenderLayer<NightPeddlerEntity> {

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

    public PeddlerBlanketLayer(GeoRenderer<NightPeddlerEntity> renderer) {
        super(renderer);
    }

    @Override
    public void renderForBone(PoseStack pose, NightPeddlerEntity p, GeoBone bone, RenderType renderType, MultiBufferSource buffers,
                              VertexConsumer buffer, float partialTick, int light, int overlay) {
        if (!"blanket".equals(bone.getName()) || bone.getScaleX() < GONE || bone.getScaleZ() < GONE) return;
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
            Minecraft.getInstance().getItemRenderer().renderStatic(ware, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                    pose, buffers, p.level(), p.getId() + i);
            pose.popPose();
        }
        if (renderType != null) buffers.getBuffer(renderType);          // his own buffer again for the bones still to come
    }

    /**
     * From a spot on the cloth to where Minecraft's item frame view (FIXED) of {@code ware} sits right on it. That view looks
     * toward the customer (-z): a quarter turn lays it down face up, its top toward him, upright to the customer.
     */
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
        for (GeoBone b : blanket.getChildBones()) if (b.getName().equals(child)) return b.getScaleX();
        return 0;
    }
}
