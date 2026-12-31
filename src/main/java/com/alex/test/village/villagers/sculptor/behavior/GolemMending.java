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
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.GolemRecord;
import com.alex.test.village.golem.MendPlace;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.DynamicVillages;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.golem.SmallGolem;
import com.alex.test.village.golem.VillageSnowGolem;
import com.alex.test.village.golem.copper.CopperAge;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.CopperMove;
import com.alex.test.village.villagers.sculptor.SculptorSkill;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Mending one golem that sits in the workshop: he fetches iron, kneels down in front of it and hammers it in, ingot by
 * ingot. An ingot is used up in the same tick the golem gets its health back, so called away at any moment nothing is
 * paid for nothing. A snow golem stands there instead, and he pats snow onto it.
 */
final class GolemMending {

    private enum Step { NEXT, FETCH, WALK, STEP_IN, HAMMER, PAT }

    private static final int STEP_IN_TICKS = 25;
    private static final double OUT_OF_REACH = 1.3, NEAR = 0.15, SHUFFLE = 0.06;
    private static final float TURN = 30f;
    /** He takes no more than this in one go. */
    private static final int MOST_INGOTS = 8;

    /** Somebody to mend, or what is missing for it. */
    record Plan(@Nullable GolemMending mending, WorkReason missing) {
        static final Plan NOTHING = new Plan(null, WorkReason.NONE);
    }

    private final AbstractGolem golem;
    private final boolean snow;
    /** A copper golem; and one that is whole and only needs its green off, which costs nothing. */
    @Nullable private final CopperGolemEntity copper;
    private boolean scrapes;
    /** It has frozen: he came to where it stands. */
    private final boolean onTheSpot;
    private final MendPlace place;
    private final boolean anvil;
    private final SculptorMoves moves = new SculptorMoves();
    private Step step = Step.NEXT;
    @Nullable private FetchFromStorageActivity fetch;
    @Nullable private MoveActivity move;
    @Nullable private SculptorMoves.Move hammering;
    private int timer, worked;
    private boolean mended;

    private GolemMending(AbstractGolem golem, MendPlace place, boolean anvil) {
        this.golem = golem;
        this.snow = golem instanceof SnowGolem;
        this.copper = golem instanceof CopperGolemEntity one ? one : null;
        this.onTheSpot = MendPlace.of(golem) == null;
        this.place = place;
        this.anvil = anvil;
    }

    java.util.UUID golem() { return golem.getUUID(); }

    /**
     * The one worst off that sits in this workshop.
     *
     * @param skip seats he could not get to a moment ago
     */
    static Plan begin(Context ctx, GolemWorkshopBuilding workshop, Set<BlockPos> skip) {
        boolean iron = SculptorSupplies.ironToUse(ctx.mgr(), ctx.level(), ctx.npc()) > 0, snow = SculptorSupplies.snowToUse(ctx.mgr(), ctx.level(), ctx.npc()) > 0;
        boolean copper = SculptorSupplies.copperToUse(ctx.mgr(), ctx.level(), ctx.npc()) > 0;
        AbstractGolem worst = null;
        List<CopperGolemEntity> frozen = new ArrayList<>();
        WorkReason missing = WorkReason.NONE;
        List<AbstractGolem> waiting = new ArrayList<>(ctx.level().getEntities(EntityType.IRON_GOLEM, g -> sitsIn(g, workshop)));
        waiting.addAll(ctx.level().getEntities(EntityType.SNOW_GOLEM, g -> sitsIn(g, workshop)));
        for (CopperGolemEntity golem : ctx.level().getEntities(DynamicVillages.COPPER_GOLEM.get(), g -> g.isAlive() && !g.isWhole())) {
            if (sitsIn(golem, workshop)) waiting.add(golem);
            else if (golem.isFrozenStiff() && !golem.isWaxed() && golem.village() == ctx.mgr() && golem.mendPlace() == null && !golem.isLeftBe()) frozen.add(golem);
        }
        for (AbstractGolem golem : waiting) {
            if (golem instanceof CopperGolemEntity one) {
                if (skip.contains(MendPlace.of(golem).seat())) continue;
                if (one.getHealth() < one.getMaxHealth() && !copper && !one.needsScraping()) {
                    if (missing == WorkReason.NONE) missing = WorkReason.GOLEM_MEND_NEEDS_COPPER;
                    continue;
                }
                if (worst == null || golem.getHealth() / golem.getMaxHealth() < worst.getHealth() / worst.getMaxHealth()) worst = golem;
                continue;
            }
            if (skip.contains(MendPlace.of(golem).seat()) || golem.getHealth() >= golem.getMaxHealth()) continue;
            if (golem instanceof SnowGolem ? !snow : !iron) {
                // Without iron the big one waits, and that is what the player hears of first.
                if (missing != WorkReason.GOLEM_MEND_NEEDS_IRON) missing = golem instanceof SnowGolem ? SculptorSupplies.noSnow(ctx.mgr(), ctx.level()) : WorkReason.GOLEM_MEND_NEEDS_IRON;
                continue;
            }
            if (worst == null || golem.getHealth() / golem.getMaxHealth() < worst.getHealth() / worst.getMaxHealth()) worst = golem;
        }
        // Those who cannot come by themselves, when nobody waits at the workshop.
        if (worst == null) for (CopperGolemEntity golem : frozen) {
            MendPlace here = MendPlace.whereItStands(ctx.mgr(), workshop, golem);
            if (here != null && StandClaims.isFreeFor(ctx.level(), here.stand(), ctx.npc().getUUID())) return new Plan(new GolemMending(golem, here, false), WorkReason.NONE);
        }
        if (worst == null) return new Plan(null, missing);
        return new Plan(new GolemMending(worst, MendPlace.of(worst), workshop.workshop() != null && workshop.workshop().anvil() != null),
                WorkReason.NONE);
    }

