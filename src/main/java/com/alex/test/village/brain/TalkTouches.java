package com.alex.test.village.brain;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.TalkClips;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.TalkMoves.Move;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.TalkRoom;
import com.alex.test.village.social.TalkTouch;
import com.alex.test.village.social.TalkTouch.Bond;
import com.alex.test.village.social.TalkTouch.Hat;
import com.alex.test.village.social.TalkTouch.Meeting;
import com.alex.test.village.social.TalkTouch.Planned;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirtPathBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Brings two who talk together for the touches of their talk ({@link TalkTouch}): one object for both sides, made with the
 * talk. Shortly before the line a touch belongs to they step up to one block apart, face each other exactly and start
 * their clips in the same tick; afterwards each steps back to where he stood as soon as he has nothing to say or show.
 *
 * <p>Two who begin a talk too near to each other for its moves ({@link TalkRoom}) first step apart, with or without a
 * touch to come; the first line's move waits for that. Without room for it they stay, and {@link TalkActor} keeps them to
 * small moves.
 *
 * <p>If there is no room, or they are not in place in time, the touch is left out and both do what they always do in that
 * line. Whoever drops out ends it for the other one as well. Each side calls {@link #tick} from its own activity, before
 * it looks at the script, and moves only itself.
 */
public final class TalkTouches {

    /** Blocks a tick at most, about a slow walk. */
    private static final double FASTEST = 0.12;
    /** Shorter ways are a shuffle: he keeps listening and does not walk. */
    private static final double SHUFFLE = 0.15;
    private static final double NEAREST = 0.9, FARTHEST = 2.5;
    private static final double OFF_PLACE = 0.06;
    private static final float OFF_FACING = 4f;
    /** One who was not heard of for this long has left the talk. */
    private static final int GONE_TICKS = 2;
    /** The two clocks of a talk may differ by this much: one side can start a tick after the other. */
    private static final int OUT_OF_STEP_TICKS = 2;
    /** Stepping apart at the start of a talk is over by then: a move that begins now is still out in its line's time. */
    private static final int SETTLED_BY = 24;
    /** How finely the room behind somebody is measured. */
    private static final double INCH = 0.05;
    /** Somebody or something in the way of a step apart: so long until it is tried again. */
    private static final int TRY_AGAIN_TICKS = 20;

    /** Why two cannot touch now. */
    public enum No { CLIPS, SEATED, CHILD, SIZE, HANDS, BUSY, FAR, FLOOR, ROOM, SOMEBODY, UNSEEN }

    private enum Phase { WAITS, STEPS, PLAYS }

    private static final class Side {
        private final NpcEntity npc;
        /** Whose lines are the initiator's. */
        private final boolean first;
        @Nullable private TalkActor actor;
        private long seenAt = Long.MIN_VALUE, begunAt;
        /** Where he is stepping to, by when. */
        @Nullable private Vec3 to;
        private long arrivesAt;
        private boolean back;
        /** He steps up for the next touch, or stands there and waits for it. */
        private boolean coming;
        /** Where he belongs in this talk, while he is away from there: where he stood, or a little further off if that was too near. */
        @Nullable private Vec3 home;
        /** The way there was blocked: not before this. */
        private long triesAt;

        private Side(NpcEntity npc, boolean first) {
            this.npc = npc;
            this.first = first;
        }

        /** His talk is over or broken off, for good; not only paused. */
        private boolean left;

        private boolean isHere(long now) { return actor != null && seenAt >= now - GONE_TICKS; }
    }

    private final ConversationScript script;
    private final int duration;
    private final List<Planned> plan;
    private final Side first, second;

    /** The two stand where they talk; until then their first line waits. */
    private boolean settled;
    /** They know where that is, and are on their way. */
    private boolean parting;
    /** Too near and no room: looked at again then. */
    private long roomAt;
    private int at;
    private Phase phase = Phase.WAITS;
    /** Asked for by a command: also for a spectator, who does not count as a player near by. */
    private boolean forced;
    private long startsAt, endsAt;
    /** Lines whose moves a touch has taken the place of, up to and with this one, from {@link #playedFrom} on. */
    private int playedFrom = -1, playedTo = -1;

    private TalkTouches(ConversationScript script, int duration, List<Planned> plan, NpcEntity first, NpcEntity second) {
        this.script = script;
        this.duration = duration;
        this.plan = plan;
        this.first = new Side(first, true);
        this.second = new Side(second, false);
    }

    /**
     * For a talk of their own between {@code first}, who begins, and {@code second}; also one without a touch.
     *
     * @param mayor one of them is the Mayor: he shakes hands and no more
     */
    @Nullable
    public static TalkTouches of(@Nullable ConversationScript script, int duration, NpcEntity first, NpcEntity second,
                                 boolean housemates, boolean firstToday, boolean visit, boolean mayor) {
        if (script == null) return null;
        Set<TalkTouch> can = can(first, second);
        if (can.isEmpty() || isChild(first) || isChild(second)) return new TalkTouches(script, duration, List.of(), first, second);
        if (mayor) {
            can = EnumSet.copyOf(can);
            can.retainAll(EnumSet.of(TalkTouch.SHAKE));
        }
        Bond bond = housemates ? Bond.HOUSEMATES
                : DiaryBook.isFriend(first, second.givenName()) || DiaryBook.isFriend(second, first.givenName()) ? Bond.FRIENDS : Bond.OTHERS;
        List<Planned> plan = TalkTouch.plan(script, duration, new Meeting(bond, firstToday, visit, can),
                first.getUUID().getLeastSignificantBits(), second.getUUID().getLeastSignificantBits(), first.level().getGameTime());
        return new TalkTouches(script, duration, plan, first, second);
    }

    /** The touches there are clips for and no hat of the two is in the way of. */
    public static Set<TalkTouch> can(NpcEntity a, NpcEntity b) { return hat(b).leaves(hat(a).leaves(shipped())); }

    /**
     * By his job: which set of clothes he is drawn in is each player's own choice (ClientConfig.villagerTheme), the server
     * does not know it. Measured from the rigs, how deep a hat goes into the other one in a pat: more than 2 px in the Modern
     * set, the default, is wide. In the other sets the hats of most jobs go in 2 to 4 px: let be, or hardly anybody could pat
     * anybody.
     */
    private static Hat hat(NpcEntity npc) {
        return switch (npc.getProfession()) {
            case RANCHER -> Hat.WIDEST;
            case FARMER, ENCHANTER, COOK -> Hat.WIDE;
            default -> Hat.PLAIN;
        };
    }

    /** {@code touch} in the first line of a talk, whatever is said there (a command). */
    public static TalkTouches forced(ConversationScript script, int duration, NpcEntity first, NpcEntity second, TalkTouch touch) {
        TalkTouches both = new TalkTouches(script, duration, List.of(new Planned(touch, 0, 0)), first, second);
        both.forced = true;
        return both;
    }

    // --- What the two activities ask -------------------------------------------

    /** One tick of {@code npc}'s side, {@code ticks} into its talk. */
    void tick(NpcEntity npc, TalkActor actor, int ticks) {
        long now = npc.level().getGameTime();
        Side me = side(npc), you = me == first ? second : first;
        me.actor = actor;
        me.seenAt = now;
        me.begunAt = now - ticks;
        // His window is open: he turns to the player.
        boolean away = !you.isHere(now) || TalkActor.windowOpen(npc);
        switch (phase) {
            case WAITS -> {
                if (!settled) settle(you, now, ticks);
                else if (now >= roomAt && you.isHere(now) && first.home == null && second.home == null) {
                    roomAt = now + TRY_AGAIN_TICKS;
                    makeRoom();
                }
                if (at < plan.size() && ticks >= script.startTick(plan.get(at).line()) - TalkTouch.STEP_TICKS) approach(me, you, now, ticks);
                if (phase == Phase.WAITS) stepBack(me, now, ticks);
            }
            case STEPS -> {
                if (away) drop();
                else if (now >= startsAt) begin(now);
            }
            case PLAYS -> {
                // The end of a clip is its rest pose: from there on each goes his own way again.
                if (now >= endsAt - TalkPart.REACTION_TAIL_TICKS) next();
                else if (away || !shows(first) || !shows(second)) {
                    first.actor.rest();
                    second.actor.rest();
                    next();
                }
            }
        }
        if (me.to != null) step(me, now);
        if (drives(npc)) face(me, you.npc);
    }

    /** Whether this one moves {@code npc} now: then nobody else turns him or picks his moves. */
    boolean drives(NpcEntity npc) {
        return side(npc).to != null || side(npc).coming || parting && !settled;
    }

    /** Whether the two are stepping up to each other or touching: decided once, so it is played out even if the last player walks out of sight. */
    boolean goesOn() { return phase != Phase.WAITS; }

    /** Whether what the two do in {@code line} is left to a touch that is coming up or running; ask again next tick. */
    boolean holds(int line) {
        if (phase == Phase.WAITS) return line == 0 && (!settled || at < plan.size() && plan.get(at).line() == 0);
        return line >= plan.get(at).line() && line <= plan.get(at).covers();
    }

    /** Whether a touch was played in the place of {@code line}. */
    boolean played(int line) { return line >= playedFrom && line <= playedTo; }

    /** Whether {@code npc} is about to walk up to the other one who speaks in {@code line}: that is all he does about it. */
    boolean answers(NpcEntity npc, int line) {
        return phase == Phase.WAITS && at < plan.size() && plan.get(at).line() == line + 1
                && script.line(line + 1).initiator() == side(npc).first && why() == null;
    }

    /** {@code npc}'s talk is over or broken off: whatever the two are doing together ends for both. */
    void leave(NpcEntity npc) {
        Side me = side(npc);
        me.left = true;
        me.seenAt = Long.MIN_VALUE;
        me.to = me.home = null;
        if (phase == Phase.PLAYS) for (Side side : List.of(first, second)) side.actor.rest();
        if (phase != Phase.WAITS) drop();
    }

    /** Whether the one {@code npc} talks with has left the talk. */
    boolean otherLeft(NpcEntity npc) { return (npc == first.npc ? second : first).left; }

    private Side side(NpcEntity npc) { return npc == first.npc ? first : second; }

    // --- Together ----------------------------------------------------------------

    /** Close to the line of the next touch: the way is measured, and they set out. */
    private void approach(Side me, Side you, long now, int ticks) {
        Planned next = plan.get(at);
        boolean opens = next.line() == 0;
        if (!you.isHere(now)) {
            // The other side of a talk may come a tick later.
            if (!opens || ticks > OUT_OF_STEP_TICKS) drop();
            return;
        }
        if (first.to != null || second.to != null) return;
        if (Math.abs(me.begunAt - you.begunAt) > OUT_OF_STEP_TICKS || why() != null) {
            drop();
            return;
        }
        // The one who spoke last is still acting it out and stays where he is: the other one comes to him. In the first line both.
        Side comes = script.line(next.line()).initiator() ? first : second;
        double way = Math.abs(flat(first.npc.position(), second.npc.position()) - TalkTouch.APART) / (opens ? 2 : 1);
        int need = (int) Math.ceil(way / FASTEST) + 1;
        if (opens) {
            // Two ticks over the turn: begin() wants them square to 4 degrees, turnTicks counts to 8.
            startsAt = now + Mth.clamp(Math.max(need, TalkActor.turnTicks(first.npc, second.npc) + 2), 6, TalkTouch.STEP_TICKS - OUT_OF_STEP_TICKS);
        } else {
            startsAt = Math.max(me.begunAt, you.begunAt) + script.startTick(next.line());
            if (startsAt - now < need) {
                drop();
                return;
            }
            if (comes.actor.acts()) return;     // the end of his own last move; there may still be time after it
        }
        Vec3 a = first.npc.position(), b = second.npc.position();
        Vec3 along = new Vec3(b.x - a.x, 0, b.z - a.z).normalize();
        Vec3 middle = new Vec3((a.x + b.x) / 2, 0, (a.z + b.z) / 2);
        double half = TalkTouch.APART / 2;
        if (first.home == null && second.home == null) makeRoom();
        if (opens) {
            send(first, middle.subtract(along.scale(half)), way);
            send(second, middle.add(along.scale(half)), way);
        } else if (comes == first) {
            send(first, b.subtract(along.scale(TalkTouch.APART)), way);
        } else {
            send(second, a.add(along.scale(TalkTouch.APART)), way);
        }
        phase = Phase.STEPS;
    }

    private void send(Side side, Vec3 to, double way) {
        if (side.home == null) side.home = side.npc.position();
        side.to = to;
        side.coming = true;
        side.back = false;
        side.arrivesAt = startsAt - 1;
        side.actor.pause(way > SHUFFLE);
    }

    private void begin(long now) {
        No why = why();
        if (!inPlace(first, second) || !inPlace(second, first) || why != null && why != No.UNSEEN) {
            drop();
            return;
        }
        halt();
        Planned planned = plan.get(at);
        boolean firstDoes = script.line(planned.line()).initiator();
        for (Side side : List.of(first, second)) {
            float yaw = yawTo(side.npc, side == first ? second.npc : first.npc);
            side.npc.setYRot(yaw);
            side.npc.setYBodyRot(yaw);
            side.npc.setYHeadRot(yaw);
            side.actor.together(planned.touch().move((side == first) == firstDoes));
        }
        endsAt = now + planned.touch().lasts();
        playedFrom = planned.line();
        playedTo = planned.covers();
        settled = true;
        phase = Phase.PLAYS;
    }

    private static boolean inPlace(Side side, Side other) {
        return Math.abs(flat(side.npc.position(), other.npc.position()) - TalkTouch.APART) <= OFF_PLACE
                && Math.abs(Mth.wrapDegrees(yawTo(side.npc, other.npc) - side.npc.getYRot())) <= OFF_FACING;
    }

    private boolean shows(Side side) {
        Planned planned = plan.get(at);
        Move move = planned.touch().move(side.first == script.line(planned.line()).initiator());
        return side.npc.isAlive() && side.npc.getAnimation() == move.state();
    }

    /** This touch is left out: both do what they always do in its line. */
    private void drop() {
        halt();
        next();
    }

    /** Whoever was coming stands where he has got to. */
    private void halt() {
        for (Side side : List.of(first, second)) {
            if (side.coming) side.to = null;
            side.coming = false;
        }
    }

    private void next() {
        at++;
        phase = Phase.WAITS;
    }

    // --- Apart ---------------------------------------------------------------------

    /** The first moments of the talk: they step apart if they stand too near and can. */
    private void settle(Side you, long now, int ticks) {
        if (parting) {
            settled = first.home == null && second.home == null || ticks >= SETTLED_BY || !you.isHere(now);
        } else if (!TalkRoom.isClose(flat(first.npc.position(), second.npc.position())) || ticks > OUT_OF_STEP_TICKS) {
            settled = true;
        } else if (you.isHere(now)) {       // else the other side comes a tick later
            parting = makeRoom();
            settled = !parting;
            roomAt = now + TRY_AGAIN_TICKS;
        }
    }

    /** Finds each of two who stand too near a place further off, straight back, where he belongs from now on. False: none needed, or none there. */
    private boolean makeRoom() {
        NpcEntity a = first.npc, b = second.npc;
        double apart = flat(a.position(), b.position());
        if (!TalkRoom.isClose(apart) || apart < INCH || !canStep(a) || !canStep(b)
                || !TalkActor.isSeen(a, b)) return false;
        Vec3 back = new Vec3(a.getX() - b.getX(), 0, a.getZ() - b.getZ()).scale(1 / apart);
        double most = TalkRoom.WANTED - apart;
        double[] ways = TalkRoom.share(apart, roomFor(a, b, back, most), roomFor(b, a, back.reverse(), most));
        if (ways == null) return false;
        if (ways[0] > 0) first.home = a.position().add(back.scale(ways[0]));
        if (ways[1] > 0) second.home = b.position().subtract(back.scale(ways[1]));
        return true;
    }

    private static boolean canStep(NpcEntity npc) { return !npc.isPassenger() && !isBusy(npc) && !TavernLife.isGuest(npc); }

    /** How far {@code npc} can go {@code back}, {@code most} blocks at most. */
    private static double roomFor(NpcEntity npc, NpcEntity other, Vec3 back, double most) {
        for (double far = most; far > INCH; far -= INCH) {
            Vec3 to = npc.position().add(back.scale(far));
            if (isLevel(npc, npc.position(), to) && !isTaken(npc, other, npc.position(), to)) return far;
        }
        return 0;
    }

    // --- Stepping ------------------------------------------------------------------

    /**
     * To where he belongs in this talk, once he has nothing to say or show for so long; at the start of the talk at once.
     * Somebody there by now: he stays, and tries again later if the two are too near to each other.
     */
    private void stepBack(Side me, long now, int ticks) {
        if (me.home == null || me.to != null || now < me.triesAt || me.actor.acts() || TalkActor.windowOpen(me.npc)) return;
        double way = flat(me.npc.position(), me.home);
        int need = Math.max(4, (int) Math.ceil(way / FASTEST));
        if (way < 0.02) {
            me.home = null;
            return;
        }
        if (settled && TalkTouch.ticksToOwnLine(script, ticks, me.first, duration) <= need) return;
        if (at < plan.size() && script.startTick(plan.get(at).line()) - TalkTouch.STEP_TICKS <= ticks + need) return;
        Side you = me == first ? second : first;
        if (!isLevel(me.npc, me.npc.position(), me.home) || isTaken(me.npc, you.npc, me.npc.position(), me.home)) {
            if (TalkRoom.isClose(flat(me.npc.position(), you.npc.position()))) me.triesAt = now + TRY_AGAIN_TICKS;
            else me.home = null;
            settled = true;         // the first line does not wait for it
            return;
        }
        me.to = me.home;
        me.back = true;
        me.arrivesAt = now + need;
        me.actor.pause(way > SHUFFLE);
    }

    /** One tick of the way, through the game's own moving: a wall stops him. */
    private static void step(Side me, long now) {
        NpcEntity npc = me.npc;
        Vec3 way = new Vec3(me.to.x - npc.getX(), 0, me.to.z - npc.getZ());
        way = way.scale(1.0 / Math.max(1, me.arrivesAt - now + 1));
        if (way.length() > FASTEST * 1.5) way = way.normalize().scale(FASTEST * 1.5);
        // A little down, or he counts as in the air. The floor takes his fall speed for it, and without that the game's own
        // move finds no floor in the next tick: in the air again, and busy (isBusy). So he gets it back.
        double fall = npc.getDeltaMovement().y;
        npc.move(MoverType.SELF, new Vec3(way.x, -0.08, way.z));
        npc.setDeltaMovement(npc.getDeltaMovement().with(Direction.Axis.Y, fall));
        npc.watchTalk();                                            // his eyes stay on the other one
        if (now < me.arrivesAt && flat(npc.position(), me.to) > 0.005) return;
        me.to = null;
        if (me.back) me.home = null;
    }

    /** He stands where he is now and turns to the other one, faster than in a talk; his own walking has no say. */
    private static void face(Side me, NpcEntity other) {
        NpcEntity npc = me.npc;
        npc.getMoveControl().setWantedPosition(npc.getX(), npc.getY(), npc.getZ(), 0);
        npc.holdStillForAnimation();
        float yaw = Mth.rotLerp(0.35f, npc.getYRot(), yawTo(npc, other));
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.getLookControl().setLookAt(other, 30f, 30f);
    }

    private static float yawTo(NpcEntity npc, NpcEntity other) {
        return (float) Math.toDegrees(Mth.atan2(other.getZ() - npc.getZ(), other.getX() - npc.getX())) - 90f;
    }

    private static double flat(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    // --- Whether they can ----------------------------------------------------------

    @Nullable
    private No why() {
        No why = why(first.npc, second.npc);
        return forced && why == No.UNSEEN ? null : why;
    }

    /** What keeps these two from touching where they stand, or null. */
    @Nullable
    public static No why(NpcEntity a, NpcEntity b) {
        if (isChild(a) || isChild(b)) return No.CHILD;
        if (a.isPassenger() || b.isPassenger()) return No.SEATED;
        if (a.getBbHeight() != b.getBbHeight() || a.getScale() != b.getScale()) return No.SIZE;
        if (TalkActor.showsThing(a) || TalkActor.showsThing(b) || TavernLife.isGuest(a) || TavernLife.isGuest(b)) return No.HANDS;
        if (isBusy(a) || isBusy(b)) return No.BUSY;
        double apart = flat(a.position(), b.position());
        if (apart < NEAREST || apart > FARTHEST) return No.FAR;
        if (Math.abs(a.getY() - b.getY()) >= 0.1) return No.FLOOR;
        // Between them, and as far behind each as he has to give way if they stand too close.
        Vec3 from = a.position(), to = b.position();
        if (apart < TalkTouch.APART) {
            Vec3 more = to.subtract(from).normalize().scale(TalkTouch.APART - apart);
            from = from.subtract(more);
            to = to.add(more);
        }
        if (!isLevel(a, from, to)) return No.ROOM;
        if (isTaken(a, b, from, to)) return No.SOMEBODY;
        return TalkActor.isSeen(a, b) ? null : No.UNSEEN;
    }

    private static boolean isChild(NpcEntity npc) { return npc.isBaby() || npc.getProfession() == Profession.CHILD; }

    private static boolean isBusy(NpcEntity npc) {
        return !npc.isAlive() || npc.isSleeping() || npc.isEating() || npc.hurtTime > 0 || npc.isInWaterOrBubble() || !npc.onGround()
                || npc.isPreviewingAnimation() || TalkActor.windowOpen(npc);
    }

    /** Every cell his body touches on the straight way: nothing in it, and one floor under it all the way (all carpet, all path, or neither). */
    private static boolean isLevel(NpcEntity npc, Vec3 from, Vec3 to) {
        double wide = npc.getBbWidth() / 2 - 0.01, feet = npc.getY();
        int steps = Math.max(1, (int) Math.ceil(flat(from, to) / 0.2));
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        int floor = Mth.floor(feet + 0.01);
        for (int i = 0; i <= steps; i++) {
            Vec3 at = from.lerp(to, (double) i / steps);
            for (int x = Mth.floor(at.x - wide); x <= Mth.floor(at.x + wide); x++)
                for (int z = Mth.floor(at.z - wide); z <= Mth.floor(at.z + wide); z++)
                    if (!isFree(npc, cell.set(x, floor, z), feet)) return false;
        }
        return true;
    }

    private static boolean isFree(NpcEntity npc, BlockPos.MutableBlockPos cell, double feet) {
        int floor = cell.getY();
        BlockState at = npc.level().getBlockState(cell);
        VoxelShape shape = at.getCollisionShape(npc.level(), cell);
        double top = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
        // On a path his feet are inside the path's own block.
        boolean path = at.getBlock() instanceof DirtPathBlock;
        if (top > 0.07 && !path || Math.abs(floor + top - feet) > 0.01 || !at.getFluidState().isEmpty() || at.getBlock() instanceof FenceGateBlock
                || isNoPlace(at)) return false;
        for (int up = 1; up <= Mth.floor(top + npc.getBbHeight()); up++) {
            BlockState over = npc.level().getBlockState(cell.setY(floor + up));
            if (!over.getCollisionShape(npc.level(), cell).isEmpty() || !over.getFluidState().isEmpty() || isNoPlace(over)) return false;
        }
        if (path) return true;
        BlockState under = npc.level().getBlockState(cell.setY(floor - 1));
        return !NavGraph.isHazard(under) && under.isFaceSturdy(npc.level(), cell, Direction.UP);
    }

    /**
     * Has no shape to stop him, and still nobody steps in there: it hurts or holds him, it sets something off, or somebody
     * planted it. Tilled soil is no floor for {@link #isFree} anyway: it is lower than a block.
     */
    private static boolean isNoPlace(BlockState state) {
        return NavGraph.isHazard(state) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.COBWEB)
                || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS) || state.is(Blocks.SUGAR_CANE)
                || state.getBlock() instanceof BasePressurePlateBlock || state.is(Blocks.TRIPWIRE);
    }

    /** Anybody else on the way, or right beside it. */
    private static boolean isTaken(NpcEntity a, NpcEntity b, Vec3 from, Vec3 to) {
        double wide = a.getBbWidth() / 2 + 0.05;
        AABB way = new AABB(Math.min(from.x, to.x) - wide, a.getY(), Math.min(from.z, to.z) - wide,
                Math.max(from.x, to.x) + wide, a.getY() + a.getBbHeight(), Math.max(from.z, to.z) + wide);
        return !a.level().getEntitiesOfClass(LivingEntity.class, way, who -> who != a && who != b && who.isAlive() && !who.isSpectator()).isEmpty();
    }

    // --- The clips --------------------------------------------------------------------

    @Nullable private static Set<TalkTouch> shipped;

    /**
     * The touches whose clips are in the mod. Only the client loads clips, so the server looks into the file itself, once:
     * without one the two would step up to each other for nothing.
     */
    public static synchronized Set<TalkTouch> shipped() {
        if (shipped != null) return shipped;
        String file = "";
        try (InputStream in = DynamicVillages.class.getResourceAsStream("/assets/" + DynamicVillages.MODID + "/" + TalkClips.FILE)) {
            if (in != null) file = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            // Read as empty: they talk without touching.
        }
        Set<TalkTouch> there = EnumSet.noneOf(TalkTouch.class);
        for (TalkTouch touch : TalkTouch.values())
            if (file.contains('"' + touch.move(true).clip() + '"') && file.contains('"' + touch.move(false).clip() + '"')) there.add(touch);
        return shipped = there;
    }
}
