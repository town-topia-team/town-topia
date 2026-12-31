package com.alex.test.village.golem;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.SnowGolem;

import java.util.EnumSet;

/** Its first moments and the shake after being mended belong to it alone, unless there is an enemy. */
final class SnowGolemStillGoal extends Goal {

    private final VillageSnowGolem own;
    private final SnowGolem golem;

    SnowGolemStillGoal(VillageSnowGolem own, SnowGolem golem) {
        this.own = own;
        this.golem = golem;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        // In a snowball contest it shakes off a hit and goes on playing.
        return golem.getTarget() == null && (own.move() == SnowMove.WAKE || own.move() == SnowMove.MENDED && com.alex.test.village.golem.day.SnowballContest.of(golem) == null);
    }

    @Override
    public void start() {
        golem.getNavigation().stop();
    }
}
