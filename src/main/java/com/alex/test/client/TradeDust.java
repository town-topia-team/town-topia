package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client: the dust the Tradesman blows off a good while he waits (trade_sort, 1.58 s). By his clip's own clock, as
 * {@link CookSmoke}; plain particles, so the player's particle setting and range count.
 */
public final class TradeDust {

    /** Ticks after the move began here, its blend in included. */
    private static final int PUFF = VillagerAnimationState.GESTURE_BLEND_TICKS + 32;
    /** The good he holds low before him then, in px from his feet: up, and ahead. */
    private static final double UP = 14 / 16.0, AHEAD = 10 / 16.0;

    /** Per Tradesman at it: the tick it started on here. */
    private static final Map<NpcEntity, Integer> STARTED = new WeakHashMap<>();

    private TradeDust() {}

    /** Every client tick of every villager (NpcEntity.tick). */
    public static void tick(NpcEntity seller) {
        if (seller.getAnimation() != VillagerAnimationState.TRADE_SORT) {
            if (!STARTED.isEmpty()) STARTED.remove(seller);
            return;
        }
        Integer start = STARTED.putIfAbsent(seller, seller.tickCount);
        if (start == null || seller.tickCount - start != PUFF) return;
        RandomSource random = seller.getRandom();
        double yaw = Math.toRadians(seller.yBodyRot), x = -Math.sin(yaw), z = Math.cos(yaw);
        for (int i = 0; i < 6; i++) {
            double side = (random.nextDouble() - 0.5) * 0.3, speed = 0.03 + random.nextDouble() * 0.03;
            seller.level().addParticle(ParticleTypes.POOF, seller.getX() + x * AHEAD + z * side,
                    seller.getY() + UP + random.nextDouble() * 0.15, seller.getZ() + z * AHEAD - x * side,
                    x * speed, 0.01 + random.nextDouble() * 0.02, z * speed);
        }
    }
}
