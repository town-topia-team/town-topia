package com.alex.test.town;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.letters.OpenJobs;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.building.ArcheryRangeBuilding;
import com.alex.test.village.building.BarracksBuilding;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.CaptainAssignmentHandler;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.ForgeBuilding;
import com.alex.test.village.building.ButcheryBuilding;
import com.alex.test.village.building.KitchenBuilding;
import com.alex.test.village.building.LibraryBuilding;
import com.alex.test.village.building.MerchantStallBuilding;
import com.alex.test.village.building.MineBuilding;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.building.TownHallBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The Mayor's emerald shop: what a village will sell the player, for how much,
 * and the act of selling it.
 *
 * <p>This is the mod's survival on-ramp. Before it, every profession and
 * structure token existed only in the creative tab, so a survival world could
 * place a Town Hall and then go no further. The Town Hall itself is crafted
 * (see {@code data/dynamicvillages/recipe/town_hall.json}); everything after it is
 * bought here.
 *
 * <p><b>Prices rise with the village.</b> A hamlet of two sells a 2-Bed House token
 * for a handful of emeralds; a town of twenty charges several times that, so
 * expansion has to be paid for by the economy the expansion creates. Size is
 * counted as villagers plus registered buildings, with the Town Hall itself
 * excluded so that a village founded one second ago is at size zero and its
 * first four purchases are exactly what the starter chest funds.
 *
 * <p>Everything here is server-side. The client gets {@link TradeOfferEntry}
 * rows and asks for a purchase by item id; it never computes a price.
 */
public final class MayorShop {

    /** Fraction of the base price added per point of village size (villagers plus buildings). */
    public static final double PRICE_GROWTH_PER_SIZE = 0.03;
    /**
     * Fraction of the base price added for every one of the same token the
     * village already has: placed buildings or villagers in that job, plus
     * this village's tokens the buyer still carries, so buying several at
     * once does not dodge it.
     */
    public static final double PRICE_GROWTH_PER_OWNED = 0.1;
    /** The size part never takes a token past this many times its base; owned growth comes on top. */
    public static final double MAX_PRICE_MULTIPLIER = 3.5;
    /** Owned growth stops after this many of the same token (+50%); more cost no extra. */
    public static final int MAX_OWNED_STEPS = 5;

    /** Currency. One item, everywhere, so "how much do I have" is a single count. */
    public static final Item CURRENCY = Items.EMERALD;

    private MayorShop() {}

    /**
     * A catalogue line before pricing: the item, what it costs in a brand-new
     * village, and the building that makes it useful.
     */
    public record CatalogueEntry(
            Supplier<Item> item,
            String displayName,
            int basePrice,
            boolean profession,
            @Nullable Class<? extends Building> worksIn,
            String worksInName,
            String withoutBuildingHint) {

        CatalogueEntry(Supplier<Item> item, String displayName, int basePrice, boolean profession) {
            this(item, displayName, basePrice, profession, null, "", "");
        }

        CatalogueEntry(Supplier<Item> item, String displayName, int basePrice, boolean profession,
                       @Nullable Class<? extends Building> worksIn, String worksInName) {
            this(item, displayName, basePrice, profession, worksIn, worksInName, "");
        }
    }

