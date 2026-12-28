package com.alex.test.client;

import com.alex.test.block.VillageBoardBlock;
import com.alex.test.block.VillageBoardBlockEntity;
import com.alex.test.block.ZalithPianoBlock;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * What hangs on the Village Board: up to three letters with their writer's seal, and the pinned job tokens on the pegs
 * below. The rest is the block's own model (tools/art/VillageBoard.java, same measures, and it paints the letters).
 */
public final class VillageBoardRenderer implements BlockEntityRenderer<VillageBoardBlockEntity> {
    private static final ResourceLocation LETTERS = ResourceLocation.fromNamespaceAndPath("towntopia", "textures/block/village_board_letters.png");
    /** The middle of the three columns, in pixels from the reader's right; the first hangs at the reader's left. */
    private static final float[] COLUMNS = {23.5F, 16F, 8.5F};
    private static final float[] TILTS = {-3F, 3F, 4F};
    private static final float[] MIDDLES = {25F, 24.4F, 25.1F};

    private final ItemRenderer items;

    public VillageBoardRenderer(BlockEntityRendererProvider.Context context) {
        items = context.getItemRenderer();
    }

    @Override
    public void render(VillageBoardBlockEntity board, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!VillageBoardBlock.isMain(board.getBlockState())) return;
        pose.pushPose();
        pose.translate(0.5F, 0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(180F - board.getBlockState().getValue(ZalithPianoBlock.FACING).toYRot()));
        pose.translate(-0.5F, 0F, -0.5F);
        pose.scale(1F / 16F, 1F / 16F, 1F / 16F);
        for (int i = 0; i < Math.min(3, board.letters().size()); i++) {
            Newcomer who = Newcomer.forJob(board.letters().get(i));
            if (who == null) continue;
            pose.pushPose();
            pose.translate(COLUMNS[i], MIDDLES[i], 7.5F - i * 0.1F);
            pose.mulPose(Axis.ZP.rotationDegrees(TILTS[i]));
            VertexConsumer out = buffers.getBuffer(RenderType.entityCutout(LETTERS));
            int high = i == 1 ? 10 : 11;
            sheet(pose, out, 3.5F, -3.5F, -high / 2F, high / 2F, 0F, i * 8, high, 7, 0xFFFFFFFF, light);
            sheet(pose, out, -0.5F, -2.5F, 1F - high / 2F, 3F - high / 2F, -0.05F, 24, 2, 2, who.seal(), light);
            pose.popPose();
        }
        for (int i = 0; i < Math.min(3, board.pins().size()); i++) {
            Profession job = Profession.byName(board.pins().get(i));
            if (job == Profession.NONE) continue;
            pose.pushPose();
            pose.translate(COLUMNS[i], 14.5F, 6.7F);
            pose.scale(6F, 6F, 6F);
            items.renderStatic(new ItemStack(VillagerJobManager.tokenItem(job)), ItemDisplayContext.FIXED, light, overlay, pose, buffers,
                    board.getLevel(), i);
            pose.popPose();
        }
        pose.popPose();
    }

    /** A piece of the letters' texture facing the reader (north); left and right as the reader sees them. */
    private static void sheet(PoseStack pose, VertexConsumer out, float left, float right, float low, float high, float z,
                              int u, int tall, int wide, int color, int light) {
        float u0 = u / 32F, u1 = (u + wide) / 32F, v1 = tall / 16F;
        corner(pose, out, left, low, z, u0, v1, color, light);
        corner(pose, out, right, low, z, u1, v1, color, light);
        corner(pose, out, right, high, z, u1, 0F, color, light);
        corner(pose, out, left, high, z, u0, 0F, color, light);
    }

    private static void corner(PoseStack pose, VertexConsumer out, float x, float y, float z, float u, float v, int color, int light) {
        out.addVertex(pose.last(), x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose.last(), 0F, 0F, -1F);
    }

    /** It hangs over four of the parts, and this belongs to one of them. */
    @Override
    public AABB getRenderBoundingBox(VillageBoardBlockEntity board) {
        return new AABB(board.getBlockPos()).inflate(1.0);
    }
}
