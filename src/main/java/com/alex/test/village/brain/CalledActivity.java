package com.alex.test.village.brain;

import com.alex.test.ModSounds;
import com.alex.test.api.VillagerAnimations;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.toller.CallRules;
import com.alex.test.village.raid.toller.CalledClips;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerDefence;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The Toller has called this villager (docs/features/raids/2026-12-27-toller-raid.plan.md): its head snaps up, it walks to him
 * with dead arms and stands before him with its head bowed, until a player holds the mouse button on it, his bell is struck or
 * he is gone. Then it wakes with a gasp and runs for shelter. What it did before was ended the usual way, so work, bed and
 * carried things are in order; the brain lets nothing else in meanwhile. In a world loaded again it goes on where it was, if he does.
 */
public final class CalledActivity extends Activity {

    public static final String NAME = "called";

    private enum Phase { SNAP, WALK, HELD, BOW, KNEEL, WOKEN, CURSED }

    /** Speed asked for: 0.7 blocks a second (Minecraft's speed goes with its square; a villager's own is 0.5). */
    private static final float SPEED = 0.255F;
    /** Its place is two blocks from him; it is there when it is this near to it, or to him when it has none. */
    private static final double AT_PLACE = 0.75, BEFORE_HIM = 2.3, SAME_FLOOR = 2.5;
    /** He has gone on without it when he is this far from where it stands bowed. */
    private static final double LEFT_BEHIND = 20;
    /** Its way is asked for again when he has gone this far from where he was, at most so often. */
    private static final double HE_MOVED_SQ = 2 * 2;
    private static final int ASK_TICKS = 20, FAILS = 4, WALK_MOST = 20 * 90;
    private static final int STANDS_MOST = 40;
    /** It stands bowed before him so long; then the curse has it. A cursed one goes after him when he is this far on (blocks). */
    private static final int CURSED_AFTER = 40;
    /** Blocks from him where the Cursed stand while he tolls the village's bell: behind the ring of his dead (HisDeadRules). */
    private static final int AT_BELL = 7;
    private static final double FOLLOWS_FROM = 5;
    /** Its feet turn to him this late in the snap: the head goes first. */
    private static final int BODY_TURNS = 16;

    @Nullable private final UUID caller;
    private final CallRules.Hold hold = new CallRules.Hold();
    private Phase phase;
    private long since;
    /** Where he was when it last asked for its way, and its own place before him then (null: none free). */
    @Nullable private BlockPos aim, place;
    private long askedAt = Long.MIN_VALUE / 2;
    private int fails;
    @Nullable private Vec3 stoodAt;
    private long stoodSince;
    private boolean stoodBefore;
    private boolean wake, over, leftBehind;
    /** How fast its steps are, 1 as they were made. */
    private float steps = 1;
    private int kneels = CalledClips.KNEEL_TICKS;
    /** A cursed worker on its way for goods: the chest, whether it has them, since when, and when it may go again. */
    private static final double GOODS_FROM = 56, AT_CHEST = 2.6, HANDS_OVER = 3.6;
    /** On its errand it goes faster than behind him (1.2 blocks a second), its steps too. */
    private static final float GOODS_SPEED = 0.334F, GOODS_STEPS = 1.7F;
    private static final int GOODS_MOST = 20 * 75, GOODS_REST = 20 * 15, GOODS_LOOKS = 40;
    @Nullable private BlockPos chest;
    private boolean loaded, brisk;
    private long goodsSince, goodsAgain;
    /** Cursed, and on its way after him. */
    private boolean follows;
    /** Stands still on its way while his bell tears off. */
    private boolean waits;
    /** The defender who has its arms round it (or stands before it, without room behind), and until when. */
    @Nullable private NpcEntity holder;
    private long heldUntil;
    private boolean armsRound;
    /** A world loaded again: how far it was in what it does, who had hold of it and for how much longer. */
    private long into;
    @Nullable private UUID keptFor;
    private int holdLeft;
    /** Not begun yet: what is known of its time is still what was saved. */
    private boolean begun;

    public CalledActivity(Toller by) {
        caller = by.getUUID();
        phase = Phase.SNAP;
    }

    private CalledActivity() {
        caller = null;
        phase = Phase.WOKEN;
    }

