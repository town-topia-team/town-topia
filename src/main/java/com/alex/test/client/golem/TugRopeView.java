package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.client.IrisShadowPass;
import com.alex.test.network.TugRopePayload;
import com.alex.test.village.golem.day.RopeHeight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Draws the rope of a tug of war: on the ground until they take it up, then through all their hands, going where the golem goes; let go, it falls and
 * lies there a little while.
 */
public final class TugRopeView {

    private static final ResourceLocation ROPE = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/entity/golem/tug_rope.png");
    /** Ticks: nothing heard for so long and it is gone; how long it lies there after it was let go. */
    private static final int HEARD_WITHIN = 100, LIES = 60;
    private static final double SEEN_WITHIN = 96;
    /** Pixels thick; how far it reaches behind the golem's hands and behind the last villager; how far before the golem the red cloth is. Blocks. */
    private static final float HALF = 1 / 16F, CLOTH_HALF = 1.5F / 16F;
    private static final double BEHIND = 0.35, TAIL = 0.45, HANGS = 0.6, CLOTH = 1.5, CLOTH_LONG = 0.25;
    private static final Map<UUID, Rope> ROPES = new HashMap<>();

    private static final class Rope {
        TugRopePayload said;
        long at;
        /** How far the rope has gone, as seen last; stays when it is let go. */
        double shift;
    }

    private TugRopeView() {}

    public static void apply(TugRopePayload said) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (said.over() && said.clock() < 0) {
            ROPES.remove(said.id());
            return;
        }
        Rope rope = ROPES.computeIfAbsent(said.id(), id -> new Rope());
        rope.said = said;
        rope.at = level.getGameTime();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ROPES.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ROPES.clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || ROPES.isEmpty() || IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        long now = level.getGameTime();
        ROPES.values().removeIf(rope -> now < rope.at - 20 || (rope.said.dropped() >= 0 ? rope.said.dropped() + now - rope.at > LIES : now - rope.at > HEARD_WITHIN));
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutoutNoCull(ROPE);
        boolean drawn = false;
        for (Rope rope : ROPES.values()) drawn |= draw(rope, event, level, now, partial, buffers.getBuffer(type));
        if (drawn) buffers.endBatch(type);
    }

    private static boolean draw(Rope rope, RenderLevelStageEvent event, ClientLevel level, long now, float partial, VertexConsumer out) {
        TugRopePayload said = rope.said;
        Vec3 camera = event.getCamera().getPosition(), along = Vec3.directionFromRotation(0, said.yaw());
        if (camera.distanceToSqr(said.from()) > SEEN_WITHIN * SEEN_WITHIN) return false;
        Vec3 end = said.from().add(along.scale(said.length() + 2));
        if (!event.getFrustum().isVisible(new AABB(said.from(), end).inflate(2))) return false;
        double late = now - rope.at + partial, clock = said.clock() + late, dropped = said.dropped() < 0 ? -1 : said.dropped() + late;
        Entity golem = level.getEntity(said.golem());
        // It goes where the golem goes, not where the server says: then it stays in its hands.
        if (said.dropped() < 0 && clock >= 0 && golem != null) rope.shift = Mth.clamp(golem.getPosition(partial).subtract(said.from()).dot(along), -1.5, 1.5);
        double high = RopeHeight.at(clock, dropped);
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        poses.translate(said.from().x - camera.x, said.from().y - camera.y, said.from().z - camera.z);
        poses.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-said.yaw()));
        PoseStack.Pose pose = poses.last();
        // In here z goes along the rope.
        double from = rope.shift + BEHIND, to = rope.shift + said.length() + TAIL, seam = 0;
        for (double z = from; z < to; z += 1, seam++) {
            double next = Math.min(to, z + 1);
            piece(pose, out, light(level, said.from().add(along.scale((z + next) / 2)).add(0, high, 0)), HALF, (float) z, (float) high, (float) next, (float) high, 0, 2);
        }
        // Its end hangs down behind the last of them.
        double low = Math.max(HALF, high - 0.7), reach = high - low < 0.05 ? HANGS : HANGS * 0.45;
        piece(pose, out, light(level, said.from().add(along.scale(to)).add(0, high, 0)), HALF, (float) to, (float) high, (float) (to + reach), (float) low, 0, 2);
        double cloth = rope.shift + CLOTH;
        piece(pose, out, light(level, said.from().add(along.scale(cloth)).add(0, high, 0)), CLOTH_HALF, (float) cloth, (float) high, (float) (cloth + CLOTH_LONG), (float) high, 4, 3);
        poses.popPose();
        return true;
    }

    private static int light(ClientLevel level, Vec3 at) { return LevelRenderer.getLightColor(level, BlockPos.containing(at)); }

    /** A square stick from one point to another: its four sides and both ends. {@code row}, {@code rows}: which lines of the picture. */
    private static void piece(PoseStack.Pose pose, VertexConsumer out, int light, float half, float z0, float y0, float z1, float y1, int row, int rows) {
        float u1 = Math.min(1, (float) Math.hypot(z1 - z0, y1 - y0)), v0 = row / 8F, v1 = (row + rows) / 8F;
        float long_ = (float) Math.hypot(z1 - z0, y1 - y0), upZ = -(y1 - y0) / long_ * half, upY = (z1 - z0) / long_ * half;
        float[][] corners = {{-half, upY, upZ}, {half, upY, upZ}, {half, -upY, -upZ}, {-half, -upY, -upZ}};
        int[] shades = {0xFFFFFFFF, 0xFF999999, 0xFF808080, 0xFF999999};
        for (int side = 0; side < 4; side++) {
            float[] a = corners[side], b = corners[(side + 1) % 4];
            corner(pose, out, a[0], y0 + a[1], z0 + a[2], 0, v0, shades[side], light);
            corner(pose, out, a[0], y1 + a[1], z1 + a[2], u1, v0, shades[side], light);
            corner(pose, out, b[0], y1 + b[1], z1 + b[2], u1, v1, shades[side], light);
            corner(pose, out, b[0], y0 + b[1], z0 + b[2], 0, v1, shades[side], light);
        }
        for (int end = 0; end < 2; end++) {
            float y = end == 0 ? y0 : y1, z = end == 0 ? z0 : z1, wide = rows / 16F;
            corner(pose, out, corners[0][0], y + corners[0][1], z + corners[0][2], 0, v0, 0xFFB0B0B0, light);
            corner(pose, out, corners[1][0], y + corners[1][1], z + corners[1][2], wide, v0, 0xFFB0B0B0, light);
            corner(pose, out, corners[2][0], y + corners[2][1], z + corners[2][2], wide, v1, 0xFFB0B0B0, light);
            corner(pose, out, corners[3][0], y + corners[3][1], z + corners[3][2], 0, v1, 0xFFB0B0B0, light);
        }
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, float u, float v, int colour, int light) {
        // Straight up: the shading of a side is in the colour already.
        out.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }
}
