package com.alex.test.client.golem;

import com.alex.test.client.IrisShadowPass;
import com.alex.test.network.SnowTrailPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws the snow a village's snow golem leaves behind: a pixel high, in Minecraft's snow texture, lit by the place it
 * lies in, melting from the edge. It is nowhere in the world, so nothing is left of it.
 */
public final class SnowTrailView {

    private static final ResourceLocation SNOW = ResourceLocation.withDefaultNamespace("block/snow");
    private static final double SEEN_WITHIN = 40;
    private static final float HIGH = 1 / 16F;
    private static final Map<BlockPos, Lies> SPOTS = new HashMap<>();

    private record Lies(long until, int whole) {}

    private SnowTrailView() {}

    public static void apply(SnowTrailPayload said) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (SnowTrailPayload.Spot spot : said.spots()) SPOTS.put(spot.pos(), new Lies(level.getGameTime() + spot.left(), Math.max(1, spot.whole())));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SPOTS.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) SPOTS.clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || SPOTS.isEmpty() || IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        long now = level.getGameTime();
        // A clock set back must not keep one for ever.
        SPOTS.values().removeIf(lies -> lies.until <= now || lies.until - now > lies.whole + 20L);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite snow = minecraft.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(SNOW);
        PoseStack poses = event.getPoseStack();
        boolean drawn = false;
        for (Map.Entry<BlockPos, Lies> spot : SPOTS.entrySet()) {
            BlockPos at = spot.getKey();
            if (!at.closerToCenterThan(camera, SEEN_WITHIN) || !event.getFrustum().isVisible(new AABB(at)) || !level.getBlockState(at).isAir()) continue;
            Lies lies = spot.getValue();
            // Fresh for the first half, then smaller and smaller.
            double left = Math.min(1, 2.0 * (lies.until - now) / lies.whole);
            boolean[] patch = SnowPatch.of(at.getX() * 5 + at.getZ() * 3, (int) Math.ceil(left * SnowPatch.STEPS));
            poses.pushPose();
            poses.translate(at.getX() - camera.x, at.getY() - camera.y + 0.002, at.getZ() - camera.z);
            draw(patch, poses.last(), buffers.getBuffer(type), snow, LevelRenderer.getLightColor(level, at), level);
            poses.popPose();
            drawn = true;
        }
        if (drawn) buffers.endBatch(type);
    }

    private static void draw(boolean[] patch, PoseStack.Pose pose, VertexConsumer out, TextureAtlasSprite snow, int light, ClientLevel level) {
        int up = grey(level.getShade(Direction.UP, true)), alongX = grey(level.getShade(Direction.NORTH, true)), alongZ = grey(level.getShade(Direction.EAST, true));
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            if (!patch[x + z * 16]) continue;
            // The top in one piece for as long as the row goes on.
            if (x == 0 || !patch[x - 1 + z * 16]) {
                int to = x + 1;
                while (to < 16 && patch[to + z * 16]) to++;
                float a = x / 16F, b = to / 16F, c = z / 16F, d = (z + 1) / 16F;
                corner(pose, out, a, HIGH, c, snow.getU(a), snow.getV(c), up, light);
                corner(pose, out, a, HIGH, d, snow.getU(a), snow.getV(d), up, light);
                corner(pose, out, b, HIGH, d, snow.getU(b), snow.getV(d), up, light);
                corner(pose, out, b, HIGH, c, snow.getU(b), snow.getV(c), up, light);
            }
            float a = x / 16F, b = (x + 1) / 16F, c = z / 16F, d = (z + 1) / 16F;
            if (z == 0 || !patch[x + (z - 1) * 16]) side(pose, out, snow, b, c, a, c, alongX, light);
            if (z == 15 || !patch[x + (z + 1) * 16]) side(pose, out, snow, a, d, b, d, alongX, light);
            if (x == 0 || !patch[x - 1 + z * 16]) side(pose, out, snow, a, c, a, d, alongZ, light);
            if (x == 15 || !patch[x + 1 + z * 16]) side(pose, out, snow, b, d, b, c, alongZ, light);
        }
    }

    private static int grey(float shade) {
        int by = (int) (shade * 255);
        return 0xFF000000 | by << 16 | by << 8 | by;
    }

    /** One pixel of an edge, from its left lower corner to its right one as seen from outside. */
    private static void side(PoseStack.Pose pose, VertexConsumer out, TextureAtlasSprite snow, float x0, float z0, float x1, float z1, int colour, int light) {
        float u0 = snow.getU(0.5F), u1 = snow.getU(0.5F + 1 / 16F), v0 = snow.getV(0.5F), v1 = snow.getV(0.5F + 1 / 16F);
        corner(pose, out, x0, HIGH, z0, u0, v0, colour, light);
        corner(pose, out, x0, 0, z0, u0, v1, colour, light);
        corner(pose, out, x1, 0, z1, u1, v1, colour, light);
        corner(pose, out, x1, HIGH, z1, u1, v0, colour, light);
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, float u, float v, int colour, int light) {
        // Straight up: the shading of a side is in the colour already.
        out.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }
}
