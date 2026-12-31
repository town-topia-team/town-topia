package com.alex.test.client.golem;

import com.google.common.collect.MapMaker;
import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.golem.GolemSeat;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.Map;
import java.util.function.Function;

/**
 * The one on the golem's shoulder is drawn on the seat as the golem's move has it this frame, not where the game has his box: leaning,
 * slamming and running with it. And the way up over its hand, and down again.
 */
public final class GolemRider {

    /** From his feet to what he sits on, blocks; how long the way up and the way down are drawn, ticks. */
    private static final float SITS_AT = 10 / 16F, UP_TICKS = 16, DOWN_TICKS = 8;
    /** Its hand while it kneels: to its right, up, ahead, blocks. */
    private static final double HAND_RIGHT = 0.95, HAND_UP = 0.65, HAND_AHEAD = 0.45;
    private static final ResourceLocation CLIPS = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "animations/sculptor.animation.json");
    /** What he does up there (tools/sculptor, SeatClips): while it fights, while it walks, and the ones he goes through while it stands, with their lengths, ticks. */
    private static final String SIT = "golem_seat_watch";
    private static final RawAnimation BRACE = RawAnimation.begin().thenLoop("golem_seat_brace"), RIDE = RawAnimation.begin().thenLoop("golem_seat_ride");
    private static final RawAnimation[] RESTS = {RawAnimation.begin().thenLoop("golem_seat_watch"), RawAnimation.begin().thenLoop("golem_seat_ease"), RawAnimation.begin().thenLoop("golem_seat_lean")};
    private static final int[] REST_TICKS = {180, 180, 160};
    private static final int BRACE_TICKS = 30, RIDE_TICKS = 24;
    private static final String[] LEGS = {"left_leg", "left_shin", "right_leg", "right_shin"};
    /** How far his legs follow him to its head's side and to the other, degrees. */
    private static final float LEGS_LEFT = -40, LEGS_RIGHT = 55;
    /** After a shot his legs are still held in the chair for so long, then given back to the clip he sits in, ticks. */
    private static final float LEGS_HELD = 10, LEGS_GIVEN = 5;

    /** Where a golem's seat was drawn last: from its own spot, and which way is up on it. */
    private record Seat(Vector3f at, Vector3f up) {}
    private static final Map<IronGolem, Seat> SEATS = new MapMaker().weakKeys().makeMap();

    private static final class Way {
        IronGolem golem;
        Vec3 from = Vec3.ZERO, last;
        double began, left = Double.NEGATIVE_INFINITY;
        /** The clip he sits in, since when at least until when; the round of rests and where he is in it. */
        RawAnimation clip;
        int until, round = -1;
        /** When something else than sitting was last played, and how much his legs are held for it. */
        double busyAt = Double.NEGATIVE_INFINITY, seenAt;
        float held;
    }
    private static final Map<NpcEntity, Way> WAYS = new MapMaker().weakKeys().makeMap();

    /** A window draws the golem turned as it likes, and nobody sits on it there: that place is not the one in the world. */
    public static boolean inAWindow;

    private GolemRider() {}

    /** This client leaves the world: a way points at its golem, and that at the whole world. */
    public static void forget() {
        SEATS.clear();
        WAYS.clear();
    }

    /** The seat's middle was drawn: {@code now} is the stack there in Minecraft's golem model, {@code base} the one at the golem's spot. */
    static void seen(IronGolem golem, Matrix4f base, Matrix4f now) {
        if (inAWindow) return;
        Matrix4f way = new Matrix4f(base).invert().mul(now);
        SEATS.put(golem, new Seat(way.transformPosition(new Vector3f()), way.transformDirection(new Vector3f(0, -1, 0)).normalize()));
    }

    /** Before he is drawn. True: the stack was pushed and moved. */
    public static boolean begin(NpcEntity npc, PoseStack stack, float partialTick) {
        Way way = WAYS.get(npc);
        boolean up = npc.getVehicle() instanceof IronGolem;
        if (way == null) {
            if (!up && npc.getProfession() != Profession.ARCHER) return false;
            WAYS.put(npc, way = new Way());
        }
        Vec3 own = npc.getPosition(partialTick);
        double now = npc.tickCount + partialTick;
        if (!up) {
            if (way.golem != null) {
                way.golem = null;
                way.clip = null;
                way.left = now;
                way.from = way.last == null ? own : way.last;
            }
            float done = (float) (now - way.left) / DOWN_TICKS;
            if (done < 0 || done >= 1) {
                way.last = own;
                return false;
            }
            Vec3 at = way.from.lerp(own, done).add(0, Mth.sin(done * Mth.PI) * 0.35, 0);
            stack.pushPose();
            stack.translate(at.x - own.x, at.y - own.y, at.z - own.z);
            return true;
        }
        IronGolem golem = (IronGolem) npc.getVehicle();
        if (way.golem != golem) {
            way.golem = golem;
            way.began = now;
            // Already up there when he comes into view: no way to draw.
            way.from = way.last == null || way.last.distanceToSqr(golem.position()) > 16 ? null : way.last;
        }
        Seat seat = SEATS.get(golem);
        Vec3 spot = golem.getPosition(partialTick);
        Vec3 at = seat == null ? own.add(0, 2.4 - GolemSeat.UP, 0) : spot.add(seat.at.x, seat.at.y, seat.at.z);
        float done = way.from == null ? 1 : (float) Mth.clamp((now - way.began) / UP_TICKS, 0, 1), sits = Mth.clamp(done * 2.5F - 1.5F, 0, 1);
        Quaternionf lean = seat == null ? new Quaternionf() : new Quaternionf().rotationTo(new Vector3f(0, 1, 0), seat.up);
        lean = new Quaternionf().slerp(lean, sits);
        if (done < 1) {
            float turn = golem.yBodyRot * Mth.DEG_TO_RAD;
            double big = golem.getScale(), right = HAND_RIGHT * big, ahead = HAND_AHEAD * big;
            Vec3 hand = spot.add(-Mth.cos(turn) * right - Mth.sin(turn) * ahead, HAND_UP * big + SITS_AT, -Mth.sin(turn) * right + Mth.cos(turn) * ahead), feet = way.from.add(0, SITS_AT, 0);
            float half = done < 0.5F ? done * 2 : done * 2 - 1;
            // Two jumps, the second one longer: onto its hand, off it onto the seat.
            at = (done < 0.5F ? feet.lerp(hand, half) : hand.lerp(at, half)).add(0, Mth.sin(half * Mth.PI) * (done < 0.5F ? 0.3 : 0.45), 0);
        }
        way.last = at.add(0, -SITS_AT, 0);
        stack.pushPose();
        stack.translate(at.x - own.x, at.y - own.y, at.z - own.z);
        stack.mulPose(lean);
        stack.translate(0, -SITS_AT, 0);
        return true;
    }

    /** What he sits in now; null while he is still on the way up. */
    public static RawAnimation clip(NpcEntity npc, IronGolem golem) {
        Way way = WAYS.get(npc);
        if (way == null || way.golem != golem || way.from != null && npc.tickCount - way.began < UP_TICKS * 0.6F) return null;
        GolemMotion motion = GolemMotion.of(golem);
        int now = npc.tickCount;
        RawAnimation wants = motion.isAtWork() ? BRACE : motion.pace() > 0.35 ? RIDE : null;
        if (wants != null) {
            if (way.clip != wants && (wants == BRACE || way.clip != BRACE || now >= way.until)) way.clip = wants;
            if (way.clip == wants) way.until = now + (wants == BRACE ? BRACE_TICKS : RIDE_TICKS);
        } else if (way.clip == null || now >= way.until) {
            // Every rest once before any comes again; where he begins is his own.
            way.round = way.round < 0 ? Math.floorMod(npc.getUUID().hashCode() + now, RESTS.length) : (way.round + 1) % RESTS.length;
            way.clip = RESTS[way.round];
            way.until = now + REST_TICKS[way.round];
        }
        return way.clip;
    }

    /** Once a frame after his bones are posed: whatever else he does up there, his legs sit. */
    public static void legs(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        if (!(npc.getVehicle() instanceof IronGolem golem)) return;
        Way way = WAYS.get(npc);
        float done = way == null || way.from == null ? 1 : (float) Mth.clamp((npc.tickCount + partialTick - way.began) / UP_TICKS, 0, 1), sits = Mth.clamp(done * 2.5F - 1.5F, 0, 1);
        double now = npc.tickCount + partialTick;
        if (way != null) {
            if (npc.getAnimation() != VillagerAnimationState.IDLE && npc.getAnimation() != VillagerAnimationState.WALK) way.busyAt = now;
            float step = (float) Mth.clamp(now - way.seenAt, 0, 5) / LEGS_GIVEN;
            way.seenAt = now;
            way.held = Mth.clamp(way.held + (now - way.busyAt < LEGS_HELD ? step : -step), 0, 1);
            sits *= way.held;
        }
        if (sits <= 0) return;
        GeoBone body = bones.apply("body");
        // The way he looks against the way the golem looks; the legs only go some of it, or they would be in its head.
        float turn = Mth.wrapDegrees(npc.yBodyRot - golem.yBodyRot), back = turn - Mth.clamp(turn, LEGS_LEFT, LEGS_RIGHT);
        float round = back * Mth.DEG_TO_RAD - (body == null ? 0 : body.getRotY());
        com.alex.test.client.AimWalkLegs.pose(CLIPS, SIT, 0, LEGS, round, sits, bones);
    }
}
