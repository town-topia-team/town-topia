package com.alex.test;

import com.alex.test.village.tokens.VillageTokenItem;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Mod item registry. */
public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, DynamicVillages.MODID);

    public static final RegistryObject<Item> LUMBERJACK_TOKEN =
            ITEMS.register("lumberjack_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> GUARD_TOKEN =
            ITEMS.register("guard_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> CAPTAIN_TOKEN =
            ITEMS.register("captain_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> GUARD_POST =
            ITEMS.register("guard_post", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> TOWN_HALL =
            ITEMS.register("town_hall", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> TWO_BED_HOUSE =
            ITEMS.register("2_bed_house", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> FOUR_BED_HOUSE =
            ITEMS.register("4_bed_house", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> SIX_BED_HOUSE =
            ITEMS.register("6_bed_house", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> STORAGE_ROOM =
            ITEMS.register("storage_room", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    // Building tokens for the crafting/food economy professions.
    public static final RegistryObject<Item> KITCHEN =
            ITEMS.register("kitchen", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BUTCHERY =
            ITEMS.register("butchery", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> FORGE =
            ITEMS.register("forge", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> MINE =
            ITEMS.register("mine", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> RANCH =
            ITEMS.register("ranch", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    // Profession tokens assign or switch a resident's job on right-click.
    public static final RegistryObject<Item> FARMER_TOKEN =
            ITEMS.register("farmer_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> RANCHER_TOKEN =
            ITEMS.register("rancher_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> COOK_TOKEN =
            ITEMS.register("cook_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BLACKSMITH_TOKEN =
            ITEMS.register("blacksmith_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BUTCHER_TOKEN =
            ITEMS.register("butcher_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> MINER_TOKEN =
            ITEMS.register("miner_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BUILDER_TOKEN =
            ITEMS.register("builder_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BARD_TOKEN =
            ITEMS.register("bard_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> CLERIC_TOKEN =
            ITEMS.register("cleric_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> DRUID_TOKEN =
            ITEMS.register("druid_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> ENCHANTER_TOKEN =
            ITEMS.register("enchanter_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> TEACHER_TOKEN =
            ITEMS.register("teacher_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> TRADESMAN_TOKEN =
            ITEMS.register("tradesman_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> ARCHER_TOKEN =
            ITEMS.register("archer_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> MAGE_TOKEN =
            ITEMS.register("mage_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    // Buildings for the TekTopia-parity professions.
    public static final RegistryObject<Item> TAVERN =
            ITEMS.register("tavern", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> LIBRARY =
            ITEMS.register("library", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> SCHOOL =
            ITEMS.register("school", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> STALL =
            ITEMS.register("stall", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BARRACKS =
            ITEMS.register("barracks", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> ARCHERY_RANGE =
            ITEMS.register("archery_range", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> WATCHTOWER =
            ITEMS.register("watchtower", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    /** The mages' room: a study station, bookshelves and an amethyst crystal (MageTowerBuilding). */
    public static final RegistryObject<Item> MAGE_TOWER =
            ITEMS.register("mage_tower", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    /** A pit with a ring and a gate, where Relic Hunters dig (DigSiteBuilding). */
    public static final RegistryObject<Item> DIG_SITE =
            ITEMS.register("dig_site", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> RELIC_HUNTER_TOKEN =
            ITEMS.register("relic_hunter_token", () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));

    /** The Cartographers' room: a cartography table each (MapRoomBuilding). */
    public static final RegistryObject<Item> MAP_ROOM = cartographerToken("map_room");

    public static final RegistryObject<Item> CARTOGRAPHER_TOKEN = cartographerToken("cartographer_token");

    /**
     * One of the Cartographer's two tokens. While the job is switched off ({@link CartographerSwitch}) there is no such
     * item, not even for {@code /give}: ask the switch before {@code get()}, which fails then.
     */
    private static RegistryObject<Item> cartographerToken(String name) {
        if (!CartographerSwitch.ON) {
            return RegistryObject.create(new ResourceLocation(DynamicVillages.MODID, name), Registries.ITEM, DynamicVillages.MODID);
        }
        return ITEMS.register(name, () -> new VillageTokenItem(new Item.Properties().stacksTo(1)));
    }

    /** Starter guide, given once on first join; opens as a one-page vanilla book. */
    public static final RegistryObject<Item> GUIDE_BOOK =
            ITEMS.register("guide_book", () -> new GuideBookItem(new Item.Properties().stacksTo(1)));

    /** The Mayor's window in your pocket, taken for free at the Mayor (MayorsBookItem). No recipe. */
    public static final RegistryObject<Item> MAYORS_BOOK =
            ITEMS.register("mayors_book", () -> new MayorsBookItem(new Item.Properties().stacksTo(1)));

    /** Raid trophies (see RaidTrophyItem): hung in the Town Hall, they add fame. */
    public static final RegistryObject<Item> WARBAND_TROPHY =
            ITEMS.register("warband_trophy", () -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.WARBAND, new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> HORDE_TROPHY =
            ITEMS.register("horde_trophy", () -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.HORDE, new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> RIDER_TROPHY =
            ITEMS.register("rider_trophy", () -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.RIDERS, new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> RESCUE_TROPHY =
            ITEMS.register("rescue_trophy", () -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.KIDNAPPERS, new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> OMEN_TROPHY =
            ITEMS.register("omen_trophy", () -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.CHALLENGE, new Item.Properties().stacksTo(1)));
    /** Left where the Illager Warlord falls; it survives lava. */
    public static final RegistryObject<Item> WARLORD_HELM =
            ITEMS.register("warlord_helm", () -> new com.alex.test.village.raid.warlord.WarlordHelmItem(
                    new Item.Properties().stacksTo(1).fireResistant()));

    /** Sold by the Night Peddler: handed to a merchant, who believes it or spots the fake (MerchantLetter). */
    public static final RegistryObject<Item> FORGED_LETTER =
            ITEMS.register("forged_letter", () -> new com.alex.test.village.visitors.ForgedLetterItem(
                    new Item.Properties().stacksTo(16)));

    /** Given by the Builder's desk to place a blueprint in the world; gone once the spot is confirmed. */
    public static final RegistryObject<Item> BUILDER_PLAN =
            ITEMS.register("builder_plan", () -> new com.alex.test.village.villagers.builder.plan.BuilderPlanItem(
                    new Item.Properties().stacksTo(1)));

    /**
     * The Blacksmith's hammer. In its hand it is the prop smith_prop/hammer (client CookProps), cut from this item's
     * model by tools/smith/VanillaProps.java: change the model and run that again. Never given out or put in a pack.
     */
    public static final RegistryObject<Item> SMITH_HAMMER =
            ITEMS.register("smith_hammer", () -> new Item(new Item.Properties().stacksTo(1)));

    /**
     * The Cook's wooden spoon and knife: drawn in its hand at the work clips that use them
     * (HeldItemGeoLayer). Props only, like the hammer; never given out or put in a pack.
     */
    public static final RegistryObject<Item> COOK_SPOON =
            ITEMS.register("cook_spoon", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> COOK_KNIFE =
            ITEMS.register("cook_knife", () -> new Item(new Item.Properties().stacksTo(1)));

    /**
     * The wooden tankard tavern guests hold (village/brain/TavernLife): a display-only prop in the
     * main hand, renewed while the guest is settled and gone within 2 s of leaving. Never given out
     * or put in a pack; in no creative tab.
     */
    public static final RegistryObject<Item> TANKARD =
            ITEMS.register("tankard", () -> new Item(new Item.Properties().stacksTo(1)));

    /**
     * The die tavern guests throw (village/brain/TavernDice): drawn only by HeldItemGeoLayer.renderDie, in the fist and on
     * the table. Never given out or put in a pack; in no creative tab.
     */
    public static final RegistryObject<Item> TAVERN_DIE =
            ITEMS.register("tavern_die", () -> new Item(new Item.Properties().stacksTo(1)));

    /**
     * The Blacksmith's old tongs and hot bar, drawn nowhere since 12-22 (its new ones are smith_prop/, client CookProps).
     * Still registered because 0.1.4 had them: an id a world knows is not taken away.
     */
    public static final RegistryObject<Item> SMITH_TONGS =
            ITEMS.register("smith_tongs", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> SMITH_BAR =
            ITEMS.register("smith_bar", () -> new Item(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> WOODEN_CHAIR =
            ITEMS.register("wooden_chair", () -> new BlockItem(ModBlocks.WOODEN_CHAIR.get(), new Item.Properties()));

    public static final RegistryObject<Item> TALL_WOODEN_CHAIR =
            ITEMS.register("tall_wooden_chair", () -> new BlockItem(ModBlocks.TALL_WOODEN_CHAIR.get(), new Item.Properties()));

    public static final Map<String, RegistryObject<Item>> WOODEN_CHAIR_VARIANTS =
            registerChairItems("wooden_chair", wood -> ModBlocks.WOODEN_CHAIR_VARIANTS.get(wood).get());

    public static final Map<String, RegistryObject<Item>> SMALL_CHAIR_VARIANTS =
            registerChairItems("small_wooden_chair", wood -> ModBlocks.SMALL_CHAIR_VARIANTS.get(wood).get());

    /** The Discard Bin (storage plan 12-21 round 7). */
    public static final RegistryObject<Item> DISCARD_BIN =
            ITEMS.register("discard_bin", () -> new com.alex.test.block.DiscardBinItem(ModBlocks.DISCARD_BIN.get(), new Item.Properties()));

    public static final RegistryObject<Item> ZALITH_PIANO =
            ITEMS.register("zalith_piano", () -> new BlockItem(ModBlocks.ZALITH_PIANO.get(), new Item.Properties()));

    public static final RegistryObject<Item> ZALITH_PIANO_BENCH =
            ITEMS.register("zalith_piano_bench", () -> new BlockItem(ModBlocks.ZALITH_PIANO_BENCH.get(), new Item.Properties()));

    /** The other 10 woods, piano then bench per wood, so the creative tab keeps each pair together. */
    private static final List<Map<String, RegistryObject<Item>>> PIANO_VARIANT_ITEMS = registerPianoItems();
    public static final Map<String, RegistryObject<Item>> ZALITH_PIANO_VARIANTS = PIANO_VARIANT_ITEMS.get(0);
    public static final Map<String, RegistryObject<Item>> ZALITH_PIANO_BENCH_VARIANTS = PIANO_VARIANT_ITEMS.get(1);

    private static List<Map<String, RegistryObject<Item>>> registerPianoItems() {
        Map<String, RegistryObject<Item>> pianos = new LinkedHashMap<>();
        Map<String, RegistryObject<Item>> benches = new LinkedHashMap<>();
        for (String wood : ModBlocks.CHAIR_WOODS) {
            pianos.put(wood, ITEMS.register(wood + "_zalith_piano",
                    () -> new BlockItem(ModBlocks.ZALITH_PIANO_VARIANTS.get(wood).get(), new Item.Properties())));
            benches.put(wood, ITEMS.register(wood + "_zalith_piano_bench",
                    () -> new BlockItem(ModBlocks.ZALITH_PIANO_BENCH_VARIANTS.get(wood).get(), new Item.Properties())));
        }
        return List.of(Map.copyOf(pianos), Map.copyOf(benches));
    }

    private static Map<String, RegistryObject<Item>> registerChairItems(
            String suffix, Function<String, ? extends Block> blockForWood) {
        Map<String, RegistryObject<Item>> items = new LinkedHashMap<>();
        for (String wood : ModBlocks.CHAIR_WOODS) {
            items.put(wood, ITEMS.register(wood + "_" + suffix,
                    () -> new BlockItem(blockForWood.apply(wood), new Item.Properties())));
        }
        return Map.copyOf(items);
    }

    private ModItems() {}

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