    /** One the curse has: it stays with him while he is here, and stands dazed when he is not, until it is cured. */
    public static CalledActivity cursed() {
        CalledActivity one = new CalledActivity();
        one.phase = Phase.CURSED;
        return one;
    }

    private CalledActivity(CompoundTag was) {
        caller = was.getUUID("by");
        phase = Phase.values()[Mth.clamp(was.getInt("phase"), 0, Phase.values().length - 1)];
        into = phase == Phase.SNAP ? 0 : was.getLong("into");
        if (phase == Phase.HELD && was.hasUUID("holder")) {
            keptFor = was.getUUID("holder");
            holdLeft = was.getInt("holdLeft");
        }
    }

    /** For a villager saved while it was called: it goes on if he does, else it comes to itself. */
    static CalledActivity goingOn(Context ctx) {
        if (ctx.npc().isCursed()) return cursed();
        CompoundTag was = TollerRaid.calledBefore(ctx.mgr(), ctx.npc().getUUID());
        return was == null ? new CalledActivity() : new CalledActivity(was);
    }

    /** The same for one whose brain has forgotten it. */
    public static void callAgain(VillagerBrain brain, CompoundTag was) {
        CalledActivity again = new CalledActivity(was);
        if (again.phase != Phase.WOKEN) brain.forceActivity(again);
    }

