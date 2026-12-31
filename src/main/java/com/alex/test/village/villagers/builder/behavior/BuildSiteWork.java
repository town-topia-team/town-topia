package com.alex.test.village.villagers.builder.behavior;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.BuilderMove;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.takeover.FrameSpots;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ChestActivity;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.builder.BuilderBalance;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintKind;
import com.alex.test.village.villagers.builder.copy.PlacedLand;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner;
import com.alex.test.village.villagers.builder.project.BuildItems;
import com.alex.test.village.villagers.builder.project.BuildOrders;
import com.alex.test.village.villagers.builder.project.BuildProjects;
import com.alex.test.village.villagers.builder.project.BuildSite;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import com.alex.test.village.villagers.builder.project.FreeBuild;
import com.alex.test.village.villagers.builder.project.GivenBlocks;
import com.alex.test.village.villagers.builder.project.HeldUp;
import com.alex.test.village.villagers.builder.project.OrderNews;
import com.alex.test.village.villagers.builder.project.OrderStands;
import com.alex.test.village.villagers.builder.project.OrderToken;
import com.alex.test.village.villagers.builder.project.OrderTokens;
import com.alex.test.village.villagers.builder.project.PlacedCells;
import com.alex.test.village.villagers.builder.project.ProjectBlueprints;
import com.alex.test.village.villagers.builder.project.PutOff;
import com.alex.test.village.villagers.builder.project.ShortWhy;
import com.alex.test.village.villagers.builder.project.SiteTally;
import com.alex.test.village.villagers.builder.project.TakeDown;
import com.alex.test.village.villagers.builder.settings.BuilderSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Builder building an ordered project ({@link BuildProjects}): walks the cells in
 * {@link BuildSite} order, clears what stands in the way, fetches blocks from storage and
 * places them one at a time. Lives inside {@link BuilderActivity}: when it has nothing to
 * do now (no project, or waiting for blocks) the Builder goes back to its inspections.
 */
final class BuildSiteWork {
    enum Result { WORKING, NOTHING }

    /** How far the Builder reaches from its eyes to a block's middle, from a spot beside it. */
    private static final double REACH_SQ = 5.0 * 5.0;
    /**
     * How far it throws when it gets no nearer (WalkFeel.buildFar): a spot is picked within FAR blocks of the eyes; where the
     * walk there really ended may be a little further off.
     */
    private static final int FAR = 16;
    private static final double FAR_SQ = FAR * FAR, FAR_FROM_HERE_SQ = (FAR + 0.75) * (FAR + 0.75);
    /**
     * How far up it throws when there is no spot within FAR it can get to: the top of a tower goes up from the ground. A number
     * to change here; the clip's time limit and the drawn flight (BuilderMove.MOST_EXTRA) are made for this much.
     */
    private static final int HIGH = 32;
    /** Already in reach, it still walks to a spot at least this much nearer (blocks) before it throws. */
    private static final double WORTH_WALKING = 2;
    /** Most spots looked from, nearest first, for one that sees the cell. */
    private static final int MOST_LOOKS = 48;
    /** Once the map's tiles have changed, a layer's stand spots ({@link StandSpots}) are used at most this old (5 s). */
    private static final int STAND_SPOTS_TICKS = 100;
    /** Cells looked at in the world in a tick, and most gone past in one (nothing wanted there, or not a cell of this pass). */
    private static final int SCAN_PER_TICK = 512, SKIP_PER_TICK = 32_768;
    /** The part of the dig swing (mixamo_attack_down) up to the blow, its blend in included, in clip ticks. */
    private static final float DIG_BLOW = VillagerAnimationState.WORK_BLEND_TICKS
            + VillagerAnimationState.ATTACK_DOWN_CONTACT * VillagerAnimationState.ATTACK_DOWN_TICKS;
    /** Waiting for blocks, a full chest or a room: try again after 30 seconds. */
    private static final int WAIT_TICKS = 600;
    /** A Builder's hold on a project lasts this long without work (an interrupt, the night). */
    private static final int CLAIM_TICKS = 2400;
    /** Cells looked over for what he should bring, for each block he can carry (512 for a beginner's 64). */
    private static final int LOOKAHEAD_PER_ITEM = 8;
    /** Most blocks made at a station in one go: more would keep it from the others for long, and need room in the pack. */
    private static final int MAKE_ITEMS = 64;
    /** Most chests he opens on one trip, and the empty places his pack keeps when he takes more than he came for. */
    private static final int MOST_CHESTS = 8, KEEP_EMPTY = 4;
    /** Passes in a row that change nothing before the project ends with blocks skipped. */
    private static final int MAX_IDLE_PASSES = 3;
    /** Waiting for the other Builder's last cell of a layer: this long in place (10 s), then inspections. */
    private static final int STAND_BY_TICKS = 200;
    /** Blocks he is out of are looked for again this often (10 s). */
    private static final int SHORT_LOOK_TICKS = 200;
    /** Most blocks named in an order's "Still missing" line. */
    private static final int MOST_NAMED = 12;

    /** The two ends of an order's layer (10-25): the front works up from the cursor, the back down to meet it. */
    private enum End {
        FRONT, BACK;

        End other() {
            return this == FRONT ? BACK : FRONT;
        }
    }

    private record Hold(UUID project, End end) {}

    /** {@code cell} of {@code phase}: the cell it has started on (its end's marker), or -1; the other end never takes it. */
    private record Claim(UUID villager, long until, int cell, int phase) {}

    /** Which Builder works which end of which project; in memory only, so a restart frees them all. */
    private static final Map<Hold, Claim> CLAIMS = new HashMap<>();
    /**
     * Orders finished while the other end was held: that Builder takes its leftovers to storage too, and learns from this
     * many blocks.
     */
    private static final Map<UUID, Integer> FINISHED_WITH_PARTNER = new HashMap<>();

    @Nullable private UUID projectId;
    /** Its end of that project. */
    private End end = End.FRONT;
    /** The cell it has started on, or -1 (also in its {@link Claim}). */
    private int working = -1;
    /** The marker and phase of that cell, kept until it is done with ({@link #sentElsewhere}); phase -1: none. */
    private int begun, begunPhase = -1;
    /** Ticks it has stood by for the other Builder's last cell of the layer. */
    private int standingBy;
    /** Game time before which it stands still: the other Builder is making what it needs. */
    private long pauseUntil;
    /** What each Builder is making at a station now, by villager (two Builders round 4, 10-25). */
    private static final Map<UUID, Item> MAKING = new HashMap<>();
    /** Looking again after this long (5 s) when the other Builder makes the same block. */
    private static final int PAUSE_TICKS = 100;
    /** Somebody stands in the cell: he waits this long (3 s) before he puts it off, and sends an animal away this often. */
    private static final int BODY_TICKS = 60, NUDGE_TICKS = 20;
    /** The cell he waits at for somebody to step out of, until when, and when he sends an animal away again. */
    @Nullable private BlockPos bodyAt;
    private long bodyUntil, nudgeAt;

    /** Where the other Builder on this order stands now, or null when alone or it is out of sight. */
    @Nullable
    private BlockPos partnerPos(Activity.Context ctx, BuildProjects.Project project, long now) {
        Claim other = partner(ctx, project, now);
        net.minecraft.world.entity.Entity body = other == null ? null : ctx.level().getEntity(other.villager());
        return body == null ? null : body.blockPosition();
    }
    @Nullable private Activity sub;
    /** The box of the order he last took on, one block wider: where a way out that fails is his own work's doing. */
    @Nullable private BoundingBox site;
    /** Chests written off were forgotten once since his last trip that went well. */
    private boolean forgave;
    /** Inspections in a row he could not walk to from his own site. */
    private int failedWalks;
    @Nullable private Item fetching;
    /** What the {@link MakeBuildMaterialsActivity} running makes. */
    @Nullable private Item making;
    /** Items one block of what is being fetched or made takes (2 for a double slab). */
    private int fetchingEach;
    /** What the trip running still brings, in this order: the block he went for, then what comes along with it. */
    private final Deque<Load> loads = new ArrayDeque<>();
    /** Chests he may still open on it, and kinds of block that may still come along. */
    private int chestsLeft, kindsLeft;

    /** Blocks to bring until he has {@code until} on hand; {@code kinds}: the real items that do, the one to use up first in front. */
    private static final class Load {
        final Item item;
        final List<Item> kinds;
        final int until;
        /** He has taken some, or is on his way to. */
        boolean begun;

        Load(Item item, List<Item> kinds, int until) {
            this.item = item;
            this.kinds = kinds;
            this.until = until;
        }
    }

    /** The deposit running empties a full pack. */
    private boolean banking;
    /** A full pack was banked so it could make blocks; a second full pack waits instead. */
    private boolean madeRoom;
    /** Taking down: the cell he went to storage for once, because his pack had too few empty places for all that comes with it. */
    @Nullable private BlockPos roomFor;
    private boolean finishing;
    /** The cell being worked and what it needs. */
    @Nullable private BlockPos target;
    @Nullable private BuildSite.Need action;
    /** The last cell walked to; when it is still out of reach after the walk it is put off. */
    @Nullable private BlockPos arrivedFor;
    private int timer;
    /** How long the block (or stand, or frame) he is at takes him: his level and his own pace ({@link #handTicks}). */
    private int blockTicks = BuilderBalance.BLOCK_TICKS_FIRST;
    private int lastLayer = -1;
    private String shownLabel = "";
    /** His body in the moves of tools/builder (WalkFeel.buildMoves). */
    private final BuilderPoses poses = new BuilderPoses();
    /** The cell being worked plays one of those moves; else the old swing of the tool. */
    private boolean ownMove;
    /** The walk running is only a step closer ({@link #closeSpot}): when it fails, the cell is not put off. */
    private boolean steppingCloser;
    /** The cell he could not step closer to: done from where he is, or from further off, as before. */
    @Nullable private BlockPos noCloserFor;
    /** The cell for which the nearest spot to throw from has been looked up ({@link #farSpot}). */
    @Nullable private BlockPos noNearerFor;
    /** The cell with no spot near enough for a common throw: it goes up from further below ({@link #highSpot}). */
    @Nullable private BlockPos highFor;
    /** Where he may stand to throw, for the layer he is on; the second for the cells far above every floor. */
    @Nullable private StandSpots standSpots, highSpots;
    /** The spot of the walk that just ended, until he has taken the last step onto it. */
    @Nullable private BlockPos cameTo;
    /** Where the walk running goes. */
    @Nullable private BlockPos walkingTo;
    /** That walk is to a spot for a whole stretch ({@link #stretch}), not for one cell. */
    private boolean toStretch;
    /** Spots for a stretch he came to since his last block, and those he found no way to on this layer. */
    private final java.util.Set<BlockPos> stretchTried = new java.util.HashSet<>(), stretchLost = new java.util.HashSet<>();

    /** The order's token on its way into a frame beside the door (round 14); null while there is nothing to hang. */
    @Nullable private Hanging hanging;

    private static final class Hanging {
        final OrderToken token;
        final FrameSpots.Spot spot;
        /** He has walked there, or could not. */
        boolean walked;

        Hanging(OrderToken token, FrameSpots.Spot spot) {
            this.token = token;
            this.spot = spot;
        }
    }

    /** The armour stand he is at (round 20); null while he is at none. */
    @Nullable private Standing standing;

    private static final class Standing {
        final OrderStands stands;
        /** Its place among the blueprint's, and the cell it goes in or stands in. */
        final int index;
        final BlockPos pos;
        final Direction facing;
        /** He has walked there, or could not. */
        boolean walked;
        /** Somebody stands in its place: until when he waits for them (0: nobody), and when he sends an animal off again. */
        long bodyUntil, nudgeAt;

        Standing(OrderStands stands, int index, BlockPos pos, Direction facing) {
            this.stands = stands;
            this.index = index;
            this.pos = pos;
            this.facing = facing;
        }
    }

    /** When a Builder last read which order's plan; again for another order, or after half a day. In memory only. */
    private record PlanRead(UUID project, long at) {}

    private static final Map<UUID, PlanRead> PLANS_READ = new HashMap<>();
    private static final long READ_AGAIN_TICKS = 12000;
    /** He looks back at a finished build from at most this far from its middle, on top of half its size. */
    private static final int LOOK_BACK_BLOCKS = 10;
    /** A walk at least this long (blocks) is done with the block in his arms. */
    private static final int CARRY_BLOCKS = 4;
    /** A step closer is picked for this many of the next cells, looked for among this many. */
    private static final int NEXT_CELLS = 5, NEXT_CELLS_SCAN = 24;

    // =========================================================================
    // Asked by BuilderActivity
    // =========================================================================

    /** A project in this village the Builder could work on now. */
    static boolean available(Activity.Context ctx) {
        if (!ProfessionSettings.of(ctx.npc(), BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.BUILD_ENABLED)) {
            return false;
        }
        long now = ctx.level().getGameTime();
        String dimension = ctx.level().dimension().location().toString();
        for (BuildProjects.Project project : BuildProjects.get(ctx.level().getServer()).forVillage(ctx.mgr().getVillageId())) {
            if (freeEnd(ctx, project, dimension, now) != null) return true;
        }
        return false;
    }

    /** An order he can't go on with is told on his own screen, also while he looks at houses meanwhile. True: there is one. */
    static boolean tellWhy(Activity.Context ctx) {
        if (!ProfessionSettings.of(ctx.npc(), BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.BUILD_ENABLED)) return false;
        HeldUp held = HeldUp.of(ctx.level().getServer(), ctx.mgr().getVillageId(), ctx.level().dimension().location().toString());
        if (held == null) return false;
        WorkTrouble.note(ctx, held.reason(), "BUILDER " + held.order().name + ": " + held.order().status.text(), held.item());
        return true;
    }

    boolean moving() {
        return sub instanceof MoveActivity && !poses.isBusy();
    }

    Result tick(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        // Going down on the knee, getting up, reading the plan: that first.
        if (poses.busy(npc)) return Result.WORKING;
        // A walk or a trip starts on his feet; on a walk to a cell he may have its block in his arms.
        if (sub != null && poses.finish(npc, sub instanceof MoveActivity)) return Result.WORKING;
        Result result = work(ctx);
        // Nothing to build now: up from the knee, and a look at what he finished, before he goes inspecting.
        return result == Result.NOTHING && poses.finish(npc, false) ? Result.WORKING : result;
    }

    private Result work(Activity.Context ctx) {
        if (tripOrderGone(ctx)) {
            // Stopped like an interrupt: what it carries stays in the pack; below it lets go of its own hold only.
            diary(ctx, "BUILDER trip stopped: its order was cancelled or paused");
            sub.stop(ctx);
            sub = null;
            fetching = null;
            making = null;
            loads.clear();
            MAKING.remove(ctx.npc().getUUID());
        }
        if (sub != null) return tickSub(ctx);
        MinecraftServer server = ctx.level().getServer();
        BuildProjects projects = BuildProjects.get(server);
        long now = ctx.level().getGameTime();
        BuildProjects.Project project = projectId == null ? null : projects.byId(projectId);
        // The other Builder finished it: this one's blocks go to storage too, as after finishing.
        Integer learned = projectId != null && project == null ? FINISHED_WITH_PARTNER.remove(projectId) : null;
        boolean partnerFinished = learned != null;
        if (partnerFinished) ctx.brain().onBuildingFinished(ctx, learned);
        // Back after a long break and another Builder took its end: it looks again (the other end, another order).
        if (project != null && !stillMine(ctx, project, now)) project = null;
        if (project == null || waits(ctx, project, now) || project.paused) {
            // Cancelled, paused or waiting: whatever was half done belongs to it, not to the next one.
            release(ctx);
            timer = 0;
            target = null;
            action = null;
            arrivedFor = null;
            emptyHand(ctx);
            if (partnerFinished && bankLeftovers(ctx) == Result.WORKING) return Result.WORKING;
            project = claim(ctx, projects, now);
            if (project == null) return Result.NOTHING;
        }
        hold(ctx, project.id, now);
        Blueprint blueprint = ProjectBlueprints.get(server, project.fileHash);
        if (blueprint == null) {
            if (ProjectBlueprints.failed(project.fileHash)) {
                if (!ProjectBlueprints.gaveUp(project.fileHash)) {
                    waitAll(ctx, project, now, BuildStatus.of(BuildStatus.Kind.UNREADABLE));
                    return Result.NOTHING;
                }
                project.waitUntil = Long.MAX_VALUE;
                status(ctx, project, BuildStatus.of(BuildStatus.Kind.NO_FILE));
                release(ctx);
                return Result.NOTHING;
            }
            return Result.WORKING;
        }
        SiteTally tally = SiteTally.ready(server, project);
        // The site is still being counted (a moment, after a restart or for a new order): nothing is changed before that.
        if (tally == null) return Result.WORKING;
        if (pauseUntil > now) {
            poses.finish(ctx.npc(), false);
            return Result.WORKING;
        }
        if (hanging != null) return hang(ctx, project, blueprint, tally, now);
        if (standing != null) return atStand(ctx, project, blueprint, tally, now);
        if (timer > 0) {
            if (!ownMove) animate(ctx);
            else if (poses.holdWork(ctx.npc())) {
                timer = blockTicks + poses.extra() + 1;   // its clip had to start over
                if (action != BuildSite.Need.PLACE && target != null) {
                    if (poses.toolOut()) showThrown(ctx, target);
                    else {
                        Item tool = digTool(ctx.level().getBlockState(target));
                        if (tool != null) show(ctx, tool, blockTicks + 6);
                    }
                }
            }
            if (--timer == 0) act(ctx, project, blueprint, tally);
            return Result.WORKING;
        }
        return next(ctx, project, blueprint, tally, now);
    }

    /**
     * A fetch or making trip whose order was cancelled or paused (bug review round 4): no more village
     * blocks go into it. A walk to a cell or a deposit is short and harmless, so it finishes.
     */
    private boolean tripOrderGone(Activity.Context ctx) {
        if (!WalkFeel.buildErrandStop || projectId == null) return false;
        if (!(sub instanceof FetchFromStorageActivity || sub instanceof MakeBuildMaterialsActivity)) return false;
        BuildProjects.Project project = BuildProjects.get(ctx.level().getServer()).byId(projectId);
        return project == null || project.paused;
    }

