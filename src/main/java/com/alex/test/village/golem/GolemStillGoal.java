package com.alex.test.village.golem;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;

import java.util.EnumSet;

/** While it wakes up or is being mended it stays where it is: above everything else that moves it, fighting too. */
final class GolemStillGoal extends Goal {

    private final IronGolem golem;
    private final VillageGolem own;

    GolemStillGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        own.shutTheDoorBehindIt();
        return own.staysPut();
    }

    @Override
    public void start() {
        golem.getNavigation().stop();
    }

    @Override
    public boolean isInterruptable() {
        return false;
    }
}
