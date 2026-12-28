package com.alex.test.village.golem;

import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.CopperChildGoal;
import com.alex.test.village.golem.copper.CopperHideGoal;
import com.alex.test.village.golem.copper.CopperIdleGoal;
import com.alex.test.village.golem.copper.CopperStillGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;

/** What a copper golem does, in the order in which it matters. It has no targets: it never fights. */
public final class CopperGolemGoals {

    private CopperGolemGoals() {}

    /** Once, when it joins the world: its home is read from what is saved on it. */
    public static void setUp(CopperGolemEntity golem, GoalSelector goals, GolemHome home) {
        goals.addGoal(0, new FloatGoal(golem));
        goals.addGoal(0, new OpenDoorGoal(golem, true));
        goals.addGoal(0, new CopperStillGoal(golem));
        goals.addGoal(1, new CopperHideGoal(golem));
        goals.addGoal(1, new PanicGoal(golem, 1.8));
        goals.addGoal(2, new SmallGolemMendGoal(golem, golem));
        goals.addGoal(3, new GolemReturnHomeGoal(golem, home));
        goals.addGoal(3, new SmallGolemOutdoorsGoal(golem, golem));
        goals.addGoal(4, golem.errands());
        goals.addGoal(5, new CopperChildGoal(golem));
        goals.addGoal(5, new CopperIdleGoal(golem));
        goals.addGoal(6, new GolemHomeStrollGoal(golem, home, new WaterAvoidingRandomStrollGoal(golem, 1)));
        goals.addGoal(7, new LookAtPlayerGoal(golem, Player.class, 6));
    }
}
