package com.alex.test.village.villagers.sculptor.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity.Context;
import com.alex.test.village.brain.Activity.Status;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemCarving;
import com.alex.test.village.golem.GolemCount;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemPart;
import com.alex.test.village.golem.GolemRecord;
import com.alex.test.village.golem.GolemStatue;
import com.alex.test.village.golem.GolemStatues;
import com.alex.test.village.golem.MendPlace;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.workshop.GolemWorkshops;
import com.alex.test.village.villagers.sculptor.SculptorSkill;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Making one golem: he fetches a block, carries it over, sets it down, carves it and goes for the next. The statue
 * remembers how far it is ({@link GolemCarving}), he himself remembers nothing: whenever he is called away, the next
 * session goes on from what stands there. The item is used up in the same tick the block stands in the world.
 */
final class GolemMaking {

    private enum Step { NEXT, FETCH, WALK, STEP_IN, SET, CARVE, PROUD }

    /** How often the carving is written down and paid. */
    private static final int SAVE_EVERY = 100;
    /** Somebody stands where the block goes: he waits this long with it, then leaves it for later. */
    private static final int WAITS_FOR_ROOM = 200;
    private static final int WAITS_POLITELY = 20;
    private static final double EASES = 0.06;
    /** Its lines are carved already, they only need to be found again. */
    private static final float REBUILDS_FASTER = 3f;
    private static final int STEP_IN_TICKS = 25;
    private static final double NEAR = 0.15, SHUFFLE = 0.06;
    private static final float TURN = 30f;

    /** What {@link #begin} found: work, or what is missing for it (NONE when there is simply nothing to make). */
    record Plan(@Nullable GolemMaking making, WorkReason missing) {
        static final Plan NOTHING = new Plan(null, WorkReason.NONE);
    }

    private final GolemKind kind;
    private final BlockPos base;
    private final Direction front;
    private final SculptorMoves moves = new SculptorMoves();

    private Step step = Step.NEXT;
    @Nullable private FetchFromStorageActivity fetch;
    @Nullable private MoveActivity move;
    @Nullable private UUID statue;
    private GolemPart part = GolemPart.LEGS;
    private boolean setting;
    @Nullable private BlockPos stand;
    @Nullable private SculptorMoves.Move carving;
    private int timer, waited, sinceSaved;
    private float shaped;
    private boolean outOfReach;
    /** He could not get to the carved pumpkins, so he carves one the Farmer grew. */
    private boolean takesPlainPumpkin;

    /** The fallen golem this one is made from again, or null for a new one. */
    @Nullable private final UUID core;

    private GolemMaking(GolemKind kind, BlockPos base, Direction front, @Nullable UUID core) {
        this.kind = kind;
        this.base = base;
        this.front = front;
        this.core = core;
    }

    // =========================================================================
    // What there is to make
    // =========================================================================

