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
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;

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

    public static final DeferredHolder<EntityType<?>, EntityType<NpcEntity>> NPC =
            ENTITY_TYPES.register("npc",
                    () -> EntityType.Builder.<NpcEntity>of(NpcEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("npc"));

    public static final DeferredHolder<EntityType<?>, EntityType<MayorEntity>> MAYOR =
            ENTITY_TYPES.register("mayor",
                    () -> EntityType.Builder.<MayorEntity>of(MayorEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("mayor"));

    public static final DeferredHolder<EntityType<?>, EntityType<VisitorEntity>> VISITOR =
            ENTITY_TYPES.register("visitor",
                    () -> EntityType.Builder.<VisitorEntity>of(VisitorEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("visitor"));

    public static final DeferredHolder<EntityType<?>, EntityType<NomadEntity>> NOMAD =
            ENTITY_TYPES.register("nomad",
                    () -> EntityType.Builder.<NomadEntity>of(NomadEntity::new, MobCategory.CREATURE)
                            .sized(0.6F, NPC_HEIGHT)
                            .build("nomad"));

    public static final DeferredHolder<EntityType<?>, EntityType<ChairSeatEntity>> CHAIR_SEAT =
            ENTITY_TYPES.register("chair_seat",
                    () -> EntityType.Builder.<ChairSeatEntity>of(ChairSeatEntity::new, MobCategory.MISC)
                            .sized(0.1F, 0.1F)
                            .passengerAttachments(0.1F)
                            .noSummon()
                            .build("chair_seat"));

    /** The cleric's thrown healing bottle; tracked every tick so its curve looks smooth. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.HealingBottleEntity>> HEALING_BOTTLE =
            ENTITY_TYPES.register("healing_bottle",
                    () -> EntityType.Builder.<com.alex.test.entity.HealingBottleEntity>of(
                                    com.alex.test.entity.HealingBottleEntity::new, MobCategory.MISC)
                            .sized(0.25F, 0.25F)
                            .clientTrackingRange(6)
                            .updateInterval(1)
                            .noSummon()
                            .build("healing_bottle"));

    /** The mage's Arcane Bolt; tracked every tick so its curve looks smooth. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.ArcaneBoltEntity>> ARCANE_BOLT =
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
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.peddler.NightPeddlerEntity>> NIGHT_PEDDLER =
            ENTITY_TYPES.register("night_peddler",
                    () -> EntityType.Builder.<com.alex.test.entity.peddler.NightPeddlerEntity>of(
                                    com.alex.test.entity.peddler.NightPeddlerEntity::new, MobCategory.MISC)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(8)
                            .build("night_peddler"));

    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.warlord.RaidWarlord>> RAID_WARLORD =
            ENTITY_TYPES.register("raid_warlord",
                    () -> EntityType.Builder.<com.alex.test.village.raid.warlord.RaidWarlord>of(
                                    com.alex.test.village.raid.warlord.RaidWarlord::new, MobCategory.MONSTER)
                            .sized(1.4F, 3.0F)
                            .clientTrackingRange(4)
                            .build("raid_warlord"));

    /** The copper golem of a village (docs/features/golems/2026-12-27-golems-release-d.plan.md). */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.golem.copper.CopperGolemEntity>> COPPER_GOLEM =
            ENTITY_TYPES.register("copper_golem",
                    () -> EntityType.Builder.<com.alex.test.village.golem.copper.CopperGolemEntity>of(
                                    com.alex.test.village.golem.copper.CopperGolemEntity::new, MobCategory.MISC)
                            .sized(0.5F, 1.0F)
                            .eyeHeight(0.8F)
                            .clientTrackingRange(10)
                            .build("copper_golem"));

    /** The Raiding Thief (docs/features/raids/2026-12-22-raiding-thief.plan.md). */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.RaidThief>> RAIDING_THIEF =
            ENTITY_TYPES.register("raiding_thief",
                    () -> EntityType.Builder.<com.alex.test.village.raid.RaidThief>of(
                                    com.alex.test.village.raid.RaidThief::new, MobCategory.MONSTER)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(8)
                            .build("raiding_thief"));

    /** The Toller (docs/features/raids/2026-12-27-toller-raid.plan.md). Tracked far: his toll is heard all over the village. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.toller.Toller>> TOLLER =
            ENTITY_TYPES.register("toller",
                    () -> EntityType.Builder.<com.alex.test.village.raid.toller.Toller>of(
                                    com.alex.test.village.raid.toller.Toller::new, MobCategory.MISC)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(10)
                            .build("toller"));

    /** The dead illagers who climb out of the ground beside him. Kept and saved by his raid (RisenBand), so nobody summons one. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.toller.Risen>> RISEN =
            ENTITY_TYPES.register("risen",
                    () -> EntityType.Builder.<com.alex.test.village.raid.toller.Risen>of(
                                    com.alex.test.village.raid.toller.Risen::new, MobCategory.MONSTER)
                            .sized(0.6F, 1.95F)
                            .clientTrackingRange(8)
                            .noSummon()
                            .build("risen"));

    /** The ring that flies from his bell. It flies by itself on both sides, so its place is never sent again. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.toller.TollerBolt>> TOLLER_BOLT =
            ENTITY_TYPES.register("toller_bolt",
                    () -> EntityType.Builder.<com.alex.test.village.raid.toller.TollerBolt>of(
                                    com.alex.test.village.raid.toller.TollerBolt::new, MobCategory.MISC)
                            .sized(0.4F, 0.4F)
                            .clientTrackingRange(6)
                            .updateInterval(Integer.MAX_VALUE)
                            .noSummon()
                            .build("toller_bolt"));

    /** Two dead hands of his Grave. Low: whoever is held must reach over it. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.toller.TollerGrip>> TOLLER_GRIP =
            ENTITY_TYPES.register("toller_grip",
                    () -> EntityType.Builder.<com.alex.test.village.raid.toller.TollerGrip>of(
                                    com.alex.test.village.raid.toller.TollerGrip::new, MobCategory.MISC)
                            .sized(1.5F, 0.8F)
                            .clientTrackingRange(5)
                            .updateInterval(Integer.MAX_VALUE)
                            .noSummon()
                            .build("toller_grip"));

    /** The staff he leaves standing in the ground when his bell tears off. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.village.raid.toller.TollerStaff>> TOLLER_STAFF =
            ENTITY_TYPES.register("toller_staff",
                    () -> EntityType.Builder.<com.alex.test.village.raid.toller.TollerStaff>of(
                                    com.alex.test.village.raid.toller.TollerStaff::new, MobCategory.MISC)
                            .sized(0.3F, 2.4F)
                            .clientTrackingRange(10)
                            .updateInterval(Integer.MAX_VALUE)
                            .noSummon()
                            .build("toller_staff"));

    /** A stand-in showing the Mini Merchant model; spawned by /villager preview minimerchant. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.MiniMerchantPreview>> MINI_MERCHANT_PREVIEW =
            ENTITY_TYPES.register("mini_merchant_preview",
                    () -> EntityType.Builder.<com.alex.test.entity.MiniMerchantPreview>of(
                                    com.alex.test.entity.MiniMerchantPreview::new, MobCategory.MISC)
                            .sized(0.6F, com.alex.test.entity.merchant.MerchantKind.MINI.boxHeight())
                            .build("mini_merchant_preview"));

    /** The same stand-in showing the Mid Merchant model; spawned by /villager preview midmerchant. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.MiniMerchantPreview>> MID_MERCHANT_PREVIEW =
            ENTITY_TYPES.register("mid_merchant_preview",
                    () -> EntityType.Builder.<com.alex.test.entity.MiniMerchantPreview>of(
                                    com.alex.test.entity.MiniMerchantPreview::new, MobCategory.MISC)
                            .sized(0.6F, com.alex.test.entity.merchant.MerchantKind.MID.boxHeight())
                            .build("mid_merchant_preview"));

    /** The same stand-in showing the Large Merchant model; spawned by /villager preview largemerchant. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.MiniMerchantPreview>> LARGE_MERCHANT_PREVIEW =
            ENTITY_TYPES.register("large_merchant_preview",
                    () -> EntityType.Builder.<com.alex.test.entity.MiniMerchantPreview>of(
                                    com.alex.test.entity.MiniMerchantPreview::new, MobCategory.MISC)
                            .sized(0.6F, com.alex.test.entity.merchant.MerchantKind.LARGE.boxHeight())
                            .build("large_merchant_preview"));

    /** A merchant's laid-out goods (his model, pieces only), at his stand while he walks free; never saved. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.merchant.StallDisplayEntity>> STALL_DISPLAY =
            ENTITY_TYPES.register("stall_display",
                    () -> EntityType.Builder.<com.alex.test.entity.merchant.StallDisplayEntity>of(
                                    com.alex.test.entity.merchant.StallDisplayEntity::new, MobCategory.MISC)
                            .sized(0.5F, 0.5F).noSummon().clientTrackingRange(10)
                            .build("stall_display"));

    /** A merchant's sign beside a room stall's door; never saved. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.alex.test.entity.merchant.StallSignEntity>> STALL_SIGN =
            ENTITY_TYPES.register("stall_sign",
                    () -> EntityType.Builder.<com.alex.test.entity.merchant.StallSignEntity>of(
                                    com.alex.test.entity.merchant.StallSignEntity::new, MobCategory.MISC)
                            .sized(0.5F, 0.5F).noSummon().clientTrackingRange(10)
                            .build("stall_sign"));


    // Menu types -----------------------------------------------------------------
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<VillagerMenu>> VILLAGER_MENU =
            MENU_TYPES.register("villager_menu",
                    () -> IMenuTypeExtension.create(VillagerMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<MayorStatsMenu>> MAYOR_STATS_MENU =
            MENU_TYPES.register("mayor_stats_menu",
                    () -> IMenuTypeExtension.create(MayorStatsMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<MerchantMenu>> MERCHANT_MENU =
            MENU_TYPES.register("merchant_menu",
                    () -> IMenuTypeExtension.create(MerchantMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.PeddlerMenu>> PEDDLER_MENU =
            MENU_TYPES.register("peddler_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.PeddlerMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<LumberjackSettingsMenu>>
            LUMBERJACK_SETTINGS_MENU =
            MENU_TYPES.register("lumberjack_settings_menu",
                    () -> IMenuTypeExtension.create(LumberjackSettingsMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<GuardSettingsMenu>>
            GUARD_SETTINGS_MENU =
            MENU_TYPES.register("guard_settings_menu",
                    () -> IMenuTypeExtension.create(GuardSettingsMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<FarmerSettingsMenu>>
            FARMER_SETTINGS_MENU =
            MENU_TYPES.register("farmer_settings_menu",
                    () -> IMenuTypeExtension.create(FarmerSettingsMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<GenericSettingsMenu>>
            GENERIC_SETTINGS_MENU =
            MENU_TYPES.register("generic_settings_menu",
                    () -> IMenuTypeExtension.create(GenericSettingsMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<StorageRoomMenu>> STORAGE_ROOM_MENU =
            MENU_TYPES.register("storage_room_menu",
                    () -> IMenuTypeExtension.create(StorageRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.HouseRoomMenu>> HOUSE_ROOM_MENU =
            MENU_TYPES.register("house_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.HouseRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.MineRoomMenu>> MINE_ROOM_MENU =
            MENU_TYPES.register("mine_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.MineRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.DigSiteRoomMenu>> DIG_SITE_ROOM_MENU =
            MENU_TYPES.register("dig_site_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.DigSiteRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.TavernRoomMenu>> TAVERN_ROOM_MENU =
            MENU_TYPES.register("tavern_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.TavernRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.KitchenRoomMenu>> KITCHEN_ROOM_MENU =
            MENU_TYPES.register("kitchen_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.KitchenRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.ForgeRoomMenu>> FORGE_ROOM_MENU =
            MENU_TYPES.register("forge_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.ForgeRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.SchoolRoomMenu>> SCHOOL_ROOM_MENU =
            MENU_TYPES.register("school_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.SchoolRoomMenu::new));

    /** One Library, opened from its token or from the Mayor (12-28). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.LibraryRoomMenu>> LIBRARY_ROOM_MENU =
            MENU_TYPES.register("library_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.LibraryRoomMenu::new));

    /** One Merchant Stall, opened from its token or from the Mayor (12-28). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.StallRoomMenu>> STALL_ROOM_MENU =
            MENU_TYPES.register("stall_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.StallRoomMenu::new));

    /** One Archery Range, opened from its token or from the Mayor (12-28). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.ArcheryRangeMenu>> ARCHERY_RANGE_MENU =
            MENU_TYPES.register("archery_range_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.ArcheryRangeMenu::new));

    /** A Town Hall, opened from its token or from the Mayor (12-29). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.TownHallMenu>> TOWN_HALL_MENU =
            MENU_TYPES.register("town_hall_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.TownHallMenu::new));

    /** One Golem Workshop, opened from its token or from the Mayor (a menu since 12-29). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.GolemWorkshopMenu>> GOLEM_WORKSHOP_MENU =
            MENU_TYPES.register("golem_workshop_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.GolemWorkshopMenu::new));

    /** One Watchtower, opened from its token or from the Mayor (12-28). */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.WatchtowerMenu>> WATCHTOWER_MENU =
            MENU_TYPES.register("watchtower_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.WatchtowerMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.InfirmaryRoomMenu>> INFIRMARY_ROOM_MENU =
            MENU_TYPES.register("infirmary_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.InfirmaryRoomMenu::new));

    /** Not registered, and never opened, while the Cartographer is switched off. */
    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.VillageMapMenu>> VILLAGE_MAP_MENU =
            com.alex.test.village.villagers.cartographer.CartographerSwitch.ON
                    ? MENU_TYPES.register("village_map_menu",
                            () -> IMenuTypeExtension.create(com.alex.test.ui.VillageMapMenu::new))
                    : DeferredHolder.create(net.minecraft.core.registries.Registries.MENU,
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MODID, "village_map_menu"));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.ButcheryRoomMenu>> BUTCHERY_ROOM_MENU =
            MENU_TYPES.register("butchery_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.ButcheryRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.RanchRoomMenu>> RANCH_ROOM_MENU =
            MENU_TYPES.register("ranch_room_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.RanchRoomMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<com.alex.test.ui.BuilderDeskMenu>> BUILDER_DESK_MENU =
            MENU_TYPES.register("builder_desk_menu",
                    () -> IMenuTypeExtension.create(com.alex.test.ui.BuilderDeskMenu::new));

    // ============================================================================

    public DynamicVillages(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.register(NpcAttributes.class);
        LegacyModId.register(modEventBus);

        ENTITY_TYPES.register(modEventBus);
        com.alex.test.village.golem.VillageGolem.ATTACHMENTS.register(modEventBus);
        com.alex.test.village.golem.VillageSnowGolem.ATTACHMENTS.register(modEventBus);
        com.alex.test.village.golem.Frost.ATTACHMENTS.register(modEventBus);
        MENU_TYPES.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModItems.register(modEventBus);
        ModSounds.register(modEventBus);
        com.alex.test.village.raid.toller.RingingEars.register(modEventBus);
        com.alex.test.village.raid.toller.CalledClips.register();
        ModCreativeModeTabs.register(modEventBus);

        // Custom payload types, codecs and server-side handlers.
        modEventBus.addListener(ModPayloads::register);
        // ./gradlew runData: settings-screen text into en_us.json for translators.
        modEventBus.addListener(com.alex.test.datagen.SettingsLangData::gather);
        // The One Probe's look-at lines. Jade and WTHIT find theirs on their own (TownTopiaJade, waila_plugins.json);
        // The One Probe is asked through InterModComms, and only when it is installed, so its classes never load without it.
        if (net.neoforged.fml.ModList.get().isLoaded("theoneprobe")) {
            modEventBus.addListener(com.alex.test.compat.top.TownTopiaProbe::enqueue);
        }
        NeoForge.EVENT_BUS.addListener(DynamicVillages::onAddReloadListeners);
        NeoForge.EVENT_BUS.addListener(com.alex.test.village.building.StorageBuilding::onTagsUpdated);
        NeoForge.EVENT_BUS.addListener(com.alex.test.village.visitors.MerchantCatalog::onTagsUpdated);
        NeoForge.EVENT_BUS.addListener(com.alex.test.village.economy.MarketPrices::onTagsUpdated);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(DynamicVillages::onServerAboutToStart);
        NeoForge.EVENT_BUS.addListener(DynamicVillages::onServerStarted);
        NeoForge.EVENT_BUS.register(com.alex.test.village.economy.OrderPickup.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.brain.PlayerGifts.class);
        NeoForge.EVENT_BUS.addListener(DynamicVillages::onServerStopping);
        NeoForge.EVENT_BUS.addListener(DynamicVillages::onServerStopped);
        NeoForge.EVENT_BUS.register(ItemFrameTokenCleanupEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.tokens.TokenFrameGuard.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.tokens.VillageItemTooltipEvents.class);
        NeoForge.EVENT_BUS.register(GuardPostEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.stuckwatch.StuckWatch.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.cartography.VillageMaps.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.cartography.VillageTrips.class);
        NeoForge.EVENT_BUS.register(GuardThreatEvents.class);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                com.alex.test.command.StressTestCommands::keepEndlessAlive);
        NeoForge.EVENT_BUS.register(com.alex.test.village.chat.TownFightBar.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.plan.BuilderPlans.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.BuildOrders.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.FreeBuild.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.ProjectBlueprints.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.BlueprintDownloads.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.SiteTally.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.project.OrderTokens.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.builder.copy.PlacedLand.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.miner.PlacedOre.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.raid.RaidEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.raid.OmenRights.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.golem.GolemEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.golem.GolemShieldGoal.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.golem.GolemRuleEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.golem.SnowGolemEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.golem.SnowThrows.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.golem.Frost.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.delete.VillageDelete.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.delete.DeletedVillages.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.cleric.behavior.GuardianAngel.class);
        // After it: a master cleric's save comes first.
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.cleric.behavior.KnockedDown.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.cleric.behavior.ClericCastDemo.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.butcher.behavior.ButcherSharpenDemo.class);
        NeoForge.EVENT_BUS.register(com.alex.test.animation.FlyguysDemo.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.tradesman.behavior.TradeShow.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.brain.TalkShow.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.brain.LibraryShow.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.guard.GuardSkillEffects.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.archer.ArcherEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.mage.behavior.MageSpells.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.mage.behavior.MageCastDemo.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.raid.warlord.WarlordShowcase.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.mage.behavior.MageLights.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.tradesman.SellBoxEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.claims.ClaimLock.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.claims.LandGuard.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.claims.HostileWatch.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.names.VillageNameSync.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.names.VillageWelcome.class);
        NeoForge.EVENT_BUS.register(com.alex.test.network.VillagerDiaryPayloads.class);
        NeoForge.EVENT_BUS.register(com.alex.test.network.OverviewAsks.class);
        NeoForge.EVENT_BUS.register(com.alex.test.town.MayorBookMarks.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.enchanter.EnchanterDarkness.class);
        NeoForge.EVENT_BUS.register(com.alex.test.command.ConsoleChatRelay.class);
        NeoForge.EVENT_BUS.register(com.alex.test.command.SpawnedVillagers.class);
        // Villages on players' map mods (Diorama, Xaero's, JourneyMap); each map mod is optional.
        NeoForge.EVENT_BUS.register(com.alex.test.compat.maps.MapEvents.class);
        // Automated-testing kit: /vtest commands plus the behaviour timeline sampler.
        NeoForge.EVENT_BUS.register(BehaviorWatcher.class);
        // Headless-only crop random ticks — vanilla skips them with no player online.
        NeoForge.EVENT_BUS.register(HeadlessRandomTicker.class);

        // VillageManager.INSTANCE handles events for the /villager graph scan village.
        NeoForge.EVENT_BUS.register(VillageManager.INSTANCE);
        // VillageManagerRegistry.Events handles town-hall-frame villages.
        NeoForge.EVENT_BUS.register(VillageManagerRegistry.Events.class);
        // A Town Hall token on a generated village's bell takes that village over.
        NeoForge.EVENT_BUS.register(com.alex.test.village.takeover.VanillaVillageTakeover.Events.class);
        NeoForge.EVENT_BUS.register(VillageSleepEvents.class);
        // The village calendar: day numbers that survive /time set (VillageDays).
        NeoForge.EVENT_BUS.register(com.alex.test.village.VillageDaysEvents.class);
        // Visitors camping overnight: breaking their fire upsets them.
        NeoForge.EVENT_BUS.register(com.alex.test.village.visitors.TravelerCampEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.building.CauldronEvents.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.visitors.MerchantParcels.class);
        // Auction bids held with the world; settles auctions their merchant never came back to settle.
        NeoForge.EVENT_BUS.register(com.alex.test.village.visitors.AuctionEscrow.class);
        NeoForge.EVENT_BUS.register(com.alex.test.entity.peddler.NightPeddlerSpawner.class);
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.butcher.lead.LeadEvents.class);
        // A butcher's kill: the skill's share on top of the vanilla drops, marked for pickup.
        NeoForge.EVENT_BUS.register(com.alex.test.village.villagers.butcher.ButcherDrops.class);
        // Far villagers stay awake: switches and state reset with the server (FarAwake).
        NeoForge.EVENT_BUS.register(com.alex.test.village.farawake.FarAwake.Events.class);

        // A waystone for each village, only when Waystones is installed.
        com.alex.test.compat.waystones.WaystonesCompat.init();

        LegacyModId.copyOldConfig(ModConfig.Type.COMMON); // settings from before the TownTopia rename
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    public static boolean isServerStopping() {
        return serverStopping;
    }

    private static void onAddReloadListeners(net.neoforged.neoforge.event.AddReloadListenerEvent event) {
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
        com.alex.test.village.WalkBody.forgetWalkers();
        com.alex.test.village.walk.WalkEvents.forgetAll();
        com.alex.test.village.golem.walk.WideGround.forgetAll();
        com.alex.test.village.VillageChairs.forgetAll();
        com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity.clearTestWriting();
        com.alex.test.village.brain.LibraryActivity.forgetVisits();
        // Who had its evening moment or its fright tonight: another world has other nights.
        com.alex.test.village.brain.HomeMoments.forgetAll();
        com.alex.test.village.brain.HomeThings.forgetAll();
        com.alex.test.village.brain.NightScare.forgetAll();
        com.alex.test.village.brain.NightOutings.forgetAll();
        com.alex.test.village.brain.NoticePlayers.forgetAll();
        com.alex.test.village.brain.PlayerGifts.forgetAll();
        com.alex.test.village.brain.DiaryNews.forgetAll();
        com.alex.test.village.letters.LettersClock.forgetAll();
        // What the cooks were making.
        com.alex.test.village.villagers.cook.KitchenBoard.clear();
        com.alex.test.village.villagers.cook.KitchenQueue.clear();
        // Who was on the way to the smith.
        com.alex.test.village.villagers.enchanter.BookFitting.clear();
        com.alex.test.village.villagers.blacksmith.GearMending.clear();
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
        com.alex.test.village.letters.LettersCommands.register(event.getDispatcher());
        com.alex.test.compat.waystones.WaystonesCompat.registerCommands(event.getDispatcher());
    }
}
