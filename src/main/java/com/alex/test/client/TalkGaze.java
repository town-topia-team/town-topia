package com.alex.test.client;

import com.alex.test.animation.HeadTurn;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.LibraryMoves;
import com.alex.test.village.social.TalkMoves;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.function.Function;

/**
 * Who talks, or stands or sits by and watches a talk, turns his head to the other, and so does a tavern guest to what he looks at: the villager model draws no head turning
 * of its own, and on a chair the body cannot turn. Laid over whatever the clip does with the head (as
 * {@link EnchanterTranceLook}), towards where the server lets him look. Everyone else's head is left alone.
 */
public final class TalkGaze {

    private TalkGaze() {}

    /** Client, every tick of every villager. */
    public static void tick(NpcEntity npc) {
        net.minecraft.world.entity.Entity greeted = npc.greeted();
        com.alex.test.animation.ShortMove move0 = npc.greetingMove();
        float chest = GreetLayer.tick(npc, greeted, move0);
        boolean leisure = greeted == null && !npc.looksAtTalker() && npc.showsLook();
        boolean looks = greeted == null && (leisure || npc.looksAtTalker());
        net.minecraft.world.entity.Entity glance = looks || greeted != null ? null
                : npc.shortMove() != null ? npc.glance().at : PlayerGlance.target(npc);
        // On its way: a place it looks at.
        net.minecraft.world.phys.Vec3 place = looks || greeted != null || glance != null ? null : npc.glance().point;
        if (!looks && greeted == null && glance == null && place == null && npc.gazeYaw == 0f && npc.gazePitch == 0f && npc.gazeYawBefore == 0f && npc.gazePitchBefore == 0f) {
            npc.glance().overBook = false;
            return;
        }
        float yaw = 0f, pitch = 0f;
        if (looks || greeted != null || place != null) npc.glance().overBook = false;
        if (looks) {
            TalkMoves.Move move = TalkMoves.of(npc.getAnimation());
            float share = leisure ? npc.getAnimation().tavernLook()
                    : move != null && move.kind() == TalkMoves.Kind.SPEAK ? HeadTurn.SPEAKING : 1f;
            // On a chair vanilla has just turned the body after the still head; the seat puts it back only after this tick
            // (ChairSeatEntity.positionRider). The tick began with the chair's facing, kept in yBodyRotO.
            float body = npc.isChairSeated() ? npc.yBodyRotO : npc.yBodyRot;
            yaw = HeadTurn.aim(Mth.wrapDegrees(npc.getYHeadRot() - body), share, HeadTurn.MOST_YAW);
            pitch = HeadTurn.aim(-npc.getXRot(), share, HeadTurn.MOST_PITCH);
        } else if (greeted != null) {
            PlayerGlance.rests(npc);
            // Before and after the move the whole way; on the wave of the talks the clip has a say.
            float share = move0 != null ? move0.look : npc.isWaving() ? 0.8f : 1f, off = PlayerGlance.off(npc, greeted);
            // Past them: the head does not go round further than a neck does, it lets them go.
            if (Math.abs(off) < 110f) {
                yaw = HeadTurn.aim(off - chest, share, HeadTurn.MOST_YAW);
                pitch = HeadTurn.aim(PlayerGlance.up(npc, greeted), share, HeadTurn.MOST_PITCH);
            }
        } else if (glance != null) {
            // At the player not the whole way: a glance, no stare.
            float share = glance instanceof net.minecraft.world.entity.player.Player ? PlayerGlance.SHARE : 1f;
            yaw = HeadTurn.aim(PlayerGlance.off(npc, glance), share, HeadTurn.MOST_YAW);
            float up = PlayerGlance.up(npc, glance);
            npc.glance().overBook = LibraryMoves.isCalm(npc.getAnimation());
            if (npc.glance().overBook) {
                npc.glance().up = Mth.clamp(up, -HeadTurn.MOST_PITCH, HeadTurn.MOST_PITCH);
                pitch = HeadTurn.lift(npc.glance().up);
            } else pitch = HeadTurn.aim(up, share, HeadTurn.MOST_PITCH);
        } else if (place != null) {
            yaw = HeadTurn.aim(WalkLayer.off(npc, place), 0.9f, HeadTurn.MOST_YAW);
            pitch = HeadTurn.aim(WalkLayer.up(npc, place), 0.9f, HeadTurn.MOST_PITCH);
        }
        // A glance, and back to straight ahead: softly, walking or just come to a stop, or the head darts.
        boolean softly = greeted == null && !looks;
        if (softly && npc.walksNow()) pitch = Mth.clamp(pitch, -HeadTurn.WALKING_PITCH, HeadTurn.WALKING_PITCH);
        float yawNow = npc.gazeYaw, pitchNow = npc.gazePitch;
        npc.gazeYaw = softly ? HeadTurn.softly(npc.gazeYawBefore, yawNow, yaw) : HeadTurn.ease(yawNow, yaw);
        npc.gazePitch = softly ? HeadTurn.softly(npc.gazePitchBefore, pitchNow, pitch) : HeadTurn.ease(pitchNow, pitch);
        npc.gazeYawBefore = yawNow;
        npc.gazePitchBefore = pitchNow;
    }

