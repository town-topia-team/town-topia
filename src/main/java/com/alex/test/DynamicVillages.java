package com.alex.test;

import com.alex.test.village.NavGraph;
import com.alex.test.client.NpcAttributes;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.ChairSeatEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.command.VillagerCommands;
import com.alex.test.network.ModPayloads;
import com.alex.test.testkit.BehaviorWatcher;
import com.alex.test.testkit.HeadlessRandomTicker;
import com.alex.test.testkit.TestCommands;
import com.alex.test.ui.GenericSettingsMenu;
import com.alex.test.ui.FarmerSettingsMenu;
import com.alex.test.ui.GuardSettingsMenu;
import com.alex.test.ui.LumberjackSettingsMenu;
import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.ui.MerchantMenu;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.village.villagers.guard.behavior.GuardPostEvents;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import com.alex.test.village.villagers.guard.behavior.GuardThreatEvents;
import com.alex.test.village.villagers.farmer.crops.CropDefinitionReloadListener;
import com.alex.test.village.tokens.ItemFrameTokenCleanupEvents;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillageSleepEvents;
import com.alex.test.ui.VillagerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.extensions.IForgeMenuType;

@Mod(DynamicVillages.MODID)
public class DynamicVillages {

    public static final String MODID = "towntopia";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static volatile boolean serverStopping;

    // Entity types ---------------------------------------------------------------

