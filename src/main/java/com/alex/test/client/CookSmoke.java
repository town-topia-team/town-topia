package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client: the two puffs of smoke the cook's waits at the heat are about. Off the smoker's top as he starts to wave it
 * away (cook_smoke_wave): a lit smoker's own smoke rises behind its front and never comes near his face, so without
 * this he fans at nothing. And out of the furnace's mouth as he starts back from it (cook_heat_peek). Plain smoke, so
 * the player's particle setting and range count.
 */
public final class CookSmoke {
    /** The puffs, in clip ticks: the wave's leaves with the blend in and reaches him as he leans back. */
    private static final int WAVE_FROM = -VillagerAnimationState.WORK_BLEND_TICKS, WAVE_TO = WAVE_FROM + 6;
    private static final int PEEK_FROM = 32, PEEK_TO = 36;   // he starts back at 1.70 s

    /** Per cook at one of the two: the move's number and the tick it started on here. */
    private static final Map<NpcEntity, int[]> STARTED = new WeakHashMap<>();

    private CookSmoke() {}

    /** Every client tick of every villager (NpcEntity.tick). */
    public static void tick(NpcEntity cook) {
        VillagerAnimationState move = cook.getAnimation();
        boolean wave = move == VillagerAnimationState.COOK_SMOKE_WAVE;
        if (!wave && move != VillagerAnimationState.COOK_HEAT_PEEK) {
            if (!STARTED.isEmpty()) STARTED.remove(cook);
            return;
        }
        int[] start = STARTED.get(cook);
        if (start == null || start[0] != cook.getWorkAnimationSequence())
            STARTED.put(cook, start = new int[] {cook.getWorkAnimationSequence(), cook.tickCount});
        double clip = (cook.tickCount - start[1]) * cook.workClipSpeed() - VillagerAnimationState.WORK_BLEND_TICKS;
        // A preview goes round and round: a new puff each time.
        if (cook.isProfessionAnimationPreview() && clip > 0) clip %= VillagerAnimationState.COOK_HEAT_WAIT_TICKS;
        if (wave) {
            if (clip >= WAVE_TO) return;
            puff(cook, 17, 10, 13, 0.02);
            if (cook.tickCount % 2 == 0) puff(cook, 17, 10, 13, 0.02);
        } else if (clip >= PEEK_FROM && clip < PEEK_TO) {
            puff(cook, 11, 7, 8, 0.04);
            puff(cook, 11, 7, 8, 0.04);
        }
    }

    /** One wisp at his face from {@code up} px over the floor, {@code near} to {@code far} px ahead of him. */
    private static void puff(NpcEntity cook, double up, double near, double far, double speed) {
        RandomSource random = cook.getRandom();
        double yaw = Math.toRadians(cook.yBodyRot), sin = Math.sin(yaw), cos = Math.cos(yaw);
        double right = (random.nextDouble() - 0.5) * 5 / 16, ahead = (near + random.nextDouble() * (far - near)) / 16;
        double toHim = speed + random.nextDouble() * 0.015;
        cook.level().addParticle(ParticleTypes.SMOKE,
                cook.getX() - sin * ahead - cos * right, cook.getY() + up / 16, cook.getZ() + cos * ahead - sin * right,
                sin * toHim, 0.015 + random.nextDouble() * 0.015, -cos * toHim);
    }
}
