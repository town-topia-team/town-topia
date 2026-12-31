package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.copper.errand.GolemHold;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** A snowball that puts out what burns: a friend, or a fire ({@link VillageFires}). It hurts and slows nobody and flies past everybody else. */
final class SnowDouse {

    private static final String MARK = "dynamicvillages_douses", AT = "dynamicvillages_douses_at";

    private SnowDouse() {}

    static boolean isOne(Entity ball) { return ball.getType() == EntityType.SNOWBALL && ball.getPersistentData().getBoolean(MARK); }

    /** Somebody a snow golem saves: anybody it does not fight. */
    static boolean isSaved(SnowGolem golem, LivingEntity one) {
        return one != golem && one.isAlive() && one.isOnFire() && !one.isInLava() && !one.fireImmune() && !(one instanceof Enemy) && !(one instanceof com.alex.test.village.raid.toller.Toller) && !one.isSpectator()
                && !(one instanceof Player player && player.isCreative()) && !GolemFightGoal.isFoe(golem, golem.getTarget(), one);
    }

    static Snowball ball(ServerLevel level, SnowGolem golem, @Nullable BlockPos fire) {
        Snowball ball = SnowGolemFightGoal.ball(level, golem, false, false);
        CompoundTag data = ball.getPersistentData();
        data.putBoolean(MARK, true);
        if (fire != null) data.putLong(AT, fire.asLong());
        golem.playSound(SoundEvents.SNOW_GOLEM_SHOOT, 1.0F, 0.4F / (golem.getRandom().nextFloat() * 0.4F + 0.8F));
        return ball;
    }

    /** {@code true}: it breaks here; otherwise it flies on. */
    static boolean hits(Snowball ball, HitResult hit) {
        if (!(ball.level() instanceof ServerLevel level) || !(ball.getOwner() instanceof SnowGolem golem)) return true;
        if (hit instanceof EntityHitResult on) {
            if (!(on.getEntity() instanceof LivingEntity one) || !isSaved(golem, one)) return false;
            one.clearFire();
            steams(level, one.position().add(0, one.getBbHeight() * 0.5, 0), one.getBbWidth() * 0.5);
            if (one instanceof NpcEntity npc && isQuiet(golem, level) && isClear(level, npc)) GolemHold.shivers(npc, golem);
            return true;
        }
        Vec3 at = hit.getLocation();
        if (reaches(ball, level, at, 2)) return true;
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.SNOWBALL)), at.x, at.y, at.z, 8, 0.08, 0.08, 0.08, 0.08);
        return true;
    }

    /** Each tick on its way: nothing stops a ball in a flame, and past one on top of something it would land far behind it. */
    static void flies(Snowball ball) {
        if (!(ball.level() instanceof ServerLevel level) || !ball.getPersistentData().contains(AT)) return;
        Vec3 from = new Vec3(ball.xo, ball.yo, ball.zo), way = ball.position().subtract(from), middle = Vec3.atCenterOf(BlockPos.of(ball.getPersistentData().getLong(AT)));
        double part = way.lengthSqr() < 1.0E-6 ? 0 : net.minecraft.util.Mth.clamp(middle.subtract(from).dot(way) / way.lengthSqr(), 0, 1);
        if (reaches(ball, level, from.add(way.scale(part)), 0.8)) ball.discard();
    }

    /** Its fire is this near: out. */
    private static boolean reaches(Snowball ball, ServerLevel level, Vec3 at, double near) {
        CompoundTag data = ball.getPersistentData();
        if (!data.contains(AT)) return false;
        BlockPos fire = BlockPos.of(data.getLong(AT));
        if (Vec3.atCenterOf(fire).distanceToSqr(at) >= near * near || !VillageFires.isOne(level, fire) || !VillageFires.putOut(level, fire)) return false;
        steams(level, Vec3.atCenterOf(fire), 0.6);
        return true;
    }

    /** No time to stand and shiver with monsters about. */
    private static boolean isQuiet(SnowGolem golem, ServerLevel level) {
        VillageManager village = VillageSnowGolem.of(golem).village();
        return golem.getTarget() == null && village != null && !GuardAlertSystem.isVillageAlarmed(village, level);
    }

    /** Off the fire itself: nobody stops to shiver with his feet in it. */
    private static boolean isClear(ServerLevel level, LivingEntity one) {
        return level.getBlockStates(one.getBoundingBox().inflate(1)).noneMatch(state -> state.is(net.minecraft.tags.BlockTags.FIRE) || state.is(net.minecraft.world.level.block.Blocks.LAVA));
    }

    private static void steams(ServerLevel level, Vec3 at, double wide) {
        level.sendParticles(ParticleTypes.WHITE_SMOKE, at.x, at.y, at.z, 14, wide, 0.4, wide, 0.03);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.3, at.z, 5, wide * 0.7, 0.3, wide * 0.7, 0.02);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.SNOWBALL)), at.x, at.y, at.z, 14, wide * 0.6, 0.3, wide * 0.6, 0.1);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.6F, 1.5F);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SNOW_BREAK, SoundSource.NEUTRAL, 0.9F, 0.9F);
    }
}
