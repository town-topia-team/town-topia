package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.raid.RaidManager;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * A guard empties the bottle of strength the cleric gave him ({@link FightPotions}): in a raid's attack, when the first
 * raider comes into sight but is not on him yet. With one on him already he drinks it off between two blows.
 */
public final class StrengthDrink {

    private static final VillagerAnimationState CLIP = VillagerAnimationState.PATIENT_GULP;
    /** Raiders this near: it lasts a quarter of a minute, and the move takes him three seconds. */
    private static final double COMING = 16.0;
    /** A raider this near leaves him no time to stand and drink. */
    private static final double ON_HIM = 7.0;
    private static final int LOOK_TICKS = 10;

    /** Ticks into the move, -1 while he is not at it. */
    private int ticks = -1;
    private int blend;

    /** @return true while he stands there drinking */
    public boolean tick(Activity.Context ctx) {
        NpcEntity guard = ctx.npc();
        if (ticks < 0) {
            if ((guard.tickCount + guard.getId()) % LOOK_TICKS != 0 || !FightPotions.hasStrength(guard)
                    || ctx.mgr().raids().stage() != RaidManager.Stage.ASSAULT) return false;
            Mob raider = nearestRaider(ctx);
            if (raider == null) return false;
            if (raider.distanceToSqr(guard) < ON_HIM * ON_HIM) {
                empty(ctx);
                return false;
            }
            blend = ClericMoves.blend(guard.getAnimation(), CLIP);
            ctx.model().stopMoving();
            guard.setRunning(false);
            guard.setShieldRaised(false);
            guard.setCookProp(PotionOrders.bottle(PotionKind.STRENGTH));
            guard.startWorkAnimation(CLIP, 1f);
            ticks = 0;
            return true;
        }
        ticks++;
        boolean drunk = !FightPotions.hasStrength(guard);
        if (guard.getAnimation() != CLIP || ticks >= blend + ClericMoves.ticks(CLIP)) {
            stop(ctx);
            return false;
        }
        guard.holdStillForAnimation();
        if (!drunk && ticks >= blend + ClericMoves.GULP_DOWN) empty(ctx);
        // The rest of it, the shudder and the thump on the chest, only while nobody is on him.
        if (ticks % 5 == 0 && isPressed(ctx)) {
            if (FightPotions.hasStrength(guard)) empty(ctx);
            stop(ctx);
            return false;
        }
        return true;
    }

    private boolean isPressed(Activity.Context ctx) {
        Mob raider = nearestRaider(ctx);
        return raider != null && raider.distanceToSqr(ctx.npc()) < (ON_HIM - 2) * (ON_HIM - 2);
    }

    private static void empty(Activity.Context ctx) {
        NpcEntity guard = ctx.npc();
        FightPotions.drink(guard);
        ctx.level().playSound(null, guard.getX(), guard.getY(), guard.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.7f, 0.9f);
        ctx.level().sendParticles(ParticleTypes.ANGRY_VILLAGER, guard.getX(), guard.getY(1.05), guard.getZ(), 2, 0.25, 0.1, 0.25, 0.0);
        com.alex.test.village.brain.DiaryWork.count(ctx, "STRONG", 1);
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " GUARD drank his potion of strength");
    }

    @Nullable
    private static Mob nearestRaider(Activity.Context ctx) {
        NpcEntity guard = ctx.npc();
        Mob best = null;
        double nearest = COMING * COMING;
        for (java.util.UUID id : ctx.mgr().raids().raiderIds()) {
            if (!(ctx.level().getEntity(id) instanceof Mob raider) || !raider.isAlive()) continue;
            double off = raider.distanceToSqr(guard);
            if (off >= nearest) continue;
            nearest = off;
            best = raider;
        }
        return best;
    }

    public void stop(Activity.Context ctx) {
        if (ticks < 0) return;
        ticks = -1;
        ctx.npc().setCookProp(ItemStack.EMPTY);
        if (ctx.npc().getAnimation() == CLIP) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }
}
