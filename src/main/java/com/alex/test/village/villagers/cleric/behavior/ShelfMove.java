package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import net.minecraft.world.item.ItemStack;

/** Standing before the shelf: one bottle held up to the light, the lid open, all three in, the lid shut. */
final class ShelfMove implements ClericMove {

    private final NpcEntity cleric;
    private final OrderShelf shelf;
    private final OrderWork.Job job;
    private final VillagerAnimationState shows;
    private final int blend;
    private int ticks;
    private boolean open;

    ShelfMove(Activity.Context ctx, OrderShelf shelf, OrderWork.Job job) {
        this.cleric = ctx.npc();
        this.shelf = shelf;
        this.job = job;
        this.shows = shelf.high() ? VillagerAnimationState.CLERIC_BREW_POUR_HIGH : VillagerAnimationState.CLERIC_SHELF;
        this.blend = ClericMoves.blend(cleric.getAnimation(), shows);
        ctx.model().stopMoving();
        cleric.setRunning(false);
        cleric.setCookProp(PotionOrders.bottle(job.kind()));
        cleric.startWorkAnimation(shows, 1f);
    }

    @Override
    public boolean tick(Activity.Context ctx) {
        if (cleric.getAnimation() != shows) return true;
        cleric.holdStillForAnimation();
        int at = ++ticks - blend;
        if (at == ClericMoves.SHELF_OPEN) lid(ctx, true);
        if (at == ClericMoves.SHELF_SET) put(ctx);
        if (at == ClericMoves.SHELF_SHUT) lid(ctx, false);
        return at >= ClericMoves.ticks(shows);
    }

    private void put(Activity.Context ctx) {
        // Filled up or gone since it set out: it keeps them and looks for another one.
        if (!OrderWork.isAt(cleric, OrderWork.Stage.BOTTLES)
                || !shelf.put(ctx.level(), PotionOrders.bottles(job.order(), job.kind(), job.forWhom()))) return;
        OrderWork.clear(cleric);
        PotionOrders.get(ctx.level().getServer()).shelved(ctx.mgr().getVillageId(), job.order());
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " CLERIC put 3x " + job.kind().potion + " on the shelf " + shelf.chest().toShortString()
                + (job.forWhom().isEmpty() ? "" : " for " + job.forWhom()));
    }

    private void lid(Activity.Context ctx, boolean opens) {
        if (open == opens || !ctx.level().isLoaded(shelf.chest())) return;
        open = opens;
        StorageContainers.setOpen(ctx.level(), shelf.chest(), opens);
    }

    @Override
    public void stop(Activity.Context ctx) {
        lid(ctx, false);
        cleric.setCookProp(ItemStack.EMPTY);
        if (cleric.getAnimation() == shows) cleric.setAnimation(VillagerAnimationState.IDLE);
    }
}
