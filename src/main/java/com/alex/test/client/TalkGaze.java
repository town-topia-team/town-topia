package com.alex.test.client;

import com.alex.test.animation.HeadTurn;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.social.TalkMoves;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;

import java.util.function.Function;

/**
 * Who talks, or stands or sits by and watches a talk, turns his head to the other: the villager model draws no head turning
 * of its own, and on a chair the body cannot turn. Laid over whatever the clip does with the head (as
 * {@link EnchanterTranceLook}), towards where the server lets him look. Everyone else's head is left alone.
 */
public final class TalkGaze {

    private TalkGaze() {}

    /** Client, every tick of every villager. */
    public static void tick(NpcEntity npc) {
        boolean looks = npc.looksAtTalker();
        if (!looks && npc.gazeYaw == 0f && npc.gazePitch == 0f && npc.gazeYawBefore == 0f && npc.gazePitchBefore == 0f) return;
        float yaw = 0f, pitch = 0f;
        if (looks) {
            TalkMoves.Move move = TalkMoves.of(npc.getAnimation());
            float share = move != null && move.kind() == TalkMoves.Kind.SPEAK ? HeadTurn.SPEAKING : 1f;
            // On a chair vanilla has just turned the body after the still head; the seat puts it back only after this tick
            // (ChairSeatEntity.positionRider). The tick began with the chair's facing, kept in yBodyRotO.
            float body = npc.isChairSeated() ? npc.yBodyRotO : npc.yBodyRot;
            yaw = HeadTurn.aim(Mth.wrapDegrees(npc.getYHeadRot() - body), share, HeadTurn.MOST_YAW);
            pitch = HeadTurn.aim(-npc.getXRot(), share, HeadTurn.MOST_PITCH);
        }
        npc.gazeYawBefore = npc.gazeYaw;
        npc.gazePitchBefore = npc.gazePitch;
        npc.gazeYaw = HeadTurn.ease(npc.gazeYaw, yaw);
        npc.gazePitch = HeadTurn.ease(npc.gazePitch, pitch);
    }

    /**
     * After the clips have posed the bones ({@link VillagerGeoModel}). Yaw to his right, pitch up. The pose of this draw is in
     * {@code snapshots} (26.3: the bones themselves never change): read from there, and the head's new turn goes there.
     */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, BoneSnapshots snapshots, float partialTick) {
        if (npc.gazeYaw == 0f && npc.gazePitch == 0f && npc.gazeYawBefore == 0f && npc.gazePitchBefore == 0f) return;
        GeoBone head = bones.apply("head");
        if (head == null) return;
        Quaternionf chest = new Quaternionf();
        for (GeoBone bone = head.parent(); bone != null; bone = bone.parent()) chest.premul(turnOf(bone, snapshots));
        Quaternionf inRoom = new Quaternionf(chest).mul(turnOf(head, snapshots));
        // Where the clip alone has his face: the model looks along -z.
        Vector3f face = inRoom.transform(new Vector3f(0f, 0f, -1f));
        float clipYaw = (float) Math.toDegrees(Math.atan2(face.x, -face.z));
        float clipPitch = (float) Math.toDegrees(Math.asin(Mth.clamp(face.y, -1f, 1f)));
        // Face down on his knees or up at the sky there is no side he looks to.
        if (Math.abs(clipPitch) > 70f) clipYaw = 0f;
        float yaw = HeadTurn.besideClip(Mth.lerp(partialTick, npc.gazeYawBefore, npc.gazeYaw), clipYaw, false);
        float pitch = HeadTurn.besideClip(Mth.lerp(partialTick, npc.gazePitchBefore, npc.gazePitch), clipPitch, true);
        // Up or down about the line through his ears, then round about the upright: a head the clip tilts keeps its tilt.
        float side = -clipYaw * Mth.DEG_TO_RAD;
        Quaternionf turned = new Quaternionf(chest).conjugate()
                .rotateY(-yaw * Mth.DEG_TO_RAD)
                .rotateY(side).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(-side)
                .mul(inRoom);
        // Through a matrix: joml reads these angles wrongly from a quaternion.
        Vector3f angles = new Matrix3f().set(turned).getEulerAnglesZYX(new Vector3f());
        // A snapshot holds what is added to the bone's own rest turn. It is this draw's alone: nothing to take back after.
        var pose = snapshots.get(head);
        pose.setRotX(angles.x - head.baseRotX()).setRotY(angles.y - head.baseRotY());
        // PORT-CHECK: setRotZ is taken to exist beside setRotX and setRotY; only those two, and getRotZ, were seen in use.
        pose.setRotZ(angles.z - head.baseRotZ());
    }

    /**
     * How a bone is turned within the one it hangs on in this draw, the way GeckoLib turns it: its rest turn plus what the
     * clips (and whoever posed by hand before) added.
     */
    private static Quaternionf turnOf(GeoBone bone, BoneSnapshots snapshots) {
        // PORT-CHECK: taken that the snapshots already hold the clips' turns when the renderer asks for changes
        // (adjustModelBonesForRender); the 26.3 code so far only wrote to them there and never read them.
        var pose = snapshots.get(bone);
        return new Quaternionf().rotationZYX(bone.baseRotZ() + pose.getRotZ(), bone.baseRotY() + pose.getRotY(),
                bone.baseRotX() + pose.getRotX());
    }
}
