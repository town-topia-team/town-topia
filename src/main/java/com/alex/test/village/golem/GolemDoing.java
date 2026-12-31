package com.alex.test.village.golem;

import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.errand.GolemErrands;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;

import javax.annotation.Nullable;

/** What a golem is at, for the workshop's window. Goes over the network by its number: new ones at the end. */
public enum GolemDoing {
    NOTHING, TOOL, LUNCH, COLLECT, HAUL, BACK, FIRE, RESCUE;

    public static GolemDoing of(@Nullable AbstractGolem golem) {
        if (golem instanceof CopperGolemEntity copper) return GolemErrands.doing(copper);
        if (golem instanceof IronGolem iron) return GolemRescueGoal.at(iron) != null ? RESCUE : NOTHING;
        if (golem instanceof SnowGolem) return golem.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.isRunning() && goal.getGoal() instanceof SnowDouseGoal) ? FIRE : NOTHING;
        return NOTHING;
    }

    public static GolemDoing byNumber(int number) { return number > 0 && number < values().length ? values()[number] : NOTHING; }
}
