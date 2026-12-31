package com.alex.test.village.golem.copper.errand;

import com.alex.test.village.brain.PlayerGifts;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.CopperMove;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.tools.GetToolActivity;
import com.alex.test.village.villagers.tools.ToolSelectionHelper;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.Walker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.function.Predicate;

/**
 * An errand from beginning to end: to the chest, take it out, to whoever or wherever it is for, hand it over or put it in. What it carries is always in
 * {@link GolemLoads}, so the goal may be cut short at any moment: it goes on afterwards, and with nobody left to bring it to it brings it back.
 */
public final class CopperErrandGoal extends Goal {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int LOOKS_EVERY = 40, GIVES_UP = 2400, STAYS_NEAR = 1200, PATIENCE = 200, LID = 5, CHESTS = 4, RESTS = 200, SITS_ONE_IN = 4, STOPS_FOR_IT = 80;
    private static final double REACH = 1.9, NEAR = 3.5, REACH_UP = 1.6,
            /** For goods out of somebody's hand it goes right up to him, as the moves are made for; where it cannot, {@link #REACH} will do. */
            REACH_GOODS = 1.4;

    private enum Doing { WALK, TURN, HANDS, UP, SITS, DOWN }

    private final CopperGolemEntity golem;
    private final Walker walker;
    private Doing doing = Doing.WALK;
    @Nullable private StorageBuilding room;
    @Nullable private BlockPos chest, stand, openLid;
    private int ticks, turning, nearSince, chests, restUntil;
    /** Who stands still for it at this moment. */
    @Nullable private NpcEntity held;
    /** Ticks somebody stood still for its last steps. */
    private int waitedFor;
    /** It got no nearer to him than this. */
    private boolean asNearAsItGets;
    /** Looks in a row that found nothing, and how many it lets pass before the next. */
    private int inVain, passes;

