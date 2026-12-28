package com.alex.test.village.golem.copper;

/**
 * The greening of one copper golem: how green it is, how long until the next step, whether honeycomb keeps it as it is, and
 * whether it has frozen. Counted in ticks it lived through, so nothing happens to one that is far away. No Minecraft types.
 */
public final class CopperPatina {

    /** One step: about ten village days, a tenth more or less by chance, so that two never freeze together. */
    public static final int STEP_TICKS = 240_000;
    private static final double SPREAD = 0.1;

    public enum Change { NONE, GREENER, FROZE }

    private CopperAge age = CopperAge.COPPER;
    private int left;
    private boolean waxed, frozen;

    /** @param chance 0 to 1 */
    public CopperPatina(double chance) {
        left = step(chance);
    }

    private static int step(double chance) {
        return (int) Math.round(STEP_TICKS * (1 - SPREAD + 2 * SPREAD * chance));
    }

    public CopperAge age() { return age; }
    public boolean waxed() { return waxed; }
    public boolean frozen() { return frozen; }
    public int left() { return left; }

    /** Some more ticks have gone by. */
    public Change pass(int ticks, double chance) {
        if (waxed || frozen) return Change.NONE;
        left -= ticks;
        if (left > 0) return Change.NONE;
        left = step(chance);
        CopperAge next = age.next();
        if (next == null) {
            frozen = true;
            return Change.FROZE;
        }
        age = next;
        return Change.GREENER;
    }

    /** One layer comes off: the wax first, as on Minecraft's copper, else a step of green, and a frozen one can move again. False when it is clean. */
    public boolean scrape(double chance) {
        if (waxed) {
            waxed = false;
            left = step(chance);
            return true;
        }
        if (age == CopperAge.COPPER && !frozen) return false;
        frozen = false;
        age = age.before();
        left = step(chance);
        return true;
    }

    /** Honeycomb: it stays as it is now. False when it had some. */
    public boolean wax() {
        if (waxed) return false;
        return waxed = true;
    }

    /** As new; the Sculptor's whole job of scraping, the wax a player put on stays his affair. */
    public void clean(double chance) {
        frozen = false;
        age = CopperAge.COPPER;
        left = step(chance);
    }

    public void load(int number, int ticksLeft, boolean isWaxed, boolean isFrozen) {
        age = CopperAge.byNumber(number);
        left = Math.max(1, Math.min((int) (STEP_TICKS * (1 + SPREAD)), ticksLeft));
        waxed = isWaxed;
        frozen = isFrozen;
    }
}
