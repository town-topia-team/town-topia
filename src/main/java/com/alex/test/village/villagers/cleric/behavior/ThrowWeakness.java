package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.HealingBottleEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.farawake.FarExtras;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.PatientPace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** A bottle of weakness, thrown hard and angrily at the monster that hits hardest ({@link FightPotions#foeToWeaken}). */
final class ThrowWeakness implements ClericMove {

    private static final VillagerAnimationState CLIP = VillagerAnimationState.CLERIC_THROW_HARD;

    private final Mob foe;
    private final int releaseAt, endAt;
    private final PatientPace pace = new PatientPace();
    private int ticks;
    private boolean released;

    ThrowWeakness(Activity.Context ctx, Mob foe) {
        NpcEntity cleric = ctx.npc();
        this.foe = foe;
        int blend = ClericMoves.blend(cleric.getAnimation(), CLIP);
        this.releaseAt = blend + ClericMoves.HARD_RELEASE;
        this.endAt = blend + ClericMoves.ticks(CLIP);
        ctx.model().stopMoving();
        cleric.setRunning(false);
        cleric.startWorkAnimation(CLIP, 1f);
        NpcUiInteractionHandler.faceEntity(cleric, foe, true);
        pace.see(foe.getX(), foe.getZ());
    }

    static boolean canReach(ServerLevel level, NpcEntity cleric, Mob foe) {
        return HealingBottleEntity.isClear(level, cleric, FightPotions.shoulder(cleric), foe);
    }

    @Override
    public boolean tick(Activity.Context ctx) {
        ticks++;
        NpcEntity cleric = ctx.npc();
        if (cleric.getAnimation() != CLIP) return true;
        cleric.holdStillForAnimation();
        if (released) return ticks >= endAt;
        // Down already, or weakened by another cleric: the bottle stays in the satchel.
        if (!FightPotions.isWorthWeakening(foe) || foe.isRemoved()) return true;
        NpcUiInteractionHandler.faceEntity(cleric, foe, true);
        pace.see(foe.getX(), foe.getZ());
        if (ticks < releaseAt) return false;
        released = true;
        Vec3 from = ThrowBottle.hand(cleric, CLIP), shoulder = FightPotions.shoulder(cleric);
        if (!HealingBottleEntity.isFree(ctx.level(), cleric, shoulder, from) || !HealingBottleEntity.isClear(ctx.level(), cleric, from, foe)) from = shoulder;
        if (from == shoulder && !canReach(ctx.level(), cleric, foe)) return true;
        if (!FightPotions.takeWeakness(cleric, ctx.level().getGameTime())) return true;
        HealingBottleEntity bottle = HealingBottleEntity.throwAt(ctx.level(), cleric, from, foe, pace,
                HealingBottleEntity.Potion.weakness(ClericBalance.WEAKNESS_TICKS, ClericBalance.SPLASH_RADIUS), FightPotions::isFoe, landing -> onLanded(ctx, landing));
        FarExtras.trackShot(bottle, cleric);
        return false;
    }

    private void onLanded(Activity.Context ctx, HealingBottleEntity.Landing landing) {
        NpcEntity cleric = ctx.npc();
        if (!cleric.isAlive()) return;
        boolean hit = landing.reached().stream().anyMatch(one -> one.who() == foe);
        String name = foe.getType().getDescription().getString();
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + String.format(" CLERIC weakness for %s %s, %d reached (%d left)", name, hit ? "reached him" : "MISSED",
                landing.reached().size(), FightPotions.weakness(cleric)));
        if (!landing.reached().isEmpty()) ctx.brain().onClericCare(ctx, ClericBalance.POINTS_WEAKNESS, "weakness on " + name);
    }

    @Override
    public void stop(Activity.Context ctx) {
        if (ctx.npc().getAnimation() == CLIP) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }
}
