package com.alex.test.village.raid.toller;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** How much of a village's goods he takes, and of what. No Minecraft in here, so it is tested. */
public final class LootRules {

    /** Of the value in storage: after a close fight; with half the village Cursed or more; and at most in a village's very first raid. */
    public static final double LEAST = 0.40, MOST = 0.75, FIRST = 0.40;
    /** At {@link #MOST} from this share of Cursed on. */
    private static final double MOST_CURSED = 0.5;
    /** The thief may carry off so much of the value, inside his share and not on top of it. */
    public static final double THIEF = 0.15;
    /** Sums of prices are never quite even. */
    private static final double EVEN = 1e-6;

    private LootRules() {}

    /**
     * The share (0 to 1) of the goods a lost raid costs.
     *
     * @param villagers grown villagers, the Cursed among them
     * @param first     the village's very first raid of his
     */
    public static double share(int villagers, int cursed, boolean first) {
        double part = cursed <= 0 ? 0 : villagers <= 0 ? 1 : Math.min(1, cursed / (double) villagers / MOST_CURSED);
        double share = LEAST + (MOST - LEAST) * part;
        return first ? Math.min(FIRST, share) : share;
    }

    /** What the thief may carry off at most, with so much value in storage before he came. */
    public static double thiefMost(double value) {
        return Math.max(0, value) * THIEF;
    }

    /** The value he still takes himself: the share is of all there was, and what the thief has counts as taken. */
    public static double left(double inStorage, double thiefHas, double share) {
        double thief = Math.max(0, thiefHas), storage = Math.max(0, inStorage);
        return Math.max(0, Math.min(storage, share * (storage + thief) - thief));
    }

    /**
     * How many he takes of each kind: the same share of every kind as near as whole things allow, together never worth more
     * than {@code worth}. What the rounding leaves over goes to the kinds that were cut short most.
     *
     * @param there how many of each kind he may take
     * @param price what one of each kind is worth; a kind worth nothing stays
     */
    public static long[] amounts(long[] there, double[] price, double worth) {
        long[] take = new long[there.length];
        double all = 0;
        for (int i = 0; i < there.length; i++) if (price[i] > 0) all += Math.max(0, there[i]) * price[i];
        if (all <= 0 || worth <= 0) return take;
        double share = Math.min(1, worth / all), left = Math.min(worth, all);
        double[] cut = new double[there.length];
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < there.length; i++) {
            if (price[i] <= 0 || there[i] <= 0) continue;
            double exact = there[i] * share;
            take[i] = Math.min(there[i], (long) Math.floor(exact + EVEN));
            cut[i] = exact - take[i];
            left -= take[i] * price[i];
            order.add(i);
        }
        order.sort(Comparator.comparingDouble((Integer i) -> cut[i]).reversed());
        for (int i : order) {
            if (cut[i] <= EVEN || take[i] >= there[i] || price[i] > left + EVEN) continue;
            take[i]++;
            left -= price[i];
        }
        return take;
    }

    /** What so many of each kind are worth together. */
    public static double worth(long[] amounts, double[] price) {
        double sum = 0;
        for (int i = 0; i < amounts.length; i++) sum += amounts[i] * Math.max(0, price[i]);
        return sum;
    }

    /** What is left to take of a kind once the player's own are put aside. */
    public static long spare(long there, long kept) {
        return Math.max(0, there - Math.max(0, kept));
    }

    /** {@code amount} as whole stacks and a rest. */
    static int[] stacks(int amount, int most) {
        if (amount <= 0) return new int[0];
        int size = Math.max(1, most);
        int[] stacks = new int[(amount - 1) / size + 1];
        Arrays.fill(stacks, size);
        stacks[stacks.length - 1] = amount - size * (stacks.length - 1);
        return stacks;
    }
}
