package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.village.names.VillageWelcome;
import net.minecraft.client.Minecraft;

/**
 * Shows a village's entering or leaving line just above the health and hunger bars, centred (the action bar),
 * never in chat, unless this player turned them off.
 */
public final class VillageWelcomeClient {

    private VillageWelcomeClient() {}

    public static void show(VillageWelcome.Shown shown) {
        if (!ClientConfig.showVillageWelcome()) return;
        Minecraft.getInstance().gui.hud.setOverlayMessage(shown.line(), false);
    }
}
