package com.alex.test.client;

import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerChain;
import com.alex.test.village.raid.toller.TollerClip;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * The chain from his hand to the torn-off bell, drawn with Minecraft's own chain: two crossed ribbons along the string of beads
 * ({@link TollerChain}), whose ends are taken from the bones as they are drawn in this very picture.
 */
final class TollerChainSight {

    private static final ResourceLocation CHAIN = ResourceLocation.withDefaultNamespace("textures/block/chain.png");
    /** Half as wide as in Minecraft's own block: 3 of 16 pixels. */
    private static final double HALF = 1.5 / 16;
    /** Not drawn for so long (ticks): it hangs anew. */
    private static final int OLD = 5;

    private TollerChainSight() {}

    /** Right after his body was drawn, its bones still as they were. {@code pose}: at his feet. */
    static void draw(Toller toller, BakedGeoModel model, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, Vec3 feet) {
        TollerBody what = TollerBody.of(toller, partialTick);
        TollerChain chain = toller.chain();
        if (!what.chain()) {
            chain.drop();
            return;
        }
        GeoBone hold = model.getBone(what.clip().isTear() || what.clip().isKnelt() ? "chain_end" : "staff").orElse(null), bell = model.getBone("bell2").orElse(null);
        if (hold == null || bell == null) return;
        Matrix4f turned = new Matrix4f().rotateY((180 - Mth.rotLerp(partialTick, toller.yBodyRotO, toller.yBodyRot)) * Mth.DEG_TO_RAD);
        double[] hand = at(turned, hold, feet), top = at(turned, bell, feet);
        if (toller.tickCount - toller.chainAt > OLD || toller.tickCount < toller.chainAt) chain.drop();
        if (!chain.isLaid() || toller.chainAt != toller.tickCount) {
            Level level = toller.level();
            boolean digs = what.clip().isInGround() || what.clip().kin() == TollerClip.BEATEN;
            double feetAt = toller.getY();
            int steps = chain.isLaid() ? toller.tickCount - toller.chainAt : 1;
            for (int i = 0; i < steps; i++) chain.step(hand, top, digs ? (x, y, z) -> -1.0e6 : (x, y, z) -> ground(level, x, Math.max(y, feetAt - 3), z));
            toller.chainAt = toller.tickCount;
        }
        double[][] beads = chain.drawn(partialTick, hand, top);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(CHAIN));
        Vec3 side = new Vec3(1, 0, 0);
        double row = 0;
        for (int i = 0; i + 1 < beads.length; i++) {
            Vec3 from = new Vec3(beads[i][0] - feet.x, beads[i][1] - feet.y, beads[i][2] - feet.z);
            Vec3 way = new Vec3(beads[i + 1][0] - beads[i][0], beads[i + 1][1] - beads[i][1], beads[i + 1][2] - beads[i][2]);
            double length = way.length();
            if (length < 1.0e-3) continue;
            way = way.scale(1 / length);
            side = side.subtract(way.scale(side.dot(way)));
            if (side.lengthSqr() < 1.0e-6) side = Math.abs(way.y) < 0.9 ? new Vec3(0, 1, 0).cross(way) : new Vec3(1, 0, 0).cross(way);
            side = side.normalize();
            Vec3 other = way.cross(side);
            // Cut where the picture (one block long) begins anew.
            for (double done = 0; done < length - 1.0e-4; ) {
                double v = row % 1, part = Math.min(length - done, 1 - v);
                Vec3 a = from.add(way.scale(done)), b = a.add(way.scale(part));
                ribbon(buffer, pose.last(), a, b, side.scale(HALF), 0, (float) v, (float) (v + part), light);
                ribbon(buffer, pose.last(), a, b, other.scale(HALF), 3, (float) v, (float) (v + part), light);
                done += part;
                row += part;
            }
        }
    }

    private static void ribbon(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 half, int column, float v0, float v1, int light) {
        float u0 = column / 16F, u1 = (column + 3) / 16F;
        corner(buffer, pose, a.subtract(half), u0, v0, light);
        corner(buffer, pose, a.add(half), u1, v0, light);
        corner(buffer, pose, b.add(half), u1, v1, light);
        corner(buffer, pose, b.subtract(half), u0, v1, light);
    }

    /** Lit as if it lay flat, however it turns: Minecraft's own chain has no shading either. */
    private static void corner(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float u, float v, int light) {
        buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
    }

    /** Where a bone's pivot is in the world. */
    private static double[] at(Matrix4f turned, GeoBone bone, Vec3 feet) {
        Vector3f at = new Matrix4f(turned).mul(above(bone.getParent())).transformPosition(
                (bone.getPivotX() - bone.getPosX()) / 16, (bone.getPivotY() + bone.getPosY()) / 16, (bone.getPivotZ() + bone.getPosZ()) / 16, new Vector3f());
        return new double[] {feet.x + at.x, feet.y + at.y + 0.01, feet.z + at.z};
    }

    /** All that a bone's parents do to it, as GeckoLib draws them (RenderUtil.prepMatrixForBone). */
    private static Matrix4f above(GeoBone bone) {
        if (bone == null) return new Matrix4f();
        return above(bone.getParent())
                .translate((bone.getPivotX() - bone.getPosX()) / 16, (bone.getPivotY() + bone.getPosY()) / 16, (bone.getPivotZ() + bone.getPosZ()) / 16)
                .rotateZ(bone.getRotZ()).rotateY(bone.getRotY()).rotateX(bone.getRotX())
                .translate(-bone.getPivotX() / 16, -bone.getPivotY() / 16, -bone.getPivotZ() / 16);
    }

    /** The top of what lies under a place, at most two blocks down. */
    private static double ground(Level level, double x, double y, double z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int from = Mth.floor(y + 0.5);
        for (int down = 0; down < 3; down++) {
            at.set(Mth.floor(x), from - down, Mth.floor(z));
            VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            double top = at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (top <= y + 0.75) return top;
        }
        return -1.0e6;
    }
}
