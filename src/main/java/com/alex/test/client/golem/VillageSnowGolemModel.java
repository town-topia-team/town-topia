package com.alex.test.client.golem;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.SnowGolemModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.SnowGolem;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.alex.test.client.golem.SnowGolemPoses.*;

/**
 * Minecraft's snow golem, moved with its whole body when it is a village's: the balls ride on each other, the head and
 * arms on the upper one. Any other snow golem is posed by Minecraft.
 */
final class VillageSnowGolemModel extends SnowGolemModel<SnowGolem> {

    /** Minecraft's places, in pixels, y down: the ground, and each part from the one it sits on. */
    private static final float GROUND = 24, UPPER = -11, HEAD = -9, ARM_X = 5, ARM_Y = -7, ARM_Z = 1;
    /** From the shoulder to the end of an arm. */
    private static final float REACH = 10.5F;

    private final ModelPart head, leftArm, rightArm, upper, lower;
    private final Vector3f rightHand = new Vector3f(), leftHand = new Vector3f(), angles = new Vector3f();
    private boolean posed;

    VillageSnowGolemModel(ModelPart root) {
        super(root);
        head = root.getChild("head");
        leftArm = root.getChild("left_arm");
        rightArm = root.getChild("right_arm");
        upper = root.getChild("upper_body");
        lower = root.getChild("lower_body");
    }

    @Override
    public void setupAnim(SnowGolem golem, float walked, float walks, float age, float headYaw, float headPitch) {
        root().getAllParts().forEach(ModelPart::resetPose);
        super.setupAnim(golem, walked, walks, age, headYaw, headPitch);
        SnowGolemStates.Seen seen = SnowGolemStates.of(golem);
        posed = seen != null && com.alex.test.ClientConfig.newGolemLook();
        if (!posed) return;
        float[] p = seen.pose(age, walked, walks);
        float tall = p[TALL], wide = 1 + (1 - tall) * 0.6F;
        Quaternionf low = new Quaternionf().rotateZ(rad(p[SWAY])).rotateX(rad(p[LEAN])).rotateY(rad(p[TURN] * 0.45F));
        Vector3f at = new Vector3f(0, GROUND - p[HOP], 0);
        put(lower, at, low);
        scale(lower, wide, tall);
        at.add(low.transform(new Vector3f(0, UPPER * tall, 0)));
        Quaternionf up = new Quaternionf(low).rotateY(rad(p[TURN] * 0.55F + headYaw * 0.25F)).rotateX(rad(p[BEND]));
        put(upper, at, up);
        scale(upper, wide, tall);
        arm(rightArm, at, up, -1, tall, p[R_UP], p[R_AHEAD], rightHand);
        arm(leftArm, at, up, 1, tall, p[L_UP], p[L_AHEAD], leftHand);
        at.add(up.transform(new Vector3f(0, HEAD * tall, 0)));
        // It keeps its eyes where it looks while the body turns under it.
        put(head, at, new Quaternionf(up).rotateY(rad(headYaw * 0.75F + p[LOOK])).rotateX(rad(headPitch + p[NOD])).rotateZ(rad(p[TILT])));
    }

    private static float rad(float degrees) {
        return degrees * Mth.DEG_TO_RAD;
    }

    private static void scale(ModelPart part, float wide, float tall) {
        part.xScale = part.zScale = wide;
        part.yScale = tall;
    }

    private void put(ModelPart part, Vector3f at, Quaternionf turn) {
        part.setPos(at.x, at.y, at.z);
        turn.getEulerAnglesZYX(angles);
        part.setRotation(angles.x, angles.y, angles.z);
    }

    /** Points an arm: the box runs from the shoulder along its own x. */
    private static void arm(ModelPart arm, Vector3f body, Quaternionf turn, int side, float tall, float up, float ahead, Vector3f hand) {
        Vector3f from = turn.transform(new Vector3f(side * ARM_X, ARM_Y * tall, side * ARM_Z)).add(body);
        float level = Mth.cos(rad(up));
        Vector3f way = turn.transform(new Vector3f(side * level * Mth.cos(rad(ahead)), -Mth.sin(rad(up)), -level * Mth.sin(rad(ahead))));
        float yaw = (float) Math.asin(Mth.clamp(-way.z, -1, 1));
        arm.setPos(from.x, from.y, from.z);
        if (side > 0) arm.setRotation(0, yaw, (float) Mth.atan2(way.y, way.x));
        else arm.setRotation(0, Mth.PI - yaw, (float) Mth.atan2(-way.y, -way.x));
        hand.set(way).mul(REACH).add(from);
    }

    boolean isPosed() {
        return posed;
    }

    /** To the end of an arm, or for {@code both} to the middle between them. */
    void toHand(PoseStack poses, boolean right, boolean both) {
        Vector3f at = both ? new Vector3f(rightHand).add(leftHand).mul(0.5F) : right ? rightHand : leftHand;
        poses.translate(at.x / 16, at.y / 16, at.z / 16);
    }

    ModelPart upper() {
        return upper;
    }
}