    private static boolean sitsIn(AbstractGolem golem, GolemWorkshopBuilding workshop) {
        if (!golem.isAlive() || golem instanceof IronGolem iron && !VillageGolem.isIronGolem(iron)) return false;
        MendPlace place = MendPlace.of(golem);
        return place != null && place.workshop().equals(workshop.getItemFrameId()) && isReady(golem);
    }

    private static boolean isReady(AbstractGolem golem) {
        return SmallGolem.of(golem) instanceof SmallGolem small ? small.isAtItsPlace() : golem instanceof IronGolem iron && VillageGolem.of(iron).move() == GolemMove.SIT;
    }

    /** It got up, fell or was led away. */
    private boolean isGone() {
        return !golem.isAlive() || golem.isRemoved() || !place.equals(MendPlace.of(golem)) || !isReady(golem);
    }

    Status tick(Context ctx) {
        if (onTheSpot && golem.isAlive()) copper.seeToOnTheSpot(place);
        if (step != Step.PAT && step != Step.NEXT && isGone()) return Status.DONE;
        return switch (step) {
            case NEXT -> next(ctx);
            case FETCH -> fetch(ctx);
            case WALK -> walk(ctx);
            case STEP_IN -> stepIn(ctx);
            case HAMMER -> hammer(ctx);
            case PAT -> {
                hold(ctx.npc());
                yield ++timer < SculptorMoves.pat().ticks() ? Status.RUNNING : Status.DONE;
            }
        };
    }

