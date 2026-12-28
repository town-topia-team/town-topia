package com.alex.test.village.golem.copper;

/** How green a copper golem is. Saved and sent by number: never change the order. No Minecraft types, so it can be tested. */
public enum CopperAge {
    COPPER, EXPOSED, WEATHERED, OXIDIZED;

    /** Each step makes it this much slower. */
    private static final double SLOWER = 0.10;

    public double pace() {
        return 1 - SLOWER * ordinal();
    }

    /** Stiff joints: it now and then has to loosen one, and the Sculptor scrapes it by himself. */
    public boolean isStiff() {
        return ordinal() >= WEATHERED.ordinal();
    }

    /** The next greener one, or null: from there it freezes. */
    public CopperAge next() {
        return this == OXIDIZED ? null : values()[ordinal() + 1];
    }

    public CopperAge before() {
        return this == COPPER ? COPPER : values()[ordinal() - 1];
    }

    public static CopperAge byNumber(int number) {
        return values()[Math.max(0, Math.min(values().length - 1, number))];
    }
}