    /**
     * Structures first, then jobs — the order a village actually grows in, so
     * scrolling the shop reads like a build order rather than an inventory.
     */
    private static final List<CatalogueEntry> EVERYTHING = List.of(
            // --- Structures -------------------------------------------------
            // 10-10: Tektopia-style prices. Buildings carry the cost (a Tavern
            // 45, a 2 Bed House 6), workers are cheap (3 to 15), nothing below
            // 3. One early merchant visit no longer buys the late game.
            // Growth still raises them: 3% per villager and building (at most x3.5),
            // then 10% more per one of the same you own (at most +50%).
            new CatalogueEntry(ModItems.TWO_BED_HOUSE, "2 Bed House", 6, false),
            new CatalogueEntry(ModItems.FOUR_BED_HOUSE, "4 Bed House", 13, false),
            new CatalogueEntry(ModItems.SIX_BED_HOUSE, "6 Bed House", 20, false),
            new CatalogueEntry(ModItems.STORAGE_ROOM, "Storage", 6, false),
            new CatalogueEntry(ModItems.GUARD_POST, "Guard Post", 3, false),
            new CatalogueEntry(ModItems.KITCHEN, "Kitchen", 18, false),
            new CatalogueEntry(ModItems.BUTCHERY, "Butchery", 25, false),
            new CatalogueEntry(ModItems.RANCH, "Ranch", 20, false),
            new CatalogueEntry(ModItems.MINE, "Mine", 3, false),
            new CatalogueEntry(ModItems.ARCHERY_RANGE, "Archery Range", 20, false),
            new CatalogueEntry(ModItems.WATCHTOWER, "Watchtower", 10, false),
            new CatalogueEntry(ModItems.FORGE, "Forge", 30, false),
            new CatalogueEntry(ModItems.STALL, "Merchant Stall", 20, false),
            new CatalogueEntry(ModItems.BARRACKS, "Barracks", 35, false),
            new CatalogueEntry(ModItems.SCHOOL, "School", 28, false),
            new CatalogueEntry(ModItems.TAVERN, "Tavern", 36, false),
            new CatalogueEntry(ModItems.LIBRARY, "Library", 30, false),
            new CatalogueEntry(ModItems.MAGE_TOWER, "Mage Tower", 32, false),
            new CatalogueEntry(ModItems.INFIRMARY, "Infirmary", 30, false),
            new CatalogueEntry(ModItems.DIG_SITE, "Dig Site", 20, false),
            new CatalogueEntry(ModItems.MAP_ROOM, "Map Room", 24, false),
            new CatalogueEntry(ModItems.GOLEM_WORKSHOP, "Golem Workshop",
                    com.alex.test.village.golem.SculptorBalance.WORKSHOP_PRICE, false),

            // --- Jobs -------------------------------------------------------
            new CatalogueEntry(ModItems.LUMBERJACK_TOKEN, "Lumberjack", 3, true),
            // Farmers discover irrigated fields inside the village boundary.
            new CatalogueEntry(ModItems.FARMER_TOKEN, "Farmer", 3, true),
            new CatalogueEntry(ModItems.GUARD_TOKEN, "Guard", 5, true),
            new CatalogueEntry(ModItems.RANCHER_TOKEN, "Rancher", 3, true,
                    RanchBuilding.class, "Ranch"),
            new CatalogueEntry(ModItems.COOK_TOKEN, "Cook", 7, true,
                    KitchenBuilding.class, "Kitchen"),
            new CatalogueEntry(ModItems.BUTCHER_TOKEN, "Butcher", 4, true,
                    ButcheryBuilding.class, "Butchery"),
            new CatalogueEntry(ModItems.MINER_TOKEN, "Miner", 4, true,
                    MineBuilding.class, "Mine"),
            new CatalogueEntry(ModItems.RELIC_HUNTER_TOKEN, "Delver", 3, true,
                    com.alex.test.village.building.DigSiteBuilding.class, "Dig Site"),
            // Archers defend without one; the range is where they practise and fletch.
            new CatalogueEntry(ModItems.ARCHER_TOKEN, "Archer", 5, true,
                    ArcheryRangeBuilding.class, "Archery Range",
                    "works without an Archery Range, and practises at one once you build it"),
            // Hired at a Mage Tower or a Barracks (the token only works in a village with one).
            new CatalogueEntry(ModItems.MAGE_TOKEN, "Mage", 9, true,
                    BarracksBuilding.class, "Barracks or a Mage Tower"),
            // Normally comes free with its Barracks; this row only shows while a
            // Barracks has no captain, to replace one that died.
            new CatalogueEntry(ModItems.CAPTAIN_TOKEN, "Captain", 3, true,
                    BarracksBuilding.class, "Barracks"),
            new CatalogueEntry(ModItems.TRADESMAN_TOKEN, "Tradesman", 5, true,
                    MerchantStallBuilding.class, "Merchant Stall"),
            new CatalogueEntry(ModItems.BARD_TOKEN, "Bard", 13, true,
                    TavernBuilding.class, "Tavern"),
            new CatalogueEntry(ModItems.BLACKSMITH_TOKEN, "Blacksmith", 5, true,
                    ForgeBuilding.class, "Forge"),
            new CatalogueEntry(ModItems.TEACHER_TOKEN, "Teacher", 8, true,
                    SchoolBuilding.class, "School"),
            new CatalogueEntry(ModItems.CARTOGRAPHER_TOKEN, "Cartographer", 8, true,
                    com.alex.test.village.building.MapRoomBuilding.class, "Map Room"),
            new CatalogueEntry(ModItems.SCULPTOR_TOKEN, "Golem Sculptor",
                    com.alex.test.village.golem.SculptorBalance.SCULPTOR_PRICE, true,
                    com.alex.test.village.building.GolemWorkshopBuilding.class, "Golem Workshop"),
            new CatalogueEntry(ModItems.BUILDER_TOKEN, "Builder", 4, true),
            new CatalogueEntry(ModItems.CLERIC_TOKEN, "Cleric", 12, true),
            new CatalogueEntry(ModItems.DRUID_TOKEN, "Druid", 10, true),
            new CatalogueEntry(ModItems.ENCHANTER_TOKEN, "Enchanter", 15, true,
                    LibraryBuilding.class, "Library"));

