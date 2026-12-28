package com.alex.test.village.golem;

import com.alex.test.network.SnowTrailPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The snow a village's snow golem leaves where it walks. Never blocks: a short list of spots with the time each has
 * melted, drawn by the clients, so nothing of it is ever left in the world. Monsters that tread on it are slow.
 */
final class SnowTrail {

    private static final int SLOWS_EVERY = 10;

    private final SnowGolem golem;
    private final VillageSnowGolem own;
    private final Map<BlockPos, Long> spots = new LinkedHashMap<>();
    private BlockPos last = BlockPos.ZERO;

    SnowTrail(SnowGolem golem, VillageSnowGolem own) {
        this.golem = golem;
        this.own = own;
    }

    void tick(ServerLevel level) {
        long now = level.getGameTime();
        BlockPos here = golem.blockPosition();
        if (golem.onGround() && !here.equals(last) && own.village() != null) {
            last = here;
            if (level.getBlockState(here).isAir() && Blocks.SNOW.defaultBlockState().canSurvive(level, here)) {
                int whole = own.trailTicks();
                spots.remove(here);
                spots.put(here, now + whole);
                PacketDistributor.sendToPlayersTrackingEntity(golem, new SnowTrailPayload(List.of(new SnowTrailPayload.Spot(here, whole, whole))));
            }
        }
        if (spots.isEmpty() || (golem.tickCount + golem.getId()) % SLOWS_EVERY != 0) return;
        // A clock set back must not keep them for ever.
        spots.values().removeIf(until -> until <= now || until - now > SculptorBalance.TRAIL_TICKS_DRUID);
        if (spots.isEmpty()) return;
        AABB all = null;
        for (BlockPos spot : spots.keySet()) all = all == null ? new AABB(spot) : all.minmax(new AABB(spot));
        for (Mob one : level.getEntitiesOfClass(Mob.class, all, one -> one.onGround() && spots.containsKey(one.blockPosition()) && isFoe(one)))
            one.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SculptorBalance.TRAIL_SLOWS_TICKS, 0, true, false), golem);
    }

    private boolean isFoe(LivingEntity one) {
        return GolemFightGoal.isFoe(golem, golem.getTarget(), one);
    }

    void sendTo(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        List<SnowTrailPayload.Spot> left = spots.entrySet().stream().filter(e -> e.getValue() > now)
                .map(e -> new SnowTrailPayload.Spot(e.getKey(), (int) (e.getValue() - now), own.trailTicks())).toList();
        if (!left.isEmpty()) PacketDistributor.sendToPlayer(player, new SnowTrailPayload(left));
    }
}