    public CopperErrandGoal(CopperGolemEntity golem) {
        this.golem = golem;
        walker = new Walker(golem, GolemNavigation.rules(golem::village, () -> true));
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private ServerLevel level() { return (ServerLevel) golem.level(); }
    private GolemLoads loads() { return GolemLoads.get(level().getServer()); }
    private ItemStack load() { return loads().carried(golem.getUUID()); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    /** One tick on its way there; {@code moving}: somebody who walks about. */
    private State walksTo(VillageManager village, BlockPos to, double speed, boolean moving) {
        return village.getGraph() == null ? State.NO_WAY : walker.tick(village.getGraph(), to, speed, moving);
    }

    private void endWalk() {
        walker.drop();
    }

    @Override
    public boolean canUse() {
        if (!golem.mayRunErrands() || golem.move() == CopperMove.WAKE) return false;
        if (GolemErrands.of(golem) != null) return true;
        if (golem.tickCount < restUntil || (golem.tickCount + golem.getId()) % LOOKS_EVERY != 0) return false;
        ItemStack load = load();
        if (load.isEmpty() && passes > 0) {
            passes--;
            return false;
        }
        Errand next;
        if (load.isEmpty()) {
            if (golem.move() != CopperMove.NONE) return false;
            next = GolemErrands.next(golem, level());
            // Nothing to do: the next look after 2, then 4, then every 8 seconds. Who needs a tool now asks by themselves (GolemErrands.askFor).
            inVain = next == null ? Math.min(inVain + 1, 3) : 0;
            passes = inVain < 2 ? 0 : inVain == 2 ? 1 : 3;
        }
        else {
            // Left over from before the server stopped. A village that slept through the start is not drawn yet.
            if (!GolemLoads.isInSight(golem.village(), level())) return false;
            boolean goods = !ToolSelectionHelper.isProfessionTool(load) && !VillageItemOwnership.isVillagerFood(load);
            next = new Errand(goods ? Errand.Kind.HAUL : Errand.Kind.BACK, null, null, load, null, null, level().getGameTime());
            if (goods) next.took = true;
        }
        if (next == null) return false;
        GolemErrands.begin(golem, next);
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return golem.mayRunErrands() && GolemErrands.of(golem) != null;
    }

    @Override
    public void start() {
        golem.getNavigation().stop();
        if (golem.move() != CopperMove.NONE) golem.play(CopperMove.NONE);
        ticks = chests = inVain = passes = 0;
        nearSince = -1;
        walkOn();
    }

    private void walkOn() {
        doing = Doing.WALK;
        chest = stand = null;
        room = null;
        waitedFor = 0;
        asNearAsItGets = false;
    }

    @Override
    public void stop() {
        close();
        CopperMove move = golem.move();
        if (move == CopperMove.PICK_UP || move == CopperMove.PUT_IN || move == CopperMove.SIT || move == CopperMove.HAND_OVER || move == CopperMove.TAKE) golem.play(CopperMove.NONE);
    }

    /** Also when it leaves the world in the middle of it: doors and lids shut. */
    public void close() {
        endWalk();
        lid(null);
        if (level().getServer() != null) loads().cancel(golem.getUUID());
        if (held != null) GolemHold.end(held);
        held = null;
    }

    /** It was unloaded in the middle of it: what is still there is shut. */
    void leaveBehind() {
        if (level().isLoaded(golem.blockPosition())) endWalk();
        if (openLid != null && level().isLoaded(openLid)) lid(null);
        openLid = null;
    }

    private void lid(@Nullable BlockPos open) {
        if (openLid != null && !openLid.equals(open)) StorageContainers.setOpen(level(), openLid, false);
        if (open != null && !open.equals(openLid)) StorageContainers.setOpen(level(), open, true);
        openLid = open;
    }

    private void finished() {
        close();
        golem.showLoad();
        GolemErrands.end(golem);
    }

    /** With empty hands it is over; with a load it brings that back. */
    private void giveUp(Errand errand, String why) {
        LOGGER.debug("[GolemErrands] {} of {} came to nothing at {} (stand {}, chest {}): {}", errand.kind, errand.what, golem.blockPosition().toShortString(), stand, chest, why);
        close();
        if (errand.kind == Errand.Kind.MEAL) GolemLunch.failed(errand.who);
        else if (errand.kind == Errand.Kind.COLLECT) GolemCollect.failed(errand.who);
        else if (errand.who != null) GolemErrands.letBe(errand.who, GolemErrands.LET_BE);
        GolemErrands.failed(golem, errand, !load().isEmpty());
        GolemErrands.end(golem);
        ItemStack load = load();
        if (load.isEmpty()) return;
        if (errand.kind == Errand.Kind.BACK) {
            // No way back either: whoever comes by takes it in. Full: it keeps it and asks again later.
            if (!loads().bringBack(golem.getUUID())) restUntil = golem.tickCount + RESTS;
            golem.showLoad();
            return;
        }
        GolemErrands.begin(golem, new Errand(Errand.Kind.BACK, null, null, load, null, null, level().getGameTime()));
        ticks = chests = 0;
        walkOn();
    }

    @Override
    public void tick() {
        Errand errand = GolemErrands.of(golem);
        VillageManager village = golem.village();
        if (errand == null) return;
        if (village == null) {
            giveUp(errand, "no village");
            return;
        }
        ticks++;
        errand.worked++;
        if (doing == Doing.UP || doing == Doing.SITS || doing == Doing.DOWN) {
            sit();
            return;
        }
        if (doing == Doing.HANDS) {
            hands(errand, village);
            return;
        }
        boolean carries = !load().isEmpty(), collects = errand.kind == Errand.Kind.COLLECT;
        if (errand.off || errand.worked > GIVES_UP + (nearSince < 0 ? 0 : STAYS_NEAR) || !carries && errand.from == null && !collects
                // Once it has his goods it no longer matters where he is.
                || errand.who != null && !(collects && carries) && (!errand.who.isAlive() || errand.who.isRemoved() || errand.who.isSleeping())) {
            giveUp(errand, errand.off ? "not wanted any more" : "too long, or they are gone");
            return;
        }
        // Its load was taken back on the way: nothing left to do, least of all out of the chest it was going to.
        if (!carries && errand.took) {
            finished();
            return;
        }
        if (collects ? !carries : carries && errand.who != null) toSomebody(errand, village);
        else toAChest(errand, village, carries);
    }

    // ---- chests -----------------------------------------------------------------------------------------------------

    private void toAChest(Errand errand, VillageManager village, boolean carries) {
        if (chest == null && !choose(errand, village, carries)) {
            giveUp(errand, "no chest");
            return;
        }
        if (doing == Doing.WALK) {
            switch (walksTo(village, stand, golem.errandSpeed(errand.urgent), false)) {
                case GOING -> { }
                case NO_WAY -> giveUp(errand, "no way");
                case THERE -> {
                    endWalk();
                    // Round a post or through a crowd: near enough to reach into it, or not.
                    if (golem.distanceToSqr(stand.getX() + 0.5, golem.getY(), stand.getZ() + 0.5) > 1.5 * 1.5) giveUp(errand, "ends beside it");
                    else {
                        doing = Doing.TURN;
                        turning = 0;
                    }
                }
            }
            return;
        }
        if (!turnTo(chest.getX() + 0.5, chest.getZ() + 0.5)) return;
        if (carries) {
            boolean back = errand.kind == Errand.Kind.BACK;
            if (!back && (!room.chestCanAccept(level(), chest, load()) || GolemErrands.goal(errand, load(), village, level()) != room)) {
                // Somebody was quicker.
                if (++chests >= CHESTS) giveUp(errand, "chests full");
                else walkOn();
                return;
            }
            loads().plan(golem.getUUID(), LoadLog.Kind.PUT, GolemLoads.Place.chest(level(), room, chest), load());
            golem.play(CopperMove.PUT_IN);
        } else {
            int count = errand.kind == Errand.Kind.HAUL ? GolemErrands.stillGoes(errand, village, level()) : errand.what.getCount();
            if (errand.kind == Errand.Kind.MEAL) count = GolemErrands.contextOf(village, level(), errand.who) instanceof Activity.Context ctx ? GolemLunch.stillGoes(errand, ctx) : 0;
            if (count <= 0) {
                GolemErrands.cameForNothing(errand, level());
                finished();
                return;
            }
            loads().plan(golem.getUUID(), LoadLog.Kind.TAKE, GolemLoads.Place.chest(level(), room, chest), errand.what.copyWithCount(count));
            golem.play(CopperMove.PICK_UP);
        }
        doing = Doing.HANDS;
    }

    private boolean choose(Errand errand, VillageManager village, boolean carries) {
        NavGraph graph = village.getGraph();
        if (graph == null) return false;
        if (!carries) {
            room = errand.from;
            chest = errand.chest;
        } else if (errand.kind == Errand.Kind.BACK) {
            GolemLoads.Place origin = loads().origin(golem.getUUID());
            for (StorageBuilding one : MainStorage.rooms(village))
                if (origin != null && origin.dimension() == level().dimension() && one.getFunctionalBlocks().contains(origin.pos())) {
                    room = one;
                    chest = origin.pos();
                }
        } else {
            StorageBuilding goal = room = GolemErrands.goal(errand, load(), village, level());
            if (goal == null) return false;
            errand.to = goal;
            // Another room only takes it into a chest set up for it: out of any other it would be carried on tomorrow. What comes from a worker goes
            // where he would have put it.
            boolean main = goal == MainStorage.of(village, level()) || errand.kind == Errand.Kind.COLLECT;
            BlockPos feet = golem.blockPosition();
            Predicate<BlockPos> atHand = pos -> isAtHand(goal, pos, graph, feet), any = pos -> true;
            double fullest = main ? 1 : HaulRules.TAKES_TO;
            BlockPos meant = goal.chestMeantFor(level(), load(), fullest, any), near = goal.chestMeantFor(level(), load(), fullest, atHand);
            if (!main) chest = near != null ? near : meant;
            else {
                // One it can reach well, unless only a higher one is set up for this thing.
                boolean high = meant != null && (near == null || goal.belongs(level(), near, load()) != goal.belongs(level(), meant, load()));
                chest = goal.bestChestFor(level(), load(), high ? any : atHand);
                if (chest == null) chest = goal.bestChestFor(level(), load(), any);
            }
        }
        if (chest == null || room == null || !level().isLoaded(chest)) return false;
        stand = room.getWalkTargetForContainer(chest, graph, golem.blockPosition());
        return stand != null;
    }

    /** One it can reach into without climbing. */
    private static boolean isAtHand(StorageBuilding room, BlockPos pos, NavGraph graph, BlockPos feet) {
        BlockPos stand = room.getWalkTargetForContainer(pos, graph, feet);
        return stand != null && Math.abs(pos.getY() - stand.getY()) <= 1 && Math.abs(pos.getX() - stand.getX()) + Math.abs(pos.getZ() - stand.getZ()) == 1;
    }

    /** The move runs; at its {@code does} the thing changes hands. */
    private void hands(Errand errand, VillageManager village) {
        CopperMove move = golem.move();
        int age = golem.moveAge();
        if (move == CopperMove.NONE) {
            // Over.
            lid(null);
            boolean carries = !load().isEmpty();
            if (errand.kind == Errand.Kind.BACK && carries) giveUp(errand, "does not go back in");
            else if (!carries && errand.took && errand.kind == Errand.Kind.HAUL && errand.who == null && maySit()) hopTo(chest, Doing.UP);
            else if (!carries) finished();
            else if ((errand.who == null || errand.kind == Errand.Kind.COLLECT && errand.took) && ++chests >= CHESTS) giveUp(errand, "does not go in");
            else walkOn();
            return;
        }
        if (move == CopperMove.HAND_OVER) {
            golem.getLookControl().setLookAt(errand.who, 30, 30);
            if (age == move.does) handOver(errand, village);
            return;
        }
        if (move == CopperMove.TAKE) {
            golem.getLookControl().setLookAt(errand.who, 30, 30);
            if (age == move.does) takeOver(errand, village);
            return;
        }
        if (move != CopperMove.PICK_UP && move != CopperMove.PUT_IN) {
            loads().cancel(golem.getUUID());
            walkOn();
            return;
        }
        if (age == move.does - LID) lid(chest);
        if (age == move.does + LID + 2) lid(null);
        if (age != move.does) return;
        if (move == CopperMove.PICK_UP) {
            errand.took = loads().take(golem.getUUID(), level(), room, errand.kind == Errand.Kind.TOOL ? errand.who.getNpcId() : null) > 0;
            if (errand.took && (errand.kind == Errand.Kind.TOOL || errand.kind == Errand.Kind.MEAL)) errand.giver = PlayerGifts.whoGave(level(), chest, load());
        } else {
            ItemStack goods = load();
            GolemLoads.Place origin = loads().origin(golem.getUUID());
            int went = loads().put(golem.getUUID(), level(), room, errand.kind == Errand.Kind.BACK);
            // Out of a worker's pack, also before the server stopped: written down as if he had brought it himself.
            if (went > 0 && origin != null && origin.villager() != null) GolemCollect.banked(village, level(), origin.villager(), goods.getItem(), went);
        }
        golem.showLoad();
    }

    // ---- a rest on the lid ----------------------------------------------------------------------------------------------

    /** Now and then, after a load well stowed: up on the chest, legs over the edge. */
    private boolean maySit() {
        return golem.getRandom().nextInt(SITS_ONE_IN) == 0 && isAtHandNow() && level().getBlockState(chest.above()).isAir() && golem.onGround()
                && !level().getBlockState(chest).getCollisionShape(level(), chest).isEmpty();
    }

    private boolean isAtHandNow() {
        return chest != null && stand != null && chest.getY() == stand.getY() && golem.distanceToSqr(chest.getX() + 0.5, golem.getY(), chest.getZ() + 0.5) < 1.5 * 1.5;
    }

    private void hopTo(BlockPos to, Doing next) {
        doing = next;
        turning = 0;
        golem.setDeltaMovement((to.getX() + 0.5 - golem.getX()) * 0.12, next == Doing.UP ? 0.46 : 0.2, (to.getZ() + 0.5 - golem.getZ()) * 0.12);
        golem.hasImpulse = true;
    }

    private void sit() {
        turning++;
        if (doing == Doing.UP) {
            golem.setDeltaMovement((chest.getX() + 0.5 - golem.getX()) * 0.2, golem.getDeltaMovement().y, (chest.getZ() + 0.5 - golem.getZ()) * 0.2);
            if (turning < 6 || !golem.onGround()) {
                if (turning > 30) finished();
                return;
            }
            if (golem.getY() < chest.getY() + 0.5) {
                finished();
                return;
            }
            doing = Doing.SITS;
            turning = 0;
            golem.setDeltaMovement(0, 0, 0);
        }
        if (doing == Doing.SITS) {
            if (turning < 30 && !turnTo(stand.getX() + 0.5, stand.getZ() + 0.5)) return;
            if (turning < 100) {
                turning = 100;
                golem.play(CopperMove.SIT);
            } else if (golem.move() != CopperMove.SIT) hopTo(stand, Doing.DOWN);
            return;
        }
        golem.setDeltaMovement((stand.getX() + 0.5 - golem.getX()) * 0.2, golem.getDeltaMovement().y, (stand.getZ() + 0.5 - golem.getZ()) * 0.2);
        if (turning > 8 && golem.onGround() || turning > 30) finished();
    }

    // ---- people -----------------------------------------------------------------------------------------------------

    private void toSomebody(Errand errand, VillageManager village) {
        NpcEntity who = errand.who;
        Activity.Context ctx = GolemErrands.contextOf(village, level(), who);
        if (ctx == null) {
            giveUp(errand, "gone");
            return;
        }
        double away = Math.sqrt(Mth.square(who.getX() - golem.getX()) + Mth.square(who.getZ() - golem.getZ()));
        boolean level = Math.abs(who.getY() - golem.getY()) < REACH_UP;
        boolean meal = errand.kind == Errand.Kind.MEAL, collects = errand.kind == Errand.Kind.COLLECT;
        if (collects && ticks % 20 == 0 && !GolemCollect.isWanted(ctx)) {
            // He goes himself, or has put it away: nothing went wrong.
            finished();
            return;
        }
        if (meal && ticks % 20 == 0 && !GolemLunch.isWanted(ctx)) {
            giveUp(errand, "has something to eat");
            return;
        }
        // Lunch waits until he can put his work down for a moment, and so do his goods.
        boolean now = collects ? ctx.brain().mayStandForGolem(ctx) : meal ? ctx.brain().mayStandForGolem(ctx) || nearSince >= 0 && ticks - nearSince > PATIENCE
                : errand.kind == Errand.Kind.SUPPLY || errand.urgent || !GetToolActivity.hasUsableTool(ctx, errand.need) || nearSince >= 0 && ticks - nearSince > STAYS_NEAR;
        if (errand.kind == Errand.Kind.TOOL && !errand.urgent && GetToolActivity.hasUsableTool(ctx, errand.need) && !GolemErrands.isWorn(ctx, errand.need)) {
            // They found another one.
            giveUp(errand, "found another");
            return;
        }
        if (level && away < (!now ? NEAR : collects && !asNearAsItGets ? REACH_GOODS : REACH) && golem.hasLineOfSight(who)) {
            if (nearSince < 0) nearSince = ticks;
            endWalk();
            golem.getNavigation().stop();
            golem.getLookControl().setLookAt(who, 30, 30);
            // Until the old one is used up it stands by, with the new one in its hands.
            if (!now || !turnTo(who.getX(), who.getZ())) return;
            if (collects) {
                askForGoods(errand, ctx);
                return;
            }
            loads().plan(golem.getUUID(), LoadLog.Kind.GIVE, GolemLoads.Place.villager(who), load());
            golem.play(CopperMove.HAND_OVER);
            if (meal) hold(who, CopperMove.HAND_OVER.does + 6, null, ItemStack.EMPTY);
            doing = Doing.HANDS;
            return;
        }
        // Between two pieces of work with the golem nearly there: he stops for the last steps, or he would be at the next one by then.
        if (collects && now && level && away < NEAR && golem.hasLineOfSight(who)) {
            if (++waitedFor > STOPS_FOR_IT) {
                giveUp(errand, "does not get to them");
                return;
            }
            hold(who, 10, null, ItemStack.EMPTY);
        }
        turning = 0;
        State state = walksTo(village, NavGraph.feetCell(who), golem.errandSpeed(errand.urgent || away > 6 || now), true);
        asNearAsItGets = state == State.THERE;
        if (state == State.NO_WAY || state == State.THERE && !level) giveUp(errand, "no way to them");
    }

    private void hold(NpcEntity who, int ticks, @Nullable VillagerAnimationState move, ItemStack goods) {
        GolemHold.begin(who, golem, ticks, move, goods);
        held = who;
    }

    /** Both arms up: he stops for a moment and gives it his largest pile. */
    private void askForGoods(Errand errand, Activity.Context ctx) {
        ItemStack goods = GolemCollect.load(ctx);
        StorageBuilding to = goods.isEmpty() ? null : GolemCollect.roomFor(ctx, goods);
        BlockPos into = to == null ? null : to.bestChestFor(level(), goods, pos -> true);
        if (into == null) {
            finished();
            return;
        }
        errand.to = to;
        loads().plan(golem.getUUID(), LoadLog.Kind.TAKE, GolemLoads.Place.villager(errand.who, to.primaryContainerPos(level(), into)), goods);
        golem.play(CopperMove.TAKE);
        hold(errand.who, CopperMove.TAKE.ticks, GolemHold.moveFor(golem), goods);
        doing = Doing.HANDS;
    }

    private void takeOver(Errand errand, VillageManager village) {
        NpcEntity who = errand.who;
        Activity.Context ctx = GolemErrands.contextOf(village, level(), who);
        if (ctx == null || !who.isAlive() || who.isSleeping() || who.distanceToSqr(golem) > 3 * 3) {
            loads().cancel(golem.getUUID());
            return;
        }
        int got = loads().receive(golem.getUUID(), stack -> GolemCollect.handsOver(ctx, stack));
        if (got > 0) {
            errand.took = true;
            nearSince = -1;
            chests = 0;
            golem.playSound(SoundEvents.ITEM_PICKUP, 0.3F, 1.0F);
            ctx.brain().diary().log(VillagerDiary.ts(level()) + " work  a copper golem took " + got + "x " + load().getItem().getDescriptionId() + " to storage");
        } else GolemCollect.failed(who);
        GolemHold.given(who);
        golem.showLoad();
    }

    private void handOver(Errand errand, VillageManager village) {
        NpcEntity who = errand.who;
        Activity.Context ctx = GolemErrands.contextOf(village, level(), who);
        if (ctx == null || !who.isAlive() || who.distanceToSqr(golem) > 3 * 3) {
            loads().cancel(golem.getUUID());
            return;
        }
        int went = loads().give(golem.getUUID(), stack -> {
            int count = stack.getCount();
            if (errand.kind == Errand.Kind.SUPPLY) return who.getInventory().capacityFor(stack) >= count && who.getInventory().addItem(stack) ? count : 0;
            if (errand.kind == Errand.Kind.MEAL) {
                int fits = Math.min(count, who.getInventory().capacityFor(stack));
                return fits > 0 && who.getInventory().addItem(stack.copyWithCount(fits)) ? fits : 0;
            }
            return errand.need.canPlaceAcquiredTool(ctx, stack) && errand.need.placeAcquiredTool(ctx, stack) ? count : 0;
        });
        if (went > 0) {
            golem.playSound(SoundEvents.ITEM_PICKUP, 0.3F, 1.2F);
            if (errand.giver != null && errand.kind == Errand.Kind.MEAL) PlayerGifts.broughtFood(ctx, errand.giver, errand.what);
            else if (errand.giver != null) PlayerGifts.brought(who, errand.giver, errand.what.getItem());
            if (errand.kind == Errand.Kind.MEAL) {
                ctx.brain().golemBroughtFood(ctx, went, errand.what);
                com.alex.test.village.brain.DiaryMoments.did(errand.who, com.alex.test.village.brain.DiaryMoments.What.GOLEM_LUNCH, null);
            }
        } else errand.off = true;
        golem.showLoad();
    }

    /** Turns on the spot; true once it faces that way. */
    private boolean turnTo(double x, double z) {
        float want = (float) (Mth.atan2(z - golem.getZ(), x - golem.getX()) * Mth.RAD_TO_DEG) - 90;
        float left = Mth.wrapDegrees(want - golem.yBodyRot);
        float yaw = golem.yBodyRot + Mth.clamp(left, -18, 18);
        golem.setYRot(yaw);
        golem.setYBodyRot(yaw);
        golem.setYHeadRot(yaw);
        return Math.abs(left) < 6 || ++turning > 30;
    }
}