    /** What is really for sale: without the Cartographer's two tokens while that job is switched off. */
    private static final List<CatalogueEntry> CATALOGUE = EVERYTHING.stream()
            .filter(entry -> com.alex.test.village.villagers.cartographer.CartographerSwitch.ON
                    || entry.item() != ModItems.MAP_ROOM && entry.item() != ModItems.CARTOGRAPHER_TOKEN)
            .toList();

    // -------------------------------------------------------------------------
    // Pricing
    // -------------------------------------------------------------------------

    /**
     * How big the village is for pricing purposes: villagers plus registered
     * buildings, minus the Town Hall that every village has by definition.
     */
    public static int villageSize(@Nullable VillageManager village) {
        if (village == null) return 0;
        int size = village.getVillagers().size();
        for (Building building : village.getBuildings()) {
            if (building.isValid() && !(building instanceof TownHallBuilding)) size++;
        }
        // Realms (plan docs/features/economy/2026-12-19-linked-villages.plan.md): prices count every town of
        // the realm, so a small new town does not sell the capital cheap tokens. None for a realm of one.
        for (VillageManager town : otherRealmTowns(village)) size += savedTownSize(town);
        return size;
    }

    /**
     * Another town of the realm counted from its saved facts: its villagers and its saved buildings (the Town
     * Hall left out). Saved, not live, because a far town's map is often not built (asleep since the server
     * started) and then has no live buildings at all.
     */
    private static int savedTownSize(VillageManager town) {
        int size = town.getVillagers().size();
        for (VillageManager.SavedBuilding saved : town.getSavedBuildings()) {
            if (!"town_hall".equals(saved.type())) size++;
        }
        return size;
    }

