package com.alex.test.client;

import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerFall;
import com.alex.test.village.raid.toller.TollerGround;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashSet;
import java.util.Set;

/** The shadow of the Falling Bell: Minecraft's own shadow, laid over the blocks where it will come down, wider and darker until it does. */
@EventBusSubscriber(value = Dist.CLIENT)
final class TollerShadowSight {

    private static final RenderType SHADOW = RenderType.entityShadow(ResourceLocation.withDefaultNamespace("textures/misc/shadow.png"));
    /** The picture fades out towards its edge: so much wider than what the bell meets, its dark part ends there. */
    private static final double FADES = 1.25;

    private static final Set<Toller> THROWN = new HashSet<>();

    private TollerShadowSight() {}

    /** He has thrown it: from now on, until it is down. */
    static void watch(Toller toller) {
        THROWN.add(toller);
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || THROWN.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        THROWN.removeIf(one -> one.isRemoved() || one.level() != mc.level || one.show().clip() != TollerClip.CHAIN_FALL);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 eye = event.getCamera().getPosition();
        for (Toller toller : THROWN) {
            Vec3 spot = toller.fallsAt();
            double time = toller.show().clipTime(toller.tickCount + event.getPartialTick().getGameTimeDeltaPartialTick(true)), dark = TollerFall.dark(time);
            if (spot == null || dark <= 0) continue;
            VertexConsumer to = buffers.getBuffer(SHADOW);
            TollerGround ground = new TollerGround(toller.level());
            // All of what it will meet, faintly, from the start; the bell's own shadow grows in it.
            disc(ground, spot, TollerFall.WIDE * FADES, 0.45 * Math.min(1, dark * 2), 0.012, eye, event.getPoseStack(), to);
            disc(ground, spot, 0.8 + (TollerFall.WIDE * 0.8 - 0.8) * dark, 0.9 * dark, 0.02, eye, event.getPoseStack(), to);
        }
        buffers.endBatch(SHADOW);
    }

    /** Snow is drawn a layer higher than one stands in it: the shadow lies on what is seen. */
    private static double seen(TollerGround ground, int x, double top, int z) {
        BlockPos at = BlockPos.containing(x + 0.5, top + 0.01, z + 0.5);
        BlockState state = ground.level().getBlockState(at);
        return state.getBlock() instanceof SnowLayerBlock ? Math.max(top, at.getY() + state.getValue(SnowLayerBlock.LAYERS) / 8.0) : top;
    }

    /** Leaving the world in the middle of a fall: nothing of it is kept. */
    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        THROWN.clear();
    }

    private static void disc(TollerGround ground, Vec3 spot, double wide, double dark, double over, Vec3 eye, PoseStack pose, VertexConsumer to) {
        int color = Mth.clamp((int) (dark * 255), 0, 255) << 24 | 0xFFFFFF;
        for (int x = Mth.floor(spot.x - wide); x <= Mth.floor(spot.x + wide); x++) {
            for (int z = Mth.floor(spot.z - wide); z <= Mth.floor(spot.z + wide); z++) {
                double top = ground.floor(x + 0.5, z + 0.5, spot.y, 2.2);
                if (Double.isNaN(top)) continue;
                double x0 = Math.max(x, spot.x - wide), x1 = Math.min(x + 1, spot.x + wide), z0 = Math.max(z, spot.z - wide), z1 = Math.min(z + 1, spot.z + wide);
                float y = (float) (seen(ground, x, top, z) + over - eye.y);
                double[][] corners = {{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}};
                for (double[] at : corners) {
                    to.addVertex(pose.last(), (float) (at[0] - eye.x), y, (float) (at[1] - eye.z)).setColor(color)
                            .setUv((float) ((at[0] - spot.x) / wide / 2 + 0.5), (float) ((at[1] - spot.z) / wide / 2 + 0.5))
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 1, 0);
                }
            }
        }
    }
}
