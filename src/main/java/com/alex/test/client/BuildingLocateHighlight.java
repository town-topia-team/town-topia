package com.alex.test.client;

import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.ui.render.GpuMesh;
import com.alex.test.ui.render.UiRender;
import com.alex.test.ui.render.WorldLines;
import com.alex.test.ui.render.WorldPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * The Mayor's "Locate" for a building: a green box around the room, seen
 * through walls, and a tall beam over the door so it can be found from afar.
 * One building at a time; a new locate replaces the old one.
 *
 * <p>1.21.11: drawn over the finished level in its own pass ({@link WorldPass}, the AfterLevel stage; 1.21.1 used
 * AFTER_TRANSLUCENT_BLOCKS with the depth test off), as 2 pixel lines through everything.
 */
public final class BuildingLocateHighlight {

    private static final int BEAM_HEIGHT = 48;

    private static BlockPos min;
    private static BlockPos max;
    private static BlockPos door;
    private static long expiresAt;
    private static ClientLevel activeLevel;

    private BuildingLocateHighlight() {}

    public static void track(MayorBuildingPayloads.Highlight payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        activeLevel = level;
        min = payload.min();
        max = payload.max();
        door = payload.door();
        expiresAt = level.getGameTime() + Math.max(1, payload.ticks());
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent.AfterLevel event) {
        if (door == null) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != activeLevel || level.getGameTime() >= expiresAt) {
            door = null;
            if (shown != null) shown.close();
            shown = null;
            return;
        }
        Vec3 camera = event.getLevelRenderState().cameraRenderState.pos;

        // Gentle pulse so the outline catches the eye.
        float pulse = 0.65f + 0.35f * (float) Math.sin(level.getGameTime() * 0.25);
        int alpha = (int) (pulse * 255);

        WorldLines lines = new WorldLines(2.0f);
        box(lines, camera, min.getX() - 0.02f, min.getY() - 0.02f, min.getZ() - 0.02f,
                max.getX() + 1.02f, max.getY() + 1.02f, max.getZ() + 1.02f, 90, 255, 120, alpha);
        box(lines, camera, door.getX(), door.getY(), door.getZ(),
                door.getX() + 1f, door.getY() + 2f, door.getZ() + 1f, 255, 230, 120, alpha);
        float cx = door.getX() + 0.5f, cz = door.getZ() + 0.5f;
        line(lines, camera, cx, door.getY() + 2f, cz, cx, door.getY() + 2f + BEAM_HEIGHT, cz, 255, 230, 120, alpha);
        // Last frame's lines are freed now, one frame after their draw.
        if (shown != null) shown.close();
        GpuMesh mesh = shown = lines.upload();
        if (mesh == null) return;
        Matrix4f view = new Matrix4f(event.getModelViewMatrix());
        WorldPass.draw("TownTopia building locate", pass -> mesh.draw(pass, UiRender.WIDE_LINES_ON_TOP, view));
    }

    /** This frame's lines (made again each frame: they are camera-relative and pulse). */
    private static GpuMesh shown;

    private static void box(WorldLines out, Vec3 c, float x1, float y1, float z1,
                            float x2, float y2, float z2, int r, int g, int b, int a) {
        // Bottom and top rings.
        for (float y : new float[]{y1, y2}) {
            line(out, c, x1, y, z1, x2, y, z1, r, g, b, a);
            line(out, c, x2, y, z1, x2, y, z2, r, g, b, a);
            line(out, c, x2, y, z2, x1, y, z2, r, g, b, a);
            line(out, c, x1, y, z2, x1, y, z1, r, g, b, a);
        }
        // Uprights.
        line(out, c, x1, y1, z1, x1, y2, z1, r, g, b, a);
        line(out, c, x2, y1, z1, x2, y2, z1, r, g, b, a);
        line(out, c, x2, y1, z2, x2, y2, z2, r, g, b, a);
        line(out, c, x1, y1, z2, x1, y2, z2, r, g, b, a);
    }

    /** A line in world coordinates, stored camera-relative (as the level draws). */
    private static void line(WorldLines out, Vec3 c, float x1, float y1, float z1,
                             float x2, float y2, float z2, int r, int g, int b, int a) {
        out.line(x1 - c.x, y1 - c.y, z1 - c.z, x2 - c.x, y2 - c.y, z2 - c.z, r, g, b, a);
    }
}
