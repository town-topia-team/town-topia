package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.cleric.behavior.ClericCare;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;

import java.util.EnumSet;

/**
 * What a golem has from its helper and does by the way, whatever else it is doing: a Cleric's lets hurt villagers beside
 * it heal, a Bard's hums a few notes on its walks. Never "runs", it only looks in now and then.
 */
final class GolemGiftGoal extends Goal {

    private static final int HUMS_AFTER = 500, HUMS_LATER = 900, NOTE_EVERY = 9;

    private final IronGolem golem;
    private final VillageGolem own;
    private int nextAt, note = -1;

    GolemGiftGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        nextAt = golem.tickCount + golem.getRandom().nextInt(HUMS_AFTER);
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextAt || !(golem.level() instanceof ServerLevel level) || !golem.isAlive()) return false;
        switch (own.helper()) {
            case CLERIC -> heal(level);
            case BARD -> hum(level);
            default -> nextAt = golem.tickCount + 200;
        }
        return false;
    }

    private void heal(ServerLevel level) {
        nextAt = golem.tickCount + SculptorBalance.CLERIC_HEALS_EVERY;
        VillageManager village = own.village();
        if (village == null) return;
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(SculptorBalance.CLERIC_REACH, 2, SculptorBalance.CLERIC_REACH))) {
            if (npc.distanceToSqr(golem) > SculptorBalance.CLERIC_REACH * SculptorBalance.CLERIC_REACH || !ClericCare.healBeside(village, npc, 1)) continue;
            level.sendParticles(ParticleTypes.HEART, npc.getX(), npc.getY() + 2.1, npc.getZ(), 1, 0.15, 0.05, 0.15, 0);
        }
    }

    private void hum(ServerLevel level) {
        boolean walks = golem.getTarget() == null && own.move() == null && !own.isStillIndoors(level) && golem.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
        if (note < 0 && !walks || golem.getTarget() != null) {
            note = -1;
            nextAt = golem.tickCount + 40;
            return;
        }
        note++;
        level.playSound(null, golem.getX(), golem.getY() + 2.4, golem.getZ(), SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), SoundSource.NEUTRAL,
                0.35F, GolemHelpActivity.HUM[note % GolemHelpActivity.HUM.length]);
        if (note % 2 == 0) level.sendParticles(ParticleTypes.NOTE, golem.getX(), golem.getY() + 3.0, golem.getZ(), 1, 0.3, 0.1, 0.3, 0.6);
        nextAt = golem.tickCount + NOTE_EVERY;
        if (note + 1 < GolemHelpActivity.HUM.length) return;
        note = -1;
        nextAt = golem.tickCount + HUMS_AFTER + golem.getRandom().nextInt(HUMS_LATER);
    }
}
