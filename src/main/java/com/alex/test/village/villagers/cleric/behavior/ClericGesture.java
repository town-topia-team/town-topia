package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.HealingBottleEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.cleric.ClericBalance;
import net.minecraft.sounds.SoundSource;

import java.util.function.Consumer;

/**
 * A move the cleric makes by itself, standing still: a bottle for its own
 * wounds, the blessing, a flinch, the sign after a saved life. Broken off
 * before its moment, nothing has happened and nothing is used up.
 */
final class ClericGesture implements ClericMove {

    private final VillagerAnimationState state;
    private final int at, end;
    private final Consumer<Activity.Context> moment;
    private int ticks;

    private ClericGesture(Activity.Context ctx, VillagerAnimationState state, int into, int length, Consumer<Activity.Context> moment) {
        NpcEntity cleric = ctx.npc();
        this.state = state;
        int blend = ClericMoves.blend(cleric.getAnimation(), state);
        this.at = blend + into;
        this.end = blend + length;
        this.moment = moment;
        ctx.model().stopMoving();
        cleric.setRunning(false);
        cleric.startWorkAnimation(state, 1f);
    }

    /** Drinks one of its own bottles. */
    static ClericGesture drink(Activity.Context ctx, int level) {
        return new ClericGesture(ctx, VillagerAnimationState.CLERIC_DRINK, ClericMoves.DRINK_GULP,
                ClericMoves.ticks(VillagerAnimationState.CLERIC_DRINK), now -> {
            NpcEntity cleric = now.npc();
            boolean strong = ClericBottles.isPotionNext(cleric, level, cleric.getHealth() <= cleric.getMaxHealth() * 0.5f);
            if (!ClericBottles.take(cleric, level, strong)) return;
            float healed = HealingBottleEntity.give(cleric, ClericCare.potion(level, strong));
            ClericCare.countHeal(now.mgr(), cleric, "own bottle", now.level());
            now.level().playSound(null, cleric.getX(), cleric.getY(), cleric.getZ(), SoundEvents.GENERIC_DRINK,
                    SoundSource.NEUTRAL, 0.6f, 1.0f);
            now.level().sendParticles(ParticleTypes.HEART, cleric.getX(), cleric.getY(1.0), cleric.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
            now.brain().diary().log(VillagerDiary.ts(now.level()) + String.format(" CLERIC drank a bottle, +%.1f hp (%.1f/%.1f, %d left)",
                    healed, cleric.getHealth(), cleric.getMaxHealth(), ClericBottles.left(cleric, level)));
        });
    }

    /** Reads the battle blessing from its book; it takes hold as the arm sweeps over the guards. */
    static ClericGesture blessing(Activity.Context ctx, ProfessionSettings settings, int level) {
        return new ClericGesture(ctx, VillagerAnimationState.CLERIC_BLESSING, ClericMoves.BLESSING_SWEEP,
                ClericMoves.ticks(VillagerAnimationState.CLERIC_BLESSING), now -> BattleBlessing.tryBless(now, settings, level));
    }

    /** Shot at: ducks behind its arm, then runs on ({@link ClericActivity}). Cut before the clip has settled again. */
    static ClericGesture flinch(Activity.Context ctx) {
        return new ClericGesture(ctx, VillagerAnimationState.CLERIC_FLINCH, 0, 12, now -> {});
    }

    /** A move at the brewing stand ({@link Brewing}). */
    static ClericGesture brewing(Activity.Context ctx, VillagerAnimationState state, int at, Consumer<Activity.Context> moment) {
        return new ClericGesture(ctx, state, at, ClericMoves.ticks(state), moment);
    }

    /** The end of the morning prayer: palms together, then his arms open to everybody. */
    static ClericGesture prayer(Activity.Context ctx, Consumer<Activity.Context> bless) {
        return new ClericGesture(ctx, VillagerAnimationState.CLERIC_PRAYER_BLESS, ClericMoves.PRAYER_OPEN,
                ClericMoves.ticks(VillagerAnimationState.CLERIC_PRAYER_BLESS), bless);
    }

    /** Puts a potion of strength down beside a guard who is asleep, without waking him ({@link FightPotions}). */
    static ClericGesture bedside(Activity.Context ctx, NpcEntity guard) {
        ctx.npc().setCookProp(PotionOrders.bottle(PotionKind.STRENGTH));
        return new ClericGesture(ctx, VillagerAnimationState.CLERIC_GIVE, ClericMoves.GIVE_GONE,
                ClericMoves.ticks(VillagerAnimationState.CLERIC_GIVE), now -> {
            if (!guard.isAlive() || !FightPotions.handOver(now.npc(), guard)) return;
            String name = ClericCare.nameOf(guard);
            now.brain().diary().log(VillagerDiary.ts(now.level()) + " CLERIC left a potion of strength at the bed of " + name);
            now.brain().onClericCare(now, ClericBalance.POINTS_STRENGTH, "strength for " + name);
        });
    }

    /** The sign it makes after Guardian Angel saved somebody. */
    static ClericGesture angel(Activity.Context ctx) {
        return new ClericGesture(ctx, VillagerAnimationState.CLERIC_ANGEL, 0,
                ClericMoves.ticks(VillagerAnimationState.CLERIC_ANGEL), now -> {});
    }

    @Override
    public boolean tick(Activity.Context ctx) {
        // Stopped by a player's screen: the clip is gone, and what had not happened yet does not.
        if (ctx.npc().getAnimation() != state) return true;
        ctx.npc().holdStillForAnimation();
        if (++ticks == at) moment.accept(ctx);
        return ticks >= end;
    }

    @Override
    public void stop(Activity.Context ctx) {
        if (state == VillagerAnimationState.CLERIC_GIVE) ctx.npc().setCookProp(ItemStack.EMPTY);
        if (ctx.npc().getAnimation() == state) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }
}
