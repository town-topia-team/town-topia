package com.alex.test;

import com.alex.test.village.tokens.VillageTokenItem;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Mod item registry. */
public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, DynamicVillages.MODID);

    public static final DeferredHolder<Item, Item> LUMBERJACK_TOKEN =
            ITEMS.register("lumberjack_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> GUARD_TOKEN =
            ITEMS.register("guard_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> CAPTAIN_TOKEN =
            ITEMS.register("captain_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> GUARD_POST =
            ITEMS.register("guard_post", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> TOWN_HALL =
            ITEMS.register("town_hall", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> TWO_BED_HOUSE =
            ITEMS.register("2_bed_house", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> FOUR_BED_HOUSE =
            ITEMS.register("4_bed_house", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> SIX_BED_HOUSE =
            ITEMS.register("6_bed_house", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> STORAGE_ROOM =
            ITEMS.register("storage_room", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    // Building tokens for the crafting/food economy professions.
    public static final DeferredHolder<Item, Item> KITCHEN =
            ITEMS.register("kitchen", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> BUTCHERY =
            ITEMS.register("butchery", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> FORGE =
            ITEMS.register("forge", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> MINE =
            ITEMS.register("mine", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> RANCH =
            ITEMS.register("ranch", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    // Profession tokens assign or switch a resident's job on right-click.
    public static final DeferredHolder<Item, Item> FARMER_TOKEN =
            ITEMS.register("farmer_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> RANCHER_TOKEN =
            ITEMS.register("rancher_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> COOK_TOKEN =
            ITEMS.register("cook_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> BLACKSMITH_TOKEN =
            ITEMS.register("blacksmith_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> BUTCHER_TOKEN =
            ITEMS.register("butcher_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> MINER_TOKEN =
            ITEMS.register("miner_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> BUILDER_TOKEN =
            ITEMS.register("builder_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> BARD_TOKEN =
            ITEMS.register("bard_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> CLERIC_TOKEN =
            ITEMS.register("cleric_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> DRUID_TOKEN =
            ITEMS.register("druid_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> ENCHANTER_TOKEN =
            ITEMS.register("enchanter_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> TEACHER_TOKEN =
            ITEMS.register("teacher_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> TRADESMAN_TOKEN =
            ITEMS.register("tradesman_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> ARCHER_TOKEN =
            ITEMS.register("archer_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> MAGE_TOKEN =
            ITEMS.register("mage_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    // Buildings for the TekTopia-parity professions.
    public static final DeferredHolder<Item, Item> TAVERN =
            ITEMS.register("tavern", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> LIBRARY =
            ITEMS.register("library", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> SCHOOL =
            ITEMS.register("school", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> STALL =
            ITEMS.register("stall", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> BARRACKS =
            ITEMS.register("barracks", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> ARCHERY_RANGE =
            ITEMS.register("archery_range", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> WATCHTOWER =
            ITEMS.register("watchtower", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    /** The mages' room: a study station, bookshelves and an amethyst crystal (MageTowerBuilding). */
    public static final DeferredHolder<Item, Item> MAGE_TOWER =
            ITEMS.register("mage_tower", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    /** A pit with a ring and a gate, where Relic Hunters dig (DigSiteBuilding). */
    public static final DeferredHolder<Item, Item> DIG_SITE =
            ITEMS.register("dig_site", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> RELIC_HUNTER_TOKEN =
            ITEMS.register("relic_hunter_token", id -> new VillageTokenItem(properties(id).stacksTo(1)));

    /** The Cartographers' room: a cartography table each (MapRoomBuilding). */
    public static final DeferredHolder<Item, Item> MAP_ROOM = cartographerToken("map_room");

    public static final DeferredHolder<Item, Item> CARTOGRAPHER_TOKEN = cartographerToken("cartographer_token");

    /**
     * One of the Cartographer's two tokens. While the job is switched off ({@link CartographerSwitch}) there is no such
     * item, not even for {@code /give}: ask the switch before {@code get()}, which fails then.
     */
    private static DeferredHolder<Item, Item> cartographerToken(String name) {
        if (!CartographerSwitch.ON) {
            return DeferredHolder.create(Registries.ITEM, Identifier.fromNamespaceAndPath(DynamicVillages.MODID, name));
        }
        return ITEMS.register(name, id -> new VillageTokenItem(properties(id).stacksTo(1)));
    }

    /** Starter guide, given once on first join; opens as a one-page vanilla book. */
    public static final DeferredHolder<Item, Item> GUIDE_BOOK =
            ITEMS.register("guide_book", id -> new GuideBookItem(properties(id).stacksTo(1)));

    /** The Mayor's window in your pocket, taken for free at the Mayor (MayorsBookItem). No recipe. */
    public static final DeferredHolder<Item, Item> MAYORS_BOOK =
            ITEMS.register("mayors_book", id -> new MayorsBookItem(properties(id).stacksTo(1)));

    /** Raid trophies (see RaidTrophyItem): hung in the Town Hall, they add fame. */
    public static final DeferredHolder<Item, Item> WARBAND_TROPHY =
            ITEMS.register("warband_trophy", id -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.WARBAND, properties(id).stacksTo(1)));
    public static final DeferredHolder<Item, Item> HORDE_TROPHY =
            ITEMS.register("horde_trophy", id -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.HORDE, properties(id).stacksTo(1)));
    public static final DeferredHolder<Item, Item> RIDER_TROPHY =
            ITEMS.register("rider_trophy", id -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.RIDERS, properties(id).stacksTo(1)));
    public static final DeferredHolder<Item, Item> RESCUE_TROPHY =
            ITEMS.register("rescue_trophy", id -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.KIDNAPPERS, properties(id).stacksTo(1)));
    public static final DeferredHolder<Item, Item> OMEN_TROPHY =
            ITEMS.register("omen_trophy", id -> new com.alex.test.village.raid.RaidTrophyItem(
                    com.alex.test.village.raid.RaidFaction.CHALLENGE, properties(id).stacksTo(1)));
    /** Left where the Illager Warlord falls; it survives lava. */
    public static final DeferredHolder<Item, Item> WARLORD_HELM =
            ITEMS.register("warlord_helm", id -> new com.alex.test.village.raid.warlord.WarlordHelmItem(
                    properties(id).stacksTo(1).fireResistant()));

    /** Sold by the Night Peddler: handed to a merchant, who believes it or spots the fake (MerchantLetter). */
    public static final DeferredHolder<Item, Item> FORGED_LETTER =
            ITEMS.register("forged_letter", id -> new com.alex.test.village.visitors.ForgedLetterItem(
                    properties(id).stacksTo(16)));

    /** Given by the Builder's desk to place a blueprint in the world; gone once the spot is confirmed. */
    public static final DeferredHolder<Item, Item> BUILDER_PLAN =
            ITEMS.register("builder_plan", id -> new com.alex.test.village.villagers.builder.plan.BuilderPlanItem(
                    properties(id).stacksTo(1)));

    /**
     * The Blacksmith's hammer. In its hand it is the prop smith_prop/hammer (client CookProps), cut from this item's
     * model by tools/smith/VanillaProps.java: change the model and run that again. Never given out or put in a pack.
     */
    public static final DeferredHolder<Item, Item> SMITH_HAMMER =
            ITEMS.register("smith_hammer", id -> new Item(properties(id).stacksTo(1)));

    /**
     * The Cook's wooden spoon and knife: drawn in its hand at the work clips that use them
     * (HeldItemGeoLayer). Props only, like the hammer; never given out or put in a pack.
     */
    public static final DeferredHolder<Item, Item> COOK_SPOON =
            ITEMS.register("cook_spoon", id -> new Item(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> COOK_KNIFE =
            ITEMS.register("cook_knife", id -> new Item(properties(id).stacksTo(1)));

    /**
     * The wooden tankard tavern guests hold (village/brain/TavernLife): a display-only prop in the
     * main hand, renewed while the guest is settled and gone within 2 s of leaving. Never given out
     * or put in a pack; in no creative tab.
     */
    public static final DeferredHolder<Item, Item> TANKARD =
            ITEMS.register("tankard", id -> new Item(properties(id).stacksTo(1)));

    /**
     * The die tavern guests throw (village/brain/TavernDice): drawn only by HeldItemGeoLayer.renderDie, in the fist and on
     * the table. Never given out or put in a pack; in no creative tab.
     */
    public static final DeferredHolder<Item, Item> TAVERN_DIE =
            ITEMS.register("tavern_die", id -> new Item(properties(id).stacksTo(1)));

    /**
     * The Blacksmith's old tongs and hot bar, drawn nowhere since 12-22 (its new ones are smith_prop/, client CookProps).
     * Still registered because 0.1.4 had them: an id a world knows is not taken away.
     */
    public static final DeferredHolder<Item, Item> SMITH_TONGS =
            ITEMS.register("smith_tongs", id -> new Item(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> SMITH_BAR =
            ITEMS.register("smith_bar", id -> new Item(properties(id).stacksTo(1)));

    public static final DeferredHolder<Item, Item> WOODEN_CHAIR =
            ITEMS.register("wooden_chair", id -> new BlockItem(ModBlocks.WOODEN_CHAIR.get(), blockItemProperties(id)));

    public static final DeferredHolder<Item, Item> TALL_WOODEN_CHAIR =
            ITEMS.register("tall_wooden_chair", id -> new BlockItem(ModBlocks.TALL_WOODEN_CHAIR.get(), blockItemProperties(id)));

    public static final Map<String, DeferredHolder<Item, Item>> WOODEN_CHAIR_VARIANTS =
            registerChairItems("wooden_chair", wood -> ModBlocks.WOODEN_CHAIR_VARIANTS.get(wood).get());

    public static final Map<String, DeferredHolder<Item, Item>> SMALL_CHAIR_VARIANTS =
            registerChairItems("small_wooden_chair", wood -> ModBlocks.SMALL_CHAIR_VARIANTS.get(wood).get());

    /** The Discard Bin (storage plan 12-21 round 7). */
    public static final DeferredHolder<Item, Item> DISCARD_BIN =
            ITEMS.register("discard_bin", id -> new com.alex.test.block.DiscardBinItem(ModBlocks.DISCARD_BIN.get(), blockItemProperties(id)));

    public static final DeferredHolder<Item, Item> ZALITH_PIANO =
            ITEMS.register("zalith_piano", id -> new com.alex.test.block.PianoBlockItem(ModBlocks.ZALITH_PIANO.get(), blockItemProperties(id)));

    public static final DeferredHolder<Item, Item> ZALITH_PIANO_BENCH =
            ITEMS.register("zalith_piano_bench", id -> new com.alex.test.block.PianoBlockItem(ModBlocks.ZALITH_PIANO_BENCH.get(), blockItemProperties(id)));

    /** The other 10 woods, piano then bench per wood, so the creative tab keeps each pair together. */
    private static final List<Map<String, DeferredHolder<Item, Item>>> PIANO_VARIANT_ITEMS = registerPianoItems();
    public static final Map<String, DeferredHolder<Item, Item>> ZALITH_PIANO_VARIANTS = PIANO_VARIANT_ITEMS.get(0);
    public static final Map<String, DeferredHolder<Item, Item>> ZALITH_PIANO_BENCH_VARIANTS = PIANO_VARIANT_ITEMS.get(1);

    private static List<Map<String, DeferredHolder<Item, Item>>> registerPianoItems() {
        Map<String, DeferredHolder<Item, Item>> pianos = new LinkedHashMap<>();
        Map<String, DeferredHolder<Item, Item>> benches = new LinkedHashMap<>();
        for (String wood : ModBlocks.CHAIR_WOODS) {
            pianos.put(wood, ITEMS.register(wood + "_zalith_piano",
                    id -> new com.alex.test.block.PianoBlockItem(ModBlocks.ZALITH_PIANO_VARIANTS.get(wood).get(), blockItemProperties(id))));
            benches.put(wood, ITEMS.register(wood + "_zalith_piano_bench",
                    id -> new com.alex.test.block.PianoBlockItem(ModBlocks.ZALITH_PIANO_BENCH_VARIANTS.get(wood).get(), blockItemProperties(id))));
        }
        return List.of(Map.copyOf(pianos), Map.copyOf(benches));
    }

    private static Map<String, DeferredHolder<Item, Item>> registerChairItems(
            String suffix, Function<String, ? extends Block> blockForWood) {
        Map<String, DeferredHolder<Item, Item>> items = new LinkedHashMap<>();
        for (String wood : ModBlocks.CHAIR_WOODS) {
            items.put(wood, ITEMS.register(wood + "_" + suffix,
                    id -> new BlockItem(blockForWood.apply(wood), blockItemProperties(id))));
        }
        return Map.copyOf(items);
    }

    /** 1.21.11 items need their id in their properties (it names the item, its model and its loot). */
    private static Item.Properties properties(Identifier id) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id));
    }

    /** A block's item keeps the block's name ({@code block.towntopia.x}), as 1.21.1's BlockItem did. */
    private static Item.Properties blockItemProperties(Identifier id) {
        return properties(id).useBlockDescriptionPrefix();
    }

    private ModItems() {}

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
