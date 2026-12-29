package com.alex.test.village.raid.toller;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.combat.GuardCombatRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

/**
 * Blows between the village's defenders and the cursed round the Toller. Nobody runs after anybody: a defender in his ring strikes a
 * cursed one within reach, and a cursed defender strikes back with half its strength. The struck cursed one lies for a while
 * ({@link CurseRules#DOWN_TICKS}); no villager dies of a cursed one's blow.
 */
public final class CursedBlows {

    private static final double REACH = 2.6;
    /** One blow in so many ticks, and what a cursed one takes of a defender's. */
    private static final int DEFENDER_EVERY = 25, CURSED_EVERY = 40;
    private static final float DEFENDER_HITS = 5, LEAST = 1.5F, MOST = 4, SPARES_UNDER = 6;

    private CursedBlows() {}

    /** A defender in the ring with its hands free; true: it has struck. */
    public static boolean strikeCursed(VillageManager village, ServerLevel level, NpcEntity npc) {
        if (npc.getProfession() == Profession.ARCHER || npc.getProfession() == Profession.MAGE || !isTurn(npc, DEFENDER_EVERY)) return false;
        NpcEntity best = null;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity one = model.puppet();
            if (one == null || one == npc || !one.isCursed() || one.curse().isCuring() || !isWithin(npc, one) || one.knockedDown() != null) continue;
            if (best == null || one.distanceToSqr(npc) < best.distanceToSqr(npc)) best = one;
        }
        if (best == null) return false;
        blow(npc, best, DEFENDER_HITS);
        return true;
    }

    /** A cursed defender beside him: at a player first, then at who stands in his ring. */
    public static void strikeBack(VillageManager village, ServerLevel level, NpcEntity cursed) {
        if (!cursed.getProfession().isGuardLike() || cursed.knockedDown() != null || !isTurn(cursed, CURSED_EVERY)) return;
        LivingEntity at = target(village, level, cursed);
        if (at == null) return;
        double hits = cursed.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? cursed.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0;
        blow(cursed, at, Math.max(LEAST, Math.min(MOST, (float) hits * CurseRules.STRENGTH)));
    }

    @Nullable
    private static LivingEntity target(VillageManager village, ServerLevel level, NpcEntity cursed) {
        for (Player player : level.players()) if (!player.isCreative() && !player.isSpectator() && isWithin(cursed, player)) return player;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity one = model.puppet();
            if (one != null && one != cursed && one.getProfession().isDefender() && !one.isCursed() && one.knockedDown() == null
                    && one.getHealth() > SPARES_UNDER && isWithin(cursed, one)) return one;
        }
        return null;
    }

    private static boolean isTurn(NpcEntity npc, int every) {
        return Math.floorMod(npc.level().getGameTime() + npc.getId() * 7L, every) == 0;
    }

    private static boolean isWithin(NpcEntity by, LivingEntity one) {
        return one.isAlive() && one.level() == by.level() && Math.abs(one.getY() - by.getY()) < 1.5 && by.distanceToSqr(one) <= REACH * REACH && by.hasLineOfSight(one);
    }

    private static void blow(NpcEntity by, LivingEntity one, float hits) {
        GuardCombatRules.face(by, one.getEyePosition());
        by.swing(InteractionHand.MAIN_HAND);
        one.hurt(by.damageSources().mobAttack(by), hits);
    }
}
