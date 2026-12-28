package com.alex.test.animation;

import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.ChairSeatEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animation.RawAnimation;

import javax.annotation.Nullable;

/**
 * Client: a villager who came to a chair sits down on it instead of being on it at once, from whichever side it came
 * ({@link ChairWay}). The game puts the body on the seat in one step, as it always did; the clip starts on its feet on that
 * side of the chair, and what is left between there and where it really stood (and the way it faced) is drawn on top and
 * eased out over the first {@value #EASE} ticks. Getting up again: {@link ChairRise}.
 */
public final class ChairArrival {

    private static final int EASE = 10;
    /**
     * Seen for so long before it sat, or it sat already: whoever comes into view on a chair (a player who joins or is
     * teleported) is there for a tick or two before the game says what it rides.
     */
    private static final int KNOWN = 10;
    /** The seat height the clips were made on, in blocks (WoodenChairBlock; the tall chair's is lower). */
    private static final double SEAT = 0.5;

    private boolean sat;
    private int stoodAt = Integer.MIN_VALUE / 2;
    private Vec3 stood = Vec3.ZERO;
    private float faced;

    private double began = Double.NEGATIVE_INFINITY;
    private int lasts;
    @Nullable private RawAnimation clip;
    /** How much higher it is drawn at first on a chair whose seat is lower than the one the clip was made for. */
    private double lift;
    private Vec3 left = Vec3.ZERO, spot = Vec3.ZERO;
    private float turn;

    /** Every tick, and before each picture: the first look at it on a chair decides. {@code now} = its age in ticks. */
    public void look(NpcEntity npc, double now) {
        if (!(npc.getVehicle() instanceof ChairSeatEntity seat)) {
            sat = false;
            began = Double.NEGATIVE_INFINITY;
            stoodAt = npc.tickCount;
            stood = npc.position();
            faced = npc.yBodyRot;
            return;
        }
        // A meal, a book or a talk that has the body at once: no clip shows then, so nothing may be drawn as if it did.
        // A shut book under the arm (LIB_CARRY) has that arm only.
        boolean free = npc.getAnimation() == VillagerAnimationState.IDLE || npc.getAnimation() == VillagerAnimationState.CHAIR_SIT
                || npc.getAnimation() == VillagerAnimationState.LIB_CARRY;
        if (!free) began = Double.NEGATIVE_INFINITY;
        if (sat) return;
        sat = true;
        if (npc.tickCount - stoodAt <= 2) com.alex.test.client.PlayerGlance.sitsDown(npc);
        if (!free || npc.tickCount < KNOWN || npc.tickCount - stoodAt > 2 || !npc.usesChairClips() || Math.abs(stood.y - seat.chairPos().getY()) > 0.1) return;
        // The game moves it onto the seat with its next tick, sliding there from where it stood: at once.
        Vec3 was = npc.position();
        seat.positionRider(npc);
        boolean child = npc.getProfession() == Profession.CHILD;
        ChairWay way = way(npc.level(), seat.chairPos(), stood, npc.position(), npc.yBodyRot, child);
        // Only grown-ups at the front have more than one way; the same on every client.
        clip = way == null ? null : EverydayClips.once(way.downClip(child, ChairWay.style(npc.isWeary(),
                StandStyle.roll(npc.getUUID().getLeastSignificantBits(), 0xC4A1L, npc.level().getGameTime() / 200))));
        if (clip == null && way != null) clip = EverydayClips.once(way.downClip(child, ChairWay.Style.PLAIN));
        if (clip == null) {
            npc.setPos(was);
            return;
        }
        npc.setOldPosAndRot();
        npc.yBodyRotO = npc.yBodyRot;
        npc.yHeadRotO = npc.yHeadRot;
        began = now;
        lasts = ChairWay.BLEND + way.downTicks(child);
        lift = npc.level().getBlockState(seat.chairPos()).getBlock() instanceof WoodenChairBlock chair
                ? Math.max(0, SEAT - chair.seatMountHeight()) : 0;
        spot = ChairRise.place(way, child, npc.yBodyRot);
        left = new Vec3(stood.x - npc.getX() - spot.x, 0, stood.z - npc.getZ() - spot.z);
        turn = Mth.wrapDegrees(faced - npc.yBodyRot - way.facesDown(child));
    }

    /**
     * The side of the chair somebody stands on, or null.
     *
     * @param sits where the sitter's place on it is, and {@code yaw} the way the chair looks
     */
    @Nullable
    public static ChairWay way(Level level, BlockPos chair, Vec3 stands, Vec3 sits, float yaw, boolean child) {
        Vec3 front = Vec3.directionFromRotation(0f, yaw), right = Vec3.directionFromRotation(0f, yaw + 90f);
        Vec3 off = new Vec3(stands.x - sits.x, 0, stands.z - sits.z);
        Direction ahead = Direction.fromYRot(yaw);
        return ChairWay.from(off.dot(right), off.dot(front), child,
                passable(level, chair.relative(ahead.getClockWise())), passable(level, chair.relative(ahead.getCounterClockWise())));
    }

    private static boolean passable(Level level, BlockPos beside) {
        return level.getBlockState(beside).getCollisionShape(level, beside).isEmpty();
    }

    /** The clip while it is on, else null. */
    @Nullable
    public RawAnimation clip(double now) {
        return on(now) ? clip : null;
    }

    /** Whether the clip is on. */
    public boolean on(double now) {
        return now - began < lasts;
    }

    /** Whether there is still something between the clip and where it stood. */
    public boolean slides(double now) {
        return now - began < (lift > 0 ? lasts : EASE);
    }

    /** How much further round it is drawn now, in degrees. */
    public float turn(double now) {
        return turn * rest(now, EASE);
    }

    /** How far off the seat it is drawn now: the way left, about the spot it stands on, which is what it turns on. */
    public Vec3 shift(double now) {
        float yaw = -turn(now) * Mth.DEG_TO_RAD;
        return left.scale(rest(now, EASE)).add(spot).subtract(spot.yRot(yaw))
                .add(0, lift * rest(now - ChairWay.BLEND, lasts - ChairWay.BLEND), 0);
    }

    private float rest(double now, int ticks) {
        float u = Mth.clamp((float) ((now - began) / ticks), 0f, 1f);
        return 1f - u * u * (3f - 2f * u);
    }
}
