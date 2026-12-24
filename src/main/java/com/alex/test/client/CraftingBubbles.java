package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.network.CraftingBubblePayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.LightCoordsUtil;

/**
 * Floats what a villager is making above the station it works at: a big
 * bubble over the crafting table, anvil, furnace or smoker with the item in
 * it, turned to the camera and lit at full brightness so it reads from across
 * the village.
 *
 * <p>A thought cloud while the item is being made, a speech balloon for the
 * few seconds after it is finished (the same two pictures the villagers'
 * own bubbles use, drawn larger).
 *
 * <p>Nothing here is an entity or a block: the bubbles are a short list kept
 * by this client, one per station, filled by {@link CraftingBubblePayload}.
 * Every bubble has an end time that only another message from the server can
 * push back, so one whose villager walked off, died or unloaded fades within
 * {@link CraftingBubblePayload#WORK_TICKS}. A bubble also goes when its station
 * is broken or its chunk unloads, and all of them when the player leaves the
 * world or changes dimension.
 */
public final class CraftingBubbles {

    /** Bubble width in blocks; the villagers' own thought bubbles are 0.62. */
    private static final float BUBBLE_WIDTH = 1.0f;
    /** Texture layout, as {@link ThoughtBubbleRenderer}: a 128x128 body with the tail in the rows below. */
    private static final float BUBBLE_ASPECT = 160f / 128f;
    /** Item width as a fraction of the bubble's, and where its centre sits from the top. */
    private static final float ITEM_SCALE  = 0.66f;
    private static final float ITEM_CENTRE = 64f / 160f;
    /** The item is pressed nearly flat so a block does not poke through the bubble behind it. */
    private static final float ITEM_DEPTH = 0.1f;
    /** How far in front of the bubble the item's middle sits (after the turn, +Z is towards the camera). */
    private static final float ITEM_Z_LIFT = 0.06f;

    /** Gap between the top of the station block and the bubble's tail. */
    private static final float STATION_CLEARANCE = 0.12f;
    /** Solid blocks above the station the bubble climbs over (stacked furnaces, a shelf) before it gives up. */
    private static final int MAX_CLIMB = 2;
    /**
     * A bubble lifted over its worker ({@link CraftingBubblePayload#workerTop}) that would reach into the ceiling
     * shrinks to this share of its size at most, then comes down: in a room three high it covers the hat, not the face.
     */
    private static final float LOW_ROOM_SIZE = 0.62f;
    /** Room above the station's foot, in blocks, that is always enough: a lifted bubble ends below it. */
    private static final int ENOUGH_ROOM = 4;

    /** Ticks the bubble takes to pop in or fade out. */
    private static final float FADE_TICKS = 5f;
    /** A finished item is not replaced by the next job's item before it has been up this long. */
    private static final int MADE_MIN_TICKS = 30;

    private static final float BOB_AMPLITUDE = 0.04f;
    private static final float BOB_PERIOD    = 50f;

    private static final double MAX_RENDER_DIST_SQ = 48.0 * 48.0;
    /** More stations than this at once is not a village at work; further bubbles are skipped. */
    private static final int MAX_BUBBLES = 64;

    private static final Map<BlockPos, Bubble> BUBBLES = new HashMap<>();
    /** Client ticks counted while the game runs: the bubbles' own clock, so a pause holds them. */
    private static long clock;
    /** The world the bubbles belong to. */
    @Nullable private static ClientLevel shownIn;
    /** The item of the bubble being handed over, laid out as the game draws it (as {@link ThoughtBubbleRenderer}'s). */
    private static final ItemStackRenderState ITEM_STATE = new ItemStackRenderState();

    private CraftingBubbles() {}

    private static final class Bubble {
        ItemStack item;
        boolean made;
        /** {@link #clock} when it popped in (again). */
        long shownAt;
        /** {@link #clock} when it starts to fade. */
        long until;
        /** How high it sits above the station's foot: on the station's own top, on what is stacked there, or over its worker. */
        final float foot;
        /** Its size, 1 but in a low room. */
        final float size;
        /** The worker it was lifted over ({@link CraftingBubblePayload#workerTop}); 0 for none. */
        final float workerTop;

        Bubble(ItemStack item, boolean made, long shownAt, long until, float foot, float size, float workerTop) {
            this.item = item;
            this.made = made;
            this.shownAt = shownAt;
            this.until = until;
            this.foot = foot;
            this.size = size;
            this.workerTop = workerTop;
        }
    }

