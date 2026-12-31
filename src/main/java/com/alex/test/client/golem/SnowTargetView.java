package com.alex.test.client.golem;

import com.alex.test.client.IrisShadowPass;
import com.alex.test.network.SnowTargetPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Draws the target of a snowball contest, Minecraft's own target block: it comes and goes with a puff, and rocks back when it is hit. */
public final class SnowTargetView {

    /** Ticks: nothing heard for so long and it is gone; how long it rocks. */
    private static final int HEARD_WITHIN = 100, ROCKS = 14;
    private static final double SEEN_WITHIN = 96;
    private static final Map<UUID, Target> TARGETS = new HashMap<>();

    private static final class Target {
        SnowTargetPayload said;
        long at, hitAt = Long.MIN_VALUE / 2;
    }

    private SnowTargetView() {}

    public static void apply(SnowTargetPayload said) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (said.over()) {
            if (TARGETS.remove(said.id()) != null) puff(level, said.at());
            return;
        }
        Target target = TARGETS.get(said.id());
        if (target == null) {
            TARGETS.put(said.id(), target = new Target());
            puff(level, said.at());
        } else if (said.hits() > target.said.hits()) target.hitAt = level.getGameTime();
        target.said = said;
        target.at = level.getGameTime();
    }

    private static void puff(ClientLevel level, Vec3 at) {
        for (int i = 0; i < 12; i++) level.addParticle(ParticleTypes.POOF, at.x + level.random.nextDouble() - 0.5, at.y + level.random.nextDouble(), at.z + level.random.nextDouble() - 0.5, 0, 0.02, 0);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        TARGETS.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) TARGETS.clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || TARGETS.isEmpty() || IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        long now = level.getGameTime();
        TARGETS.values().removeIf(target -> now < target.at - 20 || now - target.at > HEARD_WITHIN);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        boolean drawn = false;
        for (Target target : TARGETS.values()) {
            Vec3 at = target.said.at();
            if (camera.distanceToSqr(at) > SEEN_WITHIN * SEEN_WITHIN || !event.getFrustum().isVisible(new AABB(at, at).inflate(1.2))) continue;
            double since = now - target.hitAt + partial;
            float rock = since < 0 || since > ROCKS ? 0 : (float) (9 * Math.sin(since / ROCKS * Math.PI * 3) * (1 - since / ROCKS));
            PoseStack poses = event.getPoseStack();
            poses.pushPose();
            poses.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            poses.mulPose(Axis.YP.rotationDegrees(-target.said.yaw()));
            // Over its back edge, then over its front one.
            float edge = rock > 0 ? -0.5F : 0.5F;
            poses.translate(0, 0, edge);
            poses.mulPose(Axis.XP.rotationDegrees(-rock));
            poses.translate(-0.5, 0, -0.5 - edge);
            minecraft.getBlockRenderer().renderSingleBlock(Blocks.TARGET.defaultBlockState(), poses, buffers, LevelRenderer.getLightColor(level, BlockPos.containing(at.x, at.y + 0.5, at.z)), OverlayTexture.NO_OVERLAY);
            poses.popPose();
            drawn = true;
        }
        if (drawn) {
            buffers.endBatch(Sheets.solidBlockSheet());
            buffers.endBatch(Sheets.cutoutBlockSheet());
        }
    }
}
