package com.alex.test.entity.merchant;

/**
 * Which merchant visits a village (project 2 R2, docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md):
 * by its villagers, with chance; a room stall tilts it toward the richer merchants. His purse scales with his kind.
 */
public final class MerchantOdds {

    private MerchantOdds() {}

    /** Points out of 100 for Mini, Mid, Large. */
    public static int[] chances(int villagers, boolean roomStall) {
        int[] c = villagers < 10 ? new int[] {70, 30, 0}
                : villagers < 25 ? new int[] {25, 60, 15}
                : new int[] {10, 50, 40};
        if (roomStall) {                                   // 10 points from Mini to Large (as many as Mini has)
            int moved = Math.min(10, c[0]);
            c[0] -= moved;
            c[2] += moved;
        }
        return c;
    }

    /** The merchant for a roll in [0, 100). */
    public static MerchantKind pick(int villagers, boolean roomStall, int roll) {
        int[] c = chances(villagers, roomStall);
        if (roll < c[0]) return MerchantKind.MINI;
        if (roll < c[0] + c[1]) return MerchantKind.MID;
        return MerchantKind.LARGE;
    }

    /** His purse against today's (sized by the village): the Mini brings less, the Large more. */
    public static double purseFactor(MerchantKind kind) {
        return switch (kind) {
            case MINI -> 0.7;
            case MID -> 1.0;
            case LARGE -> 1.4;
        };
    }

    /** What players call him. */
    public static String title(MerchantKind kind) {
        return switch (kind) {
            case MINI -> "Mini Merchant";
            case MID -> "Mid Merchant";
            case LARGE -> "Large Merchant";
        };
    }
}