    /** A message from the server: start, keep or replace the bubble over that station. */
    public static void receive(CraftingBubblePayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || payload.item().isEmpty() || !ClientConfig.showCraftingBubbles()) return;
        // An enchanter in its trance: no item floating over the table. The finished book still shows.
        if (!payload.made() && EnchanterTranceClient.hidesBubbleAt(payload.pos())) return;
        if (level != shownIn) {
            BUBBLES.clear();
            shownIn = level;
        }
        long life = payload.made() ? CraftingBubblePayload.LINGER_TICKS : CraftingBubblePayload.WORK_TICKS;
        Bubble current = BUBBLES.get(payload.pos());
        // One bubble per station: a new message changes the one that is up, it never adds a second.
        if (current != null && current.until > clock) {
            boolean freshlyMade = current.made && clock - current.shownAt < MADE_MIN_TICKS;
            if (ItemStack.isSameItem(current.item, payload.item()) && current.workerTop == payload.workerTop()) {
                current.until = Math.max(current.until, clock + life);
                if (payload.made()) {
                    // Finished: the real item (it may be enchanted), and a new pop.
                    current.item = payload.item();
                    current.made = true;
                    current.shownAt = clock;
                } else if (!freshlyMade) {
                    current.made = false;
                }
                return;
            }
            // The next job has started: the item just finished keeps its moment first.
            if (freshlyMade && !payload.made()) return;
        } else if (current == null && BUBBLES.size() >= MAX_BUBBLES) {
            return;
        }
        float foot = 1f + climb(level, payload.pos()), size = 1f;
        if (payload.workerTop() > foot) {
            // Over the worker's head; under a low ceiling smaller, then only as high as it goes.
            float ceiling = ceiling(level, payload.pos()) - BOB_AMPLITUDE - STATION_CLEARANCE;
            float height = BUBBLE_WIDTH * BUBBLE_ASPECT;
            size = Mth.clamp((ceiling - payload.workerTop()) / height, LOW_ROOM_SIZE, 1f);
            foot = Math.max(foot, Math.min(payload.workerTop(), ceiling - size * height));
        }
        BUBBLES.put(payload.pos(), new Bubble(payload.item(), payload.made(), clock, clock + life,
                foot, size, payload.workerTop()));
    }

    /**
     * How far above the station's foot the room ends: the underside of the first block over open space that
     * covers the whole tile (a slab too, not a hanging lantern). What is stacked on the station is no ceiling.
     */
    private static float ceiling(ClientLevel level, BlockPos station) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean open = false;
        for (int up = 1; up < ENOUGH_ROOM; up++) {
            at.setWithOffset(station, 0, up, 0);
            BlockState state = level.getBlockState(at);
            boolean covers = state.isFaceSturdy(level, at, Direction.UP) || state.isFaceSturdy(level, at, Direction.DOWN);
            if (covers && open) return up + (float) state.getShape(level, at).min(Direction.Axis.Y);
            if (!covers) open = true;
        }
        return ENOUGH_ROOM;
    }

    /** How many solid blocks sit on the station: the bubble goes above them, or stays put under a thick ceiling. */
    private static int climb(ClientLevel level, BlockPos station) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int up = 0; up <= MAX_CLIMB; up++) {
            at.setWithOffset(station, 0, up + 1, 0);
            if (!level.getBlockState(at).isSolidRender()) return up;
        }
        return 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (BUBBLES.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || level != shownIn || !ClientConfig.showCraftingBubbles()) {
            BUBBLES.clear();
            shownIn = null;
            return;
        }
        if (minecraft.isPaused()) return;
        clock++;
        // A trance starts: fade the bubble already up. The next message after the trance brings it back.
        for (Map.Entry<BlockPos, Bubble> entry : BUBBLES.entrySet()) {
            Bubble bubble = entry.getValue();
            if (!bubble.made && bubble.until > clock && EnchanterTranceClient.hidesBubbleAt(entry.getKey())) {
                bubble.until = clock;
            }
        }
        // Run out, or the station is gone (broken, or its chunk unloaded: both read as air here).
        BUBBLES.entrySet().removeIf(entry -> clock >= entry.getValue().until + (long) FADE_TICKS
                || level.getBlockState(entry.getKey()).isAir());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        BUBBLES.clear();
        shownIn = null;
    }

    /**
     * 26.3: handed over with the mobs' own things (1.21.1 drew them at AFTER_ENTITIES into the game's buffers), so the
     * game sorts them among the villagers' bubbles and under water and glass as it does those.
     */
    @SubscribeEvent
    public static void onSubmit(SubmitCustomGeometryEvent event) {
        if (BUBBLES.isEmpty()) return;
        // Iris's shadow pass may run this too, from the sun.
        if (IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || level != shownIn || minecraft.gui.hud.isHidden()) return;

        CameraRenderState cameraState = event.getLevelRenderState().cameraRenderState;
        Vec3 camera = cameraState.pos;
        float partialTick = minecraft.isPaused() ? 0f : minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float time = clock + partialTick;
        PoseStack pose = event.getPoseStack();
        SubmitNodeCollector buffers = event.getSubmitNodeCollector();
        for (Map.Entry<BlockPos, Bubble> entry : BUBBLES.entrySet()) {
            BlockPos station = entry.getKey();
            Bubble bubble = entry.getValue();
            double x = station.getX() + 0.5;
            double y = station.getY() + (double) bubble.foot + STATION_CLEARANCE;
            double z = station.getZ() + 0.5;
            if (camera.distanceToSqr(x, y, z) > MAX_RENDER_DIST_SQ) continue;
            float height = BUBBLE_WIDTH * BUBBLE_ASPECT;
            if (!cameraState.cullFrustum.isVisible(new AABB(x - BUBBLE_WIDTH, y - 0.5, z - BUBBLE_WIDTH,
                    x + BUBBLE_WIDTH, y + height + 0.5, z + BUBBLE_WIDTH))) continue;

            float alpha;
            float scale;
            if (time >= bubble.until) {
                alpha = 1f - Mth.clamp((time - bubble.until) / FADE_TICKS, 0f, 1f);
                scale = 0.8f + 0.2f * alpha;
            } else {
                alpha = Mth.clamp((time - bubble.shownAt) / FADE_TICKS, 0f, 1f);
                // Eased, so it arrives with a little weight; a finished item pops again the same way.
                scale = 0.75f + 0.25f * (alpha * (2f - alpha));
                // The pop for a finished item is a change of an open bubble, not a fade from nothing.
                if (bubble.made) alpha = 1f;
            }
            if (alpha <= 0.02f) continue;

            float bob = BOB_AMPLITUDE * Mth.sin(time / BOB_PERIOD * Mth.TWO_PI);
            pose.pushPose();
            pose.translate(x - camera.x, y - camera.y + bob, z - camera.z);
            pose.rotate(cameraState.orientation);
            scale *= bubble.size;
            pose.scale(scale, scale, scale);
            draw(minecraft, level, pose, buffers, bubble, height, (int) (alpha * 255f), station);
            pose.popPose();
        }
    }

    /** The bubble with its tail on the origin, and the item in its body. */
    private static void draw(Minecraft minecraft, ClientLevel level, PoseStack pose, SubmitNodeCollector buffers,
                             Bubble bubble, float height, int alpha, BlockPos station) {
        quad(pose, buffers, ThoughtBubbleRenderer.bubbleTexture(bubble.made),
                -BUBBLE_WIDTH / 2f, 0f, BUBBLE_WIDTH / 2f, height, alpha);
        // Items cannot fade, so it comes and goes with the bubble's middle (as in the villagers' bubbles).
        if (alpha <= 127) return;
        float size = BUBBLE_WIDTH * ITEM_SCALE;
        pose.pushPose();
        pose.translate(0f, height - height * ITEM_CENTRE, ITEM_Z_LIFT);
        pose.scale(size, size, size * ITEM_DEPTH);
        // Item shaders shade by the way a face points, and a face turned with the camera went dull
        // from most sides. Every face is lit as if the item lay face up under the sky instead: the
        // side towards the player is the bright one, from every angle.
        // PORT-CHECK: the turned normals are handed on with the pose as on 1.21.1; check in game that a block in a
        // crafting bubble is evenly bright from every side, and that an enchanted item shimmers.
        pose.last().normal().rotationX(-Mth.HALF_PI);
        // As it looks in an inventory slot: tools and food flat, blocks from their corner.
        minecraft.getItemModelResolver().updateForTopItem(ITEM_STATE, bubble.item, ItemDisplayContext.GUI, level, null,
                (int) station.asLong());
        ITEM_STATE.submit(pose, buffers, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    /** One flatly-lit, camera-facing quad on the text render type (see {@link ThoughtBubbleRenderer}). */
    private static void quad(PoseStack poseStack, SubmitNodeCollector buffers, Identifier texture,
                             float x0, float y0, float x1, float y1, int alpha) {
        buffers.submitCustomGeometry(poseStack, RenderTypes.text(texture), (pose, buffer) -> {
            vertex(buffer, pose, x0, y0, 0f, 1f, alpha);
            vertex(buffer, pose, x1, y0, 1f, 1f, alpha);
            vertex(buffer, pose, x1, y1, 1f, 0f, alpha);
            vertex(buffer, pose, x0, y1, 0f, 0f, alpha);
        });
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float u, float v, int alpha) {
        buffer.addVertex(pose, x, y, 0f)
              .setColor(255, 255, 255, alpha)
              .setUv(u, v)
              .setLight(LightCoordsUtil.FULL_BRIGHT);
    }
}
