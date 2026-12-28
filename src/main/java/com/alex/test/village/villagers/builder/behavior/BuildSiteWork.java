package com.alex.test.village.villagers.builder.behavior;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.BuilderMove;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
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
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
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
import com.alex.test.village.villagers.builder.project.ProjectBlueprints;
import com.alex.test.village.villagers.builder.project.PutOff;
import com.alex.test.village.villagers.builder.project.ShortWhy;
import com.alex.test.village.villagers.builder.project.SiteTally;
import com.alex.test.village.villagers.builder.settings.BuilderSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    /** Already in reach, it still walks to a spot at least this much nearer (blocks) before it throws. */
    private static final double WORTH_WALKING = 2;
    /** Most spots looked from, nearest first, for one that sees the cell. */
    private static final int MOST_LOOKS = 48;
    /** Once the map's tiles have changed, a layer's stand spots ({@link StandSpots}) are used at most this old (5 s). */
    private static final int STAND_SPOTS_TICKS = 100;
    /** Cells looked at in the world in a tick, and most gone past in one (nothing wanted there, or not a cell of this pass). */
    private static final int SCAN_PER_TICK = 512, SKIP_PER_TICK = 32_768;
    /** How long placing or breaking one block takes (1 s; a setting until 10-25). */
    private static final int BLOCK_TICKS = 20;
    /**
     * Playback of the dig swing (mixamo_attack_down) so its blend in and the drop onto the block
     * end 2 ticks before the block breaks; the server runs a little ahead of what is drawn.
     */
    private static final float DIG_CLIP_SPEED = (VillagerAnimationState.WORK_BLEND_TICKS
            + VillagerAnimationState.ATTACK_DOWN_CONTACT * VillagerAnimationState.ATTACK_DOWN_TICKS) / (BLOCK_TICKS - 2);
    /** Waiting for blocks, a full chest or a room: try again after 30 seconds. */
    private static final int WAIT_TICKS = 600;
    /** A Builder's hold on a project lasts this long without work (an interrupt, the night). */
    private static final int CLAIM_TICKS = 2400;
    private static final int LOOKAHEAD_CELLS = 512, BATCH_ITEMS = 64;
    /** Passes in a row that change nothing before the project ends with blocks skipped. */
    private static final int MAX_IDLE_PASSES = 3;
    /** Waiting for the other Builder's last cell of a layer: this long in place (10 s), then inspections. */
    private static final int STAND_BY_TICKS = 200;
    /** Blocks he is out of are looked for again this often (10 s). */
    private static final int SHORT_LOOK_TICKS = 200;
    /** He builds at most this many layers over the lowest gap in the walls, so no roof hangs over a missing one. */
    private static final int GAP_LAYERS = 3;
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
    /** Orders finished while the other end was held: that Builder takes its leftovers to storage too. */
    private static final Set<UUID> FINISHED_WITH_PARTNER = new HashSet<>();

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
    /** The deposit running empties a full pack. */
    private boolean banking;
    /** A full pack was banked so it could make blocks; a second full pack waits instead. */
    private boolean madeRoom;
    private boolean finishing;
    /** The cell being worked and what it needs. */
    @Nullable private BlockPos target;
    @Nullable private BuildSite.Need action;
    /** The last cell walked to; when it is still out of reach after the walk it is put off. */
    @Nullable private BlockPos arrivedFor;
    private int timer;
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
    /** Where he may stand to throw, for the layer he is on. */
    @Nullable private StandSpots standSpots;
    /** The spot of the walk that just ended, until he has taken the last step onto it. */
    @Nullable private BlockPos cameTo;
    /** Where the walk running goes. */
    @Nullable private BlockPos walkingTo;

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
            MAKING.remove(ctx.npc().getUUID());
        }
        if (sub != null) return tickSub(ctx);
        MinecraftServer server = ctx.level().getServer();
        BuildProjects projects = BuildProjects.get(server);
        long now = ctx.level().getGameTime();
        BuildProjects.Project project = projectId == null ? null : projects.byId(projectId);
        // The other Builder finished it: this one's blocks go to storage too, as after finishing.
        boolean partnerFinished = projectId != null && project == null && FINISHED_WITH_PARTNER.remove(projectId);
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
            if (partnerFinished && DepositActivity.countDepositable(ctx) > 0) {
                trip(ctx, new DepositActivity());
                finishing = true;
                label(ctx, "build_deposit");
                return Result.WORKING;
            }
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
        if (timer > 0) {
            if (!ownMove) animate(ctx);
            else if (poses.holdWork(ctx.npc())) {
                timer = BLOCK_TICKS + poses.extra() + 1;   // its clip had to start over
                if (action != BuildSite.Need.PLACE && target != null) {
                    if (poses.toolOut()) showThrown(ctx, target);
                    else {
                        Item tool = digTool(ctx.level().getBlockState(target));
                        if (tool != null) show(ctx, tool, BLOCK_TICKS + 6);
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
            // The gap he had stopped over is closed: up with the walls again before he goes on with doors and glass.
            int wall = tally.lowestGap(true, item -> !project.shortOf.containsKey(item));
            if (wall >= 0 && wall <= top) goBack(project, BuildProjects.Project.SOLID, wall);
        }
        int partners = partnerCell(ctx, project, now);
        if (project.leftovers && !tally.gathered()
                && (project.phase != BuildProjects.Project.REST || project.cursor < cells)) {
            // Restarted in the middle of a pass over the leftovers: to its end, where the site is looked over again.
            project.phase = BuildProjects.Project.REST;
            project.cursor = cells;
            project.back = -1;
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
                if (lastLayer >= 0 && project.phase != BuildProjects.Project.CLEAR) ctx.mgr().updateMapNow();
                lastLayer = layer;
            }
            boolean tooHigh = layer > top && project.phase != BuildProjects.Project.CLEAR;
            if (tooHigh && project.phase == BuildProjects.Project.SOLID) {
                // No higher over the gap: what else goes in below comes first.
                project.phase++;
                project.cursor = 0;
                project.back = -1;
                project.wallsLeft = true;
                BuildProjects.get(level.getServer()).touched();
                partners = partnerCell(ctx, project, now);
                continue;
            }
            int index = mark(project);
            if (tooHigh && partners < 0) return outOfBlocks(ctx, project);
            if (index == partners || tooHigh) {
                // The one cell left between the two is the other Builder's: the layer is theirs to finish.
                // It stands by a little (the next layer is usually a moment away), then goes inspecting.
                working(ctx, -1);
                if (standingBy++ < STAND_BY_TICKS) return stand(ctx);
                standingBy = 0;
                return Result.NOTHING;
            }
            int cell = BuildSite.cell(blueprint, project.phase, index);
            if (!tally.visits(cell)) {
                advance(project);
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
                defer(ctx, project, PutOff.NONE);
                continue;
            }
            BlockState wanted = BuildSite.wanted(blueprint, local);
            BuildSite.Need need = BuildSite.need(level, pos, wanted, project.phase);
            if (need == BuildSite.Need.NOTHING || need == BuildSite.Need.CLEAR && tally.theirs(cell)) {
                tally.passed(level, cell);
                advance(project);
                working(ctx, -1);
                continue;
            }
            if (need != BuildSite.Need.TURN && project.phase != BuildProjects.Project.CLEAR && isShort(ctx, project, wanted)) {
                // None of this block to be had: the gap stays open and he builds on.
                advance(project);
                working(ctx, -1);
                continue;
            }
            begun = index;
            begunPhase = project.phase;
            working(ctx, index);
            standingBy = 0;
            return begin(ctx, project, blueprint, pos, wanted, need, now);
        }
        return Result.WORKING;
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
        if (project.phase < BuildProjects.Project.REST) {
            project.phase++;
            project.cursor = 0;
            project.back = -1;
            lastLayer = -1;
            projects.touched();
            return null;
        }
        // Said before the look: from here on, what stands there and was not put off is somebody's own.
        project.leftovers = true;
        if (!tally.lookOver(ctx.level())) return stand(ctx);
        int wrong = tally.gather(ctx.level());
        if (wrong == 0) return finish(ctx, project, blueprint, tally);
        tally.publish(ctx.level().getServer());
        int held = tally.held(project.shortOf::containsKey);
        boolean idle = project.changedThisPass == 0;
        project.phase = BuildProjects.Project.CLEAR;
        project.cursor = 0;
        project.back = -1;
        project.changedThisPass = 0;
        project.deferred = 0;
        project.wallsLeft = false;
        lastLayer = -1;
        projects.touched();
        if (held == wrong) {
            project.idlePasses = 0;
            return outOfBlocks(ctx, project);
        }
        if (!idle) {
            project.idlePasses = 0;
            return null;
        }
        if (++project.idlePasses >= MAX_IDLE_PASSES && held == 0) {
            return finish(ctx, project, blueprint, tally);
        }
        int stuck = wrong - held;
        boolean noWay = tally.unreached(project.shortOf::containsKey) * 2 > stuck;
        waitAll(ctx, project, now, stillNeeded(ctx, project,
                BuildStatus.of(noWay ? BuildStatus.Kind.NO_WAY : BuildStatus.Kind.LATER, stuck)));
        return Result.NOTHING;
    }

    // =========================================================================
    // Blocks he is out of (round 4 of the 12-28 plan)
    // =========================================================================

    /** The highest layer he may work on now: no more than {@link #GAP_LAYERS} over the lowest gap in the walls. */
    private static int topLayer(Activity.Context ctx, BuildProjects.Project project, SiteTally tally) {
        if (project.shortOf.isEmpty() || free(ctx)) return Integer.MAX_VALUE;
        int gap = tally.lowestGap(true, project.shortOf::containsKey);
        return gap < 0 ? Integer.MAX_VALUE : gap + GAP_LAYERS;
    }

    /** None of this block is to be had, and he has too few on him for one. */
    private static boolean isShort(Activity.Context ctx, BuildProjects.Project project, BlockState wanted) {
        if (project.shortOf.isEmpty() || free(ctx)) return false;
        Item item = BuildItems.of(wanted);
        return project.shortOf.containsKey(item) && onHand(ctx, project, item) < BlueprintMaterials.itemsPerBlock(wanted);
    }

    /** Sends the order's markers back to this layer, unless they are not past it yet. */
    private static void goBack(BuildProjects.Project project, int phase, int layer) {
        int start = layer * project.sizeX * project.sizeZ;
        if (phase > project.phase || phase == project.phase && start >= project.cursor) return;
        project.phase = phase;
        project.cursor = start;
        project.back = -1;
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
        if (!toMake.isEmpty() && ProfessionSettings.of(ctx.npc(), BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.MAKE_MISSING)) {
            came.addAll(MakeBuildMaterialsActivity.makeable(ctx, project.villageId, project.orderedBy, toMake));
        }
        boolean freed = project.outOf && (InTheWay.freed(ctx.mgr(), project, tally, ctx.level())
                || project.shortOf.isEmpty() && project.askedCells().length == 0);
        if (came.isEmpty() && !freed) return false;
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
        for (Map.Entry<Item, ShortWhy> each : project.shortOf.entrySet()) {
            if (missing.size() == MOST_NAMED) break;
            int count = tally == null ? 0 : tally.missing(each.getKey()) - onHand(ctx, project, each.getKey());
            missing.add(new BuildStatus.Missing(each.getKey(), Math.max(1, count), each.getValue()));
        }
        return status.with(missing, project.shortOf.size() - missing.size(), InTheWay.asks(ctx.mgr(), project, ctx.level()));
    }

    private Result begin(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockPos pos,
                         BlockState wanted, BuildSite.Need need, long now) {
        ServerLevel level = ctx.level();
        InventoryManager pack = ctx.npc().getInventory();
        // Free Building: nothing dug up is kept and nothing is fetched.
        boolean free = free(ctx);
        if (need == BuildSite.Need.CLEAR) {
            PutOff why = InTheWay.dig(ctx.mgr(), project, level, pos);
            if (why != null) {
                // Left for last; what a player has to see to is on the order's line, with an outline on the spot.
                defer(ctx, project, why);
                return Result.WORKING;
            }
            if (!free && !pack.hasEmptySlot()) return bank(ctx, null);
        } else if (need == BuildSite.Need.PLACE && !free) {
            int each = BlueprintMaterials.itemsPerBlock(wanted);
            if (onHand(ctx, project, BuildItems.of(wanted)) < each) return fetch(ctx, project, blueprint, wanted, each, now);
        }
        boolean placing = need == BuildSite.Need.PLACE;
        if (cameTo != null) {
            // The walk ended near its spot: the last step onto it, before he looks what he can do from there.
            BlockPos spot = cameTo;
            if (WalkFeel.buildMoves && Math.abs(spot.getY() - ctx.npc().getY()) < 0.6
                    && spot.distToCenterSqr(ctx.npc().getX(), spot.getY() + 0.5, ctx.npc().getZ()) < 1.5 * 1.5
                    && poses.stepIn(ctx.npc(), spot)) {
                label(ctx, "build");
                return Result.WORKING;
            }
            cameTo = null;
        }
        BlockPos avoid = WalkFeel.buildApart ? partnerPos(ctx, project, now) : null;
        BlockPos feet = NavGraph.feetCell(ctx.npc());
        boolean far = WalkFeel.buildFar;
        // Near enough for one of his moves from here; by hand is better still, and he looks for that before he throws.
        boolean near = handy(feet, pos, placing) && (!far || reaches(feet, pos));
        if (WalkFeel.buildClose && !pos.equals(arrivedFor) && !pos.equals(noCloserFor)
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
        if (far && !near && !pos.equals(arrivedFor) && !pos.equals(noNearerFor)) {
            // His hands get at it from nowhere: the nearest spot that sees it, asked once a cell. When the walk there
            // fails he does it from where he is, if that is in reach.
            noNearerFor = pos;
            BlockPos spot = farSpot(ctx, project, blueprint, pos, need, avoid);
            if (spot == null && avoid != null && !inReach(ctx, pos)) spot = farSpot(ctx, project, blueprint, pos, need, null);
            if (spot != null) {
                steppingCloser = true;
                return walk(ctx, pos, spot, placing ? wanted : null);
            }
        }
        if (!inReach(ctx, pos)) {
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
        ownMove = false;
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
        timer = BLOCK_TICKS + (ownMove ? poses.extra() : 0);
        if (!ownMove) {
            if (placing) show(ctx, wanted.getBlock().asItem(), timer + 5);
            else startDig(ctx, level.getBlockState(pos));
        }
        doing(ctx, project, BuildStatus.of(BuildStatus.Kind.BUILDING));
        label(ctx, "build");
        if (ownMove) poses.holdWork(ctx.npc());
        else animate(ctx);
        return Result.WORKING;
    }

    /**
     * Somebody stands where the block goes. He looks at them for three seconds, an animal he sends off meanwhile; if
     * they are still there then, he goes on with another block and comes back to this one.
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
            for (Animal animal : InTheWay.animals(bodies)) InTheWay.nudge(level, animal, pos, tally, last);
        }
        if (last) {
            bodyAt = null;
            // Off it now: the cell comes up again on the next tick.
            if (!InTheWay.bodies(level, pos, wanted, ctx.npc()).isEmpty()) defer(ctx, project, PutOff.SOMEBODY);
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
        if (!holds(level, pos, wanted)) return PutOff.NO_HOLD;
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
        else show(ctx, tool, BLOCK_TICKS + 5);
        return ownMove = true;
    }

    /** The tool he throws, his until it is back in his hand; a pickaxe for what comes away by hand. */
    private void showThrown(Activity.Context ctx, BlockPos pos) {
        Item tool = digTool(ctx.level().getBlockState(pos));
        show(ctx, tool == null ? Items.IRON_PICKAXE : tool, BLOCK_TICKS + poses.extra() + poses.comeBackTicks() + 6);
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
        if (BuildSite.need(level, pos, wanted, project.phase) != planned) return;
        if (planned == BuildSite.Need.CLEAR) clear(ctx, project, tally, pos);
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
    }

    private void place(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally, BlockPos pos,
                       BlockPos local, BlockState wanted) {
        ServerLevel level = ctx.level();
        // Somebody came into the cell, or its hold went, while he swung: the cell comes up again, and begin() sees to it.
        if (!InTheWay.bodies(level, pos, wanted, ctx.npc()).isEmpty() || keptOut(level, project, blueprint, pos, wanted) != null) return;
        BlockPos partnerPos = BuildSite.partner(wanted, pos);
        BlockState partnerWanted = partnerPos == null ? null : BuildSite.wanted(blueprint, partnerPos.subtract(project.origin));
        if (partnerWanted != null && !partnerWanted.is(wanted.getBlock())) partnerWanted = null;
        if (!free(ctx)) {
            int left = BlueprintMaterials.itemsPerBlock(wanted);
            if (onHand(ctx, project, BuildItems.of(wanted)) < left) return; // fetched on the next look
            for (Item kind : BuildItems.all(wanted)) left -= take(ctx, kind, left);
            // The rest from the blocks players gave, the orderer's first.
            GivenBlocks given = GivenBlocks.get(level.getServer());
            for (Item kind : BuildItems.all(wanted)) left -= given.take(project.villageId, project.orderedBy, kind, left);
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
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
                sound.getPitch() * 0.8F);
        ctx.mgr().noteBlockChanged(pos);
        DiaryWork.count(ctx, "BUILT", 1);
        tally.placed(level, pos);
        advance(project);
        project.changedThisPass++;
        BuildProjects.get(level.getServer()).touched();
    }

    /** The block would stay where it is put: a torch has its wall, sand its ground. */
    private static boolean holds(ServerLevel level, BlockPos pos, BlockState wanted) {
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

    private Result fetch(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, BlockState wanted,
                         int each, long now) {
        Item item = BuildItems.of(wanted);
        int want = Math.max(1, lookahead(ctx, project, blueprint, item, now));
        int have = onHand(ctx, project, item);
        int amount = Math.min(BATCH_ITEMS, Math.max(1, want - have));
        int stored = BuildOrders.stored(ctx.mgr(), ctx.level(), item);
        if (have + stored < each) {
            // Checked before walking: half a double slab in hand and none in storage waits too.
            return make(ctx, project, item, each, amount, now);
        }
        // Dirt or a Grass Block, say: the one this block uses up first, of what storage has.
        Item kind = item;
        for (Item one : BuildItems.all(wanted)) {
            int there = BuildOrders.storedOf(ctx.mgr(), ctx.level(), one);
            if (there <= 0) continue;
            kind = one;
            stored = there;
            break;
        }
        // Asked with a village-owned sample: the pack has no room at all for an unbound block.
        ItemStack sample = new ItemStack(kind);
        VillageTokenBinding.bind(sample, ctx.mgr());
        if (ctx.npc().getInventory().capacityFor(sample) <= 0) return bank(ctx, item);
        fetching = item;
        fetchingEach = each;
        trip(ctx, FetchFromStorageActivity.forItem(new ItemStack(kind), Math.min(amount, stored), "fetch_build"));
        doing(ctx, project, BuildStatus.fetching(kind));
        label(ctx, "fetch_build");
        return Result.WORKING;
    }

    /**
     * None on hand and none in storage: with "Make Missing Blocks" on, makes {@code amount} at a
     * storage room's stonecutter or table, from a player's given blocks first (the orderer's),
     * then from the village's goods. Otherwise he goes on without it, and the order says why it can't be made.
     */
    private Result make(Activity.Context ctx, BuildProjects.Project project, Item item, int each, int amount,
                        long now) {
        if (!ProfessionSettings.of(ctx.npc(), BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.MAKE_MISSING)) {
            return ranOut(ctx, project, item, ShortWhy.NONE, false);
        }
        Claim other = partner(ctx, project, now);
        if (other != null && MAKING.get(other.villager()) == item) {
            // The other Builder is making these right now: look again soon instead of making them twice.
            pauseUntil = now + PAUSE_TICKS;
            emptyHand(ctx);
            if (!poses.finish(ctx.npc(), false)) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
            return Result.WORKING;
        }
        for (UUID giver : GivenBlocks.get(ctx.level().getServer()).givers(project.villageId, project.orderedBy)) {
            MaterialPlanner.Plan plan = MakeBuildMaterialsActivity.givenPlan(ctx, giver, item, amount);
            if (plan.any()) return startMaking(ctx, project, plan, giver, item, each);
        }
        MaterialPlanner.Plan plan = MakeBuildMaterialsActivity.villagePlan(ctx, item, amount);
        if (plan.any()) return startMaking(ctx, project, plan, null, item, each);
        if (plan.why() == MaterialPlanner.Why.PACK_FULL && !madeRoom && DepositActivity.countDepositable(ctx) > 0) {
            // Once: a full pack goes to storage, then it plans again.
            madeRoom = true;
            return bank(ctx, null);
        }
        madeRoom = false;
        return ranOut(ctx, project, item, ShortWhy.of(plan.why()), false);
    }

    private Result startMaking(Activity.Context ctx, BuildProjects.Project project, MaterialPlanner.Plan plan,
                               @Nullable UUID giver, Item item, int each) {
        madeRoom = false;
        making = item;
        MAKING.put(ctx.npc().getUUID(), item);
        fetchingEach = each;
        emptyHand(ctx);
        MakeBuildMaterialsActivity make = new MakeBuildMaterialsActivity(plan, giver);
        trip(ctx, make);
        doing(ctx, project, make.status());
        label(ctx, "build_make");
        return Result.WORKING;
    }

    /**
     * How many of this item the next cells of this phase still need, from this Builder's end. With the
     * other end held too, only its own half of the layer, so the two don't fetch for the same cells.
     */
    private int lookahead(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, Item item,
                          long now) {
        boolean pair = partner(ctx, project, now) != null;
        int middle = (project.cursor + project.back) / 2, count = 0;
        if (end == End.FRONT) {
            int last = pair ? middle : Math.min(BuildSite.cells(blueprint), project.cursor + LOOKAHEAD_CELLS) - 1;
            for (int i = project.cursor; i <= last; i++) count += needs(ctx, project, blueprint, item, i);
        } else {
            // The back stays on the cursor's layer (settled before every look), so this never leaves it.
            int last = pair ? middle + 1 : Math.max(project.cursor, project.back - LOOKAHEAD_CELLS + 1);
            for (int i = project.back; i >= last; i--) count += needs(ctx, project, blueprint, item, i);
        }
        return count;
    }

    /** Items of {@code item} cell {@code index} of this phase still needs. */
    private static int needs(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, Item item,
                             int index) {
        if (BuildSite.doneFromBack(blueprint, project, index)) return 0;
        SiteTally tally = SiteTally.known(project);
        int cell = BuildSite.cell(blueprint, project.phase, index);
        if (tally != null && !tally.visits(cell)) return 0;
        BlockPos local = BuildSite.local(blueprint, project.phase, index);
        BlockState wanted = BuildSite.wanted(blueprint, local);
        if (wanted == null || BuildItems.of(wanted) != item) return 0;
        // Never asks the world for ground that is not loaded: that would load it on the spot.
        if (!ctx.level().hasChunkAt(project.origin.offset(local))) return 0;
        BuildSite.Need need = BuildSite.need(ctx.level(), project.origin.offset(local), wanted, project.phase);
        if (need == BuildSite.Need.CLEAR && tally != null && tally.theirs(cell)) return 0;
        return need == BuildSite.Need.NOTHING || need == BuildSite.Need.TURN ? 0 : BlueprintMaterials.itemsPerBlock(wanted);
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
                wait(ctx, project, ctx.level().getGameTime(), BuildStatus.of(BuildStatus.Kind.FULL));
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

    /** This layer's stand spots, gathered again for another layer, phase, order or map, or when its tiles changed. */
    private StandSpots standSpots(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint,
                                  NavGraph graph, BlockPos pos) {
        long now = ctx.level().getGameTime();
        if (standSpots == null || !standSpots.fits(project, pos.getY(), graph, now))
            standSpots = StandSpots.gather(project, blueprint, graph, pos.getY(), now);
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
        private final NavGraph graph;
        /** The map's {@link NavGraph#tilesVersion} and the game time when they were gathered. */
        private final long tiles, at;
        private final Map<Long, List<BlockPos>> byTile = new HashMap<>();

        private StandSpots(UUID project, int phase, int y, NavGraph graph, long at) {
            this.tiles = graph.tilesVersion();
            this.project = project;
            this.phase = phase;
            this.y = y;
            this.graph = graph;
            this.at = at;
        }

        static StandSpots gather(BuildProjects.Project project, Blueprint blueprint, NavGraph graph, int y, long now) {
            StandSpots spots = new StandSpots(project.id, project.phase, y, graph, now);
            int sx = blueprint.sizeX(), sz = blueprint.sizeZ();
            BlockPos middle = new BlockPos(project.origin.getX() + sx / 2, y, project.origin.getZ() + sz / 2);
            int radius = (Math.max(sx, sz) + 1) / 2 + FAR + 1;
            graph.forEachNodeInBox(middle, radius, FAR + 2, node -> {
                if (!node.isRoutable()) return;
                BlockPos feet = node.feetPos();
                if (filled(project, blueprint, feet) || filled(project, blueprint, feet.above())) return;
                spots.byTile.computeIfAbsent(tileKey(feet.getX(), feet.getZ()), k -> new ArrayList<>()).add(feet);
            });
            return spots;
        }

        boolean fits(BuildProjects.Project project, int y, NavGraph graph, long now) {
            return this.project.equals(project.id) && phase == project.phase && this.y == y && this.graph == graph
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
            if (filled(project, blueprint, feet) || filled(project, blueprint, feet.above())) return false;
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
            if (filled(project, blueprint, feet) || filled(project, blueprint, feet.above())) continue;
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
            if (ctx.level().hasChunkAt(at)
                    && BuildSite.need(ctx.level(), at, BuildSite.wanted(blueprint, local), project.phase) == need) next.add(at);
        }
        return next;
    }

    private static boolean reaches(BlockPos feet, BlockPos pos) {
        return eyesToSq(feet, pos) <= REACH_SQ;
    }

    private static double eyesToSq(BlockPos feet, BlockPos pos) {
        return new Vec3(feet.getX() + 0.5, feet.getY() + 1.6, feet.getZ() + 0.5).distanceToSqr(Vec3.atCenterOf(pos));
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

    /** Done with the marker's cell: on to the next one. */
    private void advance(BuildProjects.Project project) {
        boolean elsewhere = sentElsewhere(project);
        begunPhase = -1;
        if (elsewhere) return;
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
        projectId = null;
        end = End.FRONT;
        working = -1;
        begunPhase = -1;
        pauseUntil = 0;
        standSpots = null;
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
        if (partner(ctx, project, ctx.level().getGameTime()) != null) status = BuildStatus.of(BuildStatus.Kind.PAIR);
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
        }
        advance(project);
        working(ctx, -1);
        // On the next pass he looks for a spot again: by then there may be a floor to stand on.
        noCloserFor = null;
        noNearerFor = null;
        BuildProjects.get(ctx.level().getServer()).touched();
    }

    private void status(Activity.Context ctx, BuildProjects.Project project, BuildStatus status) {
        if (status.equals(project.status)) return;
        project.status = status;
        BuildProjects.get(ctx.level().getServer()).touched();
        diary(ctx, "BUILDER " + project.name + ": " + status.text());
        BuildOrders.changed(ctx.level().getServer(), project.villageId);
        SiteTally tally = SiteTally.known(project);
        if (tally != null) tally.sentNow();
    }

    /** All of it stands, or all that he could do: the order goes to the desk's finished ones, with the cells he left out. */
    private Result finish(Activity.Context ctx, BuildProjects.Project project, Blueprint blueprint, SiteTally tally) {
        MinecraftServer server = ctx.level().getServer();
        BuildProjects projects = BuildProjects.get(server);
        if (partner(ctx, project, ctx.level().getGameTime()) != null) FINISHED_WITH_PARTNER.add(project.id);
        ServerPlayer orderer = project.orderedBy == null ? null : server.getPlayerList().getPlayer(project.orderedBy);
        projects.finish(project, tally.wrong(), project.orderedBy == null || orderer != null);
        boolean whole = project.missed.length == 0;
        PLANS_READ.values().removeIf(read -> read.project().equals(project.id));
        if (!projects.fileUsed(project.fileHash)) ProjectBlueprints.forget(project.fileHash);
        release(ctx);
        emptyHand(ctx);
        ctx.mgr().updateMapNow();
        String message = BuildOrders.finishedMessage(project, false);
        diary(ctx, "BUILDER " + message);
        DynamicVillages.LOGGER.info("[Builder] {} at {}", message, project.origin.toShortString());
        if (orderer != null) orderer.displayClientMessage(Component.literal(message), false);
        ctx.level().playSound(null, ctx.npc().getX(), ctx.npc().getY(), ctx.npc().getZ(),
                whole ? SoundEvents.VILLAGER_CELEBRATE : SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
        BuildOrders.changed(server, project.villageId);
        if (whole) DiaryWork.count(ctx, "RAISED", 1);
        // All of it stands: he takes a step back and looks at it, before anything else (poses go first in tick).
        Vec3 middle = middle(project, blueprint);
        double far = LOOK_BACK_BLOCKS + Math.max(blueprint.sizeX(), blueprint.sizeZ()) / 2.0;
        if (WalkFeel.buildMoves && whole
                && ctx.npc().position().multiply(1, 0, 1).distanceToSqr(middle.multiply(1, 0, 1)) < far * far) {
            poses.moment(ctx.npc(), VillagerAnimationState.BUILDER_PROUD, middle);
        }
        // Leftovers, dug-up blocks too, go to storage; with nothing to bank, no walk.
        if (DepositActivity.countDepositable(ctx) > 0) {
            trip(ctx, new DepositActivity());
            finishing = true;
            label(ctx, "build_deposit");
            return Result.WORKING;
        }
        return Result.NOTHING;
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
     * the tool comes down just before the block breaks at {@link #BLOCK_TICKS}, with that block's
     * tool shown in hand. Played as a plain hold of MINE it never reached the blow: the 1 s block
     * cut it off with the arms still going up.
     */
    private static void startDig(Activity.Context ctx, BlockState state) {
        Item tool = digTool(state);
        if (tool == null) emptyHand(ctx);
        else show(ctx, tool, BLOCK_TICKS + 5);
        ctx.npc().startWorkAnimation(VillagerAnimationState.MINE, DIG_CLIP_SPEED);
    }

    /** The tool a block is dug with, for show only; null for what comes away by hand (plants, leaves, glass). */
    @Nullable
    private static Item digTool(BlockState state) {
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
