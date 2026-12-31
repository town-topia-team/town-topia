package com.alex.test.village.golem;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.IronGolem;

/**
 * Minecraft's own "whoever hits it has it to deal with", but not for one it may not go after: out of the village, or on a roof where it has tried long
 * enough. Minecraft's keeps the shooter in mind and makes it the target again and again.
 */
final class GolemHurtByGoal extends HurtByTargetGoal {

    private final GolemHome home;

    GolemHurtByGoal(IronGolem golem, GolemHome home) {
        super(golem);
        this.home = home;
    }

    @Override
    public boolean canUse() {
        LivingEntity by = mob.getLastHurtByMob();
        return by != null && home.mayChase(by) && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity now = mob.getTarget() != null ? mob.getTarget() : targetMob;
        return now != null && home.mayChase(now) && super.canContinueToUse();
    }
}
