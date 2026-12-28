package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.villagers.cleric.ClericMoves;
import com.alex.test.village.villagers.cleric.settings.ClericSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * A cleric sheltering from an alarm keeps healing: a bottle for itself first
 * if it needs one, then for anyone it can throw at from where it stands. It
 * never walks for it; the alarm says stay in.
 */
public final class ClericShelterCare {

    private static final int CHECK_TICKS = 20;
    private static final long KEPT_REST_TICKS = 20L * 5L;

    @Nullable private ClericMove move;
    private final ClericMoves.Deck throwDeck = ClericMoves.Deck.ofThrows();
    private int check;

    /** Called every tick the cleric spends settled in its shelter. */
    public void tick(Activity.Context ctx) {
        if (move != null) {
            if (move.tick(ctx)) {
                // It walks nowhere from here: the next throw would end like this one.
                if (move instanceof ThrowBottle thrown && thrown.kept()) {
                    ClericCare.markUnreachable(ctx.npc(), thrown.patientId(), ctx.level().getGameTime(), KEPT_REST_TICKS);
                }
                move.stop(ctx);
                move = null;
                check = 0;
            }
            return;
        }
        if (--check > 0) return;
        check = CHECK_TICKS;
        ProfessionSettings settings = ClericCare.settings(ctx.npc());
        if (!settings.getBool(ClericSettingsSchema.WORK_ENABLED)) return;
        int level = ctx.brain().clericSkillLevel();
        if (ClericActivity.shouldDrinkIndoors(ctx, level)) {
            ctx.npc().setActivityLabel("drinking a potion");
            move = ClericGesture.drink(ctx, level);
            return;
        }
        // Guards sheltering or fighting at the door still get the battle blessing.
        if (BattleBlessing.isDue(ctx, settings)) {
            move = ClericGesture.blessing(ctx, settings, level);
            return;
        }
        LivingEntity patient = ClericCare.pickForBottle(ctx, settings, level, false);
        if (patient != null) {
            ctx.npc().setActivityLabel("healing " + ClericCare.nameOf(patient));
            move = new ThrowBottle(ctx, patient, level, settings, throwDeck);
        }
    }

    /** The shelter ended or was interrupted mid-throw. */
    public void stop(Activity.Context ctx) {
        if (move != null) move.stop(ctx);
        move = null;
    }
}
