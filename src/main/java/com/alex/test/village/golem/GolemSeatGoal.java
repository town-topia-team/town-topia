package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;

import java.util.EnumSet;

/** An Archer comes running for the seat on its shoulder: it waits for him, kneels, and holds its hand low for him to step on. */
final class GolemSeatGoal extends Goal {

    private static final double WAITS_FROM = 9;
    private static final int LONGEST = 160;

    private final IronGolem golem;
    private final VillageGolem own;
    private int ticks;

    GolemSeatGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (!own.has(GolemUpgrade.SEAT) || own.move() != null) return false;
        NpcEntity comes = GolemSeat.comer(golem);
        return comes != null && comes.distanceToSqr(golem) < WAITS_FROM * WAITS_FROM;
    }

    @Override
    public boolean canContinueToUse() {
        return ticks < LONGEST && golem.isAlive() && (own.move() == GolemMove.BOOST || GolemSeat.comer(golem) != null);
    }

    @Override
    public void start() {
        ticks = 0;
        golem.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        golem.getNavigation().stop();
        NpcEntity comes = GolemSeat.comer(golem);
        if (comes == null) return;
        golem.getLookControl().setLookAt(comes, 20, 20);
        if (own.move() == null && comes.distanceToSqr(golem) < GolemSeat.CLIMBS_FROM * GolemSeat.CLIMBS_FROM * 1.8) own.play(GolemMove.BOOST);
    }

    @Override
    public void stop() {
        if (own.move() == GolemMove.BOOST && ticks >= LONGEST) own.stop();
    }
}
