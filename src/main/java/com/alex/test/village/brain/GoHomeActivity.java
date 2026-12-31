package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.VillageManager.SavedBedAssignment;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Night shelter. Villagers with an assigned bed go to it and sleep; homeless
 * villagers walk to a tile outside a building ({@link WallSleepSpots}), sit
 * down with their back to its wall, sleep, and get up when morning arrives,
 * rain or not; never on the Town Hall floor (10-23). Villagers with neither
 * wander the village, unrested, until a bed or wall spot frees up. The Mayor
 * sits in its own hall instead, and waits there when no spot is free.
 */
public final class GoHomeActivity extends Activity {

    /**
     * Ticks the legs-out sit-down and get-up (SITDOWN, SITUP) are waited for before the next step: the blend, then
     * the clip, by the numbers the client's sleep track plays them with ({@link BedMoves#floorSitdownTicks} 8 + 50,
     * {@link BedMoves#floorSitupTicks} 8 + 60; bed plan round 11, {@code bed_floor_sitdown} and
     * {@code bed_floor_situp}). Waited whichever clips the client has: the clips there were before ({@code sitdown}
     * 1 second, {@code situp} 2 seconds, each eased in over 12 ticks) are over well inside them and then hold their
     * last picture, sitting or standing. Until 12-24 these were 25 and 45, which cut both old clips short.
     */
    private static int sitdownTicks() {
        return BedMoves.floorSitdownTicks();
    }

    private static int situpTicks() {
        return BedMoves.floorSitupTicks();
    }

    /**
     * The same for the back-to-the-wall chain (tools/wallsleep): {@code wall_sitdown}
     * is 44 ticks and {@code wall_situp} 48, each after NpcEntity's 12-tick settle
     * blend, plus 2. Both clips hold their last frame, so waiting longer is harmless;
     * cut short, the eyes would still be closing, or he would stop half way up.
     */
    private static final int WALL_SITDOWN_TICKS = 58;
    private static final int WALL_SITUP_TICKS   = 62;
    /** How often a villager asleep outside checks that the wall it leans on is still there. */
    private static final int WALL_CHECK_TICKS   = 40;
    /** How often to re-send the looping sleep animation so GeckoLib keeps it running. */
    private static final int SLEEP_ANIM_REFRESH = 15;
    /** How often a villager in bed re-checks that the bed is still its own. */
    private static final int CLAIM_CHECK_TICKS  = 40;
    /** A start that takes this long (10 ms) gets a timing line in the log. */
    private static final long SLOW_START_LOG_NANOS = 10_000_000L;
    /**
     * Longest an early bedtime waits for night to begin before daylight counts
     * as morning again. Early bedtimes start well under this before nightfall;
     * the cap only matters if the clock is moved back to day (/time set day).
     */
    private static final long WAIT_FOR_NIGHT_MAX_TICKS = 2400;
    /** How long a villager knocked out of bed stands there before lying back down. */
    private static final int STARTLED_TICKS = 60;
    /** Knocked out more often than this in one night: sleep somewhere else instead. */
    private static final int MAX_BED_RETURNS = 3;
    /**
     * Other tiles beside the same bed tried after a failed walk to it. One
     * failed walk -- a villager in the doorway, a door mid-swing -- used to
     * write the bed off and send its owner to the Town Hall for the night.
     */
    private static final int BED_WALK_RETRIES = 2;
    /**
     * How often a villager bound for, or asleep in, the Town Hall asks for a
     * bed again. Whatever ruled the beds out at bedtime (a failed walk's
     * 30-second blacklist, a room mid-rescan) has usually passed by then.
     */
    private static final int BED_RECHECK_TICKS = 200;
    /**
     * Times a night a villager leaves the hall for a bed. A bed that reads as
     * reachable but whose walk keeps failing would otherwise have it shuttle
     * between the two all night instead of sleeping.
     */
    private static final int MAX_BEDS_FROM_HALL = 3;
    /**
     * Getting ready for bed is played only where the feet are at most this far above or below the bed's own block:
     * the floor the bed stands on, a carpet or a slab's half step included. From a step higher or lower the hop
     * into the bed would start in the wrong place, and it lies down the plain way.
     */
    private static final double GET_IN_MAX_STEP = 0.6;

    private static final Logger LOGGER = LogUtils.getLogger();

    private enum SleepPhase { SITTING_DOWN, SLEEPING, SITTING_UP }

    /**
     * Getting out of bed in the morning (bed plan round 4; lengths and the choice of move: {@link BedMoves}), for a
     * villager asleep in its own bed. WAKING: still lying in the bed, its wake move playing. UP: stood beside the
     * bed in one tick, held on its tile for the stretch. It is awake in both ({@link #isResting()} says no), so
     * whatever sends an awake villager running does so at once, and {@link #wakeUp} (every way this activity ends
     * or is cut short) leaves nothing of it behind.
     * DRESSING: a guard puts its armor on again, on the same spot, piece by piece ({@link ArmorDressing}).
     * TAKING_UP: last of all it takes its sword and shield ({@link BedsideGear}).
     */
    private enum GetUp { WAKING, UP, DRESSING, TAKING_UP }

    /**
     * Getting into bed (bed plan round 6; lengths and the choice of move: {@link BedMoves}), the mirror of
     * {@link GetUp}. READY: it has reached a tile right beside its bed, the bed is claimed, and it stands there
     * turned to the bed while its getting-ready move plays; over the last ticks it turns round to the way the bed's
     * foot end points. It is awake ({@link #isResting()} says no), so whatever sends an awake villager running does
     * so at once, and {@link #wakeUp} (every way this activity ends or is cut short) leaves nothing of it behind.
     * ON: since 12-24 the usual way in ({@link BedEdge}): after the yawn it turns its back to the bed, sits down on the
     * edge and swings its legs up; awake and on its tile like READY, and ended by the same things.
     * IN: laid in the bed in one tick, the move it lands with playing before tonight's way to lie. From that tick it
     * is asleep in its bed exactly as it always was the moment it lay down ({@link #sleeping}); only the pose refresh
     * and its morning wait until the move is over.
     * PUTTING_DOWN: first of all a guard leans its shield and sword against the wall ({@link BedsideGear}).
     * UNDRESSING: before READY, a guard takes its armor off piece by piece ({@link ArmorDressing}). Awake on its tile like READY, both.
     */
    private enum GetIn { PUTTING_DOWN, UNDRESSING, READY, ON, IN }

    private final boolean untilMorning;
    private final boolean untilNight;
    private final TownHallBuilding restrictedTownHall;

    // Shared
    private BlockPos bedPos;
    private SavedBedAssignment observedClaim;
    private BlockPos walkTarget;
    private boolean  nightRecorded = false;
    /**
     * Game time this bed-for-the-night started before nightfall (a tired
     * villager turning in early), or {@link Long#MIN_VALUE}. Until night has
     * begun, "not night" is the evening, not the morning.
     */
    private long     earlyBedtimeAt = Long.MIN_VALUE;
    /** The world's day time at that moment: a new day since then means the night was slept away, not that it is still evening. */
    private long     earlyBedtimeDayTime;

    // Bed path
    private boolean sleeping         = false;
    private int     bedAnimTimer     = 0;
    private int     bedAnimPhase     = 0; // per-villager offset so animations desync
    private int     claimCheckTimer  = 0;
    private int     startledTicks    = 0;
    private int     knockedOutCount  = 0;
    /**
     * How it felt when it first lay down in its bed (hunger and wellbeing, read once): decides how often it turns
     * over ({@link SleepStyle}). Kept for the whole sleep, through a scare and the walk back to bed.
     */
    private SleepStyle.Mood  sleepMood    = null;
    /** The ways it lies tonight and when it turns over; worked out again only when the night it is for changes. */
    private SleepStyle.Night sleepNight   = null;
    private long             sleepNightOf = Long.MIN_VALUE;
    /** What it shows lying in its bed; cleared by every way out of the bed and as it lies down. */
    private final SleepStyle.Lying lying = new SleepStyle.Lying();
    /**
     * A block right above the bed it lies in, where only the flat ways to lie fit ({@link BedRoom}): looked up when
     * it lies down and kept for that sleep, not asked at every refresh. Null: not looked up yet.
     */
    private Boolean lowBed = null;
    /** Where it is in getting out of bed; null at every other time, asleep included. */
    private GetUp getUp      = null;
    /** Ticks left of that step. */
    private int   getUpTicks = 0;
    /** The way it faces for the stretch, the way the bed's foot end points; NaN: the way Minecraft stood it up. */
    private float getUpYaw   = Float.NaN;
    /** The way it wakes this morning: it says which stretch follows, and for how long. */
    private BedMoves.Wake getUpWake = null;
    /** Where it is in getting into bed; null at every other time, on the way to the bed and asleep included. */
    private GetIn getIn      = null;
    /** Ticks left of that step. */
    private int   getInTicks = 0;
    /** The way it gets ready for bed tonight (while {@link GetIn#READY}): its state is asked for from this. */
    private BedMoves.Ready getInReady = null;
    /** Getting ready: the way it faces looking at the bed, and the way the bed's foot end points, which the hop faces. */
    private float getInToBed = Float.NaN, getInToFoot = Float.NaN;
    /** Getting ready: the edge of the bed it gets in over; null: with a hop (from past the pillow). */
    private BedEdge getInEdge = null;
    /** Getting ready: there is a block right above the bed, it slides in flat. */
    private boolean getInLow = false;
    /** A child in its bed bouncing on it first ({@link GetIn#IN}, BED_BOUNCE); it lies back after that. */
    private boolean bouncing = false;
    /** The piece of armor it takes off or puts on now ({@link GetIn#UNDRESSING}, {@link GetUp#DRESSING}), and the ticks into that move. */
    private ArmorDressing.Piece armorPiece = null;
    private int armorTicks = 0;
    /** Ticks into putting shield and sword down or taking them up ({@link GetIn#PUTTING_DOWN}, {@link GetUp#TAKING_UP}). */
    private int gearTicks = 0;
    /** The edge it got in over last: there it gets out again, if that tile is free. Null: with a hop, or not since the world loaded. */
    private BedEdge cameOver = null;

    // The yawn on the walk to its bed (bed plan round 7; when and how: YawnWalk)
    /** Today's plan for its yawns; null until it first walks towards its bed for its night or its day rest. */
    private YawnWalk.Plan yawnPlan = null;
    /** Ticks walked plainly towards its bed so far, the yawns begun on the way, and the count at which the first began. */
    private int yawnWalked = 0, yawnsBegun = 0, yawnFirstAt = 0;
    /** Game time until which a yawn may still show on the clients; 0: none under way. */
    private long yawnUntil = 0L;

    /**
     * Startled in its bed without leaving it (bed plan round 10; who and when: {@link NightScare}). WAITING: its few
     * ticks of its own before it starts, still in its sleeping loop. UPRIGHT: bolt upright, looking around (BED_JOLT).
     * LYING_BACK: lying back down (BED_LIE_BACK). It is asleep in its bed through all three ({@link #sleeping} stays
     * true: its rest goes on, nothing reads it as awake); every way out of the bed clears it ({@link #clearScare}).
     */
    private enum Scare { WAITING, UPRIGHT, LYING_BACK, DREAM }
    /** Where it is in that; null at every other time. */
    private Scare scare = null;
    /** Ticks left of that step, and (upright) the ticks it has sat up for. */
    private int scareTicks = 0, scareSince = 0;
    /** Game time lightning last struck near it, and a shout was last heard, while it lay asleep; 0: none. */
    private long thunderAt = 0L, shoutAt = 0L;
    /** Whether the village's alarm was on when it last listened: the bell startles it the tick the alarm comes on. Null: not asked yet. */
    private Boolean alarmWasOn = null;

    /**
     * Up in the middle of the night ({@link NightOutings}): what for; null on nearly every night of nearly everybody, and
     * then nothing here differs from a night without it. From the tick it wakes until it lies in its bed again it still
     * counts as resting ({@link #isResting}), and a morning that comes meanwhile pays its night's rest as ever.
     */
    private NightOutings.Kind outing = null;
    /** WAKING: in the hands of {@link #getUp}. BACK: in the hands of the plain walk to bed. */
    private enum OutStep { WAKING, GO, ONTO, SIT, DO, BACK }
    private OutStep outStep = null;
    private int outTicks = 0;
    private VillageChairs.Chair outChair = null;
    /** Standing: its tile, and what it turns to there. */
    private BlockPos outTile = null, outThing = null;
    /** The child it goes to. */
    private NpcEntity outChild = null;
    private static final int OUT_WALK_MAX = 240, OUT_ONTO_MAX = 20, OUT_SIT_TICKS = 320;

    // Homeless path
    private SleepPhase sleepPhase      = null; // null while still walking to spot
    private int        phaseTimer      = 0;
    private int        sleepAnimTimer  = 0;
    private float      sleepYaw        = 0f;   // direction villager faces while sleeping
    private Direction  wallSleepDir    = null;  // solid wall direction at chosen spot
    /**
     * Where a villager sitting with its back to a full block sits (its tile's
     * middle), or null for the legs-out chain. The wall clips slide the body back
     * to the wall from the tile middle, so he is held there.
     */
    private Vec3       wallSeat        = null;
    /** The side the wall is on at the outdoor spot picked tonight; null for a hall spot (the Mayor). */
    private Direction  outdoorBack     = null;
    private int        wallCheckTimer  = 0;
    /** The wall behind this outdoor sleeper went: look for another spot once the sit-up finishes. */
    private boolean    wallGone        = false;
    private int        noSpotRetryTicks = 0;
    private int        bedRecheckTimer  = 0;
    private int        bedWalkRetries   = 0;
    private int        bedsFromHall     = 0;
    /** A bed found while asleep in the hall: walked to once the sit-up finishes. */
    private BlockPos   leaveForBed, leaveForBedTarget;
    /** The hall this villager sits in was removed: look elsewhere once the sit-up finishes. */
    private boolean    hallRemoved = false;
    private boolean    hallFallbackLogged = false;

    // Nowhere-to-sleep path
    private static final int NO_SPOT_RETRY_TICKS   = 100;
    private static final int ROAM_FAIL_PAUSE_TICKS = 40;
    private WanderActivity roam           = null;
    private int            roamPauseTicks = 0;
    /** The Mayor, waiting outside its hall, has walked in once since the last retry. */
    private boolean        hallWalkTried  = false;
    /** Set once {@link #start} has looked for a bed, so the empty fields mean something. */
    private boolean        searched       = false;

    public GoHomeActivity(boolean untilMorning) {
        this(untilMorning, null, false);
    }

    public GoHomeActivity(boolean untilMorning, TownHallBuilding restrictedTownHall) {
        this(untilMorning, restrictedTownHall, false);
    }

    private GoHomeActivity(boolean untilMorning, TownHallBuilding restrictedTownHall, boolean untilNight) {
        this.untilMorning = untilMorning;
        this.untilNight = untilNight;
        this.restrictedTownHall = restrictedTownHall;
    }

    /** Daytime rest variant used by Guards: sleep/rest until night begins. */
    public static GoHomeActivity untilNight() {
        return new GoHomeActivity(false, null, true);
    }

