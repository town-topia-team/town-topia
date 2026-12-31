package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.RaidSpawner;
import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.guard.alert.GuardThreatRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.raid.Raider;

import java.util.EnumSet;
import java.util.List;

/**
 * The alarm bell on its hip. It rings when it sees raiders, or a monster that is after one of its villagers: the village's alarm,
 * and raiders all around are shown for a moment, as by Minecraft's bell. A lone zombie in the grass is none of that: an alarm for
 * every one of them kept the off-duty defenders up all night ({@link GuardAlertSystem#threatsHurtingPeopleInside}). Never runs, only looks.
 */
final class GolemBellGoal extends Goal {

    private static final int LOOKS_EVERY = 10, AT_LEAST = 300;
    /** So close to one of its people a monster means harm; and closer than this to itself it only strikes the bell in passing. */
    private static final double AFTER_SOMEBODY = 8, TOO_CLOSE_TO_DANCE = 7;
    /** The moments of its move at which the bell strikes, ticks. */
    static final int[] STRIKES = {9, 21, 33};

    private final IronGolem golem;
    private final VillageGolem own;
    private int nextLook;
    private long rangAt = Long.MIN_VALUE / 2;

    GolemBellGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        nextLook = golem.tickCount + golem.getRandom().nextInt(LOOKS_EVERY);
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextLook || !(golem.level() instanceof ServerLevel level)) return false;
        nextLook = golem.tickCount + LOOKS_EVERY;
        if (!own.has(GolemUpgrade.BELL) || !golem.isAlive() || own.isStillIndoors(level)) return false;
        VillageManager village = own.village();
        long since = level.getGameTime() - rangAt;
        // An alarm somebody else had begun ends sooner than its own would: then it rings again with raiders still in sight.
        if (village == null || since < AT_LEAST || since < SculptorBalance.BELL_EVERY && GuardAlertSystem.isVillageAlarmed(village, level)) return false;
        look(level, village);
        return false;
    }

    private void look(ServerLevel level, VillageManager village) {
        LivingEntity seen = null;
        int far = SculptorBalance.BELL_SEES;
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(far, 8, far), one -> one instanceof Enemy && one.isAlive())) {
            if (one.distanceToSqr(golem) > far * far || one instanceof RaidThief thief && thief.isUnseen() || !(isRaider(one) ? isAttacking(level, village, one) : isDanger(village, one) && isAfterSomebody(level, one))) continue;
            if (seen != null && one.distanceToSqr(golem) >= seen.distanceToSqr(golem) || !golem.getSensing().hasLineOfSight(one)) continue;
            seen = one;
        }
        if (seen == null) return;
        rangAt = level.getGameTime();
        // An alarm that is on already may be a player's own: it keeps its longer time.
        if (!GuardAlertSystem.isVillageAlarmed(village, level)) GuardAlertSystem.soundTowerAlarm(village, level);
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(SculptorBalance.BELL_SHOWS), GolemBellGoal::isRaider))
            if (!(one instanceof RaidThief thief && thief.isUnseen())) one.addEffect(new MobEffectInstance(MobEffects.GLOWING, SculptorBalance.BELL_SHOWS_TICKS));
        if (golem.getTarget() == null && !(seen instanceof Creeper) && golem.canAttack(seen) && own.home().mayChase(seen)) golem.setTarget(seen);
        boolean room = golem.distanceToSqr(seen) > TOO_CLOSE_TO_DANCE * TOO_CLOSE_TO_DANCE && own.move() == null && golem.onGround() && !golem.isPassenger() && GolemRescueGoal.at(golem) == null;
        own.ringBell(room);
    }

    static boolean isRaider(LivingEntity one) {
        return one.isAlive() && (one instanceof Raider || RaidSpawner.isOwnRaider(one));
    }

    /** Raiders who are in the village or after somebody. A band passing by, a scout and one stuck in a pit are no alarm, and a witch at night is a monster like any other. */
    private static boolean isAttacking(ServerLevel level, VillageManager village, LivingEntity one) {
        boolean raid = village.raids().isActive();
        if (!raid && village.quietDangers().isQuiet(village, one)) return false;
        if (one instanceof Witch && !raid) return isAfterSomebody(level, one);
        // A patrol outside takes aim at every golem it sees: that alone is no attack on the village.
        return village.contains(one.blockPosition()) || one instanceof Mob mob && mob.getTarget() != null && (raid || !(mob.getTarget() instanceof net.minecraft.world.entity.animal.AbstractGolem));
    }

    /** What villagers run from; not an enderman strolling by, nor a zombie that has long been stuck in its pit. */
    private static boolean isDanger(VillageManager village, LivingEntity one) {
        return GuardThreatRules.isHostileMonster(village, one) && !village.quietDangers().isQuiet(village, one);
    }

    private static boolean isAfterSomebody(ServerLevel level, LivingEntity monster) {
        List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class, monster.getBoundingBox().inflate(AFTER_SOMEBODY, 3, AFTER_SOMEBODY),
                npc -> npc.isAlive() && !npc.getProfession().isDefender() && !npc.isSleeping());
        for (NpcEntity npc : near) if (monster.hasLineOfSight(npc)) return true;
        return false;
    }

    static void strike(ServerLevel level, IronGolem golem, float loud) {
        level.playSound(null, golem.getX(), golem.getY() + 1, golem.getZ(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, loud, 1.15F);
    }
}
