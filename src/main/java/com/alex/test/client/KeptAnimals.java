package com.alex.test.client;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Lets go of the client-only animals (the merchants' pets, the Night Peddler's crow) and of who sits on which golem when this client leaves a world or
 * dimension. Each animal points at the world it was made in, so one kept past that would keep the whole old world in memory.
 */
public final class KeptAnimals {
    private KeptAnimals() {}

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;            // the server's worlds unload on its own thread
        MerchantPets.forget();
        PeddlerCrow.forget();
        BehindBlocks.forget();
        com.alex.test.client.golem.GolemRider.forget();
        com.alex.test.client.golem.GolemBearer.forget();
    }
}
