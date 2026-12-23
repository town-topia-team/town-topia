package com.alex.test;

import com.alex.test.client.VillageBorderRenderer;
import com.alex.test.client.VillageAlertOutline;
import com.alex.test.client.BuildingLocateHighlight;
import com.alex.test.ui.screen.GenericSettingsScreen;
import com.alex.test.ui.screen.FarmerSettingsScreen;
import com.alex.test.ui.screen.GuardSettingsScreen;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.ui.screen.MerchantScreen;
import com.alex.test.ui.screen.LumberjackSettingsScreen;
import com.alex.test.ui.screen.VillagerScreen;
import com.alex.test.ui.screen.StorageRoomScreen;
import com.alex.test.client.StorageChestButton;
import com.alex.test.client.StorageTokenHint;
import com.alex.test.client.ChairSeatRenderer;
import com.alex.test.client.ArcherBowPull;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.common.MinecraftForge;
/**
 * The client half of the mod. 1.21 made this a second {@code @Mod} class with {@code dist = CLIENT}; Forge 1.20.1
 * allows one {@code @Mod} class, so {@link DynamicVillages} calls {@link #init} on the physical client only.
 */
public class DynamicVillagesClient {
    static void init(IEventBus modBus) {
        // The local player for client-bound payload handlers (the channel code never loads client classes itself).
        com.alex.test.network.compat.Net.clientPlayer = () -> net.minecraft.client.Minecraft.getInstance().player;
        // 1.21's built-in config screen (ConfigurationScreen) has no Forge 1.20.1 counterpart: the settings stay in
        // config/towntopia-client.toml, and the in-game settings screens are the mod's own.
        // The player's own display choices (ClientConfig), kept on this computer.
        LegacyModId.copyOldConfig(ModConfig.Type.CLIENT); // settings from before the TownTopia rename
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        modBus.addListener(DynamicVillagesClient::onClientSetup);
        modBus.addListener(DynamicVillagesClient::onRegisterRenderers);
        modBus.addListener(DynamicVillagesClient::onRegisterKeys);
        modBus.addListener(DynamicVillagesClient::onRegisterItemDecorations);

        // Game-bus listeners.
        MinecraftForge.EVENT_BUS.register(VillageBorderRenderer.class);
        MinecraftForge.EVENT_BUS.register(VillageAlertOutline.class);
        MinecraftForge.EVENT_BUS.register(BuildingLocateHighlight.class);
        MinecraftForge.EVENT_BUS.register(StorageChestButton.class);
        MinecraftForge.EVENT_BUS.register(StorageTokenHint.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.MerchantRugPrices.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.MerchantAuctionBoard.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.SellBoxNote.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.PlayerGoodsTooltip.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.ui.screen.BuilderPlanClient.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.ui.screen.BuildOrderClient.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.ConstructionSiteOutline.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.ClaimLandClient.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.KeptAnimals.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.JoinTips.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.MayorBookClient.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.ClientVillageNames.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.client.CraftingBubbles.class);
        // Hands the villages the server sent on to whichever map mods are installed.
        MinecraftForge.EVENT_BUS.register(com.alex.test.compat.maps.client.ClientMaps.class);
    }

    static void onClientSetup(FMLClientSetupEvent event) {
        // Item properties and menu screens live in plain maps; register off the parallel setup threads.
        event.enqueueWork(ArcherBowPull::register);
        event.enqueueWork(DynamicVillagesClient::registerMenuScreens);
    }

