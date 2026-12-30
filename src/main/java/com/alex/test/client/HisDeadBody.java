package com.alex.test.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** How one of His Dead stands: Minecraft's own villager, and ten people of one old village who are not alike. */
final class HisDeadBody {

    /**
     * {@code clothes}, {@code job}: which of Minecraft's pictures it wears (no job: ""), {@code hat}: the job has a whole hat. {@code size}: next to a villager.
     * {@code stoop}: leans forward, {@code turn}: stands turned from the bell, {@code tilt}, {@code nod}: how the head is held, {@code arms}: how high (all degrees).
     */
    record Person(String clothes, String job, boolean hat, float size, float stoop, float turn, float tilt, float nod, float arms) {
        boolean isChild() {
            return size < 0.7F;
        }
    }

    static final int CHILD = 3;
    static final Person[] PEOPLE = {
            new Person("plains", "farmer", true, 1.0F, 2, 8, 0, 2, 0),
            new Person("taiga", "", false, 0.9F, 13, -6, 5, -4, -10),
            new Person("snow", "cleric", false, 1.05F, 0, 0, 0, 8, -22),
            new Person("plains", "", false, 0.58F, 0, 0, 9, -4, 8),
            new Person("savanna", "", false, 0.96F, 3, -14, -7, 3, 4),
            new Person("plains", "shepherd", true, 0.93F, 5, 10, 4, 6, -4),
            new Person("swamp", "", false, 1.02F, 4, 5, -4, 10, 6),
            new Person("plains", "mason", false, 1.07F, -2, -8, 2, 0, 5),
            new Person("taiga", "fisherman", true, 0.97F, 7, 12, -5, 0, -6),
            new Person("plains", "librarian", true, 0.95F, 9, -10, 3, 5, -14)};

    private static final float RAD = (float) (Math.PI / 180);
    /** They lean from here (the robe's lower half, model pixels from the neck down): from the hip the robe would swing off the legs. */
    private static final float HIP = 16;
    /** The deepest of the bow: body and head. */
    private static final float BOWS = 24, HEAD_BOWS = 34;
    /** A child's head is bigger, as Minecraft has it for young ones. */
    private static final float CHILD_HEAD = 1.28F;

    private final ModelPart root, head, body, arms;

    HisDeadBody(ModelPart villager) {
        root = villager;
        head = villager.getChild("head");
        body = villager.getChild("body");
        arms = villager.getChild("arms");
    }

    /**
     * Stands it there. {@code time}: ticks, for breath and sway. {@code looks}: the head's turn from the body to its left or right as Minecraft counts it,
     * {@code down}: how far it looks down. {@code hangs}, {@code bow}: 0 to 1, head hanging while it rises, the bow at the end.
     */
    void pose(int who, double time, float looks, float down, float hangs, float bow) {
        Person one = PEOPLE[who];
        head.resetPose();
        body.resetPose();
        arms.resetPose();
        float breath = (float) Math.sin(time * 2 * Math.PI / (66 + who * 5) + who * 2.4);
        // Who stoops already bows less, or the robe would hang out behind.
        float lean = one.stoop * (1 - 0.8F * bow) + BOWS * bow + breath * 0.5F;
        lean(head, lean);
        lean(body, lean);
        lean(arms, lean);
        arms.y -= breath * 0.18F;
        arms.xRot += (one.arms + breath * 1.6F - 6 * bow) * RAD;
        head.y -= breath * 0.1F;
        float calm = 1 - Math.max(hangs, bow);
        head.xRot = (Math.min(60, down * calm + one.nod + hangs * 36 + bow * HEAD_BOWS + BOWS * bow * 0.6F) + breath * 0.7F) * RAD;
        head.yRot = looks * calm * RAD;
        head.zRot = (one.tilt * calm + breath * 0.5F) * RAD;
        if (one.isChild()) head.xScale = head.yScale = head.zScale = CHILD_HEAD;
    }

    /** Turns a part and where it hangs round the hip. */
    private static void lean(ModelPart part, float degrees) {
        float sin = (float) Math.sin(degrees * RAD), cos = (float) Math.cos(degrees * RAD), y = part.y - HIP, z = part.z;
        part.y = HIP + y * cos - z * sin;
        part.z = y * sin + z * cos;
        part.xRot += degrees * RAD;
    }

    /** From its feet on the ground: turned, swaying, as big as it is. The numbers are those of Minecraft's own villager. */
    static void place(PoseStack pose, int who, double time, float yaw) {
        double beat = time * 2 * Math.PI / (112 + who * 9) + who * 1.7;
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(beat) * 1.1F));
        pose.mulPose(Axis.XP.rotationDegrees((float) Math.sin(beat * 0.73 + 1) * 0.7F));
        float size = 0.9375F * PEOPLE[who].size;
        pose.scale(-size, -size, size);
        pose.translate(0, -1.501F, 0);
    }

    void draw(PoseStack pose, VertexConsumer to, int light, int colour) {
        root.render(pose, to, light, OverlayTexture.NO_OVERLAY, colour);
    }
}
