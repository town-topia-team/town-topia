package com.alex.test.village.golem;

import com.alex.test.village.golem.day.SnowballContest;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

/**
 * What a village's snow golem throws: Minecraft's own snowball, and the same one carrying an ice block. A hit slows or
 * freezes a monster; past villagers, pets, players and golems it flies as if they were not there.
 */
public final class SnowThrows {

    private SnowThrows() {}

    static void go(ServerLevel level, SnowGolem golem, VillageSnowGolem own, LivingEntity target, boolean ice) {
        if (!target.isAlive()) return;
        SnowGolemFightGoal.shoot(golem, SnowGolemFightGoal.ball(level, golem, ice, own.waker() == GolemWaker.MAGE), target, ice ? 1.1F : 1.5F);
        golem.playSound(ice ? SoundEvents.WITCH_THROW : SoundEvents.SNOW_GOLEM_SHOOT, 1.0F, ice ? 0.6F : 0.4F / (golem.getRandom().nextFloat() * 0.4F + 0.8F));
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof Snowball played && SnowballContest.isOfAGame(played)) {
            event.setCanceled(true);
            SnowballContest.breaks(played, event.getRayTraceResult().getType() == HitResult.Type.BLOCK ? event.getRayTraceResult().getLocation() : null);
            return;
        }
        if (event.getProjectile() instanceof Snowball wet && SnowDouse.isOne(wet)) {
            event.setCanceled(true);
            if (SnowDouse.hits(wet, event.getRayTraceResult())) wet.discard();
            return;
        }
        if (!(event.getProjectile() instanceof Snowball ball) || !(ball.level() instanceof ServerLevel level)
                || !(ball.getOwner() instanceof SnowGolem golem) || !VillageSnowGolem.isOurs(golem)) return;
        boolean clear = ball.getItem().is(Items.BLUE_ICE), ice = clear || ball.getItem().is(Items.ICE);
        HitResult hit = event.getRayTraceResult();
        if (hit instanceof EntityHitResult on) {
            if (!(on.getEntity() instanceof LivingEntity one) || !GolemFightGoal.isFoe(golem, golem.getTarget(), one)) {
                event.setCanceled(true);
                return;
            }
            one.hurt(ball.damageSources().thrown(ball, golem), SculptorBalance.SNOWBALL_DAMAGE);
            if (!one.isAlive()) return;
            if (!ice || !Frost.freeze(level, one, VillageSnowGolem.of(golem).freezeTicks(), clear))
                one.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SculptorBalance.SNOWBALL_SLOWS_TICKS, 1), golem);
        }
        if (!ice) return;
        var at = hit.getLocation();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, (clear ? Blocks.BLUE_ICE : Blocks.ICE).defaultBlockState()), at.x, at.y + 0.1, at.z, 24, 0.2, 0.2, 0.2, 0.12);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 0.8F, 1.1F);
    }
}
