package com.alex.test.village.villagers.cartographer;

import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Whether the Cartographer is in the game. The job is built but not released yet: off, nobody can get it, see it or
 * read about it, and villages live as they did before it.
 *
 * <p>Off everywhere but in a development run started with {@code -Dtowntopia.cartographer=true}; a released jar never
 * turns it on. To release the job, make this plain {@code true}.
 *
 * <p>Read once at start, and the same for a client and the server it joins: the two tokens are only registered when it
 * is on ({@code ModItems}).
 */
public final class CartographerSwitch {

    private CartographerSwitch() {}

    // The option is asked first: unit tests have no NeoForge to ask the second.
    public static final boolean ON = Boolean.getBoolean("towntopia.cartographer") && !FMLEnvironment.production;
}
