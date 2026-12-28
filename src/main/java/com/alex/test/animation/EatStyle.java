package com.alex.test.animation;

import java.util.Set;

/**
 * How a food is eaten: which clip of tools/everyday, and when its bites land. Every way takes the {@value #TICKS} ticks a
 * meal always took, so hunger and joy keep their time. The server plays the sound on the bites, the client the clip and the
 * food along its path; both read this table, whose numbers are the clips' own (their class comments in tools/everyday/clips).
 *
 * <p>Kept free of Minecraft types so it can be unit tested.
 */
public enum EatStyle {
    /** Three bites, crumbs wiped off: bread, roots, fruit, and any food nothing better is known of. */
    BITE("eat_bite", false, 36, 62, 87, 108),
    /** Held in both fists and torn off: cooked meat and fish. */
    GNAW("eat_gnaw", false, 28, 56, 82, 106),
    /** Drunk out of the bowl with both hands. */
    BOWL("eat_bowl", true, 51, 57, 62, 90, 95),
    /** Picked at in small bites, the last one tossed in. */
    NIBBLE("eat_nibble", false, 28, 44, 59, 80, 94, 118),
    /** From the bottle, head back. */
    DRINK("eat_drink", true, 43, 50, 57, 64, 90, 96),
    /** Eyes shut: sweet and golden things. */
    SAVOUR("eat_savour", false, 44, 77, 102),
    /** Nose pinched, down with it: raw and spoiled. */
    YUCK("eat_yuck", false, 68, 99);

    /** A clip's length (7.05 s). */
    public static final int TICKS = 141;

    public final String clip;
    /** Swallowed, not chewed: a drinking sound and no crumbs. */
    public final boolean drinks;
    private final int[] bites;

    EatStyle(String clip, boolean drinks, int... bites) {
        this.clip = clip;
        this.drinks = drinks;
        this.bites = bites;
    }

    /** Whether a bite or swallow lands on this tick of the clip. */
    public boolean bitesAt(int clipTick) {
        for (int bite : bites) if (bite == clipTick) return true;
        return false;
    }

    /** The clip ticks of the bites, in order. */
    public int[] bites() {
        return bites.clone();
    }

    private static final Set<String> GNAWED = Set.of("cooked_beef", "cooked_porkchop", "cooked_chicken", "cooked_mutton",
            "cooked_rabbit", "cooked_cod", "cooked_salmon");
    private static final Set<String> NIBBLED = Set.of("sweet_berries", "glow_berries", "cookie", "dried_kelp", "chorus_fruit");
    private static final Set<String> SAVOURED = Set.of("pumpkin_pie", "cake", "golden_apple", "enchanted_golden_apple");

    /**
     * How this food is eaten.
     *
     * @param item      its registry path
     * @param bottled   it is drunk, or leaves a bottle
     * @param bowled    it leaves a bowl
     * @param nasty     raw meat or fish, or spoiled
     * @param delicious a luxury the mod has no way of its own for (another mod's)
     */
    public static EatStyle of(String item, boolean bottled, boolean bowled, boolean nasty, boolean delicious) {
        if (bottled) return DRINK;
        if (bowled) return BOWL;
        if (nasty) return YUCK;
        if (GNAWED.contains(item)) return GNAW;
        if (NIBBLED.contains(item)) return NIBBLE;
        if (SAVOURED.contains(item)) return SAVOUR;
        if (item.startsWith("cooked_") || item.startsWith("roast")) return GNAW;
        if (item.endsWith("berries") || item.endsWith("berry") || item.endsWith("cookie")) return NIBBLE;
        return delicious ? SAVOUR : BITE;
    }
}
