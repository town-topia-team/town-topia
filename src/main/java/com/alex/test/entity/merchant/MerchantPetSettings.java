package com.alex.test.entity.merchant;

/**
 * Switches for the merchants' pets ({@code client.MerchantPets}): drawn at all, and the Mid's parrot on his shoulder
 * (live-tuned). Set only by the client command {@code /merchantpets} ({@code client.MerchantPetCommands}): a server
 * command would change the server's copy, never a player's game on a dedicated server.
 */
public final class MerchantPetSettings {
    private MerchantPetSettings() {}

    public static volatile boolean enabled = true;
    /** Height above his feet and how far out from his middle, in blocks. */
    public static volatile double parrotY = 1.42, parrotSide = 0.30;
}
