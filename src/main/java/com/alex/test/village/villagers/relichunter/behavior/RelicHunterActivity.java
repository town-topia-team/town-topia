package com.alex.test.village.villagers.relichunter.behavior;

import com.alex.test.Tr;
import com.alex.test.animation.BrushShow;
import com.alex.test.animation.DelverShow;
import com.alex.test.animation.MinerSwing;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.TickStagger;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.tokens.PlayerGear;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.miner.MinerBalance;
import com.alex.test.village.villagers.miner.MinerHit;
import com.alex.test.village.villagers.miner.PickaxeUtils;
import com.alex.test.village.villagers.miner.behavior.MinerActivity;
import com.alex.test.village.villagers.relichunter.BrushSupply;
import com.alex.test.village.villagers.relichunter.Columns;
import com.alex.test.village.villagers.relichunter.DigOrder;
import com.alex.test.village.villagers.relichunter.DigSites;
import com.alex.test.village.villagers.relichunter.DigWorld;
import com.alex.test.village.villagers.relichunter.FindTable;
import com.alex.test.village.villagers.relichunter.PickaxeSupply;
import com.alex.test.village.villagers.relichunter.PotSale;
import com.alex.test.village.villagers.relichunter.RelicFinds;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.tools.GetToolActivity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.PotDecorations;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Relic Hunter's working day at its Dig Site.
 *
 * <p>Each pass it picks one thing, in this order: bank a full pack, sell a
 * pot to a visiting merchant, make something at the site's workshop
 * ({@link WorkshopWork}), one batch at its grindstone a session
 * ({@link GrindWork}; more only while the pit has no work), get a brush,
 * hang missing ladder rungs, and
 * otherwise dig the next block {@link DigOrder} names: top layer first,
 * the block under its own feet last. A dug block is gone; the block
 * itself (if kept) and anything found in it go in the pack.
 *
 * <p>Earth it brushes. Natural stone it cuts with a pickaxe (2026-12-21, "Cutting
 * Stone", {@link PickaxeSupply}), at the Miner's pace for that pickaxe; it goes for the
 * pickaxe when the next block is stone. With only one of the two tools it digs what
 * that one digs.
 *
 * <p>Walking in and out of the pit is the shared walker's: the ladder is a
 * plain ladder to it. After hanging rungs it waits until the map has taken
 * them in before walking.
 */
public final class RelicHunterActivity extends WorkActivity {

    /** Blocks brushed before it banks what it found and calls it a shift. */
    private static final int ACTIONS_PER_SESSION = 24;
    /** Carried finds worth an early trip to storage. */
    private static final int DEPOSIT_LOAD = 12;
    /** From this close (blocks, flat) to a block's middle it brushes without walking. */
    private static final double REACH = 2.3;
    /** After going for a brush or a pickaxe it does not set out for one again this soon (ticks). */
    private static final long TOOL_RETRY_TICKS = 600L;
    /** Brushing and cutting are made for the block right beside it: from further off, or on top of the block, it takes a step first if it can. */
    private static final double BESIDE_FROM = 0.6, BESIDE_TO = 1.5;
    /** Where the bristles are, blocks ahead of its feet: on top of a block, and against the side of one before its chest. */
    private static final double BRUSH_AHEAD = 1.05, BRUSH_AHEAD_HIGH = 0.5, BRUSH_UP_HIGH = 1.5;
    /** Walks that end out of reach before a block is left for a while. */
    private static final int MAX_WALK_FAILS = 3;
    /** How long a block it could not reach is left alone. */
    private static final long SKIP_TICKS = 2400L;
    /** Ticks per rung hung. */
    private static final int RUNG_TICKS = 10;
    /** Brush or pickaxe stays in its hand this long past its last tick at a block. */
    private static final int TOOL_SHOWN_TICKS = 10;
    /** It shuffles onto the middle of its cell in at the most this many ticks, this far a tick (blocks). */
    private static final int SETTLE_TICKS = 12;
    private static final double SETTLE_STEP = 0.06;
    /** Longest wait for the map to take in new rungs. */
    private static final int NAV_WAIT_TICKS = 400;
    /** How far (flat) from the ladder it may stand to hang rungs. */
    private static final double RUNG_REACH = 16.0;
    private static final float WALK_SPEED = 0.55f;

    /** Blocks being brushed now, by whom: two Relic Hunters never brush one block. Server thread only. */
    private static final Map<Long, Claim> CLAIMED = new HashMap<>();
    /**
     * A mark older than this is free: a hunter whose work was dropped without
     * its stop never clears its own, and that block would never be brushed
     * (the pit never "dug out", no druid, the hunter trying and failing).
     */
    private static final long CLAIM_TICKS = 1200L;
    /** Empty pack slots needed to brush: the block and up to two finds, none dropped. */
    private static final int ROOM_TO_BRUSH = 3;

    /**
     * Blocks a Relic Hunter could not reach, and until when its column is left alone. Kept past the work session:
     * a new one started ten seconds later, tried the same block again and held the site, so no druid came.
     */
    private static final Map<Long, Long> SKIPPED = new HashMap<>();

    private record Claim(UUID hunter, long since) {}

    private enum Phase { CHOOSE, WALK, BRUSH, LIFT, SHOW, RUNGS, NAV_WAIT, WORKSHOP_WALK, WORKSHOP, GRIND_WALK, GRIND }

    /** It lifts a piece of the old golem out of the ground for so long; the piece comes free, and is up over its head, at these ticks. */
    private static final int LIFT_TICKS = VillagerAnimationState.WORK_BLEND_TICKS + VillagerAnimationState.cycleTicks(VillagerAnimationState.RELIC_LIFT),
            LIFT_FREE = VillagerAnimationState.WORK_BLEND_TICKS + 22, LIFT_UP = VillagerAnimationState.WORK_BLEND_TICKS + 40;
    /** The piece that lay in the last block, until it has been held up. It is written down already ({@link com.alex.test.village.golem.GolemBook}). */
    @Nullable private com.alex.test.village.golem.GolemPart piece;

    private Phase phase = Phase.CHOOSE;
    @Nullable private DigSiteBuilding site;
    @Nullable private Activity sub;
    private boolean finishAfterSub;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos block;
    private int walkFails;
    private int timer;
    @Nullable private WorkshopWork.Job job;
    @Nullable private GrindWork.Job grind;
    /** A batch whose stone is being fetched: walked to straight after the fetch. */
    @Nullable private GrindWork.Job grindFetched;
    /** One grinding batch a work session before the pit; more only while the pit has no work. */
    private boolean groundThisSession;
    /** After a walk to the grindstone failed: no grinding until then. */
    private long grindSkipUntil;
    /** The block it works at (table, furnace, grindstone), its own from setting out to the end; the tile it stands on there, and whether it does. */
    @Nullable private CraftingStation station;
    /** That tile, held as the block is: nobody else stands in the same spot. */
    @Nullable private CraftingStation place;
    @Nullable private BlockPos stand;
    private boolean there;
    /** Not beside that block on a level with it (a step in the way): the moves made for it would hang in the air, so it makes the old one. */
    private boolean plain;
    /** The move it makes there now, how many ticks into it, and which version. */
    @Nullable private VillagerAnimationState playing;
    private int moveTicks, version;
    /** How often it has begun its piece of work at the table anew, after it was held up. */
    private int begunAnew;
    /** The move of a batch of bricks it is at ({@link DelverShow#kilnMove}), below 0 before the first. */
    private int kilnMove;
    /** The block in hand is stone, cut with the pickaxe. */
    private boolean cutting;
    /** Ticks into the block in hand; the pickaxe's hits it takes, how many have landed, and how fast it swings. */
    private int workedTicks, hits, landed;
    private float swingSpeed;
    /** The ticks it has been held up in all, as it last took this block up: more by now, and its arms have dropped meanwhile. */
    private long pausedBefore;
    /** Whether it was sad then: a sad one works slower, and so do its moves. */
    private boolean sadBefore;
    /** The stone has gone with the last hit, and the swing is played to its end. */
    private boolean followingThrough;
    /** Brush or pickaxe still in hand and at work: from one block it goes straight on to the next. */
    private boolean atWork;
    /** What came out of the block in hand, for it to show (it is in the pack already), and what kind; of two, the rarer. */
    private ItemStack found = ItemStack.EMPTY;
    private FindTable.Kind foundKind = FindTable.Kind.NONE;
    /** The block it shows cracks on. */
    @Nullable private BlockPos cracked;
    /** No new trip for a brush, or for a pickaxe, before then. */
    private long brushTripAt, pickaxeTripAt;
    private int actions;
    private boolean worked;
    private final TickStagger.RetryGate chooseGate = new TickStagger.RetryGate();

    // =========================================================================
    // WorkActivity contract
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        if (!settings(ctx).getBool(RelicHunterSettingsSchema.WORK_ENABLED)) return Status.DONE;

        if (sub != null) {
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            sub.stop(ctx);
            if (sub instanceof PotSale sale && sale.sold()) worked = true;
            sub = null;
            if (status == Status.DONE) chooseGate.progressed();
            if (finishAfterSub) return Status.DONE;
        }

        if (move != null) {
            Status status = move.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            move.stop(ctx);
            move = null;
            if (phase == Phase.WALK) {
                if (block != null && inReach(ctx, block)) {
                    startBrush(ctx);
                } else {
                    walkFailed(ctx, status);
                }
                return Status.RUNNING;
            }
            if (phase == Phase.WORKSHOP_WALK) {
                if (job != null && ctx.npc().blockPosition().distSqr(job.station()) <= 9.0) {
                    startWorkshop(ctx);
                } else {
                    leaveStation(ctx);
                    diary(ctx, "RELIC could not reach the workshop " + (job == null ? "" : job.station().toShortString()));
                    if (job != null) SKIPPED.put(job.station().asLong(), ctx.level().getGameTime() + SKIP_TICKS);
                    job = null;
                    phase = Phase.CHOOSE;
                }
                return Status.RUNNING;
            }
            if (phase == Phase.GRIND_WALK) {
                if (grind != null && ctx.npc().blockPosition().distSqr(grind.station()) <= 9.0) {
                    startGrind(ctx);
                } else {
                    leaveStation(ctx);
                    diary(ctx, "RELIC could not reach the grindstone " + (grind == null ? "" : grind.station().toShortString()));
                    grindSkipUntil = ctx.level().getGameTime() + SKIP_TICKS;
                    grind = null;
                    phase = Phase.CHOOSE;
                }
                return Status.RUNNING;
            }
            phase = Phase.CHOOSE;
            return Status.RUNNING;
        }

        return switch (phase) {
            case BRUSH -> tickBrush(ctx);
            case LIFT -> tickLift(ctx);
            case SHOW -> tickShow(ctx);
            case RUNGS -> tickRungs(ctx);
            case NAV_WAIT -> tickNavWait(ctx);
            case WORKSHOP -> tickWorkshop(ctx);
            case GRIND -> tickGrind(ctx);
            default -> {
                Status status = chooseNext(ctx);
                if (phase != Phase.BRUSH) rest(ctx);      // not straight on to another block
                yield status;
            }
        };
    }

    @Override
    protected void doStop(Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        releaseBlock(ctx);
        atWork = followingThrough = false;
        if (phase == Phase.LIFT) ctx.npc().setBuildLoad(null, null);
        // called away with it in the hands: the piece is the village's already, only the news is still to be told
        if (piece != null && (phase != Phase.LIFT || timer < LIFT_UP)) tellPiece(ctx);
        piece = null;
        if (phase == Phase.SHOW) ctx.npc().setCookProp(ItemStack.EMPTY);
        found = ItemStack.EMPTY;
        ctx.npc().clearDisplayItem();
        leaveStation(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
        phase = Phase.CHOOSE;
        job = null;
        grind = null;
        grindFetched = null;
        groundThisSession = false;
    }

    @Override
    public boolean isMovingPhase() {
        return move != null;
    }

    @Override
    public boolean allowsRoutineInterruption() {
        return phase != Phase.BRUSH && phase != Phase.LIFT && phase != Phase.SHOW && phase != Phase.RUNGS && phase != Phase.WORKSHOP && phase != Phase.GRIND;
    }

    // =========================================================================
    // Choosing
    // =========================================================================

    private Status chooseNext(Context ctx) {
        if (!chooseGate.tryPass(ctx.level().getGameTime(), ctx.npc().getId())) return Status.RUNNING;
        long now = ctx.level().getGameTime();
        NpcEntity npc = ctx.npc();
        site = DigSites.siteFor(ctx.mgr(), npc.getNpcId(), now, true);
        if (site == null) return depositOrFinish(ctx);
        if (grindFetched != null) {
            // Stone just fetched for the grindstone: there before the bank check
            // below could take it back to storage (Strong Back fetches 12).
            GrindWork.Job fetched = grindFetched;
            grindFetched = null;
            Status walking = walkToGrind(ctx, site, fetched);
            if (walking != null) return walking;
        }
        if (actions >= ACTIONS_PER_SESSION || DepositActivity.countDepositable(ctx) >= DEPOSIT_LOAD
                || emptySlots(npc) < ROOM_TO_BRUSH) {
            return depositOrFinish(ctx);
        }

        // Pot sales and the workshop (on the rim) go on while a druid fills the pit.
        PotSale sale = PotSale.next(ctx);
        if (sale != null) return startSub(sale);

        WorkshopWork.Job next = WorkshopWork.next(ctx, site);
        if (next != null && hasPlace(ctx, site, next.station())) {
            Status fetch = fetchFor(ctx, next.needs());
            if (fetch != null) return fetch;
            if (goTo(ctx, site, next.station())) {
                job = next;
                phase = Phase.WORKSHOP_WALK;
                npc.setActivityLabel(next.describe());
                return Status.RUNNING;
            }
        }

        // One grinding batch a session before the pit (12-21); further ones
        // below, only where the pit has no work for it.
        if (!groundThisSession) {
            Status grinding = tryGrind(ctx, site, now);
            if (grinding != null) return grinding;
        }

        noteCutting(ctx, site, now);
        if (DigSites.druidHere(site, now)) {
            if (wantsPit(ctx, site)) DigSites.hunterWants(site, now);
            return grindOrFinish(ctx, site, now);
        }

        if (BrushSupply.brushSlot(npc) < 0 && now >= brushTripAt
                && GetToolActivity.canAcquire(ctx, BrushSupply.REQUIREMENT)) {
            brushTripAt = now + TOOL_RETRY_TICKS;
            return startSub(new GetToolActivity(BrushSupply.REQUIREMENT));
        }
        boolean brush = BrushSupply.brushSlot(npc) >= 0;
        boolean pickaxe = PickaxeSupply.slot(npc) >= 0;
        boolean pickaxeToGet = !pickaxe && now >= pickaxeTripAt && couldCut(ctx);
        if (!brush && !pickaxe && !pickaxeToGet) return grindOrFinish(ctx, site, now);

        List<BlockPos> rungs = DigWorld.missingRungs(ctx.level(), site);
        if (!rungs.isEmpty()) {
            if (BrushSupply.ladders(npc) > 0) {
                BlockPos top = site.ladderTop();
                if (top != null && horizontalDistance(npc, top) > RUNG_REACH) {
                    phase = Phase.CHOOSE;
                    move = new MoveActivity(top, WALK_SPEED);
                    return Status.RUNNING;
                }
                phase = Phase.RUNGS;
                timer = RUNG_TICKS;
                npc.setActivityLabel("hang ladder");
                return Status.RUNNING;
            }
            int fetchable = WorkshopWork.fetchable(ctx, Items.LADDER);
            if (fetchable > 0) {
                return startSub(FetchFromStorageActivity.forItem(new ItemStack(Items.LADDER),
                        Math.min(fetchable, Math.min(BrushSupply.LADDERS_KEPT, rungs.size() + 4)), "fetch_ladders"));
            }
            // No ladder to be had: the way down (or back up) is not whole, so no digging.
            return grindOrFinish(ctx, site, now);
        }

        BlockPos next2 = nextBlock(ctx, site, now, brush, pickaxe || pickaxeToGet);
        if (next2 == null) return grindOrFinish(ctx, site, now);
        if (Columns.key(next2.getX(), next2.getZ()) == site.ladderColumn() && BrushSupply.ladders(npc) <= 0) {
            // The rung for it first: with that block gone and no ladder in its pack it could not climb out to get one.
            return startSub(FetchFromStorageActivity.forItem(new ItemStack(Items.LADDER),
                    Math.min(WorkshopWork.fetchable(ctx, Items.LADDER), 5), "fetch_ladders"));
        }
        boolean stone = !DigWorld.isSoil(ctx.level().getBlockState(next2));
        if (stone && !pickaxe) {
            pickaxeTripAt = now + TOOL_RETRY_TICKS;
            return startSub(new GetToolActivity(PickaxeSupply.REQUIREMENT));
        }
        block = next2;
        CLAIMED.put(block.asLong(), new Claim(npc.getNpcId(), now));
        walkFails = 0;
        npc.setActivityLabel(stone ? "cut stone" : "brush the dig");
        double away = horizontalDistance(npc, block);
        // Not from a step higher either: the brush would go through the air above the block.
        if (inReach(ctx, block) && away >= BESIDE_FROM && away <= BESIDE_TO && npc.getY() - (block.getY() + 1) < 0.5) {
            startBrush(ctx);
            return Status.RUNNING;
        }
        BlockPos stand = standFor(ctx, site, block);
        phase = Phase.WALK;
        // Onto the very cell: a walk otherwise ends up to a block short, and it would brush the air.
        move = new MoveActivity(stand, WALK_SPEED, true, true);
        return Status.RUNNING;
    }

    private Status startSub(Activity activity) {
        sub = activity;
        finishAfterSub = false;
        return Status.RUNNING;
    }

    /**
     * Starts a grinding batch: fetches the stone first, or walks to the
     * grindstone. Null when there is none to do, the grindstone could not be
     * reached a short while ago, or the pack has no room for the stone and
     * what grinding turns up.
     */
    @Nullable
    private Status tryGrind(Context ctx, DigSiteBuilding site, long now) {
        if (now < grindSkipUntil) return null;
        // A slot for the stone, and room for the batch and its finds (never dropped).
        if (emptySlots(ctx.npc()) < ROOM_TO_BRUSH + 1) return null;
        GrindWork.Job next = GrindWork.next(ctx, site);
        if (next == null || !hasPlace(ctx, site, next.station())) return null;
        Status fetch = fetchFor(ctx, next.needs());
        if (fetch != null) {
            // Straight to the grindstone once it is back (chooseNext), past the
            // bank check that would carry the stone back to storage first.
            grindFetched = next;
            return fetch;
        }
        return walkToGrind(ctx, site, next);
    }

    /** Walks to the grindstone with the stone in the pack, or null when the stone or the room is not there. */
    @Nullable
    private Status walkToGrind(Context ctx, DigSiteBuilding site, GrindWork.Job next) {
        int need = next.needs().getOrDefault(next.input(), 0);
        if (BrushSupply.count(ctx.npc(), next.input()) < need) return null;
        if (emptySlots(ctx.npc()) < ROOM_TO_BRUSH) return null;
        if (!next.station().equals(site.grindstone())) return null;
        if (!goTo(ctx, site, next.station())) return null;
        grind = next;
        groundThisSession = true;
        phase = Phase.GRIND_WALK;
        ctx.npc().setActivityLabel(next.describe());
        return Status.RUNNING;
    }

    /** Where the pit has no work: grind if there is grinding, else bank and stop. */
    private Status grindOrFinish(Context ctx, DigSiteBuilding site, long now) {
        Status grinding = tryGrind(ctx, site, now);
        return grinding != null ? grinding : depositOrFinish(ctx);
    }

    private Status depositOrFinish(Context ctx) {
        actions = 0;
        groundThisSession = false;
        if (DepositActivity.countDepositable(ctx) > 0) {
            sub = new DepositActivity();
            finishAfterSub = true;
            return Status.RUNNING;
        }
        return worked ? Status.DONE : Status.FAILED;
    }

    /** A fetch for the first thing a job lacks in the pack, or null when it has it all (or none can be had). */
    @Nullable
    private Status fetchFor(Context ctx, Map<Item, Integer> needs) {
        for (Map.Entry<Item, Integer> need : needs.entrySet()) {
            int carried = BrushSupply.count(ctx.npc(), need.getKey());
            if (carried >= need.getValue()) continue;
            int fetchable = WorkshopWork.fetchable(ctx, need.getKey());
            if (fetchable <= 0) return null;
            return startSub(FetchFromStorageActivity.forItem(new ItemStack(need.getKey()),
                    Math.min(fetchable, need.getValue() - carried),
                    "fetch_" + BuiltInRegistries.ITEM.getKey(need.getKey()).getPath()));
        }
        return null;
    }

    /**
     * The next block to dig with these tools: its own strip first, then any other free block of the pit.
     * Never one that would cut off anybody in the pit, itself included.
     */
    @Nullable
    private BlockPos nextBlock(Context ctx, DigSiteBuilding site, long now, boolean brush, boolean pickaxe) {
        // One from later than now is from another world, opened before this one.
        CLAIMED.values().removeIf(claim -> now - claim.since() > CLAIM_TICKS || claim.since() > now);
        DigWorld grid = new DigWorld(ctx.level(), brush, pickaxe);
        BlockPos feet = ctx.npc().blockPosition();
        UUID me = ctx.npc().getNpcId();
        Set<Long> zone = DigSites.zoneOf(site, me, now);
        DigOrder.Ladder ladder = DigWorld.ladder(ctx.level(), site);
        Set<Long> people = DigWorld.peopleIn(ctx.level(), site);
        int limitY = DigSites.brushLimitY(ctx.mgr(), site);
        boolean rung = hasRung(ctx);
        BlockPos found = pick(grid, site, diggable(site, zone, now, rung), feet, me, ladder, limitY, people);
        if (found == null && zone != site.pitCells()) {
            found = pick(grid, site, diggable(site, site.pitCells(), now, rung), feet, me, ladder, limitY, people);
        }
        return found;
    }

    /** Has a ladder, or can fetch one. */
    private static boolean hasRung(Context ctx) {
        return BrushSupply.ladders(ctx.npc()) > 0 || WorkshopWork.fetchable(ctx, Items.LADDER) > 0;
    }

    /** {@link #withoutSkipped}, and without the ladder's own column while there is no rung to hang where its block was. */
    private static Set<Long> diggable(DigSiteBuilding site, Set<Long> zone, long now, boolean rung) {
        Set<Long> left = withoutSkipped(zone, now);
        if (rung || !left.contains(site.ladderColumn())) return left;
        left = new HashSet<>(left);
        left.remove(site.ladderColumn());
        return left;
    }

    /** {@code zone} less the columns whose block somebody could not reach a short while ago. */
    private static Set<Long> withoutSkipped(Set<Long> zone, long now) {
        SKIPPED.values().removeIf(until -> until <= now || until > now + SKIP_TICKS);
        if (SKIPPED.isEmpty()) return zone;
        Set<Long> left = new HashSet<>(zone);
        for (long at : SKIPPED.keySet()) left.remove(Columns.key(BlockPos.getX(at), BlockPos.getZ(at)));
        return left;
    }

    @Nullable
    private BlockPos pick(DigWorld grid, DigSiteBuilding site, Set<Long> zone, BlockPos feet, UUID me,
                          DigOrder.Ladder ladder, int limitY, Set<Long> people) {
        Set<Long> left = new HashSet<>(zone);
        for (int tries = 0; tries < 12 && !left.isEmpty(); tries++) {
            Optional<int[]> next = DigOrder.next(grid, site.pitCells(), left, site.rimY(), limitY,
                    feet.getX(), feet.getZ(), ladder, people);
            if (next.isEmpty()) return null;
            int[] b = next.get();
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            Claim holder = CLAIMED.get(pos.asLong());
            if (holder == null || holder.hunter().equals(me)) return pos;
            left.remove(Columns.key(b[0], b[2]));
        }
        return null;
    }

    /**
     * Where to stand to dig {@code target}: a pit column beside it, nearest the Relic
     * Hunter, that it can walk out of again; else on the block itself ({@link DigOrder#stand}).
     */
    private static BlockPos standFor(Context ctx, DigSiteBuilding site, BlockPos target) {
        BlockPos feet = ctx.npc().blockPosition();
        int[] stand = DigOrder.stand(new DigWorld(ctx.level(), true, true), site.pitCells(), site.rimY(),
                DigSites.brushLimitY(ctx.mgr(), site), DigWorld.ladder(ctx.level(), site),
                new int[] {target.getX(), target.getY(), target.getZ()}, feet.getX(), feet.getY(), feet.getZ());
        return new BlockPos(stand[0], stand[1], stand[2]);
    }

    private static int emptySlots(NpcEntity npc) {
        int empty = 0;
        for (int i = 0; i < com.alex.test.entity.inventory.InventoryManager.SIZE; i++) {
            if (npc.getInventory().getSlot(i).isEmpty()) empty++;
        }
        return empty;
    }

    /** Close enough to dig {@code target}: a brush up to chest height, a pickaxe a block higher ({@link DigWorld#standBelow}). */
    private static boolean inReach(Context ctx, BlockPos target) {
        NpcEntity npc = ctx.npc();
        double dx = npc.getX() - (target.getX() + 0.5), dz = npc.getZ() - (target.getZ() + 0.5);
        double dy = npc.getY() - (target.getY() + 1);
        int below = DigWorld.isSoil(ctx.level().getBlockState(target))
                ? DigWorld.EARTH_STAND_BELOW : DigWorld.STONE_STAND_BELOW;
        return dx * dx + dz * dz <= REACH * REACH && dy >= -below - 0.2 && dy <= 1.2;
    }

    private static double horizontalDistance(NpcEntity npc, BlockPos pos) {
        double dx = npc.getX() - (pos.getX() + 0.5), dz = npc.getZ() - (pos.getZ() + 0.5);
        return Math.sqrt(dx * dx + dz * dz);
    }

    private void walkFailed(Context ctx, Status status) {
        if (++walkFails >= MAX_WALK_FAILS || status == Status.FAILED && walkFails >= 2) {
            if (block != null) {
                diary(ctx, "RELIC could not reach " + block.toShortString() + ", left for now");
                SKIPPED.put(block.asLong(), ctx.level().getGameTime() + SKIP_TICKS);
            }
            releaseBlock(ctx);
            phase = Phase.CHOOSE;
            return;
        }
        // Onto the very cell this time: the loose arrival, a block short, is out of reach from the lowest stands.
        if (site != null && block != null) move = new MoveActivity(standFor(ctx, site, block), WALK_SPEED, true, true);
    }

    /**
     * A rim tile beside {@code block}, or null: on a level with it before one a step lower (its moves are made for a block that
     * stands on its own floor), then in front of a furnace's mouth or a grindstone's wheel, then nearest the Relic Hunter.
     * Never one another stands on: in a corner the table and the grindstone may share a tile.
     */
    @Nullable
    private static BlockPos standBeside(Context ctx, DigSiteBuilding site, BlockPos block) {
        BlockState state = ctx.level().getBlockState(block);
        net.minecraft.core.Direction front = state.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)
                ? state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) : null;
        boolean wheel = state.getBlock() instanceof net.minecraft.world.level.block.GrindstoneBlock;
        BlockPos best = null;
        double bestCost = 0;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos beside = block.relative(dir);
            BlockPos tile = site.rimTiles().contains(beside) ? beside : site.rimTiles().contains(beside.below()) ? beside.below() : null;
            if (tile == null || busy(ctx, tile) || builtOn(ctx, tile)) continue;
            boolean before = front == null || (wheel ? dir.getAxis() == front.getAxis() : dir == front);
            double cost = (tile.getY() == block.getY() ? 0 : 2.0E6) + (before ? 0 : 1.0E6)
                    + Math.min(9.0E5, tile.distSqr(ctx.npc().blockPosition()));
            if (best == null || cost < bestCost) {
                best = tile;
                bestCost = cost;
            }
        }
        return best;
    }

    /** Somebody built on the tile since the site was last looked over: no place to stand. */
    private static boolean builtOn(Context ctx, BlockPos tile) {
        return ctx.level().getBlockState(tile).isSuffocating(ctx.level(), tile)
                || ctx.level().getBlockState(tile.above()).isSuffocating(ctx.level(), tile.above());
    }

    /** The block is free, so is a tile beside it, and nobody failed to get there a short while ago. Asks nothing of the world: it may be far away. */
    private static boolean hasPlace(Context ctx, DigSiteBuilding site, BlockPos block) {
        long until = SKIPPED.getOrDefault(block.asLong(), 0L), now = ctx.level().getGameTime();
        if (busy(ctx, block) || until > now && until <= now + SKIP_TICKS) return false;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos beside = block.relative(dir);
            BlockPos tile = site.rimTiles().contains(beside) ? beside : site.rimTiles().contains(beside.below()) ? beside.below() : null;
            if (tile != null && !busy(ctx, tile)) return true;
        }
        return false;
    }

    /** Another villager is at that block or on the way to it. */
    private static boolean busy(Context ctx, BlockPos block) {
        UUID holder = ctx.mgr().getClaims().holder(block);
        if (holder == null || holder.equals(ctx.model().npcId)) return false;
        com.alex.test.village.VillagerModel other = ctx.mgr().getModel(holder);
        NpcEntity body = other == null ? null : other.puppet();
        return body != null && body.isAlive();
    }

    /** Sets out for the tile beside {@code block}, which is its own from now on; false when there is no tile or somebody else has the block. */
    private boolean goTo(Context ctx, DigSiteBuilding site, BlockPos block) {
        leaveStation(ctx);
        BlockPos beside = standBeside(ctx, site, block);
        CraftingStation next = new CraftingStation(block);
        if (beside == null) {
            // Built on all round: left for now, or it would set out for it again and again.
            if (hasPlace(ctx, site, block)) SKIPPED.put(block.asLong(), ctx.level().getGameTime() + SKIP_TICKS);
            return false;
        }
        if (!next.tryClaim(ctx)) return false;
        station = next;
        stand = beside;
        place = new CraftingStation(beside);
        place.tryClaim(ctx);
        // Onto the very tile: a walk otherwise ends up to a block short of it.
        move = new MoveActivity(beside, WALK_SPEED, true, true);
        return true;
    }

    /** Done there, or called away: the block is free for the next one, and nothing in its hands. */
    private void leaveStation(Context ctx) {
        if (station != null) {
            station.release(ctx);
            ctx.npc().setCookProp(ItemStack.EMPTY);
        }
        if (place != null) place.release(ctx);
        place = null;
        station = null;
        stand = null;
        there = plain = false;
        playing = null;
    }

    /** Every tick of the work there: on the middle of its tile and square to the block. False while it is still getting there. */
    private boolean atStation(Context ctx) {
        if (station == null || stand == null) return true;
        NpcEntity npc = ctx.npc();
        if (!there) {
            // The walk ended short of it: no straight line from there, the pit may lie between. It works from where it is.
            boolean blocked = builtOn(ctx, stand);
            boolean near = !blocked && horizontalDistance(npc, stand) <= 1.5 && Math.abs(npc.getY() - stand.getY()) <= 0.6;
            if (near && !station.settle(ctx, stand)) return false;
            there = true;
            ctx.model().stopMoving();
            plain = blocked || horizontalDistance(npc, stand) >= 0.9 || Math.abs(npc.getY() - station.table().getY()) > 0.2;
        }
        if (plain) CraftingStation.face(npc, station.table());
        else CraftingStation.holdPlace(npc, stand, station.table());
        return true;
    }

    /** Its hands are not in the move any more: not begun, or somebody spoke to it meanwhile, or it became sad (and slower) or cheered up. */
    private boolean outOfMove(Context ctx) {
        return playing == null || ctx.npc().getAnimation() != playing
                || ctx.level().getGameTime() - ctx.clock() != pausedBefore || sadBefore != ctx.npc().isSad();
    }

    /** Begins a move at the block, with {@code shown} the thing it is about ({@link NpcEntity#setCookProp}). */
    private void play(Context ctx, VillagerAnimationState state, ItemStack shown) {
        play(ctx, state, shown, 1f);
    }

    private void play(Context ctx, VillagerAnimationState state, ItemStack shown, float speed) {
        playing = state;
        moveTicks = 0;
        pausedBefore = ctx.level().getGameTime() - ctx.clock();
        sadBefore = ctx.npc().isSad();
        ctx.npc().setCookProp(shown);
        ctx.npc().startWorkAnimation(state, speed * MinerActivity.pace(ctx));
    }

    // =========================================================================
    // Brushing earth, cutting stone
    // =========================================================================

    private void startBrush(Context ctx) {
        if (block == null) return;
        cutting = !DigWorld.isSoil(ctx.level().getBlockState(block));
        workedTicks = landed = 0;
        followingThrough = false;
        found = ItemStack.EMPTY;
        atWork = true;
        ctx.model().stopMoving();                          // first: it also puts him back to standing still
        if (cutting) {
            startCut(ctx);
            return;
        }
        phase = Phase.BRUSH;
        timer = RelicHunterBalance.brushTicks(level(ctx));
        takeUp(ctx, BrushSupply.brush(ctx.npc()));
    }

    /** Tool in hand and the move from its start: for a new block, and for the rest of one after it was held up. */
    private void takeUp(Context ctx, @Nullable ItemStack tool) {
        NpcEntity npc = ctx.npc();
        pausedBefore = ctx.level().getGameTime() - ctx.clock();
        sadBefore = npc.isSad();
        if (tool != null) npc.holdDisplayItem(tool, ctx.level().getGameTime() + TOOL_SHOWN_TICKS);
        // As fast as the server really runs: a busy one counts the strokes slower than the screens play them.
        float pace = MinerActivity.pace(ctx);
        if (cutting) npc.startMinerSwing(swingSpeed * pace);
        else npc.startBrushing(BrushShow.state(block.getY() - feetY(npc)), pace);
    }

    /**
     * Goes on with a block after it was held up (somebody spoke to it, a cleric tended it): its arms dropped, and the
     * strokes on screen no longer fall with the count here. Nothing of the block is lost but the hit it was in.
     */
    private void goOn(Context ctx) {
        if (!cutting) {
            workedTicks = 0;
            takeUp(ctx, BrushSupply.brush(ctx.npc()));
            return;
        }
        int done = Math.round(landed * MinerSwing.TICKS / swingSpeed);
        timer += workedTicks - done;
        workedTicks = done;
        takeUp(ctx, ctx.npc().getInventory().getSlot(PickaxeSupply.slot(ctx.npc())));
    }

    /**
     * Its first ticks at a block it shuffles onto the middle of its cell: a walk ends up to half a block off, and brush
     * and pickaxe then come down beside the block. Not on the block itself, nor off the edge of anything: its own cell only.
     */
    private void settle(NpcEntity npc) {
        if (block == null || workedTicks > SETTLE_TICKS) return;
        BlockPos at = npc.blockPosition();
        if (at.getX() == block.getX() && at.getZ() == block.getZ()) return;
        double dx = at.getX() + 0.5 - npc.getX(), dz = at.getZ() + 0.5 - npc.getZ(), far = Math.sqrt(dx * dx + dz * dz);
        if (far < 0.02) return;
        double go = Math.min(1, SETTLE_STEP / far);
        npc.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(dx * go, 0, dz * go));
    }

    /** The height of the cell its feet are in; on a path or farmland that is the one above the block's. */
    private static int feetY(NpcEntity npc) {
        return net.minecraft.util.Mth.floor(npc.getY() + 0.2);
    }

    /** The Miner's swing, as many hits as he needs for the block with this pickaxe. */
    private void startCut(Context ctx) {
        NpcEntity npc = ctx.npc();
        int slot = PickaxeSupply.slot(npc);
        if (slot < 0) {
            endBrush(ctx);
            return;
        }
        ItemStack pickaxe = npc.getInventory().getSlot(slot);
        double efficiency = PickaxeUtils.efficiencyLevel(ctx.level(), pickaxe);
        phase = Phase.BRUSH;
        timer = MinerBalance.mineTicks(pickaxe.getItem(), efficiency);
        hits = MinerSwing.hits(timer, MinerBalance.playbackSpeed(pickaxe.getItem(), efficiency));
        swingSpeed = MinerSwing.speed(timer, hits);
        takeUp(ctx, pickaxe);
    }

    private Status tickBrush(Context ctx) {
        // Shown for as long as it works: a sad one takes longer than the block's time.
        ctx.npc().extendDisplayItem(ctx.level().getGameTime() + TOOL_SHOWN_TICKS);
        if (followingThrough) {
            ctx.npc().setAnimation(VillagerAnimationState.MINE);
            if (--timer <= 0) endBrush(ctx);
            return Status.RUNNING;
        }
        if (block == null || site == null || !site.isValid()) {
            endBrush(ctx);
            return Status.RUNNING;
        }
        BlockState state = ctx.level().getBlockState(block);
        boolean canGoOn = cutting ? DigWorld.isStone(ctx.level(), block, state) && PickaxeSupply.slot(ctx.npc()) >= 0
                : DigWorld.isSoil(state) && BrushSupply.brushSlot(ctx.npc()) >= 0;
        if (!canGoOn || !inReach(ctx, block)) {
            endBrush(ctx);
            return Status.RUNNING;
        }
        if (ctx.level().getGameTime() - ctx.clock() != pausedBefore || sadBefore != ctx.npc().isSad()) {
            goOn(ctx);
            return Status.RUNNING;
        }
        // Something else took its pose: back to brushing, and the block's time runs on, so it is always done in the end.
        if (!cutting && !ctx.npc().getAnimation().isRelicBrush()) goOn(ctx);
        settle(ctx.npc());
        CraftingStation.face(ctx.npc(), block);
        timer--;
        workedTicks++;
        if (!cutting) {
            brushEffects(ctx, state);
            if (timer > 0) return Status.RUNNING;
            finishBrush(ctx, state);
            endBrush(ctx);
            return Status.RUNNING;
        }
        // Kept up: left alone the swing drops to standing after 3 s.
        ctx.npc().setAnimation(VillagerAnimationState.MINE);
        if (timer > 0 && workedTicks < MinerSwing.hitTick(landed + 1, swingSpeed)) return Status.RUNNING;
        if (++landed < hits && timer > 0) {
            MinerHit.strike(ctx.level(), ctx.npc(), block);
            cracked = block;
            ctx.level().destroyBlockProgress(ctx.npc().getId(), block, MinerHit.cracks(landed, hits));
            return Status.RUNNING;
        }
        // The stone goes with the last hit; the pickaxe comes out of it before the next.
        finishBrush(ctx, state);
        releaseBlock(ctx);
        followingThrough = timer > 0;
        if (!followingThrough) endBrush(ctx);
        return Status.RUNNING;
    }

    /** A brush's sound and a little earth with each stroke, and dust where it blows or fans it off. */
    private void brushEffects(Context ctx, BlockState state) {
        NpcEntity npc = ctx.npc();
        if (block == null || !npc.getAnimation().isRelicBrush()) return;
        BrushShow.Cue cue = BrushShow.cue(npc.brushVariant(), workedTicks);
        if (cue == BrushShow.Cue.NONE) return;
        // Where the bristles are, on this block: its top, or its side when it is before his chest.
        boolean high = npc.getAnimation() == VillagerAnimationState.RELIC_BRUSH_HIGH;
        double yaw = Math.toRadians(npc.getYRot()), ahead = high ? BRUSH_AHEAD_HIGH : BRUSH_AHEAD;
        double x = Math.clamp(npc.getX() - Math.sin(yaw) * ahead, block.getX(), block.getX() + 1.0);
        double z = Math.clamp(npc.getZ() + Math.cos(yaw) * ahead, block.getZ(), block.getZ() + 1.0);
        double y = high ? Math.clamp(npc.getY() + BRUSH_UP_HIGH, block.getY(), block.getY() + 1.0) : block.getY() + 1.0;
        if (cue == BrushShow.Cue.STROKE) {
            ctx.level().playSound(null, x, y, z, DigWorld.brushSound(state), SoundSource.NEUTRAL, 0.8f, 0.95f + ctx.level().random.nextFloat() * 0.1f);
        }
        ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), x, y, z, cue == BrushShow.Cue.STROKE ? 4 : 7,
                0.2, 0.05, 0.2, 0.0);
    }

    /** Done with this block. Brush in hand and still down at it, until {@link #chooseNext} says what comes next. */
    private void endBrush(Context ctx) {
        releaseBlock(ctx);
        followingThrough = false;
        phase = Phase.CHOOSE;
        chooseGate.progressed();
        if (piece != null) startLift(ctx);
        else if (!found.isEmpty()) startShow(ctx);
        found = ItemStack.EMPTY;
    }

    /** Something lay in that block: tool away, and a look at it; a rare thing is held up for everybody to see. */
    private void startShow(Context ctx) {
        phase = Phase.SHOW;
        atWork = false;
        ctx.model().stopMoving();
        ctx.npc().clearDisplayItem();
        boolean rare = foundKind.ordinal() >= FindTable.Kind.SHERD.ordinal();         // a sherd too: that is what it digs for
        play(ctx, DelverShow.find(rare, ctx.npc().nextDelverMove(rare ? DelverShow.Kind.FIND_RARE : DelverShow.Kind.FIND)), found.copyWithCount(1));
    }

    private Status tickShow(Context ctx) {
        // Held up in the middle of it: that was that. The thing itself is in the pack since the block went.
        if (!outOfMove(ctx)) {
            showEffects(ctx, DelverShow.findCue(playing, moveTicks));
            if (++moveTicks < VillagerAnimationState.WORK_BLEND_TICKS + VillagerAnimationState.cycleTicks(playing)) return Status.RUNNING;
        }
        ctx.npc().setCookProp(ItemStack.EMPTY);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        playing = null;
        phase = Phase.CHOOSE;
        return Status.RUNNING;
    }

    /** Earth coming off it, a soft ring as a rare one catches the light, and the pack. */
    private void showEffects(Context ctx, DelverShow.Cue cue) {
        if (cue == DelverShow.Cue.NONE) return;
        NpcEntity npc = ctx.npc();
        float pitch = 0.95f + ctx.level().random.nextFloat() * 0.1f;
        double yaw = Math.toRadians(npc.getYRot()), x = npc.getX() - Math.sin(yaw) * 0.6, z = npc.getZ() + Math.cos(yaw) * 0.6;
        switch (cue) {
            case PICK -> ctx.level().playSound(null, npc.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.25f, 0.8f * pitch);
            case DUST -> {
                ctx.level().playSound(null, npc.blockPosition(), SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.35f, 1.2f * pitch);
                ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()),
                        x, npc.getY() + 1.1, z, 3, 0.1, 0.05, 0.1, 0);
            }
            case SHINE -> ctx.level().playSound(null, npc.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.7f, pitch);
            case POCKET -> ctx.level().playSound(null, npc.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.35f, pitch);
            default -> { }
        }
    }

    private void tellPiece(Context ctx) {
        // The last one is always told: now there is something to do.
        if (piece != null && (settings(ctx).getBool(RelicHunterSettingsSchema.ANNOUNCE_RARE) || com.alex.test.village.golem.ancient.AncientDig.hasAll(ctx.level(), ctx.mgr()))) {
            com.alex.test.village.golem.ancient.AncientDig.tell(ctx.level(), ctx.mgr(), ctx.model(), piece);
        }
    }

    /** A piece of the old golem lay in that block: tool away, and up with it for everybody to see. */
    private void startLift(Context ctx) {
        NpcEntity npc = ctx.npc();
        phase = Phase.LIFT;
        timer = 0;
        atWork = false;
        ctx.model().stopMoving();
        npc.clearDisplayItem();
        npc.setBuildLoad(com.alex.test.village.golem.GolemStatues.blockOf(com.alex.test.village.golem.GolemKind.IRON, piece, npc.getDirection()), null);
        npc.startWorkAnimation(VillagerAnimationState.RELIC_LIFT, 1f);
        npc.setActivityLabel("found a golem piece");
    }

    private Status tickLift(Context ctx) {
        NpcEntity npc = ctx.npc();
        timer++;
        double yaw = Math.toRadians(npc.getYRot());
        if (timer == LIFT_FREE) {
            ctx.level().playSound(null, npc.blockPosition(), SoundEvents.IRON_GOLEM_STEP, SoundSource.NEUTRAL, 1.0f, 0.6f);
            ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()),
                    npc.getX() - Math.sin(yaw) * 0.7, npc.getY() + 0.3, npc.getZ() + Math.cos(yaw) * 0.7, 14, 0.2, 0.15, 0.2, 0.02);
        }
        if (timer >= LIFT_FREE && timer < LIFT_UP + 24 && timer % 4 == 0) {
            // the last earth comes off it
            double up = Math.min(1.0, (timer - LIFT_FREE) / (double) (LIFT_UP - LIFT_FREE));
            ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()),
                    npc.getX() - Math.sin(yaw) * (0.5 - 0.3 * up), npc.getY() + 0.5 + 1.6 * up, npc.getZ() + Math.cos(yaw) * (0.5 - 0.3 * up), 1, 0.12, 0.05, 0.12, 0);
        }
        if (timer == LIFT_UP) tellPiece(ctx);
        if (timer < LIFT_TICKS) return Status.RUNNING;
        npc.setBuildLoad(null, null);
        npc.setAnimation(VillagerAnimationState.IDLE);
        piece = null;
        phase = Phase.CHOOSE;
        return Status.RUNNING;
    }

    /** Up from its work, hands empty. */
    private void rest(Context ctx) {
        if (!atWork) return;
        atWork = false;
        ctx.npc().clearDisplayItem();
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    private void finishBrush(Context ctx, BlockState state) {
        if (block == null || site == null) return;
        NpcEntity npc = ctx.npc();
        // The pit may have changed since it started (another Relic Hunter's block gone, somebody
        // climbed in): the block goes only while that is still right.
        Optional<int[]> still = DigOrder.next(new DigWorld(ctx.level(), !cutting, cutting), site.pitCells(),
                Set.of(Columns.key(block.getX(), block.getZ())), site.rimY(), DigSites.brushLimitY(ctx.mgr(), site),
                npc.getBlockX(), npc.getBlockZ(), DigWorld.ladder(ctx.level(), site),
                DigWorld.peopleIn(ctx.level(), site));
        if (still.isEmpty() || still.get()[1] != block.getY()) return;
        ProfessionSettings settings = settings(ctx);
        int skill = level(ctx);
        int depth = RelicHunterBalance.depth(block.getY(), site.rimY());
        List<ItemStack> kept = cutting ? cutItems(ctx, state, settings) : List.of(DigWorld.blockItem(state, settings));
        int rolls = DigWorld.isSuspicious(state) ? 2 : 1;
        int finds = 0;
        boolean promised = ctx.mgr().digSiteBook().takePromise(site.getItemFrameId());
        DigWorld.removeBrushed(ctx.level(), ctx.mgr(), block);
        if (cutting) {
            ctx.level().levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, block, Block.getId(state));
        } else {
            ctx.level().playSound(null, block, DigWorld.brushDoneSound(state), SoundSource.NEUTRAL, 0.9f, 1.0f);
        }
        for (ItemStack item : kept) {
            if (!item.isEmpty()) give(ctx, item);
        }
        for (int i = 0; i < rolls; i++) {
            FindTable.Kind kind = promised && i == 0 ? FindTable.sure(depth, skill, ctx.level().random.nextDouble())
                    : FindTable.roll(depth, skill, ctx.level().random.nextDouble());
            ItemStack find = RelicFinds.item(kind, ctx.level().random, cutting);
            if (find.isEmpty()) continue;
            finds++;
            if (found.isEmpty() || kind.ordinal() > foundKind.ordinal()) {
                found = find.copy();
                foundKind = kind;
            }
            give(ctx, find.copy());
            diary(ctx, "RELIC found " + find.getHoverName().getString() + " at depth " + depth);
            boolean first = ctx.mgr().digSiteBook().recordFind(site.getItemFrameId(), DigSites.today(ctx.level()),
                    BuiltInRegistries.ITEM.getKey(find.getItem()).toString(), find.getCount(),
                    RelicFinds.isRare(kind), VillageManager.displayName(ctx.model()));
            ctx.mgr().markPersistentDataDirty();
            if (RelicFinds.isRare(kind)) {
                ctx.brain().remember(com.alex.test.village.social.MemoryTopic.SKILL_UP, ctx.level());
            }
            boolean piece = first && RelicFinds.collection().contains(find.getItem());
            if ((piece || RelicFinds.isRare(kind)) && settings.getBool(RelicHunterSettingsSchema.ANNOUNCE_RARE)) {
                announce(ctx, find, piece);
            }
        }
        com.alex.test.village.golem.GolemPart found = com.alex.test.village.golem.ancient.AncientDig.dug(ctx.level(), ctx.mgr(), ctx.model(), depth);
        if (found != null) {
            piece = found;
            diary(ctx, "RELIC dug up a golem piece: " + found);
            ctx.brain().remember(com.alex.test.village.social.MemoryTopic.SKILL_UP, ctx.level());
        }
        ItemStack brush = cutting ? null : BrushSupply.brush(npc);
        if (brush != null && ctx.level().random.nextDouble() >= RelicHunterBalance.noWearChance(skill)) {
            brush.hurtAndBreak(1, ctx.level(), npc, item -> { });
        }
        ctx.brain().onRelicHunterWork(ctx, 1, finds, 0, 1f);
        actions++;
        worked = true;
    }

    /** What the cut block gives, and the pickaxe's wear for it (Mending from ore, as the Miner's). */
    private List<ItemStack> cutItems(Context ctx, BlockState state, ProfessionSettings settings) {
        NpcEntity npc = ctx.npc();
        int slot = PickaxeSupply.slot(npc);
        if (slot < 0 || block == null) return List.of();
        ItemStack pickaxe = npc.getInventory().getSlot(slot);
        ItemStack working = PlayerGear.effective(pickaxe, ctx.level().random);
        boolean placedOre = com.alex.test.village.villagers.miner.PlacedOre.givesNothing(ctx.level(), block);
        int experience = MinerActivity.isOre(state) && !placedOre ? EnchantmentHelper.processBlockExperience(ctx.level(), working,
                state.getBlock().getExpDrop(state, ctx.level(), block, null, npc, working)) : 0;
        List<ItemStack> items = DigWorld.stoneItems(ctx.level(), block, state, npc, working, settings);
        if (PickaxeUtils.damageForBlock(ctx.level(), npc.getInventory(), slot)) {
            PickaxeUtils.repairFromExperience(ctx.level(), npc.getInventory().getSlot(slot), experience);
        } else {
            diary(ctx, "RELIC pickaxe broke");
        }
        return items;
    }

    private static void give(Context ctx, ItemStack stack) {
        ItemStack owned = VillageItemOwnership.produce(stack, ctx.mgr());
        if (!ctx.npc().getInventory().addItem(owned)) ItemLossLog.drop(ctx, owned, "delver find, pack full");
    }

    /**
     * "[Village] Mira found Diamond at the Dig Site!" to the players in town, with how far the
     * collection is when it is the village's first ({@code piece}).
     */
    private static void announce(Context ctx, ItemStack find, boolean piece) {
        String name = VillageManager.displayName(ctx.model());
        var item = RelicFinds.name(find, ctx.level().registryAccess());
        var line = (piece ? Tr.c("chat.dynamicvillages.relic.first_find",
                "[Village] %1$s found %2$s at the Dig Site! New in the collection: %3$s of %4$s.", name, item,
                RelicFinds.collected(ctx.mgr().digSiteBook()).size(), RelicFinds.collection().size())
                : Tr.c("chat.dynamicvillages.relic.rare_find", "[Village] %1$s found %2$s at the Dig Site!",
                name, item)).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer player : VillageDamageAlerts.playersInsideTown(ctx.mgr(), ctx.level())) {
            player.sendSystemMessage(line);
        }
    }

    private void releaseBlock(Context ctx) {
        if (cracked != null) {
            ctx.level().destroyBlockProgress(ctx.npc().getId(), cracked, -1);
            cracked = null;
        }
        if (block != null) {
            Claim holder = CLAIMED.get(block.asLong());
            if (holder != null && holder.hunter().equals(ctx.npc().getNpcId())) CLAIMED.remove(block.asLong());
        }
        block = null;
    }

    // =========================================================================
    // Ladder rungs
    // =========================================================================

    private Status tickRungs(Context ctx) {
        if (site == null || !site.isValid()) {
            phase = Phase.CHOOSE;
            return Status.RUNNING;
        }
        if (--timer > 0) return Status.RUNNING;
        List<BlockPos> missing = DigWorld.missingRungs(ctx.level(), site);
        if (missing.isEmpty() || BrushSupply.ladders(ctx.npc()) <= 0) {
            ctx.npc().clearDisplayItem();
            phase = Phase.NAV_WAIT;
            timer = NAV_WAIT_TICKS;
            return Status.RUNNING;
        }
        BlockPos cell = missing.get(0);
        if (DigWorld.placeRung(ctx.level(), ctx.mgr(), site, cell) && BrushSupply.consume(ctx.npc(), Items.LADDER, 1)) {
            ctx.level().playSound(null, cell, SoundEvents.LADDER_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
            ctx.npc().holdDisplayItem(new ItemStack(Items.LADDER), ctx.level().getGameTime() + RUNG_TICKS + 5);
            CraftingStation.face(ctx.npc(), cell);
        } else {
            diary(ctx, "RELIC could not hang a rung at " + cell.toShortString());
            phase = Phase.NAV_WAIT;
            timer = NAV_WAIT_TICKS;
            return Status.RUNNING;
        }
        timer = RUNG_TICKS;
        return Status.RUNNING;
    }

    /** New rungs reach the walking map about a second later; walking before that plans without them. */
    private Status tickNavWait(Context ctx) {
        BlockPos top = site == null ? null : site.ladderTop();
        if (top == null || !ctx.mgr().isNavCatchingUpNear(top, 3) || --timer <= 0) {
            phase = Phase.CHOOSE;
            chooseGate.progressed();
        }
        return Status.RUNNING;
    }

    // =========================================================================
    // Workshop
    // =========================================================================

    private void startWorkshop(Context ctx) {
        if (job == null) return;
        for (Map.Entry<Item, Integer> need : job.needs().entrySet()) {
            if (BrushSupply.count(ctx.npc(), need.getKey()) < need.getValue()) {
                leaveStation(ctx);
                job = null;
                phase = Phase.CHOOSE;
                return;
            }
        }
        phase = Phase.WORKSHOP;
        timer = job.ticks();
        begunAnew = 0;
        kilnMove = -1;
        ctx.model().stopMoving();
    }

    private Status tickWorkshop(Context ctx) {
        if (job == null || site == null || !site.isValid()) {
            endWorkshop(ctx);
            return Status.RUNNING;
        }
        if (!atStation(ctx)) return Status.RUNNING;
        if (plain) {
            if (outOfMove(ctx)) play(ctx, VillagerAnimationState.CRAFT_TABLE, ItemStack.EMPTY);
        } else if (job.kind() == WorkshopWork.Kind.BRICKS) {
            bake(ctx, job);
        } else {
            craft(ctx, job);
        }
        if (job.kind() == WorkshopWork.Kind.BRICKS && timer % 20 == 0) {
            BlockPos f = job.station();
            ctx.level().sendParticles(ParticleTypes.SMOKE, f.getX() + 0.5, f.getY() + 1.1, f.getZ() + 0.5,
                    2, 0.15, 0.05, 0.15, 0.0);
            if (timer % 60 == 0) ctx.level().playSound(null, f, SoundEvents.FURNACE_FIRE_CRACKLE,
                    SoundSource.BLOCKS, 0.8f, 1.0f);
            atMouth(ctx, f, ParticleTypes.FLAME, 1);
        }
        if (--timer > 0) return Status.RUNNING;
        finishWorkshop(ctx);
        endWorkshop(ctx);
        return Status.RUNNING;
    }

    /** At the table: one move from its makings to the finished thing held up, as long as the work. */
    private void craft(Context ctx, WorkshopWork.Job job) {
        boolean pot = job.kind() == WorkshopWork.Kind.POT;
        if (outOfMove(ctx)) {
            // Held up in the middle of it: once more from the start, or it would be done before its hands are. Not for ever, though.
            if (playing != null && begunAnew < 3) {
                begunAnew++;
                timer = job.ticks();
            }
            version = ctx.npc().nextDelverMove(pot ? DelverShow.Kind.POT : DelverShow.Kind.CRAFT);
            play(ctx, pot ? DelverShow.pot(version) : DelverShow.craft(version), product(job));
        }
        craftEffects(ctx, job, pot ? DelverShow.potCue(version, moveTicks) : DelverShow.craftCue(version, moveTicks));
        moveTicks++;
    }

    /** At the furnace: the clay in, some waiting, never the same way twice running, and a brick out as the batch is done. */
    private void bake(Context ctx, WorkshopWork.Job job) {
        int now = DelverShow.kilnMove(job.ticks(), job.ticks() - timer);
        float speed = DelverShow.kilnSpeed(job.ticks());
        if (now != kilnMove || outOfMove(ctx)) {
            // Held up in the middle of a move: that one from its start. As at the table, not for ever.
            if (now == kilnMove && begunAnew < 3) {
                begunAnew++;
                timer = job.ticks() - DelverShow.kilnStart(job.ticks(), now);
            }
            kilnMove = now;
            boolean side = !beforeMouth(ctx, job.station());
            play(ctx, now == 0 ? side ? VillagerAnimationState.RELIC_KILN_IN_SIDE : VillagerAnimationState.RELIC_KILN_IN
                    : now < DelverShow.kilnMoves(job.ticks()) - 1 ? DelverShow.kilnWait(ctx.npc().nextDelverMove(DelverShow.Kind.KILN_WAIT))
                    : side ? VillagerAnimationState.RELIC_KILN_OUT_SIDE : VillagerAnimationState.RELIC_KILN_OUT, ItemStack.EMPTY, speed);
        }
        DelverShow.Cue cue = DelverShow.kilnCue(playing, (int) (moveTicks * speed), (int) ((moveTicks + 1) * speed));
        moveTicks++;
        if (cue == DelverShow.Cue.NONE) return;
        BlockPos f = job.station();
        float pitch = 0.95f + ctx.level().random.nextFloat() * 0.1f;
        switch (cue) {
            case CLAY -> ctx.level().playSound(null, f, net.minecraft.world.level.block.SoundType.GRAVEL.getPlaceSound(), SoundSource.NEUTRAL, 0.4f, pitch);
            case HOT -> ctx.level().playSound(null, f, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.15f, 1.3f * pitch);
            case KNOCK -> ctx.level().playSound(null, ctx.npc().blockPosition(), net.minecraft.world.level.block.SoundType.DECORATED_POT.getHitSound(), SoundSource.NEUTRAL, 0.5f, pitch);
            case PUFF -> {
                ctx.level().playSound(null, f, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1.0f, 0.8f);
                atMouth(ctx, f, ParticleTypes.SMOKE, 8);
            }
            default -> { }
        }
    }

    /** It stands where the furnace's mouth opens, not at its side or back. */
    private boolean beforeMouth(Context ctx, BlockPos furnace) {
        BlockState state = ctx.level().getBlockState(furnace);
        return stand != null && (!state.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)
                || furnace.relative(state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)).equals(stand));
    }

    /** Fire or smoke out of a furnace's mouth, as a burning one has it. */
    private static void atMouth(Context ctx, BlockPos furnace, net.minecraft.core.particles.SimpleParticleType what, int count) {
        BlockState state = ctx.level().getBlockState(furnace);
        if (!state.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) return;
        net.minecraft.core.Direction front = state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        ctx.level().sendParticles(what, furnace.getX() + 0.5 + front.getStepX() * 0.54, furnace.getY() + 0.25, furnace.getZ() + 0.5 + front.getStepZ() * 0.54,
                count, front.getStepX() == 0 ? 0.15 : 0.0, 0.08, front.getStepZ() == 0 ? 0.15 : 0.0, 0.0);
    }

    /** The sound of what it makes as it is laid down, knocked and pressed together, and a little dust off it. */
    private void craftEffects(Context ctx, WorkshopWork.Job job, DelverShow.Cue cue) {
        if (cue == DelverShow.Cue.NONE) return;
        Block of = switch (job.kind()) {
            case LADDERS -> net.minecraft.world.level.block.Blocks.LADDER;
            case BRICK_BLOCKS -> net.minecraft.world.level.block.Blocks.BRICKS;
            default -> net.minecraft.world.level.block.Blocks.DECORATED_POT;
        };
        double yaw = Math.toRadians(ctx.npc().getYRot());
        BlockPos table = job.station();
        // on the table's near half, where its hands are
        double x = table.getX() + 0.5 + Math.sin(yaw) * 0.2, y = table.getY() + 1.1, z = table.getZ() + 0.5 - Math.cos(yaw) * 0.2;
        net.minecraft.world.level.block.SoundType sound = of.defaultBlockState().getSoundType(ctx.level(), table, ctx.npc());
        float pitch = 0.95f + ctx.level().random.nextFloat() * 0.1f;
        switch (cue) {
            case LAY -> ctx.level().playSound(null, x, y, z, sound.getHitSound(), SoundSource.NEUTRAL, 0.35f, pitch);
            case KNOCK -> ctx.level().playSound(null, x, y, z, sound.getHitSound(), SoundSource.NEUTRAL, 0.6f, pitch);
            case PRESS -> ctx.level().playSound(null, x, y, z, sound.getPlaceSound(), SoundSource.NEUTRAL, 0.6f, pitch);
            default -> { }
        }
        if (cue == DelverShow.Cue.PRESS || cue == DelverShow.Cue.DUST) {
            BlockState crumbs = job.kind() == WorkshopWork.Kind.LADDERS ? of.defaultBlockState() : net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState();
            ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, crumbs), x, y + (job.kind() == WorkshopWork.Kind.POT ? 0.3 : 0.05), z, 4, 0.12, 0.03, 0.12, 0.0);
        }
    }

    /** What a job makes. */
    private static ItemStack product(WorkshopWork.Job job) {
        return switch (job.kind()) {
            case LADDERS -> new ItemStack(Items.LADDER, 3);
            case BRICKS -> new ItemStack(Items.BRICK, job.needs().getOrDefault(Items.CLAY_BALL, 0));
            case POT -> {
                ItemStack pot = new ItemStack(Items.DECORATED_POT);
                List<Item> f = job.faces();
                pot.set(DataComponents.POT_DECORATIONS, new PotDecorations(f.get(0), f.get(1), f.get(2), f.get(3)));
                yield pot;
            }
            case FLOWER_POT -> new ItemStack(Items.FLOWER_POT);
            case BRICK_BLOCKS -> new ItemStack(Items.BRICKS, job.batches());
        };
    }

    private void finishWorkshop(Context ctx) {
        if (job == null) return;
        NpcEntity npc = ctx.npc();
        for (Map.Entry<Item, Integer> need : job.needs().entrySet()) {
            if (BrushSupply.count(npc, need.getKey()) < need.getValue()) return;
        }
        for (Map.Entry<Item, Integer> need : job.needs().entrySet()) {
            BrushSupply.consume(npc, need.getKey(), need.getValue());
        }
        ItemStack made = product(job);
        give(ctx, made);
        ctx.level().playSound(null, job.station(), SoundEvents.VILLAGER_WORK_MASON, SoundSource.NEUTRAL, 0.8f, 1.0f);
        diary(ctx, "RELIC made " + made.getCount() + " " + made.getHoverName().getString());
        ctx.brain().onRelicHunterWork(ctx, 0, 0, 1, RelicHunterBalance.WORKSHOP_JOBS);
        worked = true;
    }

    private void endWorkshop(Context ctx) {
        job = null;
        leaveStation(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        phase = Phase.CHOOSE;
        chooseGate.progressed();
    }

    // =========================================================================
    // Grindstone (12-21, the Quarryman's work)
    // =========================================================================

    private void startGrind(Context ctx) {
        if (grind == null) return;
        if (BrushSupply.count(ctx.npc(), grind.input()) < grind.needs().getOrDefault(grind.input(), 0)) {
            leaveStation(ctx);
            grind = null;
            phase = Phase.CHOOSE;
            return;
        }
        phase = Phase.GRIND;
        timer = grind.ticks();
        begunAnew = 0;
        ctx.model().stopMoving();
    }

    private Status tickGrind(Context ctx) {
        if (grind == null || site == null || !site.isValid() || !grind.station().equals(site.grindstone())) {
            endGrind(ctx);
            return Status.RUNNING;
        }
        if (!atStation(ctx)) return Status.RUNNING;
        // The last of a batch: what came of it on its palm, a look, and away. A short batch is over before that.
        boolean done = !plain && grind.ticks() >= DelverShow.GRIND_SHORT && timer <= DelverShow.GRIND_DONE_WHOLE;
        if (done) {
            boolean again = playing == VillagerAnimationState.RELIC_GRIND_DONE && outOfMove(ctx) && begunAnew < 3;
            if (again) {
                begunAnew++;
                timer = DelverShow.GRIND_DONE_WHOLE;
            }
            if (again || playing != VillagerAnimationState.RELIC_GRIND_DONE) play(ctx, VillagerAnimationState.RELIC_GRIND_DONE, grind.made());
        } else if (plain) {
            if (outOfMove(ctx)) play(ctx, VillagerAnimationState.CRAFT_TABLE, ItemStack.EMPTY);
            if (timer % 40 == 0) grindSound(ctx);
        } else {
            if (outOfMove(ctx) || moveTicks >= VillagerAnimationState.WORK_BLEND_TICKS + DelverShow.GRIND_TICKS) {
                version = ctx.npc().nextDelverMove(DelverShow.Kind.GRIND);
                play(ctx, DelverShow.grind(version), new ItemStack(grind.input()));
            }
            grindEffects(ctx, DelverShow.grindCue(version, moveTicks));
        }
        moveTicks++;
        if (--timer > 0) return Status.RUNNING;
        finishGrind(ctx);
        endGrind(ctx);
        return Status.RUNNING;
    }

    private void grindSound(Context ctx) {
        if (grind == null) return;
        ctx.level().playSound(null, grind.station(), SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.6f, 0.95f + ctx.level().random.nextFloat() * 0.1f);
    }

    /** Sparks fly from under the stone while it is on the wheel, and its dust where it blows or wipes it off. */
    private void grindEffects(Context ctx, DelverShow.Cue cue) {
        if (grind == null || cue == DelverShow.Cue.NONE) return;
        BlockPos wheel = grind.station();
        double yaw = Math.toRadians(ctx.npc().getYRot()), ahead = -Math.sin(yaw), aside = Math.cos(yaw);
        // on the wheel's top, a little to its own side of the middle
        double x = wheel.getX() + 0.5 - ahead * 0.1, y = wheel.getY() + 1.02, z = wheel.getZ() + 0.5 - aside * 0.1;
        if (cue == DelverShow.Cue.SCRAPE) grindSound(ctx);
        if (cue == DelverShow.Cue.DUST) {
            Block stone = Block.byItem(grind.input());
            if (!stone.defaultBlockState().isAir()) {
                ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, stone.defaultBlockState()), x, y + 0.3, z, 6, 0.12, 0.05, 0.12, 0.0);
            }
            return;
        }
        // thrown on, away from it, by the turning wheel
        for (int i = 0; i < 2; i++) {
            ctx.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, x + aside * (ctx.level().random.nextDouble() - 0.5) * 0.3, y,
                    z - ahead * (ctx.level().random.nextDouble() - 0.5) * 0.3, 0, ahead, 0.5, aside, 0.25);
        }
    }

    private void finishGrind(Context ctx) {
        if (grind == null) return;
        NpcEntity npc = ctx.npc();
        int need = grind.needs().getOrDefault(grind.input(), 0);
        if (BrushSupply.count(npc, grind.input()) < need) return;
        BrushSupply.consume(npc, grind.input(), need);
        ItemStack made = grind.made();
        give(ctx, made);
        GrindWork.made(ctx, grind);
        StringBuilder found = new StringBuilder();
        // Sifter and Deep Seams: anything else the grinding turned up.
        for (ItemStack extra : GrindWork.extras(grind, level(ctx), ctx.level().random)) {
            found.append(", found ").append(extra.getCount()).append(' ').append(extra.getHoverName().getString());
            give(ctx, extra);
        }
        diary(ctx, "RELIC ground " + need + " " + new ItemStack(grind.input()).getHoverName().getString()
                + " into " + made.getCount() + " " + made.getHoverName().getString() + found);
        ctx.brain().onRelicHunterWork(ctx, 0, 0, 1, RelicHunterBalance.WORKSHOP_JOBS);
        worked = true;
    }

    private void endGrind(Context ctx) {
        grind = null;
        leaveStation(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        phase = Phase.CHOOSE;
        chooseGate.progressed();
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static ProfessionSettings settings(Context ctx) {
        return ProfessionSettings.of(ctx.npc(), RelicHunterSettingsSchema.SCHEMA);
    }

    private static int level(Context ctx) {
        return ctx.brain().relicHunterSkillLevel();
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }

    /** Cheap pre-check for brain scoring; marks why not when there is no work. */
    public static boolean hasWork(Context ctx) {
        ProfessionSettings settings = settings(ctx);
        if (!settings.getBool(RelicHunterSettingsSchema.WORK_ENABLED)) {
            return WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        }
        long now = ctx.level().getGameTime();
        DigSiteBuilding site = DigSites.siteFor(ctx.mgr(), ctx.npc().getNpcId(), now, false);
        if (site == null) {
            // Just after a world load the site is not back for a few seconds:
            // no work yet, but nothing to tell the player either.
            if (ctx.mgr().savedDigSiteLoading()) return false;
            return WorkTrouble.because(DigSites.anySite(ctx.mgr()) ? WorkReason.DIG_SITE_FULL : WorkReason.NO_WORKPLACE);
        }
        if (DepositActivity.countDepositable(ctx) > 0 && !ctx.npc().getInventory().hasEmptySlot()) return true;
        if (PotSale.next(ctx) != null) return true;
        WorkshopWork.Job making = WorkshopWork.next(ctx, site);
        if (making != null && hasPlace(ctx, site, making.station())) return true;
        // Grinding needs no brush and no pit: it fills the time when the pit has no work.
        GrindWork.Job grinding = GrindWork.next(ctx, site);
        if (grinding != null && hasPlace(ctx, site, grinding.station())) return true;
        boolean brush = couldBrush(ctx);
        boolean pickaxe = noteCutting(ctx, site, now);
        if (!brush && !pickaxe) {
            // Neither tool: the one the pit needs first, if it needs any.
            if (blockFor(ctx, site, true, false)) return WorkTrouble.because(WorkReason.NEEDS_BRUSH, Items.BRUSH);
            if (PickaxeSupply.cutsStone(ctx.npc()) && blockFor(ctx, site, false, true)) {
                return WorkTrouble.because(WorkReason.NEEDS_PICKAXE);
            }
            return WorkTrouble.because(DigSites.druidHere(site, now) ? WorkReason.DIG_SITE_REFILLING : nothingToDig(site));
        }
        if (DigSites.druidHere(site, now)) {
            // Asked only by one with work there: the druid then hands the pit back.
            if (wantsPit(ctx, site)) DigSites.hunterWants(site, now);
            return WorkTrouble.because(WorkReason.DIG_SITE_REFILLING);
        }
        List<BlockPos> rungs = DigWorld.missingRungs(ctx.level(), site);
        if (!rungs.isEmpty() && BrushSupply.ladders(ctx.npc()) <= 0
                && WorkshopWork.fetchable(ctx, Items.LADDER) <= 0) {
            return WorkTrouble.because(WorkReason.NEEDS_LADDERS, Items.LADDER);
        }
        if (blockFor(ctx, site, brush, pickaxe)) {
            if (hasRung(ctx) || blockFor(ctx, site, brush, pickaxe, false)) return true;
            return WorkTrouble.because(WorkReason.NEEDS_LADDERS, Items.LADDER);
        }
        // Nothing for the tools it has or can get: the other tool may be all that is missing.
        if (!brush && blockFor(ctx, site, true, pickaxe)) {
            return WorkTrouble.because(WorkReason.NEEDS_BRUSH, Items.BRUSH);
        }
        if (!pickaxe && PickaxeSupply.cutsStone(ctx.npc()) && blockFor(ctx, site, brush, true)) {
            return WorkTrouble.because(WorkReason.NEEDS_PICKAXE);
        }
        return WorkTrouble.because(nothingToDig(site));
    }

    /** Why the pit has no block to dig: without the ground its ladder hangs beside, all of it counts as out of reach. */
    private static WorkReason nothingToDig(DigSiteBuilding site) {
        return site.ladderBlocked() ? WorkReason.DIG_SITE_LADDER_BLOCKED : WorkReason.DIG_SITE_DUG_OUT;
    }

    /** Whether the pit has a block these tools dig, by the same rules {@link #nextBlock} picks one. */
    private static boolean blockFor(Context ctx, DigSiteBuilding site, boolean brush, boolean pickaxe) {
        return blockFor(ctx, site, brush, pickaxe, true);
    }

    /** {@code rung}: false leaves out the ladder's own column. */
    private static boolean blockFor(Context ctx, DigSiteBuilding site, boolean brush, boolean pickaxe, boolean rung) {
        return DigOrder.next(new DigWorld(ctx.level(), brush, pickaxe), site.pitCells(),
                diggable(site, site.pitCells(), ctx.level().getGameTime(), rung),
                site.rimY(), DigSites.brushLimitY(ctx.mgr(), site), ctx.npc().getBlockX(), ctx.npc().getBlockZ(),
                DigWorld.ladder(ctx.level(), site), DigWorld.peopleIn(ctx.level(), site)).isPresent();
    }

    /** Has a brush, or can get one. */
    private static boolean couldBrush(Context ctx) {
        return BrushSupply.brushSlot(ctx.npc()) >= 0 || GetToolActivity.canAcquire(ctx, BrushSupply.REQUIREMENT);
    }

    /** May cut stone, and has a pickaxe or can get one. */
    private static boolean couldCut(Context ctx) {
        return PickaxeSupply.cutsStone(ctx.npc()) && (PickaxeSupply.slot(ctx.npc()) >= 0
                || GetToolActivity.canAcquire(ctx, PickaxeSupply.REQUIREMENT));
    }

    /** Only one who could dig there is worth handing the pit back to: a brush always, a pickaxe while there is stone. */
    private static boolean wantsPit(Context ctx, DigSiteBuilding site) {
        return couldBrush(ctx) || couldCut(ctx) && blockFor(ctx, site, false, true);
    }

    /**
     * {@link #couldCut}, told to the site ({@link DigSites#stoneIsCut}): while its stone is cut, a pit with only
     * stone left is not dug out, and druids leave it alone.
     */
    private static boolean noteCutting(Context ctx, DigSiteBuilding site, long now) {
        boolean could = couldCut(ctx);
        if (could) DigSites.cutsStone(site, ctx.npc().getNpcId(), now);
        else if (!PickaxeSupply.cutsStone(ctx.npc())) DigSites.leavesStone(site, ctx.npc().getNpcId());
        return could;
    }

    /**
     * Whether this site has no block left to dig, down to its set depth (for the druid's refill
     * and the Dig Site screen). Stone counts as a block to dig only while a Relic Hunter cuts it.
     */
    public static boolean dugOut(net.minecraft.server.level.ServerLevel level, VillageManager village,
                                 DigSiteBuilding site) {
        DigWorld grid = new DigWorld(level, true, DigSites.stoneIsCut(village, site, level.getGameTime()));
        return DigOrder.next(grid, site.pitCells(), site.pitCells(),
                site.rimY(), DigSites.brushLimitY(village, site), 0, 0, DigWorld.ladder(level, site)).isEmpty();
    }
}