    private Status next(Context ctx) {
        if (isGone()) return Status.DONE;
        float missing = golem.getMaxHealth() - golem.getHealth();
        // The dents first, as long as there is copper; the green costs nothing.
        scrapes = copper != null && toScrape() && (missing <= 0 || SculptorSupplies.copperToUse(ctx.mgr(), ctx.level(), ctx.npc()) < 1);
        if (scrapes) return walkTo(ctx);
        if (missing <= 0) {
            if (!mended) return Status.DONE;
            ctx.npc().startWorkAnimation(SculptorMoves.pat().state(), 1f);
            timer = 0;
            step = Step.PAT;
            return Status.RUNNING;
        }
        if (SculptorSupplies.carried(ctx.npc(), material()) > 0) return walkTo(ctx);
        if (snow) return fetchSnow(ctx, missing);
        if (copper != null) return fetchCopper(ctx, missing);
        // Only blocks left: a whole one is broken up for it.
        if (SculptorSupplies.carried(ctx.npc(), Items.IRON_BLOCK) > 0) {
            if (breakUp(ctx.npc(), Items.IRON_BLOCK, Items.IRON_INGOT)) return walkTo(ctx);
            diary(ctx, "MEND no room in the pack for the ingots of an iron block");
            return mended ? Status.DONE : Status.FAILED;
        }
        int usable = SculptorSupplies.ironToUse(ctx.mgr(), ctx.level(), ctx.npc());
        if (usable < 1) return mended ? Status.DONE : Status.FAILED;
        int ingots = SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.IRON_INGOT);
        ItemStack what = new ItemStack(ingots > 0 ? Items.IRON_INGOT : Items.IRON_BLOCK);
        int amount = ingots > 0 ? Math.min(Math.min(MOST_INGOTS, usable), Math.min(ingots, SculptorBalance.ingotsFor(missing))) : 1;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        fetch = FetchFromStorageActivity.forItem(what, amount, "fetch_iron_for_golem");
        step = Step.FETCH;
        return Status.RUNNING;
    }

    private Status fetchSnow(Context ctx, float missing) {
        int amount = Math.min(SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.SNOW_BLOCK), (int) Math.ceil(missing / SculptorBalance.HEALTH_PER_SNOW_BLOCK));
        if (amount < 1) return mended ? Status.DONE : Status.FAILED;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        fetch = FetchFromStorageActivity.forItem(new ItemStack(Items.SNOW_BLOCK), amount, "fetch_snow_for_golem");
        step = Step.FETCH;
        return Status.RUNNING;
    }

    /** Down to the bright copper once he is at it, whatever it was when he began. */
    private boolean toScrape() {
        return !copper.isWaxed() && copper.age() != CopperAge.COPPER;
    }

    private Status fetchCopper(Context ctx, float missing) {
        if (SculptorSupplies.carried(ctx.npc(), Items.COPPER_BLOCK) > 0) {
            if (breakUp(ctx.npc(), Items.COPPER_BLOCK, Items.COPPER_INGOT)) return walkTo(ctx);
            return mended ? Status.DONE : Status.FAILED;
        }
        int ingots = SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.COPPER_INGOT);
        if (ingots < 1 && SculptorSupplies.stored(ctx.mgr(), ctx.level(), Items.COPPER_BLOCK) < 1) return mended ? Status.DONE : Status.FAILED;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        fetch = FetchFromStorageActivity.forItem(new ItemStack(ingots > 0 ? Items.COPPER_INGOT : Items.COPPER_BLOCK),
                ingots > 0 ? Math.min(ingots, (int) Math.ceil(missing / SculptorBalance.HEALTH_PER_COPPER_INGOT)) : 1, "fetch_copper_for_golem");
        step = Step.FETCH;
        return Status.RUNNING;
    }

    private Item material() {
        return copper != null ? Items.COPPER_INGOT : snow ? Items.SNOW_BLOCK : Items.IRON_INGOT;
    }

    private Status fetch(Context ctx) {
        Status status = fetch.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        fetch.stop(ctx);
        fetch = null;
        step = Step.NEXT;
        return status == Status.FAILED ? Status.FAILED : Status.RUNNING;
    }

    private Status walkTo(Context ctx) {
        timer = 0;
        if (NavGraph.feetCell(ctx.npc()).equals(place.stand())) {
            step = Step.STEP_IN;
            return Status.RUNNING;
        }
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        move = new MoveActivity(place.stand(), VillagerModel.WALK_SPEED, true, true);
        step = Step.WALK;
        return Status.RUNNING;
    }

    private Status walk(Context ctx) {
        Status status = move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        move.stop(ctx);
        move = null;
        if (status == Status.FAILED) {
            diary(ctx, "MEND could not reach the golem at " + place.seat().toShortString());
            return Status.FAILED;
        }
        ctx.model().stopMoving();
        timer = 0;
        step = Step.STEP_IN;
        return Status.RUNNING;
    }

    /** The middle of his tile; before a Colossus a little farther off, for its fists lie farther out. */
    private Vec3 standAt() {
        return Vec3.atBottomCenterOf(place.stand()).add(Vec3.atLowerCornerOf(place.front().getNormal()).scale((golem.getScale() - 1) * 0.64));
    }

    private Status stepIn(Context ctx) {
        NpcEntity npc = ctx.npc();
        Vec3 stand = standAt();
        double dx = stand.x - npc.getX(), dz = stand.z - npc.getZ();
        if (dx * dx + dz * dz > NEAR * NEAR && ++timer <= STEP_IN_TICKS) {
            npc.getMoveControl().setWantedPosition(stand.x, npc.getY(), stand.z, 0.45);
            return Status.RUNNING;
        }
        npc.getNavigation().stop();
        // A walk also ends at the nearest tile there is a way to, which can be outside a wall round the golem.
        if (dx * dx + dz * dz > OUT_OF_REACH * OUT_OF_REACH || Math.abs(stand.y - npc.getY()) > OUT_OF_REACH) {
            diary(ctx, "MEND no way to the golem at " + place.seat().toShortString());
            return Status.FAILED;
        }
        hammering = null;
        step = Step.HAMMER;
        return Status.RUNNING;
    }

    private Status hammer(Context ctx) {
        NpcEntity npc = ctx.npc();
        hold(npc);
        if (hammering == null || timer >= hammering.ticks()) {
            // Between two moves, never in the middle of one.
            if (scrapes ? !toScrape() : SculptorSupplies.carried(npc, material()) == 0 || golem.getHealth() >= golem.getMaxHealth()) {
                if (copper != null) copper.stopSettled();
                step = Step.NEXT;
                return Status.RUNNING;
            }
            if (copper != null && !copper.isFrozenStiff() && copper.move() != CopperMove.THAW && copper.move() != (scrapes ? CopperMove.SCRAPED : CopperMove.MEND_HOLD))
                copper.play(scrapes ? CopperMove.SCRAPED : CopperMove.MEND_HOLD);
            hammering = copper != null ? moves.nextCopper(scrapes, npc.getRandom()) : snow ? moves.nextSnow(npc.getRandom()) : moves.nextMend(npc.getRandom());
            npc.startWorkAnimation(hammering.state(), 1f);
            timer = 0;
        }
        if (hammering.hitsAt(timer)) hit(ctx.level(), npc);
        timer++;
        if (++worked >= (scrapes ? SculptorBalance.SCRAPE_TICKS : copper != null ? SculptorBalance.COPPER_MEND_TICKS : snow ? SculptorBalance.SNOW_MEND_TICKS : SculptorBalance.mendTicks(anvil))) ingotDone(ctx);
        return Status.RUNNING;
    }

    /** One ingot is in: the golem has its health and the ingot is gone, or neither. */
    private void ingotDone(Context ctx) {
        worked = 0;
        if (scrapes) {
            if (!toScrape() || !copper.scrape()) return;
            mended = true;
            DiaryWork.count(ctx, "MENDED", 1);
            ctx.brain().onSculptorWork(ctx, SculptorSkill.POINTS_MEND_INGOT);
            return;
        }
        float before = golem.getHealth();
        if (before >= golem.getMaxHealth() || !takeOne(ctx.npc())) return;
        if (copper != null) copper.mend(SculptorBalance.HEALTH_PER_COPPER_INGOT);
        else if (golem instanceof SnowGolem one) VillageSnowGolem.of(one).mend(SculptorBalance.HEALTH_PER_SNOW_BLOCK);
        else VillageGolem.of((IronGolem) golem).mend(SculptorBalance.HEALTH_PER_INGOT);
        mended = true;
        ServerLevel level = ctx.level();
        level.playSound(null, golem.blockPosition(), snow ? SoundEvents.SNOW_PLACE : SoundEvents.IRON_GOLEM_REPAIR, SoundSource.NEUTRAL, 0.9f, 0.95f + golem.getRandom().nextFloat() * 0.15f);
        GolemRecord record = GolemBook.get(level.getServer()).record(golem.getUUID());
        if (record != null) record.add(GolemRecord.Count.MENDED, 1);
        DiaryWork.count(ctx, "MENDED", 1);
        ctx.brain().onSculptorWork(ctx, SculptorSkill.POINTS_MEND_INGOT * (snow ? 2 : 1));
    }

    private void hit(ServerLevel level, NpcEntity npc) {
        Vec3 front = Vec3.atLowerCornerOf(place.front().getNormal());
        if (snow) {
            Vec3 at = place.seat().getBottomCenter().add(front.scale(0.36)).add(0, SculptorMoves.SNOW_HEIGHT, 0);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y, at.z, 4, 0.12, 0.1, 0.12, 0.02);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.SNOW_HIT, SoundSource.NEUTRAL, 0.7f, 0.9f + npc.getRandom().nextFloat() * 0.3f);
            return;
        }
        if (copper != null) {
            double[] spot = SculptorMoves.onCopper(hammering, timer);
            Vec3 right = Vec3.atLowerCornerOf(place.front().getCounterClockWise().getNormal());
            Vec3 at = golem.position().add(right.scale(spot[0])).add(front.scale(spot[2])).add(0, spot[1], 0);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, (scrapes ? Blocks.OXIDIZED_COPPER : Blocks.COPPER_BLOCK).defaultBlockState()), at.x, at.y, at.z, scrapes ? 6 : 3, 0.08, 0.06, 0.08, 0.02);
            level.playSound(null, at.x, at.y, at.z, scrapes ? SoundEvents.GRINDSTONE_USE : SoundEvents.COPPER_HIT, SoundSource.NEUTRAL, scrapes ? 0.15f : 0.7f, 1.3f + npc.getRandom().nextFloat() * 0.3f);
            return;
        }
        // Its fists lie in its lap: the plate goes on its left one, the ingot on its right one.
        boolean plate = hammering.state() == VillagerAnimationState.SCULPT_MEND_PLATE;
        Vec3 toFist = Vec3.atLowerCornerOf(place.front().getCounterClockWise().getNormal()).scale(plate ? SculptorMoves.MEND_ASIDE : -SculptorMoves.MEND_ASIDE);
        Vec3 at = place.seat().getBottomCenter().add(front.scale(0.38)).add(toFist).add(0, SculptorMoves.MEND_HEIGHT, 0);
        level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 2, 0.06, 0.06, 0.06, 0.08);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()), at.x, at.y, at.z, 3, 0.06, 0.06, 0.06, 0.02);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.METAL_HIT, SoundSource.NEUTRAL, 0.6f, 1.0f + npc.getRandom().nextFloat() * 0.3f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_PLACE, SoundSource.NEUTRAL, 0.10f, 1.6f + npc.getRandom().nextFloat() * 0.2f);
    }

    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        Vec3 stand = standAt();
        float yaw = Mth.approachDegrees(npc.getYRot(), place.front().getOpposite().toYRot(), TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        double dx = stand.x - npc.getX(), dz = stand.z - npc.getZ(), off = Math.sqrt(dx * dx + dz * dz);
        if (off < 0.02 || !npc.onGround()) return;
        double share = Math.min(1, SHUFFLE / off);
        npc.move(MoverType.SELF, new Vec3(dx * share, 0, dz * share));
    }

    private boolean takeOne(NpcEntity npc) {
        InventoryManager pack = npc.getInventory();
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
            ItemStack stack = pack.getSlot(slot);
            if (stack.is(material()) && pack.mayUse(stack) && pack.reduceSlot(slot, 1)) return true;
        }
        return false;
    }

    /** A block for nine ingots, in one go, if his pack has the room. */
    private static boolean breakUp(NpcEntity npc, Item block, Item ingot) {
        InventoryManager pack = npc.getInventory();
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
            ItemStack stack = pack.getSlot(slot);
            if (!stack.is(block) || !pack.mayUse(stack)) continue;
            // With the block's own marks: his pack takes nothing that is not the village's.
            ItemStack ingots = stack.transmuteCopy(ingot, SculptorSupplies.INGOTS_PER_BLOCK);
            ItemStack before = stack.copy();
            if (!pack.reduceSlot(slot, 1)) continue;
            if (pack.addItem(ingots)) return true;
            pack.setSlot(slot, before);
        }
        return false;
    }

    void stop(Context ctx) {
        if (fetch != null) { fetch.stop(ctx); fetch = null; }
        if (move != null) { move.stop(ctx); move = null; }
        if (onTheSpot && place.equals(copper.mendPlace())) {
            copper.leaveOnTheSpot();
            if (mended && copper.isWhole()) copper.playMended();
        } else if (copper != null && copper.isAlive() && copper.move() == CopperMove.SCRAPED && place.equals(copper.mendPlace())) copper.playSettled();      // nobody tickles it any more
    }

    BlockPos seat() { return place.seat(); }

    /** He found no way to it. One out in the village is let be for a while, so the next one gets a turn, and his other work. */
    void gaveUp(int ticks) {
        if (onTheSpot) copper.leaveBe(ticks);
    }

    boolean isOnTheSpot() { return onTheSpot; }

    /** He is at the golem with iron in hand, not on his way to a chest. */
    boolean isAtGolem() { return step == Step.STEP_IN || step == Step.HAMMER || step == Step.PAT; }

    boolean isMoving() { return move != null || fetch != null; }

    private static void diary(Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + line);
    }
}
