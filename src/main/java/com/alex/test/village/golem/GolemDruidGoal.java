package com.alex.test.village.golem;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;

import java.util.EnumSet;

/** A Druid's golem grows back a little by itself, up to half its health. Holds nothing else up: it never runs. */
final class GolemDruidGoal extends Goal {

    /** One heart's half every ten seconds. */
    private static final int EVERY = 200;

    private final IronGolem golem;
    private final VillageGolem own;
    private int nextAt;

    GolemDruidGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextAt) return false;
        nextAt = golem.tickCount + EVERY;
        if (own.waker() == GolemWaker.DRUID && golem.isAlive()
                && golem.getHealth() < golem.getMaxHealth() * SculptorBalance.DRUID_MENDS_ITSELF_UP_TO) own.mend(1);
        return false;
    }
}
