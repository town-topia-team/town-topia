package com.alex.test.animation;

import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.ChairSeatEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animation.RawAnimation;

import javax.annotation.Nullable;

/**
 * Client: getting up from a chair, the mirror of {@link ChairArrival}. The server has put the villager on the floor beside
 * the chair in one step, as it always did, and keeps it from walking off for as long as the clip lasts (NpcEntity
 * {@code standUpFromChair}). Here it is drawn on the seat still, and the clip takes the body over to that spot; what is left
 * between the clip's last place and where it really stands is eased in over the last {@value #EASE} ticks, and the way it
 * faces over the {@value #TAIL} ticks after.
 */
public final class ChairRise {

    private static final int EASE = 10, TAIL = 8;
    /** Off the seat longer ago than this when it is said to get up: too late to show. */
    private static final int LATE = 3;
    private static final double SEAT = 0.5;

    /** The seat it was last seen on. */
    private Vec3 seat = Vec3.ZERO;
    private float seatYaw;
    private double seatLift;
    private int seenAt = Integer.MIN_VALUE / 2;

    private byte code;
    @Nullable private ChairWay way;
    private double began = Double.NEGATIVE_INFINITY;
    private int lasts;
    private boolean child;
    private double lift;

    /** Every tick and before each picture. {@code says}: what the server says, 0 for nothing. */
    public void look(NpcEntity npc, byte says, double now) {
        if (npc.getVehicle() instanceof ChairSeatEntity on) {
            seat = npc.position();
            seatYaw = npc.yBodyRotO;
            seenAt = npc.tickCount;
            seatLift = npc.level().getBlockState(on.chairPos()).getBlock() instanceof WoodenChairBlock chair
                    ? Math.max(0, SEAT - chair.seatMountHeight()) : 0;
            // The number can come a moment before it is off the seat: it is read again then.
            stop();
            code = 0;
            return;
        }
        if (says == code) return;
        code = says;
        if (says == 0) {
            // Cut short, or over here a little later than there: a clip as good as done plays out.
            if (now - began < lasts - 3) stop();
            return;
        }
        ChairWay to = ChairWay.of(says);
        if (to == null || npc.tickCount - seenAt > LATE) return;
        child = npc.getProfession() == Profession.CHILD;
        clip = EverydayClips.once(to.upClip(child, ChairWay.styleOf(says)));
        if (clip == null) return;
        way = to;
        began = now;
        lift = seatLift;
        lasts = ChairWay.BLEND + to.upTicks();
    }

    @Nullable private RawAnimation clip;

    private void stop() {
        way = null;
        began = Double.NEGATIVE_INFINITY;
    }

    /** The clip while it is on, else null. */
    @Nullable
    public RawAnimation clip(double now) {
        return on(now) ? clip : null;
    }

    public boolean on(double now) {
        return way != null && now - began < lasts;
    }

    /** Whether it is drawn anywhere else, or facing another way, than it stands. */
    public boolean slides(double now) {
        return way != null && now - began < lasts + TAIL;
    }

    /** The way the body is drawn facing. */
    public float yaw(double now, float stands) {
        if (on(now)) return seatYaw;
        return stands + Mth.wrapDegrees(seatYaw + way.faces - stands) * rest(now - began - lasts, TAIL);
    }

    /** From where it stands ({@code at}) to where it is drawn. */
    public Vec3 shift(double now, Vec3 at) {
        if (!on(now)) return Vec3.ZERO;
        Vec3 there = seat.add(place(way, child, seatYaw));
        Vec3 left = new Vec3(at.x - there.x, 0, at.z - there.z).scale(1f - rest(now - began - (lasts - EASE), EASE));
        return seat.subtract(at).add(left).add(0, lift * (1f - rest(now - began - ChairWay.BLEND, way.upTicks())), 0);
    }

    /** A way's place on the floor, from the sitter's, in the world. */
    static Vec3 place(ChairWay way, boolean child, float yaw) {
        return Vec3.directionFromRotation(0f, yaw).scale(way.front(child))
                .add(Vec3.directionFromRotation(0f, yaw + 90f).scale(way.right()));
    }

    private static float rest(double since, int ticks) {
        float u = Mth.clamp((float) (since / ticks), 0f, 1f);
        return 1f - u * u * (3f - 2f * u);
    }
}
