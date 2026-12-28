package com.alex.test.village.golem.copper;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.entity.ai.goal.Goal;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** Now and then it goes along with a child of the village for a while, and hops when the child stands still. */
public final class CopperChildGoal extends Goal {

    private static final int LOOKS_EVERY = 100, AGAIN = 3600, GOES_ALONG = 700, HOPS_EVERY = 80;
    private static final double SEES = 14, BESIDE = 2.2, LOSES = 20, PACE = 1.3;

    private final CopperGolemEntity golem;
    @Nullable private NpcEntity child;
    private int until, notBefore, hopsAt;
    private boolean waves;

    public CopperChildGoal(CopperGolemEntity golem) {
        this.golem = golem;
        notBefore = golem.tickCount + golem.getRandom().nextInt(AGAIN);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private boolean isUpAndAbout(NpcEntity npc) {
        return npc.isAlive() && !npc.isRemoved() && !npc.isSleeping() && !npc.isPassenger();
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < notBefore || (golem.tickCount + golem.getId()) % LOOKS_EVERY != 0 || !golem.level().isDay() || !golem.isFreeForErrands() || golem.move() != CopperMove.NONE) return false;
        child = golem.level().getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(SEES, 4, SEES),
                npc -> npc.getProfession() == Profession.CHILD && isUpAndAbout(npc) && golem.hasLineOfSight(npc)).stream().findFirst().orElse(null);
        return child != null;
    }

    @Override
    public void start() {
        until = golem.tickCount + GOES_ALONG;
        waves = false;
        hopsAt = golem.tickCount + HOPS_EVERY / 2;
    }

    @Override
    public boolean canContinueToUse() {
        if (waves) return golem.move() == CopperMove.WAVE;
        return child != null && golem.tickCount < until + 200 && isUpAndAbout(child) && golem.distanceToSqr(child) < LOSES * LOSES && golem.isFreeForErrands();
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        golem.getLookControl().setLookAt(child, 30, 30);
        // Waved once: whether it goes on is only asked every other tick.
        if (waves || golem.move() != CopperMove.NONE) return;
        if (golem.tickCount >= until && golem.distanceToSqr(child) < 36) {
            // It stands for its goodbye.
            golem.getNavigation().stop();
            golem.play(CopperMove.WAVE);
            waves = true;
            return;
        }
        if (golem.distanceToSqr(child) > BESIDE * BESIDE) {
            if (golem.tickCount % 10 == 0) golem.getNavigation().moveTo(child, PACE);
            return;
        }
        golem.getNavigation().stop();
        if (golem.tickCount < hopsAt || !golem.onGround()) return;
        hopsAt = golem.tickCount + HOPS_EVERY + golem.getRandom().nextInt(HOPS_EVERY);
        golem.play(golem.getRandom().nextInt(3) == 0 ? CopperMove.HEAD_SPIN : CopperMove.HOP);
    }

    @Override
    public void stop() {
        if (golem.move() == CopperMove.WAVE) golem.play(CopperMove.NONE);
        child = null;
        golem.getNavigation().stop();
        notBefore = golem.tickCount + AGAIN + golem.getRandom().nextInt(AGAIN);
    }
}
