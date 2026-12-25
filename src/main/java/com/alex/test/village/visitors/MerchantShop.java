package com.alex.test.village.visitors;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantWares;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.economy.MarketPrices;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The merchant's own wares and the player buying them (project 2 R6-R7,
 * docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md): picked when he comes ({@link MerchantWares}),
 * saved on him, bought with emeralds from his screen. The server checks the stock and the player's emeralds on every
 * click; the emeralds go into his purse.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.alex.test.DynamicVillages.MODID)
public final class MerchantShop {

    private MerchantShop() {}

    /** Saplings he may bring (the Large): trees a village often lacks. */
    private static final List<String> SAPLINGS = List.of("minecraft:cherry_sapling", "minecraft:dark_oak_sapling",
            "minecraft:jungle_sapling", "minecraft:acacia_sapling", "minecraft:spruce_sapling",
            "minecraft:birch_sapling", "minecraft:mangrove_propagule");

    /** One ware: what a purchase gives, its price in emeralds, and how many purchases are left. */
    public static final class Ware {
        public final ItemStack lot;
        public final int price;
        public int left;
        /** Today's rare ware (a gold edge on his screen, a sparkle on his rug). */
        public boolean rare;

        public Ware(ItemStack lot, int price, int left) {
            this.lot = lot;
            this.price = price;
            this.left = left;
        }

        CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag t = new CompoundTag();
            t.put("Item", lot.save(registries));
            t.putInt("Price", price);
            t.putInt("Left", left);
            if (rare) t.putBoolean("Rare", true);
            return t;
        }