    @Override
    protected void start(Context ctx) {
        searched = true;
        ctx.model().setReservedSleepSpot(null);
        if (untilMorning && !VillagerBrain.isNight(ctx)) {
            earlyBedtimeAt = ctx.level().getGameTime();
            earlyBedtimeDayTime = ctx.level().getDayTime();
        }

        // Already lying in a bed (a reload mid-night, before the saved claims
        // are back): keep that bed if it is still free to claim, rather than
        // being handed a different one and leaving this one looking empty.
        BlockPos lyingIn = ctx.npc().isSleeping() ? ctx.npc().getSleepingPos().orElse(null) : null;
        if (restrictedTownHall == null && lyingIn != null && isBedHead(ctx, lyingIn)
                && ctx.mgr().claimBedForSleep(ctx.model(), lyingIn, true)) {
            bedPos = lyingIn;
            resumeBedSleep(ctx);
            observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
            return;
        }

        // Laps for the slow-start line at the end: a start of 36 ms was seen
        // at a guard's daytime rest, and the brain's timing line cannot say
        // whether the bed request or the hall spot took it.
        long startNanos = System.nanoTime();
        long bedNs = 0, walkNs = 0, spotNs = 0, noteNs = 0;
        long lap = startNanos;
        if (restrictedTownHall != null) {
            bedPos = ctx.mgr().requestBedInTownHall(ctx.model(), restrictedTownHall);
        } else {
            bedPos = ctx.mgr().requestBedFor(ctx.model());
        }
        bedNs = System.nanoTime() - lap;

        if (bedPos != null && bedPos.equals(lyingIn)
                && ctx.mgr().claimBedForSleep(ctx.model(), bedPos, true)) {
            resumeBedSleep(ctx);
            observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
            return;
        }
        // Any sleep pose left now is for a bed this villager is not going to
        // use tonight. Walking off in it slides the villager along lying flat.
        getOutOfBed(ctx);

        if (bedPos != null) {
            lap = System.nanoTime();
            walkTarget = ctx.mgr().reachableBedWalkTarget(ctx.model(), bedPos);
            walkNs = System.nanoTime() - lap;
            if (walkTarget == null) {
                ctx.mgr().releaseTemporaryBedFor(ctx.model().npcId);
                bedPos = null;
                lap = System.nanoTime();
                walkTarget = pickSleepSpot(ctx);
                spotNs = System.nanoTime() - lap;
                lap = System.nanoTime();
                noteHallFallback(ctx, "its bed has no reachable tile beside it");
                noteNs = System.nanoTime() - lap;
            } else if (isAlreadyAtBed(ctx, bedPos, walkTarget) && getsInFromHere(ctx)) {
                startSleepingInAssignedBed(ctx);
            } else {
                walkTarget = whereItGetsOut(ctx, walkTarget);
            }
        } else {
            lap = System.nanoTime();
            walkTarget = pickSleepSpot(ctx);
            spotNs = System.nanoTime() - lap;
            lap = System.nanoTime();
            noteHallFallback(ctx, "no bed could be claimed");
            noteNs = System.nanoTime() - lap;
        }
        observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
        long totalNs = System.nanoTime() - startNanos;
        if (totalNs >= SLOW_START_LOG_NANOS) {
            LOGGER.info("[GoHome {}] slow start {} ms: bedRequest={} bedWalkTarget={} pickSleepSpot={} noteHallFallback={}",
                    villagerLabel(ctx), totalNs / 1_000_000,
                    bedNs / 1_000_000, walkNs / 1_000_000, spotNs / 1_000_000, noteNs / 1_000_000);
        }
    }

    @Override
    protected Status tick(Context ctx) {
        if (ctx.model().isEscapingWater()) {
            // In water while it was getting ready for bed: that is over. Out of it, it walks to the bed again.
            if (isBesideBedGettingIn()) {
                dropGetIn(ctx);
                ctx.npc().armorBackOn();
            }
            // Nor does it yawn there.
            if (yawnUntil != 0L) endYawn(ctx);
            resetMove();
            return Status.RUNNING;
        }

        // Getting out of bed: nothing else of this activity runs (no bed search, no claim check, no sleeping loop).
        if (getUp != null) return tickGettingUp(ctx);
        // Up in the night: the same, until it is on its way back to bed.
        if (outing != null && outStep != OutStep.BACK) return tickOuting(ctx);
        // Getting ready beside its bed: the same (no walk, no bed search; the bed is claimed already).
        if (isBesideBedGettingIn()) return tickGettingReady(ctx);

        // A housing transfer may happen while approaching an old bed. Refresh only
        // this sleep activity; working/combat activities and actual sleepers are left alone.
        if (restrictedTownHall == null && !sleeping && sleepPhase == null) {
            SavedBedAssignment claim = ctx.mgr().bedClaimOf(ctx.model().npcId);
            if (!Objects.equals(claim, observedClaim)) {
                stopRoam(ctx);
                ctx.model().stopMoving();
                ctx.model().setReservedSleepSpot(null);
                clearOuting(ctx);       // on its way back to a bed that is no longer its own: from here on as any evening
                ctx.npc().armorBackOn();                                          // its things do not stay beside the old one
                resetMove();
                bedPos = null;
                walkTarget = null;
                bedWalkRetries = 0;
                findPlaceToSleep(ctx, "its bed claim changed and no new bed was usable");
                observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
            }
        }

        if (bedPos == null) {

            return tickHomeless(ctx);
        } else {
            return tickWithBed(ctx);
        }
    }

    // -------------------------------------------------------------------------
    // Homeless path
    // -------------------------------------------------------------------------

    private Status tickHomeless(Context ctx) {
        if (!nightRecorded) {
            nightRecorded = true;
            ctx.brain().markStayedInTownHallTonight();
        }

        if (sleepPhase == null) {
            // If morning arrived before we reached the sleep spot, just wake and exit.
            if (morningCame(ctx)
                    || (untilNight && com.alex.test.village.villagers.guard.GuardShift.isShiftNight(ctx))) {
                ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                return Status.DONE;
            }
            // Still walking to the chosen sleep spot.
            if (walkTarget == null) {
                // No bed and no free wall spot: nowhere to sleep tonight. Stroll the
                // village instead of standing frozen in place, and keep
                // looking for a place to lie down. Roaming is not resting, so
                // no energy comes back, and ThoughtState shows the no-bed icon.
                // The Mayor waits in its hall instead: strolling, it was seen
                // walking around outside at night whenever the hall was full.
                if (restrictedTownHall != null) {
                    tickWaitInHall(ctx);
                } else {
                    tickRoam(ctx);
                }
                if (++noSpotRetryTicks >= NO_SPOT_RETRY_TICKS) {
                    noSpotRetryTicks = 0;
                    hallWalkTried = false;
                    if (findPlaceToSleep(ctx, "no bed could be claimed")) {
                        stopRoam(ctx);
                        resetMove();
                    }
                }
                return Status.RUNNING;
            }
            // On the way to the hall: a bed that has become usable since wins.
            if (++bedRecheckTimer >= BED_RECHECK_TICKS) {
                bedRecheckTimer = 0;
                BlockPos[] found = findBedFromHall(ctx);
                if (found != null) {
                    ctx.model().stopMoving();
                    ctx.model().setReservedSleepSpot(null);
                    goToBed(found);
                    return Status.RUNNING;
                }
            }
            if (moveTo(ctx, walkTarget, VillagerModel.WALK_SPEED)) {
                if (walkTarget != null && moveFailed(ctx, walkTarget)) {
                    walkTarget = pickSleepSpot(ctx);
                    resetMove();
                    return Status.RUNNING;
                }
                if (isAtSleepSpot(ctx, walkTarget)) {
                    // One tile: the same inputs pickSleepSpot builds for the
                    // whole hall, computed for just this tile's box. Outside, the
                    // wall must still be there too (the spot list is a minute old).
                    if (isSpotFree(ctx, walkTarget, reservedSleepKeys(ctx),
                            npcsIn(ctx, sleepingBox(ctx, walkTarget)))
                            && (outdoorBack == null
                                || WallSleepSpots.isLeanWall(ctx.level(), walkTarget.relative(outdoorBack)))) {
                        startSittingDown(ctx);
                    } else {
                        walkTarget = pickSleepSpot(ctx);
                        resetMove();
                    }
                } else if (Math.abs(ctx.npc().getY() - standHeight(ctx, walkTarget)) <= 0.5
                        && standPoint(ctx, walkTarget).distanceToSqr(ctx.npc().position()) <= 2.25) {
                    // A* may finish over a block from its final waypoint.
                    // Complete the short approach before claiming this tile.
                    ctx.npc().getNavigation().stop();
                    ctx.npc().getMoveControl().setWantedPosition(
                            walkTarget.getX() + 0.5, ctx.npc().getY(),
                            walkTarget.getZ() + 0.5, 0.45);
                } else {
                    resetMove();
                }
            }
            return Status.RUNNING;
        }

        switch (sleepPhase) {
            case SITTING_DOWN -> {
                holdFacing(ctx);
                if (++phaseTimer >= (wallSeat != null ? WALL_SITDOWN_TICKS : sitdownTicks())) {
                    sleepPhase = SleepPhase.SLEEPING;
                    ctx.npc().setAnimation(sleepState());
                    sleepAnimTimer = 0;
                }
            }
            case SLEEPING -> {
                holdFacing(ctx);
                if (++sleepAnimTimer >= SLEEP_ANIM_REFRESH) {
                    sleepAnimTimer = 0;
                    ctx.npc().setAnimation(sleepState());
                }
                // Asleep outside and the wall behind was broken: up, then another spot.
                if (outdoorBack != null && wallSeat != null && ++wallCheckTimer >= WALL_CHECK_TICKS) {
                    wallCheckTimer = 0;
                    if (!WallSleepSpots.isLeanWall(ctx.level(), walkTarget.relative(outdoorBack))) {
                        wallGone = true;
                        sleepPhase = SleepPhase.SITTING_UP;
                        phaseTimer = 0;
                        ctx.npc().setAnimation(sitUpState());
                        return Status.RUNNING;
                    }
                }
                if (morningCame(ctx)
                        || (untilNight && com.alex.test.village.villagers.guard.GuardShift.isShiftNight(ctx))) {
                    ctx.brain().onWokeAfterFullSleep();
                    sleepPhase = SleepPhase.SITTING_UP;
                    phaseTimer = 0;
                    ctx.npc().setAnimation(sitUpState());
                } else if (++bedRecheckTimer >= BED_RECHECK_TICKS) {
                    // A bed has come free, or become reachable: get up and go
                    // to it rather than sit out the night against the wall.
                    bedRecheckTimer = 0;
                    BlockPos[] found = findBedFromHall(ctx);
                    if (found != null) {
                        leaveForBed = found[0];
                        leaveForBedTarget = found[1];
                        sleepPhase = SleepPhase.SITTING_UP;
                        phaseTimer = 0;
                        ctx.npc().setAnimation(sitUpState());
                    }
                }
            }
            case SITTING_UP -> {
                holdFacing(ctx);
                if (++phaseTimer >= (wallSeat != null ? WALL_SITUP_TICKS : situpTicks())) {
                    ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                    if (leaveForBed != null) {
                        sleepPhase = null;
                        ctx.model().setReservedSleepSpot(null);
                        goToBed(new BlockPos[]{leaveForBed, leaveForBedTarget});
                        leaveForBed = leaveForBedTarget = null;
                        return Status.RUNNING;
                    }
                    if (hallRemoved) {
                        hallRemoved = false;
                        sleepPhase = null;
                        walkTarget = null;
                        ctx.model().setReservedSleepSpot(null);
                        findPlaceToSleep(ctx, "the Town Hall was removed");
                        return Status.RUNNING;
                    }
                    if (wallGone) {
                        wallGone = false;
                        sleepPhase = null;
                        walkTarget = null;
                        ctx.model().setReservedSleepSpot(null);
                        findPlaceToSleep(ctx, "the wall it slept against was broken");
                        return Status.RUNNING;
                    }
                    return Status.DONE;
                }
            }
        }

        return Status.RUNNING;
    }

    // -------------------------------------------------------------------------
    // Bed path
    // -------------------------------------------------------------------------

    private Status tickWithBed(Context ctx) {
        if (sleeping && !ctx.npc().isSleeping()) knockedOutOfBed(ctx);
        if (bedPos == null) return Status.RUNNING;
        // Landed in its bed with the move of getting in, which still plays (asked after a knock out of bed: that ends it).
        boolean landing = getIn == GetIn.IN;
        if (startledTicks > 0) {
            if (--startledTicks == 0) returnToBed(ctx);
        } else if (!sleeping) {
            // On the way to its bed: a yawn or two (it only reads the walk; the arrival below ends one still showing).
            tickYawn(ctx);
            if (walkTarget != null && moveTo(ctx, walkTarget, VillagerModel.WALK_SPEED)) {
                if (moveFailed(ctx, walkTarget)) {
                    resetMove();
                    // The failed tile is blacklisted now, so this is another
                    // tile beside the same bed, or none.
                    BlockPos retry = bedWalkRetries < BED_WALK_RETRIES && isBedHead(ctx, bedPos)
                            ? ctx.mgr().reachableBedWalkTarget(ctx.model(), bedPos) : null;
                    if (retry != null) {
                        bedWalkRetries++;
                        walkTarget = retry;
                        return Status.RUNNING;
                    }
                    // Beside it all the same, only not where the move of getting in begins: in with it, rather than out to a wall.
                    if (isAlreadyAtBed(ctx, bedPos, walkTarget)) {
                        startSleepingInAssignedBed(ctx);
                        return Status.RUNNING;
                    }
                    ctx.mgr().releaseTemporaryBedFor(ctx.model().npcId);
                    clearOuting(ctx);
                    ctx.npc().armorBackOn();
                    bedPos = null;
                    walkTarget = pickSleepSpot(ctx);
                    noteHallFallback(ctx, "the walk to its bed failed");
                    return Status.RUNNING;
                }
                if (isAlreadyAtBed(ctx, bedPos, walkTarget)) {
                    startSleepingInAssignedBed(ctx);
                } else if (isBedHead(ctx, bedPos)) {
                    resetMove();
                } else {
                    // Bed was broken on the way: take a free bed if there is one,
                    // else sit-sleep tonight.
                    ctx.mgr().releaseTemporaryBedFor(ctx.model().npcId);
                    clearOuting(ctx);
                    ctx.npc().armorBackOn();
                    bedPos = null;
                    walkTarget = null;
                    findPlaceToSleep(ctx, "its bed was broken on the way");
                    resetMove();
                }
            }
        } else {
            // A villager lying in a bed another one holds the claim to gets up
            // and finds somewhere else; the owner keeps it. Otherwise re-take a
            // claim that a room rescan dropped while this one slept, so the bed
            // is not handed out again under it.
            if (++claimCheckTimer >= CLAIM_CHECK_TICKS) {
                claimCheckTimer = 0;
                if (!isBedHead(ctx, bedPos)) {
                    giveUpBed(ctx, "its bed was broken");
                    return Status.RUNNING;
                }
                if (!ctx.mgr().claimBedForSleep(ctx.model(), bedPos, true)) {
                    giveUpBed(ctx, "its bed is someone else's or in no building");
                    return Status.RUNNING;
                }
                checkBedside(ctx);
            }
            if (getIn == GetIn.IN) {
                // The move it landed in the bed with still plays: the refresh below would put a way to lie in its
                // place. When it is over, tonight's way to lie; the clients turn over into it as on any night.
                // A child that bounced on its bed sits there now and lies back first.
                if (--getInTicks <= 0 && bouncing) {
                    bouncing = false;
                    // The clients blend from move to move here (NpcEntity: fromMove).
                    getInTicks = BedMoves.JOIN + BedMoves.LIE_BACK;
                    ctx.npc().setAnimation(VillagerAnimationState.BED_LIE_BACK);
                } else if (getInTicks <= 0) {
                    clearGetIn();
                    lying.cameFromBack(ctx.level().getGameTime());
                    resumeBedSleep(ctx);
                }
            } else if (tickScare(ctx)) {
                // Startled: bolt upright or lying back down (bed plan round 10). The same: the refresh below would
                // put a way to lie in the move's place. It ends by its own count, into tonight's way to lie.
            } else if (++bedAnimTimer >= SLEEP_ANIM_REFRESH) {
                // Refresh the looping animation periodically. The way it lies is read from the
                // night's timetable each time, so this is also where it turns over.
                bedAnimTimer = 0;
                ctx.npc().setAnimation(bedSleepState(ctx));
                // Its moment of the night: a child's bad dream, a grown-up that cannot sleep.
                if (stirs(ctx)) return Status.RUNNING;
            }
        }

        // Landing in its bed (laid there this very tick, after a fright, included): its morning waits those three
        // seconds, so it never starts to wake in the tick it lay down, or out of the middle of the move. The move
        // cannot be left standing either: it ends by its own count above, the clock does not matter to it, and the
        // tick after that the morning is asked about as for any sleeper.
        if (landing || getIn == GetIn.IN) return Status.RUNNING;
        // Sitting bolt upright or lying back down after a fright: its morning waits those few seconds as well (five
        // at most), so it wakes from lying asleep as on any morning. Cut into the wake-up from sitting upright, it
        // would fall flat over the blend and sit up again.
        if (scare == Scare.UPRIGHT || scare == Scare.LYING_BACK || scare == Scare.DREAM) return Status.RUNNING;

        if (morningCame(ctx)
                || (untilNight && com.alex.test.village.villagers.guard.GuardShift.isShiftNight(ctx))) {
            // Asleep in its own bed: it gets up the long way; since 12-24 the Mayor in its Town Hall bed too (MayorAi
            // goes on ticking this activity through its morning until it is done). Whoever is not lying in the bed
            // right now (still on the way to it, startled beside it), as before: up at once.
            if (sleeping && ctx.npc().isSleeping()) {
                startWaking(ctx);
                return Status.RUNNING;
            }
            if (sleeping || outing != null) ctx.brain().onWokeAfterFullSleep();
            return upAndDress(ctx);
        }
        return Status.RUNNING;
    }

