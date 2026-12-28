package com.alex.test.entity.peddler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * The Night Peddler's goods and what he pays (docs/features/visitors/2026-12-19-night-peddler.plan.md R3, R4, R6): no
 * Minecraft here, so it is unit tested. Ids starting with {@code #} are made by the shop
 * ({@code village/visitors/PeddlerShop}): an ominous banner, an unmarked potion, a cursed book, a goat horn, a forged letter.
 */
public final class PeddlerWares {

    private PeddlerWares() {}

    public static final String BANNER = "#ominous_banner", UNMARKED_POTION = "#unmarked_potion",
            CURSED_BOOK = "#cursed_book", GOAT_HORN = "#goat_horn", FORGED_LETTER = "#forged_letter";
    /** In {@link #BUYS}: any raid trophy. */
    public static final String TROPHY = "#raid_trophy";

    /** One ware: id, its price in emeralds, the most he brings. */
    public record Ware(String id, int price, int most) {}

    public static final List<Ware> SELLS = List.of(
            new Ware("minecraft:ominous_bottle", 8, 2),
            new Ware(BANNER, 10, 1),
            new Ware(UNMARKED_POTION, 3, 4),
            new Ware(CURSED_BOOK, 5, 2),
            new Ware("minecraft:skeleton_skull", 6, 2),
            new Ware("minecraft:wither_skeleton_skull", 24, 1),
            new Ware(GOAT_HORN, 6, 1),
            new Ware("minecraft:echo_shard", 10, 2),
            new Ware(FORGED_LETTER, 8, 1),
            // For the cleric's potions, without a trip to the Nether: the player plants the wart himself.
            new Ware("minecraft:nether_wart", 3, 4),
            new Ware("minecraft:soul_sand", 2, 8));

    /** Wares each night. */
    public static final int WARES_A_NIGHT = 4;

    /** Something he buys: {@code count} of it for {@code emeralds}. */
    public record Buy(String id, int count, int emeralds) {}

    public static final List<Buy> BUYS = List.of(
            new Buy("minecraft:rotten_flesh", 16, 1),
            new Buy("minecraft:spider_eye", 8, 1),
            new Buy("minecraft:bone", 16, 1),
            new Buy("minecraft:phantom_membrane", 2, 1),
            new Buy(TROPHY, 1, 20));

    /** Emeralds he carries to buy with: 20 to 35, so he can always pay for one trophy (15 to 30 until 12-21). */
    public static int purse(IntUnaryOperator random) { return 20 + random.applyAsInt(16); }

    /** Tonight's wares in order, each with how many he has (1 to its most). */
    public static List<int[]> pick(IntUnaryOperator random) {
        List<Integer> left = new ArrayList<>();
        for (int i = 0; i < SELLS.size(); i++) left.add(i);
        List<int[]> out = new ArrayList<>();
        for (int n = 0; n < WARES_A_NIGHT && !left.isEmpty(); n++) {
            int i = left.remove(random.applyAsInt(left.size()));
            out.add(new int[] {i, 1 + random.applyAsInt(SELLS.get(i).most())});
        }
        return out;
    }

    /**
     * Leaving, does he sell the village's whereabouts to raiders? Sour when you spent nothing (1 in 2), 1 in 4 under 10
     * emeralds, quiet from 10 on. {@code random.applyAsInt(n)} gives 0..n-1.
     */
    public static boolean tellsRaiders(int spent, IntUnaryOperator random) {
        if (spent >= 10) return false;
        return random.applyAsInt(spent <= 0 ? 2 : 4) == 0;
    }

    /** An unmarked potion: good two times in three. */
    public static boolean goodPotion(IntUnaryOperator random) { return random.applyAsInt(3) != 0; }

    // ---- the forged letter, handed to a merchant (village/visitors/MerchantLetter, 12-21)

    /** The merchant believes a forged letter four times in five. */
    public static boolean letterBelieved(IntUnaryOperator random) { return random.applyAsInt(5) != 0; }

    /** A tenth more for goods, never past the price table's {@code ceiling} (a price already past it stays). */
    public static int letterMore(int cents, int ceiling) { return Math.max(cents, Math.min(ceiling, cents * 11 / 10)); }

    /** A tenth less for goods: a letter he saw through, or word that the village dealt with the Night Peddler. */
    public static int tenthLess(int cents) { return cents * 9 / 10; }

    /** Emeralds a believed letter adds to a {@code purse}: a third of it; none to an empty or bottomless (-1) one. */
    public static int letterPurse(int purse) { return purse <= 0 ? 0 : Math.max(1, Math.round(purse / 3F)); }

    /** One night in this many he comes to a village that may have him. */
    public static final int ONE_NIGHT_IN = 6;
    /** Villagers a village needs before he bothers with it. */
    public static final int MIN_VILLAGERS = 5;
}
