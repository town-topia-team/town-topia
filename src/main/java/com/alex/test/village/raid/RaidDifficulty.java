package com.alex.test.village.raid;

/**
 * How hard a village's raids are, set at the Mayor (Settings > Village rules > Raids page). Hard and
 * Very hard make each raid bigger, from the very first one, up to the server's cap
 * ({@code Config.hardRaidMaxPoints}); a raid is never made smaller by it.
 */
public enum RaidDifficulty {
    NORMAL("Normal", 1.0),
    HARD("Hard", 1.5),
    VERY_HARD("Very hard", 2.0);

    public static final RaidDifficulty DEFAULT = NORMAL;

    private final String label;
    private final double scale;

    RaidDifficulty(String label, double scale) {
        this.label = label;
        this.scale = scale;
    }

    public String label() { return label; }

    /** How many times bigger a raid is: 1.5 is half as big again. */
    public double scale() { return scale; }

    public boolean isHard() { return this != NORMAL; }

    public RaidDifficulty next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public RaidDifficulty previous() {
        return values()[(ordinal() + values().length - 1) % values().length];
    }

    public static RaidDifficulty byIndex(int index) {
        RaidDifficulty[] values = values();
        return index >= 0 && index < values.length ? values[index] : DEFAULT;
    }

    /** Reads a saved name; anything unknown (an older save) is the default. */
    public static RaidDifficulty byName(String name) {
        for (RaidDifficulty value : values()) {
            if (value.name().equals(name)) return value;
        }
        return DEFAULT;
    }
}