    // -------------------------------------------------------------------------
    // Up in the night
    // -------------------------------------------------------------------------

    /**
     * Asked now and then of a villager asleep in its bed: whether this is its moment ({@link NightOutings}) and somebody
     * is about to see it. A child dreams badly and stays in its bed; a grown-up gets up, if the way out over the bed's
     * edge is free and the house has something for it.
     */
    private boolean stirs(Context ctx) {
        long dayTime = ctx.level().getDayTime(), time = EveningSchedule.timeOfDay(dayTime);
        if (time < NightOutings.FROM || time > NightOutings.TO) return false;
        java.util.UUID id = ctx.model().npcId;
        if (!NightOutings.isMoment(id, sleepNightOf, time) || !NightOutings.open(ctx.mgr().getVillageId(), id, sleepNightOf)) return false;
        Building home = ownHouse(ctx);
        if (home == null || !maySitUpTonight(ctx)) return false;
        if (ctx.npc().getProfession() == Profession.CHILD) {
            NightOutings.take(ctx.mgr().getVillageId(), id, sleepNightOf, true);
            clearScare();
            scare = Scare.DREAM;
            scareTicks = BedMoves.WAKE_BLEND + BedMoves.KID_DREAM;
            ctx.npc().setAnimation(VillagerAnimationState.BED_KID_DREAM);
            outNote(ctx, "a bad dream in bed " + bedPos.toShortString());
            DiaryMoments.did(ctx.npc(), DiaryMoments.What.DREAM, null);
            callGrownUp(ctx, home);
            return true;
        }
        for (NightOutings.Kind kind : NightOutings.order(id, sleepNightOf)) {
            if (!findOuting(ctx, home, kind, null)) continue;
            NightOutings.take(ctx.mgr().getVillageId(), id, sleepNightOf, true);
            beginOuting(ctx, kind);
            return true;
        }
        return false;
    }

    /** The house its bed is in, when that is a house of the village's people; null for a barracks, the hall and the like. */
    private Building ownHouse(Context ctx) {
        Building own = ctx.mgr().getAssignedBedBuilding(ctx.model().npcId);
        return own instanceof com.alex.test.village.building.HouseBuilding && ctx.mgr().isBedIn(own, bedPos) ? own : null;
    }

