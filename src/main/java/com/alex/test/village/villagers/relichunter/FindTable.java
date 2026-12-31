package com.alex.test.village.villagers.relichunter;

/**
 * What one dug block turns up, on top of the block itself. One roll per
 * block; the rarest kind is checked first. Which item a kind becomes (which
 * seed, which ore, which sherd) is decided by the Minecraft side, except the
 * ore and seed splits, which are numbers and live here. Stone turns up the same kinds at
 * the same chances, with other items for the two seed kinds ({@link RelicFinds#item}).
 * Minecraft-free.
 */
public final class FindTable {

    private FindTable() {}

    /** A find, rarest last. NONE: only the block itself. */
    public enum Kind { NONE, SEED, RAW_ORE, SHERD, RARE_SEED, DISC, EMERALD, DIAMOND }

    /** Raw ores, 6 copper, 3 iron, 1 gold in 10. */
    public enum RawOre { COPPER, IRON, GOLD }

    /** Ordinary seeds, all equally likely. */
    public enum Seed { WHEAT, BEETROOT, MELON, PUMPKIN, CARROT, POTATO }

    /** Archaeology's own seeds, which vanilla only gives through the sniffer. */
    public enum RareSeed { TORCHFLOWER, PITCHER_POD }

    private static final Kind[] CHECK_ORDER = {
            Kind.DIAMOND, Kind.EMERALD, Kind.DISC, Kind.RARE_SEED, Kind.SHERD, Kind.RAW_ORE, Kind.SEED};

    /** The chance of {@code kind} for one block at this depth and level. */
    public static double chance(Kind kind, int depth, int level) {
        return switch (kind) {
            case DIAMOND -> RelicHunterBalance.rareValue(
                    RelicHunterBalance.DIAMOND_LOW, RelicHunterBalance.DIAMOND_HIGH, depth, level);
            case EMERALD -> RelicHunterBalance.rareValue(
                    RelicHunterBalance.EMERALD_LOW, RelicHunterBalance.EMERALD_HIGH, depth, level);
            case DISC -> RelicHunterBalance.rareValue(
                    RelicHunterBalance.DISC_LOW, RelicHunterBalance.DISC_HIGH, depth, level);
            case RARE_SEED -> RelicHunterBalance.rareValue(
                    RelicHunterBalance.RARE_SEED_LOW, RelicHunterBalance.RARE_SEED_HIGH, depth, level);
            case SHERD -> RelicHunterBalance.rareValue(
                    RelicHunterBalance.SHERD_LOW, RelicHunterBalance.SHERD_HIGH, depth, level);
            case RAW_ORE -> RelicHunterBalance.RAW_ORE;
            case SEED -> RelicHunterBalance.SEED;
            case NONE -> 0.0;
        };
    }

    /** The find for one block, from one random number {@code r} in [0, 1). */
    public static Kind roll(int depth, int level, double r) {
        double upTo = 0.0;
        for (Kind kind : CHECK_ORDER) {
            upTo += chance(kind, depth, level);
            if (r < upTo) return kind;
        }
        return Kind.NONE;
    }

    /** The find in a block that surely holds one: the kinds as likely beside each other as in any other block. */
    public static Kind sure(int depth, int level, double r) {
        double all = 0.0;
        for (Kind kind : CHECK_ORDER) all += chance(kind, depth, level);
        Kind kind = roll(depth, level, r * all);
        return kind == Kind.NONE ? Kind.SEED : kind;
    }

    /** Which raw ore, from {@code r} in [0, 1). */
    public static RawOre rawOre(double r) {
        if (r < 0.6) return RawOre.COPPER;
        if (r < 0.9) return RawOre.IRON;
        return RawOre.GOLD;
    }

    /** Which seed, from {@code r} in [0, 1). */
    public static Seed seed(double r) {
        Seed[] all = Seed.values();
        return all[Math.min(all.length - 1, (int) (r * all.length))];
    }

    /** Which rare seed, from {@code r} in [0, 1). */
    public static RareSeed rareSeed(double r) {
        return r < 0.5 ? RareSeed.TORCHFLOWER : RareSeed.PITCHER_POD;
    }
}