    void stop(Activity.Context ctx) {
        if (sub != null) sub.stop(ctx);
        sub = null;
        fetching = null;
        making = null;
        loads.clear();
        banking = false;
        finishing = false;
        timer = 0;
        target = null;
        action = null;
        arrivedFor = null;
        noCloserFor = null;
        noNearerFor = null;
        bodyAt = null;
        steppingCloser = false;
        cameTo = null;
        walkingTo = null;
        letGoOfToken(ctx);
        letGoOfStand(ctx);
        emptyHand(ctx);
        poses.drop(ctx.npc());
        // The claim stays until it runs out, so this Builder carries on after the interrupt; its cell is free now.
        working(ctx, -1);
        MAKING.remove(ctx.npc().getUUID());
        away(ctx);
    }

    /** Off to eat, to sleep, to anything else: his order does not go on saying "Building", unless the other Builder is at it. */
    private void away(Activity.Context ctx) {
        BuildProjects.Project project = projectId == null ? null : BuildProjects.get(ctx.level().getServer()).byId(projectId);
        if (project == null || project.paused || !project.status.atWork()) return;
        Claim other = partner(ctx, project, ctx.level().getGameTime());
        if (other != null && other.cell() >= 0) return;
        status(ctx, project, project.status.away());
    }

    // =========================================================================
    // Finding the next cell
    // =========================================================================

    private Result next(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        ServerLevel level = ctx.level();
        if (arrived(ctx, project, now)) standingBy = 0;
        int cells = BuildSite.cells(blueprint), top = topLayer(ctx, project, tally);
        if (project.wallsLeft && project.phase == BuildProjects.Project.REST) {
            // The gap he had stopped over is closed, or he is not to wait for it: up with the walls again before he goes on
            // with doors and glass. What he goes on without stays in shortOf, so its gaps don't call him back here.
            int wall = tally.lowestGap(true, item -> !project.shortOf.containsKey(item));
            if (wall >= 0 && wall <= top) goBack(project, BuildProjects.Project.SOLID, wall);
        }
        int partners = partnerCell(ctx, project, now);
        if (project.leftovers && !tally.gathered() && (project.phase != project.lastPhase() || project.cursor < cells)) {
            // Restarted in the middle of a pass over the leftovers: to its end, where the site is looked over again.
            project.phase = project.lastPhase();
            project.cursor = cells;
            project.back = -1;
            project.aside.clear();
            project.changedThisPass++;
        }
        for (int scanned = 0, passed = 0; scanned < SCAN_PER_TICK && passed < SKIP_PER_TICK; passed++) {
            if (project.cursor >= cells) {
                Result ended = endPhase(ctx, project, blueprint, tally, now);
                if (ended != null) return ended;
                partners = partnerCell(ctx, project, now);
                continue;
            }
            if (BuildSite.settleBack(blueprint, project)) {
                // The far-end marker moved to this layer, or the layer was done: look again from the top.
                BuildProjects.get(level.getServer()).touched();
                continue;
            }
            int layer = BuildSite.layer(blueprint, project.cursor);
            if (layer != lastLayer) {
                // A finished layer: the village map and walking routes catch up at once.
                if (lastLayer >= 0 && (project.phase != BuildProjects.Project.CLEAR || project.takeDown)) ctx.mgr().updateMapNow();
                lastLayer = layer;
                stretchLost.clear();
            }
            boolean tooHigh = layer > top && project.phase != BuildProjects.Project.CLEAR;
            if (tooHigh && project.phase == BuildProjects.Project.SOLID) {
                // No higher over the gap: what else goes in below comes first.
                project.phase++;
                project.cursor = 0;
                project.back = -1;
                project.aside.clear();
                project.wallsLeft = true;
                BuildProjects.get(level.getServer()).touched();
                partners = partnerCell(ctx, project, now);
                continue;
            }
            int index = mark(project);
            if (tooHigh && partners < 0) return outOfBlocks(ctx, project);
            if (index == partners && !tooHigh && standingBy % STRETCH_LOOK_TICKS == 0) {
                // The other Builder is at the marker's cell: there may be more of this layer left.
                Result more = stretch(ctx, project, blueprint, tally, partners, now);
                if (more != null) return more;
            }
            if (index == partners || tooHigh) {
                // The one cell left between the two is the other Builder's: the layer is theirs to finish.
                // It stands by a little (the next layer is usually a moment away), then goes inspecting.
                working(ctx, -1);
                if (standingBy++ < STAND_BY_TICKS) return stand(ctx);
                standingBy = 0;
                return Result.NOTHING;
            }
            int cell = BuildSite.cell(blueprint, project.phase, index);
            if (!tally.visits(cell) || project.aside.contains(index)) {
                pass(project);
                working(ctx, -1);
                continue;
            }
            scanned++;
            BlockPos local = BuildSite.local(blueprint, project.phase, index);
            BlockPos pos = project.origin.offset(local);
            if (!level.hasChunkAt(pos)) {
                if (WalkFeel.buildUnloaded) {
                    // The far side of a big site can be unloaded while the player is away. Put off, three passes
                    // later the order would end with those blocks missing: this Builder waits and looks again.
                    wait(ctx, project, now, BuildStatus.of(BuildStatus.Kind.FAR));
                    return Result.NOTHING;
                }
                begunPhase = -1;
                defer(ctx, project, PutOff.NONE);
                continue;
            }
            BlockState wanted = BuildSite.wanted(blueprint, local);
            BuildSite.Need need = BuildSite.need(level, project, cell, pos, wanted);
            if (need == BuildSite.Need.NOTHING || need == BuildSite.Need.CLEAR && tally.theirs(level, cell)) {
                tally.passed(level, cell);
                pass(project);
                working(ctx, -1);
                continue;
            }
            if (need == BuildSite.Need.PLACE && !project.leftovers && BuildItems.isWater(wanted)) {
                // Last of all, once everything else had its turn: it would run through the open walls and take the torches along.
                pass(project);
                working(ctx, -1);
                continue;
            }
            if (need != BuildSite.Need.TURN && project.phase != BuildProjects.Project.CLEAR && isShort(ctx, project, wanted)) {
                // None of this block to be had: the gap stays open and he builds on.
                pass(project);
                working(ctx, -1);
                continue;
            }
            Result better = stretch(ctx, project, blueprint, tally, partners, now);
            if (better != null) return better;
            startOn(ctx, project, index);
            return begin(ctx, project, blueprint, pos, wanted, need, now, false);
        }
        return Result.WORKING;
    }

    private void startOn(Activity.Context ctx, BuildProjects.Project project, int index) {
        begun = index;
        begunPhase = project.phase;
        working(ctx, index);
        standingBy = 0;
    }

    // =========================================================================
    // A stretch from one spot (round 22 of the 12-28 plan)
    // =========================================================================

    /** What of this layer he looks over for his next spot: so far to each side of him, and so many blocks of walking. */
    private static final int STRETCH_WINDOW = 12, STRETCH_STEPS = 24;
    /** Spots tried for nothing before he goes by the marker again; and how often he looks while he stands by. */
    private static final int STRETCH_TRIES = 3, STRETCH_LOOK_TICKS = 20;
    /** Spots to heave from that he checks for a clear sight. */
    private static final int STRETCH_LOOKS = 8;

    /**
     * All of the marker's layer he gets at from where he stands, then a walk to the spot for the most of what is near
     * ({@link Stretch}). Only cells he has the block for, and none the marker would pass or put off: the marker stays at the
     * first open cell of all and sees to those. Null: nothing here for him, the marker's cell is next.
     */
    @Nullable
    private Result stretch(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally,
                           int partners, long now) {
        if (!WalkFeel.buildStretch || !WalkFeel.buildClose || !WalkFeel.buildMoves) return null;
        if (stepsIn(ctx)) return Result.WORKING;
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        BlockPos feet = NavGraph.feetCell(npc), avoid = WalkFeel.buildApart ? partnerPos(ctx, project, now) : null;
        int fx = feet.getX(), fy = feet.getY(), fz = feet.getZ();
        List<Stretch.Cell> here = open(ctx, project, blueprint, tally, partners, feet, 2, null);
        here.removeIf(cell -> !Stretch.byHand(fx, fy, fz, cell)
                || leavesFloor(ctx, project, blueprint, feet, new BlockPos(cell.x(), cell.y(), cell.z())));
        if (!here.isEmpty()) return startHere(ctx, project, blueprint, here, feet, now);
        if (stretchTried.size() >= STRETCH_TRIES || stretchLost.size() >= STRETCH_TRIES) return null;
        List<Stretch.Cell> open = open(ctx, project, blueprint, tally, partners, feet, STRETCH_WINDOW, avoid);
        if (open.isEmpty()) return null;
        // As in begin(): the map knows of the blocks he has just put down.
        ctx.mgr().updateMapNow();
        List<Stretch.Tile> tiles = stretchTiles(ctx, project, blueprint, feet, avoid);
        if (tiles.isEmpty()) return null;
        List<Stretch.Cell> high = Stretch.outOfHand(tiles, open);
        if (WalkFeel.buildFar) {
            // Up there no hand gets from anywhere: from here, while he sees it.
            List<Stretch.Cell> up = new ArrayList<>(high);
            up.removeIf(cell -> !heaves(level, feet, cell));
            if (!up.isEmpty()) return startHere(ctx, project, blueprint, up, feet, now);
        }
        tiles.removeIf(tile -> tile.x() == fx && tile.y() == fy && tile.z() == fz);
        Stretch.Tile spot = Stretch.spot(tiles, open, false);
        if (spot != null) {
            for (Stretch.Cell cell : open) {
                if (Stretch.byHand(spot.x(), spot.y(), spot.z(), cell)) return walkToStretch(ctx, project, blueprint, cell, spot);
            }
        }
        for (int looks = 0; WalkFeel.buildFar && !high.isEmpty() && looks < STRETCH_LOOKS; looks++) {
            spot = Stretch.spot(tiles, high, true);
            if (spot == null) return null;
            BlockPos at = new BlockPos(spot.x(), spot.y(), spot.z());
            for (Stretch.Cell cell : high) if (heaves(level, at, cell)) return walkToStretch(ctx, project, blueprint, cell, spot);
            tiles.remove(spot);
        }
        return null;
    }

    private static boolean heaves(ServerLevel level, BlockPos feet, Stretch.Cell cell) {
        return Stretch.heaves(feet.getX(), feet.getY(), feet.getZ(), cell) && sees(level, feet, new BlockPos(cell.x(), cell.y(), cell.z()));
    }

