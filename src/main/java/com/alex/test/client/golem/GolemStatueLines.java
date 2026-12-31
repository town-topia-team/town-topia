package com.alex.test.client.golem;

import com.alex.test.network.GolemStatuePayload;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemLines;
import com.alex.test.village.golem.GolemPart;
import com.alex.test.village.golem.GolemStatue;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.waking.WakingClock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the lines carved into golem statues, and lights them from the feet up while magic runs through one. Only the
 * pixels of the lines themselves are bright: nothing round them glows. Drawn on the real blocks, a hair in front.
 */
public final class GolemStatueLines {

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    /** Heard nothing of a statue for this long: it is gone. */
    private static final int FORGET_AFTER = 70;
    private static final double SEEN_WITHIN = 48;
    private static final float LIFT = 0.008F;
    /** How tall the bright front of the climbing light is, in blocks; below it the lines stay lit, a bit darker. */
    private static final float FRONT = 0.35F;
    private static final int GROOVE = 0xFF8E8E8E;

    private static final int SNOW_GROOVE = 0xFFA6B8C6, COPPER_GROOVE = 0xFF7A3B2A;

    private static final List<GolemLines.Pixel> LINES = GolemLines.all(GolemKind.IRON), SNOW_LINES = GolemLines.all(GolemKind.SNOW), COPPER_LINES = GolemLines.all(GolemKind.COPPER);
    private static final Map<BlockPos, Known> STATUES = new HashMap<>();

    private record Known(GolemStatuePayload said, long at) {}

    private GolemStatueLines() {}

    public static void apply(GolemStatuePayload said) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) STATUES.put(said.base(), new Known(said, level.getGameTime()));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATUES.clear();
    }

    /** Another dimension can have a block at the same spot. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) STATUES.clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || STATUES.isEmpty() || com.alex.test.client.IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return;
        long now = level.getGameTime();
        // A clock set back must not keep a statue for ever.
        STATUES.values().removeIf(known -> Math.abs(now - known.at) > FORGET_AFTER);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutoutNoCull(WHITE);
        boolean drawn = false;
        PoseStack poses = event.getPoseStack();
        for (Known known : STATUES.values()) {
            BlockPos base = known.said.base();
            if (!base.closerToCenterThan(camera, SEEN_WITHIN) || !event.getFrustum().isVisible(new AABB(base).inflate(1, 0, 1).expandTowards(0, 2, 0))) continue;
            float clock = known.said.waker() == GolemWaker.NONE.ordinal() ? -1
                    : known.said.clock() + (now - known.at) + event.getPartialTick().getGameTimeDeltaPartialTick(false);
            poses.pushPose();
            poses.translate(base.getX() - camera.x, base.getY() - camera.y, base.getZ() - camera.z);
            draw(level, known.said, clock, poses.last(), buffers.getBuffer(type));
            poses.popPose();
            drawn = true;
        }
        if (drawn) buffers.endBatch(type);
    }

    private static void draw(ClientLevel level, GolemStatuePayload statue, float clock, PoseStack.Pose pose, VertexConsumer out) {
        Direction front = Direction.from2DDataValue(statue.front());
        int fx = front.getStepX(), fz = front.getStepZ();
        GolemKind kind = GolemKind.byNumber(statue.kind());
        float height = clock < 0 ? -1 : WakingClock.climbed(clock) * (kind.head().up + 1.2F);
        int groove = switch (kind) {
            case IRON -> GROOVE;
            case SNOW -> SNOW_GROOVE;
            case COPPER -> COPPER_GROOVE;
        };
        GolemPart part = null;
        boolean stands = false;
        int[] light = new int[4];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (GolemLines.Pixel pixel : switch (kind) {
            case IRON -> LINES;
            case SNOW -> SNOW_LINES;
            case COPPER -> COPPER_LINES;
        }) {
            if (pixel.part() != part) {
                part = pixel.part();
                at.setWithOffset(statue.base(), part.x(fx, fz), part.up, part.z(fx, fz));
                stands = GolemStatue.fits(level, kind, at, part);
                for (GolemLines.Side side : GolemLines.Side.values())
                    light[side.ordinal()] = stands ? LevelRenderer.getLightColor(level, at.relative(facing(front, side))) : 0;
            }
            if (!stands || !GolemLines.isCarved(kind, pixel, statue.shaped())) continue;
            float y = part.up + (pixel.row() + 0.5F) / 16;
            boolean lit = height > 0 && y <= height;
            Direction side = facing(front, pixel.side());
            int colour = lit ? lit(statue.waker(), Mth.clamp((height - y) / FRONT, 0, 1), clock, y) : shade(groove, level.getShade(side, true));
            quad(pose, out, part.x(fx, fz), part.up, part.z(fx, fz), side, pixel, colour, lit ? LightTexture.FULL_BRIGHT : light[pixel.side().ordinal()]);
        }
    }

    private static Direction facing(Direction front, GolemLines.Side side) {
        return switch (side) {
            case FRONT -> front;
            case BACK -> front.getOpposite();
            case RIGHT -> front.getClockWise();
            case LEFT -> front.getCounterClockWise();
        };
    }

    /** Nearly white at the climbing edge, then its own colour, breathing a little. */
    private static int lit(byte waker, float below, float clock, float y) {
        float pulse = 0.88F + 0.12F * Mth.sin(clock * 0.35F - y * 4);
        boolean mage = waker == GolemWaker.MAGE.ordinal();
        float r = Mth.lerp(below, 0.97F, mage ? 0.68F : 0.45F) * pulse, g = Mth.lerp(below, 0.97F, mage ? 0.38F : 0.86F) * pulse,
                b = Mth.lerp(below, 0.92F, mage ? 1.0F : 0.36F) * pulse;
        return 0xFF000000 | (int) (r * 255) << 16 | (int) (g * 255) << 8 | (int) (b * 255);
    }

    private static int shade(int colour, float by) {
        return 0xFF000000 | (int) ((colour >> 16 & 255) * by) << 16 | (int) ((colour >> 8 & 255) * by) << 8 | (int) ((colour & 255) * by);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer out, int bx, int by, int bz, Direction side, GolemLines.Pixel pixel, int colour, int light) {
        // To the right of somebody who looks at this side.
        Direction right = side.getCounterClockWise();
        float cx = bx + 0.5F + side.getStepX() * (0.5F + LIFT), cz = bz + 0.5F + side.getStepZ() * (0.5F + LIFT);
        float from = pixel.column() / 16F - 0.5F, to = from + 1 / 16F, low = by + pixel.row() / 16F, high = low + 1 / 16F;
        corner(pose, out, cx + right.getStepX() * from, low, cz + right.getStepZ() * from, colour, light);
        corner(pose, out, cx + right.getStepX() * to, low, cz + right.getStepZ() * to, colour, light);
        corner(pose, out, cx + right.getStepX() * to, high, cz + right.getStepZ() * to, colour, light);
        corner(pose, out, cx + right.getStepX() * from, high, cz + right.getStepZ() * from, colour, light);
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, int colour, int light) {
        // Straight up: the shading of the side is in the colour already.
        out.addVertex(pose, x, y, z).setColor(colour).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }
}
