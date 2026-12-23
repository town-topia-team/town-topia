package com.alex.test.entity.merchant;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * What a merchant sells for the day (project 2 R6, docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md):
 * one ware per item spot on his rugs (Mini 3, Mid 6, Large 6), a few of each (Mini 4-8 lots, Mid 2-4, Large 1-2),
 * never emeralds. A lot is what one purchase gives: the Mini sells small goods by the handful, the others one piece.
 * Price per lot: what he would pay for that much (the market's price for a full stack) and half again, at least 1
 * emerald. No Minecraft classes here: the shop ({@code village/visitors/MerchantShop}) turns ids into items.
 */
public final class MerchantWares {

    private MerchantWares() {}

    /** A sapling placeholder in the Large's list: the shop picks one the village does not grow. */
    public static final String SAPLING = "sapling";

    private static final List<String> MINI = List.of("minecraft:bread", "minecraft:candle", "minecraft:string",
            "minecraft:torch", "minecraft:wheat_seeds", "minecraft:lead");
    private static final List<String> MID = List.of("minecraft:map", "minecraft:compass", "minecraft:clock",
            "minecraft:writable_book", "minecraft:spyglass", "minecraft:lantern", "minecraft:name_tag");
    private static final List<String> LARGE = List.of("minecraft:diamond", "minecraft:gold_ingot",
            "minecraft:amethyst_shard", "minecraft:golden_apple", "minecraft:enchanted_book", SAPLING);

    /** Everything he may sell. */
    public static List<String> pool(MerchantKind kind) {
        return switch (kind) {
            case MINI -> MINI;
            case MID -> MID;
            case LARGE -> LARGE;
        };
    }

    /** Wares he lays out: one per item spot. */
    public static int spots(MerchantKind kind) {
        return kind == MerchantKind.MINI ? 3 : 6;
    }

    /** Fewest and most lots of each ware. */
    public static int[] lotsRange(MerchantKind kind) {
        return switch (kind) {
            case MINI -> new int[] {4, 8};
            case MID -> new int[] {2, 4};
            case LARGE -> new int[] {1, 2};
        };
    }

    /** The day's wares, distinct, in spot order. {@code random.applyAsInt(n)} gives 0..n-1. */
    public static List<String> pick(MerchantKind kind, IntUnaryOperator random) {
        List<String> left = new ArrayList<>(pool(kind));
        List<String> out = new ArrayList<>();
        int n = Math.min(spots(kind), left.size());
        for (int i = 0; i < n; i++) out.add(left.remove(random.applyAsInt(left.size())));
        return out;
    }

    /** Lots of one ware he brings. */
    public static int lots(MerchantKind kind, IntUnaryOperator random) {
        int[] r = lotsRange(kind);
        return r[0] + random.applyAsInt(r[1] - r[0] + 1);
    }

    /** Pieces in a lot: the Mini's an eighth of a stack (8 bread, 2 of a 16-stack), anyone else's one piece. */
    public static int lotSize(MerchantKind kind, int stackSize) {
        return kind == MerchantKind.MINI ? Math.max(1, stackSize / 8) : 1;
    }

    /** One purchase of a ware: {@code lot} pieces for {@code price} emeralds. */
    public record Deal(int lot, int price) {}

    /**
     * The fair price list (user 12-19, docs/features/visitors/2026-12-19-merchant-rug-prices.plan.md part A), set by hand
     * against vanilla villager trades (a farmer's 6 bread for 1, a librarian's lantern 1 and clock 5). Replaces the
     * market-table formula ({@link #price}), which sold nearly everything for 1 emerald. Enchanted books: {@link #bookPrice}.
     */
    private static final java.util.Map<String, Deal> DEALS = java.util.Map.ofEntries(
            java.util.Map.entry("minecraft:bread", new Deal(6, 1)),
            java.util.Map.entry("minecraft:candle", new Deal(2, 1)),
            java.util.Map.entry("minecraft:string", new Deal(8, 1)),
            java.util.Map.entry("minecraft:torch", new Deal(16, 1)),
            java.util.Map.entry("minecraft:wheat_seeds", new Deal(16, 1)),
            java.util.Map.entry("minecraft:lead", new Deal(1, 1)),
            java.util.Map.entry("minecraft:map", new Deal(1, 3)),
            java.util.Map.entry("minecraft:compass", new Deal(1, 4)),
            java.util.Map.entry("minecraft:clock", new Deal(1, 4)),
            java.util.Map.entry("minecraft:writable_book", new Deal(1, 2)),
            java.util.Map.entry("minecraft:spyglass", new Deal(1, 4)),
            java.util.Map.entry("minecraft:lantern", new Deal(1, 1)),
            java.util.Map.entry("minecraft:name_tag", new Deal(1, 12)),
            java.util.Map.entry("minecraft:diamond", new Deal(1, 8)),
            java.util.Map.entry("minecraft:gold_ingot", new Deal(1, 2)),
            java.util.Map.entry("minecraft:amethyst_shard", new Deal(4, 1)),
            java.util.Map.entry("minecraft:golden_apple", new Deal(1, 7)),
            java.util.Map.entry("minecraft:enchanted_book", new Deal(1, 6)));

    // ---------------------------------------------------------------- the rare item of the day (plan 2026-12-19-merchant-rare-item-tidy A)
    /** Placeholders the shop turns into a real item: a music disc, an armor trim template, an explorer map. */
    public static final String MUSIC_DISC = "#music_disc", TRIM = "#trim_template", EXPLORER_MAP = "#explorer_map";

    private static final java.util.Map<MerchantKind, List<String>> RARE = java.util.Map.of(
            MerchantKind.MINI, List.of("minecraft:saddle", MUSIC_DISC, "minecraft:firework_rocket", "minecraft:glow_ink_sac"),
            MerchantKind.MID, List.of("minecraft:iron_horse_armor", "minecraft:golden_horse_armor", "minecraft:nautilus_shell", EXPLORER_MAP),
            MerchantKind.LARGE, List.of(TRIM, "minecraft:diamond_horse_armor", "minecraft:heart_of_the_sea",
                    "minecraft:totem_of_undying"));

    private static final java.util.Map<String, Deal> RARE_DEALS = java.util.Map.ofEntries(
            java.util.Map.entry("minecraft:saddle", new Deal(1, 6)),
            java.util.Map.entry("minecraft:firework_rocket", new Deal(8, 3)),
            java.util.Map.entry("minecraft:glow_ink_sac", new Deal(4, 2)),
            java.util.Map.entry("minecraft:iron_horse_armor", new Deal(1, 5)),
            java.util.Map.entry("minecraft:golden_horse_armor", new Deal(1, 7)),
            java.util.Map.entry("minecraft:nautilus_shell", new Deal(1, 6)),   // 1.21: a trial key
            java.util.Map.entry("minecraft:filled_map", new Deal(1, 12)),
            java.util.Map.entry("minecraft:diamond_horse_armor", new Deal(1, 10)),
            java.util.Map.entry("minecraft:heart_of_the_sea", new Deal(1, 16)),
            java.util.Map.entry("minecraft:totem_of_undying", new Deal(1, 20)));
    private static final Deal DISC_DEAL = new Deal(1, 8), TRIM_DEAL = new Deal(1, 12);

    /** His rare wares (placeholders included). */
    public static List<String> rarePool(MerchantKind kind) { return RARE.get(kind); }

    /** Today's rare ware; {@code random.applyAsInt(n)} gives 0..n-1. */
    public static String pickRare(MerchantKind kind, IntUnaryOperator random) {
        List<String> pool = rarePool(kind);
        return pool.get(random.applyAsInt(pool.size()));
    }

    /** Purchases of the rare ware he brings: always just one or two, it is rare. */
    public static int rareLots(IntUnaryOperator random) { return 1 + random.applyAsInt(2); }

    /** A sapling (or the mangrove's propagule): one for 2 emeralds. */
    private static final Deal SAPLING_DEAL = new Deal(1, 2);

    /** The deal for a ware by item id; null when it is not on the list (the formula prices it then). */
    public static Deal deal(String itemId) {
        Deal d = DEALS.get(itemId);
        if (d != null) return d;
        d = RARE_DEALS.get(itemId);
        if (d != null) return d;
        if (itemId.startsWith("minecraft:music_disc_")) return DISC_DEAL;
        if (itemId.endsWith("_armor_trim_smithing_template")) return TRIM_DEAL;
        return itemId.endsWith("_sapling") || itemId.endsWith("_propagule") ? SAPLING_DEAL : null;
    }

    /** The Large's goods are precious: each piece he sells is priced as this share of a stack (user 12-19). */
    public static final int LARGE_PIECES_PER_STACK = 4;

    /**
     * Emeralds for a lot: half again what he pays for that share of a stack ({@code stackPrice}), at least 1. The
     * Large prices a piece as a quarter stack ({@link #LARGE_PIECES_PER_STACK}): a diamond from a 24-emerald stack
     * costs 9, not 1. Goods that never stack (a book) cost their whole stack price either way.
     */
    public static int price(MerchantKind kind, int stackPrice, int lotSize, int stackSize) {
        int stack = Math.max(1, stackSize);
        if (kind == MerchantKind.LARGE) stack = Math.min(stack, LARGE_PIECES_PER_STACK);
        double share = Math.min(1.0, (double) lotSize / stack);
        return Math.max(1, (int) Math.ceil(stackPrice * 1.5 * share - 1e-9));
    }

    /** The dearest book he sells: a full stack of emeralds, as a villager librarian's top price. */
    public static final int BOOK_MAX = 64;

    /**
     * Emeralds for an enchanted book by its enchantments (user 12-19): 5, and 3 more for every level of each
     * enchantment (Sharpness III and Unbreaking II: 5 + 9 + 6 = 20), up to {@link #BOOK_MAX}. Never under
     * {@code plainPrice} (what a book costs by the market table).
     */
    public static int bookPrice(int[] levels, int plainPrice) {
        int price = 5;
        for (int level : levels) price += 3 * Math.max(1, level);
        return Math.max(plainPrice, Math.min(BOOK_MAX, price));
    }

    /** One rug spot as the client gets it (plan part B): item id, pieces a purchase gives, price, purchases left. */
    public record Spot(String id, int lot, int price, int left, boolean rare) {

        public Spot(String id, int lot, int price, int left) { this(id, lot, price, left, false); }

        public String write() { return id + ";" + lot + ";" + price + ";" + left + (rare ? ";r" : ""); }

        /** A spot written by {@link #write}; a bare id (sample stock) has no price: 0. */
        public static Spot read(String s) {
            String[] p = s.split(";", -1);
            if (p.length < 4) return new Spot(s, 1, 0, s.isEmpty() ? 0 : 1);
            try {
                return new Spot(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        p.length > 4 && "r".equals(p[4]));
            } catch (NumberFormatException e) {
                return new Spot(p[0], 1, 0, 0);
            }
        }
    }

    /** The item ids his rugs show from his spots: a sold-out spot empty. */
    public static List<String> rugIds(List<Spot> spots) {
        List<String> out = new ArrayList<>();
        for (Spot s : spots) out.add(s.left() > 0 ? s.id() : "");
        return out;
    }

    /** The spots' item ids for his rugs, a sold-out spot empty: "a,,c". */
    public static String encode(List<String> idsBySpot) {
        return String.join(",", idsBySpot);
    }

    public static List<String> decode(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(",", -1)) out.add(part);
        return out;
    }
}
