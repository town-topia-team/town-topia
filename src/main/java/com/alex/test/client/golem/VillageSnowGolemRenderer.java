package com.alex.test.client.golem;

import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.SnowMove;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.SnowGolemModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.SnowGolemHeadLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Draws snow golems: Minecraft's shape, skin and pumpkin. A village's one gets its moves, what it throws, and a few bits of whose magic is in it. */
public final class VillageSnowGolemRenderer extends MobRenderer<SnowGolem, SnowGolemModel<SnowGolem>> {

    private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("textures/entity/snow_golem.png");

    public VillageSnowGolemRenderer(EntityRendererProvider.Context context) {
        super(context, new VillageSnowGolemModel(context.bakeLayer(ModelLayers.SNOW_GOLEM)), 0.5F);
        addLayer(new SnowGolemHeadLayer(this, context.getBlockRenderDispatcher(), context.getItemRenderer()));
        addLayer(new Things(this, context.getItemRenderer()));
    }

    @Override
    public ResourceLocation getTextureLocation(SnowGolem golem) {
        return SKIN;
    }

    @Override
    public void render(SnowGolem golem, float yaw, float partialTick, PoseStack poses, MultiBufferSource buffers, int light) {
        // A woken one reaches the client a moment before its blocks go.
        BlockPos in = BlockPos.containing(golem.getX(), golem.getY() + 0.5, golem.getZ());
        if (golem.tickCount <= 10 && golem.level().getBlockState(in).isSolidRender(golem.level(), in)) return;
        super.render(golem, yaw, partialTick, poses, buffers, light);
    }

    /** What it is about to throw, as big as in a player's hand, and the marks of a Druid's or a Mage's golem. */
    private static final class Things extends RenderLayer<SnowGolem, SnowGolemModel<SnowGolem>> {

        /** How big a player holds a flat thing and a block. */
        private static final float FLAT = 0.55F, BLOCK = 0.375F;
        private static final ItemStack BALL = new ItemStack(Items.SNOWBALL), ICE = new ItemStack(Items.ICE), BLUE_ICE = new ItemStack(Items.BLUE_ICE),
                STICK = new ItemStack(Items.STICK), BERRIES = new ItemStack(Items.SWEET_BERRIES);

        private final ItemRenderer items;

        Things(RenderLayerParent<SnowGolem, SnowGolemModel<SnowGolem>> parent, ItemRenderer items) {
            super(parent);
            this.items = items;
        }

        @Override
        public void render(PoseStack poses, MultiBufferSource buffers, int light, SnowGolem golem, float walked, float walks, float partialTick, float age, float headYaw, float headPitch) {
            SnowGolemStates.Seen seen = SnowGolemStates.of(golem);
            if (seen == null || golem.isInvisible() || !(getParentModel() instanceof VillageSnowGolemModel model)) return;
            int overlay = LivingEntityRenderer.getOverlayCoords(golem, 0);
            int holds = model.isPosed() ? SnowGolemPoses.holds(seen.move, seen.ticks(age)) : 0;
            if (holds > 0) {
                poses.pushPose();
                model.toHand(poses, holds == 1, holds == 3);
                boolean ice = seen.move == SnowMove.ICE;
                item(poses, buffers, light, overlay, golem, !ice ? BALL : seen.waker == GolemWaker.MAGE ? BLUE_ICE : ICE, ice ? BLOCK : FLAT);
                poses.popPose();
            }
            if (seen.waker == GolemWaker.DRUID) {
                mark(poses, buffers, light, overlay, golem, model, STICK, -3.6F, -10.6F, 1.5F, 0, -8, 0.34F);
                mark(poses, buffers, light, overlay, golem, model, STICK, 3.2F, -10.4F, 2.4F, 70, 62, 0.3F);
                mark(poses, buffers, light, overlay, golem, model, BERRIES, 2.9F, -7.4F, -4.7F, 0, 12, 0.24F);
                mark(poses, buffers, light, overlay, golem, model, BERRIES, 4.75F, -4.6F, 1.6F, 90, -10, 0.22F);
            } else if (seen.waker == GolemWaker.MAGE) {
                mark(poses, buffers, light, overlay, golem, model, BLUE_ICE, -3.7F, -9.4F, 1.8F, 24, 32, 0.17F);
                mark(poses, buffers, light, overlay, golem, model, BLUE_ICE, -2, -9.8F, 3.4F, 60, 14, 0.11F);
                mark(poses, buffers, light, overlay, golem, model, BLUE_ICE, 3.9F, -9, 2.6F, -18, -28, 0.14F);
                mark(poses, buffers, light, overlay, golem, model, BLUE_ICE, 4.6F, -4.4F, -1.2F, 12, -36, 0.09F);
            }
        }

        /** Stuck in the upper ball, so many pixels from its foot. */
        private void mark(PoseStack poses, MultiBufferSource buffers, int light, int overlay, SnowGolem golem, VillageSnowGolemModel model, ItemStack what,
                          float x, float y, float z, float turn, float tilt, float size) {
            poses.pushPose();
            model.upper().translateAndRotate(poses);
            poses.translate(x / 16, y / 16, z / 16);
            poses.mulPose(Axis.YP.rotationDegrees(turn));
            poses.mulPose(Axis.ZP.rotationDegrees(tilt));
            item(poses, buffers, light, overlay, golem, what, size);
            poses.popPose();
        }

        private void item(PoseStack poses, MultiBufferSource buffers, int light, int overlay, SnowGolem golem, ItemStack what, float size) {
            // Models are drawn upside down in here.
            poses.scale(size, -size, -size);
            items.renderStatic(golem, what, ItemDisplayContext.NONE, false, poses, buffers, golem.level(), light, overlay, golem.getId());
        }
    }
}
