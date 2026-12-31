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
import com.alex.test.ui.screen.StoreroomScreen;
import com.alex.test.client.StorageChestButton;
import com.alex.test.client.StorageTokenHint;
import com.alex.test.client.ChairSeatRenderer;
import com.alex.test.client.ArcherBowPull;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = DynamicVillages.MODID, dist = Dist.CLIENT)
// You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public class DynamicVillagesClient {
    public DynamicVillagesClient(ModContainer container) {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        // Settings the game keeps for itself (ClientConfig.shownOnScreen) are left out of it.
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new ConfigurationScreen(mod, parent,
                (context, key, element) -> ClientConfig.shownOnScreen(key) ? element : null));
        // The player's own display choices (ClientConfig), kept on this computer.
        LegacyModId.copyOldConfig(ModConfig.Type.CLIENT); // settings from before the TownTopia rename
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        // Register the border renderer on the NeoForge GAME bus (not mod bus).
        // Only runs on the physical client because this entire class is @Mod(dist = CLIENT).
        NeoForge.EVENT_BUS.register(VillageBorderRenderer.class);
        NeoForge.EVENT_BUS.register(VillageAlertOutline.class);
        NeoForge.EVENT_BUS.register(BuildingLocateHighlight.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.golem.GolemStatueLines.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.golem.SnowTrailView.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.golem.TugRopeView.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.golem.SnowTargetView.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.golem.FrozenView.class);
        NeoForge.EVENT_BUS.register(StorageChestButton.class);
        NeoForge.EVENT_BUS.register(StorageTokenHint.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.HelpUpHint.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.MerchantRugPrices.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.MerchantAuctionBoard.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.SellBoxNote.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.PlayerGoodsTooltip.class);
        NeoForge.EVENT_BUS.register(com.alex.test.ui.screen.BuilderPlanClient.class);
        NeoForge.EVENT_BUS.register(com.alex.test.ui.screen.BuildOrderClient.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.ConstructionSiteOutline.class);
        NeoForge.EVENT_BUS.register(com.alex.test.ui.screen.SiteGhosts.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.ClaimLandClient.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.KeptAnimals.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.JoinTips.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.MayorBookClient.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.ClientVillageNames.class);
        NeoForge.EVENT_BUS.register(com.alex.test.client.CraftingBubbles.class);
        // Hands the villages the server sent on to whichever map mods are installed.
        NeoForge.EVENT_BUS.register(com.alex.test.compat.maps.client.ClientMaps.class);
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Item properties live in a plain map; register off the parallel setup threads.
        event.enqueueWork(ArcherBowPull::register);
    }

    @SubscribeEvent
    static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(DynamicVillages.CHAIR_SEAT.get(), ChairSeatRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.VILLAGE_BOARD.get(), com.alex.test.client.VillageBoardRenderer::new);
        event.registerEntityRenderer(DynamicVillages.HEALING_BOTTLE.get(),
                net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        // The bolt is light, not a thing: nothing is drawn but its particle trail.
        event.registerEntityRenderer(DynamicVillages.ARCANE_BOLT.get(),
                net.minecraft.client.renderer.entity.NoopRenderer::new);
    }

    @SubscribeEvent
    static void onRegisterKeys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        // Builder's plan: Turn, Mirror, Up, Down (Options, Controls, TownTopia).
        com.alex.test.ui.screen.BuilderPlanClient.registerKeys(event);
        // Stuck catcher ghost: step back, step forward, hide the panel.
        com.alex.test.client.StuckGhostView.registerKeys(event);
        // Open the Mayor's Book from anywhere in the inventory.
        com.alex.test.client.MayorBookClient.registerKeys(event);
    }

    @SubscribeEvent
    static void onRegisterItemDecorations(net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent event) {
        // The small mark on the Mayor's Book when the village has a problem not seen yet.
        com.alex.test.client.MayorBookClient.registerMark(event);
    }

    @SubscribeEvent
    static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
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
                GenericSettingsScreen::windowFor);
        event.register(DynamicVillages.STORAGE_ROOM_MENU.get(), StoreroomScreen::new);
        event.register(DynamicVillages.HOUSE_ROOM_MENU.get(), com.alex.test.ui.screen.BedRoomScreen::new);
        event.register(DynamicVillages.MINE_ROOM_MENU.get(), com.alex.test.ui.screen.MineRoomScreen::new);
        event.register(DynamicVillages.DIG_SITE_ROOM_MENU.get(), com.alex.test.ui.screen.DigSiteRoomScreen::new);
        event.register(DynamicVillages.TAVERN_ROOM_MENU.get(), com.alex.test.ui.screen.TavernRoomScreen::new);
        event.register(DynamicVillages.KITCHEN_ROOM_MENU.get(), com.alex.test.ui.screen.KitchenRoomScreen::new);
        event.register(DynamicVillages.FORGE_ROOM_MENU.get(), com.alex.test.ui.screen.ForgeRoomScreen::new);
        event.register(DynamicVillages.SCHOOL_ROOM_MENU.get(), com.alex.test.ui.screen.SchoolRoomScreen::new);
        event.register(DynamicVillages.LIBRARY_ROOM_MENU.get(), com.alex.test.ui.screen.LibraryRoomScreen::new);
        event.register(DynamicVillages.STALL_ROOM_MENU.get(), com.alex.test.ui.screen.StallRoomScreen::new);
        event.register(DynamicVillages.ARCHERY_RANGE_MENU.get(), com.alex.test.ui.screen.ArcheryRangeScreen::new);
        event.register(DynamicVillages.TOWN_HALL_MENU.get(), com.alex.test.ui.screen.TownHallScreen::new);
        event.register(DynamicVillages.WATCHTOWER_MENU.get(), com.alex.test.ui.screen.WatchtowerScreen::new);
        event.register(DynamicVillages.GOLEM_WORKSHOP_MENU.get(), com.alex.test.ui.screen.GolemWorkshopScreen::new);
        event.register(DynamicVillages.INFIRMARY_ROOM_MENU.get(), com.alex.test.ui.screen.InfirmaryRoomScreen::new);
        if (com.alex.test.village.villagers.cartographer.CartographerSwitch.ON) {
            event.register(DynamicVillages.VILLAGE_MAP_MENU.get(), com.alex.test.ui.screen.VillageMapScreen::new);
        }
        event.register(DynamicVillages.BUTCHERY_ROOM_MENU.get(), com.alex.test.ui.screen.ButcheryRoomScreen::new);
        event.register(DynamicVillages.RANCH_ROOM_MENU.get(), com.alex.test.ui.screen.RanchRoomScreen::new);
        event.register(DynamicVillages.BUILDER_DESK_MENU.get(), com.alex.test.ui.screen.BuilderDeskScreen::new);
    }
}