    /**
     * A statue that is not done yet, his own on the plinth first, then the nearest one a player built; else a new golem.
     *
     * @param mostOwn how many golems of each kind the player wants him to make, below 0 for none: then he only carves what stands complete; statues players built are above that, up to his level
     * @param skip    legs of the statues he could not work at a moment ago
     */
    static Plan begin(Context ctx, GolemWorkshopBuilding workshop, ToIntFunction<GolemKind> mostOwn, Set<BlockPos> skip) {
        ServerLevel level = ctx.level();
        BlockPos plinth = workshop.plinth();
        if (plinth == null) return Plan.NOTHING;
        int canLookAfter = SculptorBalance.golemLimit(ctx.brain().sculptorSkillLevel());
        Map<GolemKind, Integer> living = new EnumMap<>(GolemKind.class);
        for (GolemKind kind : GolemKind.values()) living.put(kind, GolemCount.living(level, ctx.mgr(), kind));
        GolemBook book = GolemBook.get(level.getServer());
        List<GolemStatue> statues = new ArrayList<>(book.statues(ctx.mgr().getVillageId()));
        // The old one from the ground comes on top of what he can look after, as long as he is to make golems at all.
        GolemRecord ancient = mostOwn.applyAsInt(GolemKind.IRON) < 0 ? null : book.ancientToMake(ctx.mgr().getVillageId());
        if (ancient == null && living.values().stream().allMatch(n -> n >= canLookAfter) && statues.stream().noneMatch(book::isAncient)) return Plan.NOTHING;
        // Begun before golems were only built in a workshop, or its workshop is gone: nobody carves on those, and they hold up no new one.
        statues.removeIf(s -> !s.isReady() && !GolemWorkshops.isInOne(ctx.mgr(), s.base()));
        BlockPos feet = ctx.npc().blockPosition();
        statues.sort(Comparator.comparingDouble(s -> onPlinth(s, plinth) ? -1 : s.base().distSqr(feet)));
        WorkReason missing = WorkReason.NONE;
        for (GolemStatue statue : statues) {
            if (statue.isReady() || living.get(statue.kind()) >= canLookAfter && !book.isAncient(statue) || skip.contains(statue.base()) || !statue.dimension().equals(level.dimension())
                    || !statue.isLoaded(level) || ctx.mgr().getClaims().isClaimedByOther(statue.base(), ctx.model().npcId)) continue;
            if (!statue.finished()) statue = GolemStatues.turn(level, statue, frontOfRest(level, ctx.mgr().getGraph(), statue.kind(), statue.base(), statue.front()));
            if (mostOwn.applyAsInt(statue.kind()) < 0 && !statue.finished()) continue;
            WorkReason lacks = lacks(ctx, statue);
            if (lacks == WorkReason.NONE) return claimed(ctx, new GolemMaking(statue.kind(), statue.base(), statue.front(), statue.core()));
            if (missing == WorkReason.NONE) missing = lacks;
        }
        if (missing != WorkReason.NONE) return new Plan(null, missing);

        int begun = 0;
        // The other Sculptors' new ones that have no block yet, and a hurt golem on its way to sit there.
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof GolemWorkshopBuilding other && other != workshop && other.plinth() != null
                    && ctx.mgr().getClaims().isClaimedByOther(other.plinth(), ctx.model().npcId)
                    && statues.stream().noneMatch(s -> onPlinth(s, other.plinth()))) begun++;
        }
        if (MendPlace.isSeatNear(level, plinth)) return Plan.NOTHING;
        if (skip.contains(plinth) || GolemFitting.isWantedAt(ctx.mgr().getVillageId(), plinth)) return Plan.NOTHING;
        for (GolemStatue statue : statues) if (onPlinth(statue, plinth)) return Plan.NOTHING;
        // The kind most is missing of first, iron when it is the same; what he has nothing for does not hold up the other.
        Map<GolemKind, Integer> open = new EnumMap<>(GolemKind.class);
        for (GolemKind kind : GolemKind.values()) {
            int have = living.get(kind) + begun;
            for (GolemStatue statue : statues) if (statue.kind() == kind && !book.isAncient(statue)) have++;
            open.put(kind, Math.min(mostOwn.applyAsInt(kind), canLookAfter) - have);
        }
        List<GolemKind> order = new ArrayList<>(List.of(GolemKind.values()));
        order.removeIf(kind -> open.get(kind) <= 0);
        if (order.isEmpty() && ancient == null) return Plan.NOTHING;
        if (!GolemStatues.canLeave(level, workshop)) return new Plan(null, WorkReason.GOLEM_NO_WAY_OUT);
        order.sort(Comparator.comparingInt(kind -> -open.get(kind)));
        // The old one first; what it lacks after a fall does not hold up the others.
        if (ancient != null) order.add(0, null);
        Direction wanted = frontFor(ctx.mgr().getGraph(), workshop, plinth);
        for (GolemKind next : order) {
            GolemKind kind = next == null ? GolemKind.IRON : next;
            // One that fell comes back before a new one is made.
            GolemRecord fallen = next == null ? ancient : fallen(level, ctx, kind);
            Direction front = frontOfRest(level, ctx.mgr().getGraph(), kind, plinth, wanted);
            // A statue that lost a block is forgotten, but the rest of it still stands there and is built on.
            GolemStatues.Ground ground = GolemStatues.groundFor(level, kind, plinth, front);
            WorkReason lacks = ground.inTheWay() ? WorkReason.GOLEM_PLINTH_TAKEN
                    // On its legs the pieces it has left are its own again (takeUp).
                    : fallen != null && (fallen.hasAllPieces() || GolemStatue.fits(level, kind, plinth, kind.parts.get(0))) ? lacksForRebuild(ctx, fallen, plinth, front)
                    : ground.begun() ? SculptorSupplies.missingForRest(kind, ground.blocks(), ground.head(), ctx.mgr(), level, ctx.npc())
                    : SculptorSupplies.missingForGolem(kind, ctx.mgr(), level, ctx.npc());
            if (lacks == WorkReason.NONE) return claimed(ctx, new GolemMaking(kind, plinth, front, fallen == null ? null : fallen.golem()));
            // Half an iron statue is in the way of a snow golem: what the iron one lacks is what to say.
            if (missing == WorkReason.NONE || missing == WorkReason.GOLEM_PLINTH_TAKEN && ground.begun()) missing = lacks;
        }
        return new Plan(null, missing);
    }

    /** New blocks it takes to put this one together again. All of the old golem lay in the ground, so the first time none. */
    private static int newBlocks(Context ctx, GolemRecord fallen) {
        return fallen.isUnearthed() ? 0 : SculptorBalance.rebuildBlocks(fallen.kind(), ctx.brain().sculptorSkillLevel());
    }

    private static WorkReason lacksForRebuild(Context ctx, GolemRecord fallen, BlockPos base, Direction front) {
        GolemKind kind = fallen.kind();
        int blocks = 0;
        // Those that stand there already are not needed again.
        for (GolemPart part : kind.parts.subList(0, Math.min(newBlocks(ctx, fallen), kind.parts.size())))
            if (!GolemStatue.fits(ctx.level(), kind, at(base, front, part), part)) blocks++;
        if (blocks == 0) return WorkReason.NONE;
        if (kind == GolemKind.SNOW) return SculptorSupplies.snowToUse(ctx.mgr(), ctx.level(), ctx.npc()) < blocks ? SculptorSupplies.noSnow(ctx.mgr(), ctx.level()) : WorkReason.NONE;
        if (kind == GolemKind.COPPER) return SculptorSupplies.copperToUse(ctx.mgr(), ctx.level(), ctx.npc()) < blocks * SculptorSupplies.INGOTS_PER_BLOCK ? WorkReason.NEEDS_COPPER : WorkReason.NONE;
        return SculptorSupplies.ironToUse(ctx.mgr(), ctx.level(), ctx.npc()) < blocks * SculptorSupplies.INGOTS_PER_BLOCK ? WorkReason.NEEDS_IRON : WorkReason.NONE;
    }

    /** A golem of ours that fell and that no statue is being made of, or null. The old one has its own turn. */
    @Nullable
    private static GolemRecord fallen(ServerLevel level, Context ctx, GolemKind kind) {
        GolemBook book = GolemBook.get(level.getServer());
        for (GolemRecord record : book.records(ctx.mgr().getVillageId())) {
            // Also a statue he no longer works on: a second one of the same golem is refused.
            if (record.kind() == kind && !record.isAncient() && record.state() == GolemRecord.State.CORE && !book.isBeingMade(record.golem())) return record;
        }
        return null;
    }

    /** Whether this block of the statue is one of the fallen golem's own pieces and costs nothing. */
    private static boolean isPiece(Context ctx, GolemKind kind, @Nullable UUID core, @Nullable UUID statue, GolemPart part) {
        if (core == null) return false;
        GolemRecord fallen = GolemBook.get(ctx.level().getServer()).record(ctx.mgr().getVillageId(), core);
        return fallen != null && kind.index(part) >= newBlocks(ctx, fallen) && fallen.hasPiece(statue, part);
    }

    private boolean isPiece(Context ctx) {
        return isPiece(ctx, kind, core, statue, part);
    }

    private static Plan claimed(Context ctx, GolemMaking making) {
        return ctx.mgr().getClaims().claim(making.base, ctx.model().npcId) ? new Plan(making, WorkReason.NONE) : Plan.NOTHING;
    }

    private static boolean onPlinth(GolemStatue statue, BlockPos plinth) {
        for (BlockPos pos : statue.blocks()) {
            if (Math.abs(pos.getX() - plinth.getX()) <= 1 && Math.abs(pos.getZ() - plinth.getZ()) <= 1
                    && pos.getY() >= plinth.getY() && pos.getY() <= plinth.getY() + 2) return true;
        }
        return false;
    }

    /** What a statue needs before he can go on with it: only its next block, not a whole golem's worth. */
    private static WorkReason lacks(Context ctx, GolemStatue statue) {
        GolemPart next = GolemStatues.nextPart(ctx.level(), statue.kind(), statue.base(), statue.front());
        int blocks = next == null ? statue.kind().parts.size() : statue.kind().index(next);
        if (GolemCarving.next(statue.kind(), blocks, statue.shaped()) != GolemCarving.Next.SET_BLOCK) return WorkReason.NONE;
        if (isPiece(ctx, statue.kind(), statue.core(), statue.id(), next)) return WorkReason.NONE;
        return SculptorSupplies.missingFor(statue.kind(), next, ctx.mgr(), ctx.level(), ctx.npc());
    }

    /**
     * The way a new golem looks: toward whoever comes in, if there is room in front of it for the one who wakes it (two
     * steps off), else any side that has the room.
     */
    private static Direction frontFor(NavGraph graph, GolemWorkshopBuilding workshop, BlockPos plinth) {
        Direction in = workshop.getInteriorDirection();
        Direction wanted = workshop.isYard() ? in : in.getOpposite();
        for (Direction side : new Direction[]{wanted, wanted.getOpposite(), wanted.getClockWise(), wanted.getCounterClockWise()}) {
            if (usable(graph, plinth.relative(side)) && usable(graph, plinth.relative(side, 2))) return side;
        }
        return wanted;
    }

    /**
     * The rest of a statue keeps its way: with an iron arm that stands crosswise he would give it two more, and a pumpkin that is on already shows where
     * the face is. Asked again with its own answer it says the same.
     */
    private static Direction frontOfRest(ServerLevel level, NavGraph graph, GolemKind kind, BlockPos base, Direction wanted) {
        if (!bodyStands(level, kind, base)) return wanted;
        Direction side = wanted.getClockWise();
        boolean along = kind == GolemKind.IRON && armStands(level, base, wanted), across = kind == GolemKind.IRON && armStands(level, base, side);
        BlockPos head = base.above(kind.head().up);
        if (GolemStatue.fits(level, kind, head, kind.head())) {
            Direction face = level.getBlockState(head).getValue(net.minecraft.world.level.block.CarvedPumpkinBlock.FACING);
            boolean onAxis = !along && !across || face.getAxis() == (along ? wanted : side).getAxis();
            if (onAxis && hasRoomBefore(graph, base, face)) return face;
        }
        if (along || !across) return wanted;
        return hasRoomBefore(graph, base, side) || !hasRoomBefore(graph, base, side.getOpposite()) ? side : side.getOpposite();
    }

    private static boolean hasRoomBefore(NavGraph graph, BlockPos base, Direction front) {
        return usable(graph, base.relative(front)) && usable(graph, base.relative(front, 2));
    }

    /** One of the blocks in the middle, under the head. */
    private static boolean bodyStands(ServerLevel level, GolemKind kind, BlockPos base) {
        for (GolemPart part : kind.parts) if (!part.isHead() && part.right == 0 && GolemStatue.fits(level, kind, base.above(part.up), part)) return true;
        return false;
    }

    private static boolean armStands(ServerLevel level, BlockPos base, Direction front) {
        return GolemStatue.fits(level, GolemKind.IRON, at(base, front, GolemPart.RIGHT_ARM), GolemPart.RIGHT_ARM)
                || GolemStatue.fits(level, GolemKind.IRON, at(base, front, GolemPart.LEFT_ARM), GolemPart.LEFT_ARM);
    }

    private static BlockPos at(BlockPos base, Direction front, GolemPart part) {
        int x = front.getStepX(), z = front.getStepZ();
        return base.offset(part.x(x, z), part.up, part.z(x, z));
    }

    /** Whether the legs or the body of a statue stand on this workshop's plinth, remembered or not. */
    static boolean isBegunIn(ServerLevel level, GolemWorkshopBuilding workshop) {
        BlockPos plinth = workshop.plinth();
        if (plinth == null || !level.isLoaded(plinth)) return false;
        for (GolemKind kind : GolemKind.values()) if (bodyStands(level, kind, plinth)) return true;
        return false;
    }

    // =========================================================================
    // One tick
    // =========================================================================

    /** DONE when the statue is ready for the magic or gone, FAILED when he cannot go on here for now. */
    Status tick(Context ctx) {
        return switch (step) {
            case NEXT -> next(ctx);
            case FETCH -> fetch(ctx);
            case WALK -> walk(ctx);
            case STEP_IN -> stepIn(ctx);
            case SET -> set(ctx);
            case CARVE -> carve(ctx);
            case PROUD -> {
                hold(ctx.npc());
                yield ++timer < SculptorMoves.proud().ticks() ? Status.RUNNING : Status.DONE;
            }
        };
    }

    private Status next(Context ctx) {
        ServerLevel level = ctx.level();
        GolemStatue here = GolemBook.get(level.getServer()).statueAt(level, base);
        // Somebody took it apart under his hands.
        if (here == null && statue != null) return Status.DONE;
        // A player has built on meanwhile, the other way round: he thinks it over from the start.
        if (here != null && here.base().equals(base) && here.front() != front) return Status.DONE;
        boolean legs = GolemStatue.fits(level, kind, base, kind.parts.get(0));
        if (here == null && legs && frontOfRest(level, ctx.mgr().getGraph(), kind, base, front) != front) return Status.DONE;
        if (here == null && legs) {
            here = GolemStatues.takeUp(level, ctx.mgr(), kind, base, front, ctx.model().npcId, core);
            if (here == null) {
                outOfReach = true;
                return Status.FAILED;
            }
        }
        if (here != null) statue = here.id();
        shaped = here == null ? 0 : here.shaped();
        GolemPart missing = GolemStatues.nextPart(level, kind, base, front);
        int blocks = missing == null ? kind.parts.size() : kind.index(missing);
        switch (GolemCarving.next(kind, blocks, (int) shaped)) {
            case READY -> {
                // Somebody else may have put the last block on without Minecraft asking for a golem.
                if (here != null) GolemStatues.noteWhole(level, here);
                return Status.DONE;
            }
            case CARVE -> {
                part = GolemCarving.at(kind, (int) shaped);
                setting = false;
            }
            case SET_BLOCK -> {
                part = missing;
                setting = true;
                if (!isPiece(ctx) && !carries(ctx.npc(), part)) return beginFetch(ctx);
                if (part.isHead() && !isPiece(ctx) && SculptorSupplies.headCarried(ctx.npc()) == Items.PUMPKIN)
                    ctx.level().playSound(null, ctx.npc().blockPosition(), SoundEvents.PUMPKIN_CARVE, SoundSource.NEUTRAL, 0.8f, 1f);
                // Drawn in his arms while he walks over with it.
                ctx.npc().setBuildLoad(blockOf(part), pos());
            }
        }
        return walkTo(ctx);
    }

    private Status beginFetch(Context ctx) {
        if (SculptorSupplies.missingFor(kind, part, ctx.mgr(), ctx.level(), ctx.npc()) != WorkReason.NONE) return Status.FAILED;
        Item item = part.isHead()
                ? !takesPlainPumpkin && SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.CARVED_PUMPKIN) > 0 ? Items.CARVED_PUMPKIN : Items.PUMPKIN
                : kind == GolemKind.SNOW ? Items.SNOW_BLOCK
                : kind == GolemKind.COPPER ? SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.COPPER_BLOCK) > 0 ? Items.COPPER_BLOCK : Items.COPPER_INGOT
                : SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.IRON_BLOCK) > 0
                        && SculptorSupplies.ironInStorage(ctx.mgr(), ctx.level(), ctx.npc()) >= SculptorSupplies.INGOTS_PER_BLOCK ? Items.IRON_BLOCK : Items.IRON_INGOT;
        int amount = item != Items.IRON_INGOT && item != Items.COPPER_INGOT ? 1
                : SculptorSupplies.INGOTS_PER_BLOCK - SculptorSupplies.carried(ctx.npc(), item);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        fetch = FetchFromStorageActivity.forItem(new ItemStack(item), amount, "fetch_golem_block");
        step = Step.FETCH;
        return Status.RUNNING;
    }

    private Status fetch(Context ctx) {
        Status status = fetch.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        fetch.stop(ctx);
        fetch = null;
        if (status == Status.FAILED) {
            if (part.isHead() && !takesPlainPumpkin && SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.PUMPKIN) > 0) {
                takesPlainPumpkin = true;
                step = Step.NEXT;
                return Status.RUNNING;
            }
            outOfReach = true;
            return Status.FAILED;
        }
        // Ingots can lie in more than one chest: next() sends him again for the rest.
        step = Step.NEXT;
        return Status.RUNNING;
    }

    private Status walkTo(Context ctx) {
        BlockPos spot = standFor(ctx);
        if (spot == null) {
            outOfReach = true;
            diary(ctx, "SCULPT no place to stand at the statue " + base.toShortString());
            return Status.FAILED;
        }
        boolean there = spot.equals(stand) && NavGraph.feetCell(ctx.npc()).equals(spot);
        stand = spot;
        timer = 0;
        if (there) {
            step = Step.STEP_IN;
            return Status.RUNNING;
        }
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        move = new MoveActivity(spot, VillagerModel.WALK_SPEED, true, true);
        step = Step.WALK;
        return Status.RUNNING;
    }

    /** One block in front of the block he works on, or behind it when something is in the way there. */
    @Nullable
    private BlockPos standFor(Context ctx) {
        NavGraph graph = ctx.mgr().getGraph();
        BlockPos under = pos().atY(base.getY()), taken = null;
        for (Direction side : new Direction[]{front, front.getOpposite()}) {
            BlockPos tile = under.relative(side);
            if (!usable(graph, tile)) continue;
            // Somebody lends him a hand there (GolemHelping): the other side, if there is one.
            if (com.alex.test.village.brain.StandClaims.isFreeFor(ctx.level(), tile, ctx.npc().getUUID())) return tile;
            if (taken == null) taken = tile;
        }
        return taken;
    }

    private static boolean usable(NavGraph graph, BlockPos tile) {
        return BuildingAccess.isUsableNode(graph.nodeAt(tile.getX(), tile.getY(), tile.getZ()));
    }

    private Status walk(Context ctx) {
        Status status = move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        move.stop(ctx);
        move = null;
        if (status == Status.FAILED) return unreachable(ctx);
        ctx.model().stopMoving();
        timer = 0;
        step = Step.STEP_IN;
        return Status.RUNNING;
    }

    private Status unreachable(Context ctx) {
        outOfReach = true;
        diary(ctx, "SCULPT could not reach the statue " + base.toShortString());
        return Status.FAILED;
    }

    /** The last bit onto the middle of the tile: his hands only meet the block from there. */
    private Status stepIn(Context ctx) {
        NpcEntity npc = ctx.npc();
        double dx = stand.getX() + 0.5 - npc.getX(), dz = stand.getZ() + 0.5 - npc.getZ(), off = dx * dx + dz * dz;
        if (off > NEAR * NEAR && ++timer <= STEP_IN_TICKS) {
            npc.getMoveControl().setWantedPosition(stand.getX() + 0.5, npc.getY(), stand.getZ() + 0.5, 0.45);
            return Status.RUNNING;
        }
        if (off > 0.5) return unreachable(ctx);
        npc.getNavigation().stop();
        timer = waited = 0;
        if (setting) {
            npc.startWorkAnimation(SculptorMoves.setting(height()).state(), 1f);
            step = Step.SET;
        } else {
            carving = null;
            step = Step.CARVE;
        }
        return Status.RUNNING;
    }

    private Status set(Context ctx) {
        NpcEntity npc = ctx.npc();
        hold(npc);
        SculptorMoves.Setting how = SculptorMoves.setting(height());
        if (timer == how.lands()) {
            // The pack may have changed since he set out: no block without the material for it.
            boolean piece = isPiece(ctx);
            if (!piece && !carries(npc, part)) {
                npc.setBuildLoad(null, null);
                step = Step.NEXT;
                return Status.RUNNING;
            }
            BlockPos at = pos();
            GolemStatues.Built built = GolemStatues.buildBlock(ctx.level(), ctx.mgr(), kind, base, front, ctx.model().npcId, statue, part, core, piece);
            if (built == GolemStatues.Built.CHANGED) {
                npc.setBuildLoad(null, null);
                if (statue == null) return Status.DONE;               // not begun yet: he thinks it over from the start
                step = Step.NEXT;
                return Status.RUNNING;
            }
            if (built == GolemStatues.Built.BLOCKED) {
                if (waited > WAITS_POLITELY) moveAside(ctx.level(), at, npc);
                if (++waited <= WAITS_FOR_ROOM) return Status.RUNNING;
                diary(ctx, "SCULPT no room for the block at " + at.toShortString() + ", in the way: "
                        + ctx.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(at)));
                outOfReach = true;
                return Status.FAILED;
            }
            if (built != GolemStatues.Built.WHOLE_BEFORE) {
                if (!piece) {
                    spend(npc, part);
                    GolemBook book = GolemBook.get(ctx.level().getServer());
                    GolemStatue set = book.statueAt(ctx.level(), base);
                    if (set != null) book.paid(set.id(), part, npc);
                }
                BlockState block = blockOf(part);
                ctx.level().playSound(null, at, block.getSoundType(ctx.level(), at, npc).getPlaceSound(), SoundSource.BLOCKS, 0.9f, 0.85f);
            }
            npc.setBuildLoad(null, null);
        }
        if (++timer >= how.ticks()) step = Step.NEXT;
        return Status.RUNNING;
    }

    /**
     * Somebody stands where the block goes, and one with nothing to do can stand there for minutes. They are eased out of it,
     * a little every tick: villagers can't be pushed, and one who stands about takes any speed back at once. Never a player.
     */
    private void moveAside(ServerLevel level, BlockPos at, NpcEntity npc) {
        // He himself, when he did not get to the middle of his tile: back onto it.
        if (npc.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(at))) {
            Vec3 back = new Vec3(stand.getX() + 0.5 - npc.getX(), 0, stand.getZ() + 0.5 - npc.getZ());
            npc.move(net.minecraft.world.entity.MoverType.SELF, back.length() > EASES ? back.normalize().scale(EASES) : back);
        }
        for (net.minecraft.world.entity.Mob one : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(at),
                one -> one != npc && one.isAlive() && !one.isNoAi() && !one.isPassenger() && !one.isVehicle() && !one.isSleeping())) {
            // From an arm outwards, never against the body; from the middle to the side they already lean to.
            Vec3 out = at.getX() != base.getX() || at.getZ() != base.getZ() ? Vec3.atLowerCornerOf(at.subtract(base)) : one.position().subtract(at.getBottomCenter());
            Direction.Plane.HORIZONTAL.stream().map(side -> Vec3.atLowerCornerOf(side.getNormal()))
                    .sorted(java.util.Comparator.comparingDouble(side -> -side.dot(out)))
                    .filter(side -> level.noCollision(one, one.getBoundingBox().move(side.scale(EASES * 2))))
                    .findFirst().ifPresent(side -> one.move(net.minecraft.world.entity.MoverType.SELF, side.scale(EASES)));
        }
    }

    private Status carve(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        hold(npc);
        if (carving == null || timer >= carving.ticks()) {
            // A move is never cut short: whether this block is done is only asked between two of them.
            boolean done = shaped >= GolemCarving.most(kind, kind.index(part) + 1);
            if (done || !blockStands(level)) return blockDone(ctx);
            carving = moves.next(height(), npc.getRandom());
            npc.startWorkAnimation(carving.state(), 1f);
            timer = 0;
        }
        if (carving.hitsAt(timer)) chips(level, npc);
        timer++;
        shaped = Math.min(GolemCarving.most(kind, kind.index(part) + 1), shaped
                + GolemCarving.perTick(kind, ctx.brain().sculptorSkillLevel()) * (core == null ? 1 : REBUILDS_FASTER));
        if (++sinceSaved >= SAVE_EVERY) save(ctx);
        return Status.RUNNING;
    }

    private Status blockDone(Context ctx) {
        carving = null;
        save(ctx);
        if (shaped < GolemCarving.WHOLE) {
            step = Step.NEXT;
            return Status.RUNNING;
        }
        DiaryWork.count(ctx, "GOLEMS", 1);
        diary(ctx, "SCULPT finished the statue " + base.toShortString() + ", it waits for a Druid or a Mage");
        ctx.npc().startWorkAnimation(SculptorMoves.proud().state(), 1f);
        timer = 0;
        step = Step.PROUD;
        return Status.RUNNING;
    }

    /** Writes the carving down in the statue and pays him for what is new. */
    private void save(Context ctx) {
        sinceSaved = 0;
        if (statue == null) return;
        GolemStatue now = GolemBook.get(ctx.level().getServer()).statue(statue);
        if (now == null || shaped <= now.shaped()) return;
        // Whole thousandths only: what is left over is his next session's first tick.
        int gained = (int) shaped - now.shaped();
        if (gained <= 0) return;
        GolemStatues.carve(ctx.level(), statue, (int) shaped);
        // Snow is quicker work: as much for an hour of it as for an hour of iron.
        ctx.brain().onSculptorWork(ctx, (float) ((core == null ? SculptorSkill.POINTS_GOLEM : SculptorSkill.POINTS_REBUILD) * gained / GolemCarving.WHOLE * SculptorBalance.makeShare(kind)));
    }

    /** Called away or done: everything he holds is let go, what he carved stays carved. */
    void stop(Context ctx) {
        if (step == Step.CARVE) save(ctx);
        if (fetch != null) { fetch.stop(ctx); fetch = null; }
        if (move != null) { move.stop(ctx); move = null; }
        ctx.npc().setBuildLoad(null, null);
        ctx.mgr().getClaims().release(base, ctx.model().npcId);
    }

    /** Between two carving moves, or before he fetches the next block: a good moment to do something else first. */
    boolean canPause() {
        return step == Step.CARVE && (carving == null || timer >= carving.ticks()) || step == Step.FETCH;
    }

    boolean isMoving() { return move != null || fetch != null; }

    /** The legs of the statue that should be left alone for a while, or null when it only came to its end. */
    @Nullable
    BlockPos badPlace() { return outOfReach ? base : null; }

    // =========================================================================
    // Helpers
    // =========================================================================

    /** Where the block he works on is or goes. */
    private BlockPos pos() { return at(base, front, part); }

    private SculptorMoves.Height height() {
        return SculptorMoves.Height.values()[part.up];
    }

    private BlockState blockOf(GolemPart what) {
        return GolemStatues.blockOf(kind, what, front);
    }

    private boolean blockStands(ServerLevel level) {
        // Copper goes green under his hands and is still the same block.
        return GolemStatue.fits(level, kind, pos(), part);
    }

    /** Turned to the block and on the middle of his tile, every tick he works. */
    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        double dx = pos().getX() + 0.5 - npc.getX(), dz = pos().getZ() + 0.5 - npc.getZ();
        float now = Mth.approachDegrees(npc.getYRot(), (float) Math.toDegrees(Math.atan2(-dx, dz)), TURN);
        npc.setYRot(now);
        npc.setYBodyRot(now);
        npc.setYHeadRot(now);
        double sx = stand.getX() + 0.5 - npc.getX(), sz = stand.getZ() + 0.5 - npc.getZ(), off = Math.sqrt(sx * sx + sz * sz);
        if (off < 0.02 || !npc.onGround()) return;
        double share = Math.min(1, SHUFFLE / off);
        npc.move(MoverType.SELF, new Vec3(sx * share, 0, sz * share));
    }

    /** A hit lands: a few chips off the face and the sound of it. */
    private void chips(ServerLevel level, NpcEntity npc) {
        BlockPos at = pos();
        BlockState block = level.getBlockState(at);
        if (block.isAir()) return;
        RandomSource random = npc.getRandom();
        double ox = stand.getX() - at.getX(), oz = stand.getZ() - at.getZ(), side = (random.nextDouble() - 0.5) * 0.4;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block),
                at.getX() + 0.5 + ox * 0.54 + oz * side, at.getY() + 0.5 + (random.nextDouble() - 0.5) * 0.3,
                at.getZ() + 0.5 + oz * 0.54 + ox * side, 4, 0.05, 0.05, 0.05, 0.02);
        SoundType sound = block.getSoundType(level, at, npc);
        level.playSound(null, at, sound.getHitSound(), SoundSource.BLOCKS, 0.45f, 1.15f + random.nextFloat() * 0.25f);
    }

    private boolean carries(NpcEntity npc, GolemPart what) {
        if (what.isHead()) return SculptorSupplies.headCarried(npc) != null;
        if (kind == GolemKind.SNOW) return SculptorSupplies.carried(npc, Items.SNOW_BLOCK) > 0;
        return SculptorSupplies.carried(npc, metal(true)) > 0
                || SculptorSupplies.carried(npc, metal(false)) >= SculptorSupplies.INGOTS_PER_BLOCK;
    }

    /** Uses up one block's worth; {@link #carries} said in this same tick that it is there. */
    private void spend(NpcEntity npc, GolemPart what) {
        if (what.isHead()) take(npc, SculptorSupplies.headCarried(npc), 1);
        else if (kind == GolemKind.SNOW) take(npc, Items.SNOW_BLOCK, 1);
        else if (SculptorSupplies.carried(npc, metal(true)) > 0) take(npc, metal(true), 1);
        else take(npc, metal(false), SculptorSupplies.INGOTS_PER_BLOCK);
    }

    private Item metal(boolean block) {
        return kind == GolemKind.COPPER ? block ? Items.COPPER_BLOCK : Items.COPPER_INGOT : block ? Items.IRON_BLOCK : Items.IRON_INGOT;
    }

    private static void take(NpcEntity npc, Item item, int amount) {
        InventoryManager pack = npc.getInventory();
        for (int slot = 0; slot < InventoryManager.SIZE && amount > 0; slot++) {
            ItemStack stack = pack.getSlot(slot);
            if (!stack.is(item) || !pack.mayUse(stack)) continue;
            int some = Math.min(amount, stack.getCount());
            if (pack.reduceSlot(slot, some)) amount -= some;
        }
    }

    private static void diary(Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + line);
    }
}
