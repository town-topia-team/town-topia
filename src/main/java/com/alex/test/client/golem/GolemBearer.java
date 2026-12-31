package com.alex.test.client.golem;

import com.alex.test.entity.NpcEntity;
import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;

/**
 * Somebody in an iron golem's arms is drawn where the golem's move has him this frame, not where the game has his body. His own clips (DOWN_LIFTED,
 * DOWN_CARRIED, DOWN_LAID) move only his limbs, chest and head: the rest of him lies as he does on the ground, and is put here onto the golem's arms.
 */
public final class GolemBearer {

    /** Ticks he takes from where he lay onto the arms, and from them to where he lies now. */
    private static final float EASES = 6;
    /** A golem that has not been drawn for so long is somewhere else by now: then only where it stands and which way it looks counts, ticks. */
    private static final double OLD = 3;
    /** How the clips have him lying, before he is turned the way he looks (tools/cleric, Carried.lying): his hips' place and turn, blocks. */
    private static final Vector3f LIES_AT = new Vector3f(0, 4 / 16F, 0);
    private static final Quaternionf LIES = new Quaternionf().rotationZYX(90 * Mth.DEG_TO_RAD, -10 * Mth.DEG_TO_RAD, 0);

    /** Where a golem's arms were drawn last, from its own spot. */
    private record Arms(Vector3f at, Quaternionf turn, double when) {}
    private static final Map<IronGolem, Arms> ARMS = new MapMaker().weakKeys().makeMap();

    /** Where he is drawn: his feet's spot in the world and how he is turned. */
    private record Place(Vec3 at, Quaternionf turn) {
        Place to(Place other, float share) {
            return new Place(at.lerp(other.at, share), new Quaternionf(turn).slerp(other.turn, share));
        }
    }

    private static final class Way {
        int by;
        double since = Double.NEGATIVE_INFINITY, seen = Double.NEGATIVE_INFINITY;
        Place from, last;
    }
    private static final Map<NpcEntity, Way> WAYS = new MapMaker().weakKeys().makeMap();

    private GolemBearer() {}

    public static void forget() {
        ARMS.clear();
        WAYS.clear();
    }

    /** The golem's chest was drawn: {@code base} is the stack at its spot, {@code chest} the one in its chest, {@code lies} its load there. */
    static void seen(IronGolem golem, Matrix4f base, Matrix4f chest, double[] lies, double now) {
        if (GolemRider.inAWindow) return;
        ARMS.put(golem, arms(new Matrix4f(base).invert().mul(chest), lies, now));
    }

    private static Arms arms(Matrix4f chest, double[] lies, double now) {
        Matrix4f way = new Matrix4f(chest).translate((float) lies[3] / 16, (float) lies[4] / 16, (float) lies[5] / 16)
                .rotateZ((float) lies[2]).rotateY((float) lies[1]).rotateX((float) lies[0]);
        return new Arms(way.getTranslation(new Vector3f()), way.getUnnormalizedRotation(new Quaternionf()).normalize(), now);
    }

    /** Before he is drawn, {@code scale} his size. True: the stack was pushed and moved. */
    public static boolean begin(NpcEntity npc, PoseStack stack, float partialTick, float scale) {
        int by = npc.borneBy();
        Way way = WAYS.get(npc);
        if (by == 0 && way == null || GolemRider.inAWindow) return false;
        double now = npc.tickCount + partialTick;
        float faces = Mth.rotLerp(partialTick, npc.yBodyRotO, npc.yBodyRot);
        Place own = new Place(npc.getPosition(partialTick), new Quaternionf().rotationY((180 - faces) * Mth.DEG_TO_RAD));
        if (way == null) WAYS.put(npc, way = new Way());
        if (by != way.by) {
            // Seen just now where he was before: from there. Else he is there already.
            way.from = way.last != null && now - way.seen < 5 ? way.last : by == 0 || npc.tickCount < 10 ? null : own;
            way.since = now;
            way.by = by;
        }
        way.seen = now;
        float share = way.from == null ? 1 : (float) Mth.clamp((now - way.since) / EASES, 0, 1);
        share = share * share * (3 - 2 * share);
        Place place = by == 0 ? own : npc.level().getEntity(by) instanceof IronGolem golem ? onArms(golem, partialTick, scale) : null;
        if (place == null) place = way.last == null ? own : way.last;
        else if (share < 1) place = way.from.to(place, share);
        way.last = place;
        if (by == 0 && share >= 1) {
            WAYS.remove(npc);
            return false;
        }
        stack.pushPose();
        stack.translate(place.at.x - own.at.x, place.at.y - own.at.y, place.at.z - own.at.z);
        stack.mulPose(new Quaternionf(place.turn).mul(new Quaternionf(own.turn).invert()));
        return true;
    }

    /** Null: it has nobody in its arms on this screen yet. */
    private static Place onArms(IronGolem golem, float partialTick, float scale) {
        double now = golem.tickCount + partialTick;
        Arms arms = ARMS.get(golem);
        if (arms == null || Math.abs(now - arms.when) > OLD) {
            GolemMotion motion = GolemMotion.of(golem);
            motion.tick(golem);
            double[] lies = motion.bears() ? motion.load(now) : null;
            if (lies == null) return null;
            arms = arms(new Matrix4f().rotationY((180 - Mth.rotLerp(partialTick, golem.yBodyRotO, golem.yBodyRot)) * Mth.DEG_TO_RAD), lies, now);
        }
        // His hips on the arms, turned as they are there: from that back to his feet's spot.
        Quaternionf turn = new Quaternionf(arms.turn).mul(new Quaternionf(LIES).invert());
        Vector3f hips = new Vector3f(LIES_AT).mul(scale).rotate(turn);
        return new Place(golem.getPosition(partialTick).add(arms.at.x - hips.x, arms.at.y - hips.y, arms.at.z - hips.z), turn);
    }
}