        static Ware load(CompoundTag t, HolderLookup.Provider registries) {
            ItemStack lot = ItemStack.parseOptional(registries, t.getCompound("Item"));
            if (lot.isEmpty()) return null;
            // lot and price from today's list, not the save: a merchant saved before the fair list (12-19) gets it too
            MerchantWares.Deal deal = dealFor(null, lot);
            Ware w = new Ware(lot.copyWithCount(deal.lot()), deal.price(), Math.max(0, t.getInt("Left")));
            w.rare = t.getBoolean("Rare");
            return w;
        }
    }

    /** His wares for the visit. */
    public static List<Ware> roll(ServerLevel level, MerchantKind kind, RandomSource random) {
        return roll(level, kind, random, null);
    }

    /** His wares for this visit; a sapling is of a tree {@code village} has no logs of in its storage (plan part C). */
    public static List<Ware> roll(ServerLevel level, MerchantKind kind, RandomSource random,
                                  @javax.annotation.Nullable com.alex.test.village.VillageManager village) {
        List<Ware> out = new ArrayList<>();
        for (String id : MerchantWares.pick(kind, random::nextInt)) {
            ItemStack one = itemFor(id, level, random, village);
            if (one.isEmpty()) continue;
            MerchantWares.Deal deal = dealFor(kind, one);
            out.add(new Ware(one.copyWithCount(deal.lot()), deal.price(), MerchantWares.lots(kind, random::nextInt)));
        }
        // the rare item of the day takes one spot (plan 2026-12-19-merchant-rare-item-tidy A)
        if (!out.isEmpty()) {
            ItemStack rare = ItemStack.EMPTY;
            List<String> tries = new ArrayList<>(MerchantWares.rarePool(kind));
            java.util.Collections.swap(tries, 0, random.nextInt(tries.size()));
            for (String id : tries) {                     // the first that can be made (a map may find nothing)
                rare = rareItem(id, level, random, village);
                if (!rare.isEmpty()) break;
            }
            if (!rare.isEmpty()) {
                MerchantWares.Deal deal = dealFor(kind, rare);
                Ware w = new Ware(rare.copyWithCount(deal.lot()), deal.price(), MerchantWares.rareLots(random::nextInt));
                w.rare = true;
                out.set(random.nextInt(out.size()), w);
            }
        }
        return out;
    }

    /** Music discs he may bring: the common ones found in dungeons and chests, not the rarest. */
    private static final List<String> DISCS = List.of("13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal",
            "strad", "ward", "wait", "11");

    /** A rare ware as a real item; empty when it cannot be made (no structure for a map). */
    private static ItemStack rareItem(String id, ServerLevel level, RandomSource random,
                                      @javax.annotation.Nullable com.alex.test.village.VillageManager village) {
        switch (id) {
            case MerchantWares.MUSIC_DISC -> id = "minecraft:music_disc_" + DISCS.get(random.nextInt(DISCS.size()));
            case MerchantWares.TRIM -> {
                List<net.minecraft.world.item.Item> trims = BuiltInRegistries.ITEM.stream()
                        .filter(i -> BuiltInRegistries.ITEM.getKey(i).getPath().endsWith("_armor_trim_smithing_template")).toList();
                return trims.isEmpty() ? ItemStack.EMPTY : new ItemStack(trims.get(random.nextInt(trims.size())));
            }
            case MerchantWares.EXPLORER_MAP -> { return explorerMap(level, random, village); }
            default -> { }
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * Search radius for an explorer map's structure, in the structure's own grid cells (a mansion's cell is 80 chunks,
     * a monument's 32): 6 cells reach about 7,700 blocks for a mansion and 3,000 for a monument. Searched only when a
     * player buys the map, never as he picks his wares (the cartographer's 100 can freeze a server for seconds).
     */
    static final int MAP_SEARCH_CELLS = 6;
    /** On a not-yet-drawn explorer map ware: which kind (index into {@link #mapKinds}). */
    private static final String MAP_KIND_KEY = "towntopia_explorer_map";

    private record MapKind(net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure> tag,
                           net.minecraft.core.Holder<net.minecraft.world.level.saveddata.maps.MapDecorationType> mark,
                           String name) {}

    private static List<MapKind> mapKinds() {
        return List.of(
                new MapKind(net.minecraft.tags.StructureTags.ON_OCEAN_EXPLORER_MAPS,
                        net.minecraft.world.level.saveddata.maps.MapDecorationTypes.OCEAN_MONUMENT, "filled_map.monument"),
                new MapKind(net.minecraft.tags.StructureTags.ON_WOODLAND_EXPLORER_MAPS,
                        net.minecraft.world.level.saveddata.maps.MapDecorationTypes.WOODLAND_MANSION, "filled_map.mansion"),
                new MapKind(net.minecraft.tags.StructureTags.ON_TRIAL_CHAMBERS_MAPS,
                        net.minecraft.world.level.saveddata.maps.MapDecorationTypes.TRIAL_CHAMBERS, "filled_map.trial_chambers"));
    }

    /**
     * An explorer map ware (ocean monument, woodland mansion or trial chambers, as a cartographer's): only a promise as
     * he picks his wares (a map item named for its kind, no place yet); the real map is drawn when a player buys it
     * ({@link #drawExplorerMap}). Empty when this world makes no structures (another rare ware is brought then).
     */
    private static ItemStack explorerMap(ServerLevel level, RandomSource random,
                                         @javax.annotation.Nullable com.alex.test.village.VillageManager village) {
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) return ItemStack.EMPTY;
        List<MapKind> kinds = mapKinds();
        int k = random.nextInt(kinds.size());
        ItemStack map = new ItemStack(Items.FILLED_MAP);
        CompoundTag tag = new CompoundTag();
        tag.putInt(MAP_KIND_KEY, k);
        map.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        map.set(net.minecraft.core.component.DataComponents.ITEM_NAME,
                net.minecraft.network.chat.Component.translatable(kinds.get(k).name()));
        map.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
                com.alex.test.Tr.c("item.dynamicvillages.merchant_map.lore", "Drawn for you when you buy it")
                        .withStyle(net.minecraft.ChatFormatting.GRAY))));
        return map;
    }

    /** Which kind of explorer map a not-yet-drawn map ware is, or -1 (any other item, an already drawn map). */
    private static int explorerMapKind(ItemStack lot) {
        if (!lot.is(Items.FILLED_MAP)) return -1;
        var data = lot.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (data == null) return -1;
        CompoundTag t = data.copyTag();
        return t.contains(MAP_KIND_KEY) ? t.getInt(MAP_KIND_KEY) : -1;
    }

    /**
     * Explorer map buys being searched for (merchant and ware index), oldest first; server thread only. The search runs
     * a little each tick ({@link ExplorerMapSearch}): with structures not yet on a map skipped it may make chunks
     * thousands of blocks out, which froze the whole server for seconds when done in one go.
     */
    private static final java.util.Map<String, MapBuy> SEARCHING = new java.util.LinkedHashMap<>();
    /** Time the map searches may take each tick, all of them together. */
    private static final long MAP_SEARCH_NANOS_PER_TICK = java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(3);

    /**
     * One explorer map bought and paid for, its place still searched for in {@code level} (the merchant's). {@code paid}:
     * emeralds taken, to give back.
     */
    private static final class MapBuy {
        final VisitorEntity merchant;
        final ServerLevel level;
        final int index;
        final Ware ware;
        final MapKind kind;
        final java.util.UUID buyer;
        final ExplorerMapSearch search;
        int paid;

        MapBuy(VisitorEntity merchant, ServerLevel level, int index, Ware ware, MapKind kind, java.util.UUID buyer,
               ExplorerMapSearch search, int paid) {
            this.merchant = merchant;
            this.level = level;
            this.index = index;
            this.ware = ware;
            this.kind = kind;
            this.buyer = buyer;
            this.search = search;
            this.paid = paid;
        }

        /** The merchant still here, with this same ware on his list. */
        boolean wareStillThere() {
            List<Ware> wares = merchant.wares();
            return merchant.isAlive() && !merchant.isRemoved() && index < wares.size() && wares.get(index) == ware;
        }
    }

    private static String searchKey(VisitorEntity merchant, int index) {
        return merchant.getUUID() + "/" + index;
    }

    /**
     * A buyer for an explorer map ware: the emeralds are taken now and the search begins; the map is drawn and handed
     * over when it ends ({@link #onServerTick}). Nothing found, or the search cut short, gives the emeralds back.
     * One map search per player and per ware at a time.
     */
    private static Outcome startMapSearch(ServerPlayer player, VisitorEntity merchant, int index, Ware w, int kind) {
        String key = searchKey(merchant, index);
        if (SEARCHING.containsKey(key))
            return new Outcome(false, com.alex.test.Tr.s("chat.dynamicvillages.merchant.map_busy",
                    "He is still drawing that map."));
        for (MapBuy b : SEARCHING.values())
            if (b.buyer.equals(player.getUUID()))
                return new Outcome(false, com.alex.test.Tr.s("chat.dynamicvillages.merchant.map_waiting",
                        "You are already waiting for a map."));
        List<MapKind> kinds = mapKinds();
        MapKind k = kinds.get(Math.floorMod(kind, kinds.size()));
        if (!(merchant.level() instanceof ServerLevel level)) return new Outcome(false, "He doesn't sell that.");
        ExplorerMapSearch search;
        try {
            search = ExplorerMapSearch.of(level, k.tag(), merchant.blockPosition(), MAP_SEARCH_CELLS);
        } catch (RuntimeException e) {                    // nothing paid yet
            com.alex.test.DynamicVillages.LOGGER.warn("[Merchant] Explorer map search near {} failed", merchant.blockPosition(), e);
            return new Outcome(false, com.alex.test.Tr.s("chat.dynamicvillages.merchant.map_failed",
                    "He could not draw the map. You keep your emeralds."));
        }
        int paid = player.getAbilities().instabuild ? 0 : w.price;
        pay(player, w.price);
        player.containerMenu.broadcastChanges();
        SEARCHING.put(key, new MapBuy(merchant, level, index, w, k, player.getUUID(), search, paid));
        var line = com.alex.test.Tr.c("chat.dynamicvillages.merchant.map_drawing",
                "The merchant takes your emeralds and looks for the place. The map is yours when he finds it.");
        player.sendSystemMessage(line.copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        return new Outcome(true, line.getString());
    }

    /** The map searches go on, a few places each tick, oldest first; one ending is drawn and handed over. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (SEARCHING.isEmpty()) return;
        net.minecraft.server.MinecraftServer server = event.getServer();
        long deadline = System.nanoTime() + MAP_SEARCH_NANOS_PER_TICK;
        for (var it = SEARCHING.values().iterator(); it.hasNext() && System.nanoTime() < deadline; ) {
            MapBuy b = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(b.buyer);
            // a dead buyer's inventory is thrown away on respawn: the buy waits for the respawned player
            if (player != null && player.isDeadOrDying()) continue;
            if (!b.wareStillThere() || player == null) {   // merchant gone or wares changed: the emeralds back
                it.remove();
                refund(player, b);
                tell(player, b.merchant, com.alex.test.Tr.c("chat.dynamicvillages.merchant.map_gone",
                        "The merchant is gone or has no map left for you. Your emeralds are given back."), false);
                continue;
            }
            try {
                if (!b.search.step(deadline)) continue;
                it.remove();
                finishMapSearch(player, b);
            } catch (RuntimeException e) {                // his stock as it was, the emeralds back if not handed the map
                SEARCHING.values().remove(b);
                com.alex.test.DynamicVillages.LOGGER.warn("[Merchant] Explorer map search near {} failed",
                        b.merchant.blockPosition(), e);
                refund(player, b);
                tell(player, b.merchant, com.alex.test.Tr.c("chat.dynamicvillages.merchant.map_failed",
                        "He could not draw the map. You keep your emeralds."), false);
                return;                                   // the iterator may be spent: the rest go on next tick
            }
        }
    }

    /**
     * A search ended, on the server thread: the map is drawn and handed over, as a buy was before. Nothing found takes
     * the map off his list and gives the emeralds back.
     */
    private static void finishMapSearch(ServerPlayer player, MapBuy b) {
        Ware w = b.ware;
        VisitorEntity merchant = b.merchant;
        net.minecraft.core.BlockPos found = b.search.result();
        if (found == null || w.left <= 0) {
            if (found == null) {                          // nothing of its kind near: the map is off his list
                w.left = 0;
                merchant.waresChanged();
            }
            refund(player, b);
            tell(player, merchant, found == null
                    ? com.alex.test.Tr.c("chat.dynamicvillages.merchant.map_none",
                            "He finds nothing near enough to map. Your emeralds are given back.")
                    : com.alex.test.Tr.c("chat.dynamicvillages.merchant.map_gone",
                            "The merchant is gone or has no map left for you. Your emeralds are given back."), false);
            return;
        }
        ItemStack bought = drawExplorerMap(b.level, b.kind, found);
        b.paid = 0;                                       // paid for: nothing to give back now
        if (!player.getInventory().add(bought)) player.drop(bought, false);
        w.left--;
        if (merchant.purse() >= 0) merchant.setPurse(merchant.purse() + w.price);    // his to pay with again
        merchant.waresChanged();
        player.containerMenu.broadcastChanges();
        tell(player, merchant, com.alex.test.Tr.c("chat.dynamicvillages.merchant.map_done",
                "The merchant hands you the %s.", bought.getHoverName()), true);
    }

    /**
     * The emeralds taken for {@code b} given back, once; any that do not fit are dropped at the player's feet. A dead
     * player's inventory is thrown away on respawn, so a dead buyer (logging off or the server stopping on the death
     * screen) gets them dropped where they died instead: for that player only, and never despawning.
     */
    private static void refund(@javax.annotation.Nullable ServerPlayer player, MapBuy b) {
        int owed = b.paid;
        b.paid = 0;
        if (owed <= 0) return;
        if (player == null) {                             // only after a logout missed: nobody to give them to
            com.alex.test.DynamicVillages.LOGGER.warn("[Merchant] {} emeralds for an explorer map could not be given back to {}",
                    owed, b.buyer);
            return;
        }
        for (int stack : ExplorerMapRules.stacks(owed, Items.EMERALD.getDefaultMaxStackSize())) {
            ItemStack emeralds = new ItemStack(Items.EMERALD, stack);
            if (!player.isDeadOrDying()) {
                player.getInventory().placeItemBackInInventory(emeralds);
                continue;
            }
            var drop = new net.minecraft.world.entity.item.ItemEntity(player.serverLevel(),
                    player.getX(), player.getY(), player.getZ(), emeralds);
            drop.setTarget(player.getUUID());
            drop.setUnlimitedLifetime();
            player.serverLevel().addFreshEntity(drop);
        }
        if (!player.isDeadOrDying()) player.containerMenu.broadcastChanges();
    }

    /** A buyer logging off gets the emeralds for a map still searched for back, before the player is saved ({@link #refund}). */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (var it = SEARCHING.values().iterator(); it.hasNext(); ) {
            MapBuy b = it.next();
            if (!b.buyer.equals(player.getUUID())) continue;
            it.remove();
            refund(player, b);
        }
    }

    /** The server stopping ends every map search, the emeralds given back to buyers still on. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        for (MapBuy b : List.copyOf(SEARCHING.values())) refund(event.getServer().getPlayerList().getPlayer(b.buyer), b);
        SEARCHING.clear();
    }

    /** A line in chat for the buyer, and his screen's stock and purse brought up to date if it is open. */
    private static void tell(@javax.annotation.Nullable ServerPlayer player, VisitorEntity merchant,
                             net.minecraft.network.chat.MutableComponent line, boolean success) {
        if (player == null) return;
        player.sendSystemMessage(line.withStyle(success ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY));
        if (player.containerMenu instanceof com.alex.test.ui.MerchantMenu menu && menu.merchantId() == merchant.getId()) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new com.alex.test.network.MerchantTradePayloads.BuyResult(merchant.getId(), success, line.getString(),
                            merchant.wares().stream().map(w -> w.left).toList(), merchant.purse()));
        }
    }

    /** The real explorer map for a buyer, of the structure found for it, as a cartographer's map. */
    private static ItemStack drawExplorerMap(ServerLevel level, MapKind k, net.minecraft.core.BlockPos found) {
        ItemStack map = net.minecraft.world.item.MapItem.create(level, found.getX(), found.getZ(), (byte) 2, true, true);
        net.minecraft.world.item.MapItem.renderBiomePreviewMap(level, map);
        net.minecraft.world.level.saveddata.maps.MapItemSavedData.addTargetDecoration(map, found, "+", k.mark());
        map.set(net.minecraft.core.component.DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.translatable(k.name()));
        return map;
    }

    /**
     * What one purchase gives and costs: the fair list ({@link MerchantWares#deal}); an enchanted book by its enchantments;
     * a ware not on the list by the market formula ({@code kind} null: the Mid's rule).
     */
    static MerchantWares.Deal dealFor(MerchantKind kind, ItemStack one) {
        String id = BuiltInRegistries.ITEM.getKey(one.getItem()).toString();
        MerchantWares.Deal deal = MerchantWares.deal(id);
        if (deal == null) {
            MerchantKind k = kind == null ? MerchantKind.MID : kind;
            int stack = one.getMaxStackSize();
            int lot = MerchantWares.lotSize(k, stack);
            deal = new MerchantWares.Deal(lot, MerchantWares.price(k, MarketPrices.basePrice(one.getItem()), lot, stack));
        }
        var stored = one.getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS,
                net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        if (!stored.isEmpty())                            // what is on it: its stored enchantments' levels
            deal = new MerchantWares.Deal(1, MerchantWares.bookPrice(
                    stored.entrySet().stream().mapToInt(e -> e.getIntValue()).toArray(), deal.price()));
        return deal;
    }

    private static ItemStack itemFor(String id, ServerLevel level, RandomSource random,
                                     @javax.annotation.Nullable com.alex.test.village.VillageManager village) {
        if (MerchantWares.SAPLING.equals(id)) {
            List<String> lacked = lackedSaplings(level, village);
            id = lacked.get(random.nextInt(lacked.size()));
        }
        if ("minecraft:enchanted_book".equals(id))       // a real book: one to three enchantments, as from a table
            return EnchantmentHelper.enchantItem(random, new ItemStack(Items.BOOK), 5 + random.nextInt(26),
                    level.registryAccess(), Optional.empty());
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * The saplings of trees the village has no logs of in its storage rooms (user 12-19: a tree it lacks); all of them
     * when it has every kind or no village is known. The log is the sapling's name with {@code _log}.
     */
    static List<String> lackedSaplings(ServerLevel level, @javax.annotation.Nullable com.alex.test.village.VillageManager village) {
        if (village == null) return SAPLINGS;
        List<String> out = new ArrayList<>();
        for (String sapling : SAPLINGS) {
            String log = sapling.replace("_sapling", "_log").replace("_propagule", "_log");
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(log));
            int have = 0;
            for (var b : village.getBuildings())
                if (b instanceof com.alex.test.village.building.StorageBuilding s && s.isValid()) have += s.countItem(level, item);
            if (have == 0) out.add(sapling);
        }
        return out.isEmpty() ? SAPLINGS : out;
    }

    /** The spots' item ids for his rugs, a sold-out ware's spot empty. */
    public static List<String> spotIds(List<Ware> wares) {
        List<String> out = new ArrayList<>();
        for (Ware w : wares) out.add(new com.alex.test.entity.merchant.MerchantWares.Spot(
                BuiltInRegistries.ITEM.getKey(w.lot.getItem()).toString(), w.lot.getCount(), w.price, w.left, w.rare).write());
        return out;
    }

    public static ListTag save(List<Ware> wares, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Ware w : wares) list.add(w.save(registries));
        return list;
    }

    public static List<Ware> load(ListTag list, HolderLookup.Provider registries) {
        List<Ware> out = new ArrayList<>();
        for (Tag t : list) {
            Ware w = t instanceof CompoundTag c ? Ware.load(c, registries) : null;
            if (w != null) out.add(w);
        }
        return out;
    }

    public record Outcome(boolean success, String message) {}

    /** A player buys one lot of ware {@code index}: checked here against his stock and the player's emeralds. */
    public static Outcome buy(ServerPlayer player, VisitorEntity merchant, int index) {
        List<Ware> wares = merchant.wares();
        if (index < 0 || index >= wares.size()) return new Outcome(false, "He doesn't sell that.");
        Ware w = wares.get(index);
        if (w.left <= 0) return new Outcome(false, "Sold out.");
        var inv = player.getInventory();
        if (!player.getAbilities().instabuild && inv.countItem(Items.EMERALD) < w.price)
            return new Outcome(false, "You don't have enough emeralds.");
        int mapKind = explorerMapKind(w.lot);
        // an explorer map is searched for in the background and paid for when it is drawn
        if (mapKind >= 0) return startMapSearch(player, merchant, index, w, mapKind);
        ItemStack bought = w.lot.copy();
        pay(player, w.price);
        if (!inv.add(bought)) player.drop(bought, false);
        w.left--;
        if (merchant.purse() >= 0) merchant.setPurse(merchant.purse() + w.price);    // his to pay with again
        merchant.waresChanged();
        player.containerMenu.broadcastChanges();
        return new Outcome(true, "Bought " + w.lot.getCount() + " " + w.lot.getHoverName().getString() + ".");
    }

    /** Takes {@code price} emeralds from the player (nothing in creative). */
    private static void pay(ServerPlayer player, int price) {
        if (player.getAbilities().instabuild) return;
        var inv = player.getInventory();
        int owed = price;
        for (int i = 0; i < inv.getContainerSize() && owed > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.EMERALD)) continue;
            int take = Math.min(owed, s.getCount());
            s.shrink(take);
            owed -= take;
        }
    }
}
