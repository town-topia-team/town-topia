package com.alex.test.client.cinema;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Whether a camera has room all along its way and sees the one it films. For both sides: the server looks for a place worth filming with it. */
public final class CameraView {

    /** The camera needs that much room round it, and its view is tried this often along the way (ticks). */
    private static final double ROOM = 0.25, TRY_EVERY = 8;

    private CameraView() {}

    /** {@code spot}: where the one filmed stands; {@code facing}: which way (degrees). */
    public static boolean isClear(Level level, CameraPath path, Vec3 spot, double facing) {
        for (double tick = 0; tick <= path.length(); tick += TRY_EVERY) {
            CameraPath.Pose pose = path.at(tick, facing);
            Vec3 at = spot.add(pose.x(), pose.y(), pose.z()), way = Vec3.directionFromRotation((float) pose.pitch(), (float) pose.yaw());
            AABB room = AABB.ofSize(at, ROOM * 2, ROOM * 2, ROOM * 2);
            if (level.getBlockCollisions(null, room).iterator().hasNext() || level.containsAnyLiquid(room)) return false;
            // Up to a block before him: he himself comes out of the ground there.
            double far = Math.hypot(pose.x(), pose.z()) / Math.max(0.1, Math.cos(Math.toRadians(pose.pitch()))) - 0.8;
            if (level.clip(new ClipContext(at, at.add(way.scale(far)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS) return false;
        }
        return true;
    }
}
