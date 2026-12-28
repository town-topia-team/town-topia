package com.alex.test.village.golem;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.animal.IronGolem;

/** Minecraft's own chase and swing, but each time it could swing its next move is drawn, and often that is another one. */
final class GolemMeleeGoal extends MeleeAttackGoal {

    private final IronGolem golem;
    private final GolemFightGoal fight;

    GolemMeleeGoal(IronGolem golem, GolemFightGoal fight) {
        super(golem, 1.0, true);
        this.golem = golem;
        this.fight = fight;
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        if (fight.isResting() || fight.isAsked()) return;
        if (canPerformAttack(target) && !fight.swingsNow(target)) return;
        boolean hits = canPerformAttack(target);
        super.checkAndPerformAttack(target);
        if (hits && target.isAlive()) fight.runePush(target);
    }
}