    /** One of these cells, from where he stands. The one he waits at for somebody to step out of comes first. */
    private Result startHere(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, List<Stretch.Cell> here,
                             BlockPos feet, long now) {
        Stretch.Cell cell = null;
        for (Stretch.Cell one : here) if (bodyAt != null && bodyAt.equals(new BlockPos(one.x(), one.y(), one.z()))) cell = one;
        if (cell == null) {
            cell = Stretch.next(feet.getX(), feet.getY(), feet.getZ(), here, ctx.npc().getYRot(), BuilderPoses.kneeling(ctx.npc()));
        }
        BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z()), local = pos.subtract(project.origin);
        BlockState wanted = BuildSite.wanted(blueprint, local);
        BuildSite.Need need = BuildSite.need(ctx.level(), project, blueprint.index(local.getX(), local.getY(), local.getZ()), pos, wanted);
        startOn(ctx, project, cell.index());
        return begin(ctx, project, blueprint, pos, wanted, need, now, true);
    }

    private Result walkToStretch(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, Stretch.Cell cell,
                                 Stretch.Tile spot) {
        BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z());
        startOn(ctx, project, cell.index());
        Result result = walk(ctx, pos, new BlockPos(spot.x(), spot.y(), spot.z()),
                cell.placing() ? BuildSite.wanted(blueprint, pos.subtract(project.origin)) : null);
        toStretch = true;
        return result;
    }

    /**
     * The cells of the marker's layer within {@code side} of him that he can do now; {@code other}: where the other Builder
     * stands, who does what is nearer to them.
     */
    private List<Stretch.Cell> open(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally,
                                    int partners, BlockPos feet, int side, @Nullable BlockPos other) {
        ServerLevel level = ctx.level();
        List<Stretch.Cell> open = new ArrayList<>();
        int y = BuildSite.local(blueprint, project.phase, project.cursor).getY(), px = feet.getX() - project.origin.getX(),
                pz = feet.getZ() - project.origin.getZ();
        boolean free = free(ctx);
        Map<Item, Integer> onHand = new HashMap<>();
        for (int z = Math.max(0, pz - side); z <= Math.min(blueprint.sizeZ() - 1, pz + side); z++) {
            for (int x = Math.max(0, px - side); x <= Math.min(blueprint.sizeX() - 1, px + side); x++) {
                int index = BuildSite.index(blueprint, project.phase, x, y, z), cell = blueprint.index(x, y, z);
                if (index < project.cursor || BuildSite.doneFromBack(blueprint, project, index) || index == partners
                        || project.aside.contains(index) || !tally.visits(cell)) continue;
                BlockPos local = new BlockPos(x, y, z), pos = project.origin.offset(local);
                if (other != null && other.distSqr(pos) < feet.distSqr(pos) || !level.hasChunkAt(pos)) continue;
                BlockState wanted = BuildSite.wanted(blueprint, local);
                BuildSite.Need need = BuildSite.need(level, project, cell, pos, wanted);
                boolean placing = need == BuildSite.Need.PLACE;
                if (need == BuildSite.Need.NOTHING || need == BuildSite.Need.CLEAR && tally.theirs(level, cell)) continue;
                if (need != BuildSite.Need.TURN && project.phase != BuildProjects.Project.CLEAR && isShort(ctx, project, wanted)) continue;
                if (placing) {
                    if (BuildItems.isWater(wanted)) continue;
                    if (!free) {
                        Item item = BuildItems.of(wanted), plant = BuildItems.plant(wanted);
                        if (onHand.computeIfAbsent(item, one -> onHand(ctx, project, one)) < BuildItems.count(wanted, item)
                                || plant != Items.AIR && onHand.computeIfAbsent(plant, one -> onHand(ctx, project, one)) < 1) continue;
                    }
                    if (keptOut(level, project, blueprint, pos, wanted) != null) continue;
                }
                open.add(new Stretch.Cell(index, pos.getX(), pos.getY(), pos.getZ(), placing, placing && BuilderMove.pick(1, 0, 0,
                        BuilderPoses.small(level, pos, wanted), BuilderPoses.tall(wanted), false, 0).move().kneels()));
            }
        }
        return open;
    }

    /** Where he can walk to from here, and how far it is; his own tile too. Empty when he is not on the map. */
    private List<Stretch.Tile> stretchTiles(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos feet,
                                            @Nullable BlockPos avoid) {
        NavGraph graph = ctx.mgr().getGraph();
        NavNode start = graph == null ? null : graph.nodeAt(feet.getX(), feet.getY(), feet.getZ());
        List<Stretch.Tile> tiles = new ArrayList<>();
        if (start == null) return tiles;
        record Step(NavNode node, double steps) {}
        Map<NavNode, Double> least = new HashMap<>();
        java.util.PriorityQueue<Step> queue = new java.util.PriorityQueue<>(java.util.Comparator.comparingDouble(Step::steps));
        least.put(start, 0.0);
        queue.add(new Step(start, 0));
        while (!queue.isEmpty()) {
            Step step = queue.poll();
            if (step.steps() > least.get(step.node())) continue;
            BlockPos at = step.node().feetPos();
            if (step.node().isRoutable() && !stretchTried.contains(at) && !stretchLost.contains(at)
                    && (avoid == null || !at.closerThan(avoid, 1.5)) && !noPlace(ctx.level(), project, blueprint, at)) {
                tiles.add(new Stretch.Tile(at.getX(), at.getY(), at.getZ(), step.steps()));
            }
            for (NavNode next : step.node().neighbours()) {
                if (!next.isRoutable() || !step.node().canStepTo(next) || step.node().hasFailedStepTo(next)) continue;
                double steps = step.steps() + Math.sqrt(next.feetPos().distSqr(at));
                if (steps > STRETCH_STEPS || steps >= least.getOrDefault(next, Double.MAX_VALUE)) continue;
                least.put(next, steps);
                queue.add(new Step(next, steps));
            }
        }
        return tiles;
    }

    /** The walk ended near its spot: the last step onto it, before he looks what he can do from there. True while he takes it. */
    private boolean stepsIn(Activity.Context ctx) {
        if (cameTo == null) return false;
        BlockPos spot = cameTo;
        if (WalkFeel.buildMoves && Math.abs(spot.getY() - ctx.npc().getY()) < 0.6
                && spot.distToCenterSqr(ctx.npc().getX(), spot.getY() + 0.5, ctx.npc().getZ()) < 1.5 * 1.5
                && poses.stepIn(ctx.npc(), spot)) {
            label(ctx, "build");
            return true;
        }
        cameTo = null;
        return false;
    }

    /** On his feet with empty hands, for a moment with nothing to do on the site. */
    private Result stand(Activity.Context ctx) {
        emptyHand(ctx);
        if (!poses.finish(ctx.npc(), false)) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        return Result.WORKING;
    }

    /**
     * End of a phase: the next phase, or after the last one a look over the whole site. What is wrong then is all the
     * next pass goes to (put off, or broken behind him); with nothing wrong the order is done. Passes that change
     * nothing come 30 s apart, and the third one ends the order without those blocks. Blocks he is out of and spots a
     * player has to free never end it: he waits for them. Null means keep scanning.
     */
    @Nullable
    private Result endPhase(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally,
                            long now) {
        BuildProjects projects = BuildProjects.get(ctx.level().getServer());
        if (project.phase < project.lastPhase()) {
            project.phase++;
            project.cursor = 0;
            project.back = -1;
            project.aside.clear();
            lastLayer = -1;
            projects.touched();
            return null;
        }
        if (project.takeDown && !project.leftovers) {
            // Its armour stands too, while they have a floor; the other Builder, if one is at them, does them all.
            Claim other = partner(ctx, project, now);
            Result stand = other != null && other.villager().equals(project.stands.setter) ? null
                    : nextStand(ctx, project, blueprint, tally, now);
            if (stand != null) return stand;
            // The first pass of taking down goes only to what hangs on the walls: with none of that it was no idle one.
            project.changedThisPass++;
        }
        // Said before the look: from here on, what stands there and was not put off is somebody's own.
        project.leftovers = true;
        if (!tally.lookOver(ctx.level())) return stand(ctx);
        int wrong = tally.gather(ctx.level());
        if (wrong == 0) return complete(ctx, project, blueprint, tally, now);
        tally.publish(ctx.level().getServer());
        int held = tally.held(project::waitsFor);
        int forgone = tally.forgone(project::waitsFor, item -> project.shortOf.containsKey(item) && project.goesWithout(item));
        boolean idle = project.changedThisPass == 0;
        project.phase = BuildProjects.Project.CLEAR;
        project.cursor = 0;
        project.back = -1;
        project.aside.clear();
        project.changedThisPass = 0;
        project.deferred = 0;
        project.wallsLeft = false;
        lastLayer = -1;
        projects.touched();
        if (held + forgone == wrong) {
            // All that is left lacks blocks: he waits for some of them, or he was not to wait and is done.
            if (held > 0 || !idle) project.idlePasses = 0;
            if (held > 0) return outOfBlocks(ctx, project);
            // What came in the ten seconds since his last look still goes in. Not for ever, should it not go in after all.
            if (project.idlePasses < MAX_IDLE_PASSES) {
                project.shortLooks.remove(ctx.npc().getUUID());
                if (arrived(ctx, project, now)) {
                    project.idlePasses++;
                    return null;
                }
            }
            return complete(ctx, project, blueprint, tally, now);
        }
        if (!idle) {
            project.idlePasses = 0;
            return null;
        }
        if (++project.idlePasses >= MAX_IDLE_PASSES && held == 0) {
            return complete(ctx, project, blueprint, tally, now);
        }
        int stuck = wrong - held - forgone;
        if (project.takeDown) {
            waitAll(ctx, project, now, BuildStatus.of(BuildStatus.Kind.DOWN_LATER, stuck));
            return Result.NOTHING;
        }
        boolean noWay = tally.unreached(project.shortOf::containsKey) * 2 > stuck;
        waitAll(ctx, project, now, stillNeeded(ctx, project,
                BuildStatus.of(noWay ? BuildStatus.Kind.NO_WAY : BuildStatus.Kind.LATER, stuck)));
        return Result.NOTHING;
    }

    // =========================================================================
    // Blocks he is out of (round 4 of the 12-28 plan)
    // =========================================================================

    /** The highest layer he may work on now: no more than {@link BuildSite#GAP_LAYERS} over the lowest gap in the walls. */
    private static int topLayer(Activity.Context ctx, BuildProjects.Project project, SiteTally tally) {
        if (project.shortOf.isEmpty() || free(ctx)) return Integer.MAX_VALUE;
        int gap = tally.lowestGap(true, project::waitsFor);
        return gap < 0 ? Integer.MAX_VALUE : gap + BuildSite.GAP_LAYERS;
    }

    /** None of this block is to be had, and he has too few on him for one. */
    private static boolean isShort(Activity.Context ctx, BuildProjects.Project project, BlockState wanted) {
        if (project.shortOf.isEmpty() || free(ctx)) return false;
        return isShort(ctx, project, wanted, BuildItems.of(wanted)) || isShort(ctx, project, wanted, BuildItems.plant(wanted));
    }

    private static boolean isShort(Activity.Context ctx, BuildProjects.Project project, BlockState wanted, Item item) {
        return project.shortOf.containsKey(item) && onHand(ctx, project, item) < BuildItems.count(wanted, item);
    }

    /** Sends the order's markers back to this layer, unless they are not past it yet. */
    private static void goBack(BuildProjects.Project project, int phase, int layer) {
        int start = layer * project.sizeX * project.sizeZ;
        if (phase > project.phase || phase == project.phase && start >= project.cursor) return;
        project.phase = phase;
        project.cursor = start;
        project.back = -1;
        project.aside.clear();
        if (phase == BuildProjects.Project.SOLID) project.wallsLeft = false;
    }

    /**
     * None of {@code item} to be had now: he leaves its cells open, goes on, and looks for it again every ten seconds;
     * {@code later}: a trip for it failed, so not before 30 seconds.
     */
    private Result ranOut(Activity.Context ctx, BuildProjects.Project project, Item item, ShortWhy why, boolean later) {
        long now = ctx.level().getGameTime();
        if (!WalkFeel.buildGaps) {
            wait(ctx, project, now, BuildStatus.of(BuildStatus.Kind.NEEDS)
                    .with(List.of(new BuildStatus.Missing(item, 1, why)), 0, null));
            return Result.NOTHING;
        }
        project.shortOf.put(item, why);
        if (later) project.shortUntil.put(item, now + WAIT_TICKS);
        else project.shortUntil.remove(item);
        project.shortLooks.put(ctx.npc().getUUID(), now + SHORT_LOOK_TICKS);
        BuildProjects.get(ctx.level().getServer()).touched();
        diary(ctx, "BUILDER " + project.name + ": out of " + name(item) + (why == ShortWhy.NONE ? "" : " (" + why + ")")
                + ", goes on without");
        emptyHand(ctx);
        return Result.WORKING;
    }

    /**
     * Nothing left to do without the blocks he is out of, or before a player has emptied a chest: he does other work
     * until then ({@link #arrived}).
     */
    private Result outOfBlocks(Activity.Context ctx, BuildProjects.Project project) {
        project.outOf = true;
        status(ctx, project, stillNeeded(ctx, project, BuildStatus.of(BuildStatus.Kind.NEEDS)));
        emptyHand(ctx);
        target = null;
        action = null;
        release(ctx);
        return Result.NOTHING;
    }

    /**
     * Every ten seconds: did some of the blocks he is out of come (storage, the pack, given), can some be made now, or
     * does nothing miss them any more? Then the markers go back to the lowest gap for them. While he waits also: is one
     * of the spots free that needed a player? True when anything did.
     */
    private static boolean arrived(Activity.Context ctx, BuildProjects.Project project, long now) {
        if (project.shortOf.isEmpty() && !project.outOf) return false;
        MinecraftServer server = ctx.level().getServer();
        SiteTally tally = SiteTally.ready(server, project);
        UUID own = ctx.npc().getUUID();
        if (tally == null) return false;
        if (project.leftovers && !tally.gathered()) {
            // Which gaps this pass has is not known yet (the site is being looked over): nothing is taken off the list.
            boolean waited = project.outOf;
            project.outOf = false;
            return waited;
        }
        if (project.shortLooks.getOrDefault(own, 0L) > now) return false;
        project.shortLooks.put(own, now + SHORT_LOOK_TICKS);
        List<Item> came = new ArrayList<>(), toMake = new ArrayList<>();
        for (Item item : project.shortOf.keySet()) {
            int each = tally.fewest(item);
            if (each == 0 || free(ctx)) came.add(item);
            else if (project.shortUntil.getOrDefault(item, 0L) > now) continue;
            else if (onHand(ctx, project, item) + BuildOrders.stored(ctx.mgr(), ctx.level(), item) >= each) came.add(item);
            else toMake.add(item);
        }
        Map<Item, ShortWhy> whyNot = new HashMap<>();
        if (!toMake.isEmpty() && ProfessionSettings.of(ctx.npc(), BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.MAKE_MISSING)) {
            came.addAll(MakeBuildMaterialsActivity.makeable(ctx, project, toMake, whyNot));
        } else {
            for (Item item : toMake) whyNot.put(item, MakeBuildMaterialsActivity.whyOff(ctx, item));
        }
        // The reason of ten seconds ago may be mended (a furnace, more logs) and another one be in the way now.
        boolean otherWhy = false;
        for (Map.Entry<Item, ShortWhy> each : whyNot.entrySet()) {
            otherWhy |= project.shortOf.put(each.getKey(), each.getValue()) != each.getValue();
        }
        boolean freed = project.outOf && (InTheWay.freed(ctx.mgr(), project, tally, ctx.level())
                || project.shortOf.keySet().stream().noneMatch(project::waitsFor) && project.askedCells().length == 0);
        if (came.isEmpty() && !freed) {
            if (otherWhy) {
                BuildProjects.get(server).touched();
                if (project.outOf) status(ctx, project, stillNeeded(ctx, project, BuildStatus.of(BuildStatus.Kind.NEEDS)));
            }
            return false;
        }
        for (Item item : came) {
            project.shortOf.remove(item);
            project.shortUntil.remove(item);
            if (project.phase == BuildProjects.Project.CLEAR) continue;
            int wall = tally.lowestGap(true, item::equals), other = tally.lowestGap(false, item::equals);
            if (wall >= 0) goBack(project, BuildProjects.Project.SOLID, wall);
            else if (other >= 0) goBack(project, BuildProjects.Project.REST, other);
        }
        if (came.isEmpty() && project.phase != BuildProjects.Project.CLEAR) {
            // Freed while he stood under a missing wall, in the middle of a pass: to its end, where all that is left is
            // gathered anew. Never back to clearing in a first pass: that would take what a player put there since.
            project.phase = BuildProjects.Project.REST;
            project.cursor = project.sizeX * project.sizeY * project.sizeZ;
            project.back = -1;
            project.aside.clear();
            project.changedThisPass++;
        }
        project.outOf = false;
        BuildProjects.get(server).touched();
        return true;
    }

    /** {@code status} with what he has none of, in the order he came to it, and what a player is to see to. */
    private static BuildStatus stillNeeded(Activity.Context ctx, BuildProjects.Project project, BuildStatus status) {
        SiteTally tally = SiteTally.known(project);
        List<BuildStatus.Missing> missing = new ArrayList<>();
        int kinds = 0;
        for (Map.Entry<Item, ShortWhy> each : project.shortOf.entrySet()) {
            if (project.goesWithout(each.getKey()) || ++kinds > MOST_NAMED) continue;
            int count = tally == null ? 0 : tally.missing(each.getKey()) - onHand(ctx, project, each.getKey());
            missing.add(new BuildStatus.Missing(each.getKey(), Math.max(1, count), each.getValue()));
        }
        return status.with(missing, kinds - missing.size(), InTheWay.asks(ctx.mgr(), project, ctx.level()));
    }

    /** {@code fromHere}: chosen by {@link #stretch} to be done from where he stands, with no look for a better spot. */
    private Result begin(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos pos,
                         BlockState wanted, BuildSite.Need need, long now, boolean fromHere) {
        ServerLevel level = ctx.level();
        InventoryManager pack = ctx.npc().getInventory();
        // Free Building: nothing dug up is kept and nothing is fetched.
        boolean free = free(ctx);
        if (project.takeDown) {
            TakeDown.Load load = InTheWay.takeDown(ctx.mgr(), project, blueprint, level, pos);
            if (load.why() != null) {
                defer(ctx, project, load.why());
                return Result.WORKING;
            }
            // An empty place for each kind that goes to storage; once for a cell, storage may be full itself.
            int kinds = TakeDown.slots(level, project, blueprint, load), empty = emptySlots(pack);
            if (empty < kinds && (empty == 0 || !pos.equals(roomFor))) {
                roomFor = pos;
                return bank(ctx, null);
            }
        } else if (need == BuildSite.Need.CLEAR) {
            PutOff why = InTheWay.dig(ctx.mgr(), project, level, pos);
            if (why != null) {
                // Left for last; what a player has to see to is on the order's line, with an outline on the spot.
                defer(ctx, project, why);
                return Result.WORKING;
            }
            if (!free && !pack.hasEmptySlot()) return bank(ctx, null);
        } else if (need == BuildSite.Need.PLACE && !free) {
            Item item = BuildItems.of(wanted), plant = BuildItems.plant(wanted);
            int each = BuildItems.count(wanted, item);
            if (onHand(ctx, project, item) < each) return fetch(ctx, project, blueprint, item, BuildItems.all(wanted), each, now);
            if (plant != Items.AIR && onHand(ctx, project, plant) < 1) {
                return fetch(ctx, project, blueprint, plant, BuildItems.all(plant), 1, now);
            }
        }
        boolean placing = need == BuildSite.Need.PLACE;
        if (stepsIn(ctx)) return Result.WORKING;
        BlockPos avoid = WalkFeel.buildApart ? partnerPos(ctx, project, now) : null;
        BlockPos feet = NavGraph.feetCell(ctx.npc());
        boolean far = WalkFeel.buildFar;
        // Near enough for one of his moves from here; by hand is better still, and he looks for that before he throws.
        boolean near = handy(feet, pos, placing) && (!far || reaches(feet, pos)) && !leavesFloor(ctx, project, blueprint, feet, pos);
        if (!fromHere && WalkFeel.buildClose && !pos.equals(arrivedFor) && !pos.equals(noCloserFor)
                && !(near && (!far || byHand(feet, pos, placing)))) {
            // The map learns of his own blocks only after ten quiet seconds: without this he walked against the wall he had
            // just put there and stood pushing at it. A small piece of map, and nothing at all when no block changed.
            ctx.mgr().updateMapNow();
            BlockPos spot = closeSpot(ctx, project, blueprint, pos, need, avoid);
            if (spot != null && near && !byHand(spot, pos, placing)) spot = null;      // no better there than here
            if (spot != null) {
                steppingCloser = true;
                return walk(ctx, pos, spot, placing ? wanted : null);
            }
            noCloserFor = pos;
        }
        if (!fromHere && far && !near && !pos.equals(arrivedFor) && !pos.equals(noNearerFor)) {
            // His hands get at it from nowhere: the nearest spot that sees it, asked once a cell. When the walk there
            // fails he does it from where he is, if that is in reach.
            noNearerFor = pos;
            highFor = null;
            BlockPos spot = farSpot(ctx, project, blueprint, pos, need, avoid);
            if (spot == null && avoid != null && !inReach(ctx, pos)) spot = farSpot(ctx, project, blueprint, pos, need, null);
            if (spot == null && !inReach(ctx, pos)) {
                highFor = pos;
                spot = highSpot(ctx, project, blueprint, pos, avoid);
                if (spot == null && avoid != null && !throwsUp(feet, pos, 1)) spot = highSpot(ctx, project, blueprint, pos, null);
            }
            if (spot != null) {
                steppingCloser = true;
                return walk(ctx, pos, spot, placing ? wanted : null);
            }
        }
        if (!inReach(ctx, pos) && !(pos.equals(highFor) && throwsUp(feet, pos, 1))) {
            if (far || pos.equals(arrivedFor)) {
                defer(ctx, project, PutOff.OUT_OF_REACH);
                return Result.WORKING;
            }
            BlockPos spot = standSpot(ctx, project, blueprint, pos, avoid);
            // Nowhere else in reach: beside the other Builder is still better than putting the cell off.
            if (spot == null && avoid != null) spot = standSpot(ctx, project, blueprint, pos, null);
            if (spot == null) {
                defer(ctx, project, PutOff.OUT_OF_REACH);
                return Result.WORKING;
            }
            return walk(ctx, pos, spot, placing ? wanted : null);
        }
        if (placing) {
            // All that could keep the block out he looks at before he swings it in, not after.
            List<LivingEntity> bodies = InTheWay.bodies(level, pos, wanted, ctx.npc());
            if (!bodies.isEmpty()) return waitFor(ctx, project, bodies, pos, wanted, now);
            PutOff why = InTheWay.inItHimself(level, pos, wanted, ctx.npc()) ? PutOff.OUT_OF_REACH
                    : keptOut(level, project, blueprint, pos, wanted);
            if (why != null) {
                defer(ctx, project, why);
                return Result.WORKING;
            }
        }
        if (project.takeDown) {
            List<LivingEntity> bodies = InTheWay.bodiesOn(level, pos, ctx.npc());
            if (!bodies.isEmpty()) return waitFor(ctx, project, bodies, pos, wanted, now);
            if (InTheWay.onItHimself(level, pos, ctx.npc())) {
                defer(ctx, project, PutOff.OUT_OF_REACH);
                return Result.WORKING;
            }
        }
        ownMove = false;
        blockTicks = handTicks(ctx);
        poses.pace(blockTicks);
        if (WalkFeel.buildMoves) {
            if (planUnread(ctx, project, now)) {
                emptyHand(ctx);
                poses.moment(ctx.npc(), VillagerAnimationState.BUILDER_PLAN, middle(project, blueprint));
                doing(ctx, project, BuildStatus.of(BuildStatus.Kind.PLAN));
                label(ctx, "build");
                return Result.WORKING;
            }
            // Down on his knee or up from it first; then this cell comes up again.
            if (!startMove(ctx, pos, wanted, placing)) {
                label(ctx, "build");
                return Result.WORKING;
            }
        }
        target = pos;
        action = need;
        timer = blockTicks + (ownMove ? poses.extra() : 0);
        if (!ownMove) {
            if (placing) show(ctx, BuildItems.of(wanted), timer + 5);
            else startDig(ctx, level.getBlockState(pos), blockTicks);
        }
        doing(ctx, project, BuildStatus.of(project.takeDown ? BuildStatus.Kind.DOWN : BuildStatus.Kind.BUILDING));
        label(ctx, "build");
        if (ownMove) poses.holdWork(ctx.npc());
        else animate(ctx);
        return Result.WORKING;
    }

    /**
     * Taking down: he is not to work from where he stands. It is a high floor, and from the second pass on the floors and the
     * stairs down go too; or the block is right under him.
     */
    private static boolean leavesFloor(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos feet,
                                       BlockPos pos) {
        return project.takeDown && (noPlace(ctx.level(), project, blueprint, feet) || InTheWay.onItHimself(ctx.level(), pos, ctx.npc()));
    }

    /**
     * Somebody stands where the block goes, or on the one that comes out. He looks at them for three seconds, an animal he
     * sends off meanwhile; if they are still there then, he goes on with another block and comes back to this one.
     */
    private Result waitFor(Activity.Context ctx, BuildProjects.Project project, List<LivingEntity> bodies, BlockPos pos,
                           BlockState wanted, long now) {
        ServerLevel level = ctx.level();
        if (!pos.equals(bodyAt)) {
            bodyAt = pos;
            bodyUntil = now + BODY_TICKS;
            nudgeAt = now;
        }
        boolean last = now >= bodyUntil;
        if (WalkFeel.buildNudge && (last || now >= nudgeAt)) {
            nudgeAt = now + NUDGE_TICKS;
            SiteTally tally = SiteTally.known(project);
            BlockPos off = project.takeDown ? pos.above() : pos;
            for (Animal animal : InTheWay.animals(bodies)) InTheWay.nudge(level, animal, off, tally, last);
        }
        if (last) {
            bodyAt = null;
            // Off it now: the cell comes up again on the next tick.
            List<LivingEntity> still = project.takeDown ? InTheWay.bodiesOn(level, pos, ctx.npc())
                    : InTheWay.bodies(level, pos, wanted, ctx.npc());
            if (!still.isEmpty()) defer(ctx, project, PutOff.SOMEBODY);
            return Result.WORKING;
        }
        ctx.npc().getLookControl().setLookAt(bodies.get(0), 30.0F, 30.0F);
        ctx.npc().showLook();
        return stand(ctx);
    }

    /** What would keep the block from going in or staying there, or null. */
    @Nullable
    private static PutOff keptOut(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, BlockPos pos,
                                  BlockState wanted) {
        if (!holds(level, pos, wanted) || BuildItems.isWater(wanted) && !heldIn(level, project, blueprint, pos)) return PutOff.NO_HOLD;
        BlockPos other = BuildSite.partner(wanted, pos);
        BlockState otherWanted = other == null ? null : BuildSite.wanted(blueprint, other.subtract(project.origin));
        if (otherWanted == null || !otherWanted.is(wanted.getBlock())) return null;
        BlockState there = level.getBlockState(other);
        return there.isAir() || there.canBeReplaced() || there.equals(otherWanted) ? null : PutOff.OTHER_HALF;
    }

    /** Walks to a spot to do {@code pos} from; a longer way with {@code load}, the block it needs, in his arms. */
    private Result walk(Activity.Context ctx, BlockPos pos, BlockPos spot, @Nullable BlockState load) {
        target = pos;
        walkingTo = spot;
        toStretch = false;
        cameTo = null;
        sub = new MoveActivity(spot, VillagerModel.WALK_SPEED, true, true);
        boolean carries = load != null && WalkFeel.buildMoves && !spot.closerThan(ctx.npc().blockPosition(), CARRY_BLOCKS);
        if (carries) emptyHand(ctx);
        poses.carry(ctx.npc(), carries ? load : null, carries ? pos : null);
        label(ctx, "build_walk");
        return Result.WORKING;
    }

    /**
     * Starts the move that fits this cell: a block put in place, or one over his head broken. False when he has to get down
     * or up first. A block lower than that is dug with the old swing, on his feet.
     */
    private boolean startMove(Activity.Context ctx, BlockPos pos, BlockState wanted, boolean placing) {
        NpcEntity npc = ctx.npc();
        if (placing) {
            emptyHand(ctx);
            return ownMove = poses.place(npc, pos, wanted);
        }
        BlockPos feet = NavGraph.feetCell(npc);
        int side = Math.max(Math.abs(pos.getX() - feet.getX()), Math.abs(pos.getZ() - feet.getZ()));
        if (WalkFeel.buildFar && (side > 2 || Math.abs(pos.getY() - feet.getY()) > 3)) {
            // Out of the tool's reach: he throws it.
            if (!poses.throwTool(npc, pos)) return false;
            showThrown(ctx, pos);
            return ownMove = true;
        }
        if (pos.getY() < feet.getY() + 2) return !poses.getUp(npc);
        if (!poses.digUp(npc, pos)) return false;
        Item tool = digTool(ctx.level().getBlockState(pos));
        if (tool == null) emptyHand(ctx);
        else show(ctx, tool, blockTicks + 5);
        return ownMove = true;
    }

    /** The tool he throws, his until it is back in his hand; a pickaxe for what comes away by hand. */
    private void showThrown(Activity.Context ctx, BlockPos pos) {
        Item tool = digTool(ctx.level().getBlockState(pos));
        show(ctx, tool == null ? Items.IRON_PICKAXE : tool, blockTicks + poses.extra() + poses.comeBackTicks() + 6);
    }

    /** Once an order, and again after a long break: he reads the plan before he starts. */
    private static boolean planUnread(Activity.Context ctx, BuildProjects.Project project, long now) {
        PlanRead last = PLANS_READ.get(ctx.npc().getUUID());
        if (last != null && last.project().equals(project.id) && now - last.at() < READ_AGAIN_TICKS && now >= last.at()) {
            return false;
        }
        PLANS_READ.put(ctx.npc().getUUID(), new PlanRead(project.id, now));
        // Orders cancelled since are forgotten here; finished ones in finish(), removed Builders in forget().
        BuildProjects projects = BuildProjects.get(ctx.level().getServer());
        PLANS_READ.values().removeIf(read -> projects.byId(read.project()) == null);
        return true;
    }

    /** A Builder taken out of the world: what it read is forgotten. */
    static void forget(UUID villager) {
        PLANS_READ.remove(villager);
    }

    private static Vec3 middle(BuildProjects.Project project, Blueprint blueprint) {
        return new Vec3(project.origin.getX() + blueprint.sizeX() / 2.0, project.origin.getY() + blueprint.sizeY() / 2.0,
                project.origin.getZ() + blueprint.sizeZ() / 2.0);
    }

    // =========================================================================
    // Clearing and placing
    // =========================================================================

    private void act(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally) {
        BlockPos pos = target;
        BuildSite.Need planned = action;
        target = null;
        action = null;
        arrivedFor = null;
        noCloserFor = null;
        noNearerFor = null;
        bodyAt = null;
        stretchTried.clear();
        working(ctx, -1);
        // One of his own moves holds its last frame until the next one follows on.
        if (ownMove && poses.toolOut()) poses.comeBack();
        else if (ownMove) poses.done(ctx.npc());
        else ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        if (pos == null || planned == null) return;
        ServerLevel level = ctx.level();
        BlockPos local = pos.subtract(project.origin);
        BlockState wanted = BuildSite.wanted(blueprint, local);
        // The world may have changed while the Builder worked: look again.
        int cell = blueprint.index(local.getX(), local.getY(), local.getZ());
        if (BuildSite.need(level, project, cell, pos, wanted) != planned
                || planned == BuildSite.Need.CLEAR && tally.theirs(level, cell)) return;
        if (project.takeDown) takeOut(ctx, project, blueprint, tally, pos);
        else if (planned == BuildSite.Need.CLEAR) clear(ctx, project, tally, pos);
        else if (planned == BuildSite.Need.TURN) turn(ctx, project, tally, pos, wanted);
        else place(ctx, project, blueprint, tally, pos, local, wanted);
        tally.publish(level.getServer());
    }

    private void clear(Activity.Context ctx, BuildProjects.Project project, SiteTally tally, BlockPos pos) {
        ServerLevel level = ctx.level();
        // Something was put into the chest while he swung: he looks at the cell again, and leaves it.
        if (InTheWay.dig(ctx.mgr(), project, level, pos) != null) return;
        BlockState state = level.getBlockState(pos);
        List<ItemStack> drops = Block.getDrops(state, level, pos, level.getBlockEntity(pos), ctx.npc(), ItemStack.EMPTY);
        // A door's top or a bed's foot drops nothing: the item comes from the other half, which would
        // break by itself and throw it on the ground. Then that half is the one broken; this one goes with it.
        BlockPos at = pos;
        BlockPos other = WalkFeel.buildPairs && drops.isEmpty() ? BuildSite.otherHalf(level, pos, state) : null;
        if (other != null) {
            BlockState otherState = level.getBlockState(other);
            List<ItemStack> otherDrops = Block.getDrops(otherState, level, other, level.getBlockEntity(other), ctx.npc(),
                    ItemStack.EMPTY);
            if (!otherDrops.isEmpty()) {
                at = other;
                state = otherState;
                drops = otherDrops;
            }
        }
        if (!free(ctx)) {
            // What the Builder digs up is the village's from that moment, like the stone a miner digs.
            for (ItemStack drop : drops) {
                ItemStack owned = drop.isEmpty() ? drop : VillageItemOwnership.produce(drop, ctx.mgr());
                if (!owned.isEmpty() && !ctx.npc().getInventory().addItem(owned)) ItemLossLog.pop(ctx, at, owned, "build_clear");
            }
        }
        // The bees fly out, as when a player breaks their nest; taken away with it they would be gone.
        if (level.getBlockEntity(at) instanceof BeehiveBlockEntity hive) {
            hive.emptyAllLivingFromHive(null, state, BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
        }
        level.levelEvent(2001, at, Block.getId(state));
        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        PlacedLand.noteRemoved(level, at);
        ctx.mgr().noteBlockChanged(at);
        if (!at.equals(pos) && !level.getBlockState(pos).is(state.getBlock())) {
            // The half this cell asked about went with it.
            PlacedLand.noteRemoved(level, pos);
            ctx.mgr().noteBlockChanged(pos);
        }
        tally.changed(level, at);
        tally.changed(level, pos);
        project.changedThisPass++;
        BuildProjects.get(level.getServer()).touched();
        ctx.brain().onBuilderBlock(ctx);
    }

    /**
     * A block he put there himself comes out again, with all that hangs on it. What it had cost goes back to whoever paid for
     * it: into his pack for storage, or to the player who gave it. Free Building paid for nothing, so nothing comes back.
     */
    private void takeOut(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, BlockPos pos) {
        ServerLevel level = ctx.level();
        // Something was put into the chest, or hung on the wall, while he swung: he looks at the cell again, and leaves it.
        TakeDown.Load load = InTheWay.takeDown(ctx.mgr(), project, blueprint, level, pos);
        if (load.why() != null || !InTheWay.bodiesOn(level, pos, ctx.npc()).isEmpty()) return;
        BlockState state = level.getBlockState(pos);
        for (TakeDown.Back back : TakeDown.brings(level, project, blueprint, load)) {
            ItemStack stack = back.stack();
            if (back.whose().giver() != null) {
                GivenBlocks.get(level.getServer()).add(project.villageId, back.whose().giver(), stack.getItem(), stack.getCount());
                continue;
            }
            // The village's again, in his pack for storage.
            ItemStack owned = VillageItemOwnership.produce(stack, ctx.mgr());
            if (!owned.isEmpty() && !ctx.npc().getInventory().addItem(owned)) ItemLossLog.pop(ctx, back.at(), owned, "build_take_down");
        }
        if (BuildItems.isWater(state)) level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
        else level.levelEvent(2001, pos, Block.getId(state));
        TakeDown.takeOut(level, project, blueprint, load, at -> {
            PlacedLand.noteRemoved(level, at);
            ctx.mgr().noteBlockChanged(at);
            tally.changed(level, at);
        });
        project.changedThisPass++;
        BuildProjects.get(level.getServer()).touched();
        ctx.brain().onBuilderBlock(ctx);
    }

    private static int emptySlots(InventoryManager pack) {
        int empty = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) if (pack.getSlot(i).isEmpty()) empty++;
        return empty;
    }

    /**
     * The dirt that lies there becomes the path or farmland wanted, as with a player's shovel or hoe. Not a change of
     * this pass: bare farmland without water dries out again, and an order with a block put off would never end.
     */
    private void turn(Activity.Context ctx, BuildProjects.Project project, SiteTally tally, BlockPos pos, BlockState wanted) {
        ServerLevel level = ctx.level();
        level.setBlock(pos, wanted, Block.UPDATE_ALL);
        PlacedLand.notePlaced(level, pos, wanted);
        level.playSound(null, pos, wanted.is(Blocks.FARMLAND) ? SoundEvents.HOE_TILL : SoundEvents.SHOVEL_FLATTEN,
                SoundSource.BLOCKS, 1.0F, 1.0F);
        ctx.mgr().noteBlockChanged(pos);
        tally.changed(level, pos);
        advance(project);
        BuildProjects.get(level.getServer()).touched();
        ctx.brain().onBuilderBlock(ctx);
    }

    private void place(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, BlockPos pos,
                       BlockPos local, BlockState wanted) {
        ServerLevel level = ctx.level();
        // Somebody came into the cell, or its hold went, while he swung: the cell comes up again, and begin() sees to it.
        if (!InTheWay.bodies(level, pos, wanted, ctx.npc()).isEmpty() || keptOut(level, project, blueprint, pos, wanted) != null) return;
        BlockPos partnerPos = BuildSite.partner(wanted, pos);
        BlockState partnerWanted = partnerPos == null ? null : BuildSite.wanted(blueprint, partnerPos.subtract(project.origin));
        if (partnerWanted != null && !partnerWanted.is(wanted.getBlock())) partnerWanted = null;
        boolean water = BuildItems.isWater(wanted);
        PlacedCells.Payer payer = PlacedCells.Payer.NOBODY;
        if (!free(ctx)) {
            Item item = BuildItems.of(wanted), plant = BuildItems.plant(wanted);
            int each = BuildItems.count(wanted, item);
            if (onHand(ctx, project, item) < each || plant != Items.AIR && onHand(ctx, project, plant) < 1) return; // fetched on the next look
            payer = PlacedCells.Payer.VILLAGE;
            if (water) pour(ctx, project);
            else {
                UUID giver = use(ctx, project, BuildItems.all(wanted), each);
                UUID other = plant == Items.AIR ? null : use(ctx, project, BuildItems.all(plant), 1);
                payer = PlacedCells.Payer.of(giver != null ? giver : other);
            }
        }
        if (partnerWanted != null) {
            // The other half first, without shape updates, so the pair stands together.
            level.setBlock(partnerPos, partnerWanted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        level.setBlock(pos, wanted, Block.UPDATE_ALL);
        // A copy of what this Builder builds keeps its stone walls, even where land was dug out.
        PlacedLand.notePlaced(level, pos, wanted);
        loadBlockEntity(level, blueprint, local, pos);
        if (partnerWanted != null) {
            loadBlockEntity(level, blueprint, partnerPos.subtract(project.origin), partnerPos);
            ctx.mgr().noteBlockChanged(partnerPos);
        }
        SoundType sound = wanted.getSoundType();
        if (water) level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
        else level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
                sound.getPitch() * 0.8F);
        ctx.mgr().noteBlockChanged(pos);
        BuildProjects.get(level.getServer()).placed(project, blueprint.index(local.getX(), local.getY(), local.getZ()), payer);
        DiaryWork.count(ctx, "BUILT", 1);
        tally.placed(level, pos);
        advance(project);
        project.changedThisPass++;
        BuildProjects.get(level.getServer()).touched();
        ctx.brain().onBuilderBlock(ctx);
    }

    /**
     * {@code amount} of these items go into the block: his own first, the rest from what players gave, the orderer's first.
     * Whose they were: the first player who gave any of them, or null when all were the village's.
     */
    @Nullable
    private static UUID use(Activity.Context ctx, BuildProjects.Project project, List<Item> kinds, int amount) {
        int left = amount;
        for (Item kind : kinds) left -= take(ctx, kind, left);
        GivenBlocks given = GivenBlocks.get(ctx.level().getServer());
        List<UUID> givers = new ArrayList<>();
        for (Item kind : kinds) left -= given.take(project.villageId, project.orderedBy, kind, left, givers::add);
        return givers.isEmpty() ? null : givers.get(0);
    }

    /** A Water Bucket is poured out: the empty one stays in his pack for storage, or goes back to the player who gave it. */
    private static void pour(Activity.Context ctx, BuildProjects.Project project) {
        InventoryManager pack = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (!stack.is(Items.WATER_BUCKET) || !pack.mayUseAsMaterial(stack)) continue;
            ItemStack empty = stack.transmuteCopy(Items.BUCKET, 1);         // still the village's
            pack.reduceSlot(i, 1);
            if (!pack.addItem(empty)) ItemLossLog.pop(ctx, ctx.npc().blockPosition(), empty, "build_bucket");
            return;
        }
        GivenBlocks given = GivenBlocks.get(ctx.level().getServer());
        UUID giver = given.takeOne(project.villageId, project.orderedBy, Items.WATER_BUCKET);
        if (giver != null) given.add(project.villageId, giver, Items.BUCKET, 1);
    }

    /**
     * Water poured here stays: what the blueprint has beside and under it stands, and where it leaves the world alone, or
     * somebody has put something else, that is solid. (With air beside it in the blueprint itself, the reader has left the
     * water out.)
     */
    private static boolean heldIn(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (side == Direction.UP) continue;
            BlockPos at = pos.relative(side);
            if (!level.hasChunkAt(at)) return false;
            BlockState wanted = BuildSite.wanted(blueprint, at.subtract(project.origin)), there = level.getBlockState(at);
            if (wanted != null) {
                if (BuildItems.isWater(wanted) || (BuildSite.work(level, at, wanted) & BuildSite.TO_PLACE) == 0) continue;
                if (SiteTally.toCome(level, project, blueprint, at)) return false;
            }
            if (!there.blocksMotion() && !there.getFluidState().isSource()) return false;
        }
        return true;
    }

    /** The block would stay where it is put: a torch has its wall, sand its ground. */
    private static boolean holds(ServerLevel level, BlockPos pos, BlockState wanted) {
        if (wanted.is(Blocks.BIG_DRIPLEAF_STEM)) {
            // It asks for its leaf above it too, and that can only be set after it.
            BlockState below = level.getBlockState(pos.below());
            return below.is(Blocks.BIG_DRIPLEAF_STEM) || below.is(BlockTags.BIG_DRIPLEAF_PLACEABLE);
        }
        return wanted.canSurvive(level, pos)
                && !(wanted.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below())));
    }

    /** Signs, banners and the like get their saved look (contents were stripped when the file was read). */
    private static void loadBlockEntity(ServerLevel level, Blueprint blueprint, BlockPos local, BlockPos pos) {
        CompoundTag saved = blueprint.contains(local.getX(), local.getY(), local.getZ())
                ? blueprint.blockEntityAt(local.getX(), local.getY(), local.getZ()) : null;
        if (saved == null) return;
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null) return;
        // A file may come from anyone: data vanilla lets only operators set is left out, a sign's words aside.
        boolean opOnly = WalkFeel.buildSafeData && entity.onlyOpCanSetNbt();
        if (opOnly && !(entity instanceof SignBlockEntity)) return;
        CompoundTag tag = saved.copy();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        boolean asNew;
        try {
            entity.loadWithComponents(tag, level.registryAccess());
            if (opOnly && entity instanceof SignBlockEntity sign) {
                // A sign's click command runs at operator level for whoever clicks it.
                sign.setText(withoutClicks(sign.getFrontText()), true);
                sign.setText(withoutClicks(sign.getBackText()), false);
            }
            entity.setChanged();
            // Another mod may keep contents in a way the reader does not know: a built block never holds anything.
            asNew = WalkFeel.buildStripMore && BuildSite.holdsAnything(level, pos);
        } catch (RuntimeException e) {
            DynamicVillages.LOGGER.debug("[Builder] Block data at {} not applied: {}", pos.toShortString(), e.toString());
            asNew = WalkFeel.buildStripMore;
        }
        if (asNew) {
            // Off with it: the game makes a new, empty one when it is asked for, as for a block just put down.
            level.removeBlockEntity(pos);
            level.getBlockEntity(pos);
            DynamicVillages.LOGGER.debug("[Builder] {} at {} built without its saved data", level.getBlockState(pos), pos.toShortString());
        }
    }

    /** The sign's words and colours, with no click action on any line (the filtered lines too). */
    private static SignText withoutClicks(SignText text) {
        SignText out = text;
        for (int line = 0; line < text.getMessages(false).length; line++) {
            out = out.setMessage(line, withoutClicks(text.getMessage(line, false)),
                    withoutClicks(text.getMessage(line, true)));
        }
        return out;
    }

    private static Component withoutClicks(Component part) {
        MutableComponent out = MutableComponent.create(part.getContents()).setStyle(part.getStyle().withClickEvent(null));
        for (Component sibling : part.getSiblings()) out.append(withoutClicks(sibling));
        return out;
    }

    // =========================================================================
    // Blocks from storage
    // =========================================================================

    private Result fetch(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, Item item, List<Item> kinds,
                         int each, long now) {
        Map<Item, Integer> bring = bring(ctx, project, blueprint, item, now);
        Result result = fetch(ctx, project, item, kinds, each, ahead(ctx, project, blueprint, now).getOrDefault(item, 0),
                bring.getOrDefault(item, 0), now);
        // On his way: the kinds he will be out of next come along.
        if (fetching == item) comeAlong(ctx, bring, item);
        return result;
    }

    private void comeAlong(Activity.Context ctx, Map<Item, Integer> bring, Item first) {
        kindsLeft = BuilderBalance.kindsPerTrip(ctx.brain().builderSkillLevel()) - 1;
        bring.forEach((other, until) -> {
            if (other != first) loads.add(new Load(other, BuildItems.all(other), until));
        });
    }

    /**
     * One load: the next blocks in the order he works, all kinds together no more than he carries, of a few kinds only. For
     * each kind how many he is to have on hand then. {@code first}: what he goes for, always one of them; the others only
     * when storage has some.
     */
    private Map<Item, Integer> bring(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, @Nullable Item first,
                                     long now) {
        int most = carry(ctx), kinds = BuilderBalance.kindsPerTrip(ctx.brain().builderSkillLevel()), looks = most * LOOKAHEAD_PER_ITEM;
        boolean pair = partner(ctx, project, now) != null;
        int perLayer = blueprint.sizeX() * blueprint.sizeZ(), start = project.cursor - project.cursor % perLayer;
        Map<Item, Integer> bring = new LinkedHashMap<>(), seen = new HashMap<>(), have = new HashMap<>(), stored = new HashMap<>();
        Map<Item, Integer> one = new LinkedHashMap<>();
        if (first != null) bring.put(first, 0);
        int load = 0;
        for (int at = start; at < BuildSite.cells(blueprint) && looks > 0; at += perLayer) {
            // This layer from his marker on, then the next ones; beside another Builder only his own half of each.
            int from = at == start ? project.cursor : at, to = at + perLayer - 1;
            if (at == start && project.back >= from && project.back <= to) to = project.back;
            int middle = (from + to) / 2;
            if (pair && end == End.FRONT) to = middle;
            else if (pair) from = middle + 1;
            for (int n = 0; n <= to - from && looks > 0; n++, looks--) {
                one.clear();
                needs(ctx, project, blueprint, end == End.FRONT ? from + n : to - n, one);
                for (Map.Entry<Item, Integer> need : one.entrySet()) {
                    Item item = need.getKey();
                    int had = have.computeIfAbsent(item, i -> onHand(ctx, project, i));
                    int before = seen.getOrDefault(item, 0), after = before + need.getValue();
                    seen.put(item, after);
                    int more = after - Math.max(had, before);
                    if (more <= 0) continue;
                    if (item != first) {
                        // Water is poured last of all, and its buckets fill the pack.
                        if (item == Items.WATER_BUCKET || !bring.containsKey(item) && bring.size() >= kinds) continue;
                        if (after - had > stored.computeIfAbsent(item, i -> BuildOrders.stored(ctx.mgr(), ctx.level(), i))) continue;
                    }
                    bring.put(item, after);
                    load += more;
                }
                if (load >= most) return bring;
            }
        }
        return bring;
    }

    /** He made something in the storage room: the next kinds he will be out of come along from its chests. False: none does. */
    private boolean bringAlong(Activity.Context ctx, BuildProjects.Project project) {
        Blueprint blueprint = ProjectBlueprints.get(ctx.level().getServer(), project.fileHash);
        if (blueprint == null || project.paused || free(ctx) || emptySlots(ctx.npc().getInventory()) <= KEEP_EMPTY) return false;
        Map<Item, Integer> bring = bring(ctx, project, blueprint, null, ctx.level().getGameTime());
        for (Map.Entry<Item, Integer> entry : bring.entrySet()) {
            Item item = entry.getKey();
            if (project.shortOf.containsKey(item)) continue;
            int amount = entry.getValue() - onHand(ctx, project, item);
            fetch(ctx, project, item, BuildItems.all(item), 1, amount + onHand(ctx, project, item), entry.getValue(), ctx.level().getGameTime());
            if (fetching == item) comeAlong(ctx, bring, item);
            return true;
        }
        return false;
    }

    /** Ticks a block takes him: his level, and his own pace. */
    private static int handTicks(Activity.Context ctx) {
        return ctx.brain().workTicks(BuilderBalance.blockTicks(ctx.brain().builderSkillLevel()));
    }

    /** Blocks he brings on a trip, all kinds together. */
    private static int carry(Activity.Context ctx) {
        return BuilderBalance.carry(ctx.brain().builderSkillLevel());
    }

    /**
     * {@code kinds}: what does for {@code item}, the one to use up first in front; {@code want}: how many he has a use for soon
     * (made in one go), {@code until}: how many of them this load has room for.
     */
    private Result fetch(Activity.Context ctx, BuildProjects.Project project, Item item, List<Item> kinds, int each, int want,
                         int until, long now) {
        int have = onHand(ctx, project, item);
        int amount = Math.min(carry(ctx), Math.max(1, want - have));
        int stored = BuildOrders.stored(ctx.mgr(), ctx.level(), item);
        if (have + stored < each) {
            if (item == Items.WATER_BUCKET && !madeRoom && carried(ctx, Items.BUCKET) > 0) {
                // The empty ones first (once): nobody can fill them while they are in his pack.
                madeRoom = true;
                return bank(ctx, item);
            }
            // Checked before walking: half a double slab in hand and none in storage waits too.
            return make(ctx, project, item, each, Math.min(MAKE_ITEMS, amount), now);
        }
        amount = Math.min(amount, Math.max(each, until) - have);
        // Dirt or a Grass Block, say: the one this block uses up first, of what storage has.
        Item kind = item;
        for (Item one : kinds) {
            int there = BuildOrders.storedOf(ctx.mgr(), ctx.level(), one);
            if (there <= 0) continue;
            kind = one;
            stored = there;
            break;
        }
        // Asked with a village-owned sample: the pack has no room at all for an unbound block.
        ItemStack sample = villagesOwn(ctx, kind);
        if (ctx.npc().getInventory().capacityFor(sample) <= 0) return bank(ctx, item);
        fetching = item;
        fetchingEach = each;
        loads.clear();
        Load first = new Load(item, kinds, have + amount);
        first.begun = true;
        loads.add(first);
        chestsLeft = MOST_CHESTS - 1;
        kindsLeft = 0;
        trip(ctx, FetchFromStorageActivity.forItem(sample, Math.min(amount, stored), "fetch_build"));
        doing(ctx, project, BuildStatus.fetching(kind));
        label(ctx, "fetch_build");
        return Result.WORKING;
    }

    /**
     * What he asks storage for: the village's own of {@code kind}. A plain sample also brings the berries, carrots or
     * mushrooms a player put there to be eaten, which he may not build with: he took them back and fetched them again for ever.
     */
    static ItemStack villagesOwn(Activity.Context ctx, Item kind) {
        ItemStack sample = new ItemStack(kind);
        VillageTokenBinding.bind(sample, ctx.mgr());
        return sample;
    }

    /**
     * Still in the storage room: what is left of his load, from the next chest that has some, then what comes along with it.
     * True when he is on his way to that chest.
     */
    private boolean nextChest(Activity.Context ctx, BuildProjects.Project project, FetchFromStorageActivity done) {
        int room = emptySlots(ctx.npc().getInventory()) - KEEP_EMPTY;
        while (!loads.isEmpty() && chestsLeft > 0 && room > 0) {
            Load load = loads.peek();
            int left = load.until - onHand(ctx, project, load.item);
            for (Item kind : load.kinds) {
                ItemStack sample = villagesOwn(ctx, kind);
                // Beds don't stack: his pack must not be full of them.
                FetchFromStorageActivity next = FetchFromStorageActivity.nextAt(ctx, done, sample,
                        Math.min(left, room * sample.getMaxStackSize()));
                if (next == null) continue;
                if (!load.begun && kindsLeft-- <= 0) {
                    loads.clear();
                    return false;
                }
                load.begun = true;
                chestsLeft--;
                trip(ctx, next);
                doing(ctx, project, BuildStatus.fetching(kind));
                return true;
            }
            loads.poll();
        }
        loads.clear();
        return false;
    }

    /**
     * None on hand and none in storage: with "Make Missing Blocks" on, makes {@code amount} at a
     * storage room's stonecutter or table, from a player's given blocks first (the orderer's),
     * then from the village's goods. Otherwise he goes on without it, and the order says why it can't be made.
     */
    private Result make(Activity.Context ctx, BuildProjects.Project project, Item item, int each, int amount,
                        long now) {
        if (!ProfessionSettings.of(ctx.npc(), BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.MAKE_MISSING)) {
            return ranOut(ctx, project, item, MakeBuildMaterialsActivity.whyOff(ctx, item), false);
        }
        Claim other = partner(ctx, project, now);
        if (other != null && MAKING.get(other.villager()) == item) {
            // The other Builder is making these right now: look again soon instead of making them twice.
            pauseUntil = now + PAUSE_TICKS;
            emptyHand(ctx);
            if (!poses.finish(ctx.npc(), false)) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
            return Result.WORKING;
        }
        MakeBuildMaterialsActivity.OfGiven given = MakeBuildMaterialsActivity.givenPlan(ctx, project, item, amount);
        if (given != null) return startMaking(ctx, project, given.plan(), given.giver(), item, each);
        MaterialPlanner.Plan plan = MakeBuildMaterialsActivity.villagePlan(ctx, project, item, amount);
        if (plan.any()) return startMaking(ctx, project, plan, null, item, each);
        if (plan.why() == MaterialPlanner.Why.PACK_FULL && !madeRoom && DepositActivity.countDepositable(ctx) > 0) {
            // Once: a full pack goes to storage, then it plans again.
            madeRoom = true;
            return bank(ctx, null);
        }
        madeRoom = false;
        return ranOut(ctx, project, item, MakeBuildMaterialsActivity.whyNone(ctx, project, item, plan), false);
    }

    private Result startMaking(Activity.Context ctx, BuildProjects.Project project, MaterialPlanner.Plan plan,
                               @Nullable UUID giver, Item item, int each) {
        madeRoom = false;
        making = item;
        MAKING.put(ctx.npc().getUUID(), item);
        fetchingEach = each;
        emptyHand(ctx);
        MakeBuildMaterialsActivity make = new MakeBuildMaterialsActivity(project, plan, giver);
        trip(ctx, make);
        doing(ctx, project, make.status());
        label(ctx, "build_make");
        return Result.WORKING;
    }

    /**
     * What the next cells of this phase still need, from this Builder's end, the item he comes to first in front. With the
     * other end held too, only its own half of the layer, so the two don't fetch for the same cells.
     */
    private Map<Item, Integer> ahead(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, long now) {
        Map<Item, Integer> items = new LinkedHashMap<>();
        boolean pair = partner(ctx, project, now) != null;
        int middle = (project.cursor + project.back) / 2, far = carry(ctx) * LOOKAHEAD_PER_ITEM;
        if (end == End.FRONT) {
            int last = pair ? middle : Math.min(BuildSite.cells(blueprint), project.cursor + far) - 1;
            for (int i = project.cursor; i <= last; i++) needs(ctx, project, blueprint, i, items);
        } else {
            // The back stays on the cursor's layer (settled before every look), so this never leaves it.
            int last = pair ? middle + 1 : Math.max(project.cursor, project.back - far + 1);
            for (int i = project.back; i >= last; i--) needs(ctx, project, blueprint, i, items);
        }
        return items;
    }

    /** Adds what cell {@code index} of this phase still needs. */
    private static void needs(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, int index,
                              Map<Item, Integer> items) {
        if (BuildSite.doneFromBack(blueprint, project, index)) return;
        SiteTally tally = SiteTally.known(project);
        int cell = BuildSite.cell(blueprint, project.phase, index);
        if (tally != null && !tally.visits(cell)) return;
        BlockPos local = BuildSite.local(blueprint, project.phase, index);
        BlockState wanted = BuildSite.wanted(blueprint, local);
        if (wanted == null) return;
        Item item = BuildItems.of(wanted), plant = BuildItems.plant(wanted);
        if (item == Items.AIR) return;
        // Never asks the world for ground that is not loaded: that would load it on the spot.
        if (!ctx.level().hasChunkAt(project.origin.offset(local))) return;
        BuildSite.Need need = BuildSite.need(ctx.level(), project.origin.offset(local), wanted, project.phase);
        if (need == BuildSite.Need.CLEAR && tally != null && tally.theirs(ctx.level(), cell)) return;
        if (need == BuildSite.Need.NOTHING || need == BuildSite.Need.TURN) return;
        items.merge(item, BuildItems.count(wanted, item), Integer::sum);
        if (plant != Items.AIR && plant != item) items.merge(plant, 1, Integer::sum);
    }

    private Result tickSub(Activity.Context ctx) {
        Activity.Status status = sub.tickOuter(ctx);
        if (status == Activity.Status.RUNNING) {
            // A long trip (making waits up to 2 minutes for a busy table) keeps the hold on the order.
            if (projectId != null) hold(ctx, projectId, ctx.level().getGameTime());
            if (sub instanceof MakeBuildMaterialsActivity make && projectId != null) {
                // "Making 64 Oak Stairs: crafting" on the order while it works.
                BuildProjects.Project project = BuildProjects.get(ctx.level().getServer()).byId(projectId);
                if (project != null) doing(ctx, project, make.status());
            }
            return Result.WORKING;
        }
        sub.stop(ctx);
        Activity done = sub;
        sub = null;
        MAKING.remove(ctx.npc().getUUID());
        if (status == Activity.Status.FAILED && getsOut(ctx, done)) {
            // The same cell comes up again, and with it the trip; only the last one, after the end, has no cell.
            loads.clear();
            fetching = null;
            making = null;
            banking = false;
            if (finishing) trip(ctx, new DepositActivity());
            return Result.WORKING;
        }
        if (status != Activity.Status.FAILED && !(done instanceof MoveActivity)) forgave = false;
        if (finishing) {
            finishing = false;
            return Result.NOTHING;
        }
        BuildProjects.Project project = projectId == null ? null : BuildProjects.get(ctx.level().getServer()).byId(projectId);
        if (done instanceof MakeBuildMaterialsActivity make && making != null) {
            Item item = making;
            making = null;
            // A part made is used; with too few for one block it waits, so a failing station is not tried every tick.
            if (project != null && onHand(ctx, project, item) < fetchingEach) {
                return ranOut(ctx, project, item, make.failed() == ShortWhy.NONE ? ShortWhy.TOO_LITTLE : make.failed(), true);
            }
            if (status != Activity.Status.FAILED && project != null && bringAlong(ctx, project)) return Result.WORKING;
        }
        if (done instanceof MoveActivity && toStretch) {
            toStretch = false;
            // Come to it or not, he goes there no second time before the next block is in.
            if (status == Activity.Status.FAILED) stretchLost.add(walkingTo);
            else {
                stretchTried.add(walkingTo);
                cameTo = walkingTo;
            }
            target = null;
            return Result.WORKING;
        }
        if (done instanceof MoveActivity) {
            if (status != Activity.Status.FAILED) {
                arrivedFor = target;
                cameTo = walkingTo;
            } else if (steppingCloser) noCloserFor = target;      // no way there: from here, or from further off
            else if (project != null) defer(ctx, project, PutOff.OUT_OF_REACH);
            steppingCloser = false;
            target = null;
            return Result.WORKING;
        }
        if (done instanceof FetchFromStorageActivity fetch && fetching != null) {
            if (status != Activity.Status.FAILED && project != null && nextChest(ctx, project, fetch)) return Result.WORKING;
            loads.clear();
            Item item = fetching;
            fetching = null;
            int have = project == null ? 0 : onHand(ctx, project, item);
            if (have < fetchingEach && project != null) {
                return ranOut(ctx, project, item, fetch.failure() == ChestActivity.Failure.UNREACHABLE ? ShortWhy.FAR_STORAGE
                        : ShortWhy.TOO_LITTLE, true);
            }
        }
        if (done instanceof DepositActivity && banking) {
            banking = false;
            // Nothing went in (no storage, or every chest full): trying again at once would loop.
            if (!ctx.npc().getInventory().hasEmptySlot() && project != null) {
                boolean storage = ctx.mgr().getBuildings().stream().anyMatch(room -> room instanceof StorageBuilding && room.isValid());
                wait(ctx, project, ctx.level().getGameTime(), BuildStatus.of(storage ? BuildStatus.Kind.FULL : BuildStatus.Kind.NO_STORAGE));
                return Result.NOTHING;
            }
        }
        return Result.WORKING;
    }

    /** A full pack goes to storage with the usual deposit. {@code fetchingFor} stays in the pack. */
    private Result bank(Activity.Context ctx, @Nullable Item fetchingFor) {
        diary(ctx, "BUILDER pack full: taking it to storage");
        trip(ctx, fetchingFor == null ? new DepositActivity()
                : DepositActivity.only(stack -> !stack.isEmpty() && !BuildItems.does(stack.getItem(), fetchingFor)
                        && !VillageItemOwnership.isVillagerFood(stack)));
        banking = true;
        label(ctx, "build_deposit");
        return Result.WORKING;
    }

    // =========================================================================
    // Never shut in by his own work (plan round 1a, 12-28)
    // =========================================================================

    private boolean onSite(BlockPos feet) {
        return site != null && site.isInside(feet);
    }

    /**
     * Off to storage or a station. The map hears of the blocks he has just put down only after ten quiet seconds, so
     * it is told now (a small piece of map, nothing when no block changed): he walked into his own new wall, pushed
     * at it for eight seconds and gave the chest up for three minutes.
     */
    private void trip(Activity.Context ctx, Activity trip) {
        sub = trip;
        if (!WalkFeel.buildFree) return;
        ctx.mgr().updateMapNow();
        if (trip instanceof ChestActivity chest) chest.blameSpot(this::onSite);
        else if (trip instanceof MakeBuildMaterialsActivity make) make.blameSpot(this::onSite);
    }

    /** A trip that failed while he still stands on his site: true when the way is free now and it can be tried again. */
    private boolean getsOut(Activity.Context ctx, Activity trip) {
        if (!WalkFeel.buildFree || !onSite(NavGraph.feetCell(ctx.npc()))) return false;
        ChestActivity.Failure why = trip instanceof ChestActivity chest ? chest.failure()
                : trip instanceof MakeBuildMaterialsActivity make ? make.tripFailure() : ChestActivity.Failure.NONE;
        if (why == ChestActivity.Failure.STUCK) return setDown(ctx);
        if (why != ChestActivity.Failure.NO_STORAGE || forgave) return false;
        // What he wants is there, but every chest with it is written off: by a hungry look for food while he was shut in,
        // say. Once, until a trip goes well.
        forgave = true;
        return ctx.brain().forgetUnreachableChests();
    }

    /**
     * An inspection he could not walk to. The second in a row from his own site: he is shut in there (an order that waits
     * sends him on no trip that would find it out). True when he stands beside the site now.
     */
    boolean walkFailed(Activity.Context ctx) {
        if (!WalkFeel.buildFree || !onSite(NavGraph.feetCell(ctx.npc()))) {
            failedWalks = 0;
            return false;
        }
        ctx.mgr().updateMapNow();
        if (++failedWalks < 2) return false;
        failedWalks = 0;
        return setDown(ctx);
    }

    /** Stands him beside his site, where he can walk to storage; false when there is no such spot (he stays put). */
    private boolean setDown(Activity.Context ctx) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || site == null) return false;
        List<BlockPos> doors = new ArrayList<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) doors.add(storage.getDoorPos());
        }
        String from = ctx.npc().blockPosition().toShortString();
        if (!ctx.model().setDownOutside(graph, site, doors)) {
            diary(ctx, "BUILDER shut in on the site at " + from + ", with no free spot beside it");
            return false;
        }
        ctx.brain().forgetUnreachableChests();
        noCloserFor = null;
        noNearerFor = null;
        arrivedFor = null;
        String to = ctx.npc().blockPosition().toShortString();
        diary(ctx, "BUILDER shut in on the site at " + from + ": now beside it at " + to);
        DynamicVillages.LOGGER.info("[Builder] {} was shut in on its site at {}; now beside it at {}",
                ctx.npc().getName().getString(), from, to);
        return true;
    }

    // =========================================================================
    // Where to stand
    // =========================================================================

    private static boolean inReach(Activity.Context ctx, BlockPos pos) {
        return ctx.npc().getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))
                <= (WalkFeel.buildFar ? FAR_FROM_HERE_SQ : REACH_SQ);
    }

    /**
     * Where to throw from (WalkFeel.buildFar), once {@link #closeSpot} found nothing: of the spots he can really walk to, the
     * nearest that sees the cell; with none that does, the nearest. Null to stay: he is in reach, sees it, and no spot is
     * clearly nearer. The next cells count a little, so he does not step along for every single one. The spots come from
     * the layer's {@link StandSpots}, not from a search of the map around every cell. They may miss a floor laid in the
     * last few seconds; when none of them sees the cell, they are gathered afresh before he settles for less.
     */
    @Nullable
    private BlockPos farSpot(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos pos,
                             BuildSite.Need need, @Nullable BlockPos avoid) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        BlockPos here = NavGraph.feetCell(ctx.npc());
        // In the cell himself, or on top of the block to break: he has to step aside, however near he is.
        boolean inTheWay = here.equals(pos) || here.above().equals(pos) || here.below().equals(pos);
        boolean reachesNow = !inTheWay && inReach(ctx, pos), seesNow = reachesNow && sees(ctx.level(), here, pos);
        double nearer = reachesNow ? away(here, pos) - WORTH_WALKING : Double.MAX_VALUE;
        if (seesNow && nearer <= 0) return null;
        int box = seesNow ? Math.min(FAR, (int) Math.ceil(nearer)) : FAR;
        List<BlockPos> next = nextCells(ctx, project, blueprint, need);
        record Spot(BlockPos feet, double cost) {}
        List<Spot> spots = new ArrayList<>();
        standSpots(ctx, project, blueprint, graph, pos).forEachNear(pos, box, feet -> {
            if (Math.abs(feet.getY() - pos.getY()) > box + 2 || eyesToSq(feet, pos) > FAR_SQ) return;
            if (seesNow && away(feet, pos) > nearer) return;
            if (feet.equals(pos) || feet.above().equals(pos) || feet.below().equals(pos)) return;
            if (avoid != null && feet.closerThan(avoid, 1.5)) return;
            double later = 0;
            for (BlockPos cell : next) later += away(feet, cell);
            spots.add(new Spot(feet, away(feet, pos) + (next.isEmpty() ? 0 : 0.25 * later / next.size())
                    + 0.02 * Math.sqrt(feet.distSqr(here))));
        });
        spots.sort(java.util.Comparator.comparingDouble(Spot::cost));
        BlockPos blind = null;
        int looks = 0;
        for (Spot spot : spots) {
            // Gathered a while ago: the tile may be gone since (a block put on it).
            NavNode node = graph.nodeAt(spot.feet().getX(), spot.feet().getY(), spot.feet().getZ());
            if (node == null || !node.isRoutable()) continue;
            // Wall tops and roofs are on the map too, often with no way up.
            if (!ctx.model().canReach(graph, spot.feet())) continue;
            if (sees(ctx.level(), spot.feet(), pos)) return spot.feet();
            if (blind == null) blind = spot.feet();
            if (++looks >= MOST_LOOKS) break;
        }
        if (!seesNow && standSpots != null && standSpots.tiles != graph.tilesVersion()) {
            standSpots = null; // Gathered now, so this happens once.
            return farSpot(ctx, project, blueprint, pos, need, avoid);
        }
        // Nothing sees it: never put off for that, but no walk either unless it brings him nearer.
        return blind == null || seesNow || reachesNow && away(blind, pos) > nearer ? null : blind;
    }

    /**
     * Where to throw from at a cell {@link #farSpot} has no spot for: up to HIGH blocks below it and FAR to the side. The nearest
     * under the open sky, where nothing is over him that the block would go through; else the nearest. Null to stay where he is,
     * or when there is none ({@link #throwsUp} tells which). From one such spot he does all he gets at: a wall goes up row by
     * row, left and right in turn, and he would walk round the tower for every block.
     */
    @Nullable
    private BlockPos highSpot(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos pos,
                              @Nullable BlockPos avoid) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        ServerLevel level = ctx.level();
        BlockPos here = NavGraph.feetCell(ctx.npc());
        boolean fromHere = throwsUp(here, pos, 1);
        if (fromHere && level.canSeeSky(here.above())) return null;
        long now = level.getGameTime();
        if (highSpots == null || !highSpots.fits(project, pos.getY(), graph, now))
            highSpots = StandSpots.gather(level, project, blueprint, graph, pos.getY(), now, HIGH);
        List<BlockPos> spots = new ArrayList<>();
        highSpots.forEachNear(pos, FAR, feet -> {
            if (throwsUp(feet, pos, 0) && (avoid == null || !feet.closerThan(avoid, 1.5))) spots.add(feet);
        });
        spots.sort(java.util.Comparator.comparingDouble(feet -> away(feet, pos) + 0.02 * Math.sqrt(feet.distSqr(here))));
        BlockPos covered = null;
        int looks = 0;
        for (BlockPos feet : spots) {
            NavNode node = graph.nodeAt(feet.getX(), feet.getY(), feet.getZ());
            if (node == null || !node.isRoutable() || !ctx.model().canReach(graph, feet)) continue;
            if (level.canSeeSky(feet.above())) return feet;
            if (covered == null) covered = feet;
            if (++looks >= MOST_LOOKS) break;
        }
        return fromHere ? null : covered;
    }

    /** From {@code feet} he gets it up there; {@code slack}: a walk may have ended this much off its spot. */
    private static boolean throwsUp(BlockPos feet, BlockPos pos, int slack) {
        int dx = pos.getX() - feet.getX(), up = pos.getY() - feet.getY(), dz = pos.getZ() - feet.getZ();
        return up > 0 && up <= HIGH + slack && dx * dx + dz * dz <= (FAR + slack) * (FAR + slack);
    }

    /** This layer's stand spots, gathered again for another layer, phase, order or map, or when its tiles changed. */
    private StandSpots standSpots(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint,
                                  NavGraph graph, BlockPos pos) {
        long now = ctx.level().getGameTime();
        if (standSpots == null || !standSpots.fits(project, pos.getY(), graph, now))
            standSpots = StandSpots.gather(ctx.level(), project, blueprint, graph, pos.getY(), now, FAR);
        return standSpots;
    }

    /**
     * Every tile he could throw from at one layer of an order: on the map, routable, not where the blueprint puts a
     * solid block, within throwing range of the site. Gathered once for the layer, where it was a search of 33 x 33
     * columns for every cell; bucketed by 8 x 8 columns, so a cell looks only at those near it.
     */
    private static final class StandSpots {
        private static final int TILE = 8;
        private final UUID project;
        private final int phase, y;
        private final boolean leftovers;
        private final NavGraph graph;
        /** The map's {@link NavGraph#tilesVersion} and the game time when they were gathered. */
        private final long tiles, at;
        private final Map<Long, List<BlockPos>> byTile = new HashMap<>();

        private StandSpots(BuildProjects.Project project, int y, NavGraph graph, long at) {
            this.tiles = graph.tilesVersion();
            this.project = project.id;
            this.phase = project.phase;
            this.leftovers = project.leftovers;
            this.y = y;
            this.graph = graph;
            this.at = at;
        }

        static StandSpots gather(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, NavGraph graph, int y,
                                 long now, int height) {
            StandSpots spots = new StandSpots(project, y, graph, now);
            int sx = blueprint.sizeX(), sz = blueprint.sizeZ();
            BlockPos middle = new BlockPos(project.origin.getX() + sx / 2, y, project.origin.getZ() + sz / 2);
            int radius = (Math.max(sx, sz) + 1) / 2 + FAR + 1;
            graph.forEachNodeInBox(middle, radius, height + 2, node -> {
                if (!node.isRoutable()) return;
                BlockPos feet = node.feetPos();
                if (noPlace(level, project, blueprint, feet)) return;
                spots.byTile.computeIfAbsent(tileKey(feet.getX(), feet.getZ()), k -> new ArrayList<>()).add(feet);
            });
            return spots;
        }

        boolean fits(BuildProjects.Project project, int y, NavGraph graph, long now) {
            return this.project.equals(project.id) && phase == project.phase && leftovers == project.leftovers
                    && this.y == y && this.graph == graph
                    && (tiles == graph.tilesVersion() || now >= at && now - at < STAND_SPOTS_TICKS);
        }

        /** Every spot in the columns within {@code radius} of {@code pos}, and a few just past. */
        void forEachNear(BlockPos pos, int radius, java.util.function.Consumer<BlockPos> visitor) {
            for (int tx = Math.floorDiv(pos.getX() - radius, TILE); tx <= Math.floorDiv(pos.getX() + radius, TILE); tx++)
                for (int tz = Math.floorDiv(pos.getZ() - radius, TILE); tz <= Math.floorDiv(pos.getZ() + radius, TILE); tz++) {
                    List<BlockPos> tile = byTile.get(key(tx, tz));
                    if (tile != null) tile.forEach(visitor);
                }
        }

        private static long tileKey(int x, int z) {
            return key(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE));
        }

        private static long key(int tx, int tz) {
            return ((long) tx << 32) ^ (tz & 0xFFFFFFFFL);
        }
    }

    /** How far a cell is from someone standing at {@code feet}: along the ground plus up or down from his eyes. */
    private static double away(BlockPos feet, BlockPos pos) {
        double dx = pos.getX() - feet.getX(), dz = pos.getZ() - feet.getZ();
        return Math.sqrt(dx * dx + dz * dz) + Math.abs(pos.getY() - feet.getY() - 1.1);
    }

    /** Nothing solid between his eyes at {@code feet} and the cell. */
    private static boolean sees(ServerLevel level, BlockPos feet, BlockPos pos) {
        if (!level.hasChunksAt(Math.min(feet.getX(), pos.getX()), Math.min(feet.getZ(), pos.getZ()),
                Math.max(feet.getX(), pos.getX()), Math.max(feet.getZ(), pos.getZ()))) return false;
        Vec3 eyes = new Vec3(feet.getX() + 0.5, feet.getY() + 1.6, feet.getZ() + 0.5);
        BlockHitResult hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /** A walkable spot near the cell, in reach, not where the blueprint puts a solid block. */
    @Nullable
    private static BlockPos standSpot(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint,
                                      BlockPos pos, @Nullable BlockPos avoid) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        Vec3 middle = Vec3.atCenterOf(pos);
        NavNode node = graph.nearestRoutable(pos, 4, 4, candidate -> {
            BlockPos feet = candidate.feetPos();
            if (feet.equals(pos) || feet.above().equals(pos) || feet.below().equals(pos)) return false;
            // A block away from the other Builder (round 5), so the two don't stand in each other.
            if (avoid != null && feet.closerThan(avoid, 1.5)) return false;
            if (noPlace(ctx.level(), project, blueprint, feet)) return false;
            return new Vec3(feet.getX() + 0.5, feet.getY() + 1.6, feet.getZ() + 0.5).distanceToSqr(middle) <= REACH_SQ;
        });
        return node == null ? null : node.feetPos();
    }

    /** Near enough to do {@code pos} from {@code feet} by hand, or with a tool ({@link BuilderMove}). */
    private static boolean handy(BlockPos feet, BlockPos pos, boolean placing) {
        int dx = pos.getX() - feet.getX(), dy = pos.getY() - feet.getY(), dz = pos.getZ() - feet.getZ();
        return placing ? BuilderMove.handy(dx, dy, dz) : BuilderMove.handyToDig(dx, dy, dz);
    }

    /** With nothing thrown from there ({@link BuilderMove#byHand}). */
    private static boolean byHand(BlockPos feet, BlockPos pos, boolean placing) {
        int dx = pos.getX() - feet.getX(), dy = pos.getY() - feet.getY(), dz = pos.getZ() - feet.getZ();
        return placing ? BuilderMove.byHand(dx, dy, dz) : BuilderMove.byHandToDig(dx, dy, dz);
    }

    /**
     * A spot to do this cell from by hand (WalkFeel.buildClose): one that also does for the next cells of the row, so he
     * steps along it a few blocks at a time, and near where he is. Null when the map has none.
     */
    @Nullable
    private BlockPos closeSpot(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos pos,
                               BuildSite.Need need, @Nullable BlockPos avoid) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        boolean placing = need == BuildSite.Need.PLACE;
        BlockPos from = ctx.npc().blockPosition();
        List<BlockPos> next = nextCells(ctx, project, blueprint, need);
        BlockPos best = null;
        double bestScore = 0;
        for (NavNode node : graph.nodesInBox(pos, 2, 5)) {
            BlockPos feet = node.feetPos();
            if (!node.isRoutable() || !handy(feet, pos, placing) || !reaches(feet, pos)) continue;
            if (feet.equals(pos) || feet.above().equals(pos) || feet.below().equals(pos)) continue;
            if (avoid != null && feet.closerThan(avoid, 1.5)) continue;
            if (noPlace(ctx.level(), project, blueprint, feet)) continue;
            double score = -0.7 * Math.sqrt(feet.distSqr(from));
            for (BlockPos cell : next) {
                if (!handy(feet, cell, placing) || !reaches(feet, cell)) break;
                score += 3;
            }
            // By hand rather than thrown, where he has the choice: whatever the next cells say.
            if (WalkFeel.buildFar) {
                if (!byHand(feet, pos, placing)) score -= 100;
            } else if (placing && (pos.getY() - feet.getY() > 2
                    || Math.max(Math.abs(pos.getX() - feet.getX()), Math.abs(pos.getZ() - feet.getZ())) > 1)) score -= 2;
            // Asked last, of the few that would win: a finished wall top or roof is on the map too, but with no way up.
            if ((best == null || score > bestScore) && ctx.model().canReach(graph, feet)) {
                best = feet;
                bestScore = score;
            }
        }
        return best;
    }

    /** This cell and the next few of this phase that need the same, from this Builder's end. */
    private List<BlockPos> nextCells(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint,
                                     BuildSite.Need need) {
        List<BlockPos> next = new ArrayList<>();
        int step = end == End.FRONT ? 1 : -1, cells = BuildSite.cells(blueprint);
        for (int i = mark(project), n = 0; n < NEXT_CELLS_SCAN && next.size() < NEXT_CELLS; i += step, n++) {
            if (i < 0 || i >= cells || end == End.BACK && i < project.cursor) break;
            if (BuildSite.doneFromBack(blueprint, project, i)) continue;
            BlockPos local = BuildSite.local(blueprint, project.phase, i), at = project.origin.offset(local);
            int cell = blueprint.index(local.getX(), local.getY(), local.getZ());
            if (ctx.level().hasChunkAt(at)
                    && BuildSite.need(ctx.level(), project, cell, at, BuildSite.wanted(blueprint, local)) == need) next.add(at);
        }
        return next;
    }

    private static boolean reaches(BlockPos feet, BlockPos pos) {
        return eyesToSq(feet, pos) <= REACH_SQ;
    }

    private static double eyesToSq(BlockPos feet, BlockPos pos) {
        return new Vec3(feet.getX() + 0.5, feet.getY() + 1.6, feet.getZ() + 0.5).distanceToSqr(Vec3.atCenterOf(pos));
    }

    /**
     * Not a place to work from: where a solid block is to go, or, when he takes it all down, a high floor that goes under
     * him. The first pass of that leaves the floors alone: upstairs is as good as any place then.
     */
    private static boolean noPlace(ServerLevel level, BuildProjects.Project project, Blueprint blueprint, BlockPos feet) {
        if (project.takeDown) return project.leftovers && TakeDown.highFloor(level, project, blueprint, feet);
        return filled(project, blueprint, feet) || filled(project, blueprint, feet.above()) || walledIn(project, blueprint, feet);
    }

    /** The hollow middle of a thick pillar, say: once all is built there is no way out of it on any side. */
    private static boolean walledIn(BuildProjects.Project project, Blueprint blueprint, BlockPos feet) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos at = feet.relative(side);
            if (!filled(project, blueprint, at) && !filled(project, blueprint, at.above())) return false;
        }
        return true;
    }

    private static boolean filled(BuildProjects.Project project, Blueprint blueprint, BlockPos world) {
        BlockState wanted = BuildSite.wanted(blueprint, world.subtract(project.origin));
        return wanted != null && wanted.blocksMotion();
    }

    // =========================================================================
    // Claims, waiting, status, the end
    // =========================================================================

    /** The end of this order a Builder may take now: the front, else the back (pairs on); null for neither. */
    @Nullable
    private static End freeEnd(Activity.Context ctx, BuildProjects.Project project, String dimension, long now) {
        if (!project.dimension.equals(dimension) || waits(ctx, project, now) || project.paused) return null;
        if (free(ctx, project, End.FRONT, now)) return End.FRONT;
        return WalkFeel.buildPair && free(ctx, project, End.BACK, now) ? End.BACK : null;
    }

    /** Nobody works this order now (it waits), or this Builder waits on its own for it. */
    private static boolean waits(Activity.Context ctx, BuildProjects.Project project, long now) {
        return project.waitUntil > now || project.builderWaits.getOrDefault(ctx.npc().getUUID(), 0L) > now
                || project.outOf && !project.paused && !arrived(ctx, project, now);
    }

    /** Nobody else holds this end: never held, run out, or this Builder's own. */
    private static boolean free(Activity.Context ctx, BuildProjects.Project project, End end, long now) {
        Claim claim = CLAIMS.get(new Hold(project.id, end));
        return claim == null || claim.until() <= now || claim.villager().equals(ctx.npc().getUUID());
    }

    /** Its end is still its own (the back only while pairs are on). */
    private boolean stillMine(Activity.Context ctx, BuildProjects.Project project, long now) {
        return (end == End.FRONT || WalkFeel.buildPair) && free(ctx, project, end, now);
    }

    /** The other Builder on this order, while it still holds the other end; null when alone. */
    @Nullable
    private Claim partner(Activity.Context ctx, BuildProjects.Project project, long now) {
        if (!WalkFeel.buildPair) return null;
        Claim claim = CLAIMS.get(new Hold(project.id, end.other()));
        return claim == null || claim.until() <= now || claim.villager().equals(ctx.npc().getUUID()) ? null : claim;
    }

    /** The cell the other Builder has started on, or -1. */
    private int partnerCell(Activity.Context ctx, BuildProjects.Project project, long now) {
        Claim other = partner(ctx, project, now);
        return other == null || other.phase() != project.phase ? -1 : other.cell();
    }

    private void hold(Activity.Context ctx, UUID project, long now) {
        CLAIMS.put(new Hold(project, end), new Claim(ctx.npc().getUUID(), now + CLAIM_TICKS, working, begunPhase));
    }

    /** The cell it has started on (-1: none), kept in its hold at once, so the other end leaves it. */
    private void working(Activity.Context ctx, int cell) {
        if (working == cell) return;
        working = cell;
        if (projectId == null) return;
        Hold hold = new Hold(projectId, end);
        Claim claim = CLAIMS.get(hold);
        if (claim != null && claim.villager().equals(ctx.npc().getUUID())) {
            CLAIMS.put(hold, new Claim(claim.villager(), claim.until(), cell, begunPhase));
        }
    }

    /** This Builder's marker: the front works up from the cursor, the back down from {@code back}. */
    private int mark(BuildProjects.Project project) {
        return end == End.FRONT ? project.cursor : project.back;
    }

    /** The markers were sent back to a gap by the other Builder while this one worked: its marker is not at its cell. */
    private boolean sentElsewhere(BuildProjects.Project project) {
        return begunPhase >= 0 && (begunPhase != project.phase || begun != mark(project));
    }

    /** Done with the cell he had begun: on to the next one, if the marker stood at it. */
    private void advance(BuildProjects.Project project) {
        boolean elsewhere = sentElsewhere(project);
        begunPhase = -1;
        if (!elsewhere) pass(project);
    }

    /** The marker goes past its cell: there is nothing for him to do in it now. */
    private void pass(BuildProjects.Project project) {
        if (end == End.FRONT) project.cursor++;
        else BuildSite.doneAtBack(project);
    }

    @Nullable
    private BuildProjects.Project claim(Activity.Context ctx, BuildProjects projects, long now) {
        String dimension = ctx.level().dimension().location().toString();
        for (BuildProjects.Project project : projects.forVillage(ctx.mgr().getVillageId())) {
            End free = freeEnd(ctx, project, dimension, now);
            if (free == null) continue;
            projectId = project.id;
            site = BoundingBox.fromCorners(project.origin, project.max()).inflatedBy(1);
            end = free;
            working = -1;
            begunPhase = -1;
            lastLayer = -1;
            arrivedFor = null;
            hold(ctx, project.id, now);
            diary(ctx, "BUILDER working on " + project.name + " at " + project.origin.toShortString()
                    + (end == End.BACK ? " (from the far end, with another Builder)" : ""));
            return project;
        }
        return null;
    }

    private void release(Activity.Context ctx) {
        if (projectId != null) {
            Hold hold = new Hold(projectId, end);
            Claim claim = CLAIMS.get(hold);
            // Only its own: after a long break another Builder may hold this end now.
            if (claim != null && claim.villager().equals(ctx.npc().getUUID())) CLAIMS.remove(hold);
        }
        letGoOfToken(ctx);
        letGoOfStand(ctx);
        projectId = null;
        end = End.FRONT;
        working = -1;
        begunPhase = -1;
        pauseUntil = 0;
        standSpots = null;
        highSpots = null;
        toStretch = false;
        stretchTried.clear();
        stretchLost.clear();
    }

    /**
     * This Builder waits 30 s for this order (short of blocks, a chest or room in its way); the other
     * Builder, if any, carries on, and the order shows the wait only when nobody else builds it.
     */
    private void wait(Activity.Context ctx, BuildProjects.Project project, long now, BuildStatus why) {
        project.builderWaits.put(ctx.npc().getUUID(), now + WAIT_TICKS);
        // Asked before release, which forgets its end.
        if (partner(ctx, project, now) == null) status(ctx, project, why);
        else diary(ctx, "BUILDER " + project.name + " (waits alone): " + why.text());
        emptyHand(ctx);
        target = null;
        action = null;
        release(ctx);
    }

    /** Nobody works this order for 30 s: a pass that changed nothing. */
    private void waitAll(Activity.Context ctx, BuildProjects.Project project, long now, BuildStatus why) {
        project.waitUntil = now + WAIT_TICKS;
        status(ctx, project, why);
        emptyHand(ctx);
        target = null;
        action = null;
        release(ctx);
    }

    /** What it is doing, on the order's line; with the other end held too, "Building (2 Builders)". And what he goes on without. */
    private void doing(Activity.Context ctx, BuildProjects.Project project, BuildStatus status) {
        if (partner(ctx, project, ctx.level().getGameTime()) != null) {
            status = BuildStatus.of(project.takeDown ? BuildStatus.Kind.DOWN_PAIR : BuildStatus.Kind.PAIR);
        }
        boolean building = status.kind() == BuildStatus.Kind.BUILDING || status.kind() == BuildStatus.Kind.PAIR;
        status(ctx, project, building ? stillNeeded(ctx, project, status) : status);
    }

    /** Puts this Builder's cell off to the next pass and moves its marker on. */
    private void defer(Activity.Context ctx, BuildProjects.Project project, PutOff why) {
        SiteTally tally = SiteTally.known(project);
        if (tally != null && !sentElsewhere(project)) {
            project.deferred++;
            tally.putOff(ctx.level(), project.phase, mark(project), why);
            tally.publish(ctx.level().getServer());
        } else if (tally != null && begunPhase == project.phase && begun >= project.cursor
                && begun / (project.sizeX * project.sizeZ) == project.cursor / (project.sizeX * project.sizeZ)) {
            // Out of turn: the marker goes past it when it comes there.
            project.deferred++;
            tally.putOff(ctx.level(), project.phase, begun, why);
            tally.publish(ctx.level().getServer());
            project.aside.add(begun);
        }
        advance(project);
        working(ctx, -1);
        // On the next pass he looks for a spot again: by then there may be a floor to stand on.
        noCloserFor = null;
        noNearerFor = null;
        BuildProjects.get(ctx.level().getServer()).touched();
    }

    private static void status(Activity.Context ctx, BuildProjects.Project project, BuildStatus status) {
        if (status.equals(project.status)) return;
        project.status = status;
        BuildProjects.get(ctx.level().getServer()).touched();
        diary(ctx, "BUILDER " + project.name + ": " + status.text());
        BuildOrders.changed(ctx.level().getServer(), project.villageId);
        SiteTally tally = SiteTally.known(project);
        if (tally != null) tally.sentNow();
    }

    // =========================================================================
    // The building's token (round 14 of the 12-28 plan)
    // =========================================================================

    /**
     * All that he could do is done: its armour stands go up (a Barracks counts only with one), then the token a player put
     * in the order's slot, then the order is finished.
     */
    private Result complete(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        OrderToken token = project.token;
        Claim other = partner(ctx, project, now);
        if (other != null && (other.villager().equals(token.hanger) || other.villager().equals(project.stands.setter))) {
            // The other Builder is at it: this one is done here, and takes what it has left to storage.
            project.builderWaits.put(ctx.npc().getUUID(), now + WAIT_TICKS);
            emptyHand(ctx);
            release(ctx);
            return bankLeftovers(ctx);
        }
        Result stand = nextStand(ctx, project, blueprint, tally, now);
        if (stand != null) return stand;
        if (!token.held()) return finish(ctx, project, blueprint, tally);
        ctx.mgr().updateMapNow();
        FrameSpots.Spot spot = !VillageTokenBinding.matches(token.stack(), ctx.mgr())
                || OrderTokens.building(ctx.mgr(), project) != null ? null : frameSpot(ctx, project, blueprint);
        if (spot == null) {
            // A player was quicker, or there is no door, or no wall beside it: the token goes back with the order.
            diary(ctx, "BUILDER " + project.name + ": its token can't be hung, it goes back");
            return finish(ctx, project, blueprint, tally);
        }
        token.hanger = ctx.npc().getUUID();
        hanging = new Hanging(token, spot);
        return hang(ctx, project, blueprint, tally, now);
    }

    /** A free place for a frame by the building's own door, or its front one; never where a block of the plan is still to go. */
    @Nullable
    private static FrameSpots.Spot frameSpot(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint) {
        ServerLevel level = ctx.level();
        FrameSpots.Entrance entrance = entrance(level, project, blueprint);
        return entrance == null ? null : FrameSpots.beside(level, entrance, at -> {
            BlockState wanted = BuildSite.wanted(blueprint, at.subtract(project.origin));
            return level.isLoaded(at) && ctx.mgr().contains(at) && (wanted == null || wanted.isAir());
        });
    }

    /** The door the file names; with none, or when it isn't there, the one that leads outside. */
    @Nullable
    private static FrameSpots.Entrance entrance(ServerLevel level, BuildProjects.Project project, Blueprint blueprint) {
        BlueprintKind kind = blueprint.kind();
        if (kind.door() != null && kind.inside() != null) {
            BlockPos door = project.origin.offset(kind.door());
            if (level.isLoaded(door) && BlueprintKind.isDoor(level.getBlockState(door))) {
                return new FrameSpots.Entrance(door, kind.inside().getOpposite());
            }
        }
        List<BlockPos> doors = new ArrayList<>();
        for (int cell = 0; cell < blueprint.volume(); cell++) {
            int p = blueprint.paletteIndex(cell);
            if (p == Blueprint.VOID || !BlueprintKind.isDoor(blueprint.palette().get(p))) continue;
            BlockPos door = project.origin.offset(blueprint.xOf(cell), blueprint.yOf(cell), blueprint.zOf(cell));
            if (level.isLoaded(door) && BlueprintKind.isDoor(level.getBlockState(door))) doors.add(door);
        }
        return FrameSpots.front(level, doors);
    }

    /** An item frame from the village's goods, a walk to the door, and up it goes with the token in it. */
    private Result hang(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        FrameSpots.Spot spot = hanging.spot;
        if (!hanging.token.held()) {
            // Taken back while he was at it.
            if (timer > 0) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
            return finish(ctx, project, blueprint, tally);
        }
        if (timer > 0) {
            swing(ctx, spot.pos());
            return --timer > 0 ? Result.WORKING : hung(ctx, project, blueprint, tally, now);
        }
        if (!free(ctx) && onHand(ctx, project, SiteTally.FRAME) < 1) {
            // Out of frames he has nothing else to do here: the order waits for one like for a block.
            if (!project.shortOf.containsKey(SiteTally.FRAME)) {
                return fetch(ctx, project, SiteTally.FRAME, List.of(SiteTally.FRAME), 1, 1, 1, now);
            }
            if (!project.goesWithout(SiteTally.FRAME)) return outOfBlocks(ctx, project);
            diary(ctx, "BUILDER " + project.name + ": no frame for its token, it goes back");
            letGoOfToken(ctx);
            return finish(ctx, project, blueprint, tally);
        }
        if (!hanging.walked) {
            hanging.walked = true;
            ctx.mgr().updateMapNow();
            BlockPos feet = beside(ctx, spot.pos(), spot.facing(), spot.door().getY(), true);
            if (feet != null && !feet.equals(NavGraph.feetCell(ctx.npc()))) {
                steppingCloser = true;
                return walk(ctx, spot.pos(), feet, null);
            }
        }
        if (cameTo != null) {
            if (poses.stepIn(ctx.npc(), cameTo)) return Result.WORKING;
            cameTo = null;
        }
        if (poses.finish(ctx.npc(), false)) return Result.WORKING;
        if (!FrameSpots.holds(ctx.level(), spot)) {
            // Something came in the way: the site is looked over once more, and another place looked for.
            letGoOfToken(ctx);
            return Result.WORKING;
        }
        timer = handTicks(ctx);
        show(ctx, hanging.token.stack().getItem(), timer + 5);
        swing(ctx, spot.pos());
        doing(ctx, project, BuildStatus.of(BuildStatus.Kind.BUILDING));
        label(ctx, "build");
        return Result.WORKING;
    }

    /** One swing at the wall, the token in his hand; or at the floor, an armour stand in it. */
    private void swing(Activity.Context ctx, BlockPos pos) {
        ctx.npc().setAnimation(VillagerAnimationState.FORGE);
        poses.face(ctx.npc(), pos);
        ctx.npc().getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 30f, 30f);
    }

    /**
     * The frame goes up. All in one tick: the token is in its frame before it leaves the order, so whatever happens in
     * between it is never gone.
     */
    private Result hung(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        ServerLevel level = ctx.level();
        Hanging done = hanging;
        letGoOfToken(ctx);
        emptyHand(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        boolean free = free(ctx);
        if (!free && onHand(ctx, project, SiteTally.FRAME) < 1) return Result.WORKING;
        if (FrameSpots.hang(level, done.spot, done.token.stack()) == null) {
            // Another mod may forbid it: then the token goes back. Else something is in the way, and he looks again.
            return FrameSpots.holds(level, done.spot) ? finish(ctx, project, blueprint, tally) : Result.WORKING;
        }
        done.token.take();
        if (!free && take(ctx, SiteTally.FRAME, 1) == 0) {
            GivenBlocks.get(level.getServer()).take(project.villageId, project.orderedBy, SiteTally.FRAME, 1);
        }
        OrderTokens.hung(project, done.spot.pos(), now);
        BuildProjects.get(level.getServer()).touched();
        ctx.brain().onBuilderBlock(ctx);
        // As when a player hangs one: the village looks at it on its next tick.
        ctx.mgr().routeItemFrameInteract(done.spot.pos());
        diary(ctx, "BUILDER " + project.name + ": hung its token at " + done.spot.pos().toShortString());
        return finish(ctx, project, blueprint, tally);
    }

    /**
     * Where to stand for a frame or an armour stand at {@code pos}: the nearest to right before it, on the floor at
     * {@code floor}, that he can walk to. {@code front}: not from behind it, where a frame has its wall.
     */
    @Nullable
    private static BlockPos beside(Activity.Context ctx, BlockPos pos, Direction facing, int floor, boolean front) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        BlockPos before = pos.relative(facing).atY(floor);
        List<BlockPos> spots = new ArrayList<>();
        for (NavNode node : graph.nodesInBox(pos, 3, 5)) {
            BlockPos feet = node.feetPos();
            int out = (feet.getX() - pos.getX()) * facing.getStepX() + (feet.getZ() - pos.getZ()) * facing.getStepZ();
            if (!node.isRoutable() || (front ? out < 0 : feet.getX() == pos.getX() && feet.getZ() == pos.getZ())) continue;
            if (reaches(feet, pos) && sees(ctx.level(), feet, pos)) spots.add(feet);
        }
        spots.sort(java.util.Comparator.comparingDouble(before::distSqr));
        for (BlockPos feet : spots) if (ctx.model().canReach(graph, feet)) return feet;
        return null;
    }

    /** No longer at the token: it lies in the order's slot, and whoever comes next may hang it. */
    private void letGoOfToken(Activity.Context ctx) {
        if (hanging == null) return;
        if (ctx.npc().getUUID().equals(hanging.token.hanger)) hanging.token.hanger = null;
        hanging = null;
        timer = 0;
    }

    // =========================================================================
    // Its armour stands (round 20 of the 12-28 plan)
    // =========================================================================

    /** On to the next armour stand to put up, or of his own to take away again; null when none is left. */
    @Nullable
    private Result nextStand(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        ServerLevel level = ctx.level();
        OrderStands stands = project.stands;
        for (int i = stands.next(project, blueprint); i >= 0; i = stands.next(project, blueprint)) {
            BuildProjects.get(level.getServer()).touched();
            BlockPos pos;
            Direction facing;
            if (project.takeDown) {
                int cell = stands.ownCell(i);
                pos = project.pos(cell);
                if (!level.areEntitiesLoaded(ChunkPos.asLong(pos))) {
                    stands.leave(cell, PutOff.OUT_OF_REACH);
                    continue;
                }
                ArmorStand own = stands.own(level, i);
                if (own == null) {
                    stands.gone(i);
                    continue;
                }
                if (!OrderStands.bare(own)) {
                    stands.leave(cell, PutOff.DRESSED);
                    continue;
                }
                pos = own.blockPosition();
                facing = own.getDirection();
            } else {
                BlueprintKind.Stand stand = blueprint.kind().stands().get(i);
                pos = project.origin.offset(stand.at());
                facing = stand.facing();
                if (OrderStands.there(level, pos)) {
                    stands.seen(i);
                    continue;
                }
            }
            stands.setter = ctx.npc().getUUID();
            standing = new Standing(stands, i, pos, facing);
            return atStand(ctx, project, blueprint, tally, now);
        }
        return null;
    }

    /** One from the village's goods, a walk there, and up it goes; one of his own goes the same way back. */
    private Result atStand(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        ServerLevel level = ctx.level();
        BlockPos pos = standing.pos;
        if (timer > 0) {
            swing(ctx, pos);
            return --timer > 0 ? Result.WORKING : stood(ctx, project, blueprint, tally, now);
        }
        boolean down = project.takeDown, loaded = level.areEntitiesLoaded(ChunkPos.asLong(pos));
        // Where none can stand he goes for none.
        PutOff why = down || !loaded ? null : OrderStands.keptOut(level, pos);
        if (why != null) return leaveStand(ctx, project, blueprint, tally, now, why);
        if (!down && !free(ctx) && onHand(ctx, project, OrderStands.ITEM) < 1) {
            if (!project.shortOf.containsKey(OrderStands.ITEM)) {
                return fetch(ctx, project, OrderStands.ITEM, List.of(OrderStands.ITEM), 1, tally.missing(OrderStands.ITEM),
                        tally.missing(OrderStands.ITEM), now);
            }
            if (project.goesWithout(OrderStands.ITEM)) return leaveStand(ctx, project, blueprint, tally, now, PutOff.NONE_HAD);
            // The order waits for one like for a block. By then the places he had to leave may be free, too.
            project.stands.tryAgain();
            return outOfBlocks(ctx, project);
        }
        if (down && project.stands.payer(standing.index).equals(PlacedCells.Payer.VILLAGE)
                && emptySlots(ctx.npc().getInventory()) == 0 && !pos.equals(roomFor)) {
            roomFor = pos;
            return bank(ctx, null);
        }
        if (!standing.walked) {
            standing.walked = true;
            ctx.mgr().updateMapNow();
            BlockPos feet = beside(ctx, pos, standing.facing, pos.getY(), false);
            if (feet != null && !feet.equals(NavGraph.feetCell(ctx.npc()))) {
                steppingCloser = true;
                return walk(ctx, pos, feet, null);
            }
        }
        if (cameTo != null) {
            if (poses.stepIn(ctx.npc(), cameTo)) return Result.WORKING;
            cameTo = null;
        }
        if (poses.finish(ctx.npc(), false)) return Result.WORKING;
        if (!loaded) return leaveStand(ctx, project, blueprint, tally, now, PutOff.OUT_OF_REACH);
        List<LivingEntity> bodies = down ? List.of() : OrderStands.bodies(level, pos);
        if (bodies.contains(ctx.npc())) return leaveStand(ctx, project, blueprint, tally, now, PutOff.OUT_OF_REACH);
        if (!bodies.isEmpty()) {
            // As for a block: three seconds, and an animal is sent off meanwhile.
            if (standing.bodyUntil == 0) standing.bodyUntil = now + BODY_TICKS;
            boolean last = now >= standing.bodyUntil;
            if (WalkFeel.buildNudge && (last || now >= standing.nudgeAt)) {
                standing.nudgeAt = now + NUDGE_TICKS;
                for (Animal animal : InTheWay.animals(bodies)) InTheWay.nudge(level, animal, pos, tally, last);
            }
            if (last && !OrderStands.bodies(level, pos).isEmpty()) {
                return leaveStand(ctx, project, blueprint, tally, now, PutOff.SOMEBODY);
            }
            if (!last) {
                ctx.npc().getLookControl().setLookAt(bodies.get(0), 30.0F, 30.0F);
                ctx.npc().showLook();
                return stand(ctx);
            }
        }
        timer = handTicks(ctx);
        if (down) emptyHand(ctx);
        else show(ctx, OrderStands.ITEM, timer + 5);
        swing(ctx, pos);
        doing(ctx, project, BuildStatus.of(down ? BuildStatus.Kind.DOWN : BuildStatus.Kind.BUILDING));
        label(ctx, "build");
        return Result.WORKING;
    }

    /** This one can't go up: the order names it among what was left out. */
    private Result leaveStand(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now,
                              PutOff why) {
        diary(ctx, "BUILDER " + project.name + ": no armour stand at " + standing.pos.toShortString() + " (" + why + ")");
        project.stands.leave(project.takeDown ? project.stands.ownCell(standing.index) : OrderStands.cell(blueprint, standing.index), why);
        BuildProjects.get(ctx.level().getServer()).touched();
        letGoOfStand(ctx);
        // Taking down begins with them: there is all the rest to do yet.
        return project.takeDown ? Result.WORKING : complete(ctx, project, blueprint, tally, now);
    }

    /** It goes up, or away. What had changed while he swung he sees when he looks again. */
    private Result stood(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, long now) {
        ServerLevel level = ctx.level();
        MinecraftServer server = level.getServer();
        OrderStands stands = project.stands;
        Standing at = standing;
        letGoOfStand(ctx);
        emptyHand(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        if (project.takeDown) {
            ArmorStand own = stands.own(level, at.index);
            if (own == null || !OrderStands.bare(own)) return Result.WORKING;
            PlacedCells.Payer whose = stands.payer(at.index);
            stands.gone(at.index);
            own.discard();
            if (whose.giver() != null) GivenBlocks.get(server).add(project.villageId, whose.giver(), OrderStands.ITEM, 1);
            else if (!whose.free()) {
                ItemStack owned = VillageItemOwnership.produce(new ItemStack(OrderStands.ITEM), ctx.mgr());
                if (!owned.isEmpty() && !ctx.npc().getInventory().addItem(owned)) ItemLossLog.pop(ctx, at.pos, owned, "build_take_down");
            }
            level.playSound(null, at.pos, SoundEvents.ARMOR_STAND_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
            project.changedThisPass++;
            BuildProjects.get(server).touched();
            ctx.brain().onBuilderBlock(ctx);
            return Result.WORKING;
        }
        boolean free = free(ctx);
        if (!free && onHand(ctx, project, OrderStands.ITEM) < 1 || OrderStands.there(level, at.pos)
                || OrderStands.keptOut(level, at.pos) != null || !OrderStands.bodies(level, at.pos).isEmpty()) return Result.WORKING;
        int cell = OrderStands.cell(blueprint, at.index);
        ArmorStand stand = OrderStands.put(level, at.pos, at.facing);
        if (stand == null) stands.leave(cell, PutOff.NONE);     // another mod forbids it
        else {
            stands.up(at.index, cell, stand, free ? PlacedCells.Payer.NOBODY
                    : PlacedCells.Payer.of(use(ctx, project, List.of(OrderStands.ITEM), 1)));
            level.playSound(null, at.pos, SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.75F, 0.8F);
            ctx.brain().onBuilderBlock(ctx);
            diary(ctx, "BUILDER " + project.name + ": put up an armour stand at " + at.pos.toShortString());
        }
        BuildProjects.get(server).touched();
        return complete(ctx, project, blueprint, tally, now);
    }

    /** No longer at the armour stand: whoever comes next may do it. */
    private void letGoOfStand(Activity.Context ctx) {
        if (standing == null) return;
        if (ctx.npc().getUUID().equals(standing.stands.setter)) standing.stands.setter = null;
        standing = null;
        timer = 0;
    }

    /**
     * All of it stands (or is gone, when he took it down), or all that he could do: the order goes to the desk's finished
     * ones, with the cells he left out.
     */
    private Result finish(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally) {
        MinecraftServer server = ctx.level().getServer();
        BuildProjects projects = BuildProjects.get(server);
        // A finished building teaches more than its blocks did one by one: once an order, half each when two built it.
        int learns = project.takeDown || project.learned ? 0 : project.placed.size();
        project.learned = true;
        if (partner(ctx, project, ctx.level().getGameTime()) != null) {
            learns /= 2;
            FINISHED_WITH_PARTNER.put(project.id, learns);
        }
        ctx.brain().onBuildingFinished(ctx, learns);
        ServerPlayer orderer = project.orderedBy == null ? null : server.getPlayerList().getPlayer(project.orderedBy);
        projects.finish(project, project.stands.with(tally.wrong()), project.orderedBy == null || orderer != null);
        boolean whole = project.missed.length == 0;
        PLANS_READ.values().removeIf(read -> read.project().equals(project.id));
        if (!projects.fileUsed(project.fileHash)) ProjectBlueprints.forget(project.fileHash);
        release(ctx);
        emptyHand(ctx);
        ctx.mgr().updateMapNow();
        Component message = BuildOrders.finishedMessage(server, project, false);
        diary(ctx, "BUILDER " + message.getString());
        DynamicVillages.LOGGER.info("[Builder] {} at {}", message.getString(), project.origin.toShortString());
        if (orderer != null) orderer.displayClientMessage(message, false);
        OrderNews.leftOver(server, project.villageId);
        ctx.level().playSound(null, ctx.npc().getX(), ctx.npc().getY(), ctx.npc().getZ(),
                whole ? SoundEvents.VILLAGER_CELEBRATE : SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
        BuildOrders.changed(server, project.villageId);
        if (project.takeDown) return bankLeftovers(ctx);
        if (whole) DiaryWork.count(ctx, "RAISED", 1);
        // All of it stands: he takes a step back and looks at it, before anything else (poses go first in tick).
        Vec3 middle = middle(project, blueprint);
        double far = LOOK_BACK_BLOCKS + Math.max(blueprint.sizeX(), blueprint.sizeZ()) / 2.0;
        if (WalkFeel.buildMoves && whole
                && ctx.npc().position().multiply(1, 0, 1).distanceToSqr(middle.multiply(1, 0, 1)) < far * far) {
            poses.moment(ctx.npc(), VillagerAnimationState.BUILDER_PROUD, middle);
        }
        return bankLeftovers(ctx);
    }

    /** Leftovers, dug-up blocks too, go to storage; with nothing to bank, no walk. */
    private Result bankLeftovers(Activity.Context ctx) {
        if (DepositActivity.countDepositable(ctx) == 0) return Result.NOTHING;
        trip(ctx, new DepositActivity());
        finishing = true;
        label(ctx, "build_deposit");
        return Result.WORKING;
    }

    // =========================================================================
    // Small helpers
    // =========================================================================

    private void animate(Activity.Context ctx) {
        BlockPos pos = target;
        if (pos == null) return;
        VillagerAnimationState pose = action != BuildSite.Need.PLACE ? VillagerAnimationState.MINE
                : pos.getY() < ctx.npc().getBlockY() ? VillagerAnimationState.PLANT : VillagerAnimationState.FORGE;
        ctx.npc().setAnimation(pose);
        if (WalkFeel.buildMoves) poses.face(ctx.npc(), pos);
        ctx.npc().getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 30f, 30f);
    }

    /**
     * One dug block: the miner's overhead swing (MINE), restarted from its first frame, paced so
     * the tool comes down 2 ticks before the block breaks ({@code ticks}; the server runs a little ahead of
     * what is drawn), with that block's tool shown in hand. Played as a plain hold of MINE it never reached
     * the blow: the block cut it off with the arms still going up.
     */
    private static void startDig(Activity.Context ctx, BlockState state, int ticks) {
        Item tool = digTool(state);
        if (tool == null) emptyHand(ctx);
        else show(ctx, tool, ticks + 5);
        ctx.npc().startWorkAnimation(VillagerAnimationState.MINE, DIG_BLOW / (ticks - 2));
    }

    /** The tool a block is dug with, for show only; null for what comes away by hand (plants, leaves, glass). */
    @Nullable
    private static Item digTool(BlockState state) {
        if (state.is(Blocks.WATER)) return Items.BUCKET;            // his own, taken up again
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) return Items.IRON_PICKAXE;
        if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) return Items.IRON_SHOVEL;
        if (state.is(BlockTags.MINEABLE_WITH_AXE)) return Items.IRON_AXE;
        return null;
    }

    private static void emptyHand(Activity.Context ctx) {
        if (!ctx.npc().getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) {
            ctx.npc().setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
    }

    /** Free Building is on for this Builder; asked before each block, it may switch itself off. */
    private static boolean free(Activity.Context ctx) {
        return FreeBuild.on(ctx.npc(), ctx.mgr().getVillageId());
    }

    /**
     * The block being placed, in hand for {@code ticks}. A prop, not a real block: a plain
     * block in hand belongs to no village, so the villager threw it on the ground as
     * equipment it may not hold -- one free block for every block placed.
     */
    private static void show(Activity.Context ctx, Item item, int ticks) {
        long until = ctx.level().getGameTime() + ticks;
        ItemStack now = ctx.npc().getMainHandItem();
        if (NpcEntity.isDisplayOnly(now) && now.is(item)) ctx.npc().extendDisplayItem(until);
        else ctx.npc().holdDisplayItem(new ItemStack(item), until);
    }

    /** The village's blocks it carries that do for {@code item}, the ones it dug up included. */
    private static int carried(Activity.Context ctx, Item item) {
        InventoryManager pack = ctx.npc().getInventory();
        int count = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (BuildItems.does(stack.getItem(), item) && pack.mayUseAsMaterial(stack)) count += stack.getCount();
        }
        return count;
    }

    /** What it can place without a walk: its pack, then the blocks players gave the village. */
    private static int onHand(Activity.Context ctx, BuildProjects.Project project, Item item) {
        return carried(ctx, item) + GivenBlocks.get(ctx.level().getServer()).count(project.villageId, item);
    }

    /** Uses up to {@code amount} of exactly this item from the pack. How many it was. */
    private static int take(Activity.Context ctx, Item item, int amount) {
        InventoryManager pack = ctx.npc().getInventory();
        int left = amount;
        for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
            ItemStack stack = pack.getSlot(i);
            if (!stack.is(item) || !pack.mayUseAsMaterial(stack)) continue;
            int used = Math.min(left, stack.getCount());
            pack.reduceSlot(i, used);
            left -= used;
        }
        return amount - left;
    }

    private static String name(Item item) {
        return new ItemStack(item).getHoverName().getString();
    }

    private void label(Activity.Context ctx, String text) {
        if (text.equals(shownLabel)) return;
        shownLabel = text;
        ctx.npc().setActivityLabel(text);
    }

    private static void diary(Activity.Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }
}
