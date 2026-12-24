package com.alex.test.client;

import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.cache.model.GeoQuad;
import software.bernie.geckolib.cache.model.cuboid.GeoCube;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Cube drawing for the limb and armor code (1.21.11 port: GeckoLib 5's own {@code GeoCube.render}).
 *
 * <p>On 1.21.1 this was a faster copy of GeckoLib 4.8.4's cube writing (no pose copy per cube, flat and back faces
 * left out, {@code /villagerfps writer new}). GeckoLib 5's cube code is new, so the copy was not ported: every cube
 * is GeckoLib's, every face drawn. The face tests stay for {@code BentLimb}'s own writer.
 */
final class CubeWriter {

    /** The 1.21.1 fast writer: not on GeckoLib 5. */
    static final boolean fast = false;
    /** Leave out faces with no width: not on GeckoLib 5 (needs the fast writer). */
    static final boolean skipFlat = false;
    /** Leave out back faces of crowd stand-ins: not on GeckoLib 5. */
    static final boolean cullBack = false;
    /** Back faces left out, for the stats line (always 0 on 1.21.11). */
    static int culled;

    private CubeWriter() {}

    private static final float EYE_SLACK = 0.25f;

    /**
     * A face through the point ({@code x, y, z}) (camera-relative) with the outward normal ({@code nx, ny,
     * nz}) is turned away from every eye within {@link #EYE_SLACK} of the origin. The normal need not be
     * one long (a scaled bone's is not).
     */
    static boolean away(float x, float y, float z, float nx, float ny, float nz) {
        float d = x * nx + y * ny + z * nz;
        return d > 0f && d * d >= EYE_SLACK * EYE_SLACK * (nx * nx + ny * ny + nz * nz);
    }

    /** Depth in all three sizes: its back faces can only be seen from inside it. */
    static boolean solid(GeoCube cube) {
        Vec3 size = cube.size();
        return size.x() > 1e-4 && size.y() > 1e-4 && size.z() > 1e-4;
    }

    /** The face of {@code cube} facing {@code side} has no width (GeckoLib 5 keeps no inflate on the cube). */
    static boolean noWidth(GeoCube cube, Direction side) {
        Vec3 size = cube.size();
        Direction.Axis axis = side.getAxis();
        double across = axis == Direction.Axis.X ? size.z() : size.x();
        double up = axis == Direction.Axis.Y ? size.z() : size.y();
        return Math.abs(across) < 1e-4 || Math.abs(up) < 1e-4;
    }

    /** The faces of {@code cube} GeckoLib draws: every face it baked. */
    static int faces(GeoCube cube) {
        int n = 0;
        if (cube.quads() == null) return 0;
        for (GeoQuad quad : cube.quads())
            if (quad != null) n++;
        return n;
    }

    /** Squashed-to-nothing bones are skipped only by the 1.21.1 fast writer. */
    static boolean squashed(GeoBone bone) {
        return false;
    }

    /**
     * GeckoLib's cube drawing between a push and a pop, as the armor and limb code draws its cubes.
     *
     * @return the faces written
     */
    static int draw(Object renderer, PoseStack poseStack, GeoCube cube, VertexConsumer buffer,
                    int packedLight, int packedOverlay, int colour) {
        poseStack.pushPose();
        cube.render(poseStack, buffer, packedLight, packedOverlay, colour);
        poseStack.popPose();
        return faces(cube);
    }

    /** {@link #draw}; the face mask of 1.21.1 ({@link SkinFaces}) is not used on 1.21.11. */
    static int draw(Object renderer, PoseStack poseStack, GeoCube cube, VertexConsumer buffer,
                    int packedLight, int packedOverlay, int colour, int draw) {
        return draw(renderer, poseStack, cube, buffer, packedLight, packedOverlay, colour);
    }

    /** For {@code /villagerfps}. */
    static String state() {
        return "writer: GeckoLib 5's own (the 1.21.1 fast writer was for GeckoLib 4.8.4)";
    }
}
