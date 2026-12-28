package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.TableTops;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.villagers.bard.behavior.BardActivity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import com.alex.test.animation.VillagerAnimationState;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Spending the evening somewhere: relaxing at home, at the tavern, or on a
 * visit to a neighbour's house.
 *
 * <p>The villager walks to a spot in the venue, settles there, and every so
 * often maybe moves. Chairs come first everywhere: at home most of the time,
 * and for tavern and visit guests whenever one is free. Once seated it stays
 * a good while. While settled it is open to conversation (see
 * {@link VillagerBrain#isOpenToConversation}), and the
 * {@link SocialCoordinator} pairs it with whoever is beside it.
 *
 * <p>A tavern seats its guests on its own chairs first. Each night it has room
 * for 0-3 standing guests (rolled per tavern per night); after that a guest
 * takes a free chair outside within {@value #TAVERN_OUTDOOR_CHAIRS} blocks of
 * the door, and a guest who finds none of those gives up
 * ({@link #wasFull}) and the brain sends it visiting or home.
 *
 * <p>The activity decides only where to be. When to go, when to eat and when
 * to leave belong to {@link EveningPlanner} and the brain. A conversation or a
 * meal replaces this activity, and the brain starts a fresh one afterwards; a
 * fresh one keeps the villager on the chair it is already sitting on when that
 * chair belongs here, so a chat or a meal no longer gets everyone up.
 */
public final class EveningActivity extends Activity {

    public enum Mode { HOME, TAVERN, VISIT }

    /** How a villager tends to settle in tonight; see {@link VillagerBrain#eveningStyle}. */
    public enum Style {
        /** Heads for a chair beside somebody if it can. */
        SEEK_COMPANY,
        /** Likes a chair near others, but any will do. */
        MINGLE_THEN_SIT,
        /** Keeps to its own corner and chair. */
        STAND
    }

    /** Chairs outside the tavern still count as its seats up to this far from its door. */
    static final int TAVERN_OUTDOOR_CHAIRS = 8;
    /** Tonight's swing in a tavern's standing room (standing guests plan R2; was the 0-3 roll). */
    private static final long SALT_STANDERS = 0x57A4D;
    /** Share of picks at home that take a free chair rather than standing. */
    private static final float HOME_SIT_CHANCE = 0.85f;
    /** Random tiles tried when looking for a free one. */
    private static final int SPOT_TRIES = 8;
    /** Failed walks before the venue is given up for this evening. */
    private static final int MAX_WALK_FAILURES = 3;
    /** A villager that finished walking further than this from its chair did not really reach it. */
    private static final double SIT_REACH_SQ = 4.0;
    /** Standing this far from somebody (flat, squared) reads as standing with them: the pairing range. */
    private static final double MIN_MINGLE_SQ = 1.0;
    private static final double MAX_MINGLE_SQ = 5.0;
    /** How close to the bard counts as sitting where the music is. */
    private static final int BARD_LISTEN_RADIUS = 6;
    /** How long a house's chair count is trusted. */
    private static final int CHAIR_COUNT_TICKS = 1_200;

    private final Mode     mode;
    private final Building venue;

    private Style    style = Style.SEEK_COMPANY;
    private List<VillageChairs.Chair> chairs = List.of();
    /** The tavern's chairs outside, near its door; only used once there is no room inside. */
    private List<VillageChairs.Chair> outdoorChairs = List.of();
    @Nullable private VillageChairs.Chair chair;
    @Nullable private BlockPos favourite;
    private boolean  favouriteNight;
    private boolean  listensToBard;
    private BlockPos target;
    private float    speed = VillagerModel.WALK_SPEED;
    private boolean  begun;
    private boolean  arrived;
    /** A tavern guest on its feet by the tavern's leave, not for want of trying a chair. */
    private boolean  standing;
    /** No chair and no standing room at the tavern: the brain sends this guest elsewhere. */
    private boolean  full;
    /** The visit's host was not home when the guest arrived. */
    private boolean  hostMissing;
    private int      picks;
    private int      walkFailures;
    private int      settledTicks;
    /** A tavern guest's small doings once settled (the tankard); unused in other modes. */
    private final TavernLife tavernLife = new TavernLife();
    private int      driftIn;
    private int      noiseIn;
    /** Standing guests plan R3: where a standing tavern guest turns to (its group's middle), NaN for nowhere; looked again at 0. */
    private float    faceYaw = Float.NaN;
    private int      faceIn;

    // --- A guest's visit (VISIT mode) ----------------------------------------
    /** How the guest gets in: at the door, or straight in. */
    private enum Entry { NONE, TO_DOOR, KNOCKING, WAITING, TO_VIEW, WAVING, INSIDE }
    private VisitRules.Welcome welcome = VisitRules.Welcome.WALK_IN;
    private Entry    entry = Entry.NONE;
    private int      entryTimer;
    private int      knocksLeft;
    private boolean  wavedIn;
    /** The host's activity answering the door for this guest, once asked. */
    @Nullable private EveningActivity greeter;
    /** The host went to bed or away mid-visit; the visit ended early. */
    private boolean  hostLeft;
    private String   hostLeftReason = "left";
    private int      hostMisses;
    /** Leaving at the end of the visit, walked to the door by the host. */
    private boolean  leaving;
    private int      leaveWave;
    private int      clearWait;
    private boolean  wavedOut;
    private boolean  snackTried;

    // --- A host (HOME mode) answering the door or seeing a guest out --------
    @Nullable private NpcEntity greetGuest;
    private boolean  greetSeeOut;
    /** 0 walking to the door, 1 at the door, 2 door open and waving. */
    private int      greetState;
    private int      greetTimer;
    private boolean  openedDoor;
    private int      waveTimer;
    @Nullable private NpcEntity waveAt;

    private static final int KNOCK_GAP_TICKS = 7;
    private static final int GREET_TIMEOUT_TICKS = 400;
    private static final int WAIT_AT_DOOR_TICKS = 400;
    private static final int HOST_CHECK_TICKS = 40;
    private static final double DOOR_NEAR_SQ = 9.0;
    /** Sleeping villagers this close make evening noise quieter. */
    public static final double SLEEPER_QUIET_RADIUS = 8.0;

    public EveningActivity(Mode mode, Building venue) {
        this.mode  = mode;
        this.venue = venue;
    }

    /** The host went to bed or away before the visit's time was up. */
    public boolean hostLeft() { return hostLeft; }
    public String hostLeftReason() { return hostLeftReason; }
    /** This guest was welcomed at the door, so a chat need not open with greetings. */
    public boolean greetedAtDoor() { return wavedIn; }

    public Mode mode()       { return mode; }
    public Building venue()  { return venue; }
    public boolean isHangingAround() { return arrived; }
    /** Ticks since the villager settled in; zero while still on the way. */
    public int settledTicks() { return arrived ? settledTicks : 0; }
    /** Tonight's tavern had no chair and no standing room for this guest. */
    public boolean wasFull() { return full; }
    /** The visit failed because the host was out. */
    public boolean hostMissing() { return hostMissing; }
    /** Nobody answered at the door and no awake host was home: the guest did not go in. */
    public boolean noAnswer() { return noAnswer; }
    private boolean  noAnswer;
    /** One of the tavern's standing guests tonight (on its way or there). */
    public boolean isTavernStander() { return mode == Mode.TAVERN && begun && standing; }

    @Override
    protected void start(Context ctx) {
        begun = true;
        VillagerBrain brain = ctx.brain();
        style          = brain.eveningStyle();
        favouriteNight = brain.eveningRoll(0x7AB1E, 100) < 70;
        listensToBard  = mode == Mode.TAVERN && brain.eveningRoll(0xBA4D, 100) < 35;
        speed          = VillagerModel.WALK_SPEED;
        if (mode == Mode.TAVERN) {
            // One scan: chairs sat down to from inside are the tavern's own.
            List<VillageChairs.Chair> inside = new ArrayList<>();
            List<VillageChairs.Chair> outside = new ArrayList<>();
            for (VillageChairs.Chair c : SocializeActivity.venueChairs(ctx, venue, TAVERN_OUTDOOR_CHAIRS)) {
                (venue.getNavMeshBlocks().contains(c.approach()) ? inside : outside).add(c);
            }
            chairs = inside;
            outdoorChairs = outside;
        } else {
            chairs = SocializeActivity.venueChairs(ctx, venue, 0);
        }
        favourite = favouriteSpot(ctx);
        noiseIn = 200 + ctx.npc().getRandom().nextInt(400);

        // Back from a chat or a meal, still on one of this venue's chairs:
        // stay seated rather than getting up to choose a place from scratch.
        BlockPos seat = ctx.npc().isChairSeated() ? ctx.npc().seatedChairPos() : null;
        if (seat != null) {
            VillageChairs.Chair mine = chairAt(chairs, seat);
            if (mine == null) mine = chairAt(outdoorChairs, seat);
            if (mine != null) {
                chair = mine;
                VillageChairs.claim(ctx.level(), mine.pos(), ctx.npc().getUUID());
                target = mine.approach();
                arrived = true;
                picks = 1;
                settledTicks = 0;
                driftIn = driftDelay(ctx);
                if (mode != Mode.HOME) brain.onEveningArrived(ctx, venue);
                return;
            }
            ctx.npc().standUpFromChair();
        }
        // Standing guests plan R3: back from a chat on its feet, in a standing group: keeps its tile.
        if (mode == Mode.TAVERN && !ctx.npc().isChairSeated() && keepGroupTile(ctx)) return;
        pickTarget(ctx);
        // A guest from outside comes to the door on some visits: rolled per visit.
        if (mode == Mode.VISIT && !venue.getNavMeshBlocks().contains(ctx.npc().blockPosition())) {
            welcome = brain.visitWelcome();
            if ((welcome == VisitRules.Welcome.KNOCK || welcome == VisitRules.Welcome.AT_DOOR)
                    && outsideTile(ctx) != null && isDoor(ctx, doorBlock())) {
                entry = Entry.TO_DOOR;
            } else if (welcome == VisitRules.Welcome.WAVE_FROM_INSIDE) {
                // In through the door, then into the host's view to wave before sitting.
                entry = Entry.TO_VIEW;
            }
        }
    }

    @Override
    protected Status tick(Context ctx) {
        if (!venue.isValid() || venue.getNavMeshBlocks().isEmpty()) return Status.FAILED;
        hostNpc = ctx.npc();
        // Called away from a shared snack (seen out, a guest at the door, another place): nobody walks while it eats.
        if (leaving || greetGuest != null || !arrived) breakOffSnack(ctx);
        if (leaving) return tickLeaving(ctx);
        if (ctx.brain().eveningVenueOver(ctx, mode, venue)) {
            // Some visits end with the host walking the guest to the door.
            if (mode == Mode.VISIT && arrived && ctx.brain().eveningPhase(ctx) != EveningSchedule.Phase.DAY
                    && ctx.brain().visitSeeOut() && startLeaving(ctx)) {
                return Status.RUNNING;
            }
            endGreeting(ctx);
            return Status.DONE;
        }
        if (full || target == null) return Status.FAILED;
        if (chair != null) VillageChairs.claim(ctx.level(), chair.pos(), ctx.npc().getUUID());
        if (standSpot != null) StandClaims.claim(ctx.level(), standSpot, ctx.npc().getUUID());
        // A guest at the door comes first: a small thing it was doing at home ends here (bed plan round 8).
        if (greetGuest != null && homeBusy()) endHome(ctx);
        if (greetGuest != null) return tickGreeting(ctx);
        if (entry != Entry.NONE && entry != Entry.INSIDE) {
            Status s = tickEntry(ctx);
            if (s != null) return s;
        }

        if (!arrived) {
            if (!moveTo(ctx, target, speed)) return Status.RUNNING;
            if (moveFailed(ctx, target)) {
                releaseChair(ctx);
                if (++walkFailures >= MAX_WALK_FAILURES) return Status.FAILED;
                pickTarget(ctx);
                resetMove();
                return full || target == null ? Status.FAILED : Status.RUNNING;
            }
            // A host must actually be home when the guest gets there.
            if (mode == Mode.VISIT && !ctx.brain().hostHome(ctx, venue)) {
                hostMissing = true;
                return Status.FAILED;
            }
            if (chair != null && !sitDown(ctx)) {
                // Somebody got there first: choose again rather than stand
                // where standing is not allowed.
                releaseChair(ctx);
                if (++walkFailures >= MAX_WALK_FAILURES) return Status.FAILED;
                pickTarget(ctx);
                resetMove();
                return full || target == null ? Status.FAILED : Status.RUNNING;
            }
            arrived = true;
            settledTicks = 0;
            if (mode == Mode.TAVERN && standing && chair == null) settleOnTarget(ctx);
            driftIn = driftDelay(ctx);
            // Asked before the arrival is noted: a chat or a meal starts a new activity, but is not a new arrival.
            boolean walkedIn = ctx.brain().eveningState().arrivalAt(venue.getItemFrameId()) == Long.MIN_VALUE;
            if (mode != Mode.HOME) ctx.brain().onEveningArrived(ctx, venue);
            // R6: walked into the tavern (the first time it settles tonight): a guest or two may raise a tankard to it.
            if (mode == Mode.TAVERN && walkedIn) {
                TavernMoments.welcome(ctx, venue);
            }
            if (mode == Mode.VISIT) onGuestSettled(ctx);
            return Status.RUNNING;
        }

        // Knocked off the chair (it was broken): stay on foot.
        if (chair != null && !ctx.npc().isChairSeated()) releaseChair(ctx);
        settledTicks++;
        if (mode == Mode.TAVERN) tavernLife.tick(ctx, venue);
        if (mode == Mode.TAVERN && standing && chair == null) faceGroup(ctx);

        if (snackTimer > 0) tickSnack(ctx);
        if (waveTimer > 0) {
            // Watching a guest come in: the head follows it; the pose is left alone.
            if (waveAt != null) {
                ctx.npc().getLookControl().setLookAt(waveAt, 30f, 30f);
                if (ctx.npc().headReaches(waveAt.getX(), waveAt.getZ())) ctx.npc().showLook();
            }
            if (--waveTimer == 0) {
                if (!watching) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                watching = false;
            }
        }

        // A guest keeps checking its host is still up; a host gone to bed ends the visit.
        if (mode == Mode.VISIT
                && Math.floorMod(ctx.level().getGameTime() + ctx.npc().getUUID().hashCode(), HOST_CHECK_TICKS) == 0) {
            if (ctx.brain().hostHome(ctx, venue)) {
                hostMisses = 0;
            } else if (++hostMisses >= 2) {
                hostLeft = true;
                hostLeftReason = residentAsleep(ctx) ? "asleep" : "left";
                return Status.DONE;
            }
        }
        if (mode == Mode.VISIT
                && Math.floorMod(ctx.level().getGameTime() + ctx.npc().getUUID().hashCode(), 10) == 0) {
            visitChatCheck(ctx);
        }
        if (mode == Mode.VISIT && !snackTried && settledTicks >= 150) {
            snackTried = true;
            maybeShareSnack(ctx);
        }

        if (--noiseIn <= 0) {
            boolean quiet = sleeperNear(ctx, ctx.npc().blockPosition(), SLEEPER_QUIET_RADIUS);
            noiseIn = (mode == Mode.HOME ? 400 : 200) * (quiet ? 2 : 1) + ctx.npc().getRandom().nextInt(400);
            ctx.level().playSound(null, ctx.npc().getX(), ctx.npc().getY(), ctx.npc().getZ(),
                    SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL,
                    quiet ? 0.12f : 0.35f, 0.9f + ctx.npc().getRandom().nextFloat() * 0.2f);
        }

        // Bed plan rounds 8 and 9: in its own house it reads, warms its hands, looks out of the window, waves a
        // housemate good night or tucks a child in. While one of those goes on, the rest of the evening waits.
        if (mode == Mode.HOME && inOwnHouse(ctx)) {
            Status home = tickHome(ctx);
            if (home != null) return home;
        }

        // A tavern guest mid-doing (a mood, a toast), or somebody at a shared snack, finishes it before wandering to another spot.
        if (--driftIn <= 0) {
            if (snackTimer > 0 || mode == Mode.TAVERN && tavernLife.busy(ctx.npc())) driftIn = 20;
            else drift(ctx);
        }
        return Status.RUNNING;
    }

    // =========================================================================
    // Visits: coming in at the door, the host answering, seeing out
    // =========================================================================

    /** The door block: the building's door, lower half. */
    private BlockPos doorBlock() {
        return venue.getDoorPos();
    }

    /** The walkable tile just outside the door, or null. */
    @Nullable
    private BlockPos outsideTile(Context ctx) {
        return routable(ctx, doorBlock().relative(venue.getInteriorDirection().getOpposite()));
    }

    /** The walkable tile just inside the door, or null. */
    @Nullable
    private BlockPos insideTile(Context ctx) {
        return routable(ctx, doorBlock().relative(venue.getInteriorDirection()));
    }

    /**
     * Where a host waits to open the door: beside the tile inside the door,
     * so it is not standing in the doorway the guest walks through.
     */
    @Nullable
    private BlockPos greetTile(Context ctx) {
        BlockPos inside = insideTile(ctx);
        if (inside == null) return null;
        Direction in = venue.getInteriorDirection();
        for (BlockPos p : new BlockPos[] {inside.relative(in.getClockWise()),
                inside.relative(in.getCounterClockWise()), inside.relative(in)}) {
            BlockPos tile = routable(ctx, p);
            if (tile != null && venue.getNavMeshBlocks().contains(tile)) return tile;
        }
        return inside;
    }

    @Nullable
    private static BlockPos routable(Context ctx, BlockPos pos) {
        com.alex.test.village.NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        for (int dy : new int[] {0, -1, 1}) {
            com.alex.test.village.NavNode node = graph.nodeAt(pos.getX(), pos.getY() + dy, pos.getZ());
            if (node != null && node.isRoutable()) return node.feetPos();
        }
        return null;
    }

    /** A door the host can open for a guest (an iron door is redstone's, bug 5 of the raider plan). */
    private static boolean isDoor(Context ctx, BlockPos pos) {
        BlockState state = ctx.level().getBlockState(pos);
        return state.getBlock() instanceof DoorBlock && com.alex.test.village.RouteDoorHandler.handOpens(state);
    }

    /** Opens or closes the door; returns true if it changed. */
    private static boolean setDoor(Context ctx, BlockPos pos, boolean open) {
        BlockState state = ctx.level().getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock door)) return false;
        if (state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
            pos = pos.below();
            state = ctx.level().getBlockState(pos);
            if (!(state.getBlock() instanceof DoorBlock)) return false;
        }
        if (state.getValue(DoorBlock.OPEN) == open) return false;
        if (!com.alex.test.village.RouteDoorHandler.handOpens(state)) return false;
        door.setOpen(ctx.npc(), ctx.level(), state, pos, open);
        return true;
    }

    /**
     * The guest's way in when the visit starts at the door: walk up, knock
     * (or find the host already waiting), wait for the host to open, wave,
     * then go in and sit. None of this counts towards the visit: its clock
     * starts once the guest is settled inside. Returns null once inside.
     */
    @Nullable
    private Status tickEntry(Context ctx) {
        NpcEntity npc = ctx.npc();
        switch (entry) {
            case TO_DOOR -> {
                BlockPos outside = outsideTile(ctx);
                if (outside == null) { entry = Entry.INSIDE; resetMove(); return null; }
                // A host who sees the guest coming goes to the door ahead of it.
                if (welcome == VisitRules.Welcome.AT_DOOR && greeter == null
                        && npc.blockPosition().distSqr(outside) < 144) {
                    greeter = summonHost(ctx, false);
                }
                if (!moveTo(ctx, outside, speed)) return Status.RUNNING;
                if (moveFailed(ctx, outside)) { entry = Entry.INSIDE; resetMove(); return null; }
                if (!ctx.brain().hostHome(ctx, venue)) {
                    hostMissing = true;
                    return Status.FAILED;
                }
                ctx.model().stopMoving();
                claimStand(ctx, outside);
                // The walk stops short: step onto the tile right in front of the door.
                if (!settleOnto(ctx, outside)) return Status.RUNNING;
                if (welcome == VisitRules.Welcome.KNOCK) {
                    entry = Entry.KNOCKING;
                    knocksLeft = 3;
                    entryTimer = 0;
                } else {
                    if (greeter == null) greeter = summonHost(ctx, false);
                    entry = Entry.WAITING;
                    entryTimer = WAIT_AT_DOOR_TICKS;
                }
                return Status.RUNNING;
            }
            case KNOCKING -> {
                lookAt(ctx, doorBlock());
                if (--entryTimer > 0) return Status.RUNNING;
                if (knocksLeft-- > 0) {
                    knock(ctx);
                    entryTimer = KNOCK_GAP_TICKS;
                    return Status.RUNNING;
                }
                if (greeter == null) greeter = summonHost(ctx, false);
                entry = Entry.WAITING;
                entryTimer = WAIT_AT_DOOR_TICKS;
                return Status.RUNNING;
            }
            case WAITING -> {
                entryTimer--;
                // Everyone went to bed or out while it waited: it does not go in.
                if (!wavedIn && entryTimer % 20 == 0 && !ctx.brain().hostHome(ctx, venue)) {
                    noAnswer = true;
                    return Status.FAILED;
                }
                NpcEntity host = greeter != null && greeter.doorOpenedFor(npc) ? greeter.hostNpc : null;
                if (host != null) {
                    // Door open: turn to the host, and wave once both face each other.
                    face(npc, host);
                    if (!wavedIn && (facing(npc, host) && facing(host, npc) || ++faceWait > FACE_WAIT_TICKS)) {
                        wavedIn = true;
                        npc.waveTo(false);
                        entryTimer = WAVE_TICKS;
                    }
                } else {
                    lookAt(ctx, doorBlock());
                    // Host busy (a chat, a meal) or not come yet: ask again now and
                    // then, and knock once more halfway.
                    if ((greeter == null || !greeter.isGreeting(npc)) && entryTimer % 40 == 0) {
                        greeter = summonHost(ctx, false);
                    }
                    if (welcome == VisitRules.Welcome.KNOCK && entryTimer == WAIT_AT_DOOR_TICKS / 2) {
                        knock(ctx);
                    }
                }
                if (entryTimer > 0) return Status.RUNNING;
                // Waved in: wait (a few seconds at most) for the host to step out of the doorway.
                if (wavedIn && greeter != null && !greeter.doorwayClearFor(npc) && ++clearWait < 80) {
                    return Status.RUNNING;
                }
                // Never opened: in it goes only if somebody is still up.
                if (!wavedIn && !ctx.brain().hostHome(ctx, venue)) {
                    noAnswer = true;
                    return Status.FAILED;
                }
                npc.setAnimation(VillagerAnimationState.IDLE);
                entry = Entry.INSIDE;
                resetMove();
                return null;
            }
            case TO_VIEW -> {
                // Only once inside: the door itself is handled by the route.
                if (viewHost == null) {
                    viewHost = nearestHost(ctx);
                    viewTile = viewHost != null ? viewTileFor(ctx, viewHost) : null;
                    if (viewTile == null) { entry = Entry.INSIDE; resetMove(); return null; }
                    resetMove();
                }
                if (!viewHost.isAlive() || viewHost.isSleeping()) { entry = Entry.INSIDE; resetMove(); return null; }
                if (!moveTo(ctx, viewTile, speed)) return Status.RUNNING;
                if (moveFailed(ctx, viewTile)) { entry = Entry.INSIDE; resetMove(); return null; }
                if (!ctx.brain().hostHome(ctx, venue)) {
                    hostMissing = true;
                    return Status.FAILED;
                }
                ctx.model().stopMoving();
                // The host looks up from where it is; it does not wave or get up.
                for (VillagerModel m : ctx.mgr().getVillagers()) {
                    if (m.puppet() == viewHost && m.brain().currentActivity() instanceof EveningActivity e) {
                        e.watch(npc, 60);
                    }
                }
                entry = Entry.WAVING;
                entryTimer = WAVE_TICKS;
                faceWait = 0;
                return Status.RUNNING;
            }
            case WAVING -> {
                face(npc, viewHost);
                if (!wavedIn) {
                    if (facing(npc, viewHost) || ++faceWait > FACE_WAIT_TICKS) {
                        wavedIn = true;
                        npc.waveTo(false);
                    }
                    return Status.RUNNING;
                }
                if (--entryTimer > 0) return Status.RUNNING;
                npc.setAnimation(VillagerAnimationState.IDLE);
                entry = Entry.INSIDE;
                resetMove();
                return null;
            }
            default -> { return null; }
        }
    }

    /** Three raps on the door; softer with somebody asleep nearby. */
    private void knock(Context ctx) {
        boolean quiet = sleeperNear(ctx, doorBlock(), SLEEPER_QUIET_RADIUS);
        ctx.level().playSound(null, doorBlock(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL,
                quiet ? 0.35f : 0.9f, 0.9f + ctx.npc().getRandom().nextFloat() * 0.2f);
        ctx.npc().swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    /** The house's resident nearest the door, free to come to it; asked to answer. */
    @Nullable
    private EveningActivity summonHost(Context ctx, boolean seeOut) {
        EveningActivity best = null;
        double bestDist = Double.MAX_VALUE;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive() || other.isSleeping()) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || e.mode != Mode.HOME || e.venue != venue || !e.begun) continue;
            if (e.greetGuest != null && e.greetGuest != ctx.npc()) continue;
            double d = other.blockPosition().distSqr(doorBlock());
            if (d < bestDist) { bestDist = d; best = e; }
        }
        if (best != null && best.requestGreeting(ctx.npc(), this, seeOut)) return best;
        return null;
    }

    /** Settled inside: a host waves from where it sits when there was no welcome at the door. */
    private void onGuestSettled(Context ctx) {
        hostMisses = 0;
        String guestId = ctx.npc().getUUID().toString().substring(0, 8);
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            if (m.puppet() != ctx.npc() && m.brain().currentActivity() instanceof EveningActivity e
                    && e.mode == Mode.HOME && e.venue == venue) {
                m.brain().diary().log(VillagerDiary.ts(ctx.level()) + " EVENING hosting " + guestId
                        + " (welcome=" + welcome + ")");
            }
        }
    }

    // --- Facing each other -------------------------------------------------------

    /** A wave waits this long at most for both to face each other. */
    private static final int FACE_WAIT_TICKS = 20;
    /** Facing within this many degrees counts as facing. */
    private static final float FACING_DEGREES = 30f;

    /** Yaw from {@code self} towards {@code target}, in Minecraft's convention. */
    static float yawTo(Entity self, Entity target) {
        return (float) Math.toDegrees(Math.atan2(target.getZ() - self.getZ(), target.getX() - self.getX())) - 90f;
    }

    /**
     * Turns {@code self} to face {@code target}: the whole body when
     * standing, the head only when seated (the chair holds the body). Called
     * every tick of a wave or a greeting so the look does not drift.
     */
    static void face(NpcEntity self, Entity target) {
        if (!self.isChairSeated()) {
            float yaw = yawTo(self, target);
            self.setYRot(yaw);
            self.setYBodyRot(yaw);
            self.setYHeadRot(yaw);
        }
        self.getLookControl().setLookAt(target, 30f, 30f);
    }

    /** Whether {@code self}'s head points at {@code target} within {@link #FACING_DEGREES}. */
    static boolean facing(NpcEntity self, Entity target) {
        return Math.abs(Mth.wrapDegrees(yawTo(self, target) - self.getYHeadRot())) <= FACING_DEGREES;
    }

    // --- Wave from inside ----------------------------------------------------------

    @Nullable private NpcEntity viewHost;
    @Nullable private BlockPos viewTile;
    private int faceWait;

    /** The nearest awake resident relaxing in the house. */
    @Nullable
    private NpcEntity nearestHost(Context ctx) {
        NpcEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (NpcEntity host : hosts(ctx)) {
            double d = host.distanceToSqr(ctx.npc());
            if (d < bestDist) { bestDist = d; best = host; }
        }
        return best;
    }

    /**
     * A free tile 1.5-3 blocks from the host where it can see the guest: for
     * a seated host, within its head's 75-degree turn from the chair's
     * facing. Nearest to the guest.
     */
    @Nullable
    private BlockPos viewTileFor(Context ctx, NpcEntity host) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos t : venue.getNavMeshBlocks()) {
            if (Math.abs(t.getY() - host.getBlockY()) > 1) continue;
            double dx = t.getX() + 0.5 - host.getX(), dz = t.getZ() + 0.5 - host.getZ();
            double flat = dx * dx + dz * dz;
            if (flat < 2.25 || flat > 9.0) continue;
            if (host.isChairSeated()) {
                float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
                if (Math.abs(Mth.wrapDegrees(yaw - host.yBodyRot)) > 75f) continue;
            }
            if (taken(ctx, t) || tableTop(ctx, t)) continue;
            double d = t.distSqr(ctx.npc().blockPosition());
            if (d < bestDist) { bestDist = d; best = t; }
        }
        return best;
    }

    /** A host watches a guest come in: head only, no wave, whether sitting or standing. */
    void watch(NpcEntity guest, int ticks) {
        waveAt = guest;
        waveTimer = ticks;
        watching = true;
    }
    private boolean watching;

    /** The visit is over: head for the door, the host coming along to see the guest out. */
    private boolean startLeaving(Context ctx) {
        BlockPos outside = outsideTile(ctx);
        if (outside == null) return false;
        greeter = summonHost(ctx, true);
        if (greeter == null) return false;
        leaving = true;
        ctx.npc().standUpFromChair();
        releaseChair(ctx);
        arrived = false;
        standOn(ctx, outside);
        resetMove();
        return true;
    }

    private Status tickLeaving(Context ctx) {
        if (ctx.brain().eveningPhase(ctx) == EveningSchedule.Phase.DAY) return Status.DONE;
        NpcEntity host = greeter != null ? greeter.hostNpc : null;
        if (leaveWave > 0) {
            if (host != null) face(ctx.npc(), host);
            // The goodbye wave starts once both face each other.
            if (!wavedOut) {
                // Give the host time to step in front of the door first.
                if (host == null || facing(ctx.npc(), host) && facing(host, ctx.npc()) || ++faceWait > 3 * FACE_WAIT_TICKS) {
                    wavedOut = true;
                    ctx.npc().waveTo(true);
                }
                return Status.RUNNING;
            }
            if (--leaveWave == 0) {
                ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                return Status.DONE;
            }
            return Status.RUNNING;
        }
        if (!moveTo(ctx, target, speed)) return Status.RUNNING;
        // Outside, or as near as it got: turn round for a wave goodbye.
        ctx.model().stopMoving();
        if (!settleOnto(ctx, target)) return Status.RUNNING;
        leaveWave = WAVE_TICKS;
        faceWait = 0;
        return Status.RUNNING;
    }

    // --- Host side -------------------------------------------------------------

    /** The host's own entity, set while it answers the door. */
    @Nullable private NpcEntity hostNpc;

    /** Asked by a guest to answer the door (or see it out); false if busy. */
    boolean requestGreeting(NpcEntity guest, @Nullable EveningActivity guestActivity, boolean seeOut) {
        if (mode != Mode.HOME || !begun) return false;
        if (greetGuest != null && greetGuest != guest) return false;
        if (greetGuest == guest) return true;
        greetGuest = guest;
        greetSeeOut = seeOut;
        greetGuestActivity = guestActivity;
        greetState = 0;
        greetTimer = GREET_TIMEOUT_TICKS;
        openedDoor = false;
        return true;
    }

    boolean isGreeting(NpcEntity guest) { return greetGuest == guest; }

    /** The door is open for this guest and the host is at it. */
    boolean doorOpenedFor(NpcEntity guest) {
        return greetGuest == guest && !greetSeeOut && greetState >= GREET_OPEN;
    }

    /** The host has stepped out of the doorway: the guest can come in. */
    boolean doorwayClearFor(NpcEntity guest) {
        return greetGuest != guest || greetState >= GREET_ASIDE;
    }

    private boolean hostWaved;
    private int greetFaceWait;
    private int greetWaveTicks;

    /** Host door steps. */
    private static final int GREET_WALK = 0, GREET_WAIT = 1, GREET_OPEN = 2, GREET_ASIDE = 3,
            GREET_OUT_WAIT = 4, GREET_OUT_FRONT = 5;
    /** How long a wave lasts before the host steps aside. */
    private static final int WAVE_TICKS = 62;

    /**
     * Answering the door. Letting a guest in: stand right in front of the
     * door on the inside (not in the doorway), open it when the guest is
     * there, face each other and wave, then step aside so the guest can come
     * in. Seeing a guest out: wait beside the doorway while the guest walks
     * out, then step in front of the door and wave it off.
     */
    private Status tickGreeting(Context ctx) {
        hostNpc = ctx.npc();
        NpcEntity guest = greetGuest;
        if (guest == null || !guest.isAlive() || --greetTimer <= 0) {
            endGreeting(ctx);
            return Status.RUNNING;
        }
        switch (greetState) {
            case GREET_WALK -> {
                BlockPos spot = greetSeeOut ? greetTile(ctx) : insideTile(ctx);
                if (spot == null) { endGreeting(ctx); return Status.RUNNING; }
                if (arrived || ctx.npc().isChairSeated()) {
                    ctx.npc().standUpFromChair();
                    releaseChair(ctx);
                    arrived = false;
                    resetMove();
                }
                claimStand(ctx, spot);
                if (!moveTo(ctx, spot, speed)) return Status.RUNNING;
                if (moveFailed(ctx, spot)) { endGreeting(ctx); return Status.RUNNING; }
                ctx.model().stopMoving();
                // The walk stops up to a block and a half short: step onto the spot.
                if (!settleOnto(ctx, spot)) return Status.RUNNING;
                greetState = GREET_WAIT;
            }
            case GREET_WAIT -> {
                // Behind the closed door: looking at the door, not through it.
                lookAt(ctx, doorBlock());
                if (guest.blockPosition().distSqr(doorBlock()) <= DOOR_NEAR_SQ) {
                    openedDoor = setDoor(ctx, doorBlock(), true);
                    greetFaceWait = 0;
                    hostWaved = false;
                    greetWaveTicks = 0;
                    greetState = greetSeeOut ? GREET_OUT_WAIT : GREET_OPEN;
                    greetTimer = Math.min(greetTimer, 200);
                }
            }
            case GREET_OPEN -> {
                // Door open: face the guest, wave once both face each other,
                // then make way.
                face(ctx.npc(), guest);
                if (!hostWaved && (facing(ctx.npc(), guest) && facing(guest, ctx.npc())
                        || ++greetFaceWait > FACE_WAIT_TICKS)) {
                    hostWaved = true;
                    ctx.npc().waveTo(false);
                }
                if (hostWaved && ++greetWaveTicks >= WAVE_TICKS) {
                    ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                    greetState = GREET_ASIDE;
                    resetMove();
                }
            }
            case GREET_ASIDE -> {
                BlockPos aside = greetTile(ctx);
                if (aside != null && !aside.equals(insideTile(ctx))) {
                    claimStand(ctx, aside);
                    if (moveTo(ctx, aside, speed)) settleOnto(ctx, aside);
                }
                ctx.npc().getLookControl().setLookAt(guest, 30f, 30f);
                double fromDoor = guest.blockPosition().distSqr(doorBlock());
                if (venue.getNavMeshBlocks().contains(guest.blockPosition()) && fromDoor > 4.0) endGreeting(ctx);
            }
            case GREET_OUT_WAIT -> {
                // The guest walks out past; once it is outside, step into the doorway front.
                ctx.npc().getLookControl().setLookAt(guest, 30f, 30f);
                boolean out = !venue.getNavMeshBlocks().contains(guest.blockPosition())
                        && guest.blockPosition().distSqr(doorBlock()) >= 1.0;
                if (out) {
                    greetState = GREET_OUT_FRONT;
                    resetMove();
                }
            }
            default -> {
                BlockPos front = insideTile(ctx);
                if (front != null && !hostWaved) {
                    claimStand(ctx, front);
                    if (!moveTo(ctx, front, speed)) return Status.RUNNING;
                    if (!settleOnto(ctx, front)) return Status.RUNNING;
                }
                face(ctx.npc(), guest);
                if (!hostWaved && (facing(ctx.npc(), guest) && facing(guest, ctx.npc())
                        || ++greetFaceWait > FACE_WAIT_TICKS)) {
                    hostWaved = true;
                    ctx.npc().waveTo(true);
                }
                // Done once the guest has waved and gone on.
                if (hostWaved && ++greetWaveTicks >= WAVE_TICKS
                        && guest.blockPosition().distSqr(doorBlock()) > 9.0) endGreeting(ctx);
            }
        }
        return Status.RUNNING;
    }

    private int settleTicks;
    private static final int SETTLE_MAX_TICKS = 40;

    /**
     * The walk counts as done up to a block and a half from the goal; this
     * steps the rest of the way onto the tile's middle. True once there (or
     * after two seconds of trying).
     */
    private boolean settleOnto(Context ctx, BlockPos tile) {
        NpcEntity npc = ctx.npc();
        double dx = tile.getX() + 0.5 - npc.getX(), dz = tile.getZ() + 0.5 - npc.getZ();
        if (dx * dx + dz * dz <= 0.09 || ++settleTicks > SETTLE_MAX_TICKS) {
            settleTicks = 0;
            npc.getNavigation().stop();
            return true;
        }
        npc.getNavigation().stop();
        npc.getMoveControl().setWantedPosition(tile.getX() + 0.5, npc.getY(), tile.getZ() + 0.5, 0.45);
        return false;
    }

    /** Done at the door: close it if this host opened it and nobody is in it, then back to a seat. */
    private void endGreeting(Context ctx) {
        if (greetGuest == null) return;
        greetGuest = null;
        if (openedDoor) {
            BlockPos door = doorBlock();
            boolean blocked = !ctx.level().getEntitiesOfClass(NpcEntity.class,
                    new net.minecraft.world.phys.AABB(door).inflate(0.1)).isEmpty();
            if (!blocked) setDoor(ctx, door, false);
            openedDoor = false;
        }
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        // After letting a guest in, sit down near where it is going to sit.
        if (!greetSeeOut && greetGuestActivity != null) sitNear = greetGuestActivity.plannedSeat();
        greetGuestActivity = null;
        if (mode == Mode.HOME) {
            arrived = false;
            pickTarget(ctx);
            resetMove();
        }
    }

    @Nullable private EveningActivity greetGuestActivity;
    /** Where the host wants to sit next: near a guest it has just let in. */
    @Nullable private BlockPos sitNear;

    /** The chair (or tile) this villager is heading for or sitting on. */
    @Nullable
    BlockPos plannedSeat() {
        return chair != null ? chair.pos() : target;
    }

    /** A free chair within talking range of {@code pos}, facing it if possible. */
    @Nullable
    private VillageChairs.Chair chairNear(Context ctx, BlockPos pos) {
        VillageChairs.Chair best = null;
        boolean bestFacing = false;
        for (VillageChairs.Chair c : chairs) {
            if (c.pos().equals(pos) || !VillageChairs.isFreeFor(ctx.level(), c.pos(), ctx.npc().getUUID())) continue;
            double dx = pos.getX() - c.pos().getX(), dz = pos.getZ() - c.pos().getZ();
            double flat = dx * dx + dz * dz;
            if (flat < TALK_MIN_SQ || flat > TABLE_MAX_SQ || Math.abs(pos.getY() - c.pos().getY()) > 1) continue;
            boolean facing = (dx * c.front().getStepX() + dz * c.front().getStepZ()) / Math.sqrt(flat) >= FACING_MIN_DOT;
            if (flat > TALK_MAX_SQ && !facing) continue;
            if (best == null || (facing && !bestFacing)) {
                best = c;
                bestFacing = facing;
            }
        }
        return best;
    }

    /** A free tile beside the nearest host, within talking range of it. */
    @Nullable
    private BlockPos tileBesideHost(Context ctx) {
        NpcEntity host = nearestHost(ctx);
        if (host == null) return null;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos t : venue.getNavMeshBlocks()) {
            if (Math.abs(t.getY() - host.getBlockY()) > 1) continue;
            double dx = t.getX() + 0.5 - host.getX(), dz = t.getZ() + 0.5 - host.getZ();
            double flat = dx * dx + dz * dz;
            if (flat < 1.0 || flat > 5.0 || taken(ctx, t) || tableTop(ctx, t)) continue;
            double d = t.distSqr(ctx.npc().blockPosition());
            if (d < bestDist) { bestDist = d; best = t; }
        }
        return best;
    }

    // --- Shared snack ----------------------------------------------------------

    /**
     * Now and then a host with food shares one item with its guest: the host
     * hands it over and both have a bite in their seats. Only a quarter of
     * visits, and only when the host carries food.
     */
    private void maybeShareSnack(Context ctx) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity host = m.puppet();
            if (host == null || host == ctx.npc() || host.isSleeping()) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || e.mode != Mode.HOME || e.venue != venue || !e.arrived) continue;
            if (host.distanceToSqr(ctx.npc()) > 16.0) continue;
            Context hostCtx = new Context(m.brain(), m, ctx.mgr(), ctx.level(), host);
            // Out of a bowl or a bottle there is nothing to share: it would be gone, and two would eat from one.
            int slot = EatActivity.findFoodSlot(hostCtx, food -> MealLeftovers.containerOf(food).isEmpty());
            if (!VisitRules.snack(ctx.brain().visitSnackRoll(), slot >= 0)) return;
            SharedSnack food = new SharedSnack(host, host.getInventory().getSlot(slot).copyWithCount(1));
            ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " EVENING snack shared by the host");
            e.startSnack(host, food);
            startSnack(ctx.npc(), food);
            ctx.npc().showBubble(com.alex.test.village.social.ThoughtIcon.TOPIC_FOOD, true, 50);
            return;
        }
    }

    /** The shared snack is eaten with the whole eat clip, like a serving of a meal (EatActivity.EAT_TICKS). */
    private static final int SNACK_TICKS = 6 + com.alex.test.animation.EatStyle.TICKS;
    private int snackTimer;
    /** What is being eaten, shown in the eating hand from the offhand as EatActivity does. */
    private ItemStack snack = ItemStack.EMPTY;
    @Nullable
    private SharedSnack shared;

    /**
     * One food for two. It stays in the host's pack until the first of them bites, so a snack broken off before that, or a
     * world closed then, loses nothing.
     */
    private static final class SharedSnack {
        private final NpcEntity host;
        private final ItemStack food;
        private boolean taken;

        SharedSnack(NpcEntity host, ItemStack food) {
            this.host = host;
            this.food = food;
        }

        /** A bite of it: the first takes it out of the pack. False: it is not there any more, nor is anything to eat. */
        boolean bite() {
            if (taken) return true;
            if (!host.isAlive()) return false;          // dead or unloaded: that pack is not his any more
            var pack = host.getInventory();
            for (int slot = 0; slot < pack.getSlots().length && !taken; slot++) {
                taken = ItemStack.isSameItemSameComponents(pack.getSlot(slot), food) && pack.reduceSlot(slot, 1);
            }
            return taken;
        }
    }

    /** One serving of the shared food, seated where it is. */
    void startSnack(NpcEntity self, SharedSnack food) {
        shared = food;
        snack = food.food.copy();
        self.setItemSlot(EquipmentSlot.OFFHAND, snack.copy());
        snackTimer = SNACK_TICKS;
        self.startEatAnimation();
    }

    private void tickSnack(Context ctx) {
        // Something else took the pose over (a wave, a fright): the snack is left uneaten.
        if (!ctx.npc().isEating()) {
            endSnack(ctx);
            return;
        }
        ctx.npc().holdStillWhileEating();
        if (ctx.npc().isEatBiteTick(SNACK_TICKS - --snackTimer, snack)) {
            if (shared == null || !shared.bite()) {
                ctx.npc().setAnimation(VillagerAnimationState.IDLE);
                endSnack(ctx);
                return;
            }
            boolean quiet = sleeperNear(ctx, ctx.npc().blockPosition(), SLEEPER_QUIET_RADIUS);
            ctx.npc().eatBite(snack, quiet ? 0.2f : 0.5f);
        }
        if (snackTimer == 0) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
            ctx.brain().needs().hunger = Math.min(100f, ctx.brain().needs().hunger + 5f);
            endSnack(ctx);
        }
    }

    /** Something calls it away from its snack: it puts the food down and is free to walk. Nothing while it has none. */
    private void breakOffSnack(Context ctx) {
        if (snackTimer <= 0) return;
        if (ctx.npc().isEating()) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        endSnack(ctx);
    }

    private void endSnack(Context ctx) {
        snackTimer = 0;
        snack = ItemStack.EMPTY;
        shared = null;
        ctx.npc().setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
    }

    // --- Sitting within talking range of the host -----------------------------

    /** Pairing range (see {@link ConverseActivity#wellPlaced}), flat and squared. */
    private static final double TALK_MIN_SQ = 0.81, TALK_MAX_SQ = 6.25;
    /** Two seated villagers facing each other across a table talk from up to 3.6 blocks. */
    private static final double TABLE_MAX_SQ = 12.96;
    /** A seated head turns about 75 degrees; a chair facing the host within that is preferred. */
    private static final double FACING_MIN_DOT = Math.cos(Math.toRadians(75));

    /** The awake residents relaxing in this house right now. */
    private List<NpcEntity> hosts(Context ctx) {
        List<NpcEntity> out = new ArrayList<>();
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive() || other.isSleeping()) continue;
            if (m.brain().currentActivity() instanceof EveningActivity e
                    && e.mode == Mode.HOME && e.venue == venue) out.add(other);
        }
        return out;
    }

    /**
     * A free chair within talking range of a host, facing it if possible, so
     * guest and host can actually chat; null if there is none.
     */
    @Nullable
    private VillageChairs.Chair chairNearHost(Context ctx) {
        List<NpcEntity> hosts = hosts(ctx);
        if (hosts.isEmpty()) return null;
        VillageChairs.Chair best = null;
        boolean bestFacing = false;
        for (VillageChairs.Chair c : chairs) {
            if (!VillageChairs.isFreeFor(ctx.level(), c.pos(), ctx.npc().getUUID())
                    && !c.pos().equals(ctx.npc().seatedChairPos())) continue;
            for (NpcEntity host : hosts) {
                double dx = host.getX() - (c.pos().getX() + 0.5), dz = host.getZ() - (c.pos().getZ() + 0.5);
                double flat = dx * dx + dz * dz;
                // A seated host can be talked to from across a table too.
                boolean table = host.isChairSeated() && flat > TALK_MAX_SQ && flat <= TABLE_MAX_SQ;
                if (flat < TALK_MIN_SQ || (flat > TALK_MAX_SQ && !table)
                        || Math.abs(host.getY() - c.pos().getY()) > 1.0) continue;
                double len = Math.sqrt(flat);
                boolean facing = (dx * c.front().getStepX() + dz * c.front().getStepZ()) / len >= FACING_MIN_DOT;
                if (table) {
                    // Across a table both must face each other: the chair
                    // towards the host, and the host's chair towards it.
                    float yawToChair = (float) Math.toDegrees(Math.atan2(-dz, -dx)) - 90f;
                    if (!facing || Math.abs(Mth.wrapDegrees(yawToChair - host.yBodyRot)) > 75f) continue;
                }
                if (best == null || (facing && !bestFacing)) {
                    best = c;
                    bestFacing = facing;
                }
            }
        }
        return best;
    }

    /** Whether {@code pos} is within talking range of any host. */
    private boolean nearHost(Context ctx, BlockPos pos) {
        for (NpcEntity host : hosts(ctx)) {
            double dx = host.getX() - (pos.getX() + 0.5), dz = host.getZ() - (pos.getZ() + 0.5);
            double flat = dx * dx + dz * dz;
            if (flat >= TALK_MIN_SQ && flat <= TALK_MAX_SQ) return true;
        }
        return false;
    }

    // --- The visit chat ------------------------------------------------------------

    /** Settled ticks at which the next "no chat" line may be written. */
    private int nextNoChatLog;
    private static final int NO_CHAT_LOG_TICKS = 200;

    /**
     * The first chat of a visit starts as soon as guest and host are placed
     * for it, whatever either one's conversation cooldown, without waiting
     * for the village-wide pairing scan. Later chats go through the scan.
     * While there is no chat, the reason is written down every ten seconds.
     */
    private void visitChatCheck(Context ctx) {
        NpcEntity guest = ctx.npc();
        VillagerModel hostModel = null;
        NpcEntity host = null;
        double nearest = Double.MAX_VALUE;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == guest || !other.isAlive() || other.isSleeping()) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || e.mode != Mode.HOME || e.venue != venue) continue;
            double d = other.distanceToSqr(guest);
            if (d < nearest) { nearest = d; host = other; hostModel = m; }
        }
        EveningActivity hostActivity = hostModel != null
                ? (EveningActivity) hostModel.brain().currentActivity() : null;
        boolean hostFree = hostActivity != null && hostActivity.arrived && hostActivity.greetGuest == null;
        if (hostFree && ctx.brain().visitChats() == 0 && ConverseActivity.wellPlaced(guest, host)) {
            SocialCoordinator.startVisitChat(ctx.model(), this, hostModel, ctx.level());
            return;
        }
        if (settledTicks < nextNoChatLog) return;
        nextNoChatLog = settledTicks + NO_CHAT_LOG_TICKS;
        String line = host == null
                ? "no host free (chatting, eating or away)"
                : String.format("host %.1f blocks / host cooldown %d / guest cooldown %d / host %s",
                        Math.sqrt(nearest), hostModel.brain().conversationCooldownLeft(),
                        ctx.brain().conversationCooldownLeft(),
                        hostFree ? "free" : hostActivity.greetGuest != null ? "at the door" : "moving");
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " VISIT no chat: " + line);
    }

    // --- Helpers ---------------------------------------------------------------

    private static void lookAt(Context ctx, BlockPos pos) {
        ctx.npc().getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 30f, 30f);
    }

    /** A resident of this house is in bed. */
    private boolean residentAsleep(Context ctx) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || !other.isSleeping()) continue;
            Building theirs = ctx.mgr().getAssignedBedBuilding(m.npcId);
            if (theirs != null && theirs.getItemFrameId().equals(venue.getItemFrameId())) return true;
        }
        return false;
    }

    /** Somebody is asleep within {@code radius} blocks of {@code pos}. */
    public static boolean sleeperNear(Context ctx, BlockPos pos, double radius) {
        double r2 = radius * radius;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other != null && other.isAlive() && other.isSleeping()
                    && other.blockPosition().distSqr(pos) <= r2) return true;
        }
        return false;
    }

    /** Until {@link #start} has run a fresh activity keeps the seat, so it can adopt it. */
    @Override
    public boolean keepsChairSeat() { return !begun || chair != null; }

    @Override
    public void stop(Context ctx) {
        // A chat, a meal, bedtime, a hit, an alarm: whatever small thing it was doing at home ends cleanly (bed plan round 8).
        endHome(ctx);
        if (mode == Mode.TAVERN) tavernLife.stop(ctx.npc());
        breakOffSnack(ctx);
        ctx.model().stopMoving();
        releaseChair(ctx);
        releaseStand(ctx);
        // Interrupted at the door: do not leave it standing open.
        if (openedDoor) {
            setDoor(ctx, doorBlock(), false);
            openedDoor = false;
        }
        greetGuest = null;
    }

    @Override
    public String name() {
        return switch (mode) {
            case HOME   -> "evening_home";
            case TAVERN -> "evening_tavern";
            case VISIT  -> "evening_visit";
        };
    }

    // =========================================================================
    // A home that is lived in, good night, a child tucked in (bed plan rounds 8 and 9, 12-24)
    // HOME mode, and only in the villager's own house. The rules are HomeMoments, what a house has is HomeThings.
    // =========================================================================

    /** What a villager at home does besides sitting or standing about. */
    private enum HomeDoing { NONE, READ, WARM, WINDOW, TUCK_IN, TABLE }
    /** Walking to its tile, the last step onto it, the thing itself, walking back to where it sat or stood. */
    private enum HomeStep { GO, SETTLE, HOLD, BACK }

    /** Settled this long before any of it: nobody gets up the moment a chat or a meal is over. */
    private static final int HOME_SETTLE_FIRST = 40;
    /** How often an adult looks whether a child of the house has lain down. */
    private static final int TUCK_IN_LOOK_TICKS = 40;
    /** Of the free fires or windows, one of this many nearest is taken. */
    private static final int HOME_NEAREST = 3;
    /** After the last step it must be this near its tile's middle (flat, squared), or it did not get there. */
    private static final double HOME_ON_TILE_SQ = 0.16;

    /** 0 not asked yet, 1 this house is its own, 2 it is not (a villager without a bed spends the evening in the hall). */
    private int       ownHouse;
    private HomeDoing homeDoing = HomeDoing.NONE;
    private HomeStep  homeStep = HomeStep.GO;
    /** Ticks in the step it is in, and how long the thing itself lasts. */
    private int       homeTicks, homeLength;
    /** The tile it stands on for it (held like a standing spot) and the block it turns to. */
    @Nullable private BlockPos homeTile, homeThing;
    /** Tucking in: the child, its id, and whether the bend over the bed has begun (from then on the child is tucked in). */
    @Nullable private NpcEntity homeChild;
    @Nullable private UUID homeChildId;
    private boolean   homeTucked;
    private float     homeYaw;
    /** {@link VillagerBrain#pausedTicks} when it began: more of them later means a screen was open or a cleric came. */
    private long      homePauses;
    /** The chair it got up from: still held, and sat on again afterwards. */
    @Nullable private VillageChairs.Chair homeChairKept;
    @Nullable private QuietReader homeReader;
    /** At the table: what it does there, or null while it tells a story. */
    @Nullable private com.alex.test.animation.SeatWork homeWork;
    /** Told a story: how near the child must sit, and how often the teller makes another move. */
    private static final double STORY_NEAR = 3.2;
    private static final int STORY_BEAT = 66;
    private static final com.alex.test.village.social.TalkMoves.Move[] STORY_MOVES = {
            com.alex.test.village.social.TalkMoves.Move.TALK_CHAT_A, com.alex.test.village.social.TalkMoves.Move.TALK_GOSSIP,
            com.alex.test.village.social.TalkMoves.Move.TALK_SCARED, com.alex.test.village.social.TalkMoves.Move.TALK_CHAT_B,
            com.alex.test.village.social.TalkMoves.Move.TALK_SHOCK, com.alex.test.village.social.TalkMoves.Move.TALK_IDEA,
            com.alex.test.village.social.TalkMoves.Move.TALK_LAUGH, com.alex.test.village.social.TalkMoves.Move.TALK_CHEER};
    /** Tonight's choices, kept from one evening activity to the next. */
    @Nullable private HomeMoments.Round homeRound;
    /** A housemate off to bed it is waving good night now; and those it still means to, from when until when. */
    @Nullable private NpcEntity nightWaveAt;
    private final List<NightWave> nightWaves = new ArrayList<>(2);

    private record NightWave(NpcEntity goer, HomeMoments.Farewell farewell, long from, long until) {}

    private boolean inOwnHouse(Context ctx) {
        if (ownHouse == 0) {
            Building own = mode == Mode.HOME ? ctx.mgr().getAssignedBedBuilding(ctx.model().npcId) : null;
            ownHouse = own != null && own.getItemFrameId().equals(venue.getItemFrameId()) ? 1 : 2;
        }
        return ownHouse == 1;
    }

    /** Doing one of the home's small things, or waving a housemate good night. */
    private boolean homeBusy() {
        return homeDoing != HomeDoing.NONE || nightWaveAt != null;
    }

    private static long today(Context ctx) {
        return EveningSchedule.dayIndex(ctx.level().getDayTime());
    }

    /** Ticks until {@code npc} moves on from its evening spot (heads out, or goes to bed), never negative. */
    private static int ticksLeft(VillagerBrain brain, NpcEntity npc, EveningActivity e) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, brain.ticksUntilEveningMove(npc, e)));
    }

    private static void restPose(NpcEntity npc) {
        npc.setAnimation(npc.isChairSeated() ? VillagerAnimationState.CHAIR_SIT : VillagerAnimationState.IDLE);
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static void homeNote(Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " EVENING home: " + line);
    }

    /**
     * Settled in {@code home}, its own house, with nothing else on (no guest at the door, no snack, not watching a
     * guest come in, no small thing under way, no cleric, no screen open): free to wave, to begin a small thing, or
     * to go to a child's bed.
     */
    private boolean freeAtHome(ServerLevel level, Building home, VillagerBrain brain, NpcEntity self) {
        if (mode != Mode.HOME || !begun || !arrived || ownHouse != 1) return false;
        if (venue != home && !venue.getItemFrameId().equals(home.getItemFrameId())) return false;
        if (greetGuest != null || snackTimer > 0 || waveTimer > 0 || homeBusy()) return false;
        return !brain.careHoldActive() && !self.uiInteraction().isMenuOpen(self, level);
    }

    /**
     * One tick of all this for a villager settled in its own house. Null while nothing of it is going on: the evening
     * then goes on as it always did (the chair, the drift to another seat).
     */
    @Nullable
    private Status tickHome(Context ctx) {
        NpcEntity npc = ctx.npc();
        long now = ctx.level().getGameTime();
        if (nightWaveAt != null) {
            // Looks, turns, waves (NpcEntity.waveOff); a shared snack or anything else that takes the pose ends it.
            if (npc.isHeldByMove() || npc.isWaving()) return Status.RUNNING;
            nightWaveAt = null;
        }
        if (homeDoing == HomeDoing.NONE && !nightWaves.isEmpty() && startNightWave(ctx)) return Status.RUNNING;
        if (homeRound == null) homeRound = HomeMoments.round(ctx.model().npcId, today(ctx));
        if (homeDoing == HomeDoing.NONE) {
            // Told a story (the teller keeps this up): it stays and listens.
            if (npc.seatWork() == com.alex.test.animation.SeatWork.LISTEN) {
                homeRound.rest(now);
                return Status.RUNNING;
            }
            if (snackTimer > 0 || settledTicks < HOME_SETTLE_FIRST) return null;
            boolean look = Math.floorMod(now + ctx.model().npcId.hashCode(), TUCK_IN_LOOK_TICKS) == 0;
            boolean due = homeRound.due(now);
            if (!look && !due || !freeAtHome(ctx.level(), venue, ctx.brain(), npc)) return null;
            if (look && startTuckIn(ctx)) return Status.RUNNING;
            // Children go to bed long before a grown-up's first pause is over: the evening's story does not wait for it.
            if (look && !homeRound.toldStory() && startStory(ctx)) return Status.RUNNING;
            if (!due) return null;
            if (startHomeMoment(ctx)) return Status.RUNNING;
            // Nothing the house allows right now (or no time left for it): asked again after the usual pause.
            homeRound.rest(now);
            return null;
        }
        if (snackTimer > 0) {
            // A guest shares a snack: it is eaten where the villager is, and the small thing is over. Stopping a walk
            // sets the plain pose, which the snack would take for "left uneaten": the eating goes on.
            boolean eating = npc.isEating();
            endHome(ctx);
            if (eating && !npc.isEating()) npc.startEatAnimation();
            return null;
        }
        boolean paused = ctx.brain().pausedTicks(now) != homePauses;
        return homeDoing == HomeDoing.READ ? tickHomeRead(ctx, paused)
                : homeDoing == HomeDoing.TABLE ? tickHomeTable(ctx, paused) : tickHomeWalked(ctx, paused);
    }

    /** Writing, carving, mending, telling a story or sitting alone, on the chair it sits on. */
    private Status tickHomeTable(Context ctx, boolean paused) {
        NpcEntity npc = ctx.npc();
        boolean table = homeTicks % 20 != 0 || npc.tableInFront() == com.alex.test.animation.StandStyle.Table.HIGH;
        boolean heard = homeWork != null || homeChild != null && hears(npc, homeChild);
        if (paused || !table || !heard || !npc.isChairSeated() || homeTicks >= homeLength) {
            // Cut short before its middle it was no story yet.
            if (homeWork == null && homeChild != null && homeTicks * 2 >= homeLength) DiaryMoments.story(npc, homeChild);
            endHome(ctx);
            return Status.RUNNING;
        }
        if (homeWork != null) {
            npc.setSeatWork(homeWork, 10);
        } else {
            homeChild.setSeatWork(com.alex.test.animation.SeatWork.LISTEN, 10);
            npc.getLookControl().setLookAt(homeChild, 30f, 30f);
            if (homeTicks % STORY_BEAT == 0) {
                int first = Math.floorMod(npc.getUUID().hashCode() + (int) (homePauses + today(ctx)), STORY_MOVES.length);
                npc.playTalk(STORY_MOVES[(first + homeTicks / STORY_BEAT) % STORY_MOVES.length], new com.alex.test.village.social.TalkManner(
                        homeTicks / STORY_BEAT % 2 == 1, com.alex.test.village.social.TalkManner.Pace.NORMAL, true));
            }
        }
        homeTicks++;
        return Status.RUNNING;
    }

    /** Whether a child on a chair at the table can be told a story by {@code teller} (still). */
    private static boolean hears(NpcEntity teller, NpcEntity child) {
        double dx = child.getX() - teller.getX(), dz = child.getZ() - teller.getZ();
        return child.isAlive() && child.isChairSeated() && !child.isSittingDown() && Math.abs(child.getY() - teller.getY()) < 1
                && dx * dx + dz * dz < STORY_NEAR * STORY_NEAR && (child.seatWork() == com.alex.test.animation.SeatWork.LISTEN
                || child.seatWork() == null && (child.getAnimation() == VillagerAnimationState.IDLE || child.getAnimation() == VillagerAnimationState.CHAIR_SIT))
                && child.tableInFront() == com.alex.test.animation.StandStyle.Table.HIGH;
    }

    /** A child of the house at the table with nothing else on, to be told a story; or null. */
    @Nullable
    private NpcEntity listener(Context ctx) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity child = m.puppet();
            if (child == null || child.getProfession() != Profession.CHILD || !hears(ctx.npc(), child) || child.seatWork() != null) continue;
            Building theirs = ctx.mgr().getAssignedBedBuilding(m.npcId);
            if (theirs == null || !theirs.getItemFrameId().equals(venue.getItemFrameId())) continue;
            if (m.brain().currentActivity() instanceof EveningActivity evening
                    && evening.freeAtHome(ctx.level(), venue, m.brain(), child)) return child;
        }
        return null;
    }

    /** How long a story to {@code child} lasts: neither of them has to go to bed in the middle of it. 0: no time for one. */
    private int storyTicks(Context ctx, NpcEntity child) {
        int left = ticksLeft(ctx.brain(), ctx.npc(), this);
        VillagerModel theirs = ctx.mgr().getModel(child.getNpcId());
        if (theirs == null || !(theirs.brain().currentActivity() instanceof EveningActivity evening)) return 0;
        return HomeMoments.tableTicks(ctx.model().npcId, ctx.level().getGameTime(), Math.min(left, ticksLeft(theirs.brain(), child, evening)));
    }

    private boolean sitsAtTable(NpcEntity npc) {
        return npc.isChairSeated() && chair != null && npc.getProfession() != Profession.CHILD
                && npc.tableInFront() == com.alex.test.animation.StandStyle.Table.HIGH;
    }

    /** Tells a child of the house that sits at the table tonight's story, if one does and there is time for it. */
    private boolean startStory(Context ctx) {
        if (!sitsAtTable(ctx.npc())) return false;
        long now = ctx.level().getGameTime();
        if (ctx.mgr().afterEvents().mourns(venue.getItemFrameId(), now)) return false;
        NpcEntity listener = listener(ctx);
        int storyTicks = listener == null ? 0 : storyTicks(ctx, listener);
        if (storyTicks == 0) return false;
        homePauses = ctx.brain().pausedTicks(now);
        homeTicks = 0;
        homeTucked = false;
        homeChildId = null;
        homeRound.tellStory();
        beginTable(ctx, HomeMoments.Kind.STORY, listener, storyTicks);
        return true;
    }

    private void beginTable(Context ctx, HomeMoments.Kind kind, @Nullable NpcEntity listener, int tableTicks) {
        homeDoing = HomeDoing.TABLE;
        homeStep = HomeStep.HOLD;
        homeLength = tableTicks;
        homeChild = kind == HomeMoments.Kind.STORY ? listener : null;
        homeWork = switch (kind) {
            case WRITE -> com.alex.test.animation.SeatWork.WRITE;
            case CARVE -> com.alex.test.animation.SeatWork.CARVE;
            case MEND -> com.alex.test.animation.SeatWork.MEND;
            case ALONE -> com.alex.test.animation.SeatWork.ALONE;
            default -> null;
        };
        homeNote(ctx, "at the table: " + kind + " for " + tableTicks + " ticks");
    }

    /**
     * Begins the next small thing the house allows right now, every kind as likely as the others
     * ({@link HomeMoments.Round}); false when there is none, or no time for one before it leaves.
     */
    private boolean startHomeMoment(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        UUID id = ctx.model().npcId;
        long now = level.getGameTime();
        int left = ticksLeft(ctx.brain(), npc, this);
        HomeThings things = HomeThings.of(level, ctx.mgr().getGraph(), venue);

        EnumSet<HomeMoments.Kind> allowed = EnumSet.noneOf(HomeMoments.Kind.class);
        int readTicks = HomeMoments.readTicks(id, now);
        VillageChairs.Chair readOn = null;
        if (HomeMoments.fits(HomeMoments.Kind.READ, readTicks, left) && things.hasBooks(level)) {
            // On the chair it sits on; one on its feet takes a free chair for it. With no chair there is no reading.
            if (npc.isChairSeated()) {
                if (chair != null) allowed.add(HomeMoments.Kind.READ);
            } else if ((readOn = pickChair(ctx, chairs)) != null) {
                allowed.add(HomeMoments.Kind.READ);
            }
        }
        List<HomeThings.Spot> fires = HomeMoments.fits(HomeMoments.Kind.WARM, HomeMoments.WARM_TICKS, left)
                ? freeSpots(ctx, things.fires(), true) : List.of();
        List<HomeThings.Spot> windows = HomeMoments.fits(HomeMoments.Kind.WINDOW, HomeMoments.WINDOW_TICKS, left)
                ? freeSpots(ctx, things.windows(), false) : List.of();
        if (!fires.isEmpty()) allowed.add(HomeMoments.Kind.WARM);
        if (!windows.isEmpty()) allowed.add(HomeMoments.Kind.WINDOW);

        int tableTicks = HomeMoments.tableTicks(id, now, left);
        NpcEntity listener = null;
        if (tableTicks > 0 && sitsAtTable(npc)) {
            allowed.add(HomeMoments.Kind.WRITE);
            allowed.add(HomeMoments.Kind.CARVE);
            allowed.add(HomeMoments.Kind.MEND);
            if ((listener = listener(ctx)) != null && storyTicks(ctx, listener) > 0
                    && !ctx.mgr().afterEvents().mourns(venue.getItemFrameId(), now)) allowed.add(HomeMoments.Kind.STORY);
        }

        // The evening after somebody of the house died: the first at the table sits there and looks at the empty place.
        boolean alone = allowed.contains(HomeMoments.Kind.WRITE) && ctx.mgr().afterEvents().takeAlone(venue.getItemFrameId(), now);
        HomeMoments.Kind kind = alone ? HomeMoments.Kind.ALONE : homeRound != null ? homeRound.next(allowed) : null;
        if (kind == null) return false;
        homePauses = ctx.brain().pausedTicks(now);
        homeTicks = 0;
        homeTucked = false;
        homeChild = null;
        homeChildId = null;
        if (kind == HomeMoments.Kind.READ) {
            homeDoing = HomeDoing.READ;
            homeLength = readTicks;
            if (npc.isChairSeated()) {
                homeStep = HomeStep.HOLD;
            } else {
                // To a free chair by the usual walk; the reading begins once it sits.
                homeStep = HomeStep.GO;
                takeChair(ctx, readOn);
                standing = false;
                arrived = false;
                resetMove();
            }
            homeNote(ctx, "reads on its chair for " + readTicks + " ticks");
            return true;
        }
        if (kind.seated()) {
            if (alone) DiaryMoments.did(npc, DiaryMoments.What.ALONE, ctx.mgr().afterEvents().missingAt(venue.getItemFrameId()));
            beginTable(ctx, kind, listener, kind == HomeMoments.Kind.STORY ? storyTicks(ctx, listener) : tableTicks);
            return true;
        }
        boolean warm = kind == HomeMoments.Kind.WARM;
        List<HomeThings.Spot> from = warm ? fires : windows;
        HomeThings.Spot spot = from.get(npc.getRandom().nextInt(Math.min(HOME_NEAREST, from.size())));
        beginWalked(ctx, warm ? HomeDoing.WARM : HomeDoing.WINDOW, spot.tile(), spot.thing(),
                warm ? HomeMoments.WARM_TICKS : HomeMoments.WINDOW_TICKS);
        homeNote(ctx, (warm ? "warms its hands at the fire " : "looks out of the window ") + spot.thing().toShortString()
                + " from " + spot.tile().toShortString());
        return true;
    }

    /** The fires or windows of {@code spots} it could go to right now, nearest first. */
    private List<HomeThings.Spot> freeSpots(Context ctx, List<HomeThings.Spot> spots, boolean fire) {
        if (spots.isEmpty()) return List.of();
        ServerLevel level = ctx.level();
        List<HomeThings.Spot> free = new ArrayList<>();
        for (HomeThings.Spot spot : spots) {
            if (fire ? !HomeThings.burns(level, spot.thing()) : !HomeThings.isWindow(level, spot.thing())) continue;
            if (taken(ctx, spot.tile()) || !HomeThings.standable(level, ctx.mgr().getGraph(), venue, spot.tile())) continue;
            free.add(spot);
        }
        BlockPos here = ctx.npc().blockPosition();
        free.sort(Comparator.comparingDouble(spot -> spot.tile().distSqr(here)));
        return free;
    }

    /** Sets off for {@code tile}, to turn to {@code thing} there for {@code length} ticks. Its chair stays its own. */
    private void beginWalked(Context ctx, HomeDoing doing, BlockPos tile, BlockPos thing, int length) {
        NpcEntity npc = ctx.npc();
        homeDoing = doing;
        homeStep = HomeStep.GO;
        homeTicks = 0;
        homeLength = length;
        homeTile = tile.immutable();
        homeThing = thing.immutable();
        StandClaims.claim(ctx.level(), homeTile, npc.getUUID());
        if (chair != null) {
            // Up from its chair, which it keeps: getting up lets go of the chair, so it is taken again at once.
            homeChairKept = chair;
            chair = null;
            npc.standUpFromChair();
            VillageChairs.claim(ctx.level(), homeChairKept.pos(), npc.getUUID());
        }
        settleTicks = 0;
        resetMove();
    }

    /** Reading on its chair the way homework is read ({@link QuietReader}): settles with the book, reads, puts it away. */
    private Status tickHomeRead(Context ctx, boolean paused) {
        NpcEntity npc = ctx.npc();
        if (homeStep != HomeStep.HOLD) {
            // It went to a free chair for this by the usual walk; here it has arrived, on the chair or not.
            if (!npc.isChairSeated()) {
                endHome(ctx);
                return Status.RUNNING;
            }
            homeStep = HomeStep.HOLD;
            homeTicks = 0;
            homePauses = ctx.brain().pausedTicks(ctx.level().getGameTime());
            paused = false;
        }
        if (!paused && npc.isSittingDown()) return Status.RUNNING;      // the book once it sits
        // Once a second: the last bookshelf of the house may have been taken away.
        boolean noBooks = homeTicks % 20 == 19
                && !HomeThings.of(ctx.level(), ctx.mgr().getGraph(), venue).hasBooks(ctx.level());
        if (paused || noBooks || !npc.isChairSeated() || homeTicks >= homeLength) {
            endHome(ctx);
            return Status.RUNNING;
        }
        if (homeReader == null) homeReader = new QuietReader(true);
        homeReader.tick(npc, homeLength - homeTicks);
        homeTicks++;
        return Status.RUNNING;
    }

    /** To the fire, the window or the child's bed, the thing itself, and back. */
    private Status tickHomeWalked(Context ctx, boolean paused) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (homeChairKept != null) VillageChairs.claim(level, homeChairKept.pos(), npc.getUUID());
        if (homeStep == HomeStep.BACK) return tickHomeBack(ctx);
        String cut = homeTile == null ? "no tile" : paused ? "it was held up" : homeGone(ctx);
        if (cut != null) {
            turnBack(ctx, cut);
            return Status.RUNNING;
        }
        StandClaims.claim(level, homeTile, npc.getUUID());
        if (homeStep == HomeStep.GO) {
            if (++homeTicks > HomeMoments.WALK_MAX) {
                turnBack(ctx, "the way took too long");
                return Status.RUNNING;
            }
            if (!moveTo(ctx, homeTile, speed)) return Status.RUNNING;
            if (moveFailed(ctx, homeTile) || !lastStepSafe(ctx, homeTile)) {
                turnBack(ctx, "no way onto its tile");
                return Status.RUNNING;
            }
            if (ctx.model().isMoving()) ctx.model().stopMoving();
            settleTicks = 0;
            homeStep = HomeStep.SETTLE;
        }
        if (homeStep == HomeStep.SETTLE) {
            // The walk may end a step short: onto the tile's middle, so it stands one block from the thing.
            if (!settleOnto(ctx, homeTile)) return Status.RUNNING;
            double dx = homeTile.getX() + 0.5 - npc.getX(), dz = homeTile.getZ() + 0.5 - npc.getZ();
            if (dx * dx + dz * dz > HOME_ON_TILE_SQ) {
                turnBack(ctx, "it could not step onto its tile");
                return Status.RUNNING;
            }
            homeStep = HomeStep.HOLD;
            homeTicks = 0;
            // Square to the fire, the window or the bed: at a bed the thing is its pillow block, right beside the tile.
            homeYaw = (float) Math.toDegrees(Math.atan2(homeThing.getZ() - homeTile.getZ(), homeThing.getX() - homeTile.getX())) - 90f;
            beginHomeClip(ctx);
        }
        // The body is set outright every tick: the model draws no head turn, and a body left to turn by itself takes a second.
        npc.setYRot(homeYaw);
        npc.setYBodyRot(homeYaw);
        npc.setYHeadRot(homeYaw);
        npc.setXRot(0f);
        if (++homeTicks >= homeLength) {
            if (homeDoing == HomeDoing.TUCK_IN && homeTucked && homeChild != null) DiaryMoments.did(npc, DiaryMoments.What.TUCKED, homeChild.givenName());
            turnBack(ctx, null);
        }
        return Status.RUNNING;
    }

    /** Why the thing it is on its way to, or at, can no longer be done; null while it can. */
    @Nullable
    private String homeGone(Context ctx) {
        ServerLevel level = ctx.level();
        if (homeDoing == HomeDoing.WARM && !HomeThings.burns(level, homeThing)) return "the fire is out";
        if (homeDoing == HomeDoing.WINDOW && !HomeThings.isWindow(level, homeThing)) return "the window is gone";
        if (homeDoing == HomeDoing.TUCK_IN) {
            NpcEntity child = homeChild;
            if (child == null || !child.isAlive() || !child.isSleeping() || !child.getAnimation().isInBed()) {
                return "the child is up";
            }
        }
        // On the way, four times a second: somebody else got onto its tile, or the tile is no place to stand any more.
        if (homeStep != HomeStep.HOLD && level.getGameTime() % 5 == 0
                && (occupied(ctx, homeTile) || !HomeThings.standable(level, ctx.mgr().getGraph(), venue, homeTile))) {
            return "its place is taken";
        }
        return null;
    }

    /**
     * Whether the last straight step from where it stands onto {@code tile} takes its body through nothing that hurts
     * (a campfire at a corner, magma under a tile); blocks in a chunk that is not loaded count as no.
     */
    private static boolean lastStepSafe(Context ctx, BlockPos tile) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (Math.abs(npc.getY() - tile.getY()) > 1.0) return false;
        int y = tile.getY();
        return HomeMoments.stepIsSafe(npc.getX(), npc.getZ(), tile.getX(), tile.getZ(), npc.getBbWidth() / 2.0, (x, z) -> {
            BlockPos at = new BlockPos(x, y, z);
            return level.isLoaded(at)
                    && !com.alex.test.village.NavGraph.isHazard(level.getBlockState(at))
                    && !com.alex.test.village.NavGraph.isHazard(level.getBlockState(at.below()));
        });
    }

    /** On its tile and turned to the thing: the hands go out to the fire, it looks out, it bends over the bed. */
    private void beginHomeClip(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (homeDoing == HomeDoing.WARM) {
            npc.setAnimation(VillagerAnimationState.HOME_WARM);
        } else if (homeDoing == HomeDoing.WINDOW) {
            npc.setAnimation(VillagerAnimationState.HOME_WINDOW);
        } else if (homeDoing == HomeDoing.TUCK_IN) {
            // Its own quiet move (bed_tuck_in, no book), a home moment as the two above; a game without the clip: it stands.
            npc.setAnimation(VillagerAnimationState.HOME_TUCK_IN);
            homeTucked = true;
            if (homeChildId != null) HomeMoments.tuckedIn(homeChildId, ctx.model().npcId, today(ctx));
        }
    }

    /** The pose of the thing ends (book away, hands down) and a bed it did not get to is left to somebody else. */
    private void endHomeClip(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (homeReader != null) {
            homeReader.putAway(npc);
            homeReader = null;
        }
        VillagerAnimationState shown = npc.getAnimation();
        if (homeStep == HomeStep.HOLD && shown.isHomeMoment()
                && (homeDoing == HomeDoing.WARM || homeDoing == HomeDoing.WINDOW || homeDoing == HomeDoing.TUCK_IN)) {
            npc.setAnimation(VillagerAnimationState.IDLE);
        }
        if (homeDoing == HomeDoing.TUCK_IN && !homeTucked && homeChildId != null) {
            HomeMoments.gaveUpTuckIn(homeChildId, ctx.model().npcId, today(ctx), ctx.level().getGameTime());
        }
        homeChild = null;
        homeChildId = null;
    }

    /** The thing is done, or cut short ({@code why}): pose back, its tile given up, and back to where it sat or stood. */
    private void turnBack(Context ctx, @Nullable String why) {
        NpcEntity npc = ctx.npc();
        if (why != null) homeNote(ctx, "cut short (" + homeDoing + " " + homeStep + "): " + why);
        endHomeClip(ctx);
        if (homeTile != null) {
            StandClaims.release(ctx.level(), homeTile, npc.getUUID());
            homeTile = null;
        }
        if (ctx.model().isMoving()) ctx.model().stopMoving();
        resetMove();
        homeStep = HomeStep.BACK;
        homeTicks = 0;
    }

    /** Back to its chair (and onto it) or to the tile it stood on; from there the evening goes on as before. */
    private Status tickHomeBack(Context ctx) {
        BlockPos to = homeChairKept != null ? homeChairKept.approach() : target;
        boolean there = to == null || moveTo(ctx, to, speed);
        if (!there && ++homeTicks <= HomeMoments.WALK_MAX) return Status.RUNNING;
        boolean failed = !there || to != null && moveFailed(ctx, to);
        if (!there && ctx.model().isMoving()) ctx.model().stopMoving();
        VillageChairs.Chair kept = homeChairKept;
        homeChairKept = null;
        homeDoing = HomeDoing.NONE;
        homeStep = HomeStep.GO;
        homeThing = null;
        resetMove();
        if (homeRound != null) homeRound.rest(ctx.level().getGameTime());
        if (kept != null) chair = kept;
        if (failed || kept != null && !sitDown(ctx)) {
            // Its chair was taken or cannot be reached: a place is chosen as on coming home.
            releaseChair(ctx);
            arrived = false;
            pickTarget(ctx);
        }
        return Status.RUNNING;
    }

    /**
     * Whatever of this is going on ends here and now, for a chat, a meal, a guest at the door, a shared snack, bedtime,
     * a hit, an alarm or anything else that takes the villager away: pose back, book away, walk stopped, its tile and
     * the chair it kept given up, a child it had not reached left to another adult.
     */
    private void endHome(Context ctx) {
        nightWaves.clear();
        if (!homeBusy()) return;
        NpcEntity npc = ctx.npc();
        if (nightWaveAt != null) {
            nightWaveAt = null;
            npc.leaveGreeting();
            if (npc.isWaving()) restPose(npc);
        }
        if (homeDoing == HomeDoing.NONE) return;
        endHomeClip(ctx);
        if (homeTile != null) {
            StandClaims.release(ctx.level(), homeTile, npc.getUUID());
            homeTile = null;
        }
        if (homeChairKept != null) {
            VillageChairs.release(ctx.level(), homeChairKept.pos(), npc.getUUID());
            homeChairKept = null;
        }
        // Only a walk under way is stopped: stopping sets the plain pose, which would end a snack it is eating.
        if (homeDoing != HomeDoing.READ && homeDoing != HomeDoing.TABLE && ctx.model().isMoving()) ctx.model().stopMoving();
        if (homeDoing == HomeDoing.TABLE) {
            npc.setSeatWork(null, 0);
            if (homeChild != null && homeChild.seatWork() == com.alex.test.animation.SeatWork.LISTEN) homeChild.setSeatWork(null, 0);
            if (homeWork == null && npc.getAnimation().isTalk() && npc.isChairSeated()) restPose(npc);
            homeChild = null;
            homeWork = null;
        }
        resetMove();
        homeDoing = HomeDoing.NONE;
        homeStep = HomeStep.GO;
        homeThing = null;
        if (homeRound != null) homeRound.rest(ctx.level().getGameTime());
    }

    // --- Good night ---------------------------------------------------------------

    /**
     * {@code ctx}'s villager goes to bed now (the brain has just decided it). If it is in its own house, every
     * housemate still up there with nothing else on means to wave it good night, once a night for each pair: the nearest
     * first, the others one after another, and each only while it sees it ({@link #startNightWave}).
     */
    static void goodNight(Context ctx) {
        NpcEntity goer = ctx.npc();
        if (goer == null) return;
        UUID goerId = ctx.model().npcId;
        Building home = ctx.mgr().getAssignedBedBuilding(goerId);
        if (home == null || !home.isValid() || !isInHouse(ctx, home, goer)) return;
        long day = today(ctx);
        // Once a night: one that gets up again and goes back to bed is not waved to a second time.
        if (!HomeMoments.firstGoodNight(goerId, goerId, day)) return;
        List<VillagerModel> up = new ArrayList<>();
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == goer || !other.isAlive() || other.isSleeping()) continue;
            // One that waves somebody else good night just now does this one after it.
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || e.nightWaveAt == null && !e.freeAtHome(ctx.level(), home, m.brain(), other)
                    || !home.getItemFrameId().equals(e.venue.getItemFrameId())) continue;
            if (HomeMoments.firstGoodNight(m.npcId, goerId, day)) up.add(m);
        }
        up.sort(java.util.Comparator.comparingDouble(m -> m.puppet().distanceToSqr(goer)));
        long now = ctx.level().getGameTime();
        int[] at = HomeMoments.waveTimes(up.size(), goer.getRandom()::nextInt);
        HomeMoments.Farewell farewell = new HomeMoments.Farewell();
        for (int i = 0; i < at.length; i++)
            ((EveningActivity) up.get(i).brain().currentActivity()).nightWaves.add(
                    new NightWave(goer, farewell, now + at[i], now + at[i] + HomeMoments.WAVE_PATIENCE));
    }

    /** Its good night to a housemate that goes to bed, once its turn has come, it is free and has it in sight; dropped when that takes too long. */
    private boolean startNightWave(Context ctx) {
        NpcEntity npc = ctx.npc();
        long now = ctx.level().getGameTime();
        nightWaves.removeIf(w -> now > w.until || !w.goer.isAlive() || w.goer.isSleeping());
        for (NightWave w : nightWaves) {
            if (now < w.from || !npc.canPlayShort() || !freeAtHome(ctx.level(), venue, ctx.brain(), npc)
                    || !seesGoer(npc, w.goer) || !w.farewell.begin(now, npc.getRandom()::nextInt)) continue;
            nightWaves.remove(w);
            nightWaveAt = w.goer;
            npc.waveOff(w.goer);
            ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " EVENING home: waves good night to "
                    + shortId(w.goer.getNpcId()));
            return true;
        }
        return false;
    }

    private static boolean seesGoer(NpcEntity npc, NpcEntity goer) {
        return Math.abs(goer.getY() - npc.getY()) <= HomeMoments.WAVE_HEIGHT
                && goer.distanceToSqr(npc) <= HomeMoments.WAVE_RANGE * HomeMoments.WAVE_RANGE
                && npc.headReaches(goer.getX(), goer.getZ()) && npc.hasLineOfSight(goer);
    }

    /** Spending its evening in {@code home}, or standing or sitting in it. */
    private static boolean isInHouse(Context ctx, Building home, NpcEntity npc) {
        if (ctx.brain().currentActivity() instanceof EveningActivity e && e.mode == Mode.HOME && e.arrived
                && e.venue.getItemFrameId().equals(home.getItemFrameId())) return true;
        java.util.Set<BlockPos> floor = home.getNavMeshBlocks();
        return floor.contains(com.alex.test.village.NavGraph.feetCell(npc)) || floor.contains(npc.blockPosition())
                || npc.isChairSeated() && home.isInRoom(npc.blockPosition());
    }

    // --- A child is tucked in -------------------------------------------------------

    /**
     * A child of this house has lain down in its bed and nobody has been to it tonight: this villager, an adult,
     * sets off for a free tile beside the bed's pillow if it is the free adult of the house nearest to it. False when
     * there is no such child, no free tile beside its pillow (the move is made for those two tiles only: that look
     * uses up one of the night's tries), no time, or another adult is nearer.
     */
    private boolean startTuckIn(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.getProfession() == Profession.CHILD) return false;
        ServerLevel level = ctx.level();
        // As long for everybody: like the fire and the window, it is not slowed for a sad villager.
        int length = HomeMoments.TUCK_IN_TICKS;
        if (!HomeMoments.tuckInFits(length, ticksLeft(ctx.brain(), npc, this))) return false;
        long now = level.getGameTime(), day = today(ctx);
        UUID me = ctx.model().npcId;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity child = m.puppet();
            if (child == null || child == npc || !child.isAlive() || child.getProfession() != Profession.CHILD) continue;
            // Lying still, not on its way into the bed or bouncing on it: the next look finds it.
            if (!child.isSleeping() || !child.getAnimation().isBedSleep()) continue;
            Building theirs = ctx.mgr().getAssignedBedBuilding(m.npcId);
            if (theirs == null || !theirs.getItemFrameId().equals(venue.getItemFrameId())) continue;
            if (!HomeMoments.tuckInOpen(m.npcId, day, now)) continue;
            BlockPos bed = child.getSleepingPos().orElse(null);
            if (bed == null || !nearestForTuckIn(ctx, bed)) continue;
            BlockPos pillow = pillowBlock(level, bed);
            BlockPos tile = pillow == null ? null : pillowTile(ctx, pillow);
            if (tile == null) {
                // Nowhere to stand beside its pillow. A bed that can never be reached is not looked at all evening:
                // this look was one of tonight's two tries, and the next comes 200 ticks later at the soonest.
                HomeMoments.noPlaceForTuckIn(m.npcId, day, now);
                homeNote(ctx, "no free tile beside the pillow of " + shortId(m.npcId) + ": not tucked in for now");
                continue;
            }
            if (!HomeMoments.takeTuckIn(m.npcId, me, day, now)) continue;
            homePauses = ctx.brain().pausedTicks(now);
            homeTucked = false;
            homeChild = child;
            homeChildId = m.npcId;
            // The thing it turns to is the pillow block: from a tile beside it that is square to the bed.
            beginWalked(ctx, HomeDoing.TUCK_IN, tile, pillow, length);
            homeNote(ctx, "goes to tuck in " + shortId(m.npcId) + " from " + tile.toShortString());
            return true;
        }
        return false;
    }

    /** Whether no other free adult of the house, with time for it, is nearer to {@code bed} than this villager. */
    private boolean nearestForTuckIn(Context ctx, BlockPos bed) {
        UUID me = ctx.model().npcId;
        double mine = ctx.npc().blockPosition().distSqr(bed);
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive() || other.isSleeping()
                    || other.getProfession() == Profession.CHILD) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || !e.freeAtHome(ctx.level(), venue, m.brain(), other)) continue;
            if (!HomeMoments.tuckInFits(HomeMoments.TUCK_IN_TICKS, ticksLeft(m.brain(), other, e))) continue;
            double theirs = other.blockPosition().distSqr(bed);
            if (theirs < mine || theirs == mine && m.npcId.compareTo(me) < 0) return false;
        }
        return true;
    }

    /** The head block (where the pillow is) of the bed that has a block at {@code bed}; null when no bed is there. */
    @Nullable
    private static BlockPos pillowBlock(ServerLevel level, BlockPos bed) {
        if (!level.isLoaded(bed)) return null;
        BlockState state = level.getBlockState(bed);
        if (!(state.getBlock() instanceof net.minecraft.world.level.block.BedBlock)) return null;
        return state.getValue(net.minecraft.world.level.block.BedBlock.PART)
                == net.minecraft.world.level.block.state.properties.BedPart.FOOT
                ? bed.relative(state.getValue(net.minecraft.world.level.block.BedBlock.FACING)) : bed;
    }

    /**
     * A free floor tile of the house on either side of the pillow block {@code pillow}
     * ({@link HomeMoments#bedsideTiles}: those two and no others, the tuck-in is made for them). Null when neither
     * is free and a place to stand.
     */
    @Nullable
    private BlockPos pillowTile(Context ctx, BlockPos pillow) {
        ServerLevel level = ctx.level();
        if (!level.isLoaded(pillow)) return null;
        BlockState state = level.getBlockState(pillow);
        if (!(state.getBlock() instanceof net.minecraft.world.level.block.BedBlock)) return null;
        Direction toHead = state.getValue(net.minecraft.world.level.block.BedBlock.FACING);
        for (int[] step : HomeMoments.bedsideTiles(toHead.getStepX(), toHead.getStepZ())) {
            BlockPos tile = pillow.offset(step[0], 0, step[1]);
            if (!taken(ctx, tile) && HomeThings.standable(level, ctx.mgr().getGraph(), venue, tile)) return tile;
        }
        return null;
    }

    // =========================================================================
    // Choosing where to be
    // =========================================================================

    /** The first place in the venue: a free chair, else standing where that is allowed. */
    private void pickTarget(Context ctx) {
        releaseChair(ctx);
        releaseStand(ctx);
        standing = false;
        picks++;
        if (mode == Mode.VISIT) {
            VillageChairs.Chair near = chairNearHost(ctx);
            if (near != null) {
                takeChair(ctx, near);
                return;
            }
            // No chair within talking range: stand beside the host rather
            // than sit across the room where the two could never chat.
            BlockPos beside = tileBesideHost(ctx);
            if (beside != null) {
                standOn(ctx, beside);
                return;
            }
        }
        // A host just back from the door sits down near its guest.
        if (mode == Mode.HOME && sitNear != null) {
            VillageChairs.Chair near = chairNear(ctx, sitNear);
            sitNear = null;
            if (near != null) {
                takeChair(ctx, near);
                return;
            }
        }
        boolean sit = mode != Mode.HOME || ctx.npc().getRandom().nextFloat() < HOME_SIT_CHANCE;
        VillageChairs.Chair next = sit ? pickChair(ctx, chairs) : null;
        if (next != null) {
            takeChair(ctx, next);
            return;
        }
        if (mode == Mode.TAVERN) {
            if (standingRoomLeft(ctx)) {
                standing = true;
                standOn(ctx, standingTile(ctx));
                return;
            }
            VillageChairs.Chair outside = pickChair(ctx, outdoorChairs);
            if (outside != null) {
                takeChair(ctx, outside);
                return;
            }
            full = true;
            target = null;
            return;
        }
        standOn(ctx, standingTile(ctx));
    }

    /**
     * Every so often: a seated villager may move to another free chair (more
     * often towards company), a standing one takes a chair that has come
     * free, or else shifts to stand beside someone else.
     */
    private void drift(Context ctx) {
        driftIn = driftDelay(ctx);
        if (chair != null) {
            // A guest sat out of talking range of its host moves closer when it can.
            if (mode == Mode.VISIT && !nearHost(ctx, chair.pos())) {
                VillageChairs.Chair near = chairNearHost(ctx);
                if (near != null && !near.pos().equals(chair.pos())) {
                    ctx.npc().standUpFromChair();
                    releaseChair(ctx);
                    takeChair(ctx, near);
                    arrived = false;
                    resetMove();
                    return;
                }
            }
            float moveChance = mode == Mode.HOME ? 0.3f : 0.45f;
            if (ctx.npc().getRandom().nextFloat() >= moveChance) return;
            // A guest sitting outside moves in when a chair inside frees up.
            boolean outside = outdoorChairs.contains(chair);
            VillageChairs.Chair next = pickChair(ctx, chairs);
            if (next == null && outside) next = pickChair(ctx, outdoorChairs);
            if (next == null || next.pos().equals(chair.pos())) return;
            ctx.npc().standUpFromChair();
            releaseChair(ctx);
            takeChair(ctx, next);
            standing = false;
            arrived = false;
            resetMove();
            return;
        }
        // On its feet: a chair that has come free first; one in a standing group only now and then (plan R3).
        boolean grouped = mode == Mode.TAVERN && standing && inGroup(ctx);
        VillageChairs.Chair free = !grouped
                || ctx.npc().getRandom().nextInt(TavernLifeBalance.GROUP_CHAIR_ONE_IN) == 0
                ? pickChair(ctx, chairs) : null;
        if (free != null) {
            takeChair(ctx, free);
            standing = false;
            arrived = false;
            resetMove();
            return;
        }
        if (ctx.npc().getRandom().nextBoolean()) return;
        BlockPos next = standingTile(ctx);
        // In a group: a new tile within the same group would only be a shuffle sideways; it stays instead.
        if (grouped && next != null && near(List.of(next), ctx.npc().blockPosition()) > 0) return;
        if (next != null && !next.equals(target)) {
            standOn(ctx, next);
            arrived = false;
            resetMove();
        }
    }

    private void takeChair(Context ctx, VillageChairs.Chair next) {
        chair = next;
        VillageChairs.claim(ctx.level(), next.pos(), ctx.npc().getUUID());
        target = next.approach();
        releaseStand(ctx);
    }

    /**
     * Standing guests the tavern allows tonight, from its open floor (standing guests plan R2, 12-21; was 0-3 rolled):
     * {places, open tiles}. See {@link TavernTables#standingRoom}.
     */
    static int[] standingRoom(Context ctx, Building tavern, long day) {
        int swing = EveningSchedule.sharedRoll(tavern.getItemFrameId(), day, SALT_STANDERS,
                2 * TavernLifeBalance.STAND_NIGHT_SWING + 1) - TavernLifeBalance.STAND_NIGHT_SWING;
        return TavernTables.standingRoom(ctx.level(), ctx.mgr().getGraph(), tavern, day,
                () -> SocializeActivity.venueChairs(ctx, tavern, 0), swing);
    }

    static int standingAllowance(Context ctx, Building tavern, long day) {
        return standingRoom(ctx, tavern, day)[0];
    }

    /** For /vtest tavern info: tonight's standing room and how much of it is used. */
    static String standingLine(Context ctx, Building tavern) {
        long day = EveningSchedule.dayIndex(ctx.level().getDayTime());
        int[] room = standingRoom(ctx, tavern, day);
        int standers = 0;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            if (m.brain().currentActivity() instanceof EveningActivity e && e.venue == tavern && e.isTavernStander()) standers++;
        }
        return "Standing room tonight: " + standers + " of " + room[0] + " places taken (" + room[1]
                + " open floor tiles, 1 place per " + TavernLifeBalance.STAND_TILES_PER_GUEST + ", "
                + TavernLifeBalance.STAND_MIN + "-" + TavernLifeBalance.STAND_MAX + ")";
    }

    /**
     * How many guests the tavern holds at once tonight: its own chairs,
     * tonight's standing room and the chairs outside within
     * {@value #TAVERN_OUTDOOR_CHAIRS} blocks of the door. One chair scan,
     * done once a night by the guest list.
     */
    static int tavernCapacity(Context ctx, Building tavern, long day) {
        return SocializeActivity.venueChairs(ctx, tavern, TAVERN_OUTDOOR_CHAIRS).size()
                + standingAllowance(ctx, tavern, day);
    }

    /** Whether the tavern still has standing room tonight for one more guest. */
    private boolean standingRoomLeft(Context ctx) {
        long day = EveningSchedule.dayIndex(ctx.level().getDayTime());
        int allowed = standingAllowance(ctx, venue, day);
        if (allowed <= 0) return false;
        int standers = 0;
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            if (m.puppet() == ctx.npc()) continue;
            if (m.brain().currentActivity() instanceof EveningActivity e
                    && e.venue == venue && e.isTavernStander()) standers++;
        }
        return standers < allowed;
    }

    /** A tile to stand on: beside somebody when possible, else near the usual corner. */
    private BlockPos standingTile(Context ctx) {
        // R6: an adult at the tavern often heads for a free spot beside a bar counter, to lean on it.
        if (mode == Mode.TAVERN && TavernLife.mayHoldTankard(ctx.npc())
                && ctx.npc().getRandom().nextFloat() < TavernLifeBalance.COUNTER_SPOT_CHANCE) {
            BlockPos bar = freeCounterTile(ctx);
            if (bar != null) return bar;
        }
        boolean social = style != Style.STAND || ctx.npc().getRandom().nextBoolean();
        // Standing guests plan R3: join a standing group before standing beside somebody seated.
        BlockPos group = mode == Mode.TAVERN && social ? groupTile(ctx) : null;
        if (group != null) return group;
        BlockPos mingle = social ? tileBesideSomeone(ctx) : null;
        return mingle != null ? mingle : pickTile(ctx);
    }

    // ---- Standing guests plan R3: standing groups ----------------------------------------------------------

    /** Where the tavern's other standing guests stand, or are walking to. */
    private List<BlockPos> standerSpots(Context ctx) {
        List<BlockPos> out = new ArrayList<>();
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive()) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e) || e.venue != venue || !e.isTavernStander()) continue;
            out.add(e.standSpot != null ? e.standSpot : other.blockPosition());
        }
        return out;
    }

    /** Of {@code spots}, how many are within talking distance of {@code at} (flat, a block up or down). */
    private static int near(List<BlockPos> spots, BlockPos at) {
        int n = 0;
        for (BlockPos s : spots) {
            if (Math.abs(s.getY() - at.getY()) > 1) continue;
            double dx = s.getX() - at.getX(), dz = s.getZ() - at.getZ();
            if (dx * dx + dz * dz <= MAX_MINGLE_SQ) n++;
        }
        return n;
    }

    /** Standing with somebody (another stander within talking distance), or at the bar. */
    private boolean inGroup(Context ctx) {
        BlockPos here = ctx.npc().blockPosition();
        return near(standerSpots(ctx), here) > 0 || TavernTables.spotAt(ctx.level(), here) != null;
    }

    /** Not where a guest stands to sit down (table tops are already off limits). */
    private boolean groupTileOk(Context ctx, BlockPos tile) {
        for (VillageChairs.Chair c : chairs) if (c.approach().equals(tile)) return false;
        return true;
    }

    /**
     * A free tile right beside another stander (side by side first, so a face-to-face clink fits, else corner to corner),
     * on its level, where the group would not go over {@link TavernLifeBalance#GROUP_MAX}. Null with no stander or no room.
     */
    @Nullable
    private BlockPos groupTile(Context ctx) {
        List<BlockPos> members = standerSpots(ctx);
        if (members.isEmpty()) return null;
        java.util.Set<BlockPos> tiles = venue.getNavMeshBlocks();
        List<BlockPos> beside = new ArrayList<>(), corner = new ArrayList<>();
        for (BlockPos m : members) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos t = m.offset(dx, 0, dz);
                    if (!tiles.contains(t) || members.contains(t) || offLimits(ctx, t) || !groupTileOk(ctx, t)) continue;
                    if (near(members, t) >= TavernLifeBalance.GROUP_MAX) continue;
                    (dx == 0 || dz == 0 ? beside : corner).add(t);
                }
            }
        }
        List<BlockPos> from = !beside.isEmpty() ? beside : corner;
        return from.isEmpty() ? null : from.get(ctx.npc().getRandom().nextInt(from.size()));
    }

    /** Back on its feet after a chat: stays where it stands if that is a good tile in a group and there is room. */
    private boolean keepGroupTile(Context ctx) {
        BlockPos here = ctx.npc().blockPosition();
        if (!venue.getNavMeshBlocks().contains(here) || offLimits(ctx, here) || !groupTileOk(ctx, here)) return false;
        if (near(standerSpots(ctx), here) == 0 || !standingRoomLeft(ctx)) return false;
        picks++;
        standing = true;
        standOn(ctx, here);
        return true;
    }

    /** Arrived on its standing tile: onto the tile's middle (so a face-to-face clink fits) when already close to it. */
    private void settleOnTarget(Context ctx) {
        NpcEntity npc = ctx.npc();
        faceIn = 0;
        if (target == null || target.getY() != npc.blockPosition().getY()) return;
        double dx = target.getX() + 0.5 - npc.getX(), dz = target.getZ() + 0.5 - npc.getZ();
        if (dx * dx + dz * dz > TavernLifeBalance.GROUP_SNAP_MAX * TavernLifeBalance.GROUP_SNAP_MAX) return;
        npc.setPos(target.getX() + 0.5, npc.getY(), target.getZ() + 0.5);
    }

    /** Turns, a little each tick, to the middle of the standers round it. Not mid-doing, mid-pair or at the bar. */
    private void faceGroup(Context ctx) {
        NpcEntity npc = ctx.npc();
        // Greeting somebody: it is turned to them.
        if (npc.isChairSeated() || npc.isHeldByMove() || tavernLife.busy(npc) || TavernMoments.inPair(npc)) return;
        // Watching a guest come in or an arm wrestle close by: those turn the head each tick, and turning here too would jitter.
        if (waveTimer > 0 || npc.looksElsewhere() || TavernMoments.boutNear(npc, ctx.level().getGameTime(), TavernLifeBalance.WATCH_RADIUS) != null) return;
        if (--faceIn <= 0) {
            faceIn = TavernLifeBalance.GROUP_FACE_REFRESH_TICKS;
            faceYaw = Float.NaN;
            BlockPos here = npc.blockPosition();
            if (TavernTables.spotAt(ctx.level(), here) != null) return;   // at the bar: the lean decides
            double x = 0, z = 0;
            int n = 0;
            for (BlockPos s : standerSpots(ctx)) {
                if (near(List.of(s), here) == 0) continue;
                x += s.getX() + 0.5;
                z += s.getZ() + 0.5;
                n++;
            }
            if (n == 0) return;
            x /= n;
            z /= n;
            if ((x - npc.getX()) * (x - npc.getX()) + (z - npc.getZ()) * (z - npc.getZ()) < 0.01) return;
            faceYaw = (float) Math.toDegrees(Math.atan2(z - npc.getZ(), x - npc.getX())) - 90f;
        }
        if (Float.isNaN(faceYaw)) return;
        // After a look at something the body has gone where the head was, and only its facing says it still stands to the group.
        if (Math.abs(Mth.wrapDegrees(npc.yBodyRot - npc.getYRot())) > 2f) npc.setYRot(npc.yBodyRot);
        if (Math.abs(Mth.wrapDegrees(faceYaw - npc.getYRot())) < 2f) return;
        TavernMoments.turnToward(npc, faceYaw, TavernLifeBalance.STAND_TURN_PER_TICK);
    }

    /** A free tile beside one of the tavern's counters, or null. */
    @Nullable
    private BlockPos freeCounterTile(Context ctx) {
        List<BlockPos> free = new ArrayList<>();
        for (TavernTables.CounterSpot s : TavernTables.counterSpots(ctx.level(), venue)) {
            if (!taken(ctx, s.tile()) && !tableTop(ctx, s.tile())) free.add(s.tile());
        }
        return free.isEmpty() ? null : free.get(ctx.npc().getRandom().nextInt(free.size()));
    }

    /**
     * A free chair from {@code from}: near the bard for a listener, beside
     * somebody for a sociable villager, else nearest the usual corner on most
     * nights.
     */
    @Nullable
    private VillageChairs.Chair pickChair(Context ctx, List<VillageChairs.Chair> from) {
        if (from.isEmpty()) return null;
        BlockPos mine = ctx.npc().seatedChairPos();
        List<VillageChairs.Chair> free = new ArrayList<>();
        List<VillageChairs.Chair> social = new ArrayList<>();
        for (VillageChairs.Chair c : from) {
            if (!c.pos().equals(mine)
                    && !VillageChairs.isFreeFor(ctx.level(), c.pos(), ctx.npc().getUUID())) continue;
            free.add(c);
            if (style != Style.STAND && hasCompanyNear(ctx, c.pos(), 6.25)) social.add(c);
        }
        if (free.isEmpty()) return null;
        if (listensToBard) {
            BlockPos bard = bardPos(ctx);
            if (bard != null) {
                List<VillageChairs.Chair> near = new ArrayList<>();
                for (VillageChairs.Chair c : free) {
                    if (c.pos().distManhattan(bard) <= BARD_LISTEN_RADIUS) near.add(c);
                }
                if (!near.isEmpty()) return near.get(ctx.npc().getRandom().nextInt(near.size()));
            }
        }
        List<VillageChairs.Chair> pool = social.isEmpty() ? free : social;
        if (favouriteNight && favourite != null && ctx.npc().getRandom().nextFloat() < 0.7f) {
            return pool.stream().min(Comparator.comparingDouble(c -> c.pos().distSqr(favourite))).orElse(null);
        }
        return pool.get(ctx.npc().getRandom().nextInt(pool.size()));
    }

    @Nullable
    private static VillageChairs.Chair chairAt(List<VillageChairs.Chair> list, BlockPos pos) {
        for (VillageChairs.Chair c : list) if (c.pos().equals(pos)) return c;
        return null;
    }

    /** A free floor tile, drawn near the usual corner on most nights. */
    @Nullable
    private BlockPos pickTile(Context ctx) {
        List<BlockPos> tiles = new ArrayList<>(venue.getNavMeshBlocks());
        if (tiles.isEmpty()) return null;
        if (favouriteNight && favourite != null && ctx.npc().getRandom().nextFloat() < 0.6f) {
            tiles.sort(Comparator.comparingDouble(t -> t.distSqr(favourite)));
            int limit = Math.min(tiles.size(), 6);
            for (int i = 0; i < limit; i++) {
                BlockPos t = tiles.get(ctx.npc().getRandom().nextInt(limit));
                if (!offLimits(ctx, t)) return t;
            }
        }
        // Every try taken: the first tried that is no table top (off the tables, 12-21), else the first tried.
        BlockPos fallback = null, anyTile = null;
        for (int attempt = 0; attempt < SPOT_TRIES; attempt++) {
            BlockPos t = tiles.get(ctx.npc().getRandom().nextInt(tiles.size()));
            if (anyTile == null) anyTile = t;
            if (offLimits(ctx, t)) {
                if (fallback == null && !tableTop(ctx, t)) fallback = t;
                continue;
            }
            return t;
        }
        return fallback != null ? fallback : anyTile;
    }

    /** A free venue tile a conversation's distance from somebody already settled here. */
    @Nullable
    private BlockPos tileBesideSomeone(Context ctx) {
        List<NpcEntity> company = new ArrayList<>();
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive()) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || e.venue != venue || !e.arrived) continue;
            company.add(other);
        }
        if (company.isEmpty()) return null;
        NpcEntity pick = company.get(ctx.npc().getRandom().nextInt(company.size()));
        List<BlockPos> near = new ArrayList<>();
        for (BlockPos t : venue.getNavMeshBlocks()) {
            if (Math.abs(t.getY() - pick.getBlockY()) > 1) continue;
            double dx = t.getX() + 0.5 - pick.getX(), dz = t.getZ() + 0.5 - pick.getZ();
            double flat = dx * dx + dz * dz;
            if (flat >= MIN_MINGLE_SQ && flat <= MAX_MINGLE_SQ && !offLimits(ctx, t)) near.add(t);
        }
        return near.isEmpty() ? null : near.get(ctx.npc().getRandom().nextInt(near.size()));
    }

    /** Where a bard playing its evening set stands, if one is. */
    @Nullable
    private static BlockPos bardPos(Context ctx) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity bard = m.puppet();
            if (bard != null && bard.isAlive()
                    && m.brain().currentActivity() instanceof BardActivity set && set.isEveningSet()) {
                return bard.blockPosition();
            }
        }
        return null;
    }

    /**
     * This villager's usual part of the venue: a tile picked from its id, the
     * same on every evening. Tiles are sorted first so the pick does not
     * depend on hash-set order.
     */
    @Nullable
    private BlockPos favouriteSpot(Context ctx) {
        List<BlockPos> tiles = new ArrayList<>(venue.getNavMeshBlocks());
        if (tiles.isEmpty()) return null;
        tiles.sort(Comparator.comparingInt((BlockPos p) -> p.getX())
                .thenComparingInt(p -> p.getZ()).thenComparingInt(p -> p.getY()));
        long salt = venue.getItemFrameId().getLeastSignificantBits();
        return tiles.get(ctx.brain().eveningSchedule().lastingRoll(salt, tiles.size()));
    }

    private boolean hasCompanyNear(Context ctx, BlockPos pos, double flatSq) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive()) continue;
            if (Math.abs(other.getY() - pos.getY()) > 1.5) continue;
            double dx = other.getX() - (pos.getX() + 0.5), dz = other.getZ() - (pos.getZ() + 0.5);
            if (dx * dx + dz * dz <= flatSq) return true;
        }
        return false;
    }

    /** The standing spot this villager holds, if it is not on a chair. */
    @Nullable private BlockPos standSpot;

    /** Stand on {@code tile}: it becomes the target and this villager's claimed spot. */
    private void standOn(Context ctx, @Nullable BlockPos tile) {
        target = tile;
        claimStand(ctx, tile);
    }

    /** Claim a spot to stand on without changing the target (the door tiles). */
    private void claimStand(Context ctx, @Nullable BlockPos tile) {
        releaseStand(ctx);
        if (tile == null) return;
        standSpot = tile.immutable();
        StandClaims.claim(ctx.level(), standSpot, ctx.npc().getUUID());
    }

    private void releaseStand(Context ctx) {
        if (standSpot == null) return;
        StandClaims.release(ctx.level(), standSpot, ctx.npc().getUUID());
        standSpot = null;
    }

    /**
     * Taken, a table top (off the tables, 12-21: every venue), or (standing guests plan R2) a tile by the tavern's door,
     * kept free for coming and going.
     */
    private boolean offLimits(Context ctx, BlockPos tile) {
        return mode == Mode.TAVERN && TavernTables.byDoor(venue, tile) || tableTop(ctx, tile) || taken(ctx, tile);
    }

    /** On top of a table, a counter or a bench: never a spot to stand on (off the tables plan R1, 12-21). */
    private static boolean tableTop(Context ctx, BlockPos tile) {
        return TableTops.isTop(ctx.level(), ctx.mgr().getGraph(), tile);
    }

    /** Somebody stands there, or has claimed it on the way. */
    private static boolean taken(Context ctx, BlockPos tile) {
        return occupied(ctx, tile) || !StandClaims.isFreeFor(ctx.level(), tile, ctx.npc().getUUID());
    }

    private static boolean occupied(Context ctx, BlockPos tile) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other == null || other == ctx.npc() || !other.isAlive()) continue;
            if (other.blockPosition().equals(tile)) return true;
        }
        return false;
    }

    /** Seated villagers stay a good while (1,000-2,000 ticks at home); standing ones move sooner. */
    private int driftDelay(Context ctx) {
        boolean seated = chair != null || ctx.npc().isChairSeated();
        // Standing guests plan R3: a stander in a group or at the bar stays about as long as a sitter.
        if (!seated && mode == Mode.TAVERN && standing && inGroup(ctx)) {
            return TavernLifeBalance.GROUP_STAY_MIN_TICKS + ctx.npc().getRandom().nextInt(
                    TavernLifeBalance.GROUP_STAY_MAX_TICKS - TavernLifeBalance.GROUP_STAY_MIN_TICKS + 1);
        }
        if (seated) {
            return mode == Mode.HOME
                    ? 1_000 + ctx.npc().getRandom().nextInt(1_001)
                    : 600 + ctx.npc().getRandom().nextInt(601);
        }
        return (mode == Mode.HOME ? 300 : 200) + ctx.npc().getRandom().nextInt(300);
    }

    private boolean sitDown(Context ctx) {
        if (ctx.npc().distanceToSqr(chair.pos().getCenter()) > SIT_REACH_SQ) return false;
        if (!chair.pos().equals(ctx.npc().seatedChairPos())
                && !VillageChairs.isFreeFor(ctx.level(), chair.pos(), ctx.npc().getUUID())) return false;
        return ctx.npc().sitOnChair(chair.pos());
    }

    private void releaseChair(Context ctx) {
        if (chair == null) return;
        VillageChairs.release(ctx.level(), chair.pos(), ctx.npc().getUUID());
        chair = null;
    }

    // =========================================================================
    // House chair counts, for the brain's guest limit
    // =========================================================================

    private record HouseChairs(long at, List<VillageChairs.Chair> chairs) {}
    private static final Map<UUID, HouseChairs> HOUSE_CHAIRS = new HashMap<>();
    /** Chairs this far (flat) from a host, on its floor, are its guests' seats. */
    private static final double GUEST_SEAT_RADIUS_SQ = 36.0;
    private static final UUID NOBODY = new UUID(0L, 0L);

    /** The chairs in {@code venue}; scanned at most once a minute per building. */
    private static List<VillageChairs.Chair> houseChairs(Context ctx, Building venue) {
        long now = ctx.level().getGameTime();
        HouseChairs cached = HOUSE_CHAIRS.get(venue.getItemFrameId());
        if (cached != null && now >= cached.at() && now - cached.at() < CHAIR_COUNT_TICKS) return cached.chairs();
        List<VillageChairs.Chair> chairs = SocializeActivity.venueChairs(ctx, venue, 0);
        HOUSE_CHAIRS.put(venue.getItemFrameId(), new HouseChairs(now, chairs));
        return chairs;
    }

    /** Chairs in {@code venue}; scanned at most once a minute per building. */
    static int chairCount(Context ctx, Building venue) {
        return houseChairs(ctx, venue).size();
    }

    /**
     * A house's guest seats: its chairs within 6 blocks of an awake host
     * and on the host's floor (not the bedroom upstairs), as {total, free}.
     * Free means nobody sits there or is on the way to it.
     */
    static int[] guestSeats(Context ctx, Building house, List<NpcEntity> hosts) {
        int total = 0, free = 0;
        for (VillageChairs.Chair c : houseChairs(ctx, house)) {
            boolean near = false;
            for (NpcEntity host : hosts) {
                double dx = host.getX() - (c.pos().getX() + 0.5), dz = host.getZ() - (c.pos().getZ() + 0.5);
                if (dx * dx + dz * dz <= GUEST_SEAT_RADIUS_SQ && Math.abs(host.getBlockY() - c.pos().getY()) <= 1) {
                    near = true;
                    break;
                }
            }
            if (!near) continue;
            total++;
            if (VillageChairs.isFreeFor(ctx.level(), c.pos(), NOBODY)) free++;
        }
        return new int[] {total, free};
    }
}