    /**
     * Hitbox height shared by every villager-shaped entity. Vanilla's 1.95 stood
     * 2.0125 tall on a carpet, taller than a doorway: a villager could not step
     * onto a rug from a door, and a carpeted room two blocks high could not hold
     * one at all. The nav graph plans with this same number.
     */
    public static final float NPC_HEIGHT = (float) NavGraph.ENTITY_HEIGHT;

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    public static final RegistryObject<EntityType<NpcEntity>> NPC =
            ENTITY_TYPES.register("npc",
                    () -> EntityType.Builder.<NpcEntity>of(NpcEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("npc"));

    public static final RegistryObject<EntityType<MayorEntity>> MAYOR =
            ENTITY_TYPES.register("mayor",
                    () -> EntityType.Builder.<MayorEntity>of(MayorEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("mayor"));

    public static final RegistryObject<EntityType<VisitorEntity>> VISITOR =
            ENTITY_TYPES.register("visitor",
                    () -> EntityType.Builder.<VisitorEntity>of(VisitorEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("visitor"));

    public static final RegistryObject<EntityType<NomadEntity>> NOMAD =
            ENTITY_TYPES.register("nomad",
                    () -> EntityType.Builder.<NomadEntity>of(NomadEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("nomad"));

    public static final RegistryObject<EntityType<ChairSeatEntity>> CHAIR_SEAT =
            ENTITY_TYPES.register("chair_seat",
                    () -> EntityType.Builder.<ChairSeatEntity>of(ChairSeatEntity::new, MobCategory.MISC)
                            .sized(0.1F, 0.1F)
                            .noSummon()
                            .build("chair_seat"));

    /** The cleric's thrown healing orb; tracked every tick so its curve looks smooth. */
    public static final RegistryObject<EntityType<com.alex.test.entity.HealingOrbEntity>> HEALING_ORB =
            ENTITY_TYPES.register("healing_orb",
                    () -> EntityType.Builder.<com.alex.test.entity.HealingOrbEntity>of(
                                    com.alex.test.entity.HealingOrbEntity::new, MobCategory.MISC)
                            .sized(0.3F, 0.3F)
                            .clientTrackingRange(6)
                            .updateInterval(1)
                            .noSummon()
                            .build("healing_orb"));

    /** The mage's Arcane Bolt; tracked every tick so its curve looks smooth. */
    public static final RegistryObject<EntityType<com.alex.test.entity.ArcaneBoltEntity>> ARCANE_BOLT =
            ENTITY_TYPES.register("arcane_bolt",
                    () -> EntityType.Builder.<com.alex.test.entity.ArcaneBoltEntity>of(
                                    com.alex.test.entity.ArcaneBoltEntity::new, MobCategory.MISC)
                            .sized(0.25F, 0.25F)
                            .clientTrackingRange(6)
                            .updateInterval(1)
                            .noSummon()
                            .build("arcane_bolt"));

    /**
     * The Illager Warlord, leader of the Bad Omen raid's last wave. A monster, so
     * guards and archers fight it by default (GuardMobPolicy). 3.0 tall so hits
     * reach its eyes (it is drawn 1.7 times a vanilla illager); that still needs
     * only 3 blocks of headroom. Tracked for 4 chunks: its boss bar shows that far.
     */
    /** The Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md). */
    public static final RegistryObject<EntityType<com.alex.test.entity.peddler.NightPeddlerEntity>> NIGHT_PEDDLER =
            ENTITY_TYPES.register("night_peddler",
                    () -> EntityType.Builder.<com.alex.test.entity.peddler.NightPeddlerEntity>of(
                                    com.alex.test.entity.peddler.NightPeddlerEntity::new, MobCategory.MISC)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(8)
                            .build("night_peddler"));

    public static final RegistryObject<EntityType<com.alex.test.village.raid.warlord.RaidWarlord>> RAID_WARLORD =
            ENTITY_TYPES.register("raid_warlord",
                    () -> EntityType.Builder.<com.alex.test.village.raid.warlord.RaidWarlord>of(
                                    com.alex.test.village.raid.warlord.RaidWarlord::new, MobCategory.MONSTER)
                            .sized(1.4F, 3.0F)
                            .clientTrackingRange(4)
                            .build("raid_warlord"));

    /** The Raiding Thief (docs/features/raids/2026-12-22-raiding-thief.plan.md). */
    public static final RegistryObject<EntityType<com.alex.test.village.raid.RaidThief>> RAIDING_THIEF =
            ENTITY_TYPES.register("raiding_thief",
                    () -> EntityType.Builder.<com.alex.test.village.raid.RaidThief>of(
                                    com.alex.test.village.raid.RaidThief::new, MobCategory.MONSTER)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(8)
                            .build("raiding_thief"));

    /** A stand-in showing the Mini Merchant model; spawned by /villager preview minimerchant. */
    public static final RegistryObject<EntityType<com.alex.test.entity.MiniMerchantPreview>> MINI_MERCHANT_PREVIEW =
            ENTITY_TYPES.register("mini_merchant_preview",
                    () -> EntityType.Builder.<com.alex.test.entity.MiniMerchantPreview>of(
                                    com.alex.test.entity.MiniMerchantPreview::new, MobCategory.MISC)
                            .sized(0.6F, com.alex.test.entity.merchant.MerchantKind.MINI.boxHeight())
                            .build("mini_merchant_preview"));

    /** The same stand-in showing the Mid Merchant model; spawned by /villager preview midmerchant. */
    public static final RegistryObject<EntityType<com.alex.test.entity.MiniMerchantPreview>> MID_MERCHANT_PREVIEW =
            ENTITY_TYPES.register("mid_merchant_preview",
                    () -> EntityType.Builder.<com.alex.test.entity.MiniMerchantPreview>of(
                                    com.alex.test.entity.MiniMerchantPreview::new, MobCategory.MISC)
                            .sized(0.6F, com.alex.test.entity.merchant.MerchantKind.MID.boxHeight())
                            .build("mid_merchant_preview"));

    /** The same stand-in showing the Large Merchant model; spawned by /villager preview largemerchant. */
    public static final RegistryObject<EntityType<com.alex.test.entity.MiniMerchantPreview>> LARGE_MERCHANT_PREVIEW =
            ENTITY_TYPES.register("large_merchant_preview",
                    () -> EntityType.Builder.<com.alex.test.entity.MiniMerchantPreview>of(
                                    com.alex.test.entity.MiniMerchantPreview::new, MobCategory.MISC)
                            .sized(0.6F, com.alex.test.entity.merchant.MerchantKind.LARGE.boxHeight())
                            .build("large_merchant_preview"));

    /** A merchant's laid-out goods (his model, pieces only), at his stand while he walks free; never saved. */
    public static final RegistryObject<EntityType<com.alex.test.entity.merchant.StallDisplayEntity>> STALL_DISPLAY =
            ENTITY_TYPES.register("stall_display",
                    () -> EntityType.Builder.<com.alex.test.entity.merchant.StallDisplayEntity>of(
                                    com.alex.test.entity.merchant.StallDisplayEntity::new, MobCategory.MISC)
                            .sized(0.5F, 0.5F).noSummon().clientTrackingRange(10)
                            .build("stall_display"));

    /** A merchant's sign beside a room stall's door; never saved. */
    public static final RegistryObject<EntityType<com.alex.test.entity.merchant.StallSignEntity>> STALL_SIGN =
            ENTITY_TYPES.register("stall_sign",
                    () -> EntityType.Builder.<com.alex.test.entity.merchant.StallSignEntity>of(
                                    com.alex.test.entity.merchant.StallSignEntity::new, MobCategory.MISC)
                            .sized(0.5F, 0.5F).noSummon().clientTrackingRange(10)
                            .build("stall_sign"));


    // Menu types -----------------------------------------------------------------
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, MODID);

    public static final RegistryObject<MenuType<VillagerMenu>> VILLAGER_MENU =
            MENU_TYPES.register("villager_menu",
                    () -> IForgeMenuType.create(VillagerMenu::new));

    public static final RegistryObject<MenuType<MayorStatsMenu>> MAYOR_STATS_MENU =
            MENU_TYPES.register("mayor_stats_menu",
                    () -> IForgeMenuType.create(MayorStatsMenu::new));

    public static final RegistryObject<MenuType<MerchantMenu>> MERCHANT_MENU =
            MENU_TYPES.register("merchant_menu",
                    () -> IForgeMenuType.create(MerchantMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.PeddlerMenu>> PEDDLER_MENU =
            MENU_TYPES.register("peddler_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.PeddlerMenu::new));

    public static final RegistryObject<MenuType<LumberjackSettingsMenu>>
            LUMBERJACK_SETTINGS_MENU =
            MENU_TYPES.register("lumberjack_settings_menu",
                    () -> IForgeMenuType.create(LumberjackSettingsMenu::new));

    public static final RegistryObject<MenuType<GuardSettingsMenu>>
            GUARD_SETTINGS_MENU =
            MENU_TYPES.register("guard_settings_menu",
                    () -> IForgeMenuType.create(GuardSettingsMenu::new));

    public static final RegistryObject<MenuType<FarmerSettingsMenu>>
            FARMER_SETTINGS_MENU =
            MENU_TYPES.register("farmer_settings_menu",
                    () -> IForgeMenuType.create(FarmerSettingsMenu::new));

    public static final RegistryObject<MenuType<GenericSettingsMenu>>
            GENERIC_SETTINGS_MENU =
            MENU_TYPES.register("generic_settings_menu",
                    () -> IForgeMenuType.create(GenericSettingsMenu::new));

    public static final RegistryObject<MenuType<StorageRoomMenu>> STORAGE_ROOM_MENU =
            MENU_TYPES.register("storage_room_menu",
                    () -> IForgeMenuType.create(StorageRoomMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.HouseRoomMenu>> HOUSE_ROOM_MENU =
            MENU_TYPES.register("house_room_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.HouseRoomMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.MineRoomMenu>> MINE_ROOM_MENU =
            MENU_TYPES.register("mine_room_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.MineRoomMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.DigSiteRoomMenu>> DIG_SITE_ROOM_MENU =
            MENU_TYPES.register("dig_site_room_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.DigSiteRoomMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.TavernRoomMenu>> TAVERN_ROOM_MENU =
            MENU_TYPES.register("tavern_room_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.TavernRoomMenu::new));

    /** Not registered, and never opened, while the Cartographer is switched off. */
    public static final RegistryObject<MenuType<com.alex.test.ui.VillageMapMenu>> VILLAGE_MAP_MENU =
            com.alex.test.village.villagers.cartographer.CartographerSwitch.ON
                    ? MENU_TYPES.register("village_map_menu",
                            () -> IForgeMenuType.create(com.alex.test.ui.VillageMapMenu::new))
                    : RegistryObject.create(new net.minecraft.resources.ResourceLocation(MODID, "village_map_menu"),
                            net.minecraft.core.registries.Registries.MENU, MODID);

    public static final RegistryObject<MenuType<com.alex.test.ui.ButcheryRoomMenu>> BUTCHERY_ROOM_MENU =
            MENU_TYPES.register("butchery_room_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.ButcheryRoomMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.RanchRoomMenu>> RANCH_ROOM_MENU =
            MENU_TYPES.register("ranch_room_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.RanchRoomMenu::new));

    public static final RegistryObject<MenuType<com.alex.test.ui.BuilderDeskMenu>> BUILDER_DESK_MENU =
            MENU_TYPES.register("builder_desk_menu",
                    () -> IForgeMenuType.create(com.alex.test.ui.BuilderDeskMenu::new));

    // ============================================================================

    public DynamicVillages() {
        // Forge 1.20.1 hands the mod bus and container out through the loading context, not the constructor.
        IEventBus modEventBus = net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        modEventBus.register(NpcAttributes.class);
        LegacyModId.register(modEventBus);

        ENTITY_TYPES.register(modEventBus);
        MENU_TYPES.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModItems.register(modEventBus);
        ModSounds.register(modEventBus);
        ModEffects.register(modEventBus);
        ModCreativeModeTabs.register(modEventBus);

        // Custom payload types, codecs and server-side handlers. 1.20.1 has no payload event: the channel opens here,
        // after every type is added (its version counts them).
        ModPayloads.register(new com.alex.test.network.compat.RegisterPayloadHandlersEvent());
        com.alex.test.network.compat.Net.open();
        // ./gradlew runData: settings-screen text into en_us.json for translators.
        modEventBus.addListener(com.alex.test.datagen.SettingsLangData::gather);
        // The One Probe's look-at lines. Jade and WTHIT find theirs on their own (TownTopiaJade, waila_plugins.json);
        // The One Probe is asked through InterModComms, and only when it is installed, so its classes never load without it.
        if (net.minecraftforge.fml.ModList.get().isLoaded("theoneprobe")) {
            modEventBus.addListener(com.alex.test.compat.top.TownTopiaProbe::enqueue);
        }
        MinecraftForge.EVENT_BUS.addListener(DynamicVillages::onAddReloadListeners);
        MinecraftForge.EVENT_BUS.addListener(com.alex.test.village.building.StorageBuilding::onTagsUpdated);
        MinecraftForge.EVENT_BUS.addListener(com.alex.test.village.visitors.MerchantCatalog::onTagsUpdated);
        MinecraftForge.EVENT_BUS.addListener(com.alex.test.village.economy.MarketPrices::onTagsUpdated);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(DynamicVillages::onServerAboutToStart);
        MinecraftForge.EVENT_BUS.addListener(DynamicVillages::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener(DynamicVillages::onServerStopping);
        MinecraftForge.EVENT_BUS.addListener(DynamicVillages::onServerStopped);
        MinecraftForge.EVENT_BUS.register(ItemFrameTokenCleanupEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.tokens.VillageItemTooltipEvents.class);
        MinecraftForge.EVENT_BUS.register(GuardPostEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.stuckwatch.StuckWatch.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.cartography.VillageMaps.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.cartography.VillageTrips.class);
        MinecraftForge.EVENT_BUS.register(GuardThreatEvents.class);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                com.alex.test.command.StressTestCommands::keepEndlessAlive);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.chat.TownFightBar.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.plan.BuilderPlans.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.BuildOrders.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.FreeBuild.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.ProjectBlueprints.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.copy.PlacedLand.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.miner.PlacedOre.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.raid.RaidEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.raid.OmenRights.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.golem.GolemEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.delete.VillageDelete.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.delete.DeletedVillages.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.cleric.behavior.GuardianAngel.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.cleric.behavior.ClericCastDemo.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.butcher.behavior.ButcherSharpenDemo.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.animation.FlyguysDemo.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.tradesman.behavior.TradeShow.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.brain.TalkShow.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.brain.LibraryShow.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.guard.GuardSkillEffects.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.archer.ArcherEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.mage.behavior.MageSpells.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.mage.behavior.MageCastDemo.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.raid.warlord.WarlordShowcase.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.mage.behavior.MageLights.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.tradesman.SellBoxEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.claims.ClaimLock.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.claims.LandGuard.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.claims.HostileWatch.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.names.VillageNameSync.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.names.VillageWelcome.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.town.MayorBookMarks.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.command.ConsoleChatRelay.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.command.SpawnedVillagers.class);
        // Villages on players' map mods (Diorama, Xaero's, JourneyMap); each map mod is optional.
        MinecraftForge.EVENT_BUS.register(com.alex.test.compat.maps.MapEvents.class);
        // Automated-testing kit: /vtest commands plus the behaviour timeline sampler.
        MinecraftForge.EVENT_BUS.register(BehaviorWatcher.class);
        // Headless-only crop random ticks — vanilla skips them with no player online.
        MinecraftForge.EVENT_BUS.register(HeadlessRandomTicker.class);

        // VillageManager.INSTANCE handles events for the /villager graph scan village.
        MinecraftForge.EVENT_BUS.register(VillageManager.INSTANCE);
        // VillageManagerRegistry.Events handles town-hall-frame villages.
        MinecraftForge.EVENT_BUS.register(VillageManagerRegistry.Events.class);
        // A Town Hall token on a generated village's bell takes that village over.
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.takeover.VanillaVillageTakeover.Events.class);
        MinecraftForge.EVENT_BUS.register(VillageSleepEvents.class);
        // The village calendar: day numbers that survive /time set (VillageDays).
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.VillageDaysEvents.class);
        // Visitors camping overnight: breaking their fire upsets them.
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.visitors.TravelerCampEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.building.CauldronEvents.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.visitors.MerchantParcels.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.entity.peddler.NightPeddlerSpawner.class);
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.butcher.lead.LeadEvents.class);
        // A butcher's kill: the skill's share on top of the vanilla drops, marked for pickup.
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.villagers.butcher.ButcherDrops.class);
        // Far villagers stay awake: switches and state reset with the server (FarAwake).
        MinecraftForge.EVENT_BUS.register(com.alex.test.village.farawake.FarAwake.Events.class);

        // A waystone for each village, only when Waystones is installed.
        com.alex.test.compat.waystones.WaystonesCompat.init();

        LegacyModId.copyOldConfig(ModConfig.Type.COMMON); // settings from before the TownTopia rename
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        // The client half (1.21 had a second @Mod class with dist = CLIENT; Forge 1.20.1 allows one per mod).
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            DynamicVillagesClient.init(modEventBus);
        }
    }

    public static boolean isServerStopping() {
        return serverStopping;
    }

    private static void onAddReloadListeners(net.minecraftforge.event.AddReloadListenerEvent event) {
        event.addListener(new CropDefinitionReloadListener());
        event.addListener(new com.alex.test.village.economy.MarketPriceReloadListener());
    }

    private static void onServerAboutToStart(ServerAboutToStartEvent event) {
        serverStopping = false;
    }

    private static void onServerStarted(ServerStartedEvent event) {
        serverStopping = false;
        com.alex.test.village.brain.VillagerDiary.onServerStarted(event.getServer());
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        serverStopping = true;
        VillageManager.INSTANCE.pauseRuntimeMovementForShutdown();
        VillageManagerRegistry registry = VillageManagerRegistry.get(event.getServer());
        for (VillageManager manager : registry.all()) {
            manager.pauseRuntimeMovementForShutdown();
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        serverStopping = true;
        com.alex.test.village.brain.VillagerPause.clear();
        com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity.clearTestWriting();
        com.alex.test.village.brain.LibraryActivity.forgetVisits();
        // Let go of every diary file, so the world can be deleted or moved while the game runs.
        com.alex.test.village.brain.VillagerDiary.closeAll();
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        VillagerCommands.register(event.getDispatcher());
        TestCommands.register(event.getDispatcher());
        com.alex.test.village.villagers.teacher.SchoolCommands.register(event.getDispatcher());
        com.alex.test.command.VillageNameCommands.register(event.getDispatcher());
        com.alex.test.command.VillageSizeCommands.register(event.getDispatcher());
        com.alex.test.village.delete.VillageDelete.register(event.getDispatcher());
        com.alex.test.compat.waystones.WaystonesCompat.registerCommands(event.getDispatcher());
    }
}