    /** Quiet all round, well, somebody awake near enough to see it, and a bed with room above and a free edge. */
    private boolean maySitUpTonight(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!untilMorning || untilNight || restrictedTownHall != null || outing != null || !mayBeStartled(ctx)) return false;
        if (npc.getProfession().isDefender() || npc.hurtTime > 0 || npc.isOnFire()) return false;
        if (BedMoves.weary(npc.getHealth(), npc.getMaxHealth(), ctx.brain().needs().hunger)) return false;
        if (com.alex.test.village.villagers.guard.behavior.GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level())) return false;
        if (!isWatched(ctx)) return false;
        Direction pillow = npc.getBedOrientation();
        return pillow != null && (npc.getProfession() == Profession.CHILD
                || BedExit.find(npc, ctx.mgr().getGraph(), bedPos, pillow, cameOver, false) != null);
    }

    private static boolean isWatched(Context ctx) {
        for (net.minecraft.world.entity.player.Player player : ctx.level().players()) {
            if (!player.isSleeping() && player.distanceToSqr(ctx.npc()) < NightOutings.SEEN * NightOutings.SEEN) return true;
        }
        return false;
    }

    /** A child dreamed badly: a grown-up asleep in the same house gets up and goes to it, if one can. */
    private void callGrownUp(Context ctx, Building home) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity npc = m.puppet();
            if (npc == null || npc == ctx.npc() || !npc.isAlive() || !npc.isSleeping() || npc.getProfession() == Profession.CHILD) continue;
            if (!(m.brain().currentActivity() instanceof GoHomeActivity theirs) || !theirs.sleeping) continue;
            Context own = new Context(m.brain(), m, ctx.mgr(), ctx.level(), npc);
            Building house = theirs.ownHouse(own);
            if (house == null || !house.getItemFrameId().equals(home.getItemFrameId())) continue;
            if (NightOutings.wasUp(ctx.mgr().getVillageId(), m.npcId, sleepNightOf) || !theirs.maySitUpTonight(own)) continue;
            if (!theirs.findOuting(own, home, NightOutings.Kind.COMFORT, ctx.npc())) continue;
            NightOutings.take(ctx.mgr().getVillageId(), m.npcId, sleepNightOf, false);
            theirs.beginOuting(own, NightOutings.Kind.COMFORT);
            return;
        }
    }

    /** Looks for the chair, the window or the tile beside the child's pillow; false: the house has none free. */
    private boolean findOuting(Context ctx, Building home, NightOutings.Kind kind, NpcEntity child) {
        outChair = null;
        outTile = null;
        outThing = null;
        outChild = null;
        NpcEntity npc = ctx.npc();
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return false;
        switch (kind) {
            case DRINK, SIT -> {
                double best = Double.MAX_VALUE;
                for (VillageChairs.Chair chair : SocializeActivity.venueChairs(ctx, home, 0)) {
                    if (!VillageChairs.isFreeFor(ctx.level(), chair.pos(), npc.getUUID())) continue;
                    double far = chair.approach().distSqr(bedPos);
                    if (far < best) {
                        best = far;
                        outChair = chair;
                    }
                }
                return outChair != null;
            }
            case WINDOW -> {
                double best = Double.MAX_VALUE;
                for (HomeThings.Spot spot : HomeThings.of(ctx.level(), graph, home).windows()) {
                    double far = spot.tile().distSqr(bedPos);
                    if (far >= best || !HomeThings.isWindow(ctx.level(), spot.thing()) || !freeTile(ctx, home, spot.tile())) continue;
                    best = far;
                    outTile = spot.tile();
                    outThing = spot.thing();
                }
                return outTile != null;
            }
            case COMFORT -> {
                BlockPos pillow = child.getSleepingPos().orElse(null);
                if (pillow == null || !isBedHead(ctx, pillow)) return false;
                Direction toHead = ctx.level().getBlockState(pillow).getValue(BedBlock.FACING);
                for (int[] step : HomeMoments.bedsideTiles(toHead.getStepX(), toHead.getStepZ())) {
                    BlockPos tile = pillow.offset(step[0], 0, step[1]);
                    if (!freeTile(ctx, home, tile)) continue;
                    outTile = tile;
                    outThing = pillow;
                    outChild = child;
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    private static boolean freeTile(Context ctx, Building home, BlockPos tile) {
        return StandClaims.isFreeFor(ctx.level(), tile, ctx.npc().getUUID())
                && HomeThings.standable(ctx.level(), ctx.mgr().getGraph(), home, tile)
                && ctx.level().getEntitiesOfClass(NpcEntity.class, new AABB(tile), other -> other != ctx.npc() && !other.isSleeping()).isEmpty();
    }

    /** It wakes, slowly, and gets out over the edge of its bed as in the morning; nothing is paid for the night. */
    private void beginOuting(Context ctx, NightOutings.Kind kind) {
        NpcEntity npc = ctx.npc();
        outing = kind;
        outStep = OutStep.WAKING;
        outTicks = 0;
        sleeping = false;
        claimCheckTimer = 0;
        clearScare();
        BedMoves.Wake wake = kind == NightOutings.Kind.COMFORT ? BedMoves.Wake.BRISK : BedMoves.Wake.SLOW;
        getUp = GetUp.WAKING;
        getUpWake = wake;
        int overSide = SleepStyle.ticksOverSideBeforeWaking(lying.shown());
        getUpTicks = overSide + wake.lyingTicks();
        getUpYaw = Float.NaN;
        npc.setAnimation(overSide > 0 ? VillagerAnimationState.bedSleep(SleepStyle.VIA) : VillagerAnimationState.bedWake(wake));
        outNote(ctx, "up in the night: " + kind + " at " + (outChair != null ? outChair.pos() : outTile).toShortString());
    }

    /** One tick between standing beside its bed and setting off back to it. */
    private Status tickOuting(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (morningCame(ctx)) {
            ctx.brain().onWokeAfterFullSleep();
            return upAndDress(ctx);
        }
        String cut = npc.hurtTime > 0 || npc.isOnFire() ? "hurt"
                : com.alex.test.village.villagers.guard.behavior.GuardAlertSystem.isVillageAlarmed(ctx.mgr(), level) ? "the alarm"
                : outing == NightOutings.Kind.COMFORT && (outChild == null || !outChild.isAlive() || !outChild.isSleeping()) ? "the child is up"
                : null;
        if (cut != null) {
            backToBed(ctx, cut);
            return Status.RUNNING;
        }
        if (outChair != null) VillageChairs.claim(level, outChair.pos(), npc.getUUID());
        else StandClaims.claim(level, outTile, npc.getUUID());
        outTicks++;
        switch (outStep) {
            case WAKING, BACK -> { }
            case GO -> {
                BlockPos to = outChair != null ? outChair.approach() : outTile;
                if (outTicks > OUT_WALK_MAX) {
                    backToBed(ctx, "the way took too long");
                    return Status.RUNNING;
                }
                if (!moveTo(ctx, to, VillagerModel.WALK_SPEED)) return Status.RUNNING;
                boolean failed = moveFailed(ctx, to);
                if (ctx.model().isMoving()) ctx.model().stopMoving();
                resetMove();
                outTicks = 0;
                if (failed) {
                    backToBed(ctx, "no way there");
                } else if (outChair == null) {
                    outStep = OutStep.ONTO;
                } else if (npc.distanceToSqr(outChair.pos().getCenter()) <= 4 && VillageChairs.isFreeFor(level, outChair.pos(), npc.getUUID())
                        && npc.sitOnChair(outChair.pos())) {
                    outStep = OutStep.SIT;
                } else {
                    backToBed(ctx, "the chair is taken");
                }
            }
            // The walk may end a step short: onto the tile's middle, as the evening does it.
            case ONTO -> {
                double dx = outTile.getX() + 0.5 - npc.getX(), dz = outTile.getZ() + 0.5 - npc.getZ();
                npc.getNavigation().stop();
                if (dx * dx + dz * dz > 0.09) {
                    if (outTicks > OUT_ONTO_MAX) backToBed(ctx, "it could not step onto its tile");
                    else npc.getMoveControl().setWantedPosition(outTile.getX() + 0.5, npc.getY(), outTile.getZ() + 0.5, 0.45);
                    return Status.RUNNING;
                }
                outStep = OutStep.DO;
                outTicks = 0;
                npc.setAnimation(outing == NightOutings.Kind.COMFORT ? VillagerAnimationState.HOME_TUCK_IN : VillagerAnimationState.HOME_WINDOW);
                DiaryMoments.did(npc, outing == NightOutings.Kind.COMFORT ? DiaryMoments.What.COMFORT : DiaryMoments.What.WINDOW,
                        outChild == null ? null : outChild.givenName());
            }
            case SIT -> {
                if (npc.isSittingDown()) return Status.RUNNING;
                outStep = OutStep.DO;
                outTicks = 0;
                DiaryMoments.did(npc, outing == NightOutings.Kind.DRINK ? DiaryMoments.What.DRINK : DiaryMoments.What.SIT, null);
            }
            case DO -> {
                if (outChair != null) {
                    boolean drinks = outing == NightOutings.Kind.DRINK;
                    if (!npc.isChairSeated() || outTicks > (drinks ? com.alex.test.animation.SeatWork.DRINK.ticks : OUT_SIT_TICKS)) {
                        backToBed(ctx, null);
                    } else {
                        npc.setSeatWork(drinks ? com.alex.test.animation.SeatWork.DRINK : com.alex.test.animation.SeatWork.NIGHT, 10);
                    }
                    return Status.RUNNING;
                }
                float yaw = (float) Math.toDegrees(Math.atan2(outThing.getZ() - outTile.getZ(), outThing.getX() - outTile.getX())) - 90f;
                npc.setYRot(yaw);
                npc.setYBodyRot(yaw);
                npc.setYHeadRot(yaw);
                // A player opened its screen meanwhile, and closed it: the move is gone and does not begin anew.
                if (!npc.getAnimation().isHomeMoment()) backToBed(ctx, "somebody took it out of its thoughts");
                else if (outTicks > (outing == NightOutings.Kind.COMFORT ? HomeMoments.TUCK_IN_TICKS : HomeMoments.WINDOW_TICKS)) backToBed(ctx, null);
            }
        }
        return Status.RUNNING;
    }

    /** Done, or cut short: what it held is given up, and it walks to its bed as on any evening. */
    private void backToBed(Context ctx, String why) {
        if (why != null) outNote(ctx, "back to bed (" + outStep + "): " + why);
        dropOuting(ctx);
        outStep = OutStep.BACK;
        if (ctx.model().isMoving()) ctx.model().stopMoving();
        resetMove();
        bedWalkRetries = 0;
        returnToBed(ctx);
    }

    /** Off the chair, pose back, tile and chair given up. */
    private void dropOuting(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.getAnimation().isHomeMoment()) npc.setAnimation(VillagerAnimationState.IDLE);
        npc.setSeatWork(null, 0);
        if (outChair != null) {
            if (npc.isChairSeated()) npc.standUpFromChair();
            VillageChairs.release(ctx.level(), outChair.pos(), npc.getUUID());
        }
        if (outTile != null) StandClaims.release(ctx.level(), outTile, npc.getUUID());
        outChair = null;
        outTile = null;
        outThing = null;
        outChild = null;
    }

    /** Nothing of a night's outing is left: it lies in its bed again, or this activity ends. */
    private void clearOuting(Context ctx) {
        if (outing == null) return;
        dropOuting(ctx);
        outing = null;
        outStep = null;
        outTicks = 0;
    }

    private static void outNote(Context ctx, String what) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " SLEEP " + what);
    }

    /** On a chair in the night: not to be stood up. */
    @Override
    public boolean keepsChairSeat() {
        return outing != null && (outStep == OutStep.SIT || outStep == OutStep.DO);
    }

    // -------------------------------------------------------------------------
    // Getting out of bed
    // -------------------------------------------------------------------------

    /**
     * Morning for a villager asleep in its bed: it wakes lying there first. The night's rest is paid here, at
     * wake-up time as it always was, and once per sleep: from now on it is not {@link #sleeping} any more.
     * Nobody asks again whether it is still morning: once it wakes it gets up, whatever the clock is set to.
     */
    private void startWaking(Context ctx) {
        ctx.brain().onWokeAfterFullSleep();
        beginGettingUp(ctx);
    }

    /**
     * Called up for something that can wait a few seconds (its drill, its practice, food): asleep in its bed it gets up the
     * way it does in the morning, and the brain begins the other thing when this is done. False: it does not lie in a bed.
     * The rest of the night is not paid, it has not slept it.
     */
    public boolean getsUpFirst(Context ctx) {
        if (getUp != null) return true;
        if (!sleeping || !ctx.npc().isSleeping()) return false;
        beginGettingUp(ctx);
        return true;
    }

    /** In the middle of a move in or beside its bed (landing in it, sitting up from a fright, getting up): what can wait is asked again after it. */
    public boolean isMidMove() {
        return getUp != null || getIn == GetIn.IN || scare == Scare.UPRIGHT || scare == Scare.LYING_BACK || scare == Scare.DREAM;
    }

    private void beginGettingUp(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (sleepMood == null) sleepMood = SleepStyle.mood(ctx.brain().needs().hunger, ctx.brain().needs().wellbeing);
        boolean lowCeiling = !BedRoom.hasHeadroom(ctx.level(), bedPos);
        boolean child = npc.getProfession() == Profession.CHILD;
        boolean weary = BedMoves.weary(npc.getHealth(), npc.getMaxHealth(), ctx.brain().needs().hunger);
        // Up over the edge of the bed where a tile beside it is free; else with a hop.
        Direction pillow = npc.getBedOrientation();
        BedExit.Exit exit = pillow == null ? null
                : BedExit.find(npc, ctx.mgr().getGraph(), bedPos, pillow, cameOver, lowCeiling);
        BedMoves.Wake wake = BedMoves.wake(lowCeiling, child, weary, sleepMood, ctx.model().npcId,
                EveningSchedule.dayIndex(ctx.level().getDayTime())).over(exit != null);
        sleeping = false;
        claimCheckTimer = 0;
        // A fright it had not yet sat up for (its few ticks of waiting): forgotten, it is waking.
        clearScare();
        getUp = GetUp.WAKING;
        getUpWake = wake;
        // The wake move starts flat on the back. From a way to lie that is far from it (the belly) it rolls onto its
        // left side first, part of the same step: tickGettingUp starts the move when those ticks are over. Not under
        // a block right above the bed, where the side does not fit; nor the Mayor, who shows no way but its back.
        int overSide = lowCeiling ? 0 : SleepStyle.ticksOverSideBeforeWaking(lying.shown());
        getUpTicks = overSide + wake.lyingTicks();
        getUpYaw = Float.NaN;
        npc.setAnimation(overSide > 0 ? VillagerAnimationState.bedSleep(SleepStyle.VIA) : VillagerAnimationState.bedWake(wake));
        ctx.brain().diary().log(String.format("%s SLEEP getting up: %s (%d ticks in bed, then %d beside it, %s)%s%s",
                VillagerDiary.ts(ctx.level()), wake, wake.lyingTicks(), wake.upTicks(exit == null ? null : exit.edge()),
                exit != null ? "over the edge " + exit.edge() + " onto " + exit.tile().toShortString() : "with a hop",
                lowCeiling ? ", a block right above the bed" : "",
                overSide > 0 ? ", first " + overSide + " ticks over its left side" : ""));
    }

    // Armor off and on beside the bed (docs/features/guard/2026-12-30-armor-off-in-bed.md)

    /** The next piece's move begins; false: nothing (more) to take off or to put on. */
    private boolean nextArmorMove(Context ctx, boolean takesOff) {
        NpcEntity npc = ctx.npc();
        armorPiece = ArmorDressing.next(npc.armorWorn(), npc.armorOff(), takesOff);
        armorTicks = 0;
        if (armorPiece == null) return false;
        npc.setAnimation(VillagerAnimationState.armorMove(armorPiece, takesOff));
        return true;
    }

    /** One tick of taking off or putting on; false: all of it is done, or something else has its body. */
    private boolean tickArmorMove(Context ctx, boolean takesOff) {
        NpcEntity npc = ctx.npc();
        if (armorPiece == null || npc.getAnimation() != VillagerAnimationState.armorMove(armorPiece, takesOff)) return false;
        armorTicks++;
        if (armorTicks == ArmorDressing.changesAt(armorPiece, takesOff)) npc.changeArmor(armorPiece, takesOff);
        return armorTicks < ArmorDressing.moveTicks() || nextArmorMove(ctx, takesOff);
    }

    /** Up on its feet for the day, where it stands: what is off of its armor it puts on there; false: nothing is off, or it sat on a chair. */
    private boolean startDressing(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.armorOff() == 0 || npc.isPassenger() || npc.isChairSeated() || !nextArmorMove(ctx, false)) return false;
        getUp = GetUp.DRESSING;
        BedsideGear.Spot spot = bedsideSpotHere(npc);
        // Round to where it lies: it was laid there looking at the bed.
        if (spot != null && spot.pile() != BedsideGear.Pile.NONE) getUpYaw = Direction.from2DDataValue(spot.toBed()).toYRot();
        if (Float.isNaN(getUpYaw)) getUpYaw = npc.getYRot();
        holdBesideBed(ctx);
        return true;
    }

    // Shield, sword and tools beside the bed (docs/features/guard/2026-12-30-gear-beside-bed.md)

    /** Its armor is on: sword and shield last. False: they are not there, or it does not stand where it can reach them. */
    private boolean startTakingUp(Context ctx) {
        NpcEntity npc = ctx.npc();
        BedsideGear.Spot spot = bedsideSpotHere(npc);
        if (spot == null || spot.kind() == null || !npc.carriesGuardSword() || !npc.gearPlaced(BedsideGear.WEAPON)
                || npc.isPassenger() || npc.isChairSeated()) return false;
        getUp = GetUp.TAKING_UP;
        gearTicks = 0;
        getUpYaw = Direction.from2DDataValue(spot.way()).toYRot();
        holdBesideBed(ctx);
        npc.setAnimation(VillagerAnimationState.gearMove(spot.kind(), false));
        return true;
    }

    /** Where its things are, if it stands on the tile it put them down from; else null. */
    private static BedsideGear.Spot bedsideSpotHere(NpcEntity npc) {
        return npc.blockPosition().equals(npc.bedsideTile()) ? npc.bedsideSpot() : null;
    }

    /** One tick of putting down or taking up; false: done, or something else has its body. */
    private boolean tickGearMove(Context ctx, boolean putsDown) {
        NpcEntity npc = ctx.npc();
        BedsideGear.Spot spot = npc.bedsideSpot();
        if (spot == null || spot.kind() == null
                || npc.getAnimation() != VillagerAnimationState.gearMove(spot.kind(), putsDown)) return false;
        int thing = BedsideGear.changesAt(++gearTicks, putsDown);
        if (thing != 0) npc.moveGear(thing, putsDown);
        return gearTicks < BedsideGear.moveTicks();
    }

    /** What it has to lean somewhere: a guard its sword and shield, anybody else a tool or a bow ({@link BedsideGear#SHIELD}, WEAPON). */
    private static int thingsToLean(NpcEntity npc) {
        if (npc.carriesGuardSword()) return BedsideGear.WEAPON | (npc.hasShieldAndSword() ? BedsideGear.SHIELD : 0);
        return BedsideRoom.leans(npc.getMainHandItem()) ? BedsideGear.WEAPON : 0;
    }

    /** Looks for the place of its things round {@code tile} beside its bed; {@code there}: they are there from this tick on. */
    private void chooseBedside(Context ctx, BlockPos tile, int toBed, Direction toPillow, boolean there) {
        NpcEntity npc = ctx.npc();
        int things = thingsToLean(npc);
        BedsideGear.Spot spot = BedsideGear.choose(new BedsideRoom(npc, tile.getY()), tile.getX(), tile.getZ(), toBed,
                toPillow.get2DDataValue(), things, npc.armorWorn() != 0, npc.carriesGuardSword());
        if (spot == null) npc.clearBedside();
        else npc.setBedside(tile, spot, there && spot.kind() != null ? things : 0);
    }

    /**
     * Beside its claimed bed, before anything else: a guard puts its shield and sword down with a move of its own (true).
     * Anybody else's tool is leaned there as its hands are empty from here on, with no move (false).
     */
    private boolean startPuttingDown(Context ctx, int[] step, Direction toPillow) {
        NpcEntity npc = ctx.npc();
        BlockPos at = npc.blockPosition();
        int toBed = BedsideGear.wayOf(step[0], step[1]);
        if (restrictedTownHall != null || npc.bedsideSpot() != null || toBed < 0 || at.getY() != bedPos.getY()
                || thingsToLean(npc) == 0 && npc.armorWorn() == 0) return false;
        boolean guard = npc.carriesGuardSword();
        chooseBedside(ctx, at, toBed, toPillow, !guard);
        BedsideGear.Spot spot = npc.bedsideSpot();
        if (!guard || spot == null || spot.kind() == null) return false;
        getIn = GetIn.PUTTING_DOWN;
        gearTicks = 0;
        getInToBed = Direction.from2DDataValue(spot.way()).toYRot();
        observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
        holdGettingReady(ctx);
        npc.setAnimation(VillagerAnimationState.gearMove(spot.kind(), true));
        ctx.brain().diary().log(String.format("%s SLEEP shield and sword down beside bed %s first (%s)",
                VillagerDiary.ts(ctx.level()), bedPos.toShortString(), spot.kind()));
        return true;
    }

    /** Lying in its bed: its things are beside it, however it got in there (a reload, no time to put them down). */
    private void bedsideInBed(Context ctx) {
        NpcEntity npc = ctx.npc();
        int things = thingsToLean(npc);
        if (restrictedTownHall != null || bedPos == null || things == 0 && npc.armorWorn() == 0) return;
        BedsideGear.Spot spot = npc.bedsideSpot();
        if (spot != null) {
            if (spot.kind() != null) npc.gearIsPlaced(things);
            return;
        }
        BlockState bed = ctx.level().getBlockState(bedPos);
        if (!bed.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return;
        Direction toPillow = bed.getValue(BlockStateProperties.HORIZONTAL_FACING);
        // Where it will get out in the morning.
        BedExit.Exit exit = BedExit.find(npc, ctx.mgr().getGraph(), bedPos, toPillow, cameOver, !BedRoom.hasHeadroom(ctx.level(), bedPos));
        if (exit == null) return;
        int[] out = exit.edge().out(toPillow.getStepX(), toPillow.getStepZ());
        chooseBedside(ctx, exit.tile(), BedsideGear.wayOf(-out[0], -out[1]), toPillow, true);
    }

    /** Now and then while it sleeps: the wall may be gone, or a chest stands where its armor lay. Then they get another place, or none. */
    private void checkBedside(Context ctx) {
        NpcEntity npc = ctx.npc();
        BedsideGear.Spot spot = npc.bedsideSpot();
        if (spot == null || BedsideGear.stillFits(new BedsideRoom(npc, npc.bedsideTile().getY()), spot)) return;
        npc.clearBedside();
        bedsideInBed(ctx);
    }

    /**
     * For one with things to put down beside its bed: the tile on that side it will get out onto in the morning, so that
     * it stands where they are. Only one step from {@code target} on the village's map; else {@code target}.
     */
    private BlockPos whereItGetsOut(Context ctx, BlockPos target) {
        NpcEntity npc = ctx.npc();
        NavGraph graph = ctx.mgr().getGraph();
        if (restrictedTownHall != null || graph == null || target.getY() != bedPos.getY()
                || thingsToLean(npc) == 0 && npc.armorWorn() == 0) return target;
        BlockState bed = ctx.level().getBlockState(bedPos);
        if (!bed.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return target;
        Direction toPillow = bed.getValue(BlockStateProperties.HORIZONTAL_FACING);
        BedEdge edge = BedEdge.at(bedPos.getX(), bedPos.getZ(), toPillow.getStepX(), toPillow.getStepZ(), target.getX(), target.getZ());
        if (edge == null) return target;
        BedExit.Exit exit = BedExit.find(npc, graph, bedPos, toPillow, edge, !BedRoom.hasHeadroom(ctx.level(), bedPos));
        if (exit == null || exit.edge() != edge || exit.tile().distManhattan(target) != 1) return target;
        NavNode from = graph.nodeAt(target.getX(), target.getY(), target.getZ());
        NavNode to = graph.nodeAt(exit.tile().getX(), exit.tile().getY(), exit.tile().getZ());
        if (from == null || to == null) return target;
        for (NavNode beside : from.neighbours()) if (beside == to) return exit.tile();
        return target;
    }

    /** Its morning came while it was not lying in its bed: up at once; a guard with its armor off puts it on first. */
    private Status upAndDress(Context ctx) {
        boolean sat = outChair != null || !isStandingOffLadder(ctx);
        ctx.model().stopMoving();
        resetMove();
        stepOutOfBed(ctx);
        if (!sat && (startDressing(ctx) || startTakingUp(ctx))) return Status.RUNNING;
        ctx.npc().armorBackOn();
        return Status.DONE;
    }

    private Status tickGettingUp(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (getUp == GetUp.DRESSING) {
            holdBesideBed(ctx);
            // stop() ends it like every wake-up; were a piece still off then, it is back on at once.
            return tickArmorMove(ctx, false) || (npc.armorOff() & npc.armorWorn()) == 0 && startTakingUp(ctx)
                    ? Status.RUNNING : Status.DONE;
        }
        if (getUp == GetUp.TAKING_UP) {
            holdBesideBed(ctx);
            return tickGearMove(ctx, false) ? Status.RUNNING : Status.DONE;
        }
        if (getUp == GetUp.WAKING) {
            // Something stood it up meanwhile (a hit, its bed broken under it): it is up, and that is that.
            if (!npc.isSleeping()) {
                boolean night = outing != null;
                if (!night) {
                    wakeUp(ctx);
                    return Status.DONE;
                }
                stepOutOfBed(ctx);
                // In the middle of the night: as any sleeper knocked out of its bed.
                knockedOutOfBed(ctx);
                return Status.RUNNING;
            }
            // A player slept through what was left of the night just as it stirred: it is held asleep with all the
            // others (a body lying in a bed counts as resting there) and would be sent back to bed the moment it
            // stood. It settles back instead and wakes in its turn. Its rest is paid; paying again pays nothing.
            // Night sleepers only: while it is held, morningCame says no, so it does not wake again the next tick.
            // (A night-shift worker's daytime rest reads a held night as its shift, which is what wakes it.)
            if (untilMorning && !untilNight && VillagerBrain.heldAsleepAfterSkip(ctx)) {
                clearOuting(ctx);
                getUp = null;
                lying.cameFromBack(ctx.level().getGameTime());
                resumeBedSleep(ctx);
                return Status.RUNNING;
            }
            if (--getUpTicks > 0) {
                // It rolled onto its left side first (startWaking): that is over, the wake move begins.
                if (getUpWake != null && getUpTicks == getUpWake.lyingTicks()) {
                    npc.setAnimation(VillagerAnimationState.bedWake(getUpWake));
                }
                return Status.RUNNING;
            }
            // The one tick it goes from lying in the bed to standing beside it. The new place, the standing body
            // and the stretch reach the clients together, so the stretch is all there in the first standing picture.
            // The hop it is cut in faces the way the bed's foot end points (tools/bed/CONTRACT.md, 6), on whichever
            // tile it lands; Minecraft stands a sleeper up facing its bed, and forgets the bed as it does.
            BedMoves.Wake wake = getUpWake == null ? BedMoves.Wake.NORMAL : getUpWake;
            // One that sits up gets out over the bed's edge: its place is the tile there from this tick on, its back
            // to the bed, and the clip begins with the body still sitting in the bed. Looked for again: somebody may
            // have stepped onto the tile since it woke.
            Direction toPillow = npc.getBedOrientation();
            // From under a block right above the bed it slides out sideways, looking the way the foot end points.
            boolean low = wake == BedMoves.Wake.LOW;
            BedExit.Exit exit = toPillow == null || !wake.sits() && !low ? null
                    : BedExit.find(npc, ctx.mgr().getGraph(), bedPos, toPillow, cameOver, low);
            BedEdge edge = exit == null ? null : exit.edge();
            NightOutings.Kind night = outing;
            outing = null;
            stepOutOfBed(ctx);
            outing = night;
            getUp = GetUp.UP;
            getUpTicks = wake.upTicks(edge);
            getUpYaw = toPillow == null ? Float.NaN : toPillow.getOpposite().toYRot();
            if (exit != null) {
                int[] out = edge.out(toPillow.getStepX(), toPillow.getStepZ());
                if (!low) getUpYaw = BedMoves.yawOfStep(out[0], out[1]);
                npc.setPos(exit.place());
                npc.setOldPosAndRot();
            }
            holdBesideBed(ctx);
            if (!Float.isNaN(getUpYaw)) {
                // The tick before as well: nothing on the server sees it turn.
                npc.yRotO = getUpYaw;
                npc.yBodyRotO = getUpYaw;
                npc.yHeadRotO = getUpYaw;
            }
            // After wakeUp and with no stopMoving behind it: both would leave IDLE.
            npc.setAnimation(VillagerAnimationState.bedUp(wake, edge));
            return Status.RUNNING;
        }
        if (--getUpTicks > 0) {
            holdBesideBed(ctx);
            return Status.RUNNING;
        }
        if (outing != null) {
            getUp = null;
            getUpYaw = Float.NaN;
            npc.setAnimation(VillagerAnimationState.IDLE);
            resetMove();
            outStep = OutStep.GO;
            outTicks = 0;
            return Status.RUNNING;
        }
        // The stretch is over: a guard puts its armor on before it goes, and takes its sword and shield.
        if (startDressing(ctx) || startTakingUp(ctx)) return Status.RUNNING;
        // stop() ends this the way every wake-up ends.
        return Status.DONE;
    }

    /** The stretch beside the bed: on its tile, turned the way it hopped out; no walking, nothing else to do. */
    private void holdBesideBed(Context ctx) {
        NpcEntity npc = ctx.npc();
        npc.holdStillForAnimation();
        if (Float.isNaN(getUpYaw)) return;
        npc.setYRot(getUpYaw);
        npc.setYBodyRot(getUpYaw);
        npc.setYHeadRot(getUpYaw);
    }

    /** Waking up in its bed or stretching beside it: on its way out of the night, and no longer asleep. */
    public boolean isGettingUp() {
        return getUp != null;
    }

    /**
     * A screen opened on it does not freeze the stretch half way: the few seconds finish, then it turns to the player.
     * Nor the yawn beside the bed: it finishes and hops in, as a villager already in bed sleeps on under a screen.
     */
    @Override
    public boolean carriesOnWithScreenOpen() {
        return getUp != null || getIn != null;
    }

    // -------------------------------------------------------------------------
    // Getting into bed
    // -------------------------------------------------------------------------

    /**
     * Getting ready beside its bed or landing in it (bed plan round 6). Getting ready it is still awake; landing
     * it already is asleep in its bed ({@link #isResting()}).
     */
    public boolean isGettingIn() {
        return getIn != null;
    }

    /**
     * Arrived beside its bed, or back at it after a fright: into it. The claim comes first, as it always did.
     * Then, where it fits, the moves of getting in:
     * <ul>
     *   <li>standing on the floor on a tile right beside the bed: it gets ready first ({@link GetIn#READY}), then
     *       hops in ({@link GetIn#IN});</li>
     *   <li>back after something knocked it out of bed tonight: no getting ready, straight in with the hop;</li>
     *   <li>a bed with a block right above it (only the flat ways to lie fit there, no sitting up in
     *       it: tools/bed/CONTRACT.md, 8), and a villager that is not on such a tile (lying down is allowed from a
     *       corner tile, a tile further off and a step higher or lower: {@link #isAlreadyAtBed}): the plain
     *       lie-down there always was.</li>
     * </ul>
     * The Mayor at its Town Hall bed gets ready and hops in like anybody else since 12-24 (until then the plain
     * lie-down, with no reason found for it: nothing in MayorAi needs it asleep the tick it reaches the bed; MayorAi
     * leaves it alone under an open screen while it gets ready). It still always lies on its back
     * ({@link #bedSleepState}), does not yawn on the way and is not startled at night.
     */
    private void startSleepingInAssignedBed(Context ctx) {
        // The walk is over: a yawn still showing ends here (the getting-ready move blends in over it).
        endYawn(ctx);
        if (!claimBed(ctx)) return;
        ctx.model().stopMoving();
        resetMove();
        BlockState bed = ctx.level().getBlockState(bedPos);
        if (!bed.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            lieDownInBed(ctx, false);
            return;
        }

        // A bed's facing points from its foot to its pillow.
        Direction toPillow = bed.getValue(BlockStateProperties.HORIZONTAL_FACING);
        float toFoot = toPillow.getOpposite().toYRot();
        BlockPos at = ctx.npc().blockPosition();
        int[] step = stepToBed(ctx, toPillow);
        // Over the edge of the bed, from any tile beside it but the one past the pillow.
        BedEdge edge = step == null ? null : BedEdge.at(bedPos.getX(), bedPos.getZ(),
                toPillow.getStepX(), toPillow.getStepZ(), at.getX(), at.getZ());
        // A guard puts its shield and sword down first of all; when that is done it comes back here and has a place for them.
        if (step != null && startPuttingDown(ctx, step, toPillow)) return;
        // Then its armor comes off; when that is done it comes back here with nothing left to take off.
        if (step != null && startUndressing(ctx, step)) return;
        // A block right above the bed: no sitting up in there. In over a long side it slides in flat (a child crawls
        // in); from anywhere else it lies down at once.
        getInLow = !BedRoom.hasHeadroom(ctx.level(), bedPos);
        if (getInLow && (edge == null || !edge.low())) {
            cameOver = null;
            ctx.brain().diary().log(String.format("%s SLEEP lying down at once in bed %s: a block right above it",
                    VillagerDiary.ts(ctx.level()), bedPos.toShortString()));
            lieDownInBed(ctx, false);
            return;
        }
        cameOver = edge;
        if (knockedOutCount > 0) {
            ctx.brain().diary().log(String.format("%s SLEEP back into bed %s after a fright: no getting ready, %s",
                    VillagerDiary.ts(ctx.level()), bedPos.toShortString(),
                    edge != null ? "over the edge " + edge : BedMoves.IN + " ticks landing"));
            if (edge != null) {
                getInToBed = BedMoves.yawOfStep(step[0], step[1]);
                getInToFoot = toFoot;
                getInEdge = edge;
                observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
                startOverEdge(ctx);
                return;
            }
            faceFootEnd(ctx, toFoot);
            lieDownInBed(ctx, true);
            return;
        }
        if (step == null) {
            ctx.brain().diary().log(String.format(
                    "%s SLEEP lying down at once in bed %s: not on the floor right beside it (at %s, feet %.2f, on the ground %s)",
                    VillagerDiary.ts(ctx.level()), bedPos.toShortString(), at.toShortString(), ctx.npc().getY(),
                    ctx.npc().onGround()));
            lieDownInBed(ctx, false);
            return;
        }
        startGettingReady(ctx, step, toFoot, edge, BedMoves.tile(bedPos.getX(), bedPos.getZ(),
                toPillow.getStepX(), toPillow.getStepZ(), at.getX(), at.getZ()));
    }

    /** Awake beside its bed, in one of the moves of getting in. */
    private boolean isBesideBedGettingIn() {
        return getIn == GetIn.PUTTING_DOWN || getIn == GetIn.UNDRESSING || getIn == GetIn.READY || getIn == GetIn.ON;
    }

    /** Beside its claimed bed, turned to it: the first piece of armor comes off. False: it wears none that is still on. */
    private boolean startUndressing(Context ctx, int[] step) {
        if (!nextArmorMove(ctx, true)) return false;
        NpcEntity npc = ctx.npc();
        getIn = GetIn.UNDRESSING;
        getInToBed = BedMoves.yawOfStep(step[0], step[1]);
        observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
        holdGettingReady(ctx);
        npc.yRotO = getInToBed;
        npc.yBodyRotO = getInToBed;
        npc.yHeadRotO = getInToBed;
        ctx.brain().diary().log(String.format("%s SLEEP armor off beside bed %s first",
                VillagerDiary.ts(ctx.level()), bedPos.toShortString()));
        return true;
    }

    /** Turns its back to the bed, sits down on the edge, swings its legs up ({@link GetIn#ON}); it goes on looking at the bed as far as the game knows, the clip turns it. */
    private void startOverEdge(Context ctx) {
        getIn = GetIn.ON;
        getInReady = null;
        getInTicks = BedMoves.onTicks(ctx.npc().getProfession() == Profession.CHILD, getInLow);
        holdGettingReady(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.bedOn(getInEdge, getInLow));
    }

    /** The state it is in beside its bed, by its own count. */
    private VillagerAnimationState besideBedState(NpcEntity npc) {
        if (getIn == GetIn.UNDRESSING) return armorPiece == null ? null : VillagerAnimationState.armorMove(armorPiece, true);
        if (getIn == GetIn.PUTTING_DOWN) {
            BedsideGear.Spot spot = npc.bedsideSpot();
            return spot == null || spot.kind() == null ? null : VillagerAnimationState.gearMove(spot.kind(), true);
        }
        if (getIn == GetIn.ON) return getInEdge == null ? null : VillagerAnimationState.bedOn(getInEdge, getInLow);
        return getInReady == null ? null : VillagerAnimationState.bedReady(getInReady);
    }

    /**
     * Vanilla lets any number of sleepers into one bed; the claim is the only thing keeping a second villager out
     * of it. False: the bed is not this villager's to lie in, and it has gone to look for another place.
     */
    private boolean claimBed(Context ctx) {
        if (ctx.mgr().claimBedForSleep(ctx.model(), bedPos, false)) return true;
        giveUpBed(ctx, "its bed is someone else's or in no building");
        return false;
    }

    /**
     * The one step from the tile it stands on to the bed block that tile touches; null where it is not standing on
     * the floor on one of the six tiles that share a side with the bed (the foot tile, the two beside the foot
     * block, the two beside the pillow block, the one past the pillow: {@link BedMoves#tile}).
     */
    private int[] stepToBed(Context ctx, Direction toPillow) {
        NpcEntity npc = ctx.npc();
        if (!isStandingOffLadder(ctx) || Math.abs(npc.getY() - bedPos.getY()) > GET_IN_MAX_STEP) return null;
        BlockPos at = npc.blockPosition();
        return BedMoves.towardBed(bedPos.getX(), bedPos.getZ(), toPillow.getStepX(), toPillow.getStepZ(),
                at.getX(), at.getZ());
    }

    /**
     * Beside its bed, the bed claimed: it turns to the bed and gets ready, a weary or restless one the tired way.
     * How it feels is read here, once, as it always was when it lay down ({@link #sleepMood}).
     */
    private void startGettingReady(Context ctx, int[] step, float toFoot, BedEdge edge, BedMoves.Tile tile) {
        NpcEntity npc = ctx.npc();
        if (sleepMood == null) sleepMood = SleepStyle.mood(ctx.brain().needs().hunger, ctx.brain().needs().wellbeing);
        boolean weary = BedMoves.weary(npc.getHealth(), npc.getMaxHealth(), ctx.brain().needs().hunger);
        BedMoves.Ready ready = BedMoves.ready(weary, sleepMood);
        getIn = GetIn.READY;
        getInReady = ready;
        getInEdge = edge;
        getInTicks = edge != null ? ready.yawnTicks() : ready.standingTicks();
        getInToBed = BedMoves.yawOfStep(step[0], step[1]);
        getInToFoot = toFoot;
        // The claim just made is the one it sleeps under: a change from here on is a real one.
        observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
        holdGettingReady(ctx);
        // The tick before as well: it is turned to the bed outright, nothing on the server sees it turn.
        npc.yRotO = getInToBed;
        npc.yBodyRotO = getInToBed;
        npc.yHeadRotO = getInToBed;
        // After the caller's stopMoving, which leaves IDLE.
        npc.setAnimation(VillagerAnimationState.bedReady(ready));
        ctx.brain().diary().log(String.format(
                "%s SLEEP getting in: %s (%d ticks beside bed %s on its %s tile at %s, then %s)",
                VillagerDiary.ts(ctx.level()), ready, getInTicks, bedPos.toShortString(), tile,
                npc.blockPosition().toShortString(), edge != null
                        ? BedMoves.onTicks(npc.getProfession() == Profession.CHILD, getInLow) + (getInLow
                                ? " sliding in under the block over its edge " + edge
                                : " over its edge " + edge + " and " + BedMoves.LIE_BACK + " lying back")
                        : BedMoves.IN + " landing in it"));
    }

    private Status tickGettingReady(Context ctx) {
        NpcEntity npc = ctx.npc();
        // Its night ended while it stood there (the clock was moved, a player slept the night away, a night-shift
        // worker's shift began): up at once, as one still on its way to bed always was. Nothing to pay, it never lay.
        if (morningCame(ctx)
                || (untilNight && com.alex.test.village.villagers.guard.GuardShift.isShiftNight(ctx))) {
            // But one that was up in the night did lie: its rest is paid.
            if (outing != null) ctx.brain().onWokeAfterFullSleep();
            return upAndDress(ctx);
        }
        if (!isBedHead(ctx, bedPos)) {
            giveUpBed(ctx, "its bed was broken");
            return Status.RUNNING;
        }
        // Something else has its body (the move ran out while this activity stood still, another animation was
        // set over it): no hop out of a pose nobody sees. It lies down the plain way, as it always did.
        if (npc.getAnimation() != besideBedState(npc)) {
            clearGetIn();
            if (claimBed(ctx)) lieDownInBed(ctx, false);
            return Status.RUNNING;
        }
        if (getIn == GetIn.PUTTING_DOWN || getIn == GetIn.UNDRESSING) {
            holdGettingReady(ctx);
            if (getIn == GetIn.PUTTING_DOWN ? tickGearMove(ctx, true) : tickArmorMove(ctx, true)) return Status.RUNNING;
            // Both are down, or all of it is off: on with getting into bed, as one that has none.
            clearGetIn();
            startSleepingInAssignedBed(ctx);
            return Status.RUNNING;
        }
        if (--getInTicks > 0) {
            holdGettingReady(ctx);
            return Status.RUNNING;
        }
        // The yawn is over: in over the edge, still on its tile.
        if (getIn == GetIn.READY && getInEdge != null) {
            startOverEdge(ctx);
            return Status.RUNNING;
        }
        // The one tick it goes from standing beside the bed to lying in it, at the top of its hop, or sitting in the
        // bed already as far as anybody sees. The lying body,
        // its place in the bed and the move it lands with reach the clients together. The bed may have been taken
        // in the seconds it stood there: asked again, as lying down always asked.
        if (!claimBed(ctx)) return Status.RUNNING;
        faceFootEnd(ctx, getInToFoot);
        lieDownInBed(ctx, true);
        return Status.RUNNING;
    }

    /**
     * Getting ready: on its tile, facing the bed, and over the last ticks round to the way the foot end points
     * ({@link BedMoves#readyYaw}); no walking, nothing else to do. The clients draw the same turn by their own count
     * (NpcEntity.drawBedReadyTurn), a facing sent from here reaches them too late.
     */
    private void holdGettingReady(Context ctx) {
        NpcEntity npc = ctx.npc();
        npc.holdStillForAnimation();
        float yaw = getInEdge != null || getIn == GetIn.PUTTING_DOWN || getIn == GetIn.UNDRESSING ? getInToBed : BedMoves.readyYaw(getInToBed, getInToFoot, getInTicks);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
    }

    /** Turned the way the bed's foot end points, the tick before as well: the way the hop into the bed faces. */
    private static void faceFootEnd(Context ctx, float toFoot) {
        if (Float.isNaN(toFoot)) return;
        NpcEntity npc = ctx.npc();
        npc.setYRot(toFoot);
        npc.setYBodyRot(toFoot);
        npc.setYHeadRot(toFoot);
        npc.yRotO = toFoot;
        npc.yBodyRotO = toFoot;
        npc.yHeadRotO = toFoot;
    }

    /**
     * Into the bed in one tick: everything lying down always did but the claim, which the caller has made.
     * {@code move}: it lands with the move of getting in ({@link GetIn#IN}; one that got in over the edge sits there
     * already and lies back) and tonight's way to lie follows when
     * that is over. Under a block right above the bed there is no room for that move (it may have been put there
     * while the villager got ready): the way to lie at once, as before.
     */
    private void lieDownInBed(Context ctx, boolean move) {
        boolean sitsThere = getIn == GetIn.ON, slidIn = sitsThere && getInLow;
        ctx.model().stopMoving();
        resetMove();
        clearOuting(ctx);
        ctx.npc().startBedSleep(bedPos);
        armorOffInBed(ctx);
        // Which ways to lie fit this bed: asked once as it lies down. Not the same as in the bed it lay in before
        // tonight (it moved to another one): tonight's list of poses is made again.
        boolean low = !BedRoom.hasHeadroom(ctx.level(), bedPos);
        if (lowBed == null || lowBed != low) sleepNight = null;
        lowBed = low;
        // The first time in bed tonight only: not back in it after a fright.
        boolean bounce = move && sitsThere && !low && !ctx.brain().sleptInBedTonight() && BedMoves.bounces(
                ctx.npc().getProfession() == Profession.CHILD, sleepMood, BedRoom.hasRoomToBounce(ctx.level(), bedPos),
                ctx.model().npcId, EveningSchedule.dayIndex(ctx.level().getDayTime()));
        clearGetIn();
        clearScare();
        lying.clear();
        if (move && slidIn) {
            // Flat on its back already, eyes shut: that way to lie first, with no blend, then tonight's.
            sleeping = true;
            getIn = GetIn.IN;
            getInTicks = BedMoves.SLID_IN;
            ctx.npc().setAnimation(VillagerAnimationState.bedSleep(SleepStyle.Pose.BACK));
        } else if (move && !low) {
            sleeping = true;
            getIn = GetIn.IN;
            bouncing = bounce;
            getInTicks = bounce ? BedMoves.BOUNCE : sitsThere ? BedMoves.LIE_BACK : BedMoves.IN;
            // After stopMoving, which leaves IDLE. Tonight's way to lie is not asked for until the move is over.
            ctx.npc().setAnimation(bounce ? VillagerAnimationState.BED_BOUNCE
                    : sitsThere ? VillagerAnimationState.BED_LIE_BACK : VillagerAnimationState.BED_IN);
            if (bounce) ctx.brain().diary().log(String.format("%s SLEEP bouncing on the bed first, %d ticks",
                    VillagerDiary.ts(ctx.level()), getInTicks));
        } else {
            resumeBedSleep(ctx);
        }
        ctx.brain().markSleptInBedTonight();
        ctx.brain().remember(MemoryTopic.GOOD_REST, ctx.level());
    }

    /** Lying in its own bed a guard has no armor on, however it got in there (no room to undress, a reload); it lies beside the bed. */
    private void armorOffInBed(Context ctx) {
        if (ctx.npc().armorWorn() != 0) ctx.npc().setArmorOff(ArmorDressing.ALL);
        bedsideInBed(ctx);
    }

    /** Nothing of getting into bed is left. */
    private void clearGetIn() {
        getIn = null;
        armorPiece = null;
        armorTicks = 0;
        gearTicks = 0;
        getInTicks = 0;
        bouncing = false;
        getInReady = null;
        getInToBed = Float.NaN;
        getInToFoot = Float.NaN;
        getInEdge = null;
    }

    /** Getting into bed is cut short where it stands: its getting-ready move, if it still shows, ends too. */
    private void dropGetIn(Context ctx) {
        if (isBesideBedGettingIn() && (ctx.npc().getAnimation().isBedReady() || ctx.npc().getAnimation().isBedOn()
                || ctx.npc().getAnimation().isBedsideMove())) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
        faceBedAgain(ctx);
        clearGetIn();
    }

    /** Cut short in the last ticks of getting ready, part way round to the hop: it looks at its bed again, not some way in between. */
    private void faceBedAgain(Context ctx) {
        if (!isBesideBedGettingIn() || Float.isNaN(getInToBed)) return;
        NpcEntity npc = ctx.npc();
        npc.setYRot(getInToBed);
        npc.setYBodyRot(getInToBed);
        npc.setYHeadRot(getInToBed);
    }

    // -------------------------------------------------------------------------
    // The yawn on the walk to bed
    // -------------------------------------------------------------------------

    /**
     * A yawn or two on the walk to its bed (bed plan round 7), each tick of that walk: for a villager on its way to
     * its own bed for its bedtime or its day rest. Not the Mayor, not one sent home for another reason, not one
     * walking back after a fright. This only READS the walk (is there one, how much of its route is left) and how
     * the body moves; the walk, its route and its speed are never touched. The clients are told once per yawn
     * (NpcEntity.startYawn) and count its ticks themselves; it is cut short only where the upper body has other
     * things to do. A walk that stops lets it finish over the stand; at the bed the getting-ready move takes it over.
     */
    private void tickYawn(Context ctx) {
        if (!(untilMorning || untilNight) || restrictedTownHall != null || knockedOutCount > 0) return;
        NpcEntity npc = ctx.npc();
        // Running, on a ladder, in water: no yawn begins, and one under way ends.
        boolean plain = !npc.isRunning() && !npc.isOnLadderLeg() && !npc.isInWaterOrBubble();
        long now = ctx.level().getGameTime();
        com.alex.test.village.MoveToCommand walk = ctx.model().activeMove();
        if (walk != null && plain) yawnWalked++;
        if (now < yawnUntil) {
            if (!plain) endYawn(ctx);
            return;
        }
        if (walk == null || !plain || yawnsBegun >= 2) return;
        if (yawnPlan == null) {
            yawnPlan = YawnWalk.plan(ctx.model().npcId, EveningSchedule.dayIndex(ctx.level().getDayTime()),
                    BedMoves.weary(npc.getHealth(), npc.getMaxHealth(), ctx.brain().needs().hunger));
        }
        if (!YawnWalk.due(yawnPlan, yawnsBegun, yawnWalked, yawnFirstAt)) return;
        // Its upper body is free (the state is the walk's), its feet are on the ground, no door to get through first.
        if (npc.getAnimation() != VillagerAnimationState.IDLE || !npc.onGround() || doorBeside(ctx)) return;
        double left = blocksLeft(npc, walk);
        if (!YawnWalk.roomLeft(left)) {
            // Too near its bed for a whole yawn, and it only gets nearer: none, or no more, on this walk.
            yawnsBegun = 2;
            return;
        }
        yawnsBegun++;
        if (yawnsBegun == 1) yawnFirstAt = yawnWalked;
        yawnUntil = now + YawnWalk.serverTicks();
        npc.startYawn();
        ctx.brain().diary().log(String.format("%s SLEEP yawns on the walk to bed %s (yawn %d of %d, after %d ticks of walking, %.0f blocks to go)",
                VillagerDiary.ts(ctx.level()), bedPos.toShortString(), yawnsBegun, yawnPlan.twice() ? 2 : 1,
                yawnWalked, left));
    }

    /** A yawn that may still show is over: the clients are told, unless none of them can still be showing one. */
    private void endYawn(Context ctx) {
        yawnUntil = 0L;
        ctx.npc().endYawn();
    }

    /** How much of its route is still ahead of it, in blocks; NaN where that cannot be told. Read only. */
    private static double blocksLeft(NpcEntity npc, com.alex.test.village.MoveToCommand walk) {
        List<BlockPos> cells = walk.waypoints();
        int next = walk.currentWaypointIndex();
        if (cells == null || next < 0 || next >= cells.size()) return Double.NaN;
        BlockPos to = cells.get(next);
        double total = Math.sqrt(npc.distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5));
        // Counted only as far as it matters: a long route is not walked to its end here.
        double enough = YawnWalk.WALK_LEFT * YawnWalk.BLOCKS_A_TICK * 2;
        for (int i = next + 1; i < cells.size() && total < enough; i++) {
            total += Math.sqrt(cells.get(i - 1).distSqr(cells.get(i)));
        }
        return total;
    }

    /** A door or a gate in or right beside the two cells it stands in: it has that to get through first. Read only. */
    private static boolean doorBeside(Context ctx) {
        BlockPos feet = ctx.npc().blockPosition();
        for (int up = 0; up <= 1; up++) {
            BlockPos at = feet.above(up);
            if (isDoorOrGate(ctx, at)) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (isDoorOrGate(ctx, at.relative(side))) return true;
            }
        }
        return false;
    }

    private static boolean isDoorOrGate(Context ctx, BlockPos pos) {
        BlockState state = ctx.level().getBlockState(pos);
        return state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                || state.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock;
    }

    // -------------------------------------------------------------------------
    // Startled in its bed
    // -------------------------------------------------------------------------

    /**
     * Asleep in its bed, each tick (bed plan round 10): startled without leaving the bed. Thunder near, the bell or
     * a shout: after a few ticks of its own it sits bolt upright (BED_JOLT), looks around, lies back down
     * (BED_LIE_BACK) and sleeps on in tonight's way to lie. The server counts the ticks whether or not the clients
     * have the clips (without them the sleeper just lies on).
     *
     * @return true while it sits upright or lies back down: the pose refresh would put a way to lie in the move's place
     */
    private boolean tickScare(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (scare == null) {
            listenForScare(ctx);
            return scare == Scare.UPRIGHT;
        }
        switch (scare) {
            case WAITING -> {
                if (--scareTicks > 0) return false;
                // Its turn. No longer lying asleep there with room to sit up (a block was put above the bed): not now.
                if (!mayBeStartled(ctx)) {
                    clearScare();
                    return false;
                }
                sitUpStartled(ctx);
                return true;
            }
            case UPRIGHT -> {
                // Something else has its body (another animation was set over the move): back to its way to lie.
                if (npc.getAnimation() != VillagerAnimationState.BED_JOLT) return endScare(ctx);
                scareSince++;
                if (--scareTicks > 0) return true;
                // Cut on the upright pose the look around keeps to; lying back down joins it there (BedMoves.JOIN).
                scare = Scare.LYING_BACK;
                scareTicks = NightScare.lieBackTicks();
                npc.setAnimation(VillagerAnimationState.BED_LIE_BACK);
                return true;
            }
            case LYING_BACK -> {
                if (npc.getAnimation() != VillagerAnimationState.BED_LIE_BACK) return endScare(ctx);
                if (--scareTicks > 0) return true;
                lying.cameFromBack(ctx.level().getGameTime());
                return endScare(ctx);
            }
            case DREAM -> {
                if (npc.getAnimation() != VillagerAnimationState.BED_KID_DREAM) return endScare(ctx);
                if (--scareTicks > 0) return true;
                lying.cameFromBack(ctx.level().getGameTime());
                return endScare(ctx);
            }
        }
        return false;
    }

    /** Asleep and undisturbed: was there thunder near, did the bell begin to ring, was a shout heard? */
    private void listenForScare(Context ctx) {
        if (restrictedTownHall != null) return;
        long now = ctx.level().getGameTime();
        // Only what happened just now: a strike while it was landing in its bed is not answered seconds later.
        boolean thunder = thunderAt != 0L && now - thunderAt <= 2;
        boolean shout = shoutAt != 0L && now - shoutAt <= 2;
        thunderAt = 0L;
        shoutAt = 0L;
        // The bell: the tick the village's alarm comes on (a look-up; this tick's override check asked it already).
        boolean alarmed = com.alex.test.village.villagers.guard.behavior.GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level());
        boolean rang = alarmWasOn != null && !alarmWasOn && alarmed;
        alarmWasOn = alarmed;
        if (!thunder && !shout && !rang) return;
        if (!mayBeStartled(ctx)) return;
        java.util.UUID id = ctx.model().npcId;
        if (rang || shout) {
            if (NightScare.alarmJolts(id, now)) startScare(ctx, NightScare.alarmDelay(id), rang ? "the bell" : "a shout");
        } else if (NightScare.thunderJolts(id, sleepNightOf)) {
            startScare(ctx, NightScare.thunderDelay(id), "thunder");
        }
    }

    /**
     * Whether it can sit up in its bed now: asleep there in one of the ways to lie (not getting in, not waking, not
     * sitting up already), with room above the bed to sit up in (tools/bed/CONTRACT.md, 8), and not the Mayor.
     */
    private boolean mayBeStartled(Context ctx) {
        return sleeping && getIn == null && getUp == null && restrictedTownHall == null
                && (scare == null || scare == Scare.WAITING)
                && ctx.npc().isSleeping() && ctx.npc().getAnimation().isBedSleep()
                && !Boolean.TRUE.equals(lowBed) && BedRoom.hasHeadroom(ctx.level(), bedPos);
    }

    private void startScare(Context ctx, int delay, String by) {
        ctx.brain().diary().log(String.format(
                "%s SLEEP startled in bed %s by %s: sits up in %d ticks, %d ticks upright, %d lying back down, sleeps on",
                VillagerDiary.ts(ctx.level()), bedPos.toShortString(), by, delay, NightScare.uprightTicks(),
                NightScare.lieBackTicks()));
        if (delay <= 0) {
            sitUpStartled(ctx);
            return;
        }
        scare = Scare.WAITING;
        scareTicks = delay;
    }

    /** Bolt upright in its bed, from this tick. */
    private void sitUpStartled(Context ctx) {
        scare = Scare.UPRIGHT;
        scareTicks = NightScare.uprightTicks();
        scareSince = 0;
        ctx.npc().setAnimation(VillagerAnimationState.BED_JOLT);
    }

    /** The move is over, or something else has its body: tonight's way to lie again (the clients turn over into it). */
    private boolean endScare(Context ctx) {
        clearScare();
        resumeBedSleep(ctx);
        return true;
    }

    /** Nothing of being startled is left. Listening starts afresh: an alarm that is on already is not a new one. */
    private void clearScare() {
        scare = null;
        scareTicks = 0;
        scareSince = 0;
        alarmWasOn = null;
    }

    /**
     * Asked by the alarm for a defender it is about to call out (GuardAlertSystem.hasEmergencyForGuard; bed plan
     * round 10): asleep in its bed it sits bolt upright first, and for those ticks the alarm waits (true). After
     * them it is stood up and sent out exactly as it always was. The first ask starts it; asking again changes
     * nothing (the ticks are counted by this activity's own tick, and the brain asks several times a tick). No wait
     * where it cannot sit up (a block right above the bed, getting in, waking), was startled by a bell moments
     * ago, or is lying back down: out at once. A mob that is its to fight and a hit never wait on this.
     */
    public boolean sitsUpBeforeAnswering(Context ctx) {
        if (scare == Scare.UPRIGHT) return scareSince < NightScare.alarmUpTicks();
        if (scare == Scare.LYING_BACK || scare == Scare.DREAM || !mayBeStartled(ctx)) return false;
        // Startled a moment ago and still waiting its few ticks (thunder, or this very bell): called out, it sits up now.
        if (scare != Scare.WAITING
                && !NightScare.alarmJolts(ctx.model().npcId, ctx.level().getGameTime())) return false;
        ctx.brain().diary().log(String.format("%s SLEEP called out of bed %s by the alarm: sits up first, %d ticks",
                VillagerDiary.ts(ctx.level()), bedPos.toShortString(), NightScare.alarmUpTicks()));
        sitUpStartled(ctx);
        return true;
    }

    /** A villager near shouted that raiders are here (RaidShout): asleep in its bed it stays there, as before, and starts up. */
    public void heardShout(long gameTime) {
        if (sleeping) shoutAt = gameTime;
    }

    /**
     * Lightning struck at {@code at} (VillageManagerRegistry's entity hook: a strike is rare and nothing is scanned
     * for it). The village's sleepers within reach are told; each looks at it on its own next tick asleep
     * ({@link #listenForScare}).
     */
    public static void lightningStruck(com.alex.test.village.VillageManager mgr, BlockPos at, long gameTime) {
        for (VillagerModel model : mgr.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || !npc.isSleeping() || model.brain() == null) continue;
            if (!(model.brain().currentActivity() instanceof GoHomeActivity home) || !home.sleeping) continue;
            if (NightScare.near(npc.getX() - (at.getX() + 0.5), npc.getZ() - (at.getZ() + 0.5))) home.thunderAt = gameTime;
        }
    }

    // -------------------------------------------------------------------------

    /**
     * True once a night's sleep is over. A villager that turned in before
     * nightfall is still in its evening, not its morning: reading "not night"
     * as morning ended its bedtime on the first tick, and the brain started a
     * new one every tick, leaving it frozen where it stood until dark.
     */
    private boolean morningCame(Context ctx) {
        if (!untilMorning) return false;
        boolean night = VillagerBrain.isNight(ctx);
        if (earlyBedtimeAt != Long.MIN_VALUE) {
            if (!night && ctx.level().getGameTime() - earlyBedtimeAt < WAIT_FOR_NIGHT_MAX_TICKS
                    && WakeTimes.sameDay(earlyBedtimeDayTime, ctx.level().getDayTime())) return false;
            earlyBedtimeAt = Long.MIN_VALUE;
        }
        return !night;
    }

    @Override
    public void stop(Context ctx) {
        stopRoam(ctx);
        wakeUp(ctx);
        ctx.model().stopMoving();
    }

    @Override
    public String name() { return (untilMorning || untilNight) ? "sleep" : "go_home"; }

    /** The daytime rest of a night-shift worker ({@link #untilNight()}), not a night's sleep. */
    public boolean isDaytimeRest() {
        return untilNight;
    }

    /** A claimed destination alone is not rest; the villager must be in its sleep pose. */
    public boolean isResting() {
        return sleeping || sleepPhase == SleepPhase.SLEEPING || outing != null;
    }

    /**
     * Asleep outside against a wall: resting, but not indoors, so the bell
     * and raid shouts still send it in (VillagerBrain's override checks).
     */
    public boolean isRestingOutside() {
        return outdoorBack != null && sleepPhase == SleepPhase.SLEEPING;
    }

    /**
     * Housing changes wait for a seated rest and its transition animations to finish, and for getting out of bed.
     * And for getting into it: beside its claimed bed, getting ready, it counts as in it (the few seconds end in the
     * bed or in {@link #wakeUp}; were this a yes, the brain would also write "out of bed without waking" for it).
     */
    public boolean canTransferHome() {
        return !sleeping && sleepPhase == null && getUp == null && getIn == null && outing == null;
    }

    /** Capacity migration is the exception to deferring a sleeping resident's transfer. */
    public void onBedClaimRevoked(Context ctx) {
        stopRoam(ctx);
        wakeUp(ctx);
        ctx.model().stopMoving();
        resetMove();
        bedPos = null;
        walkTarget = null;
        observedClaim = null;
        noSpotRetryTicks = NO_SPOT_RETRY_TICKS;
    }

    /**
     * {@code gone} was just removed (VillageManager.onBuildingRemoved; once per
     * removal, never polled). A bed in it: up and look elsewhere now. A hall
     * spot in it: sit up first, then look; on the way there, pick again.
     */
    public void onBuildingRemoved(Context ctx, Building gone) {
        if (restrictedTownHall != null) return;
        // Getting up already: it goes on (the bed block itself is still there; were it broken, Minecraft stands
        // the villager up and tickGettingUp ends). Giving the bed up here would send it looking for a place to sleep.
        if (getUp != null) return;
        if (bedPos != null) {
            if (ctx.mgr().isBedIn(gone, bedPos)) giveUpBed(ctx, "its home was removed");
            return;
        }
        if (!(gone instanceof TownHallBuilding) || walkTarget == null
                || !gone.getNavMeshBlocks().contains(walkTarget)) return;
        if (sleepPhase == SleepPhase.SITTING_DOWN || sleepPhase == SleepPhase.SLEEPING) {
            hallRemoved = true;
            sleepPhase = SleepPhase.SITTING_UP;
            phaseTimer = 0;
            ctx.npc().setAnimation(sitUpState());
        } else if (sleepPhase == null) {
            ctx.model().stopMoving();
            ctx.model().setReservedSleepSpot(null);
            resetMove();
            walkTarget = null;
            findPlaceToSleep(ctx, "the Town Hall was removed");
        }
    }

    /** True while the villager has neither a bed nor a town-hall spot to sleep in. */
    public boolean hasNowhereToSleep() {
        return searched && bedPos == null && walkTarget == null && sleepPhase == null;
    }

    // -------------------------------------------------------------------------
    // Nowhere to sleep
    // -------------------------------------------------------------------------

    private void tickRoam(Context ctx) {
        if (roamPauseTicks > 0) {
            roamPauseTicks--;
            ctx.model().stopMoving();
            return;
        }
        if (roam == null) roam = new WanderActivity();
        Status s = roam.tickOuter(ctx);
        if (s == Status.RUNNING) return;
        roam.stop(ctx);
        roam = null;
        // A failed wander usually means no goal could be picked; back off
        // instead of rescanning the nav graph every tick.
        if (s == Status.FAILED) roamPauseTicks = ROAM_FAIL_PAUSE_TICKS;
    }

    private void stopRoam(Context ctx) {
        if (roam == null) return;
        roam.stop(ctx);
        roam = null;
    }

    /**
     * The Mayor's night with no bed and no free hall spot: inside its hall it
     * stands still until the retry finds one; outside, it walks to the nearest
     * hall tile, once per retry so a failed walk is not re-planned every tick.
     */
    private void tickWaitInHall(Context ctx) {
        if (hallWalkTried || ctx.model().isMoving()) return;
        Building hall = liveRestrictedHall(ctx);
        NavGraph graph = ctx.mgr().getGraph();
        if (hall == null || graph == null || hall.isInRoom(ctx.npc().blockPosition())) return;
        hallWalkTried = true;
        BlockPos current = ctx.npc().blockPosition();
        BlockPos nearest = null;
        long nearestDistance = Long.MAX_VALUE;
        for (BlockPos tile : hall.getNavMeshBlocks()) {
            if (!isSleepableTile(ctx, graph, tile)) continue;
            long dx = tile.getX() - current.getX();
            long dy = tile.getY() - current.getY();
            long dz = tile.getZ() - current.getZ();
            long distance = dx * dx + dz * dz + 4 * dy * dy;
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = tile;
            }
        }
        if (nearest != null) ctx.model().requestMoveTo(graph, nearest, VillagerModel.WALK_SPEED);
    }

    /** The registered, valid hall {@link #restrictedTownHall} stands for now (a rescan may replace it), or null. */
    private Building liveRestrictedHall(Context ctx) {
        for (Building b : ctx.mgr().getBuildings()) {
            if (b instanceof TownHallBuilding && b.isValid()
                    && b.getItemFrameId().equals(restrictedTownHall.getItemFrameId())) return b;
        }
        return null;
    }

    /**
     * Retry what {@link #start} did: a bed that has come free, then a wall spot
     * outside (the Mayor: a hall spot). Returns true once there is somewhere to walk to.
     */
    private boolean findPlaceToSleep(Context ctx, String whyNoBed) {
        BlockPos bed = restrictedTownHall != null
                ? ctx.mgr().requestBedInTownHall(ctx.model(), restrictedTownHall)
                : ctx.mgr().requestBedFor(ctx.model());
        observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
        if (bed != null) {
            BlockPos target = ctx.mgr().reachableBedWalkTarget(ctx.model(), bed);
            if (target != null) {
                bedPos = bed;
                walkTarget = target;
                bedWalkRetries = 0;
                return true;
            }
            ctx.mgr().releaseTemporaryBedFor(ctx.model().npcId);
        }
        walkTarget = pickSleepSpot(ctx);
        noteHallFallback(ctx, whyNoBed);
        return walkTarget != null;
    }

    /**
     * A bed this villager, bound for or asleep in the Town Hall, can now
     * claim and walk to: {bed, tile beside it}, or null. Not for the Mayor,
     * whose hall spot is the fallback for its own Town Hall bed.
     */
    private BlockPos[] findBedFromHall(Context ctx) {
        if (restrictedTownHall != null || bedsFromHall >= MAX_BEDS_FROM_HALL) return null;
        BlockPos bed = ctx.mgr().requestBedFor(ctx.model());
        observedClaim = ctx.mgr().bedClaimOf(ctx.model().npcId);
        if (bed == null) return null;
        BlockPos target = ctx.mgr().reachableBedWalkTarget(ctx.model(), bed);
        if (target == null) return null;
        bedsFromHall++;
        LOGGER.info("[Beds] {} found bed {} after all; leaving its wall spot for it.",
                villagerLabel(ctx), bed.toShortString());
        return new BlockPos[]{bed, target};
    }

    /** Switches from the hall to {bed, tile beside it}; tickWithBed takes over next tick. */
    private void goToBed(BlockPos[] found) {
        bedPos = found[0];
        walkTarget = found[1];
        wallSleepDir = null;
        bedWalkRetries = 0;
        resetMove();
    }

    /**
     * Logs, once a night, why this villager is not sleeping in a bed, with
     * every house and bed and what ruled it out. Filter the log for "[Beds]",
     * e.g. {@code /villager debug console on info [Beds]}.
     */
    private void noteHallFallback(Context ctx, String why) {
        if (restrictedTownHall != null || hallFallbackLogged || bedPos != null) return;
        hallFallbackLogged = true;
        StringBuilder msg = new StringBuilder("[Beds] ").append(villagerLabel(ctx))
                .append(" has no bed tonight: ").append(why).append("; ")
                .append(walkTarget != null ? "sleeping outside against a wall at " + walkTarget.toShortString()
                        : "no free wall spot, roaming")
                .append(". Village has a free bed: ").append(ctx.mgr().hasFreeBed()).append('.');
        for (String line : ctx.mgr().explainNoBed(ctx.model())) {
            msg.append("\n[Beds]   ").append(line);
        }
        LOGGER.info(msg.toString());
    }

    private static String villagerLabel(Context ctx) {
        return ctx.npc().getName().getString() + " (" + ctx.model().npcId.toString().substring(0, 8) + ")";
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void startSittingDown(Context ctx) {
        ctx.model().stopMoving();
        ctx.npc().holdStillForAnimation();
        sleepPhase = SleepPhase.SITTING_DOWN;
        phaseTimer = 0;

        // A full block behind a flat tile: sit with the back to it, knees up
        // (read now, not at the pick: the walk here takes a while). Outside,
        // the spot's own wall, checked on arrival; the ground there need not be
        // level all round, only the tile itself (WallSleepSpots).
        Direction backDir = outdoorBack != null && walkTarget != null
                && WallSleepSpots.isLeanWall(ctx.level(), walkTarget.relative(outdoorBack)) ? outdoorBack
                : walkTarget != null && isFlatFloor(ctx.mgr().getGraph(), walkTarget)
                ? findWallBackDir(ctx, walkTarget) : null;
        wallSeat = backDir != null
                ? new Vec3(walkTarget.getX() + 0.5, ctx.npc().getY(), walkTarget.getZ() + 0.5) : null;

        // Re-check wall direction at arrival position (villager may not be exactly
        // on the chosen nav tile) and compute facing-away yaw.
        Direction wallDir = backDir != null ? backDir
                : (wallSleepDir != null)
                ? wallSleepDir
                : findWallDir(ctx, ctx.npc().blockPosition());

        if (wallDir != null) {
            Vec3 away = Vec3.atLowerCornerOf(wallDir.getOpposite().getNormal());
            sleepYaw = (float) Math.toDegrees(Math.atan2(-away.x, away.z));
        } else {
            sleepYaw = ctx.npc().getYRot();
        }
        wallCheckTimer = 0;
        wallGone = false;
        holdFacing(ctx);
        ctx.npc().setAnimation(wallSeat != null ? VillagerAnimationState.WALL_SITDOWN : VillagerAnimationState.SITDOWN);
    }

    /**
     * Re-applies the sleep yaw each tick to prevent look-control from overriding it,
     * and keeps a wall sleeper on its tile middle (arrival allows 0.4 off it, and a
     * push moves it): the clip puts the back on the wall only from there.
     */
    private void holdFacing(Context ctx) {
        ctx.npc().setYRot(sleepYaw);
        ctx.npc().setYHeadRot(sleepYaw);
        if (wallSeat != null) {
            double dx = ctx.npc().getX() - wallSeat.x, dz = ctx.npc().getZ() - wallSeat.z;
            if (dx * dx + dz * dz > 1.0E-4) ctx.npc().setPos(wallSeat.x, ctx.npc().getY(), wallSeat.z);
        }
    }

    /** The sleeping loop for the chain this villager sat down with. */
    private VillagerAnimationState sleepState() {
        return wallSeat != null ? VillagerAnimationState.WALL_SLEEP : VillagerAnimationState.SLEEP_SITTING_DOWN;
    }

    /** The stand-up for the chain this villager sat down with. */
    private VillagerAnimationState sitUpState() {
        return wallSeat != null ? VillagerAnimationState.WALL_SITUP : VillagerAnimationState.SITUP;
    }

    /** Up, and whatever it had off of its armor is on again at once (the alarm, a hit, the end of its night). */
    private void wakeUp(Context ctx) {
        stepOutOfBed(ctx);
        ctx.npc().armorBackOn();
    }

    /** {@link #wakeUp} for one whose armor stays off for now: up in the night, or about to put it on. */
    private void stepOutOfBed(Context ctx) {
        clearOuting(ctx);
        ctx.model().setReservedSleepSpot(null);
        if (ctx.npc().isSleeping()) ctx.npc().stopSleeping();
        // Always reset — GeckoLib applies a horizontal rotation for Pose.SLEEPING
        // regardless of the active animation, so any path that skips this would
        // leave the villager gliding along the ground after waking.
        ctx.npc().setPose(Pose.STANDING);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        sleeping   = false;
        sleepPhase = null;
        wallSeat   = null;
        getUp      = null;
        getUpYaw   = Float.NaN;
        // Getting ready beside the bed, or landing in it: over too (the pose and the state are plain again above).
        faceBedAgain(ctx);
        clearGetIn();
        // Startled upright in the bed, or a yawn on the way to it: nothing of either is left.
        clearScare();
        lying.clear();
        endYawn(ctx);
    }

    /** This bed cannot be used tonight ({@code why}): get up and look for another bed or a hall spot. */
    private void giveUpBed(Context ctx, String why) {
        clearOuting(ctx);
        getOutOfBed(ctx);
        // Getting ready beside it: that ends here, standing plainly. (Landing in it: stood up by the line above.)
        dropGetIn(ctx);
        ctx.npc().armorBackOn();
        clearScare();
        lying.clear();
        sleeping = false;
        claimCheckTimer = 0;
        startledTicks = 0;
        bedPos = null;
        walkTarget = null;
        ctx.model().stopMoving();
        resetMove();
        findPlaceToSleep(ctx, why);
    }

    /**
     * Something stood this villager up out of its bed. Vanilla wakes any
     * sleeper that takes damage and puts it on its feet beside the bed; this
     * activity still thought it was lying down, so it stood there "asleep"
     * until morning. It now waits a moment and lies back down, or, knocked
     * out too often tonight, sleeps somewhere else. A monster's hit needs
     * nothing here: the brain's fight or flee reaction takes over.
     */
    private void knockedOutOfBed(Context ctx) {
        sleeping = false;
        claimCheckTimer = 0;
        // Knocked out while it was still landing in the bed: that move is over with the sleep.
        clearGetIn();
        // The same for one that sat startled in it (a hit, the bed broken under it).
        clearScare();
        lying.clear();
        ctx.model().stopMoving();
        resetMove();
        ctx.npc().setPose(Pose.STANDING);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        DamageSource hit = ctx.npc().getLastDamageSource();
        String why = hit == null ? "not hurt"
                : "hurt: " + hit.getMsgId()
                  + (hit.getEntity() != null ? " by " + hit.getEntity().getName().getString() : "");
        boolean tryAgain = ++knockedOutCount <= MAX_BED_RETURNS;
        ctx.brain().diary().log(String.format("%s SLEEP knocked out of bed %s (%s), %s",
                VillagerDiary.ts(ctx.level()), bedPos.toShortString(), why,
                tryAgain ? "lying back down soon" : "sleeping elsewhere tonight"));
        if (tryAgain) {
            startledTicks = STARTLED_TICKS;
        } else {
            sleepElsewhere(ctx);
        }
    }

    /** The startled pause is over: back into the same bed, walking to it first if need be. */
    private void returnToBed(Context ctx) {
        if (!isBedHead(ctx, bedPos)) {
            giveUpBed(ctx, "its bed was broken");
            return;
        }
        // A bed resumed after a reload never had a walk target.
        if (walkTarget == null) walkTarget = ctx.mgr().reachableBedWalkTarget(ctx.model(), bedPos);
        if (walkTarget == null) {
            sleepElsewhere(ctx);
        } else if (isAlreadyAtBed(ctx, bedPos, walkTarget) && getsInFromHere(ctx)) {
            startSleepingInAssignedBed(ctx);
        } else {
            resetMove();
        }
    }

    /**
     * Whether it stands right beside its bed, where the moves of getting in begin. A tile further off, or off its corner,
     * it takes the last step first; without that it stood there one moment and lay in the bed the next. Only asked before a
     * walk: where a walk has ended a step short it lies down from there, as ever.
     */
    private boolean getsInFromHere(Context ctx) {
        BlockState bed = ctx.level().getBlockState(bedPos);
        return !bed.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                || stepToBed(ctx, bed.getValue(BlockStateProperties.HORIZONTAL_FACING)) != null;
    }

    /** Tonight at a wall spot outside instead; the bed claim itself is kept. */
    private void sleepElsewhere(Context ctx) {
        clearOuting(ctx);
        ctx.npc().armorBackOn();
        bedPos = null;
        walkTarget = pickSleepSpot(ctx);
        resetMove();
    }

    /** Drops a vanilla sleep pose, if any, without touching the activity's own state. */
    private static void getOutOfBed(Context ctx) {
        if (!ctx.npc().isSleeping()) return;
        ctx.npc().stopSleeping();
        ctx.npc().setPose(Pose.STANDING);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    private void resumeBedSleep(Context ctx) {
        sleeping = true;
        armorOffInBed(ctx);
        // Stagger animation refresh across villagers using UUID hash so they
        // don't all breathe in sync.
        bedAnimPhase = Math.abs(ctx.npc().getNpcId().hashCode()) % SLEEP_ANIM_REFRESH;
        bedAnimTimer = bedAnimPhase;
        ctx.npc().setAnimation(bedSleepState(ctx));
    }

    /**
     * The way this villager lies in its bed right now. A villager goes through tonight's ways to lie by the time of
     * day ({@link SleepStyle#shownAt}), nothing saved: lying down late, coming back after a scare and a reload all
     * land in the way the night's timetable has for this moment, and asking again every {@link #SLEEP_ANIM_REFRESH}
     * ticks turns it over when the time has come. Between two ways that are far apart it goes over its left side, and
     * a clock that jumps turns nobody over ({@link SleepStyle.Lying}).
     * How often it turns is set by how it felt when it first lay down.
     * A bed with a block right above it gets the flat ways only ({@link #lowBed}). The Mayor always lies on its back.
     */
    private VillagerAnimationState bedSleepState(Context ctx) {
        if (restrictedTownHall != null) return VillagerAnimationState.SLEEP_LYING_DOWN;
        if (sleepMood == null) sleepMood = SleepStyle.mood(ctx.brain().needs().hunger, ctx.brain().needs().wellbeing);
        long dayTime = ctx.level().getDayTime();
        boolean dayRest = isDaytimeRest();
        // The night belongs to the evening it began on; a night-shift worker's rest runs from dawn to dusk instead.
        long nightOf = SleepStyle.nightDay(EveningSchedule.dayIndex(dayTime), dayTime, dayRest);
        // In its bed already when this activity began (a world just loaded): looked up here, once.
        if (lowBed == null) lowBed = !BedRoom.hasHeadroom(ctx.level(), bedPos);
        if (sleepNight == null || nightOf != sleepNightOf) {
            // Under a block right above the bed only back and sprawl (tools/bed/CONTRACT.md, 8).
            sleepNight = SleepStyle.night(ctx.model().npcId, nightOf, sleepMood, lowBed);
            sleepNightOf = nightOf;
        }
        return VillagerAnimationState.bedSleep(
                lying.look(sleepNight, dayTime, ctx.level().getGameTime(), dayRest, lowBed));
    }

    private boolean isAlreadyAtBed(Context ctx, BlockPos bedHead, BlockPos target) {
        if (!isBedHead(ctx, bedHead)) return false;
        if (!isStandingOffLadder(ctx)) return false;
        BlockPos npcPos = ctx.npc().blockPosition();
        if (sameOrAdjacentSameFloor(npcPos, target)) return true;
        for (BlockPos bedBlock : bedBlocks(ctx, bedHead)) {
            if (sameOrAdjacentSameFloor(npcPos, bedBlock)) return true;
        }
        return false;
    }

    private static boolean sameOrAdjacentSameFloor(BlockPos a, BlockPos b) {
        return a != null && b != null
                && Math.abs(a.getY() - b.getY()) <= 1
                && Math.abs(a.getX() - b.getX()) <= 1
                && Math.abs(a.getZ() - b.getZ()) <= 1;
    }

    private static List<BlockPos> bedBlocks(Context ctx, BlockPos headPos) {
        List<BlockPos> blocks = new ArrayList<>();
        blocks.add(headPos);
        Direction facing = ctx.level().getBlockState(headPos).getValue(BlockStateProperties.HORIZONTAL_FACING);
        blocks.add(headPos.relative(facing.getOpposite()));
        return blocks;
    }

    private static boolean isBedHead(Context ctx, BlockPos pos) {
        if (pos == null) return false;
        BlockState state = ctx.level().getBlockState(pos);
        return state.getBlock() instanceof BedBlock
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;
    }

    // -------------------------------------------------------------------------
    // Wall-preference spot picking
    // -------------------------------------------------------------------------

    /**
     * Where this villager sleeps tonight without a bed (user, 10-23): outside,
     * sitting against a building's outer wall ({@link WallSleepSpots}), never
     * on the Town Hall floor, rain or not. Null when no wall spot is free and
     * reachable: it strolls and asks again. The Mayor keeps its hall spot.
     */
    private BlockPos pickSleepSpot(Context ctx) {
        outdoorBack = null;
        if (restrictedTownHall != null) return pickHallSpot(ctx);
        ctx.model().setReservedSleepSpot(null);
        wallSleepDir = null;
        WallSleepSpots.Spot spot = WallSleepSpots.pick(ctx);
        if (spot == null) return null;
        outdoorBack = spot.back();
        ctx.model().setReservedSleepSpot(spot.tile());
        return spot.tile();
    }

    /**
     * Selects a sleep spot from the town-hall nav mesh (the Mayor only, since 10-23). Tiles with at least one
     * adjacent solid block (i.e. a wall to put their back against) are preferred
     * over open tiles; if none are available, falls back to any interior tile.
     * Tiles within 2 blocks of the door are always excluded so villagers don't
     * bunch up at the entrance.
     *
     * <p>Tiles are sorted into pools on cheap geometry alone, and the costly
     * checks -- is anyone sleeping there, can this villager walk there -- run
     * only on tiles drawn at random from the best pool, stopping at the first
     * that passes. Checking every tile first and then drawing one threw away
     * all but one answer, and each answer used to be an A* search: at dusk
     * that was every homeless villager times every tile in the hall, all in
     * one tick. The first passing tile of a random draw order is still a
     * uniform pick among the passing tiles, so where villagers sleep is
     * unchanged.
     */
    private BlockPos pickHallSpot(Context ctx) {
        ctx.model().setReservedSleepSpot(null);
        List<BlockPos> wallSpots  = new ArrayList<>();
        List<BlockPos> openSpots  = new ArrayList<>();
        List<BlockPos> stepSpots  = new ArrayList<>();
        NavGraph graph = ctx.mgr().getGraph();
        // The hall's nav-mesh bounding box, for one entity query over the
        // whole hall instead of one per tile drawn (see isSpotFree).
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        for (Building b : ctx.mgr().getBuildings()) {
            if (!(b instanceof TownHallBuilding) || !b.isValid() || b.getNavMeshBlocks().isEmpty()) continue;
            if (restrictedTownHall != null
                    && !b.getItemFrameId().equals(restrictedTownHall.getItemFrameId())) continue;
            BlockPos door = b.getDoorPos();
            for (BlockPos p : b.getNavMeshBlocks()) {
                minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
                minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
                minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
                // Skip tiles right at the entrance — villagers cluster there otherwise.
                if (door != null && Math.abs(p.getX() - door.getX()) <= 2
                        && Math.abs(p.getZ() - door.getZ()) <= 2) continue;
                // The room mesh also contains ladder rungs. They are transit
                // nodes, not places where a villager can settle to sleep.
                if (!isSleepableTile(ctx, graph, p)) continue;
                // A small hall's room mesh is mostly its staircase. Sleeping on
                // a step, or at the foot of one, blocks the stairs, and a spot
                // lost to someone else sent the villager back up them for the
                // next step along. Only if the hall has nothing flatter.
                if (!isFlatFloor(graph, p)) {
                    stepSpots.add(p);
                } else if (findWallDir(ctx, p) != null) {
                    wallSpots.add(p);
                } else {
                    openSpots.add(p);
                }
            }
        }

        // Built once for every draw below: the other villagers' reserved
        // spots as a set, and every other villager in the hall from one
        // entity query. isSpotFree used to walk all villagers and query the
        // world per tile, and a crowded hall fails many draws per pick.
        // The box is the mesh blocks grown by a block each way, which holds
        // every tile's sleeping box (NPC_HEIGHT 1.9 plus 0.05 of inflate).
        Set<Long> reserved = reservedSleepKeys(ctx);
        List<NpcEntity> inHall = minX == Integer.MAX_VALUE ? List.of()
                : npcsIn(ctx, new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(1.0));

        // Wall tiles first, then any flat tile, then steps. A flat tile only
        // gets its turn once every wall tile has failed, which is what
        // preferring wall tiles among the flat ones amounts to.
        for (List<BlockPos> pool : List.of(wallSpots, openSpots, stepSpots)) {
            BlockPos chosen = drawAvailableSpot(ctx, graph, pool, reserved, inHall);
            if (chosen != null) {
                wallSleepDir = findWallDir(ctx, chosen);
                ctx.model().setReservedSleepSpot(chosen);
                return chosen;
            }
        }

        wallSleepDir = null;
        return null;
    }

    /**
     * Draws tiles from {@code pool} in random order and returns the first that
     * is free and reachable, or null if none is. Consumes the pool.
     */
    private BlockPos drawAvailableSpot(Context ctx, NavGraph graph, List<BlockPos> pool,
                                      Set<Long> reserved, List<NpcEntity> inHall) {
        while (!pool.isEmpty()) {
            int i = ctx.npc().getRandom().nextInt(pool.size());
            BlockPos p = pool.get(i);
            pool.set(i, pool.get(pool.size() - 1));
            pool.remove(pool.size() - 1);
            if (isSpotFree(ctx, p, reserved, inHall) && ctx.model().canReach(graph, p)) return p;
        }
        return null;
    }

    private boolean isAtSleepSpot(Context ctx, BlockPos target) {
        return isStandingOffLadder(ctx)
                && Math.abs(ctx.npc().getY() - standHeight(ctx, target)) <= 0.25
                && standPoint(ctx, target).distanceToSqr(ctx.npc().position()) <= 0.4 * 0.4;
    }

    /**
     * Where a villager's feet really are on this tile. The tile is a graph
     * feet cell, but on a bottom-slab floor the villager stands half a block
     * below it, which the old quarter-block check never accepted: it walked
     * onto a slab-floored sleep spot and nudged at it all night.
     */
    private static double standHeight(Context ctx, BlockPos tile) {
        NavGraph graph = ctx.mgr().getGraph();
        NavNode node = graph != null ? graph.nodeAt(tile.getX(), tile.getY(), tile.getZ()) : null;
        return node != null ? node.standY : tile.getY();
    }

    private static Vec3 standPoint(Context ctx, BlockPos tile) {
        return new Vec3(tile.getX() + 0.5, standHeight(ctx, tile), tile.getZ() + 0.5);
    }

    /** The cheap, per-tile half of choosing a sleep spot; see {@link #pickSleepSpot}. */
    private boolean isSleepableTile(Context ctx, NavGraph graph, BlockPos p) {
        if (graph == null || ctx.model().hasRecentMoveFailure(p)
                || ctx.level().getBlockState(p).is(Blocks.LADDER)) return false;
        NavNode node = graph.nodeAt(p.getX(), p.getY(), p.getZ());
        return node != null && node.isRoutable() && !node.climb;
    }

    /** Not a stair or slab step, and not the tile at the foot of one. */
    private static boolean isFlatFloor(NavGraph graph, BlockPos p) {
        NavNode node = graph != null ? graph.nodeAt(p.getX(), p.getY(), p.getZ()) : null;
        if (node == null) return true;
        for (NavNode nb : node.neighbours()) {
            if (Math.abs(nb.standY - node.standY) > 0.25) return false;
        }
        return true;
    }

    /**
     * The tile is not another villager's reserved spot and no other villager
     * stands on it. {@code reserved} and {@code inHall} come from
     * {@link #reservedSleepKeys} and {@link #npcsIn}, built once per pick.
     */
    private boolean isSpotFree(Context ctx, BlockPos p, Set<Long> reserved, List<NpcEntity> inHall) {
        if (reserved.contains(p.asLong())) return false;
        AABB sleepingBox = sleepingBox(ctx, p);
        for (NpcEntity other : inHall) {
            if (other.getBoundingBox().intersects(sleepingBox)) return false;
        }
        return true;
    }

    /**
     * Every other villager's reserved sleep spot, keyed at its own height and
     * one block above and below, so the "same column within a block of
     * height" rule is one set lookup per tile.
     */
    private static Set<Long> reservedSleepKeys(Context ctx) {
        Set<Long> keys = new HashSet<>();
        for (VillagerModel other : ctx.mgr().getVillagers()) {
            if (other == ctx.model()) continue;
            BlockPos r = other.reservedSleepSpot();
            if (r == null) continue;
            keys.add(BlockPos.asLong(r.getX(), r.getY() - 1, r.getZ()));
            keys.add(r.asLong());
            keys.add(BlockPos.asLong(r.getX(), r.getY() + 1, r.getZ()));
        }
        return keys;
    }

    /** This villager's bounding box, were it standing on the centre of {@code p}, grown a little. */
    private static AABB sleepingBox(Context ctx, BlockPos p) {
        return ctx.npc().getBoundingBox().move(
                p.getX() + 0.5 - ctx.npc().getX(), p.getY() - ctx.npc().getY(),
                p.getZ() + 0.5 - ctx.npc().getZ()).inflate(0.05);
    }

    /** Other living villagers whose bounding boxes touch {@code box}. */
    private static List<NpcEntity> npcsIn(Context ctx, AABB box) {
        return ctx.level().getEntitiesOfClass(NpcEntity.class, box,
                other -> other != ctx.npc() && other.isAlive());
    }

    private static boolean isStandingOffLadder(Context ctx) {
        return ctx.npc().onGround()
                && !ctx.level().getBlockState(ctx.npc().blockPosition()).is(Blocks.LADDER);
    }

    /**
     * Returns the first cardinal direction from {@code pos} that has a solid
     * (impassable) block, or {@code null} if all four sides are open.
     */
    private static Direction findWallDir(Context ctx, BlockPos pos) {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos wall = pos.relative(dir);
            if (!NavGraph.isPassable(ctx.level(), wall.getX(), wall.getY(), wall.getZ())) return dir;
        }
        return null;
    }

    /**
     * The first cardinal direction from {@code pos} with a full block at feet
     * height ({@link WallSleepSpots#isLeanWall}), which a wall sleeper can lean
     * on; {@code null} if none. The head reaches into the block above, but a low
     * wall with nothing over it still reads as leaning back.
     */
    private static Direction findWallBackDir(Context ctx, BlockPos pos) {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            if (WallSleepSpots.isLeanWall(ctx.level(), pos.relative(dir))) return dir;
        }
        return null;
    }
}
