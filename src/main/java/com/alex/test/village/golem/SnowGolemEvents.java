package com.alex.test.village.golem;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.SnowGolem;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Snow golems woken by our people belong to their village: they live inside its border, fight from a distance and do not
 * melt. A snow golem from anywhere else keeps every one of Minecraft's ways.
 */
public final class SnowGolemEvents {

    private SnowGolemEvents() {}

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && VillageSnowGolem.isOurs(event.getEntity())) setUp((SnowGolem) event.getEntity());
    }

    /** Its goals, once. Also right after waking, when it has only just become ours. */
    static void setUp(SnowGolem golem) {
        VillageSnowGolem own = VillageSnowGolem.of(golem);
        WrappedGoal stroll = null;
        for (WrappedGoal wrapped : golem.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof SnowGolemFightGoal) return;
            if (wrapped.getGoal().getClass() == WaterAvoidingRandomStrollGoal.class) stroll = wrapped;
        }
        golem.goalSelector.removeAllGoals(goal -> goal instanceof RangedAttackGoal);
        golem.targetSelector.removeAllGoals(goal -> goal instanceof NearestAttackableTargetGoal);
        golem.goalSelector.addGoal(0, new OpenDoorGoal(golem, true));
        golem.goalSelector.addGoal(0, new SnowGolemStillGoal(own, golem));
        golem.goalSelector.addGoal(0, new SmallGolemMendGoal(golem, own));
        golem.goalSelector.addGoal(0, new SnowDouseGoal.Friend(golem, own));
        golem.goalSelector.addGoal(1, new SnowGolemFightGoal(golem, own));
        golem.goalSelector.addGoal(1, new SnowDouseGoal.Fire(golem, own));
        golem.goalSelector.addGoal(2, new SnowGameGoal(golem, own));
        golem.goalSelector.addGoal(2, new GolemReturnHomeGoal(golem, own.home()));
        golem.goalSelector.addGoal(2, new GolemRaidGoal(golem, own.home(), own::village, () -> own.mendPlace() != null));
        golem.goalSelector.addGoal(2, new SmallGolemOutdoorsGoal(golem, own));
        if (stroll != null) {
            golem.goalSelector.removeGoal(stroll.getGoal());
            golem.goalSelector.addGoal(3, new GolemHomeStrollGoal(golem, own.home(), stroll.getGoal()));
        }
        golem.targetSelector.addGoal(0, new GolemOtherFoeGoal(golem, own.home()));
        golem.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(golem, Mob.class, 10, true, false, one -> GolemFightGoal.isFoe(golem, null, one) && !own.home().leaves(one)));
        // Its look about comes after its walk, as before.
        if (golem.goalSelector.getAvailableGoals().stream().noneMatch(w -> w.getGoal() instanceof RandomLookAroundGoal))
            golem.goalSelector.addGoal(5, new RandomLookAroundGoal(golem));
    }

    /** No layers of snow left all over the village: its trail is only drawn, and melts ({@link SnowTrail}). */
    @SubscribeEvent
    public static void onGrief(EntityMobGriefingEvent event) {
        if (event.getEntity() != null && VillageSnowGolem.isOurs(event.getEntity())) event.setCanGrief(false);
    }

    /** The magic in it keeps it cold: neither a warm place nor rain or water melts it. Real fire and lava do. */
    @SubscribeEvent
    public static void onHurt(LivingIncomingDamageEvent event) {
        Entity one = event.getEntity();
        if (one.getType() != EntityType.SNOW_GOLEM || !VillageSnowGolem.isOurs(one)) return;
        boolean melts = event.getSource().is(DamageTypes.ON_FIRE) && !one.isOnFire() && one.level().getBiome(one.blockPosition()).is(BiomeTags.SNOW_GOLEM_MELTS);
        // Water hurts a snow golem at once, as drowning; really out of breath its air is used up.
        boolean wet = event.getSource().is(DamageTypes.DROWN) && one.getAirSupply() > 0;
        if (melts || wet || event.getSource().is(DamageTypeTags.IS_FREEZING)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (event.getEntity().getType() == EntityType.SNOWBALL) {
            if (event.getEntity() instanceof net.minecraft.world.entity.projectile.Snowball ball && ball.isAlive() && SnowDouse.isOne(ball)) SnowDouse.flies(ball);
            return;
        }
        if (event.getEntity().getType() == EntityType.SNOW_GOLEM && event.getEntity().level() instanceof ServerLevel level
                && event.getEntity().isAlive() && VillageSnowGolem.isOurs(event.getEntity())) {
            VillageSnowGolem own = VillageSnowGolem.of((SnowGolem) event.getEntity());
            own.home().keepInside();
            own.home().forgetTheDead();
            own.trail().tick(level);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && VillageSnowGolem.isOurs(event.getTarget())) {
            VillageSnowGolem own = VillageSnowGolem.of((SnowGolem) event.getTarget());
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, own.payload());
            own.trail().sendTo(player);
        }
    }
}
