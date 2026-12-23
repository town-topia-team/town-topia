package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.stall.StallPlan;
import com.alex.test.entity.merchant.stall.Tile;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.villagers.tradesman.SellBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * One barrel of the stall worked at with a move of his: beside it, on the middle of the cell, the lid open. Which move
 * and from where: {@link SoloMoves}. It moves no goods: {@link TradesmanActivity} does, when {@link #tick} says so, or
 * at once if this is off. {@link #end} puts lid, hand and body right again, whenever it comes.
 */
final class BarrelAct {

    /** BUSY: go on. HAND_OVER, once: goods or emeralds change places now. DONE: over. OFF: it did not or cannot go on. */
    enum Step { BUSY, HAND_OVER, DONE, OFF }

    /** The clips are made for the middle of the cell; pushed further off than the second, he stops. */
    private static final double MIDDLE = 0.25, PUSHED_OFF = 0.5;
    /** An open lid is somebody's while a player is this near, whatever window he has open. */
    private static final double SOMEONE_NEAR = 8.0;

    private final BlockPos barrel, stand;
    private final boolean paying;
    private final VillagerAnimationState clip;
    private final CraftingStation station;
    private final long giveUpAt;
    private boolean settled, handedOver, lidIsMine;
    /** World time his move began, or -1. World time, because a sad villager's work skips ticks and his clips do not. */
    private long since = -1;

    private BarrelAct(BlockPos barrel, BlockPos stand, boolean paying, VillagerAnimationState clip, long giveUpAt) {
        this.barrel = barrel;
        this.stand = stand;
        this.paying = paying;
        this.clip = clip;
        this.giveUpAt = giveUpAt;
        station = new CraftingStation(barrel);
    }

    /** Null: no move fits this barrel now, or nobody is there to see it. {@code plainAway}: how far he would go without one. */
    @Nullable
    static BarrelAct plan(Activity.Context ctx, BlockPos barrel, boolean paying, @Nullable VisitorEntity merchant, double plainAway) {
        SoloMoves.Stand at = stand(ctx, barrel, merchant, plainAway, null);
        if (at == null) return null;
        long walk = 60 + (long) (at.cell().away() * 20);
        return new BarrelAct(barrel, barrel.offset(at.cell().x(), 0, at.cell().z()), paying,
                SoloMoves.clip(at.way(), paying), ctx.level().getGameTime() + walk);
    }

    BlockPos stand() { return stand; }

    boolean arrived(Activity.Context ctx) { return NavGraph.feetCell(ctx.npc()).equals(stand); }

    /** On his way there for longer than it is worth. */
    boolean late(Activity.Context ctx) { return since < 0 && ctx.level().getGameTime() > giveUpAt; }

    boolean handedOver() { return handedOver; }

    /** One tick, once he has walked there. {@code good}: what he would take out first; nothing: he does not dive. */
    Step tick(Activity.Context ctx, @Nullable VisitorEntity merchant, Supplier<ItemStack> good) {
        NpcEntity npc = ctx.npc();
        if (since < 0) return begin(ctx, merchant, good);
        BlockState state = ctx.level().getBlockState(barrel);
        if (!state.is(Blocks.BARREL) || offMiddle(npc) > PUSHED_OFF) return Step.OFF;
        npc.holdStillForAnimation();
        CraftingStation.face(npc, barrel);
        if (!state.getValue(BarrelBlock.OPEN)) {            // a player looked in and shut it over his head
            ctx.level().setBlock(barrel, state.setValue(BarrelBlock.OPEN, true), Block.UPDATE_ALL);
            lidIsMine = true;
        }
        long ticks = ctx.level().getGameTime() - since;
        if (!handedOver && ticks >= SoloMoves.handOver(paying)) {
            handedOver = true;
            return Step.HAND_OVER;
        }
        return ticks >= SoloMoves.ticks(clip) ? Step.DONE : Step.BUSY;
    }

    private Step begin(Activity.Context ctx, @Nullable VisitorEntity merchant, Supplier<ItemStack> good) {
        if (!arrived(ctx)) return Step.OFF;
        if (!settled) {
            settled = station.settle(ctx, stand);
            return Step.BUSY;
        }
        // Once more, as it is now: the merchant may have laid his goods on it meanwhile.
        SoloMoves.Stand now = stand(ctx, barrel, merchant, 0, stand);
        if (offMiddle(ctx.npc()) > MIDDLE || now == null || SoloMoves.clip(now.way(), paying) != clip) return Step.OFF;
        ItemStack shown = paying ? ItemStack.EMPTY : good.get();
        if (!paying && shown.isEmpty() || !station.tryClaim(ctx)) return Step.OFF;      // empty, or another one has his head in it
        since = ctx.level().getGameTime();
        lidIsMine = !playerLooksIn(ctx.level(), barrel);
        if (lidIsMine) StorageContainers.setOpen(ctx.level(), barrel, true);
        ctx.npc().holdStillForAnimation();
        CraftingStation.face(ctx.npc(), barrel);
        ctx.npc().setCookProp(shown);
        ctx.npc().setAnimation(clip);
        return Step.BUSY;
    }

    /** Over, or broken off at any moment: lid shut unless a player looks in, nothing in his hand, on his feet. */
    void end(Activity.Context ctx) {
        station.release(ctx);
        if (since < 0) return;
        since = -1;
        if (lidIsMine && !playerLooksIn(ctx.level(), barrel)) shut(ctx.level(), barrel);
        lidIsMine = false;
        ctx.npc().setCookProp(ItemStack.EMPTY);
        if (ctx.npc().getAnimation() == clip) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    /** The world was closed in the middle of a move: the lid was saved open. Nobody at it, nobody near: shut. */
    static void shutForgotten(Activity.Context ctx, BlockPos barrel) {
        if (isOpen(ctx.level(), barrel) && ctx.mgr().getClaims().holder(barrel) == null
                && !ctx.level().hasNearbyAlivePlayer(barrel.getX() + 0.5, barrel.getY() + 0.5, barrel.getZ() + 0.5, SOMEONE_NEAR))
            shut(ctx.level(), barrel);
    }

    private static void shut(ServerLevel level, BlockPos barrel) {
        if (isOpen(level, barrel)) StorageContainers.setOpen(level, barrel, false);
    }

    private static boolean isOpen(ServerLevel level, BlockPos barrel) {
        if (!level.isLoaded(barrel)) return false;
        BlockState state = level.getBlockState(barrel);
        return state.is(Blocks.BARREL) && state.getValue(BarrelBlock.OPEN);
    }

    private static boolean playerLooksIn(ServerLevel level, BlockPos barrel) {
        var box = SellBox.container(level, barrel);
        return box != null && level.players().stream()
                .anyMatch(player -> !player.isSpectator()                      // the game's own lid does not count them either
                        && player.containerMenu instanceof ChestMenu menu && menu.getContainer() == box);
    }

    private double offMiddle(NpcEntity npc) {
        return Math.hypot(npc.getX() - stand.getX() - 0.5, npc.getZ() - stand.getZ() - 0.5);
    }

    // =========================================================================
    // What the barrel looks like
    // =========================================================================

    /** {@link SoloMoves#stand} for the barrel as it is now; {@code only}: from this cell or not at all. */
    @Nullable
    private static SoloMoves.Stand stand(Activity.Context ctx, BlockPos barrel, @Nullable VisitorEntity merchant,
                                         double plainAway, @Nullable BlockPos only) {
        BlockState state = ctx.level().getBlockState(barrel);
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || !state.is(Blocks.BARREL)) return null;
        Direction lid = state.getValue(BarrelBlock.FACING);
        StallPlan stall = merchant == null ? null : merchant.stallVisit().plan();
        int air = 0;
        while (air < 2 && ctx.level().getBlockState(barrel.above(air + 1)).isAir()) air++;
        return SoloMoves.stand(TradesmanActivity.watched(ctx), lid.getStepX(), lid.getStepY(), lid.getStepZ(), air,
                inTheWay(ctx, barrel, lid, stall), cells(ctx, graph, barrel, merchant, stall, only), plainAway);
    }

    private static List<SoloMoves.Cell> cells(Activity.Context ctx, NavGraph graph, BlockPos barrel, @Nullable VisitorEntity merchant,
                                              @Nullable StallPlan stall, @Nullable BlockPos only) {
        List<SoloMoves.Cell> cells = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos feet = barrel.relative(side);
            if (only != null && !only.equals(feet)) continue;
            Tile tile = new Tile(feet.getX(), feet.getZ());
            if (stall != null && (stall.goods().contains(tile) || stall.frame().stand().equals(tile))) continue;
            if (!TradesmanActivity.allowedStand(ctx, feet) && (merchant == null || !merchant.isCounterSpot(feet))) continue;
            for (NavNode node : graph.nodesInBox(feet, 0, 1)) {
                if (!node.feetPos().equals(feet) || !TradesmanActivity.freeCell(ctx, node)) continue;
                if (!NavGraph.feetCell(ctx.npc()).equals(feet) && !ctx.model().canReach(graph, feet)) continue;
                int headroom = 0;
                while (headroom < 3 && open(ctx, feet.above(headroom))) headroom++;
                Direction left = side.getClockWise(), right = side.getCounterClockWise();
                cells.add(new SoloMoves.Cell(side.getStepX(), side.getStepZ(), node.standY - barrel.getY(), headroom,
                        open(ctx, feet.relative(side)) && open(ctx, feet.relative(side).above()),
                        open(ctx, feet.relative(left)) && open(ctx, feet.relative(left).above())
                                && open(ctx, feet.relative(right)) && open(ctx, feet.relative(right).above()),
                        Math.sqrt(ctx.npc().distanceToSqr(feet.getX() + 0.5, node.standY, feet.getZ() + 0.5))));
            }
        }
        return cells;
    }

    private static boolean open(Activity.Context ctx, BlockPos pos) {
        BlockState state = ctx.level().getBlockState(pos);
        return state.getCollisionShape(ctx.level(), pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /** The merchant's goods lie on this barrel or will, somebody stands on it, or a frame hangs where the hands go. */
    private static boolean inTheWay(Activity.Context ctx, BlockPos barrel, Direction lid, @Nullable StallPlan stall) {
        if (lid != Direction.UP) return !ctx.level().getEntitiesOfClass(HangingEntity.class, new AABB(barrel).inflate(0.1),
                frame -> frame.getDirection() == lid).isEmpty();
        if (stall != null && stall.layout().needsBarrel()
                && stall.frame().barrel().equals(new Tile(barrel.getX(), barrel.getZ()))) return true;
        AABB over = new AABB(barrel).move(0, 1, 0).expandTowards(0, 1, 0).inflate(0.1, 0, 0.1);
        return !ctx.level().getEntities(ctx.npc(), over,
                other -> other.isAlive() && !(other instanceof ItemEntity) && !(other instanceof ExperienceOrb)).isEmpty();
    }
}
