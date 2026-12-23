package com.alex.test.entity.merchant;

import java.util.List;

/**
 * What a merchant lays out at his item spots ({@code x_spot_N} bones: on the Mini's blanket, the Mid's rugs, in the
 * Large's open chests). The previews show a sample stock; the selling project gives him his real stock for the day.
 */
public final class MerchantStock {

    static final String SPOT = "x_spot_";

    private MerchantStock() {}

    /** A sample day's stock, one item id per spot, cheap to grand as the merchant. */
    public static List<String> sample(MerchantKind kind) {
        return switch (kind) {
            case MINI -> List.of("minecraft:bread", "minecraft:candle", "minecraft:string");
            case MID -> List.of("minecraft:map", "minecraft:compass", "minecraft:clock",
                    "minecraft:book", "minecraft:spyglass", "minecraft:lantern");
            case LARGE -> List.of("minecraft:emerald", "minecraft:diamond", "minecraft:gold_ingot",
                    "minecraft:amethyst_shard", "minecraft:golden_apple", "minecraft:enchanted_book");
        };
    }

    /**
     * Width in model px (1/16 block) of the item lying flat at spot N: as wide as its spot, so a row of goods sits side
     * by side, never on top of each other (spots: the Mini's blanket 4.5 px apart, the Mid's rugs 4, the Large's chests
     * 7 in the big one, 4.4 in the second, 3 in the small one).
     */
    public static double itemWidthPx(MerchantKind kind, int spot) {
        return switch (kind) {
            case MINI -> 4.5;
            case MID -> 4.0;
            case LARGE -> spot <= 2 ? 5.5 : spot <= 4 ? 4.4 : 3.0;
        };
    }

    /** The item at a bone: {@code x_spot_N} gets the N-th item of the stock, any other bone (or a spot past the end) none. */
    public static String atSpot(String bone, List<String> stock) {
        int n = spotNumber(bone);
        return n >= 1 && n <= stock.size() ? stock.get(n - 1) : null;
    }

    /** N of an {@code x_spot_N} bone; 0 for any other bone. */
    public static int spotNumber(String bone) {
        if (!bone.startsWith(SPOT)) return 0;
        try {
            return Math.max(0, Integer.parseInt(bone.substring(SPOT.length())));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
