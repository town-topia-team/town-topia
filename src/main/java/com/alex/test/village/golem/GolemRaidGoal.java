package com.alex.test.village.golem;

import com.alex.test.village.WalkFeel;
import com.alex.test.village.VillageManager;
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
import com.alex.test.village.raid.RaidThief;

/** The bell rings: every golem that is fit goes to where the monsters are, and fights the first one it meets. */
final class GolemRaidGoal extends Goal {

    private static final int LOOKS_EVERY = 40, WALKS_FOR = 1200;
    /** From here on it sees them itself. */
    private static final double SEES = 10;
    /** This far round itself it looks for monsters none of the villagers has seen. */
    private static final double LOOKS_ROUND = 48, LOOKS_UP = 16, BELOW = 5;
    private static final double PACE = 1.1;

    private final AbstractGolem golem;
    private final GolemHome own;
    private final Supplier<VillageManager> home;
    /** Inside, or busy being mended: then it does not hear the bell. */
    private final BooleanSupplier busy;
    @Nullable private LivingEntity monster;
    /** Nobody in the village has seen this one: as soon as they know of one, that one goes first. */
    private boolean onItsOwn;
    private int nextAt, ticks;

    GolemRaidGoal(AbstractGolem golem, GolemHome own, Supplier<VillageManager> home, BooleanSupplier busy) {
        this.golem = golem;
        this.own = own;
        this.home = home;
        this.busy = busy;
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
        LivingEntity best = nearestOf(GuardAlertSystem.monstersInTown(village, level));
        onItsOwn = best == null;
        // A player can ring for monsters no villager has seen yet, and a creeper they know of is none for a golem. Those in a cave below are no attack.
        return best != null ? best : nearestOf(level.getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(LOOKS_ROUND, LOOKS_UP, LOOKS_ROUND),
                one -> one instanceof Enemy && one.isAlive() && village.contains(one.blockPosition()) && (one.getY() > golem.getY() - BELOW || level.canSeeSky(one.blockPosition()))));
    }

    @Nullable
    private LivingEntity nearestOf(List<LivingEntity> known) {
        LivingEntity best = null;
        for (LivingEntity one : known) {
            // Minecraft's golems leave creepers alone.
            if (!(one instanceof Enemy) || one instanceof Creeper || GolemFightGoal.isTame(one) || !golem.canAttack(one) || isOver(one)) continue;
            if (own.leaves(one) || one instanceof RaidThief thief && thief.isUnseen()) continue;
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
        return monster != null && monster.isAlive() && golem.getTarget() == null && ticks < WALKS_FOR && !golem.isLeashed() && !isOver(monster);
    }

    /** Out of the village: nobody is followed there. */
    private boolean isOver(LivingEntity one) {
        VillageManager village = WalkFeel.golemBorder ? home.get() : null;
        return village != null && !village.contains(one.blockPosition());
    }

    @Override
    public void tick() {
        ticks++;
        if (onItsOwn && ticks % LOOKS_EVERY == 0 && home.get() instanceof VillageManager village && golem.level() instanceof ServerLevel level) {
            LivingEntity known = nearestOf(GuardAlertSystem.monstersInTown(village, level));
            if (known != null) {
                monster = known;
                onItsOwn = false;
                ticks = 0;
            }
        }
        if (golem.distanceToSqr(monster) < SEES * SEES && golem.getSensing().hasLineOfSight(monster)) {
            golem.setTarget(monster);
            return;
        }
        if (ticks % 10 == 1) golem.getNavigation().moveTo(monster, PACE);
    }

    @Override
    public void stop() {
        golem.getNavigation().stop();
        if (ticks >= WALKS_FOR) {
            // Not got at in all that time: for a while the others go first.
            own.leave(monster, WALKS_FOR);
        }
        monster = null;
    }
}
