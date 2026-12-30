package com.alex.test.village.golem;

import com.alex.test.village.WalkFeel;
import com.alex.test.village.VanillaNavCount;
import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.raid.WideMapWalk;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** The bell rings: every golem that is fit goes to where the monsters are, and fights the first one it meets. */
final class GolemRaidGoal extends Goal {

    private static final int LOOKS_EVERY = 40;
    /** From here on it sees them itself. */
    private static final double SEES = 10;
    /** This far round itself it looks for monsters none of the villagers has seen. */
    private static final double LOOKS_ROUND = 48, LOOKS_UP = 16;
    private static final double PACE = 1.1;

    private final AbstractGolem golem;
    private final Supplier<VillageManager> home;
    /** Inside, or busy being mended: then it does not hear the bell. */
    private final BooleanSupplier busy;
    private final WideMapWalk wide;
    @Nullable private LivingEntity monster;
    private int nextAt, ticks;

    GolemRaidGoal(AbstractGolem golem, Supplier<VillageManager> home, BooleanSupplier busy) {
        this.golem = golem;
        this.home = home;
        this.busy = busy;
        this.wide = new WideMapWalk(golem, home);
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextAt || golem.getTarget() != null || golem.isPassenger() || golem.isLeashed()
                || !(golem.level() instanceof ServerLevel level)) return false;
        nextAt = golem.tickCount + LOOKS_EVERY;
        VillageManager village = home.get();
        if (village == null || !GuardAlertSystem.isVillageAlarmed(village, level) || busy.getAsBoolean()
                || SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false)) return false;
        monster = nearest(village, level);
        return monster != null;
    }

    @Nullable
    private LivingEntity nearest(VillageManager village, ServerLevel level) {
        LivingEntity best = null;
        List<LivingEntity> known = GuardAlertSystem.monstersInTown(village, level);
        // A player can ring for monsters no villager has seen yet.
        if (known.isEmpty()) known = level.getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(LOOKS_ROUND, LOOKS_UP, LOOKS_ROUND),
                one -> one instanceof Enemy && one.isAlive() && village.contains(one.blockPosition()));
        for (LivingEntity one : known) {
            // Minecraft's golems leave creepers alone.
            if (!(one instanceof Enemy) || one instanceof Creeper || !golem.canAttack(one) || isOver(one)) continue;
            if (best == null || golem.distanceToSqr(one) < golem.distanceToSqr(best)) best = one;
        }
        return best;
    }

    @Override
    public void start() {
        ticks = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return monster != null && monster.isAlive() && golem.getTarget() == null && ticks < 1200 && !golem.isLeashed() && !isOver(monster);
    }

    /** Out of the village: nobody is followed there. */
    private boolean isOver(LivingEntity one) {
        VillageManager village = WalkFeel.golemBorder ? home.get() : null;
        return village != null && !village.contains(one.blockPosition());
    }

    @Override
    public void tick() {
        ticks++;
        if (golem.distanceToSqr(monster) < SEES * SEES && golem.getSensing().hasLineOfSight(monster)) {
            golem.setTarget(monster);
            return;
        }
        boolean own = GolemNavigation.isOnTheMap(golem);
        if (!own && wide.tick(monster.blockPosition(), PACE, WideMapWalk.Goal.MOVING)) return;
        if (ticks % (own ? 10 : 40) == 1) {
            golem.getNavigation().moveTo(monster, PACE);
            if (!own) VanillaNavCount.note(VanillaNavCount.Site.GOLEM, golem);
        }
    }

    @Override
    public void stop() {
        wide.drop();
        golem.getNavigation().stop();
        monster = null;
    }
}
