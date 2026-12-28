package com.alex.test.village.villagers.blacksmith;

import java.util.function.IntPredicate;

/**
 * What a piece takes out of the smith's pack, worked out before anything is taken: all of it or nothing.
 *
 * <p>He used to pay one material after the other, so a piece whose last one was missing cost him the others;
 * and one odd plank paid a whole handle. Slots and counts only, no Minecraft types.
 */
public final class ForgeBill {

    private final int[] left;
    private final int[] taken;

    /** @param counts how many things lie in each pack slot */
    public ForgeBill(int[] counts) {
        left = counts.clone();
        taken = new int[counts.length];
    }

    /** Puts {@code amount} of what lies in the slots {@code which} says on the bill; nothing when there is less. */
    public boolean take(IntPredicate which, int amount) {
        if (count(which) < amount) return false;
        int open = amount;
        for (int i = 0; i < left.length && open > 0; i++) {
            if (!which.test(i)) continue;
            int n = Math.min(open, left[i]);
            left[i] -= n;
            taken[i] += n;
            open -= n;
        }
        return true;
    }

    /** Puts {@code handles} on the bill: a log each while there are logs, else two planks of any wood. */
    public boolean handles(IntPredicate log, IntPredicate plank, int handles) {
        int logs = Math.min(handles, count(log));
        int planks = 2 * (handles - logs);
        return count(plank) >= planks && take(log, logs) && take(plank, planks);
    }

    /** What to take from each slot. */
    public int[] taken() {
        return taken.clone();
    }

    private int count(IntPredicate which) {
        int total = 0;
        for (int i = 0; i < left.length; i++) if (which.test(i)) total += left[i];
        return total;
    }
}