    /** The other towns of {@code village}'s realm, paused ones too; empty for a realm of one. */
    private static List<VillageManager> otherRealmTowns(VillageManager village) {
        if (!(village.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return List.of();
        List<VillageManager> towns = VillageManagerRegistry.get(level.getServer()).realmTowns(village.realmId());
        towns.remove(village);
        return towns;
    }

    /** What {@code basePrice} costs in a village of {@code size} that has none of it yet. */
    public static int priceAt(int basePrice, int size) {
        return priceAt(basePrice, size, 0);
    }

    /**
     * What {@code basePrice} costs in a village of {@code size} that already has
     * {@code owned} of the same token: 3% per villager and building, at most
     * {@link #MAX_PRICE_MULTIPLIER} times the base, then 10% more per one owned.
     */
    public static int priceAt(int basePrice, int size, int owned) {
        double multiplier = Math.min(MAX_PRICE_MULTIPLIER, multiplierAt(size)) * ownedMultiplier(owned);
        return Math.max(1, (int) Math.ceil(basePrice * multiplier - 1e-9));
    }

    /** The size part of the multiplier, the same for every token, for display. */
    public static double multiplierAt(int size) {
        return 1.0 + PRICE_GROWTH_PER_SIZE * Math.max(0, size);
    }

    /** The owned part of the multiplier: 1, 1.1, 1.2... up to 1.5 at five owned. */
    public static double ownedMultiplier(int owned) {
        return 1.0 + PRICE_GROWTH_PER_OWNED * Math.clamp(owned, 0, MAX_OWNED_STEPS);
    }

    /** The whole shop, priced for this village. */
    public static List<TradeOfferEntry> offers(@Nullable VillageManager village) {
        return offers(village, null);
    }

    /** The whole shop, priced for this village and the tokens {@code buyer} carries. */
    public static List<TradeOfferEntry> offers(@Nullable VillageManager village, @Nullable Player buyer) {
        return offers(village, villageSize(village), buyer);
    }

    /**
     * The whole shop priced for a village of {@code size}, whatever size the
     * given village actually is. Only the hints come from the village itself.
     * Tests use this to ask what a just-founded village would charge without
     * having to found one.
     */
    public static List<TradeOfferEntry> offers(@Nullable VillageManager village, int size) {
        return offers(village, size, null);
    }

    public static List<TradeOfferEntry> offers(@Nullable VillageManager village, int size, @Nullable Player buyer) {
        List<TradeOfferEntry> offers = new ArrayList<>(CATALOGUE.size());
        for (CatalogueEntry entry : CATALOGUE) {
            Newcomer waiting = waitsFor(entry, village);
            if (waiting == null && isCaptainRow(entry) && !CaptainAssignmentHandler.hasOpenBarracks(village, null)) continue;
            Item item = entry.item().get();
            int owned = owned(entry, village, buyer);
            var mark = com.alex.test.village.letters.BuildingSale.mark(entry.profession() ? null : village,
                    com.alex.test.village.tokens.ItemFrameTokenRegistry.tokenType(new ItemStack(item)), buyer);
            offers.add(new TradeOfferEntry(
                    BuiltInRegistries.ITEM.getKey(item).toString(),
                    entry.displayName(),
                    priceAt(entry.basePrice(), size, owned),
                    entry.profession(),
                    hintFor(entry, village, owned),
                    waiting != null, waiting == null && mark.fresh(), waiting == null ? mark.asker() : ""));
        }
        if (charterRefusal(village, buyer) == null) {
            offers.add(new TradeOfferEntry(
                    BuiltInRegistries.ITEM.getKey(ModItems.TOWN_HALL.get()).toString(),
                    "Charter",
                    charterPrice(village, size),
                    false,
                    "founds a new town in your realm, sharing its emeralds, tokens and goods: hang it in a new Town Hall", false, false, ""));
        }
        return List.copyOf(offers);
    }

    // -------------------------------------------------------------------------
    // The Charter (realms, docs/features/economy/2026-12-19-linked-villages.plan.md)
    // -------------------------------------------------------------------------

    /** A Charter's price in a realm of size 0 with one town; it grows with the realm's size, as tokens do. */
    public static final int CHARTER_BASE_PRICE = 40;

    /**
     * What a Charter costs: the base, grown with the realm's size like any token (at most
     * {@link #MAX_PRICE_MULTIPLIER} times), then doubled for every town the realm has past the first.
     */
    public static int charterPrice(VillageManager village, int size) {
        int towns = 1 + otherRealmTowns(village).size();
        double multiplier = Math.min(MAX_PRICE_MULTIPLIER, multiplierAt(size)) * Math.pow(2, Math.max(0, towns - 1));
        return Math.max(1, (int) Math.ceil(CHARTER_BASE_PRICE * multiplier - 1e-9));
    }

    /**
     * Why {@code buyer} may not buy a Charter here, or null when they may: claims on, Charters allowed
     * ({@code Config.maxRealmTowns} over 1), the buyer owns this village and so the realm (every town agrees),
     * the realm is under its town limit, and they carry no unused Charter for it already.
     */
    @Nullable
    public static String charterRefusal(@Nullable VillageManager village, @Nullable Player buyer) {
        if (village == null || buyer == null
                || !(village.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
            return "The Mayor has no village to found a town for.";
        }
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        int most = com.alex.test.Config.maxRealmTowns();
        if (most <= 1) return "Charters are turned off on this server.";
        if (!registry.claimsEnabled()) return "Charters need village claims, which are off in this world.";
        if (!village.claim().isOwner(buyer.getUUID())) return "Only the village's owner can buy a Charter.";
        UUID realmId = village.realmId();
        if (!buyer.getUUID().equals(registry.realmOwner(realmId))) {
            return "Only the owner of every town in this realm can buy a Charter.";
        }
        int towns = registry.realmTowns(realmId).size();
        if (towns >= most) return "This realm already has " + towns + " towns, the most allowed.";
        if (countMatching(buyer.getInventory(), stack -> {
            com.alex.test.village.tokens.Charter.Note note = com.alex.test.village.tokens.Charter.read(stack);
            return note != null && note.realmId().equals(realmId);
        }) > 0) {
            return "You already carry a Charter for this realm.";
        }
        return null;
    }

    /** Sells a Charter, paid in the realm's emeralds like any token. */
    private static Purchase buyCharter(Player player, VillageManager village) {
        int held = villageEmeralds(player.getInventory(), village);
        String refusal = charterRefusal(village, player);
        if (refusal != null) return new Purchase(false, refusal, 0, held);
        int price = charterPrice(village, villageSize(village));
        if (held < price) {
            return new Purchase(false, "Not enough emeralds from this realm: a Charter costs " + price
                    + ", you have " + held + ".", price, held);
        }
        UUID realmId = village.realmId();
        takeMatching(player.getInventory(), stack -> isVillageEmerald(stack, realmId), price);
        ItemStack charter = com.alex.test.village.tokens.Charter.make(village, player.getUUID());
        if (!player.getInventory().add(charter)) player.drop(charter, false);
        return new Purchase(true, "Bought a Charter for " + price + " emeralds. Hang it in a new Town Hall"
                + " away from your towns to found one.", price, held - price);
    }

    // -------------------------------------------------------------------------
    // How many the village already has
    // -------------------------------------------------------------------------

    /** The job of one whose body is away: on a map trip, or with the Toller. Else null. */
    @Nullable
    private static com.alex.test.village.villagers.core.Profession awayAs(VillageManager village, java.util.UUID who) {
        if (!village.isOnTrip(who)) return null;
        return village.raids().tollerHeld().isAway(who) ? com.alex.test.village.raid.toller.TollerTaken.job(village, who)
                : com.alex.test.village.villagers.core.Profession.CARTOGRAPHER;
    }

    /**
     * How many of {@code entry}'s token the village already has: villagers in
     * that job, or registered buildings of that kind (houses by size), plus
     * this village's tokens of it that {@code buyer} carries unplaced. The
     * Captain row stays at its base: it only replaces a lost captain.
     */
    public static int owned(CatalogueEntry entry, @Nullable VillageManager village, @Nullable Player buyer) {
        if (village == null || isCaptainRow(entry)) return 0;
        Item item = entry.item().get();
        int count = 0;
        if (entry.profession()) {
            var profession = com.alex.test.village.villagers.registry.VillagerJobManager
                    .professionForToken(new ItemStack(item));
            if (profession != null) {
                for (var model : village.getVillagers()) {
                    var npc = model.puppet();
                    // On a trip he still has the job, or his token got cheaper meanwhile.
                    if (npc != null ? npc.getProfession() == profession
                            : awayAs(village, model.npcId) == profession) count++;
                }
                // Realms: a job token works in every town of the realm, so the other towns' workers count too.
                // Only those with a loaded body: a villager's job is kept on its body, nowhere else.
                for (VillageManager town : otherRealmTowns(village)) {
                    for (var model : town.getVillagers()) {
                        var npc = model.puppet();
                        if (npc != null ? npc.getProfession() == profession
                                : awayAs(town, model.npcId) == profession) count++;
                    }
                }
            }
        } else {
            var type = com.alex.test.village.tokens.ItemFrameTokenRegistry.tokenType(new ItemStack(item));
            if (type == com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType.GUARD_POST) {
                if (village.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
                    count += com.alex.test.village.villagers.guard.behavior.GuardPostRegistry.get(level)
                            .countValidPosts(level, village);
                }
            } else if (type != null) {
                for (Building building : village.getBuildings()) {
                    if (building.isValid() && isOfType(building, type)) count++;
                }
                // The realm's other towns (saved, see savedTownSize). Guard posts are counted in this town only:
                // they come from loaded frames, which a far town has none of.
                ItemStack token = new ItemStack(item);
                for (VillageManager town : otherRealmTowns(village)) {
                    for (VillageManager.SavedBuilding saved : town.getSavedBuildings()) {
                        if (com.alex.test.village.tokens.ItemFrameTokenRegistry
                                .savedTypeMatches(saved.type(), token)) count++;
                    }
                }
            }
        }
        if (buyer != null) {
            count += MayorShop.countMatching(buyer.getInventory(),
                    stack -> stack.is(item) && VillageTokenBinding.matches(stack, village));
        }
        return count;
    }

    public static boolean isOfType(Building building,
                                    com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType type) {
        return switch (type) {
            case TWO_BED_HOUSE -> building instanceof com.alex.test.village.building.HouseBuilding house
                    && house.getCapacity() == 2;
            case FOUR_BED_HOUSE -> building instanceof com.alex.test.village.building.HouseBuilding house
                    && house.getCapacity() == 4;
            case SIX_BED_HOUSE -> building instanceof com.alex.test.village.building.HouseBuilding house
                    && house.getCapacity() == 6;
            case STORAGE -> building instanceof StorageBuilding;
            case KITCHEN -> building instanceof KitchenBuilding;
            case BUTCHERY -> building instanceof ButcheryBuilding;
            case FORGE -> building instanceof ForgeBuilding;
            case MINE -> building instanceof MineBuilding;
            case RANCH -> building instanceof RanchBuilding;
            case TAVERN -> building instanceof TavernBuilding;
            case LIBRARY -> building instanceof LibraryBuilding;
            case SCHOOL -> building instanceof SchoolBuilding;
            case STALL -> building instanceof MerchantStallBuilding;
            case BARRACKS -> building instanceof BarracksBuilding;
            case ARCHERY_RANGE -> building instanceof ArcheryRangeBuilding;
            case WATCHTOWER -> building instanceof com.alex.test.village.building.WatchtowerBuilding;
            case MAGE_TOWER -> building instanceof com.alex.test.village.building.MageTowerBuilding;
            case INFIRMARY -> building instanceof com.alex.test.village.building.InfirmaryBuilding;
            case DIG_SITE -> building instanceof com.alex.test.village.building.DigSiteBuilding;
            case MAP_ROOM -> building instanceof com.alex.test.village.building.MapRoomBuilding;
            case GOLEM_WORKSHOP -> building instanceof com.alex.test.village.building.GolemWorkshopBuilding;
            default -> false;
        };
    }

    /**
     * A job token is worth buying only once somewhere exists for that job to
     * happen. Say so on the row rather than refusing the sale — the player may
     * well be buying the token first on purpose. Otherwise, how many the
     * village has, since each one makes the next dearer.
     */
    private static String hintFor(CatalogueEntry entry, @Nullable VillageManager village, int owned) {
        String hint = hintFor(entry, village);
        if (!hint.isEmpty() || owned <= 0) return hint;
        if (owned >= MAX_OWNED_STEPS) return "you have " + owned;
        return "you have " + owned + ", each one adds 10% to the price";
    }

    private static String hintFor(CatalogueEntry entry, @Nullable VillageManager village) {
        if (entry.worksIn() == null) return "";
        if (hasBuilding(village, entry.worksIn())) return "";
        // A mage is hired at either; the row names both.
        if (entry.item().get() == ModItems.MAGE_TOKEN.get()
                && hasBuilding(village, com.alex.test.village.building.MageTowerBuilding.class)) return "";
        // A job that does not need the building says so instead of "needs".
        if (!entry.withoutBuildingHint().isEmpty()) return entry.withoutBuildingHint();
        String name = entry.worksInName();
        boolean vowel = !name.isEmpty() && "AEIOUaeiou".indexOf(name.charAt(0)) >= 0;
        return (vowel ? "needs an " : "needs a ") + name;
    }

    private static boolean hasBuilding(@Nullable VillageManager village,
                                       Class<? extends Building> type) {
        if (village == null) return false;
        for (Building building : village.getBuildings()) {
            if (building.isValid() && type.isInstance(building)) return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Selling to the player
    // -------------------------------------------------------------------------

    /** What happened when the player asked to buy something. */
    public record Purchase(boolean success, String message, int price, int emeraldsLeft) {}

    /** The Mayor sells nothing without a Town Hall that stands. */
    public static boolean hasTownHall(VillageManager village) {
        return village.getBuildings().stream().anyMatch(building -> building instanceof TownHallBuilding && building.isValid());
    }

    /**
     * Sells one {@code itemId} to {@code player}, charging this village's
     * current price.
     *
     * <p>Prices are re-derived here rather than trusted from the client, so a
     * forged payload can only ask for an item in the catalogue and can only
     * ask at the price the village would have charged anyway.
     */
    public static Purchase buy(Player player, @Nullable VillageManager village, String itemId) {
        if (village == null || village.getLevel() != player.level()
                || !hasTownHall(village)) {
            return new Purchase(false, "The Mayor has no active Town Hall.", 0,
                    villageEmeralds(player.getInventory(), village));
        }
        // The Charter row sells a Town Hall token with a realm note; no catalogue line has the Town Hall.
        if (BuiltInRegistries.ITEM.getKey(ModItems.TOWN_HALL.get()).toString().equals(itemId)) {
            return buyCharter(player, village);
        }
        CatalogueEntry entry = find(itemId);
        if (entry == null) {
            return new Purchase(false, "The Mayor does not sell that.", 0,
                    villageEmeralds(player.getInventory(), village));
        }
        Newcomer waiting = waitsFor(entry, village);
        if (waiting != null) {
            return new Purchase(false, !entry.profession() ? Tr.s("shop.dynamicvillages.building_waits",
                    "That building comes with %s. Invite them on the Village Board and it is for sale.", waiting.fullName())
                    : Tr.s("shop.dynamicvillages.waits",
                    "Nobody here knows that job yet. Invite somebody on the Village Board."), 0,
                    villageEmeralds(player.getInventory(), village));
        }
        if (isCaptainRow(entry) && !CaptainAssignmentHandler.hasOpenBarracks(village, null)) {
            return new Purchase(false, CaptainAssignmentHandler.barracksCount(village) == 0
                    ? "A captain needs a Barracks. Buying a Barracks comes with its captain."
                    : "Every Barracks already has its captain.", 0,
                    villageEmeralds(player.getInventory(), village));
        }
        // No more tokens than there are captaincies open: the row used to sell
        // without limit while any one Barracks lacked its captain.
        if (isCaptainRow(entry) && carriedCaptainTokens(player, village)
                >= CaptainAssignmentHandler.openCaptaincies(village)) {
            return new Purchase(false, "You already carry a Captain token for every Barracks"
                    + " without a captain.", 0, villageEmeralds(player.getInventory(), village));
        }

        int price = priceAt(entry.basePrice(), villageSize(village), owned(entry, village, player));
        // Only emeralds this village earned (stamped with its ID) pay for its
        // tokens; plain or another village's emeralds are refused.
        int held = villageEmeralds(player.getInventory(), village);
        if (held < price) {
            boolean otherEmeralds = countCurrency(player.getInventory()) > held;
            return new Purchase(false,
                    "Not enough emeralds from this village: " + entry.displayName() + " costs " + price
                            + ", you have " + held + "."
                            + (otherEmeralds ? " The Mayor only takes emeralds with this village's name." : ""),
                    price, held);
        }

        ItemStack bought = new ItemStack(entry.item().get());
        VillageTokenBinding.bind(bought, village);
        // The realm's emeralds (for a village not founded with a Charter: its own), as villageEmeralds counted.
        UUID realmId = village.realmId();
        takeMatching(player.getInventory(), stack -> isVillageEmerald(stack, realmId), price);
        if (!player.getInventory().add(bought)) player.drop(bought, false);
        // Every Barracks comes with the captain who will lead it, once a Captain is known here.
        boolean withCaptain = entry.item().get() == ModItems.BARRACKS.get() && OpenJobs.isOpen(village, Profession.CAPTAIN);
        if (withCaptain) {
            ItemStack captain = new ItemStack(ModItems.CAPTAIN_TOKEN.get());
            VillageTokenBinding.bind(captain, village);
            if (!player.getInventory().add(captain)) player.drop(captain, false);
        }

        return new Purchase(true,
                "Bought " + entry.displayName() + " for " + price + " emeralds"
                        + (withCaptain ? ", with a Captain token to lead it." : "."),
                price, held - price);
    }

    /** A paused village's new Town Hall token: this many emeralds... */
    public static final int REPLACEMENT_TOWN_HALL_EMERALDS = 2;
    /** ...or what crafting one takes: this many logs and a crafting table. */
    public static final int REPLACEMENT_TOWN_HALL_LOGS = 8;

    /**
     * Sells a new Town Hall token for a village paused without its own. The new
     * token becomes the village's only working one; any older token stops working.
     */
    public static Purchase buyReplacementTownHall(Player player, @Nullable VillageManager village,
                                                  @Nullable BlockPos townHall, boolean withEmeralds) {
        Inventory inventory = player.getInventory();
        int held = countCurrency(inventory);
        if (village == null || player.getServer() == null) {
            return new Purchase(false, "Your village is running again, so it needs no new token.", 0, held);
        }
        VillageManagerRegistry registry = VillageManagerRegistry.get(player.getServer());
        if (!registry.canWakeUp(village)) {
            return new Purchase(false, "Another village now stands here, so this one cannot wake up.", 0, held);
        }
        // Each new token makes the one before it useless: a second one would only waste the first.
        if (countMatching(inventory, stack -> stack.is(ModItems.TOWN_HALL.get())
                && VillageTokenBinding.matches(stack, village)
                && !registry.isReplacedTownHallToken(stack)) > 0) {
            return new Purchase(false, "You already carry this village's Town Hall token.", 0, held);
        }
        // Paid with the realm's goods (for a village not founded with a Charter: its own); the token itself
        // still names this village (issueTownHallToken).
        UUID realmId = village.realmId();
        int payable = replacementEmeralds(inventory, realmId);
        if (withEmeralds && payable < REPLACEMENT_TOWN_HALL_EMERALDS) {
            return new Purchase(false, "Not enough emeralds: a new token costs "
                    + REPLACEMENT_TOWN_HALL_EMERALDS + ", you have " + payable + ".", 0, held);
        }
        if (!withEmeralds && (replacementLogs(inventory, realmId) < REPLACEMENT_TOWN_HALL_LOGS
                || replacementCraftingTables(inventory, realmId) < 1)) {
            return new Purchase(false, "You need " + REPLACEMENT_TOWN_HALL_LOGS
                    + " logs and 1 crafting table.", 0, held);
        }

        ItemStack token = new ItemStack(ModItems.TOWN_HALL.get());
        if (!registry.issueTownHallToken(token, village)) {
            return new Purchase(false, "The Mayor could not make a token right now.", 0, held);
        }
        if (withEmeralds) {
            takeMatching(inventory, stack -> stack.is(CURRENCY)
                    && payableForReplacement(stack, realmId), REPLACEMENT_TOWN_HALL_EMERALDS);
        } else {
            takeMatching(inventory, stack -> stack.is(ItemTags.LOGS)
                    && payableForReplacement(stack, realmId), REPLACEMENT_TOWN_HALL_LOGS);
            takeMatching(inventory, stack -> stack.is(Items.CRAFTING_TABLE)
                    && payableForReplacement(stack, realmId), 1);
        }
        if (!inventory.add(token)) player.drop(token, false);
        String where = townHall != null ? "at " + townHall.toShortString() : "at the Town Hall";
        return new Purchase(true, "Here is your new token. Hang it in a frame " + where + ".",
                withEmeralds ? REPLACEMENT_TOWN_HALL_EMERALDS : 0, countCurrency(inventory));
    }

    /**
     * What a replacement token may be paid with: the player's own plain items,
     * or the paused village's own (green, with its ID). Another village's
     * goods are not taken. Reads item data only, so the screen counts alike.
     * {@code villageId}: the paused village's realm ID (its own ID unless a Charter founded it).
     */
    public static boolean payableForReplacement(ItemStack stack, @Nullable UUID villageId) {
        if (!VillageTokenBinding.isBound(stack)) return true;
        VillageTokenBinding binding = VillageTokenBinding.read(stack);
        return binding != null && binding.townHallId().equals(villageId);
    }

    public static int replacementEmeralds(Inventory inventory, @Nullable UUID villageId) {
        return countMatching(inventory, stack -> stack.is(CURRENCY) && payableForReplacement(stack, villageId));
    }

    public static int replacementLogs(Inventory inventory, @Nullable UUID villageId) {
        return countMatching(inventory, stack -> stack.is(ItemTags.LOGS)
                && payableForReplacement(stack, villageId));
    }

    public static int replacementCraftingTables(Inventory inventory, @Nullable UUID villageId) {
        return countMatching(inventory, stack -> stack.is(Items.CRAFTING_TABLE)
                && payableForReplacement(stack, villageId));
    }

    /** Items anywhere in the inventory that pass {@code test}, counted by stack size. */
    public static int countMatching(Inventory inventory, Predicate<ItemStack> test) {
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && test.test(stack)) total += stack.getCount();
        }
        return total;
    }

    /** Removes exactly {@code amount} matching items; the caller has already counted them. */
    private static void takeMatching(Inventory inventory, Predicate<ItemStack> test, int amount) {
        int remaining = amount;
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !test.test(stack)) continue;
            int taken = Math.min(remaining, stack.getCount());
            stack.shrink(taken);
            if (stack.isEmpty()) inventory.setItem(slot, ItemStack.EMPTY);
            remaining -= taken;
        }
    }

    /** Who has to come (or be paid for) before {@code village} may buy this token; null when it is for sale. */
    @Nullable
    private static Newcomer waitsFor(CatalogueEntry entry, @Nullable VillageManager village) {
        if (!entry.profession()) {
            return com.alex.test.village.letters.BuildingSale.waitsFor(village, com.alex.test.village.tokens.ItemFrameTokenRegistry
                    .tokenType(new ItemStack(entry.item().get())));
        }
        Profession job = com.alex.test.village.villagers.registry.VillagerJobManager
                .professionForToken(new ItemStack(entry.item().get()));
        return OpenJobs.isOpen(village, job) ? null : Newcomer.forJob(job.name());
    }


    /** What each job's token costs {@code buyer} here right now; a job the Mayor never sells is not in it. */
    public static java.util.Map<Profession, Integer> jobPrices(VillageManager village, Player buyer) {
        java.util.Map<Profession, Integer> prices = new java.util.EnumMap<>(Profession.class);
        int size = villageSize(village);
        for (CatalogueEntry entry : CATALOGUE) {
            if (!entry.profession()) continue;
            Profession job = com.alex.test.village.villagers.registry.VillagerJobManager
                    .professionForToken(new ItemStack(entry.item().get()));
            if (job != null) prices.put(job, priceAt(entry.basePrice(), size, owned(entry, village, buyer)));
        }
        return prices;
    }

    private static boolean isCaptainRow(CatalogueEntry entry) {
        return entry.item().get() == ModItems.CAPTAIN_TOKEN.get();
    }

    /** Captain tokens for {@code village} in the player's inventory. */
    private static int carriedCaptainTokens(Player player, VillageManager village) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(ModItems.CAPTAIN_TOKEN.get()) && VillageTokenBinding.matches(stack, village)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    @Nullable
    private static CatalogueEntry find(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        if (id == null) return null;
        for (CatalogueEntry entry : CATALOGUE) {
            if (BuiltInRegistries.ITEM.getKey(entry.item().get()).equals(id)) return entry;
        }
        return null;
    }

    /**
     * An emerald stamped with this ID: the only kind the Mayor's shop takes. Callers pass the village's realm ID
     * ({@code VillageManager.realmId()}), which for a village not founded with a Charter is its own ID.
     */
    public static boolean isVillageEmerald(ItemStack stack, @Nullable UUID villageId) {
        if (villageId == null || !stack.is(CURRENCY)) return false;
        VillageTokenBinding binding = VillageTokenBinding.read(stack);
        return binding != null && binding.townHallId().equals(villageId);
    }

    /** This village's emeralds in the player's inventory. Reads item data only, so the screen counts alike. */
    public static int villageEmeralds(Inventory inventory, @Nullable UUID villageId) {
        return countMatching(inventory, stack -> isVillageEmerald(stack, villageId));
    }

    public static int villageEmeralds(Inventory inventory, @Nullable VillageManager village) {
        return village == null ? 0 : villageEmeralds(inventory, village.realmId());
    }

    /** Takes this many of the village's own emeralds from the player; false, and nothing taken, when they carry fewer. */
    public static boolean pay(Player player, VillageManager village, int price) {
        UUID realmId = village.realmId();
        if (realmId == null || villageEmeralds(player.getInventory(), realmId) < price) return false;
        takeMatching(player.getInventory(), stack -> isVillageEmerald(stack, realmId), price);
        return true;
    }

    /** Emeralds anywhere in the player's inventory, hotbar and offhand included. */
    public static int countCurrency(Inventory inventory) {
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(CURRENCY)) total += stack.getCount();
        }
        return total;
    }
}
