package com.alex.test.village.villagers.butcher.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageDays;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.ButcheryBuilding;
import com.alex.test.village.building.ButcheryTrouble;
import com.alex.test.village.building.ButcheryTrouble.Kind;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.villagers.butcher.ButcherBalance;
import com.alex.test.village.villagers.butcher.ButcherDrops;
import com.alex.test.village.villagers.butcher.ButcherStatus;
import com.alex.test.village.villagers.butcher.ButcherSword;
import com.alex.test.village.villagers.butcher.lead.BringBackStrayActivity;
import com.alex.test.village.villagers.butcher.lead.Footsteps;
import com.alex.test.village.villagers.butcher.lead.LeadDoorways;
import com.alex.test.village.villagers.butcher.lead.LeadSupply;
import com.alex.test.village.villagers.butcher.lead.LeadWalk;
import com.alex.test.village.villagers.butcher.lead.LedAnimals;
import com.alex.test.village.villagers.butcher.lead.RanchStrays;
import com.alex.test.village.villagers.butcher.settings.ButcherSettingsSchema;
import com.alex.test.village.villagers.guard.GuardSwordUtils;
import com.alex.test.village.villagers.rancher.RanchAnimals;
import com.alex.test.village.villagers.rancher.RanchButcherKills;
import com.alex.test.village.villagers.rancher.RanchClaims;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.tools.GetToolActivity;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import com.alex.test.village.villagers.tools.ToolSelectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Butcher's working day: lead spare ranch animals to the Butchery and
 * kill them at the chopping block.
 *
 * <p>Always leaves {@link ButcherSettingsSchema#KEEP_ADULTS} adults per
 * species so the rancher can rebuild the herd, and never touches babies,
 * named animals or animals in love. The butcher walks into the pen, puts its
 * lead on the animal, and walks it out of the pen and along its own route to
 * the Butchery ({@link LeadWalk}: the animal treads in the butcher's
 * footsteps). Gates and doors on the way are held open until the animal is
 * through, then shut behind it ({@link LeadDoorways}). At the chopping block
 * the butcher kills it the vanilla way, sword blow by sword blow; the animal
 * drops its own loot table, the butcher's skill adds to it
 * ({@link ButcherDrops}), and the butcher gathers it up (COLLECT). The meat is
 * then cut up on the block (BLOCK): a show, it is in the pack already.
 *
 * <p>How each of these looks is {@link ButcherMoves}' business.
 *
 * <p>Up to {@link ButcherBalance#cullsPerShift} animals a shift, then the pack is banked.
 * Every way a walk can go wrong ends in {@link #abandonLead}, which lets the
 * animal go without dropping a lead item, frees the doorways it held, and
 * sets the animal aside for a minute.
 */
public final class ButcherActivity extends WorkActivity {

    private enum State { PICK, GO_TO_ANIMAL, LEASH, LEAD_OUT, WALK_BACK, ENTER, KILL, COLLECT, BLOCK, SHARPEN, DEPOSIT, STRAY }

    /**
     * Ticks per sword swing: a level-1 guard's pace and a little slower, a
     * deliberate chop rather than a fight (well past the 10-tick hurt immunity).
     * The clips are made for it: another pace needs new ones (tools/butcher).
     */
    public static final int BLOW_TICKS = VillagerAnimationState.BUTCHER_BLOW_TICKS;
    /** Ticks into a swing when the blade lands, in every blow clip. */
    private static final int STRIKE_TICKS = VillagerAnimationState.BUTCHER_BLOW_HIT;
    /** Blows without a kill before the butcher gives the animal up. */
    private static final int MAX_BLOWS = 12;
    /** An animal that keeps coming off its lead under the blows gets it back on this often, then it is given up. */
    private static final int MAX_RELEADS = 6;
    /** Meat the pack must have room for before a kill: a vanilla roll's worth. */
    private static final int MIN_MEAT_ROOM = 3;
    /** Ticks the drops get to land before the butcher gathers them. */
    private static final int DROP_SETTLE_TICKS = 10;
    /** Gathering the drops of one kill takes no longer than this. */
    private static final int COLLECT_LIMIT = 200;
    /** Marked drops this far from where the animal fell are gathered. */
    private static final double COLLECT_RADIUS = 4.0;
    /** This near a drop the butcher bends down for it; one further off, in reach too, it walks up to first. */
    private static final double SCOOP_SQ = 1.5 * 1.5;
    /** The meat of this many animals a day is cut up on the block: those that pay in full. */
    public static final int CUT_UP_A_DAY = ButcherBalance.FULL_DAY_KILLS;
    /** Further than this from the chopping block, the shift ends without a last look at it. */
    private static final double FINISH_RANGE_SQ = 8.0 * 8.0;
    /** Ticks at the grindstone, the look at the edge after it included. */
    public static final int SHARPEN_TICKS = VillagerAnimationState.BUTCHER_GRIND_TICKS + VillagerAnimationState.BUTCHER_CHECK_TICKS;
    /** Durability a grindstone visit gives back: 1 or 2, once a day. It slows the wear, it does not undo it. */
    private static final int SHARPEN_MIN = 1;
    private static final int SHARPEN_MAX = 2;
    /** The village day of the last grindstone visit, on the butcher's brain data (survives a reload). */
    private static final String TAG_SHARPEN_DAY = "ButcherSharpenDay";
    /** Where a kill's drops lie until they are gathered, and when they fell: kept over the end of a shift and a reload. */
    private static final String TAG_DROPS_AT = "ButcherDropsAt", TAG_DROPS_SINCE = "ButcherDropsSince";
    /** Items lie on the ground this long (5 minutes). */
    private static final long DROPS_LAST_TICKS = 6000L;
    /** Further from its last kill than this at a shift's start, it does not go back. */
    private static final double DROPS_BACK_RANGE = 96.0;

    /** A Butchery further than this from the ranch gate is no use to it. */
    public static final double MAX_BUTCHERY_DIST = 96.0;

    private static final double REACH_SQ = 6.25;
    /**
     * Stepping up to the animal with the lead he lets it go only this far off: at {@link #REACH_SQ} one that ambled along at the
     * edge of his reach sent him back and forth every other tick. {@code RanchStepUp} covers about three blocks.
     */
    private static final double LET_GO_SQ = 9.0;
    /** Walks that found no way to the animal before the butcher leaves it. */
    private static final int MAX_CHASE_REPATHS = 4;
    /** And the longest a chase goes on: 30 s. */
    private static final long CHASE_LIMIT_TICKS = 600L;
    private static final float CHASE_SPEED = 0.6f;
    private static final float LEAD_SPEED = 0.45f;
    /** Animal this many crumbs behind: the butcher waits for it. */
    private static final int WAIT_BEHIND = 4;
    /** And walks on once it is this close again. */
    private static final int RESUME_BEHIND = 2;
    /** Waiting this long (10 s), the butcher walks back to the animal. */
    private static final int WAIT_LIMIT = 200;
    private static final int MAX_WALK_BACKS = 1;
    private static final int MAX_ROUTE_FAILS = 2;
    /** Time allowed to bring the animal onto its spot at the chopping block. */
    private static final int ENTER_LIMIT = 200;
    /** The butcher at the block, the animal still outside this long (5 s): it is put in. */
    private static final int PUT_IN_TICKS = 100;
    /** Put in only while it is this near the butcher: stuck by the door, not lost down the street. */
    private static final double PUT_IN_RANGE = 8.0;
    /** What the leaf of an open single door leaves of the doorway (13/16): a cow, a pig or a sheep, 0.9 wide, never fits. */
    private static final double DOOR_GAP = 13.0 / 16.0;
    /** Hauled at that long, two heaves on the rope with the second just done, and one too wide for the door is through it. */
    private static final int HAULED_IN_TICKS = 64;
    /** Only one this near: right outside the door, not lagging down the street. */
    private static final double HAUL_RANGE = 4.5;

    private State state = State.PICK;

    @Nullable private Animal target;
    @Nullable private RanchBuilding ranch;
    @Nullable private ButcheryBuilding butchery;
    @Nullable private ButcheryBuilding.WorkSpots spots;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos chaseDest;
    /** This chase ended with a fence between them: on to the animal's own tile. */
    private boolean roundByGate;
    @Nullable private Activity sub;
    @Nullable private GetToolActivity fetchTool;
    /** What {@link #fetchTool} is fetching: the lead or the sword. */
    @Nullable private ProfessionToolRequirement fetching;
    @Nullable private BringBackStrayActivity strayJob;
    @Nullable private LeadDoorways doorways;
    /** The butcher's last steps on the walk over, for a lead put on from a distance. */
    private final Footsteps footsteps = new Footsteps();
    /** The lead goes on from where the butcher stands: it could not walk up to the animal. */
    private boolean farLead;

    /** Whether the target is on this butcher's lead right now. */
    private boolean leading;
    private int repaths;
    /** {@link Context#clock()} when the walk to the current animal began. */
    private long chaseSince;
    private int actTimer;
    private int waitTicks;
    private int walkBacks;
    private int routeFails;
    private int enterTicks;
    /** Why the last try to put the animal in said no on this walk, for the give-up's log line. */
    @Nullable private String putInNo;
    /** The lead going on, from the last steps up to the animal on; null when it is not at it. */
    @Nullable private ButcherMoves.LeadOn leadOn;
    /** Butcher and animal in their places for the blows. */
    @Nullable private ButcherMoves.Stance stance;
    private boolean squaredUp;
    private int blows;
    /** How often the lead went back on since the first blow ({@link #putBackOn}). */
    private int releads;
    /** Went down under the last blow, not counted yet: another mod may bring it back while the drops land ({@link #confirmKill}). */
    @Nullable private Animal downed;
    /** The last stroke of a kill is still being played, sword in hand, while the drops land. */
    private boolean swordOut;
    /** Ticks the drops get this time: at least {@link #DROP_SETTLE_TICKS}, and the end of that stroke. */
    private int settleFor = DROP_SETTLE_TICKS;
    /** Ticks into bending down for the drops in reach; -1 when it is not. */
    private int scoop = -1;
    /** Something in reach did not fit the pack at the last scoop. */
    private boolean leftForRoom;
    /** The walk up to a drop is over, in reach of it but no nearer: gathered from there. */
    private boolean scoopFromHere;
    /** The meat of the last kill, cut up on the block next; empty when there is none, or it is done. */
    private ItemStack cutNext = ItemStack.EMPTY;
    /** What is still to do at the block, the first one now; the walk there comes first ({@link #blockTicks} -1). */
    private final java.util.ArrayDeque<VillagerAnimationState> blockMoves = new java.util.ArrayDeque<>();
    @Nullable private ButcheryBuilding.WorkSpots blockAt;
    private int blockTicks = -1;
    /** The last little step onto the tile's middle, at the block and at the grindstone. */
    @Nullable private com.alex.test.village.brain.CraftingStation footing;
    @Nullable private BlockPos sharpenAt;
    /** This shift: the cleaver was drawn along the steel, meat was cut, the cleaver was put away for the day. */
    private boolean steeled, cutThisSession, finished;
    private int collectTicks;
    /** Drops this gathering walked to and could not get within reach of; they are left where they lie. */
    private final Set<UUID> skippedDrops = new HashSet<>();
    /** The drop the current gathering walk is heading for. */
    @Nullable private ItemEntity walkingTo;
    /** Where the last kill fell; its drops are gathered from around here. Null once gathered. */
    @Nullable private BlockPos dropsAt;
    /** This shift has looked for drops the last one left lying ({@link #leftBehind}). */
    private boolean lookedBack;
    /** What the last kill's drops came to, for its diary line. */
    private final Map<Item, Integer> haul = new HashMap<>();
    @Nullable private String killNote;
    /** Banked once already for this kill's drops: a pack still full leaves the rest. */
    private boolean bankedForDrops;
    private boolean workedThisSession;
    private int culledThisSession;
    /** An animal let go inside the Butchery when the pack filled up; fetched again after banking. */
    @Nullable private UUID strandedInside;
    /**
     * The pen the animal waiting in the Butchery came from: if the wait ends
     * without a kill it is handed back to this pen. Cleared with {@link #strandedInside}.
     */
    @Nullable private RanchBuilding strandedRanch;

    /** The animals this butcher holds {@link RanchClaims} claims on, so ranchers leave them be. */
    private final List<UUID> claimed = new ArrayList<>();

    // =========================================================================
    // WorkActivity contract
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        Status status = tickWork(ctx);
        syncClaims(ctx);
        return status;
    }

    /** Holds claims on the current target and on an animal waiting in the Butchery, refreshed each tick. */
    private void syncClaims(Context ctx) {
        UUID me = ctx.npc().getUUID();
        long now = ctx.level().getGameTime();
        List<UUID> wanted = new ArrayList<>(2);
        if (target != null && target.isAlive()) wanted.add(target.getUUID());
        if (strandedInside != null && !wanted.contains(strandedInside)) wanted.add(strandedInside);
        if (downed != null && downed.isAlive()) wanted.add(downed.getUUID());
        for (UUID old : claimed) if (!wanted.contains(old)) RanchClaims.release(old, me);
        for (UUID id : wanted) RanchClaims.claim(id, me, now);
        claimed.clear();
        claimed.addAll(wanted);
    }

    private Status tickWork(Context ctx) {
        // Working off: nothing new starts, but an animal on the lead or under
        // the blade is finished first and its drops gathered.
        if (!holdsThroughSettingsChange() && sub == null && move == null && target == null
                && !settings(ctx).getBool(ButcherSettingsSchema.WORK_ENABLED)) {
            return Status.DONE; // duty disabled and nothing in-flight to clean up
        }

        if (fetchTool != null) {
            Status status = fetchTool.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            fetchTool.stop(ctx);
            fetchTool = null;
            boolean sword = fetching == ButcherSword.REQUIREMENT;
            fetching = null;
            if (sword ? ButcherSword.slot(ctx.npc()) < 0 : !LeadSupply.hasLead(ctx.npc())) {
                ButcherStatus.set(ctx, sword ? ButcherStatus.NEEDS_SWORD : ButcherStatus.NEEDS_LEAD);
                return Status.FAILED;
            }
        }

        return switch (state) {
            case PICK -> tickPick(ctx);
            case GO_TO_ANIMAL -> tickGoToAnimal(ctx);
            case LEASH -> tickLeash(ctx);
            case LEAD_OUT -> tickLeadOut(ctx);
            case WALK_BACK -> tickWalkBack(ctx);
            case ENTER -> tickEnter(ctx);
            case KILL -> tickKill(ctx);
            case COLLECT -> tickCollect(ctx);
            case BLOCK -> tickBlock(ctx);
            case SHARPEN -> tickSharpen(ctx);
            case DEPOSIT -> tickDeposit(ctx);
            case STRAY -> tickStray(ctx);
        };
    }

    @Override
    public void doStop(Context ctx) {
        if (leading && target != null) abandonLead(ctx, Kind.CALLED_AWAY, "the shift was interrupted");
        if (doorways != null && ctx.level() instanceof ServerLevel level) {
            doorways.releaseAll(level, ctx.npc(), target);
            doorways = null;
        }
        if (fetchTool != null) { fetchTool.stop(ctx); fetchTool = null; fetching = null; }
        if (strayJob != null) { strayJob.stop(ctx); strayJob = null; }
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        // An animal left waiting in the Butchery is not forgotten with the shift: its pen takes it home.
        Animal waiting = strandedAnimal(ctx);
        if (waiting != null) giveUpWaiting(ctx, waiting, "the shift ended");
        UUID me = ctx.npc().getUUID();
        for (UUID id : claimed) RanchClaims.release(id, me);
        claimed.clear();
        target = null;
        if (downed != null) confirmKill(ctx);
        // Called away (a raid, a fright) right after a kill: what lies at its feet comes along, nobody comes back for it.
        if (state == State.COLLECT && dropsAt != null && ctx.npc().isAlive()) {
            for (ItemEntity drop : dropsInReach(ctx)) take(ctx, drop);
            logHaul(ctx, " (called away)");
            dropsAt = null;
        }
        endMoves(ctx);
        showNothing(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }

    /** Whatever it was in the middle of showing is over: its clip, what that clip had in its hands, and its own notes on it. */
    private void endMoves(Context ctx) {
        leadOn = null;
        stance = null;
        swordOut = false;
        scoop = -1;
        scoopFromHere = false;
        blockMoves.clear();
        blockAt = null;
        blockTicks = -1;
        footing = null;
        sharpenAt = null;
        ButcherMoves.stop(ctx.npc());
    }

    @Override
    public boolean isMovingPhase() {
        return move != null && !leading && state != State.KILL;
    }

    /** Not while an animal is on the lead or under the blade; danger, fleeing and the alarm still stop it. */
    @Override
    public boolean allowsRoutineInterruption() {
        return !leading() && state != State.KILL && state != State.COLLECT && actTimer <= 0;
    }

    @Override
    public boolean allowsChatWhileWalking() {
        return !leading();
    }

    /**
     * A settings change, Working off among them, never makes the butcher let
     * an animal go: one on the lead or under the blade is finished, and its
     * drops gathered, before the new settings count.
     */
    @Override
    public boolean holdsThroughSettingsChange() {
        return leading() || state == State.KILL || dropsAt != null;
    }

    /** An animal on this butcher's lead: its own cull, or a stray it is bringing home. */
    private boolean leading() {
        return leading || strayJob != null && strayJob.isLeading();
    }

    // =========================================================================
    // States
    // =========================================================================

    private Status tickPick(Context ctx) {
        if (!lookedBack) {
            lookedBack = true;
            if (dropsAt == null) dropsAt = leftBehind(ctx);
        }
        // Drops left on the floor when the pack was full come first, also with no lead or sword left.
        if (dropsAt != null) {
            beginCollect(ctx, "back for the drops left on the floor");
            return Status.RUNNING;
        }
        if (!LeadSupply.hasLead(ctx.npc())) {
            if (!GetToolActivity.canAcquire(ctx, LeadSupply.REQUIREMENT)) {
                ButcherStatus.set(ctx, ButcherStatus.NEEDS_LEAD);
                return finishSession(ctx);
            }
            fetching = LeadSupply.REQUIREMENT;
            fetchTool = new GetToolActivity(LeadSupply.REQUIREMENT);
            return Status.RUNNING;
        }
        // The kill is real blows: no sword, no work.
        if (ButcherSword.slot(ctx.npc()) < 0) {
            if (!GetToolActivity.canAcquire(ctx, ButcherSword.REQUIREMENT)) {
                ButcherStatus.set(ctx, ButcherStatus.NEEDS_SWORD);
                return finishSession(ctx);
            }
            fetching = ButcherSword.REQUIREMENT;
            fetchTool = new GetToolActivity(ButcherSword.REQUIREMENT);
            return Status.RUNNING;
        }
        // An animal left in the Butchery when the pack was full comes first.
        Animal stranded = strandedAnimal(ctx);
        if (stranded != null && !butchery.canButcher()) {
            // No block to take it to any more: its pen takes it home instead.
            endWait(ctx, stranded);
            diary(ctx, "BUTCHER gave up the " + name(stranded)
                    + " waiting in the Butchery: the Butchery stopped working, its pen takes it back");
            stranded = null;
        }
        if (stranded != null && roomFor(ctx, RanchAnimals.meatFor(stranded.getType())) >= MIN_MEAT_ROOM) {
            target = stranded;
            ranch = strandedRanch; // its own pen, so a failed fetch is handed back to that one
            beginChase(ctx, "fetching the " + name(stranded) + " left in the Butchery");
            return Status.RUNNING;
        }
        if (culledThisSession >= cullsPerShift(ctx)) {
            if (beginFinish(ctx)) return Status.RUNNING;
            return goDeposit(ctx);
        }

        boolean[] noRoom = new boolean[1];
        String[] problem = new String[1];
        Pick pick = findCull(ctx, noRoom, problem);
        if (pick == null) {
            if (beginFinish(ctx)) return Status.RUNNING;
            if (noRoom[0]) {
                if (DepositActivity.countDepositable(ctx) > 0) return goDeposit(ctx);
                // Nothing can be banked, so the pack stays full: say why.
                ButcherStatus.set(ctx, fullPackStatus(ctx));
                return finishSession(ctx);
            }
            // Nothing to cull: an idle butcher brings home a pen animal that got out.
            RanchStrays.Stray stray = RanchStrays.strayFor(ctx);
            if (stray != null) {
                strayJob = new BringBackStrayActivity(stray.ranch(), stray.animal());
                transition(ctx, State.STRAY, "nothing to cull, bringing back a stray");
                return Status.RUNNING;
            }
            // Every pen with a spare animal had a problem: show the first one.
            if (problem[0] != null) ButcherStatus.set(ctx, problem[0]);
            return finishSession(ctx);
        }
        target = pick.animal();
        ranch = pick.ranch();
        butchery = pick.butchery();
        beginChase(ctx, "picked " + name(target));
        return Status.RUNNING;
    }

    private void beginChase(Context ctx, String why) {
        chaseSince = ctx.clock();
        repaths = 0;
        walkBacks = 0;
        routeFails = 0;
        move = null;
        farLead = false;
        roundByGate = false;
        footsteps.clear();
        transition(ctx, State.GO_TO_ANIMAL, why);
    }

    private Status tickGoToAnimal(Context ctx) {
        if (target == null || !target.isAlive()) {
            dropTarget(ctx, "target gone");
            return Status.RUNNING;
        }
        if (ctx.npc().distanceToSqr(target) <= REACH_SQ && nothingBetween(ctx, target)) return reachedAnimal(ctx);
        footsteps.record(ctx.npc());
        if (move != null) {
            Status status = move.tickOuter(ctx);
            if (status == Status.RUNNING) {
                if (chaseDest != null && target.blockPosition().distSqr(chaseDest) > 25.0) {
                    move.stop(ctx);
                    move = null; // stale leg: re-path from wherever we are
                }
                return Status.RUNNING;
            }
            move.stop(ctx);
            move = null;
            if (ctx.npc().distanceToSqr(target) <= REACH_SQ) {
                // A walk ends about two blocks off, fence or no fence: once more, onto its very tile, so round through the gate.
                // Still a fence between them after that: over it after all.
                if (roundByGate || status == Status.FAILED || nothingBetween(ctx, target)) return reachedAnimal(ctx);
                roundByGate = true;
                return Status.RUNNING;
            }
            // Two tiles off counts as arrived but can be out of reach: he "arrived" on the spot for 30 s beside a cow boxed into a
            // corner. So on to its very tile, and if the others will not let him through, the lead goes on from here.
            if (NavGraph.feetCell(ctx.npc()).distSqr(target.blockPosition()) <= 4.0) {
                if (roundByGate && leadFromHere(ctx)) return Status.RUNNING;
                roundByGate = true;
            }
            if (status == Status.FAILED && ++repaths > MAX_CHASE_REPATHS) {
                if (leadFromHere(ctx)) return Status.RUNNING;
                RanchClaims.markUnreachable(ctx.npc().getUUID(), target.getUUID(), ctx.level().getGameTime());
                LeadWalk.log(target, "butcher could not reach it, " + String.format("%.1f", ctx.npc().distanceTo(target)) + " away, in sight " + ctx.npc().hasLineOfSight(target));
                dropTarget(ctx, "could not reach " + name(target));
            }
            return Status.RUNNING;
        }
        // A fresh walk after a wandering animal is no failure; only time is.
        if (ctx.clock() - chaseSince > CHASE_LIMIT_TICKS) {
            if (leadFromHere(ctx)) return Status.RUNNING;
            RanchClaims.markUnreachable(ctx.npc().getUUID(), target.getUUID(), ctx.level().getGameTime());
            LeadWalk.log(target, "butcher gave up chasing it after 30 s, " + String.format("%.1f", ctx.npc().distanceTo(target)) + " away, in sight " + ctx.npc().hasLineOfSight(target));
            dropTarget(ctx, "gave up chasing " + name(target));
            return Status.RUNNING;
        }
        chaseDest = target.blockPosition();
        move = new MoveActivity(chaseDest, CHASE_SPEED, roundByGate, roundByGate);
        return Status.RUNNING;
    }

    private Status reachedAnimal(Context ctx) {
        if (move != null) { move.stop(ctx); move = null; }
        transition(ctx, State.LEASH, "reached " + name(target));
        return Status.RUNNING;
    }

    /**
     * No fence, gate or wall between him and the animal at knee height. An animal at the pen's edge used to count as reached
     * while he still walked past outside: led from there it stood behind its fence until the stuck rules brought it over.
     */
    private static boolean nothingBetween(Context ctx, Animal animal) {
        Vec3 from = ctx.npc().position().add(0, 0.4, 0);
        Vec3 to = animal.position().add(0, 0.4, 0);
        return ctx.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.npc()))
                .getType() == HitResult.Type.MISS;
    }

    /**
     * No way up to the animal (stuck in a hole, behind a fence corner): the
     * lead goes on from where the butcher stands if the animal is in sight
     * and within {@link Footsteps#FAR_LEAD_RANGE}. It then climbs out toward
     * the butcher, or its stuck rules bring it up onto the butcher's last
     * footsteps. False when it is too far or out of sight.
     */
    private boolean leadFromHere(Context ctx) {
        if (farLead || !footsteps.canLeadFromHere(ctx.npc(), target)) return false;
        if (move != null) { move.stop(ctx); move = null; }
        farLead = true;
        transition(ctx, State.LEASH, "could not walk up to " + name(target) + "; leading it from here");
        return true;
    }

    /**
     * Up to the animal's face and the lead over its head, one move ({@link ButcherMoves.LeadOn}); the real rope goes on in
     * the middle of it, and at its end they walk off. A lead put on from a distance goes on at once.
     */
    private Status tickLeash(Context ctx) {
        if (leading) {
            if (tickLeadSafety(ctx) == null) return Status.RUNNING;
            if (leadOn == null || leadOn.tick(ctx.npc()) == ButcherMoves.LeadOn.Step.DONE) walkOff(ctx);
            return Status.RUNNING;
        }
        if (target == null || !target.isAlive()) {
            dropTarget(ctx, "target gone before the lead went on");
            return Status.RUNNING;
        }
        if (!farLead && ctx.npc().distanceToSqr(target) > LET_GO_SQ) {
            endMoves(ctx);
            transition(ctx, State.GO_TO_ANIMAL, name(target) + " moved off");
            return Status.RUNNING;
        }
        // One that would not stand for it for so long gets the lead at once.
        if (!farLead && (leadOn != null || ctx.clock() - chaseSince <= CHASE_LIMIT_TICKS)) {
            if (leadOn == null) {
                if (!mayLeadOff(ctx)) return Status.RUNNING;
                leadOn = new ButcherMoves.LeadOn(target);
            }
            if (leadOn.tick(ctx.npc()) == ButcherMoves.LeadOn.Step.BUSY) return Status.RUNNING;
        }
        if (!mayLeadOff(ctx)) return Status.RUNNING;
        ButcheryBuilding place = butchery;
        ctx.npc().getLookControl().setLookAt(target, 30f, 30f);
        if (!LedAnimals.start(target, ctx.npc())) {
            dropTarget(ctx, "could not put the lead on " + name(target));
            return Status.RUNNING;
        }
        leading = true;
        putInNo = null;
        if (farLead) {
            LeadWalk walk = LedAnimals.trailOf(target);
            if (walk != null) walk.seedFootsteps(footsteps.near(ctx.npc()));
        }
        showLead(ctx);
        doorways = new LeadDoorways();
        spots = freeSpots(ctx, place);
        if (leadOn == null) walkOff(ctx);
        return Status.RUNNING;
    }

    /** The lead is on: off to the Butchery. */
    private void walkOff(Context ctx) {
        leadOn = null;
        startLeadMove(ctx);
        waitTicks = 0;
        transition(ctx, State.LEAD_OUT, "leading " + name(target) + " to the Butchery");
    }

    /** The cull rules and the Butchery once more, before the lead goes on. False: the animal was dropped. */
    private boolean mayLeadOff(Context ctx) {
        boolean fromStranded = target.getUUID().equals(strandedInside);
        // A player named or saddled it while it waited: a pet or a ride, never culled.
        if (fromStranded && isPlayersAnimal(target)) {
            dropTarget(ctx, name(target) + whyPlayers(target)); // ends the wait: its pen takes it back
            return false;
        }
        if (!fromStranded && !stillCullable(ctx, target)) {
            dropTarget(ctx, name(target) + " is no longer spare");
            return false;
        }
        if (butchery == null || !butchery.canButcher()) {
            dropTarget(ctx, "the Butchery is gone");
            return false;
        }
        return true;
    }

    private void startLeadMove(Context ctx) {
        if (move != null) move.stop(ctx);
        BlockPos dest = spots != null ? spots.killSpot() : butchery.killSpot();
        // Onto the tile beside the block itself: "within a block of it" stopped the
        // butcher a tile short, by the door, and the animal behind it waited outside.
        move = new MoveActivity(dest, LEAD_SPEED, true, true);
    }

    private Status tickLeadOut(Context ctx) {
        LeadWalk.Result result = tickLeadSafety(ctx);
        if (result == null) return Status.RUNNING; // gave up or lost: already handled
        // In the room on the last steps, and the stuck rules or the door clock ran out: not given up.
        if (result == LeadWalk.Result.STUCK) return killOnTheWay(ctx);

        LeadWalk walk = LedAnimals.trailOf(target);
        int behind = walk == null ? 0 : walk.crumbsBehind();
        boolean waiting = waitTicks > 0;
        if (result == LeadWalk.Result.TOO_FAR || behind >= WAIT_BEHIND || (waiting && behind > RESUME_BEHIND)) {
            ctx.model().holdStillForCare();
            ButcherMoves.leading(ctx.npc(), target, waitTicks);
            if (hauledIn(ctx, waitTicks)) {
                waitTicks = 0;
                return Status.RUNNING;
            }
            if (++waitTicks >= WAIT_LIMIT) {
                if (walkBacks >= MAX_WALK_BACKS) {
                    abandonLead(ctx, Kind.FELL_BEHIND, name(target) + " could not keep up");
                    return Status.RUNNING;
                }
                walkBacks++;
                waitTicks = 0;
                if (move != null) { move.stop(ctx); move = null; }
                if (walk != null) walk.restartFrom(target.position());
                move = new MoveActivity(target.blockPosition(), LEAD_SPEED);
                transition(ctx, State.WALK_BACK, "walking back to " + name(target));
            }
            return Status.RUNNING;
        }
        waitTicks = 0;
        ButcherMoves.leading(ctx.npc(), target, 0);

        if (move == null) startLeadMove(ctx);
        Status status = move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        move.stop(ctx);
        move = null;
        if (status == Status.FAILED) {
            if (++routeFails >= MAX_ROUTE_FAILS) {
                abandonLead(ctx, Kind.NO_WAY, "no way through to the Butchery");
            }
            return Status.RUNNING;
        }
        enterTicks = 0;
        transition(ctx, State.ENTER, "at the chopping block, bringing " + name(target) + " in");
        return Status.RUNNING;
    }

    private Status tickWalkBack(Context ctx) {
        LeadWalk.Result result = tickLeadSafety(ctx);
        if (result == null) return Status.RUNNING;
        if (result == LeadWalk.Result.STUCK) return killOnTheWay(ctx);
        ButcherMoves.leading(ctx.npc(), target, 0);
        boolean close = ctx.npc().distanceToSqr(target) <= REACH_SQ;
        Status status = close ? Status.DONE : move == null ? Status.FAILED : move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        if (move != null) { move.stop(ctx); move = null; }
        if (!close && ctx.npc().distanceToSqr(target) > 16.0) {
            abandonLead(ctx, Kind.FELL_BEHIND, "could not get back to " + name(target));
            return Status.RUNNING;
        }
        LeadWalk walk = LedAnimals.trailOf(target);
        if (walk != null) walk.restartFrom(target.position());
        startLeadMove(ctx);
        transition(ctx, State.LEAD_OUT, "back with " + name(target) + ", leading on");
        return Status.RUNNING;
    }

    /** The kill where it stands from the walk in or the walk back: the butcher stops walking first. */
    private Status killOnTheWay(Context ctx) {
        if (move != null) {
            move.stop(ctx);
            move = null;
        }
        waitTicks = 0;
        return beginKill(ctx);
    }

    private Status tickEnter(Context ctx) {
        LeadWalk.Result result = tickLeadSafety(ctx);
        if (result == null) return Status.RUNNING;
        // In the room, and the stuck rules or the door clock ran out: not given up.
        if (result == LeadWalk.Result.STUCK) return beginKill(ctx);
        BlockPos animalSpot = spots != null ? spots.animalSpot() : butchery.animalSpot();
        BlockPos killSpot = spots != null ? spots.killSpot() : butchery.killSpot();
        Vec3 spot = animalSpot == null ? null : animalStand(ctx, animalSpot, killSpot);
        ctx.npc().getLookControl().setLookAt(target, 30f, 30f);
        LeadWalk walk = LedAnimals.trailOf(target);
        // As far as the trail takes it: all of it walked, or waiting at the
        // butcher's heels with the last crumbs too near the butcher to step on.
        // Only the first used to count, and an animal at the heels keeps its
        // last crumbs, so it stood in the doorway until it was put in.
        boolean walkedUp = walk == null || walk.crumbsBehind() == 0 || walk.waitingAtHeels();
        boolean inside = onRoomTile(butchery.getNavMeshBlocks(), target);
        if (!inside && walkedUp && spot != null && target.distanceTo(ctx.npc()) <= 3.0) {
            // The trail ends where the butcher stands and the animal stops short
            // of it: in the doorway, when the block is near the door. It walks
            // on through the door to the first tile inside, then to its spot;
            // straight to its spot when the butcher stands on that first tile.
            BlockPos entry = butchery.entryTile();
            boolean entryFree = butchery.getNavMeshBlocks().contains(entry)
                    && !entry.equals(NavGraph.feetCell(ctx.npc()));
            Vec3 in = entryFree ? Vec3.atBottomCenterOf(entry) : spot;
            lastSteps(ctx, walk, in);
        }
        if (inside) {
            // In the room: the last steps go onto its spot beside the block, not
            // along the trail (which ends where the butcher stands), and the
            // door can shut behind it.
            if (spot != null) lastSteps(ctx, walk, spot);
            if (doorways != null && ctx.level() instanceof ServerLevel level) {
                doorways.closeClearOf(level, ctx.npc(), target);
            }
        }
        boolean onSpot = spot != null && horizontalDist(target.position(), spot) <= 0.7;
        ButcherMoves.leading(ctx.npc(), target, inside ? 0 : enterTicks);
        if (!inside && hauledIn(ctx, enterTicks)) {
            enterTicks = 0;
            return Status.RUNNING;
        }
        enterTicks++;
        if (inside && (onSpot || (enterTicks >= 60 && target.distanceTo(ctx.npc()) <= 2.0))) {
            return beginKill(ctx);
        }
        // The butcher is at the block and the animal still outside after 5 s:
        // it is put in (tried once a second until it fits somewhere).
        if (!inside && enterTicks >= PUT_IN_TICKS && enterTicks % 20 == 0
                && putInside(ctx, "still outside after " + enterTicks / 20 + " s")) {
            enterTicks = 0;
            return Status.RUNNING;
        }
        if (enterTicks >= ENTER_LIMIT) {
            if (inside && target.distanceTo(ctx.npc()) <= 3.0) {
                return beginKill(ctx); // not on its spot, but in the room: done where it stands
            }
            abandonLead(ctx, Kind.WOULD_NOT_COME_IN, name(target) + " would not come into the Butchery");
        }
        return Status.RUNNING;
    }

    /**
     * The butcher stands in the Butchery and the animal on its lead is stuck
     * outside: a single door is narrower than a cow or pig (an open leaf
     * leaves 13/16 of a block, they are 0.9 wide), so no hop or bring-up can
     * get it through. It is put in: on its spot by the block, else the tile
     * inside the door, else the room tile nearest its spot that it fits on,
     * never on the butcher. False when the butcher is not inside, the animal
     * is in already or more than {@link #PUT_IN_RANGE} away, or nothing fits.
     */
    private boolean putInside(Context ctx, String why) {
        if (target == null || butchery == null) return false;
        Set<BlockPos> room = butchery.getNavMeshBlocks();
        if (!onRoomTile(room, ctx.npc())) return putInNo("the butcher is not in the room");
        if (onRoomTile(room, target)) return putInNo("it is in the room already");
        if (target.distanceTo(ctx.npc()) > PUT_IN_RANGE) {
            return putInNo(String.format("it is %.1f away (over %.0f)", target.distanceTo(ctx.npc()), PUT_IN_RANGE));
        }
        LeadWalk walk = LedAnimals.trailOf(target);
        if (walk == null) return putInNo("it has no trail");
        BlockPos animalSpot = spots != null ? spots.animalSpot() : butchery.animalSpot();
        BlockPos killSpot = spots != null ? spots.killSpot() : butchery.killSpot();
        Vec3 first = animalSpot == null ? null : animalStand(ctx, animalSpot, killSpot);
        List<Vec3> tries = new ArrayList<>();
        if (first != null) tries.add(first);
        BlockPos entry = butchery.entryTile();
        if (entry != null && room.contains(entry)) tries.add(Vec3.atBottomCenterOf(entry));
        Vec3 near = first != null ? first : ctx.npc().position();
        List<BlockPos> rest = new ArrayList<>(room);
        rest.sort(java.util.Comparator.comparingDouble(p -> Vec3.atBottomCenterOf(p).distanceToSqr(near)));
        for (BlockPos tile : rest) tries.add(Vec3.atBottomCenterOf(tile));
        double keepOff = LeadWalk.keepOff(ctx.npc(), target);
        for (Vec3 spot : tries) {
            if (horizontalDist(spot, ctx.npc().position()) < keepOff) continue;
            if (walk.placeAt(target, spot)) {
                LeadWalk.log(target, "put inside the Butchery: " + why);
                diary(ctx, "BUTCHER " + name(target) + " was stuck outside; put it in (" + why + ")");
                putInNo = null;
                return true;
            }
        }
        LeadWalk.log(target, "could not put it inside the Butchery: no room tile fits it (" + why + ")");
        return putInNo("no room tile fits it");
    }

    /**
     * One that cannot fit through a single door comes in with the second heave on the rope, instead of standing outside until
     * the stuck rules run out (8 s). A double door it walks through by itself.
     */
    private boolean hauledIn(Context ctx, int waited) {
        return waited >= HAULED_IN_TICKS && (waited - HAULED_IN_TICKS) % 32 == 0 && target.getBbWidth() > DOOR_GAP
                && ctx.npc().distanceTo(target) <= HAUL_RANGE && putInside(ctx, "hauled through the door");
    }

    /** Keeps why {@link #putInside} said no; always false. */
    private boolean putInNo(String why) {
        putInNo = why;
        return false;
    }

    /**
     * Whether {@code body} stands on one of {@code room}'s tiles. A tile is the
     * feet cell over its floor block, a stair counted full height, but a body
     * on a stair's lower step or a bottom slab stands half a block lower: its
     * {@code blockPosition()} is that stair or slab, one under the tile. So the
     * walker's feet cell ({@link NavGraph#feetCell}) counts too.
     */
    private static boolean onRoomTile(Set<BlockPos> room, Entity body) {
        return room.contains(body.blockPosition()) || room.contains(NavGraph.feetCell(body));
    }

    /** The animal's last steps onto {@code to}, with the lead walk's stuck help (hop, slide, put on the spot). */
    private void lastSteps(Context ctx, @Nullable LeadWalk walk, Vec3 to) {
        if (walk == null) {
            target.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.0);
        } else if (walk.lastSteps(target, to, 1.0)) {
            diary(ctx, "BUTCHER " + name(target) + " was stuck in the doorway; put it through");
        }
    }

    /**
     * Where the animal stands: its spot, moved off the kill spot far enough
     * to leave half a block between it and the butcher. The two tiles are
     * side by side, which put a cow's flank 0.25 from the butcher.
     */
    private Vec3 animalStand(Context ctx, BlockPos animalSpot, @Nullable BlockPos killSpot) {
        Vec3 spot = Vec3.atBottomCenterOf(animalSpot);
        if (killSpot == null || target == null) return spot;
        Vec3 away = spot.subtract(Vec3.atBottomCenterOf(killSpot)).multiply(1, 0, 1);
        double apart = away.length();
        double extra = LeadWalk.keepOff(ctx.npc(), target) - apart;
        if (apart < 1.0e-3 || extra <= 0) return spot;
        return spot.add(away.scale(extra / apart));
    }

    private Status beginKill(Context ctx) {
        Animal animal = target;
        Item meat = RanchAnimals.meatFor(animal.getType());
        if (meat == null || roomFor(ctx, meat) < MIN_MEAT_ROOM) {
            // The pack filled up on the way: let it wait here, bank, come back for it.
            LedAnimals.release(animal, "pack full, waiting in the Butchery");
            leading = false;
            closeDoorways(ctx);
            // Only one waits at a time: one already waiting is handed back to its pen first.
            if (strandedInside != null && !strandedInside.equals(animal.getUUID())) {
                Animal first = strandedAnimal(ctx);
                if (first != null) giveUpWaiting(ctx, first, "another animal has to wait in its place");
            }
            strandedInside = animal.getUUID();
            strandedRanch = ranch;
            target = null;
            endMoves(ctx);
            showNothing(ctx);
            diary(ctx, "BUTCHER pack full; left " + name(animal) + " in the Butchery, banking first");
            return goDeposit(ctx);
        }
        blows = 0;
        releads = 0;
        actTimer = 0;
        endMoves(ctx);
        // It stands from here on: no last footsteps to follow while it is put in its place.
        LeadWalk walk = LedAnimals.trailOf(animal);
        if (walk != null) walk.restartFrom(ctx.npc().position());
        equipSword(ctx);
        stance = new ButcherMoves.Stance(ctx.npc(), animal);
        squaredUp = false;
        transition(ctx, State.KILL, "killing " + name(animal));
        return Status.RUNNING;
    }

    /** One blow at the animal, the blade landing {@link #STRIKE_TICKS} in. */
    private void startSwing(Context ctx) {
        equipSword(ctx);
        ctx.npc().swing(InteractionHand.MAIN_HAND);
        // Level 50's one clean stroke is the last one: a weaker sword's blows before it are ordinary ones.
        boolean clean = ButcherBalance.alwaysCrit(skillLevel(ctx)) && target.getHealth() <= blowDamage(ctx, swordInPack(ctx));
        ctx.npc().startWorkAnimation(ButcherMoves.blow(target, clean), 1f);
        actTimer = BLOW_TICKS;
    }

    private static ItemStack swordInPack(Context ctx) {
        int slot = ButcherSword.slot(ctx.npc());
        return slot >= 0 ? ctx.npc().getInventory().getSlot(slot) : ItemStack.EMPTY;
    }

    private static float blowDamage(Context ctx, ItemStack sword) {
        return ButcherBalance.blowDamage(skillLevel(ctx), GuardSwordUtils.attackDamage(sword));
    }

    private Status tickKill(Context ctx) {
        // Down between blows (it burned): the kill is still the butcher's.
        if (target != null && blows > 0 && target.isDeadOrDying()) return onKilled(ctx, target);
        // Another mod took the lead off under the blow: back on, and the next blow goes on from here.
        if ((target == null || !LedAnimals.isLedBy(target, ctx.npc())) && !putBackOn(ctx)) {
            leading = false;
            actTimer = 0;
            closeDoorways(ctx);
            showNothing(ctx);
            // Hit, alive and not on the lead again: a give-up like any other.
            if (target != null && target.isAlive() && blows > 0) {
                if (isPlayersAnimal(target)) abandonLead(ctx, Kind.PLAYERS_ANIMAL, name(target) + whyPlayers(target));
                else if (heldByOther(ctx, target)) abandonLead(ctx, Kind.PLAYERS_ANIMAL, "somebody else has " + name(target) + " now");
                else abandonLead(ctx, Kind.WOULD_NOT_GO_DOWN, name(target) + " survived the blow and came off its lead");
                return Status.RUNNING;
            }
            // Still alive at the block with no lead on it: its pen takes it back.
            if (target != null) letGoToPen(ctx, ranch, target);
            dropTarget(ctx, "lost the animal at the block");
            return Status.RUNNING;
        }
        LedAnimals.tickWalk(ctx.npc(), target); // keeps the lead alive; the trail is empty, it stands
        tickDoorways(ctx);
        // Side by side in their places before the first blow, and held there between them.
        boolean placed = stance.tick(ctx.npc());
        if (!squaredUp) {
            if (!placed) return Status.RUNNING;
            squaredUp = true;
            startSwing(ctx);
            return Status.RUNNING;
        }
        // Stood still for a player meanwhile (VillagerBrain put the clip away): this blow once more, or the next one.
        if (!ctx.npc().getAnimation().isButcherBlow()) {
            startSwing(ctx);
            return Status.RUNNING;
        }
        actTimer--;
        if (actTimer == BLOW_TICKS - STRIKE_TICKS) {
            blows++;
            if (strike(ctx, target)) return onKilled(ctx, target);
            if (blows >= MAX_BLOWS) {
                actTimer = 0;
                abandonLead(ctx, Kind.WOULD_NOT_GO_DOWN, name(target) + " would not go down");
                return Status.RUNNING;
            }
        }
        if (actTimer <= 0) startSwing(ctx);
        return Status.RUNNING;
    }

    /**
     * The lead came off an animal that was hit and lives: on again, as long as it stands in reach, nobody else has it
     * and it was not put back on {@link #MAX_RELEADS} times already. The blows so far still count.
     */
    private boolean putBackOn(Context ctx) {
        Animal animal = target;
        if (animal == null || !animal.isAlive() || blows == 0 || releads >= MAX_RELEADS) return false;
        if (ctx.npc().distanceToSqr(animal) > REACH_SQ || isPlayersAnimal(animal) || heldByOther(ctx, animal)) return false;
        // Still tied to him, only not led any more: a new lead goes on a free animal.
        if (animal.getLeashHolder() == ctx.npc()) animal.dropLeash(true, false);
        if (!LedAnimals.start(animal, ctx.npc())) return false;
        releads++;
        // It stands, as at the start of the kill.
        LeadWalk walk = LedAnimals.trailOf(animal);
        if (walk != null) walk.restartFrom(ctx.npc().position());
        return true;
    }

    /** On somebody else's lead, a player's or another villager's, or another villager is busy with it. */
    private static boolean heldByOther(Context ctx, Animal animal) {
        if (LedAnimals.isLed(animal) && !LedAnimals.isLedBy(animal, ctx.npc())) return true;
        if (RanchClaims.isClaimedByOther(animal.getUUID(), ctx.npc().getUUID(), ctx.level().getGameTime())) return true;
        if (animal.isLeashed()) return animal.getLeashHolder() != ctx.npc();
        // Its data was just loaded anew (a command changed it): who holds it is only known by id until its next tick.
        Leashable.LeashData rope = animal.getLeashData();
        return rope != null && rope.delayedLeashInfo != null
                && !rope.delayedLeashInfo.left().filter(ctx.npc().getUUID()::equals).isPresent();
    }

    /**
     * One blow, the vanilla way: the sword's damage (Sharpness counted) as a
     * mob's attack, a critical from Clean Kill, Fire Aspect setting it alight
     * first so the meat comes off cooked. True when it went down.
     */
    private boolean strike(Context ctx, Animal animal) {
        ItemStack sword = swordInPack(ctx);
        boolean crit = ButcherBalance.alwaysCrit(skillLevel(ctx));
        float damage = blowDamage(ctx, sword);
        double fire = ToolSelectionHelper.effectiveEnchantmentLevel(sword, Enchantments.FIRE_ASPECT);
        if (fire > 0) animal.igniteForSeconds((float) (4.0 * fire));
        // A player's sword: Looting on the kill at its share (PlayerGear).
        Vec3 stood = animal.getDeltaMovement();
        boolean landed = com.alex.test.village.tokens.PlayerGear.withWorkingMainHand(ctx.npc(),
                () -> animal.hurt(ctx.npc().damageSources().mobAttack(ctx.npc()), damage));
        animal.setDeltaMovement(stood);   // on the lead and held: a blow does not throw it across the room
        if (landed) {
            ctx.level().playSound(null, animal.blockPosition(),
                    crit ? SoundEvents.PLAYER_ATTACK_CRIT : SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.NEUTRAL, 1.0f, 1.0f);
            if (crit && ctx.level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.CRIT, animal.getX(), animal.getY(0.6), animal.getZ(),
                        8, 0.3, 0.3, 0.3, 0.1);
            }
            wearSword(ctx);
        }
        return animal.isDeadOrDying();
    }

    /** It went down: the vanilla death has dropped its loot; gather it. It counts once the drops have landed ({@link #confirmKill}). */
    private Status onKilled(Context ctx, Animal animal) {
        if (LedAnimals.isLedBy(animal, ctx.npc())) LedAnimals.release(animal, "killed");
        leading = false;
        // The stroke is played out, sword in hand, while the drops land (tickCollect puts it away).
        int strokeLeft = actTimer;
        actTimer = 0;
        stance = null;
        if (animal.getUUID().equals(strandedInside)) {
            strandedInside = null;
            strandedRanch = null;
        }
        closeDoorways(ctx);
        target = null;
        downed = animal;
        killNote = name(animal) + " (lvl " + skillLevel(ctx) + ", " + blows
                + (blows == 1 ? " blow)" : " blows)");
        haul.clear();
        cutNext = ItemStack.EMPTY;
        bankedForDrops = false;
        dropsAt = animal.blockPosition();
        ctx.npc().getBrainData().putLong(TAG_DROPS_AT, dropsAt.asLong());
        ctx.npc().getBrainData().putLong(TAG_DROPS_SINCE, ctx.level().getGameTime());
        beginCollect(ctx, killNote + " went down, gathering the drops");
        swordOut = true;
        settleFor = Math.max(DROP_SETTLE_TICKS, strokeLeft);
        return Status.RUNNING;
    }

    /**
     * The drops have had time to land (or the shift ended first): the animal that went down counts as
     * killed if it is still dead or gone. One that is alive again was brought back by another mod: a
     * give-up, and no kill. False then.
     */
    private boolean confirmKill(Context ctx) {
        Animal animal = downed;
        downed = null;
        if (animal.isAlive()) {
            gathered(ctx);
            target = animal;
            abandonLead(ctx, Kind.WOULD_NOT_GO_DOWN, name(animal) + " went down and got up again");
            return false;
        }
        workedThisSession = true;
        culledThisSession++;
        ctx.brain().onButcherKill(ctx);
        if (ctx.level() instanceof ServerLevel level) RanchButcherKills.note(level, ctx.npc(), animal);
        diary(ctx, "BUTCHER killed " + killNote);
        return true;
    }

    private void beginCollect(Context ctx, String why) {
        collectTicks = 0;
        settleFor = DROP_SETTLE_TICKS;
        scoop = -1;
        scoopFromHere = false;
        // A new gathering tries every drop again, leftovers from before included.
        skippedDrops.clear();
        walkingTo = null;
        if (move != null) { move.stop(ctx); move = null; }
        transition(ctx, State.COLLECT, why);
    }

    /**
     * Picks up what the kill dropped (only drops marked for this butcher,
     * {@link ButcherDrops}): bends down once for all in reach. A full pack
     * banks first and comes back for the rest. A drop it walks to and cannot
     * reach is skipped and the others are still gathered; the whole gathering
     * ends after {@link #COLLECT_LIMIT}, the bending down and the way back from
     * the storage not counted.
     */
    private Status tickCollect(Context ctx) {
        if (dropsAt == null) return afterKill(ctx);
        if (scoop >= 0) return tickScoop(ctx);
        // Still on its way back to them (it banked first), the time does not run yet.
        if (collectTicks < settleFor || ctx.npc().blockPosition().closerThan(dropsAt, COLLECT_RADIUS + 3.0)) collectTicks++;
        if (collectTicks < settleFor) {
            ctx.model().holdStillForCare();
            return Status.RUNNING;
        }
        if (downed != null && !confirmKill(ctx)) return Status.RUNNING;
        if (swordOut) {
            endMoves(ctx);
            showNothing(ctx);
        }
        ItemEntity next = nearestDrop(ctx);
        if (next != null && collectTicks > COLLECT_LIMIT) {
            // Out of time: what lies in reach is still picked up, no more walking after the rest.
            if (ctx.npc().distanceToSqr(next) <= REACH_SQ) scoopFromHere = true;
            else next = null;
        }
        if (next == null) {
            if (move != null) { move.stop(ctx); move = null; }
            boolean leftSome = collectTicks > COLLECT_LIMIT || !skippedDrops.isEmpty();
            logHaul(ctx, leftSome ? " (left some, out of reach)" : "");
            gathered(ctx);
            return afterKill(ctx);
        }
        double away = ctx.npc().distanceToSqr(next);
        if (away <= SCOOP_SQ || away <= REACH_SQ && scoopFromHere) {
            if (move != null) { move.stop(ctx); move = null; }
            walkingTo = null;
            List<ItemEntity> inReach = dropsInReach(ctx);
            if (inReach.stream().noneMatch(drop -> fitting(ctx, drop.getItem()).getCount() > 0)) return packFull(ctx);
            ctx.model().holdStillForCare();
            if (!ButcherMoves.face(ctx.npc(), next.getX(), next.getZ())) return Status.RUNNING;
            // In its arms: the meat, or whatever there is (feathers, wool, a hide).
            ItemStack shown = next.getItem();
            for (ItemEntity drop : inReach) if (ButcherMoves.cut(drop.getItem()) != null) shown = drop.getItem();
            ctx.npc().setCookProp(shown);
            ctx.npc().startWorkAnimation(VillagerAnimationState.BUTCHER_GATHER, 1f);
            scoop = 0;
            return Status.RUNNING;
        }
        if (move == null) {
            // To its very tile, or as near as the way goes: that ends the walk too, and it reaches out from there.
            move = new MoveActivity(next.blockPosition(), CHASE_SPEED, true, true);
            walkingTo = next;
        }
        Status status = move.tickOuter(ctx);
        if (status != Status.RUNNING) {
            move.stop(ctx);
            move = null;
            // The walk is over (arrived or no way): a drop still out of reach is left, the others are still gathered.
            ItemEntity tried = walkingTo;
            walkingTo = null;
            if (tried != null && tried.isAlive()) {
                if (ctx.npc().distanceToSqr(tried) > REACH_SQ) skippedDrops.add(tried.getUUID());
                else scoopFromHere = true;
            }
        }
        return Status.RUNNING;
    }

    /** Bent over the drops: all in reach go up with its arms, at {@link VillagerAnimationState#BUTCHER_GATHER_TAKE}. */
    private Status tickScoop(Context ctx) {
        ctx.model().holdStillForCare();
        // Stood still for a player meanwhile (VillagerBrain put the clip away): taken without it.
        boolean cutShort = ctx.npc().getAnimation() != VillagerAnimationState.BUTCHER_GATHER;
        boolean before = scoop < VillagerAnimationState.BUTCHER_GATHER_TAKE;
        scoop++;
        if (before && (cutShort || scoop >= VillagerAnimationState.BUTCHER_GATHER_TAKE)) {
            leftForRoom = false;
            for (ItemEntity drop : dropsInReach(ctx)) leftForRoom |= !take(ctx, drop);
        }
        if (!cutShort && scoop < VillagerAnimationState.BUTCHER_GATHER_TICKS) return Status.RUNNING;
        endMoves(ctx);
        return leftForRoom ? packFull(ctx) : Status.RUNNING;
    }

    /** Drops on the floor and no room for them: bank first and come back, once. */
    private Status packFull(Context ctx) {
        if (bankedForDrops) {
            // Banked and still no room (storage full): leave the rest.
            logHaul(ctx, " (pack still full, left the rest)");
            gathered(ctx);
            return afterKill(ctx);
        }
        bankedForDrops = true;
        logHaul(ctx, " (pack full, banking first)");
        return goDeposit(ctx);
    }

    /** Done with the last kill's drops. */
    private void gathered(Context ctx) {
        dropsAt = null;
        ctx.npc().getBrainData().remove(TAG_DROPS_AT);
        ctx.npc().getBrainData().remove(TAG_DROPS_SINCE);
    }

    /** Where drops of its last kill still lie: it was called away from them, or the world was closed. Null when none do. */
    @Nullable
    private BlockPos leftBehind(Context ctx) {
        var data = ctx.npc().getBrainData();
        if (!data.contains(TAG_DROPS_AT)) return null;
        BlockPos at = BlockPos.of(data.getLong(TAG_DROPS_AT));
        long lain = ctx.level().getGameTime() - data.getLong(TAG_DROPS_SINCE);
        UUID me = ctx.npc().getUUID();
        if (lain >= 0 && lain <= DROPS_LAST_TICKS && at.closerThan(ctx.npc().blockPosition(), DROPS_BACK_RANGE) && ctx.level().isLoaded(at)
                && !ctx.level().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(COLLECT_RADIUS),
                        e -> e.isAlive() && ButcherDrops.isFor(e, me)).isEmpty()) return at;
        gathered(ctx);
        return null;
    }

    private List<ItemEntity> dropsInReach(Context ctx) {
        UUID me = ctx.npc().getUUID();
        return ctx.level().getEntitiesOfClass(ItemEntity.class, new AABB(dropsAt).inflate(COLLECT_RADIUS),
                e -> e.isAlive() && ButcherDrops.isFor(e, me) && ctx.npc().distanceToSqr(e) <= REACH_SQ);
    }

    @Nullable
    private ItemEntity nearestDrop(Context ctx) {
        UUID me = ctx.npc().getUUID();
        AABB box = new AABB(dropsAt).inflate(COLLECT_RADIUS);
        ItemEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (ItemEntity item : ctx.level().getEntitiesOfClass(ItemEntity.class, box,
                e -> e.isAlive() && ButcherDrops.isFor(e, me) && !skippedDrops.contains(e.getUUID()))) {
            double sq = ctx.npc().distanceToSqr(item);
            if (sq < bestSq) {
                bestSq = sq;
                best = item;
            }
        }
        return best;
    }

    /** As much of {@code stack} as fits the pack, as the village's; empty when none does. */
    private static ItemStack fitting(Context ctx, ItemStack stack) {
        ItemStack owned = stack.copy();
        // Not mayUse: raw meat is also "a player's food", which villagers may use unbound, so the
        // meat of a kill stayed plain (the Cook would not touch it, the Merchant would not buy it).
        if (!com.alex.test.village.tokens.VillageTokenBinding.isBound(owned)) {
            owned = com.alex.test.village.tokens.VillageItemOwnership.produce(owned, ctx.mgr());
        }
        int fit = owned.isEmpty() ? 0 : Math.min(owned.getCount(), ctx.npc().getInventory().capacityFor(owned));
        return fit <= 0 ? ItemStack.EMPTY : owned.copyWithCount(fit);
    }

    /** As much of {@code item} as fits, into the pack as the village's. False when some of it stays on the floor. */
    private boolean take(Context ctx, ItemEntity item) {
        ItemStack stack = item.getItem();
        ItemStack owned = fitting(ctx, stack);
        if (owned.isEmpty()) return false;
        int fit = owned.getCount();
        ctx.npc().getInventory().addItem(owned);
        haul.merge(stack.getItem(), fit, Integer::sum);
        if (ButcherMoves.cut(stack) != null) cutNext = stack.copyWithCount(1);
        ctx.npc().take(item, fit);   // it flies to its arms, with the sound, on every player's screen
        boolean all = fit >= stack.getCount();
        if (fit >= stack.getCount()) {
            item.discard();
        } else {
            ItemStack rest = stack.copy();
            rest.shrink(fit);
            item.setItem(rest);
        }
        return all;
    }

    private void logHaul(Context ctx, String suffix) {
        StringBuilder line = new StringBuilder("BUTCHER culled ")
                .append(killNote == null ? "an animal" : killNote).append(" ->");
        if (haul.isEmpty()) line.append(" nothing");
        boolean first = true;
        for (Map.Entry<Item, Integer> entry : haul.entrySet()) {
            line.append(first ? " " : ", ").append(entry.getValue()).append("x ")
                    .append(new ItemStack(entry.getKey()).getHoverName().getString());
            first = false;
        }
        diary(ctx, line.append(suffix).toString());
        haul.clear();
    }

    /** After a kill's drops are in: the meat cut up on the block, the grindstone once a day if the sword is worn, else the next animal. */
    private Status afterKill(Context ctx) {
        VillagerAnimationState cut = ButcherMoves.cut(cutNext);
        ItemStack meat = cutNext;
        cutNext = ItemStack.EMPTY;
        // The first animal of a shift: the cleaver along the steel first. On a day of many animals it hurries on after the
        // first ones instead, so the show does not cost a big farm its meat.
        if (cut != null && ctx.brain().butcherKillsToday() <= CUT_UP_A_DAY
                && settings(ctx).getBool(ButcherSettingsSchema.WORK_ENABLED) && beginBlock(ctx, meat, "cutting the "
                + meat.getHoverName().getString() + " up", steeled ? List.of(cut) : List.of(VillagerAnimationState.BUTCHER_STEEL, cut))) {
            return Status.RUNNING;
        }
        // Working off: the shift ends at the next tick, and today's grindstone visit is kept for later.
        if (settings(ctx).getBool(ButcherSettingsSchema.WORK_ENABLED)
                && !sharpenedToday(ctx) && wantsSharpening(ctx) && butchery != null && butchery.getGrindstone() != null) {
            ctx.npc().getBrainData().putLong(TAG_SHARPEN_DAY, today(ctx));
            actTimer = 0;
            move = null;
            transition(ctx, State.SHARPEN, "sword is dull, to the grindstone");
            return Status.RUNNING;
        }
        transition(ctx, State.PICK, culledThisSession >= cullsPerShift(ctx) ? "shift's culls done" : "next animal");
        return Status.RUNNING;
    }

    // -------------------------------------------------------------------------
    // At the chopping block: only shown, the meat is in the pack already
    // -------------------------------------------------------------------------

    /**
     * Off to the block for {@code moves}, one after the other, {@code shown} being what lies on it. False when there is no
     * block it can work on: nothing is shown then, and nothing is lost.
     */
    private boolean beginBlock(Context ctx, ItemStack shown, String why, List<VillagerAnimationState> moves) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || butchery == null || !butchery.canButcher()) return false;
        ButcheryBuilding.WorkSpots at = null;
        List<ButcheryBuilding.WorkSpots> pairs = new ArrayList<>(butchery.getWorkSpots());
        if (spots != null && pairs.remove(spots)) pairs.add(0, spots);   // the one it just used first
        for (ButcheryBuilding.WorkSpots pair : pairs) {
            // Never where another butcher (or an animal) stands: villagers do not push each other, two would stand in one spot.
            if (occupied(ctx, pair.killSpot()) || !ButcherMoves.isClear(ctx.level(), pair.chop())
                    || !ctx.model().canReach(graph, pair.killSpot())) continue;
            at = pair;
            break;
        }
        if (at == null) return false;
        endMoves(ctx);
        if (move != null) { move.stop(ctx); move = null; }
        blockAt = at;
        blockMoves.addAll(moves);
        ctx.npc().setCookProp(shown);
        transition(ctx, State.BLOCK, why);
        return true;
    }

    /** The end of a shift with meat cut: the cleaver put down in the block, hands wiped. Once, and only if it is still about there. */
    private boolean beginFinish(Context ctx) {
        if (finished || !cutThisSession || butchery == null || butchery.killSpot() == null
                || ctx.npc().distanceToSqr(Vec3.atBottomCenterOf(butchery.killSpot())) > FINISH_RANGE_SQ) return false;
        finished = true;
        return beginBlock(ctx, ItemStack.EMPTY, "done at the block for this shift", List.of(VillagerAnimationState.BUTCHER_FINISH));
    }

    private Status tickBlock(Context ctx) {
        VillagerAnimationState clip = blockMoves.peek();
        if (clip == null || blockAt == null) return endBlock(ctx);
        BlockPos chop = blockAt.chop();
        if (blockTicks < 0) {
            if (footing == null) {
                if (move == null) move = new MoveActivity(blockAt.killSpot(), CHASE_SPEED, true, true);
                Status status = move.tickOuter(ctx);
                if (status == Status.RUNNING) return Status.RUNNING;
                move.stop(ctx);
                move = null;
                if (status == Status.FAILED) return endBlock(ctx);
                footing = new com.alex.test.village.brain.CraftingStation(chop);
            }
            if (occupied(ctx, blockAt.killSpot())) return endBlock(ctx);   // someone was there first
            if (!footing.settle(ctx, blockAt.killSpot())) return Status.RUNNING;
            if (!ButcherMoves.canWorkOn(ctx.level(), ctx.npc(), chop)) return endBlock(ctx);
            startBlockMove(ctx, clip);
            return Status.RUNNING;
        }
        ctx.model().holdStillForCare();
        // Stood still for a player meanwhile (VillagerBrain put the clip away): only a show, so no more of it.
        if (ctx.npc().getAnimation() != clip) return endBlock(ctx);
        ButcherMoves.face(ctx.npc(), chop.getX() + 0.5, chop.getZ() + 0.5);
        blockTicks++;
        if (ctx.level() instanceof ServerLevel server) ButcherMoves.effects(server, chop, ctx.npc(), clip, blockTicks);
        if (blockTicks < VillagerAnimationState.cycleTicks(clip)) return Status.RUNNING;
        blockMoves.poll();
        if (blockMoves.isEmpty()) return endBlock(ctx);
        startBlockMove(ctx, blockMoves.peek());
        return Status.RUNNING;
    }

    private void startBlockMove(Context ctx, VillagerAnimationState clip) {
        ctx.npc().startWorkAnimation(clip, 1f);
        blockTicks = 0;
        if (clip == VillagerAnimationState.BUTCHER_STEEL) steeled = true;
        else if (clip != VillagerAnimationState.BUTCHER_FINISH) cutThisSession = true;
    }

    private Status endBlock(Context ctx) {
        endMoves(ctx);
        return afterKill(ctx);
    }

    private Status tickSharpen(Context ctx) {
        BlockPos grindstone = butchery == null ? null : butchery.getGrindstone();
        NavGraph graph = ctx.mgr().getGraph();
        if (grindstone == null || graph == null) {
            if (actTimer > 0) endSharpen(ctx);   // taken away under its hands
            if (move != null) { move.stop(ctx); move = null; }
            endMoves(ctx);
            transition(ctx, State.PICK, "no grindstone after all");
            return Status.RUNNING;
        }
        if (actTimer == 0) {
            if (footing == null) {
                if (move == null) {
                    sharpenAt = ButcherMoves.standAt(ctx, butchery, graph, grindstone);
                    if (sharpenAt == null) {
                        transition(ctx, State.PICK, "cannot stand at the grindstone");
                        return Status.RUNNING;
                    }
                    move = new MoveActivity(sharpenAt, CHASE_SPEED, true, true);
                }
                Status status = move.tickOuter(ctx);
                if (status == Status.RUNNING) return Status.RUNNING;
                move.stop(ctx);
                move = null;
                if (status == Status.FAILED) {
                    transition(ctx, State.PICK, "could not reach the grindstone");
                    return Status.RUNNING;
                }
                footing = new com.alex.test.village.brain.CraftingStation(grindstone);
            }
            if (!footing.settle(ctx, sharpenAt)) return Status.RUNNING;
            equipSword(ctx);
            ctx.npc().startWorkAnimation(VillagerAnimationState.BUTCHER_GRIND, 1f);
            actTimer = SHARPEN_TICKS;
        }
        ctx.model().holdStillForCare();
        ButcherMoves.face(ctx.npc(), grindstone.getX() + 0.5, grindstone.getZ() + 0.5);
        int into = SHARPEN_TICKS - actTimer;
        if (into == VillagerAnimationState.BUTCHER_GRIND_TICKS) {
            ctx.npc().startWorkAnimation(VillagerAnimationState.BUTCHER_CHECK_EDGE, 1f);
        } else if (ctx.npc().getAnimation() != (into < VillagerAnimationState.BUTCHER_GRIND_TICKS
                ? VillagerAnimationState.BUTCHER_GRIND : VillagerAnimationState.BUTCHER_CHECK_EDGE)) {
            actTimer = 1;   // stood still for a player meanwhile (VillagerBrain put the clip away): sharp enough
        } else if (ctx.level() instanceof ServerLevel server) {
            boolean grinding = into < VillagerAnimationState.BUTCHER_GRIND_TICKS;
            ButcherMoves.effects(server, grindstone, ctx.npc(),
                    grinding ? VillagerAnimationState.BUTCHER_GRIND : VillagerAnimationState.BUTCHER_CHECK_EDGE,
                    grinding ? into : into - VillagerAnimationState.BUTCHER_GRIND_TICKS);
        }
        if (--actTimer > 0) return Status.RUNNING;
        sharpen(ctx);
        endSharpen(ctx);
        transition(ctx, State.PICK, "sword sharpened");
        return Status.RUNNING;
    }

    private void endSharpen(Context ctx) {
        actTimer = 0;
        endMoves(ctx);
        showNothing(ctx);
    }

    private Status tickStray(Context ctx) {
        if (strayJob == null) {
            transition(ctx, State.PICK, "stray job gone");
            return Status.RUNNING;
        }
        Status status = strayJob.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        strayJob.stop(ctx);
        strayJob = null;
        if (status == Status.DONE) {
            workedThisSession = true;
            ctx.brain().onButcherStray(ctx);
        }
        transition(ctx, State.PICK, status == Status.DONE ? "stray home" : "stray not brought back");
        return Status.RUNNING;
    }

    private Status goDeposit(Context ctx) {
        if (DepositActivity.countDepositable(ctx) <= 0) return finishSession(ctx);
        sub = new DepositActivity();
        transition(ctx, State.DEPOSIT, "banking the pack");
        return Status.RUNNING;
    }

    private Status tickDeposit(Context ctx) {
        if (sub == null) return finishSession(ctx);
        Status status = sub.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        sub.stop(ctx);
        sub = null;
        // Banked with drops still on the floor: go back for them.
        if (dropsAt != null) {
            transition(ctx, State.PICK, "back for the drops on the floor");
            return Status.RUNNING;
        }
        // Banked with an animal still waiting in the Butchery: go back for it.
        Animal stranded = strandedAnimal(ctx);
        if (stranded != null && roomFor(ctx, RanchAnimals.meatFor(stranded.getType())) >= MIN_MEAT_ROOM) {
            transition(ctx, State.PICK, "back for the animal in the Butchery");
            return Status.RUNNING;
        }
        return workedThisSession ? Status.DONE : Status.FAILED;
    }

    private Status finishSession(Context ctx) {
        if (DepositActivity.countDepositable(ctx) > 0 && state != State.DEPOSIT) return goDeposit(ctx);
        return workedThisSession ? Status.DONE : Status.FAILED;
    }

    // =========================================================================
    // Leading: the shared per-tick checks and the one way a lead is given up
    // =========================================================================

    /**
     * Steers the animal one tick, holds the doorways, and checks every reason
     * to stop. Null when the walk ended here (given up or lost), so the
     * caller must return. STUCK only when the stuck rules or the door clock
     * ran out with the animal in the room already ({@link #inRoomToKill}):
     * the caller kills it where it stands.
     */
    @Nullable
    private LeadWalk.Result tickLeadSafety(Context ctx) {
        if (target == null || !target.isAlive() || !LedAnimals.isLedBy(target, ctx.npc())) {
            Animal lost = target;
            leading = false;
            closeDoorways(ctx);
            showNothing(ctx);
            if (lost != null) letGoToPen(ctx, ranch, lost);
            dropTarget(ctx, "lost the lead on " + (lost == null ? "the animal" : name(lost)));
            return null;
        }
        // A player named or saddled it on the way: a pet or a ride, never culled.
        if (isPlayersAnimal(target)) {
            abandonLead(ctx, Kind.PLAYERS_ANIMAL, name(target) + whyPlayers(target));
            return null;
        }
        if (butchery == null || !butchery.canButcher()) {
            abandonLead(ctx, Kind.ROOM_BROKE, "the Butchery stopped working");
            return null;
        }
        LeadWalk.Result result = LedAnimals.tickWalk(ctx.npc(), target);
        if (result == LeadWalk.Result.LOST) {
            leading = false;
            closeDoorways(ctx);
            showNothing(ctx);
            letGoToPen(ctx, ranch, target); // the lead is off: its pen takes it back
            dropTarget(ctx, "lost " + name(target));
            return null;
        }
        // Stuck outside with the butcher already in: put in, not given up.
        if (result == LeadWalk.Result.STUCK) {
            if (putInside(ctx, "the stuck rules ran out")) return LeadWalk.Result.FOLLOWING;
            if (inRoomToKill(ctx)) return killWhereItStands(ctx, "the stuck rules ran out");
            abandonLead(ctx, Kind.STUCK, name(target) + " got stuck");
            return null;
        }
        if (tickDoorways(ctx)) {
            if (putInside(ctx, "the door was held too long")) return LeadWalk.Result.FOLLOWING;
            if (inRoomToKill(ctx)) return killWhereItStands(ctx, "the door was held too long");
            abandonLead(ctx, Kind.DOOR_HELD, "held a gate open for " + LeadDoorways.MAX_HOLD_TICKS / 20 + " s");
            return null;
        }
        LeadSupply.keepShown(ctx.npc());
        return result;
    }

    /**
     * The animal on a room tile within 3 blocks: at the block, as at the 10 s
     * limit, or (round 10 of the stairs plan) on the last steps there, walking
     * in or back for it, with the butcher inside too. Putting it in says no then
     * (it is in already), and a give-up handed it back to its pen from inside
     * the Butchery.
     */
    private boolean inRoomToKill(Context ctx) {
        if (target == null || butchery == null || target.distanceTo(ctx.npc()) > 3.0) return false;
        Set<BlockPos> room = butchery.getNavMeshBlocks();
        if (!onRoomTile(room, target)) return false;
        return state == State.ENTER
                || (state == State.LEAD_OUT || state == State.WALK_BACK) && onRoomTile(room, ctx.npc());
    }

    /**
     * Notes why the walk-in is over; tickEnter then kills the animal where it
     * stands. Its trail is emptied so it stands still for the blows, and the
     * stuck rules that ran out do not bring it up mid-kill.
     */
    private LeadWalk.Result killWhereItStands(Context ctx, String why) {
        if (state != State.ENTER) why += " before the butcher reached its tile";
        LeadWalk walk = LedAnimals.trailOf(target);
        if (walk != null) walk.restartFrom(ctx.npc().position());
        LeadWalk.log(target, why + " with it in the Butchery: killed where it stands, not given up");
        diary(ctx, "BUTCHER " + name(target) + " in the Butchery but " + why + "; killing it where it stands");
        return LeadWalk.Result.STUCK;
    }

    /** True when a doorway has been held too long. */
    private boolean tickDoorways(Context ctx) {
        if (doorways == null || !(ctx.level() instanceof ServerLevel level) || target == null) return false;
        LeadWalk walk = LedAnimals.trailOf(target);
        if (walk == null) return false;
        return doorways.tick(level, ctx.npc(), target, walk, ctx.clock());
    }

    private void closeDoorways(Context ctx) {
        if (doorways == null || !(ctx.level() instanceof ServerLevel level)) return;
        doorways.releaseAll(level, ctx.npc(), target != null && target.isAlive() ? target : null);
        doorways = null;
    }

    /**
     * Every give-up ends here: the lead comes off (no item), the doorways are
     * let go and shut once clear, the animal is set aside for a minute, and
     * one that ends up outside its pen is noted as a stray to bring home.
     * The Butchery keeps the give-up ({@code kind}, where the animal stood)
     * for its window; {@code reason} is for the diary and the log.
     */
    private void abandonLead(Context ctx, Kind kind, String reason) {
        Animal animal = target;
        if (animal != null && LedAnimals.isLedBy(animal, ctx.npc())) LedAnimals.release(animal, reason);
        leading = false;
        if (move != null) { move.stop(ctx); move = null; }
        closeDoorways(ctx);
        endMoves(ctx);
        showNothing(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        if (animal != null) {
            RanchClaims.markUnreachable(ctx.npc().getUUID(), animal.getUUID(), ctx.level().getGameTime());
            letGoToPen(ctx, ranch, animal);
            if (animal.getUUID().equals(strandedInside)) {
                strandedInside = null;
                strandedRanch = null;
            }
        }
        diary(ctx, "BUTCHER gave up leading " + (animal == null ? "an animal" : name(animal)) + ": " + reason);
        if (animal != null) {
            LeadWalk.log(animal, "butcher gave up: " + reason + "; " + cellsNote(ctx, animal)
                    + (putInNo != null ? "; not put in: " + putInNo : ""));
            if (butchery != null && butchery.noteTrouble(ButcheryTrouble.at(kind,
                    net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString(),
                    animal.blockPosition(), NavGraph.feetCell(animal), butchery.getNavMeshBlocks(),
                    butchery.getDoorPos(), ctx.level().getGameTime()), today(ctx))) {
                diary(ctx, "BUTCHER " + ButcheryBuilding.PAUSE_GIVE_UPS + " animals given up at "
                        + butchery.getDisplayName() + " within 10 minutes: no more culls there until tomorrow");
                LeadWalk.log(animal, "the Butchery at " + butchery.getDoorPos().toShortString()
                        + " is paused until tomorrow (" + ButcheryBuilding.PAUSE_GIVE_UPS + " give-ups in 10 minutes)");
            }
        }
        putInNo = null;
        target = null;
        waitTicks = 0;
        state = State.PICK;
    }

    /**
     * Both cells of the animal and of the butcher for the give-up's log line,
     * each marked in or out of the room: a body on a stair's lower step or a
     * bottom slab has its block position one under the tile, its feet cell on it.
     */
    private String cellsNote(Context ctx, Animal animal) {
        if (butchery == null) return "no Butchery; butcher at " + ctx.npc().blockPosition().toShortString();
        Set<BlockPos> room = butchery.getNavMeshBlocks();
        return "animal " + cells(room, animal) + ", butcher " + cells(room, ctx.npc());
    }

    private static String cells(Set<BlockPos> room, Entity body) {
        BlockPos raw = body.blockPosition(), feet = NavGraph.feetCell(body);
        String at = raw.toShortString() + (room.contains(raw) ? " in" : " out");
        if (feet.equals(raw)) return "at " + at;
        return "at " + at + ", feet " + feet.toShortString() + (room.contains(feet) ? " in" : " out");
    }

    /**
     * A live animal that is off this butcher's lead goes back to its pen as a
     * let-go stray, so a rancher (or the butcher, with nothing to cull) walks
     * it home, even from as far as the Butchery. With no pen on record, or one
     * that was removed or stopped working since (nobody serves it), any pen
     * that knows the animal takes it. Safe to call twice for one animal.
     */
    private static void letGoToPen(Context ctx, @Nullable RanchBuilding pen, Animal animal) {
        if (!animal.isAlive()) return;
        if (pen != null && pen.isValid() && ctx.mgr().getBuilding(pen.getItemFrameId()) == pen) {
            RanchStrays.letGo(pen, animal, ctx.level().getGameTime());
        } else {
            RanchStrays.onLetGo(ctx.mgr(), ctx.level(), animal);
        }
    }

    /** The wait for the animal left in the Butchery is over: it goes back to its own pen as a let-go stray. */
    private void endWait(Context ctx, Animal animal) {
        letGoToPen(ctx, strandedRanch != null ? strandedRanch : ranch, animal);
        strandedInside = null;
        strandedRanch = null;
    }

    /** {@link #endWait} for a shift that ends, or a second animal that takes the place, with one still waiting: it is not forgotten. */
    private void giveUpWaiting(Context ctx, Animal animal, String why) {
        endWait(ctx, animal);
        diary(ctx, "BUTCHER gave up the " + name(animal) + " waiting in the Butchery: " + why + ", its pen takes it back");
    }

    private void dropTarget(Context ctx, String why) {
        // Fetching the animal left in the Butchery failed: it is not fetched again and again, its pen takes it home.
        if (target != null && target.getUUID().equals(strandedInside)) {
            endWait(ctx, target);
            why += target.isAlive() ? "; given up waiting, its pen takes it back" : "; no longer waiting";
        }
        if (move != null) { move.stop(ctx); move = null; }
        endMoves(ctx);
        target = null;
        leading = false;
        waitTicks = 0;
        transition(ctx, State.PICK, why);
    }

    // =========================================================================
    // Choosing
    // =========================================================================

    private record Pick(Animal animal, RanchBuilding ranch, ButcheryBuilding butchery) {}

    /** Where a ranch's animals go: its Butchery, or why there is none. */
    private record Place(@Nullable ButcheryBuilding butchery, @Nullable String problem) {}

    /**
     * A surplus adult to cull now, or null when herds are at target or no pen
     * can be worked. A pen whose Butchery is missing or out of reach is
     * skipped for the next one; the first such reason is left in {@code problem[0]}.
     */
    @Nullable
    private static Pick findCull(Context ctx, @Nullable boolean[] noRoom, @Nullable String[] problem) {
        ProfessionSettings settings = settings(ctx);
        int keepAdults = keepAdults(settings);
        UUID me = ctx.npc().getUUID();
        long now = ctx.level().getGameTime();

        pens:
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof RanchBuilding ranch) || !ranch.isValid()) continue;
            Place place = null; // worked out once, for the first animal this pen offers
            for (List<Animal> herd : herds(ctx, ranch, settings).values()) {
                if (spare(herd, me, now) <= keepAdults) continue;
                // Bank first rather than walk an animal over to a full pack.
                if (roomFor(ctx, RanchAnimals.meatFor(herd.get(0).getType())) < MIN_MEAT_ROOM) {
                    if (noRoom != null) noRoom[0] = true;
                    continue;
                }
                for (Animal candidate : herd) {
                    // Spare in-love animals: they're mid-breeding for the rancher.
                    if (candidate.isInLove() || candidate.isLeashed() || LedAnimals.isLed(candidate)) continue;
                    // A rancher's claim covers the partner it is walking over to
                    // feed; culling that one wasted the food the first ate. Also
                    // skips animals this butcher gave up on lately.
                    if (!RanchClaims.isFree(candidate.getUUID(), me, now)) continue;
                    if (place == null) place = usablePlace(ctx, ranch);
                    if (place.problem() != null) {
                        // This pen cannot be worked: leave it for the next one.
                        if (problem != null && problem[0] == null) problem[0] = place.problem();
                        continue pens;
                    }
                    return new Pick(candidate, ranch, place.butchery());
                }
            }
        }
        return null;
    }

    /** Adults in the pen this butcher may cull, by species. */
    private static Map<EntityType<?>, List<Animal>> herds(Context ctx, RanchBuilding ranch,
                                                           ProfessionSettings settings) {
        Map<EntityType<?>, List<Animal>> adults = new HashMap<>();
        for (Animal animal : ranch.animalsInside(ctx.level())) {
            if (animal.isBaby()) continue;
            if (isPlayersAnimal(animal)) continue; // a player's pet or ride, not stock
            if (RanchAnimals.meatFor(animal.getType()) == null) continue;
            if (!isCullable(settings, animal.getType())) continue;
            adults.computeIfAbsent(animal.getType(), t -> new ArrayList<>()).add(animal);
        }
        return adults;
    }

    /** A player's animal, never culled: named (a pet) or saddled (a ride, its saddle the player's). */
    public static boolean isPlayersAnimal(Animal animal) {
        return animal.hasCustomName() || animal instanceof Saddleable ride && ride.isSaddled();
    }

    private static String whyPlayers(Animal animal) {
        return animal.hasCustomName() ? " was given a name" : " was saddled";
    }

    /** The cull rules again, at the moment the lead goes on: things change on the walk over. */
    private boolean stillCullable(Context ctx, Animal animal) {
        if (animal.isBaby() || isPlayersAnimal(animal) || animal.isInLove() || animal.isLeashed()) return false;
        if (ranch == null || !ranch.isValid()) return false;
        ProfessionSettings settings = settings(ctx);
        if (!isCullable(settings, animal.getType())) return false;
        List<Animal> herd = herds(ctx, ranch, settings).get(animal.getType());
        return herd != null && herd.contains(animal)
                && spare(herd, ctx.npc().getUUID(), ctx.level().getGameTime()) > keepAdults(settings);
    }

    /**
     * Adults in the herd once the animals another villager is already busy
     * with are left out: one on a lead (on its way out), or claimed by someone
     * else (another butcher's pick, a rancher's feed). Two butchers each saw
     * three cows over a floor of two and took one each, leaving one.
     */
    private static int spare(List<Animal> herd, UUID me, long now) {
        int spare = herd.size();
        for (Animal animal : herd) {
            if (LedAnimals.isLed(animal) || RanchClaims.isClaimedByOther(animal.getUUID(), me, now)) spare--;
        }
        return spare;
    }

    /**
     * The Butchery nearest {@code ranch}'s gate that can be used, or why none can. One paused
     * after too many give-ups is skipped for the next nearest; with none left, it says paused.
     */
    private static Place placeFor(Context ctx, RanchBuilding ranch) {
        ButcheryBuilding best = null;
        boolean anyButchery = false;
        boolean anyChop = false;
        boolean pausedNear = false;
        boolean roomPaused = false;
        double bestDist = Double.MAX_VALUE;
        BlockPos gate = ranch.getGatePos();
        long day = today(ctx);
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof ButcheryBuilding candidate) || !candidate.isValid()) continue;
            anyButchery = true;
            if (!candidate.canButcher()) continue;
            anyChop = true;
            double dist = Math.sqrt(candidate.killSpot().distSqr(gate));
            if (candidate.isPaused(day)) {
                pausedNear |= dist <= MAX_BUTCHERY_DIST;
                roomPaused |= dist <= MAX_BUTCHERY_DIST && !ButcheryBuilding.animalsSurvived(candidate.recentTroubles());
                continue;
            }
            if (dist < bestDist) {
                bestDist = dist;
                best = candidate;
            }
        }
        if (!anyButchery) return new Place(null, ButcherStatus.NEEDS_BUTCHERY);
        if (!anyChop) return new Place(null, ButcherStatus.NEEDS_CHOPPING_BLOCK);
        if (bestDist > MAX_BUTCHERY_DIST) return new Place(null, !pausedNear ? ButcherStatus.TOO_FAR
                : roomPaused ? ButcherStatus.PAUSED : ButcherStatus.PAUSED_SURVIVED);
        return new Place(best, null);
    }

    /**
     * The working Butchery whose kill spot is nearest {@code gate}, a paused one too: the one
     * {@link #placeFor} picks when nothing is paused. For the Butchery window's check list.
     */
    @Nullable
    public static ButcheryBuilding nearestWorkingButchery(com.alex.test.village.VillageManager mgr, BlockPos gate) {
        ButcheryBuilding best = null;
        double bestDist = Double.MAX_VALUE;
        for (Building building : mgr.getBuildings()) {
            if (!(building instanceof ButcheryBuilding candidate) || !candidate.isValid() || !candidate.canButcher()) continue;
            double dist = candidate.killSpot().distSqr(gate);
            if (dist < bestDist) {
                bestDist = dist;
                best = candidate;
            }
        }
        return best;
    }

    private static final String CANNOT_REACH = "Cannot reach the Ranch or the Butchery";

    /** {@link #placeFor}, and only when the butcher can walk to the pen's gate and the Butchery's kill spot. */
    private static Place usablePlace(Context ctx, RanchBuilding ranch) {
        Place place = placeFor(ctx, ranch);
        if (place.problem() != null) return place;
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || !ctx.model().canReach(graph, ranch.getGatePos())
                || !ctx.model().canReach(graph, place.butchery().killSpot())) {
            return new Place(null, CANNOT_REACH);
        }
        return place;
    }

    /** First work spot pair nobody stands on and nothing lies on; else the Butchery's first. */
    private static ButcheryBuilding.WorkSpots freeSpots(Context ctx, ButcheryBuilding place) {
        for (ButcheryBuilding.WorkSpots pair : place.getWorkSpots()) {
            if (blocked(ctx, pair.killSpot()) || blocked(ctx, pair.animalSpot())) continue;
            return pair;
        }
        return place.getWorkSpots().get(0);
    }

    private static boolean blocked(Context ctx, BlockPos tile) {
        return occupied(ctx, tile) || !ctx.level().getEntitiesOfClass(ItemEntity.class, new AABB(tile)).isEmpty();
    }

    private static boolean occupied(Context ctx, BlockPos tile) {
        return !ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(tile),
                e -> e != ctx.npc() && e.isAlive()).isEmpty();
    }

    @Nullable
    private Animal strandedAnimal(Context ctx) {
        if (strandedInside == null || !(ctx.level() instanceof ServerLevel level)) return null;
        if (!(level.getEntity(strandedInside) instanceof Animal animal) || !animal.isAlive() || animal.isLeashed()) {
            strandedInside = null; // gone, or someone else has it on a lead now
            strandedRanch = null;
            return null;
        }
        if (butchery == null || !butchery.isInRoom(animal.blockPosition())
                && !butchery.isInRoom(NavGraph.feetCell(animal))) {
            // It got out of the Butchery (a door was opened for it): free and alive, so its pen takes it back.
            giveUpWaiting(ctx, animal, "it is no longer inside");
            return null;
        }
        return animal;
    }

    /** How many of {@code item}, as the village-owned stack a cull makes, still fit in the pack. */
    private static int roomFor(Context ctx, Item item) {
        ItemStack owned = com.alex.test.village.tokens.VillageItemOwnership.produce(new ItemStack(item), ctx.mgr());
        return owned.isEmpty() ? 0 : ctx.npc().getInventory().capacityFor(owned);
    }

    /** Fewest adults a herd can be cut to and still breed: the rancher feeds a pair. */
    private static final int MIN_BREEDING_ADULTS = 2;

    /**
     * Adults to leave of each species. Never under a breeding pair: a setting
     * of 0 or 1 (allowed before, and still in older saves) culled a species
     * the rancher could then never breed back.
     */
    public static int keepAdults(ProfessionSettings settings) {
        return Math.max(MIN_BREEDING_ADULTS, settings.getInt(ButcherSettingsSchema.KEEP_ADULTS));
    }

    /** Whether {@link ButcherSettingsSchema#ALLOWED_LIVESTOCK} permits culling this species. */
    public static boolean isCullable(ProfessionSettings settings, EntityType<?> type) {
        return settings.isAllowed(ButcherSettingsSchema.ALLOWED_LIVESTOCK, EntityType.getKey(type).toString());
    }

    private static int skillLevel(Context ctx) {
        return ctx.brain().butcherSkillLevel();
    }

    private static int cullsPerShift(Context ctx) {
        return ButcherBalance.cullsPerShift(skillLevel(ctx));
    }

    private static ProfessionSettings settings(Context ctx) {
        return ProfessionSettings.of(ctx.npc(), ButcherSettingsSchema.SCHEMA);
    }

    // =========================================================================
    // The kill and the blade
    // =========================================================================

    /**
     * What one kill gives while nobody is near, rolled as a live kill drops
     * it: the animal's vanilla loot (cow and pig 1 to 3 meat, sheep 1 to 2,
     * chicken 1; a cow's 0 to 2 leather, a chicken's 0 to 2 feathers; a
     * woolly sheep's fleece unless salvage is off) plus what the butcher's
     * skill adds ({@link ButcherDrops}). No sword enchantments: nobody saw it.
     */
    public static Map<Item, Integer> killYield(Animal animal, boolean salvageWool, int level, RandomSource random) {
        Item wool = salvageWool && animal instanceof Sheep sheep && sheep.readyForShearing()
                ? RanchAnimals.woolFor(sheep) : null;
        return killYield(animal.getType(), wool, level, random);
    }

    /**
     * {@link #killYield(Animal, boolean, int, RandomSource)} for an animal of
     * {@code type} that may not be in the world (the away pens' records):
     * {@code wool} is the fleece it drops, null for none (shorn, or salvage off).
     */
    public static Map<Item, Integer> killYield(EntityType<?> type, @Nullable Item wool, int level, RandomSource random) {
        Map<Item, Integer> yield = new LinkedHashMap<>();
        Item meat = RanchAnimals.meatFor(type);
        if (meat == null) return yield;
        int meatCount = type == EntityType.CHICKEN ? 1
                : type == EntityType.SHEEP ? 1 + random.nextInt(2) : 1 + random.nextInt(3);
        yield.put(meat, meatCount + ButcherDrops.extraMeat(level, random));
        if (wool != null) yield.merge(wool, 1, Integer::sum);
        Item hide = ButcherDrops.hideFor(type);
        if (hide != null) {
            int dropped = random.nextInt(3);
            int count = dropped + ButcherDrops.extraHide(level, dropped, random);
            if (count > 0) yield.merge(hide, count, Integer::sum);
        }
        // The same level multiplier live kills get (ButcherDrops).
        yield.replaceAll((item, count) -> ButcherBalance.scaledYield(count, level, random.nextDouble()));
        return yield;
    }

    private void equipSword(Context ctx) {
        int slot = ButcherSword.slot(ctx.npc());
        ctx.npc().setItemSlot(EquipmentSlot.MAINHAND,
                slot >= 0 ? ctx.npc().getInventory().getSlot(slot).copy() : ItemStack.EMPTY);
    }

    /** One use of wear per blow, the vanilla way. */
    private void wearSword(Context ctx) {
        if (ctx.level() instanceof ServerLevel level) {
            ToolSelectionHelper.wearTool(level, ctx.npc().getInventory(), ButcherSword.slot(ctx.npc()));
        }
    }

    /** One beat of sharpening, every 10 ticks at the wheel: its sound and a few sparks where the blade meets it. */
    public static void grindstoneEffects(ServerLevel level, BlockPos grindstone) {
        level.playSound(null, grindstone, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.6f, 1.0f);
        // Off the top of the wheel, where the steel lies: any lower and they start inside it and drip out at its foot.
        level.sendParticles(ParticleTypes.CRIT, grindstone.getX() + 0.5, grindstone.getY() + 1.05,
                grindstone.getZ() + 0.5, 5, 0.12, 0.02, 0.12, 0.2);
    }

    /** Any wear at all is worth the daily visit. */
    private boolean wantsSharpening(Context ctx) {
        int slot = ButcherSword.slot(ctx.npc());
        if (slot < 0) return false;
        ItemStack sword = ctx.npc().getInventory().getSlot(slot);
        return sword.isDamageableItem() && sword.getDamageValue() > 0;
    }

    private static long today(Context ctx) {
        return VillageDays.dayIndex(ctx.level().getDayTime());
    }

    private static boolean sharpenedToday(Context ctx) {
        CompoundTag data = ctx.npc().getBrainData();
        return data.contains(TAG_SHARPEN_DAY) && data.getLong(TAG_SHARPEN_DAY) == today(ctx);
    }

    private void sharpen(Context ctx) {
        int repair = sharpenSword(ctx.npc(), ctx.level().random);
        if (repair >= 0) diary(ctx, "BUTCHER sharpened the sword (+" + repair + ")");
    }

    /**
     * One grindstone visit's worth back on the sword the butcher kills with.
     * Also the away butcher's once a day ({@code economy/away/jobs/ButcherAway}).
     *
     * @return the points given back, or -1 with no sword that wears
     */
    public static int sharpenSword(com.alex.test.entity.NpcEntity npc, RandomSource random) {
        int slot = ButcherSword.slot(npc);
        if (slot < 0) return -1;
        ItemStack sword = npc.getInventory().getSlot(slot);
        if (!sword.isDamageableItem()) return -1;
        int repair = SHARPEN_MIN + random.nextInt(SHARPEN_MAX - SHARPEN_MIN + 1);
        // A player's sword takes only its share of the whetstone (PlayerGear).
        repair = com.alex.test.village.tokens.PlayerGear.repair(sword, repair, random);
        sword.setDamageValue(Math.max(0, sword.getDamageValue() - repair));
        return repair;
    }

    /**
     * Blows a kill takes with {@code sword} at skill {@code level}, as
     * {@link #strike} lands them: the animal's health over one blow's damage,
     * at most {@link #MAX_BLOWS}. For the away catch-up, which wears the sword
     * a point a blow.
     */
    public static int blowsToKill(Animal animal, ItemStack sword, int level) {
        return blowsToKill(animal.getHealth(), sword, level);
    }

    /** {@link #blowsToKill(Animal, ItemStack, int)} for an animal with {@code health}. */
    public static int blowsToKill(float health, ItemStack sword, int level) {
        float damage = ButcherBalance.blowDamage(level, GuardSwordUtils.attackDamage(sword));
        if (damage <= 0f) return MAX_BLOWS;
        return Math.clamp((int) Math.ceil(health / damage), 1, MAX_BLOWS);
    }

    /** Whether the butcher with {@code data} went to the grindstone on village day {@code day} (the away catch-up). */
    public static boolean sharpenedOn(CompoundTag data, long day) {
        return data.contains(TAG_SHARPEN_DAY) && data.getLong(TAG_SHARPEN_DAY) == day;
    }

    /**
     * The village day of the butcher's last grindstone visit, or {@link Long#MIN_VALUE} for none yet
     * (the Butchery window). Set when it sets off, so an unreachable grindstone still counts.
     */
    public static long sharpenDay(CompoundTag data) {
        return data.contains(TAG_SHARPEN_DAY) ? data.getLong(TAG_SHARPEN_DAY) : Long.MIN_VALUE;
    }

    /** Marks village day {@code day}'s grindstone visit as done, as {@link #afterKill} does. */
    public static void markSharpened(CompoundTag data, long day) {
        data.putLong(TAG_SHARPEN_DAY, day);
    }

    // =========================================================================
    // Small helpers
    // =========================================================================

    /** The lead in hand while leading: a display-only prop, the real one never leaves the pack. */
    private static void showLead(Context ctx) {
        LeadSupply.showInHand(ctx.npc());
    }

    private static void showNothing(Context ctx) {
        LeadSupply.putAway(ctx.npc());
        ctx.npc().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    private void transition(Context ctx, State next, String why) {
        state = next;
        diary(ctx, "BUTCHER " + next.name().toLowerCase(Locale.ROOT) + ": " + why);
    }

    private static String name(Entity entity) {
        return entity.getType().getDescription().getString();
    }

    private static double horizontalDist(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }

    /**
     * Cheap pre-check for brain scoring: duty on, a lead, a sword, a Ranch with a spare
     * adult, a working Butchery within reach of it, and both on this
     * villager's part of the map.
     */
    public static boolean hasWork(Context ctx) {
        ProfessionSettings settings = settings(ctx);
        if (!settings.getBool(ButcherSettingsSchema.WORK_ENABLED)) {
            ButcherStatus.set(ctx, ButcherStatus.SWITCHED_OFF);
            return false;
        }
        LeadSupply.giveOnceToOldHire(ctx.npc());
        if (!LeadSupply.hasLead(ctx.npc()) && !GetToolActivity.canAcquire(ctx, LeadSupply.REQUIREMENT)) {
            ButcherStatus.set(ctx, ButcherStatus.NEEDS_LEAD);
            return false;
        }
        if (ButcherSword.slot(ctx.npc()) < 0 && !GetToolActivity.canAcquire(ctx, ButcherSword.REQUIREMENT)) {
            ButcherStatus.set(ctx, ButcherStatus.NEEDS_SWORD);
            return false;
        }
        boolean anyRanch = ctx.mgr().getBuildings().stream()
                .anyMatch(b -> b instanceof RanchBuilding r && r.isValid());
        if (!anyRanch) {
            ButcherStatus.set(ctx, ButcherStatus.NEEDS_RANCH);
            return false;
        }
        // Same pick as the work itself, so the brain never starts a shift
        // that finds nothing it may cull.
        boolean[] noRoom = new boolean[1];
        String[] problem = new String[1];
        Pick pick = findCull(ctx, noRoom, problem);
        if (pick == null) {
            // Surplus waiting only on a full pack: worth a shift that banks it.
            // Or a pen animal out that an idle butcher can bring home.
            boolean work = noRoom[0] && DepositActivity.countDepositable(ctx) > 0
                    || LeadSupply.hasLead(ctx.npc()) && RanchStrays.strayFor(ctx) != null;
            if (!work && noRoom[0]) ButcherStatus.set(ctx, fullPackStatus(ctx));
            else if (!work && problem[0] != null) ButcherStatus.set(ctx, problem[0]);
            else ButcherStatus.clear(ctx);
            return work;
        }
        ButcherStatus.clear(ctx);
        return true;
    }

    /**
     * Why a butcher with a full pack cannot bank it: storage will not take
     * what it could bank, or the pack holds only things it keeps.
     */
    private static String fullPackStatus(Context ctx) {
        return DepositActivity.countPotentiallyDepositable(ctx) > 0
                ? ButcherStatus.STORAGE_FULL : ButcherStatus.PACK_FULL;
    }
}
