package com.alex.test.compat.maps.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

/** The item drawn on the maps for villages, each building type and each job (all flat item pictures, for JourneyMap). */
final class MapIcons {

    static final String VILLAGE = "bell";

    /** building class name -> vanilla item */
    private static final Map<String, String> BUILDINGS = Map.ofEntries(
            Map.entry("TownHallBuilding", "bell"), Map.entry("HouseBuilding", "oak_door"), Map.entry("TavernBuilding", "music_disc_13"),
            Map.entry("KitchenBuilding", "cake"), Map.entry("StorageBuilding", "chest_minecart"), Map.entry("ForgeBuilding", "lava_bucket"),
            Map.entry("ButcheryBuilding", "beef"), Map.entry("RanchBuilding", "saddle"), Map.entry("EnclosureBuilding", "lead"),
            Map.entry("MineBuilding", "minecart"), Map.entry("DigSiteBuilding", "brush"), Map.entry("BarracksBuilding", "iron_chestplate"), Map.entry("WatchtowerBuilding", "spyglass"),
            Map.entry("ArcheryRangeBuilding", "arrow"), Map.entry("LibraryBuilding", "knowledge_book"), Map.entry("MapRoomBuilding", "filled_map"), Map.entry("GolemWorkshopBuilding", "iron_ingot"), Map.entry("SchoolBuilding", "writable_book"),
            Map.entry("MageTowerBuilding", "amethyst_shard"), Map.entry("InfirmaryBuilding", "brewing_stand"), Map.entry("MerchantStallBuilding", "bundle"), Map.entry("GuardPostBuilding", "goat_horn"));

    /**
     * job (Profession name) -> item. Diorama and Xaero's take the same items from the icon files in
     * assets/xaerominimap/entity/icon/definition/towntopia/ (keep the two in step); JourneyMap uses these.
     */
    private static final Map<String, String> JOBS = Map.ofEntries(
            Map.entry("LUMBERJACK", "iron_axe"), Map.entry("GUARD", "iron_sword"), Map.entry("FARMER", "iron_hoe"),
            Map.entry("RANCHER", "lead"), Map.entry("COOK", "bread"), Map.entry("BLACKSMITH", "iron_ingot"),
            Map.entry("BUTCHER", "porkchop"), Map.entry("MINER", "iron_pickaxe"), Map.entry("BUILDER", "brick"),
            Map.entry("BARD", "music_disc_cat"), Map.entry("CLERIC", "golden_apple"), Map.entry("DRUID", "oak_sapling"),
            Map.entry("ENCHANTER", "enchanted_book"), Map.entry("TEACHER", "book"), Map.entry("TRADESMAN", "emerald"),
            Map.entry("ARCHER", "bow"), Map.entry("CAPTAIN", "golden_sword"), Map.entry("MAGE", "blaze_rod"),
            Map.entry("CHILD", "apple"), Map.entry("RELIC_HUNTER", "brush"), Map.entry("CARTOGRAPHER", "compass"), Map.entry("SCULPTOR", "iron_nugget"), Map.entry("NONE", "barrier"),
            // jobs add-ons bring (TownTopia Professions Expanded)
            Map.entry("QUARRYMAN", "flint"), Map.entry("COURIER", "bundle"));

    static final ResourceLocation MAYOR = texture("bell");

    private MapIcons() {}

    static String item(String buildingKind) {
        return BUILDINGS.getOrDefault(buildingKind, "item_frame");
    }

    static ItemStack stack(String item) {
        Item i = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(item));
        return new ItemStack(i == Items.AIR ? Items.ITEM_FRAME : i);
    }

    /** Any item id, "minecraft:bell" or "mymod:thing". */
    static ItemStack stackOf(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        Item i = rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
        return new ItemStack(i == Items.AIR ? Items.ITEM_FRAME : i);
    }

    /** A full item id's flat picture (JourneyMap). */
    static ResourceLocation textureOf(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return texture("item_frame");
        return ResourceLocation.fromNamespaceAndPath(rl.getNamespace(), "textures/item/" + rl.getPath() + ".png");
    }

    static ResourceLocation texture(String item) {
        return ResourceLocation.withDefaultNamespace("textures/item/" + item + ".png");
    }

    /** The job's picture for JourneyMap, or null for a job with none (the sapling's lives with the blocks). */
    static ResourceLocation job(String job) {
        String item = job == null ? null : JOBS.get(job);
        if (item == null) return null;
        return item.equals("oak_sapling") ? ResourceLocation.withDefaultNamespace("textures/block/oak_sapling.png") : texture(item);
    }
}