    /** After the clips have posed the bones ({@link VillagerGeoModel}). Yaw to his right, pitch up. */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        if (npc.gazeYaw == 0f && npc.gazePitch == 0f && npc.gazeYawBefore == 0f && npc.gazePitchBefore == 0f) return;
        GeoBone head = bones.apply("head");
        if (head == null) return;
        Quaternionf chest = new Quaternionf();
        for (GeoBone bone = head.getParent(); bone != null; bone = bone.getParent()) chest.premul(turnOf(bone));
        Quaternionf inRoom = new Quaternionf(chest).mul(turnOf(head));
        // Where the clip alone has his face: the model looks along -z.
        Vector3f face = inRoom.transform(new Vector3f(0f, 0f, -1f));
        float clipYaw = (float) Math.toDegrees(Math.atan2(face.x, -face.z));
        float clipPitch = (float) Math.toDegrees(Math.asin(Mth.clamp(face.y, -1f, 1f)));
        // Face down on his knees or up at the sky there is no side he looks to.
        if (Math.abs(clipPitch) > 70f) clipYaw = 0f;
        float yaw = HeadTurn.besideClip(Mth.lerp(partialTick, npc.gazeYawBefore, npc.gazeYaw), clipYaw, false);
        float lifted = Mth.lerp(partialTick, npc.gazePitchBefore, npc.gazePitch);
        if (npc.glance().overBook) {
            lifted = HeadTurn.overBook(lifted, npc.glance().up, clipPitch);
            // Off the lines, or they would dart from side to side in the other's face.
            GeoBone eyes = LibraryMoves.isCalm(npc.getAnimation()) ? bones.apply("eyes") : null;
            if (eyes != null) {
                eyes.setPosX(eyes.getPosX() * (1f - HeadTurn.eyesUp(lifted)));
                eyes.resetStateChanges();
            }
        }
        float pitch = HeadTurn.besideClip(lifted, clipPitch, true);
        // Up or down about the line through his ears, then round about the upright: a head the clip tilts keeps its tilt.
        float side = -clipYaw * Mth.DEG_TO_RAD;
        Quaternionf turned = new Quaternionf(chest).conjugate()
                .rotateY(-yaw * Mth.DEG_TO_RAD)
                .rotateY(side).rotateX(pitch * Mth.DEG_TO_RAD).rotateY(-side)
                .mul(inRoom);
        // Through a matrix: joml reads these angles wrongly from a quaternion.
        Vector3f angles = new Matrix3f().set(turned).getEulerAnglesZYX(new Vector3f());
        head.setRotX(angles.x);
        head.setRotY(angles.y);
        head.setRotZ(angles.z);
        // Not the clip's doing: left marked, the next villager posed on this bone would keep the turn (StandIn).
        head.resetStateChanges();
    }

    /** How a bone is turned within the one it hangs on, the way GeckoLib turns it. */
    private static Quaternionf turnOf(GeoBone bone) {
        return new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX());
    }
}
