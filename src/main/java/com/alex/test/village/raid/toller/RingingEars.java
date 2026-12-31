package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.TollerRaid;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

/**
 * "Ringing Ears" among a player's status effects: only a sign. Who cannot stop which toll stands in {@link TollerRinging}, so nothing is won by losing this.
 * It has no end of its own and asks every half second whether a Toller still means it: a closed world or a raid that is gone never leaves it behind.
 */
public final class RingingEars extends MobEffect {

    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, DynamicVillages.MODID);
    /** The pale green of his bell's ring. */
    private static final int GREEN = 0xB6E59B;
    public static final DeferredHolder<MobEffect, RingingEars> EFFECT = EFFECTS.register("ringing_ears", RingingEars::new);
    private static final int ASKS_EVERY = 10;

    private RingingEars() {
        super(MobEffectCategory.HARMFUL, GREEN);
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
    }

    /** Its icon, without Minecraft's swirls: the rings round the head are ours. */
    static void show(ServerPlayer player) {
        if (!player.hasEffect(EFFECT)) player.addEffect(new MobEffectInstance(EFFECT, MobEffectInstance.INFINITE_DURATION, 0, false, false, true));
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % ASKS_EVERY == 0;
    }

    /** False takes it away. */
    @Override
    public boolean applyEffectTick(LivingEntity one, int amplifier) {
        return one.level().isClientSide || one instanceof Player player && TollerRaid.makesRing(player);
    }

    /** Neither milk nor anything else: it is over when the toll is. */
    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance instance) {}
}
