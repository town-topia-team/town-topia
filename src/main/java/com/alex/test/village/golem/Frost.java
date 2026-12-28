package com.alex.test.village.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.network.FrozenPayload;
import com.alex.test.village.raid.warlord.RaidWarlord;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

/**
 * Frozen in a block of ice by a snow golem: for a few seconds the monster neither moves nor fights
 * ({@code LivingEntityFrozenMixin}). Never {@code setNoAi}, which would be saved and could leave it standing for ever:
 * this is not saved at all and ends by itself. An iron golem's slam breaks the ice and hurts double.
 */
public final class Frost {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, DynamicVillages.MODID);
    private static final Supplier<AttachmentType<Frozen>> STATE = ATTACHMENTS.register("frozen", () -> AttachmentType.builder(Frozen::new).build());

    /** Out of the ice this long before it can be frozen again: a few golems together must not hold somebody for ever. */
    private static final int REST = 120, WARLORD_REST = 300;

    private Frost() {}

    public static boolean isFrozen(Entity one) {
        return one.hasData(STATE) && one.getData(STATE).isFrozen(one.tickCount);
    }

    /** Its age as its clips count it, on a client: a frozen one's clips stand still. */
    public static int clock(Entity one) {
        return one.hasData(STATE) ? one.getData(STATE).clock(one.tickCount) : one.tickCount;
    }

    public static Frozen of(Entity one) {
        return one.getData(STATE);
    }

    static boolean canFreeze(LivingEntity one) {
        if (!(one instanceof Mob) || !one.isAlive() || one.getType().is(EntityTypeTags.FREEZE_IMMUNE_ENTITY_TYPES) || isFrozen(one)) return false;
        boolean warlord = one instanceof RaidWarlord;
        if (!warlord && one.getType().is(Tags.EntityTypes.BOSSES)) return false;
        return !one.hasData(STATE) || !one.getData(STATE).thawedWithin(one.tickCount, warlord ? WARLORD_REST : REST);
    }

    /** Into the ice, the one it rides on too. False when it cannot be frozen now. */
    public static boolean freeze(ServerLevel level, LivingEntity one, int ticks, boolean clear) {
        if (!canFreeze(one)) return false;
        put((Mob) one, one instanceof RaidWarlord ? ticks / 2 : ticks, clear);
        for (Entity under = one.getVehicle(); under != null; under = under.getVehicle())
            if (under instanceof Mob mount && canFreeze(mount)) put(mount, ticks, clear);
        // And whoever sits on it: a monster, never a villager it carries off.
        for (Entity above : one.getIndirectPassengers())
            if (above instanceof Enemy && above instanceof Mob rider && canFreeze(rider)) put(rider, ticks, clear);
        level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.NEUTRAL, 1F, 0.8F);
        level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.GLASS_PLACE, SoundSource.NEUTRAL, 1F, 0.6F);
        return true;
    }

    private static void put(Mob one, int ticks, boolean clear) {
        one.getNavigation().stop();
        one.setDeltaMovement(0, one.getDeltaMovement().y, 0);
        one.getData(STATE).freeze(one.tickCount, ticks, clear);
        PacketDistributor.sendToPlayersTrackingEntity(one, new FrozenPayload(one.getId(), ticks, clear));
    }

    /** An iron golem's slam lands on it: the ice bursts, and the blow counts twice; on the Warlord one and a half times. */
    static void shatter(ServerLevel level, LivingEntity golem, LivingEntity one, float blow) {
        if (!isFrozen(one)) return;
        burst(level, one, true);
        // Past the short moment in which Minecraft lets no second blow count.
        if (one.isAlive()) {
            one.invulnerableTime = 0;
            one.hurt(golem.damageSources().mobAttack(golem), one instanceof RaidWarlord ? blow / 2 : blow);
        }
    }

    /** The ice is gone, in pieces. */
    private static void burst(ServerLevel level, LivingEntity one, boolean loud) {
        boolean clear = one.getData(STATE).isClear();
        one.getData(STATE).thaw(one.tickCount);
        PacketDistributor.sendToPlayersTrackingEntity(one, new FrozenPayload(one.getId(), 0, clear));
        var ice = new BlockParticleOption(ParticleTypes.BLOCK, (clear ? Blocks.BLUE_ICE : Blocks.ICE).defaultBlockState());
        double wide = one.getBbWidth() * 0.45, tall = one.getBbHeight() * 0.35;
        level.sendParticles(ice, one.getX(), one.getY(0.5), one.getZ(), loud ? 70 : 25, wide, tall, wide, 0.25);
        level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, loud ? 1.3F : 0.7F, loud ? 0.75F : 1F);
        if (loud) level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.NEUTRAL, 1.2F, 0.6F);
    }

    /** The ice holds it to the ground: no blow or snowball slides it about. */
    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        if (isFrozen(event.getEntity())) event.setCanceled(true);
    }

    /** What hurts by touch, as a slime does, does not through the ice. */
    @SubscribeEvent
    public static void onTouch(LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof Mob one && isFrozen(one)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onEnderman(EntityTeleportEvent.EnderEntity event) {
        if (isFrozen(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level && isFrozen(event.getEntity())) burst(level, event.getEntity(), false);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        Entity one = event.getTarget();
        if (event.getEntity() instanceof ServerPlayer player && isFrozen(one))
            PacketDistributor.sendToPlayer(player, new FrozenPayload(one.getId(), one.getData(STATE).left(one.tickCount), one.getData(STATE).isClear()));
    }
}
