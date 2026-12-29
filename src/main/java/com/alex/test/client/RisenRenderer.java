package com.alex.test.client;

import com.alex.test.village.raid.toller.Risen;
import com.alex.test.village.raid.toller.RisenClip;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;

/** Draws a Risen ({@link RisenModel}): Minecraft's own axe or crossbow in its hand as a player holds it, and its eyes bright at night. */
public final class RisenRenderer extends GeoEntityRenderer<Risen> {

    private static final float SHADOW = 0.5F;

    public RisenRenderer(EntityRendererProvider.Context context) {
        super(context, new RisenModel());
        shadowRadius = SHADOW;
        addRenderLayer(new SafeGlowLayer<>(this));
        addRenderLayer(new BlockAndItemGeoLayer<>(this) {
            @Nullable
            @Override
            protected ItemStack getStackForBone(GeoBone bone, Risen risen) {
                return bone.getName().equals("right_item") ? risen.getMainHandItem() : null;
            }

            @Override
            protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, Risen risen) {
                return ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            }

            @Override
            protected void renderStackForBone(PoseStack pose, GeoBone bone, ItemStack stack, Risen risen, MultiBufferSource buffers, float partialTick, int light, int overlay) {
                pose.pushPose();
                // The bone turns about the grip; from there to where Minecraft starts a held item.
                pose.translate(0, -1.2F / 16, HeldItemGeoLayer.PLAYER_HAND_Z / 16);
                pose.mulPose(HeldItemGeoLayer.PLAYER_HAND);
                super.renderStackForBone(pose, bone, stack, risen, buffers, partialTick, light, overlay);
                pose.popPose();
            }
        });
    }

    /** It falls to pieces by its own clip. */
    @Override
    protected float getDeathMaxRotation(Risen risen) {
        return 0;
    }

    /** Red for the moment it is struck, not for all the time it falls apart. */
    @Override
    public int getPackedOverlay(Risen risen, float u, float partialTick) {
        return OverlayTexture.pack(OverlayTexture.u(u), OverlayTexture.v(risen.hurtTime > 0));
    }

    /** None while it is in the ground, and it goes with what falls apart. */
    @Override
    protected float getShadowRadius(Risen risen) {
        RisenClip clip = risen.clip();
        float time = risen.shownTime(), much = clip.isClimb() ? (time - 20) / 22 : clip == RisenClip.SINK ? 1 - time / 30 : clip.isEnd() ? 1 - (time - 38) / 14 : 1;
        return SHADOW * Math.max(0, Math.min(1, much));
    }
}
