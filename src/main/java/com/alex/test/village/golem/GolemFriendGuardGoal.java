package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** Whatever monster hurts the golem's friend has the golem to deal with, before any other. */
final class GolemFriendGuardGoal extends TargetGoal {

    private static final int REMEMBERS = 100;

    private final VillageGolem own;
    @Nullable private LivingEntity attacker;

    GolemFriendGuardGoal(IronGolem golem, VillageGolem own) {
        super(golem, false);
        this.own = own;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (own.friend() == null || !(mob.level() instanceof ServerLevel level)) return false;
        Entity friend = level.getEntity(own.friend());
        if (!(friend instanceof NpcEntity npc) || npc.distanceToSqr(mob) > 24 * 24) return false;
        attacker = npc.getLastHurtByMob();
        // Only monsters: a villager's quarrel with a player or an animal is none of its business.
        return attacker instanceof Enemy && attacker.isAlive() && attacker != mob.getTarget()
                && npc.tickCount - npc.getLastHurtByMobTimestamp() < REMEMBERS && mob.canAttack(attacker) && own.home().mayChase(attacker);
    }

    @Override
    public void start() {
        mob.setTarget(attacker);
        super.start();
    }
}