    /** What {@link #goingOn} needs, saved with his raid. */
    public CompoundTag save(long now) {
        CompoundTag tag = new CompoundTag();
        if (caller != null) tag.putUUID("by", caller);
        tag.putInt("phase", (wake ? Phase.WOKEN : phase).ordinal());
        tag.putLong("into", begun ? Math.max(0, now - since) : into);
        UUID by = holder != null ? holder.getUUID() : keptFor;
        if (phase == Phase.HELD && by != null) {
            tag.putUUID("holder", by);
            tag.putInt("holdLeft", begun ? (int) Math.max(0, heldUntil - now) : holdLeft);
        }
        return tag;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean carriesOnWithScreenOpen() {
        return true;
    }

    public boolean isCalledBy(Toller toller) {
        return toller.getUUID().equals(caller);
    }

    /** On its way to him (or about to set off): he calls nobody else meanwhile. */
    public boolean isOnItsWay() {
        return phase == Phase.SNAP || phase == Phase.WALK || phase == Phase.HELD;
    }

    /** Called and not woken yet. */
    boolean isAsleep() {
        return phase != Phase.WOKEN && phase != Phase.CURSED && !wake;
    }

    /** A defender has got hold of it; {@code armsRound}: from behind, else it only bars the way. False: too late, or somebody else has. */
    boolean holdBack(Context ctx, NpcEntity by, boolean armsRound) {
        boolean again = phase == Phase.HELD && holder == null && by.getUUID().equals(keptFor);
        if (!isOnItsWay() || phase == Phase.HELD && !again || wake) return false;
        holder = by;
        keptFor = null;
        this.armsRound = armsRound;
        // Taken hold of again in a world loaded again: only for as long as was left.
        if (!again) heldUntil = ctx.level().getGameTime() + TollerDefence.HOLDS;
        ctx.model().stopMoving();
        begin(ctx, Phase.HELD);
        return true;
    }

    boolean isHeldBy(NpcEntity npc) {
        return phase == Phase.HELD && holder == npc;
    }

    /** The defender has to let go: it goes on to him, unless he has won meanwhile. */
    void letGo(NpcEntity npc) {
        if (isHeldBy(npc)) holder = null;
    }

    /** It has come to itself and may do something else now. */
    boolean isOver() {
        return over;
    }

    /** It wakes at its next tick. Nothing but the cure wakes a cursed one. */
    public void wake() {
        if (phase != Phase.CURSED) wake = true;
    }

    /** A player's mouse button is down on it. Always true: the click is used up, also one that goes on after it woke. */
    public boolean heldBy(ServerPlayer player, InteractionHand hand) {
        long now = player.level().getGameTime();
        boolean goingOn = hold.isHeld(now), enough = hold.press(player.getUUID(), now);
        if (phase == Phase.WOKEN) return true;
        if (enough) wake();
        else if (!goingOn || now % 6 == 0) player.swing(hand, true);
        return true;
    }

    @Override
    protected void start(Context ctx) {
        NpcEntity npc = ctx.npc();
        npc.standUpFromChair();
        if (npc.isSleeping()) npc.stopSleeping();
        ctx.model().stopMoving();
        npc.getNavigation().stop();
        begin(ctx, phase);
        since -= into;
        begun = true;
        if (phase == Phase.HELD) heldUntil = ctx.level().getGameTime() + holdLeft;
    }

    private void begin(Context ctx, Phase next) {
        phase = next;
        since = ctx.level().getGameTime();
        stoodAt = null;
        ctx.npc().setCalled(next == Phase.WOKEN ? NpcEntity.NOT_CALLED : NpcEntity.CALLED);
        if (next == Phase.CURSED) ctx.npc().setCalled(NpcEntity.NOT_CALLED);
        show(ctx, clip());
    }

    private VillagerAnimations.State clip() {
        return switch (phase) {
            case SNAP -> CalledClips.SNAP;
            case WALK -> waits ? CalledClips.BOW : CalledClips.WALK;
            case HELD -> armsRound ? CalledClips.STRUGGLE : CalledClips.BOW;
            case BOW -> CalledClips.BOW;
            case KNEEL -> CalledClips.KNEEL;
            case WOKEN -> CalledClips.WOKEN;
            case CURSED -> follows ? CalledClips.WALK : CalledClips.BOW;
        };
    }

    private void show(Context ctx, VillagerAnimations.State clip) {
        VillagerAnimations.play(ctx.npc(), clip, clip == CalledClips.WALK ? steps : clip == CalledClips.KNEEL ? CalledClips.KNEEL_TICKS / (float) kneels : 1);
    }

    private float speed() {
        return SPEED * (float) Math.sqrt(steps);
    }

    /** One dragged step a beat: as slowly as his act one goes. */
    private void keepsStep(Context ctx, Toller toller) {
        float now = (float) toller.act().speed();
        if (now == steps) return;
        steps = now;
        aim = null;
        if (!brisk && VillagerAnimations.playing(ctx.npc()) == CalledClips.WALK) show(ctx, CalledClips.WALK);
    }

    @Override
    protected Status tick(Context ctx) {
        if (over) return Status.DONE;       // nothing took its place
        NpcEntity npc = ctx.npc();
        long now = ctx.level().getGameTime();
        int gone = (int) (now - since);
        if (phase == Phase.CURSED) return cursedTick(ctx, now, gone);
        Toller toller = caller != null && ctx.level().getEntity(caller) instanceof Toller he && he.isAlive() ? he : null;
        if (toller == null && caller != null && phase != Phase.WOKEN && !wake && TollerRaid.isComingBack(ctx.mgr(), caller)) {
            // A world just loaded: he is back in a moment, and until then no time goes by for it.
            npc.getNavigation().stop();
            since++;
            heldUntil++;
            return Status.RUNNING;
        }
        if (toller != null) keepsStep(ctx, toller);
        if (phase != Phase.WOKEN && (wake || isLetGo(toller, gone))) {
            // Woken by somebody: he has it no more. Left behind or let go: he has had it.
            if (wake && !leftBehind && toller != null && toller.raid() != null) toller.raid().freed(npc);
            ctx.model().stopMoving();
            begin(ctx, Phase.WOKEN);
            ctx.level().playSound(null, npc.getX(), npc.getEyeY(), npc.getZ(), ModSounds.CALLED_WOKEN.get(), SoundSource.NEUTRAL, 1.0F,
                    0.95F + npc.getRandom().nextFloat() * 0.12F);
            return Status.RUNNING;
        }
        if (phase == Phase.WOKEN) {
            npc.getNavigation().stop();
            if (gone < CalledClips.WOKEN_TICKS) return Status.RUNNING;
            if (toller == null) return Status.DONE;
            // Taken up by the brain at its next tick, so that nothing else is begun in between.
            over = true;
            // A defender goes back to fighting, the others run indoors.
            if (npc.getProfession().isDefender()) return Status.DONE;
            ctx.brain().forceActivity(FleeActivity.toShelter(toller));
            return Status.RUNNING;
        }
        if (phase != Phase.KNEEL && phase != Phase.HELD && toller.hasThemKneel()) {
            ctx.model().stopMoving();
            kneels = CalledClips.kneels(toller.act());
            begin(ctx, Phase.KNEEL);
            return Status.RUNNING;
        }
        if (phase == Phase.KNEEL) {
            npc.getNavigation().stop();
            return Status.RUNNING;
        }
        npc.setCalled(hold.isHeld(now) ? NpcEntity.CALLED_HELD : NpcEntity.CALLED);
        npc.watchTalk();
        npc.getLookControl().setLookAt(toller, 40, 40);
        switch (phase) {
            case SNAP -> {
                npc.getNavigation().stop();
                if (gone >= BODY_TURNS) turnTo(npc, toller, 9);
                if (gone >= CalledClips.SNAP_TICKS) begin(ctx, isBefore(npc, toller) ? Phase.BOW : Phase.WALK);
            }
            case WALK -> {
                if (waits != toller.clip().isTear()) {
                    waits = !waits;
                    ctx.model().stopMoving();
                    stoodAt = null;
                    aim = null;
                }
                if (waits) {
                    since++;
                    npc.getNavigation().stop();
                    turnTo(npc, toller, 6);
                } else walk(ctx, toller, now, gone);
            }
            case HELD -> {
                npc.getNavigation().stop();
                float before = npc.getYRot();
                turnTo(npc, toller, 2);
                // Whoever has its arms round it swings round with it: never into a wall (a captain choked in a log, 12-28), never over an edge.
                if (armsRound && holder != null && !TollerGuardActivity.canStandBehind(ctx.level(), holder, npc)) {
                    npc.setYRot(before);
                    npc.setYBodyRot(before);
                }
                if (holder == null && keptFor == null || holder != null && !holder.isAlive() || now >= heldUntil) {
                    holder = null;
                    keptFor = null;
                    aim = null;
                    fails = 0;
                    if (toller.raid() != null && toller.raid().isOver()) wake();
                    else begin(ctx, Phase.WALK);
                }
            }
            case BOW -> {
                npc.getNavigation().stop();
                turnTo(npc, toller, 6);
                if (gone >= CURSED_AFTER && toller.raid() != null && !toller.raid().isOver() && npc.curse().curse()) {
                    npc.showCurse();
                    toller.raid().reached(npc);
                    begin(ctx, Phase.CURSED);
                    return Status.RUNNING;
                }
                if (npc.distanceTo(toller) > LEFT_BEHIND) {
                    leftBehind = true;
                    wake();
                }
            }
            default -> {}
        }
        // Walking orders and the like set it back to standing about.
        if (VillagerAnimations.playing(npc) != clip()) show(ctx, clip());
        return Status.RUNNING;
    }

    /** To the storage and back to him with its arms full. False: it has no such errand now. */
    private boolean fetchesGoods(Context ctx, @Nullable Toller toller, @Nullable TollerRaid raid, long now) {
        NpcEntity npc = ctx.npc();
        if (toller == null || raid == null || raid.isOver()) {
            if (chest != null) endsErrand(ctx, raid, now);
            return false;
        }
        if (chest == null) {
            if (now < goodsAgain || Math.floorMod(now + npc.getId(), GOODS_LOOKS) != 0 || !raid.sendsForGoods(ctx.level(), npc)) return false;
            chest = com.alex.test.village.raid.toller.TollerLoot.chestNear(ctx.mgr(), ctx.level(), npc.blockPosition(), GOODS_FROM);
            if (chest == null) {
                endsErrand(ctx, raid, now);
                return false;
            }
            goodsSince = now;
            loaded = false;
            askedAt = now - ASK_TICKS;
            aim = null;
        }
        if (now - goodsSince > GOODS_MOST) {
            // No way: what it has already is his, it only stops carrying it about.
            endsErrand(ctx, raid, now);
            return false;
        }
        if (loaded) npc.extendDisplayItem(now + 20);
        Vec3 to = loaded ? toller.position() : chest.getCenter();
        if (to.subtract(npc.position()).horizontalDistance() <= (loaded ? HANDS_OVER : AT_CHEST) && Math.abs(to.y - npc.getY()) < 2.5) {
            ctx.model().stopMoving();
            if (loaded) {
                endsErrand(ctx, raid, now);
                return false;
            }
            net.minecraft.world.item.ItemStack goods = raid.bears(ctx.level(), npc, chest);
            if (goods == null) {
                endsErrand(ctx, raid, now);
                return false;
            }
            npc.holdDisplayItem(goods, now + 20);
            npc.swing(InteractionHand.MAIN_HAND);
            ctx.level().playSound(null, chest, net.minecraft.sounds.SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 0.8F);
            loaded = true;
            goodsSince = now;
            aim = null;
        } else if (now - askedAt >= ASK_TICKS) {
            BlockPos goal = loaded ? toller.blockPosition() : chest;
            NavGraph graph = ctx.mgr().getGraph();
            if (graph != null && (aim == null || !ctx.model().isMoving() || aim.distSqr(goal) >= HE_MOVED_SQ)) {
                askedAt = now;
                aim = goal;
                ctx.model().requestMoveTo(graph, goal, GOODS_SPEED);
            }
        }
        follows = true;
        if (!brisk || VillagerAnimations.playing(npc) != CalledClips.WALK) VillagerAnimations.play(npc, CalledClips.WALK, GOODS_STEPS);
        brisk = true;
        return true;
    }

    private void endsErrand(Context ctx, @Nullable TollerRaid raid, long now) {
        if (raid != null) raid.bearerDone(ctx.npc());
        ctx.npc().clearDisplayItem();
        if (brisk) show(ctx, CalledClips.WALK);
        brisk = false;
        chest = null;
        loaded = false;
        aim = null;
        goodsAgain = now + GOODS_REST;
    }

    private Status cursedTick(Context ctx, long now, int gone) {
        NpcEntity npc = ctx.npc();
        if (!npc.isCursed()) {
            // Cured: it comes to itself like one that was woken.
            follows = false;
            ctx.model().stopMoving();
            begin(ctx, Phase.WOKEN);
            return Status.RUNNING;
        }
        Toller toller = TollerRaid.tollerOf(ctx.mgr());
        // Also while the ground has him: whose errand is broken off gives its place to another.
        TollerRaid raid = toller == null ? null : toller.raid();
        if (toller != null && (toller.level() != ctx.level() || toller.clip().isInGround() || toller.clip().isTear())) toller = null;
        if (toller != null) keepsStep(ctx, toller);
        if (toller != null) com.alex.test.village.raid.toller.CursedBlows.strikeBack(ctx.mgr(), ctx.level(), npc);
        if (fetchesGoods(ctx, toller, raid, now)) return Status.RUNNING;
        double far = toller == null ? 0 : npc.distanceTo(toller);
        // At the village's bell they keep off: whoever wants to hit him or ring it must get there.
        boolean keepsOff = toller != null && toller.act() == com.alex.test.village.raid.toller.TollerAct.THREE;
        double wide = keepsOff ? AT_BELL - BEFORE_HIM : 0;
        boolean near = keepsOff && far < (follows ? AT_BELL - 1 : AT_BELL - 2);
        boolean after = toller != null && (near || far > (follows ? BEFORE_HIM + 0.5 : FOLLOWS_FROM) + wide);
        if (after != follows) {
            follows = after;
            aim = null;
            ctx.model().stopMoving();
        }
        if (!follows) {
            npc.getNavigation().stop();
            if (toller != null) turnTo(npc, toller, 6);
        } else if (now - askedAt >= ASK_TICKS && (aim == null || !ctx.model().isMoving() || aim.distSqr(toller.blockPosition()) >= HE_MOVED_SQ)) {
            // No way to him: it stands and tries again later. It is never given up, it is his.
            NavGraph graph = ctx.mgr().getGraph();
            askedAt = ctx.model().isMoving() || aim == null ? now : now + 3 * ASK_TICKS;
            aim = toller.blockPosition();
            place = graph == null ? null : placeBefore(ctx, graph, aim, keepsOff ? AT_BELL : 2);
            if (graph != null && (place != null || !keepsOff)) ctx.model().requestMoveTo(graph, place == null ? aim : place, speed());
        }
        if (VillagerAnimations.playing(npc) != clip()) show(ctx, clip());
        return Status.RUNNING;
    }

    /** He is gone or going. On its knees it stays there until the ground has him. */
    private boolean isLetGo(@Nullable Toller toller, int gone) {
        return phase == Phase.KNEEL ? gone >= kneels : toller == null || toller.clip().isInGround();
    }

    private void walk(Context ctx, Toller toller, long now, int gone) {
        if (isBefore(ctx.npc(), toller)) {
            ctx.model().stopMoving();
            begin(ctx, Phase.BOW);
            return;
        }
        if (gone > WALK_MOST) {
            wake();
            return;
        }
        // On its way, and not a step in two seconds (a door, a crowd): that way is no good.
        Vec3 at = ctx.npc().position();
        if (stoodAt == null || stoodAt.distanceToSqr(at) > 0.25) {
            stoodAt = at;
            stoodSince = now;
            stoodBefore = false;
        } else if (now - stoodSince > STANDS_MOST) {
            stoodSince = now;
            ctx.model().stopMoving();
            fails = Math.max(fails, FAILS - 2);
            if (stoodBefore) fails = FAILS;
            stoodBefore = true;
        }
        BlockPos he = toller.blockPosition();
        boolean stands = !ctx.model().isMoving();
        if (now - askedAt < ASK_TICKS || !stands && aim != null && aim.distSqr(he) < HE_MOVED_SQ) return;
        if (stands && aim != null && ++fails >= FAILS) {
            wake();
            return;
        }
        if (!stands) fails = 0;
        NavGraph graph = ctx.mgr().getGraph();
        askedAt = now;
        aim = he;
        if (graph == null) return;
        place = fails > 1 ? null : placeBefore(ctx, graph, he, 2);
        ctx.model().requestMoveTo(graph, place == null ? he : place, speed());
    }

    /** The free cell so many blocks round him that is nearest to it, so that several do not stand in one another. */
    @Nullable
    private BlockPos placeBefore(Context ctx, NavGraph graph, BlockPos he, int round) {
        Set<BlockPos> taken = new HashSet<>();
        for (VillagerModel other : ctx.mgr().getVillagers()) {
            CalledActivity called = other == ctx.model() || other.brain() == null ? null : other.brain().called();
            if (called != null && called.place != null) taken.add(called.place);
        }
        BlockPos best = null;
        double near = Double.MAX_VALUE;
        for (int dx = -round; dx <= round; dx++) for (int dz = -round; dz <= round; dz++) for (int dy = -1; dy <= 1; dy++) {
            int off = dx * dx + dz * dz;
            if (off < round * round || off > round * round + round - 1) continue;
            BlockPos cell = he.offset(dx, dy, dz);
            double far = ctx.npc().distanceToSqr(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
            if (far >= near || taken.contains(cell)) continue;
            // Not in the house beside him: it bowed to him through the wall and was cursed there.
            var node = graph.nodeAt(cell.getX(), cell.getY(), cell.getZ());
            if (node == null || !node.isRoutable() || !isOpenBetween(ctx, cell, he)) continue;
            best = cell;
            near = far;
        }
        return best;
    }

    private static boolean isOpenBetween(Context ctx, BlockPos cell, BlockPos he) {
        Vec3 from = Vec3.atBottomCenterOf(cell).add(0, 1.5, 0), to = Vec3.atBottomCenterOf(he).add(0, 1.5, 0);
        return ctx.level().clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, ctx.npc())).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private boolean isBefore(NpcEntity npc, Toller toller) {
        if (Math.abs(toller.getY() - npc.getY()) > SAME_FLOOR || !npc.hasLineOfSight(toller)) return false;
        double dx = toller.getX() - npc.getX(), dz = toller.getZ() - npc.getZ(), off = dx * dx + dz * dz;
        if (off > (BEFORE_HIM + 1) * (BEFORE_HIM + 1)) return false;
        if (place == null) return off <= BEFORE_HIM * BEFORE_HIM;
        double px = place.getX() + 0.5 - npc.getX(), pz = place.getZ() + 0.5 - npc.getZ();
        return px * px + pz * pz <= AT_PLACE * AT_PLACE;
    }

    private static void turnTo(NpcEntity npc, Toller toller, float most) {
        float yaw = (float) (Mth.atan2(toller.getZ() - npc.getZ(), toller.getX() - npc.getX()) * Mth.RAD_TO_DEG) - 90;
        float turned = Mth.approachDegrees(npc.getYRot(), yaw, most);
        npc.setYRot(turned);
        npc.setYBodyRot(turned);
    }

    @Override
    public void stop(Context ctx) {
        NpcEntity npc = ctx.npc();
        ctx.model().stopMoving();
        if (npc == null) return;
        npc.setCalled(NpcEntity.NOT_CALLED);
        VillagerAnimations.State playing = VillagerAnimations.playing(npc);
        if (playing != null && CalledClips.isOne(playing)) VillagerAnimations.stop(npc);
    }
}
