package com.alex.test;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;

/**
 * Effects the 1.20.1 build adds. Minecraft 1.21's Raid Omen (the countdown a Bad Omen turns into) does not exist
 * in 1.20.1, and the Bad Omen raid shows it to the player for the countdown, so the mod carries its own: no effect
 * of its own, milk and death take it as they took 1.21's, drawn with the Bad Omen picture.
 */
public final class ModEffects {

    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, DynamicVillages.MODID);

    /** 1.21's raid_omen colour. */
    public static final RegistryObject<MobEffect> RAID_OMEN = EFFECTS.register("raid_omen", RaidOmen::new);

    private ModEffects() {}

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
    }

    private static final class RaidOmen extends MobEffect {
        RaidOmen() {
            super(MobEffectCategory.NEUTRAL, 0xDE4058);
        }

        @Override
        public void initializeClient(Consumer<IClientMobEffectExtensions> consumer) {
            // Its own class, so a dedicated server never loads the drawing code.
            consumer.accept(new com.alex.test.client.RaidOmenIcon());
        }
    }
}