    static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(DynamicVillages.CHAIR_SEAT.get(), ChairSeatRenderer::new);
        event.registerEntityRenderer(DynamicVillages.HEALING_ORB.get(),
                com.alex.test.client.HealingOrbRenderer::new);
        // The bolt is light, not a thing: nothing is drawn but its particle trail.
        event.registerEntityRenderer(DynamicVillages.ARCANE_BOLT.get(),
                net.minecraft.client.renderer.entity.NoopRenderer::new);
    }

    static void onRegisterKeys(net.minecraftforge.client.event.RegisterKeyMappingsEvent event) {
        // Builder's plan: Turn, Mirror, Up, Down (Options, Controls, TownTopia).
        com.alex.test.ui.screen.BuilderPlanClient.registerKeys(event);
        // Stuck catcher ghost: step back, step forward, hide the panel.
        com.alex.test.client.StuckGhostView.registerKeys(event);
        // Open the Mayor's Book from anywhere in the inventory.
        com.alex.test.client.MayorBookClient.registerKeys(event);
    }

    static void onRegisterItemDecorations(net.minecraftforge.client.event.RegisterItemDecorationsEvent event) {
        // The small mark on the Mayor's Book when the village has a problem not seen yet.
        com.alex.test.client.MayorBookClient.registerMark(event);
    }

    /** 1.20.1 has no RegisterMenuScreensEvent: screens go straight into MenuScreens during client setup. */
    private static void registerMenuScreens() {
        MenuScreensRegistrar event = new MenuScreensRegistrar();
        event.register(DynamicVillages.VILLAGER_MENU.get(), VillagerScreen::new);
        event.register(DynamicVillages.MAYOR_STATS_MENU.get(), MayorStatsScreen::new);
        event.register(DynamicVillages.MERCHANT_MENU.get(), MerchantScreen::new);
        event.register(DynamicVillages.PEDDLER_MENU.get(), com.alex.test.ui.screen.PeddlerScreen::new);
        event.register(
                DynamicVillages.LUMBERJACK_SETTINGS_MENU.get(),
                LumberjackSettingsScreen::new);
        event.register(
                DynamicVillages.GUARD_SETTINGS_MENU.get(),
                GuardSettingsScreen::new);
        event.register(
                DynamicVillages.FARMER_SETTINGS_MENU.get(),
                FarmerSettingsScreen::new);
        event.register(
                DynamicVillages.GENERIC_SETTINGS_MENU.get(),
                GenericSettingsScreen::new);
        event.register(DynamicVillages.STORAGE_ROOM_MENU.get(), StorageRoomScreen::new);
        event.register(DynamicVillages.HOUSE_ROOM_MENU.get(), com.alex.test.ui.screen.HouseRoomScreen::new);
        event.register(DynamicVillages.MINE_ROOM_MENU.get(), com.alex.test.ui.screen.MineRoomScreen::new);
        event.register(DynamicVillages.DIG_SITE_ROOM_MENU.get(), com.alex.test.ui.screen.DigSiteRoomScreen::new);
        event.register(DynamicVillages.TAVERN_ROOM_MENU.get(), com.alex.test.ui.screen.TavernRoomScreen::new);
        if (com.alex.test.village.villagers.cartographer.CartographerSwitch.ON) {
            event.register(DynamicVillages.VILLAGE_MAP_MENU.get(), com.alex.test.ui.screen.VillageMapScreen::new);
        }
        event.register(DynamicVillages.BUTCHERY_ROOM_MENU.get(), com.alex.test.ui.screen.ButcheryRoomScreen::new);
        event.register(DynamicVillages.RANCH_ROOM_MENU.get(), com.alex.test.ui.screen.RanchRoomScreen::new);
        event.register(DynamicVillages.BUILDER_DESK_MENU.get(), com.alex.test.ui.screen.BuilderDeskScreen::new);
    }

    /** The two-argument {@code register} the 1.21 event had, onto 1.20.1's {@code MenuScreens.register}. */
    private static final class MenuScreensRegistrar {
        <M extends net.minecraft.world.inventory.AbstractContainerMenu,
                U extends net.minecraft.client.gui.screens.Screen & net.minecraft.client.gui.screens.inventory.MenuAccess<M>>
        void register(net.minecraft.world.inventory.MenuType<? extends M> type,
                net.minecraft.client.gui.screens.MenuScreens.ScreenConstructor<M, U> factory) {
            net.minecraft.client.gui.screens.MenuScreens.register(type, factory);
        }
    }
}
