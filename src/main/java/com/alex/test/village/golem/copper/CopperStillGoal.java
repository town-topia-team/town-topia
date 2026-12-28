package com.alex.test.village.golem.copper;

import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** It walks nowhere while it wakes, thaws or is glad to be mended, nor while the Sculptor works on it where it stands. */
public final class CopperStillGoal extends Goal {

    private final CopperGolemEntity golem;

    public CopperStillGoal(CopperGolemEntity golem) {
        this.golem = golem;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        CopperMove move = golem.move();
        return move == CopperMove.WAKE || move == CopperMove.MENDED || move == CopperMove.THAW || golem.isSeenToOnTheSpot();
    }

    @Override
    public void start() {
        golem.getNavigation().stop();
    }
}
