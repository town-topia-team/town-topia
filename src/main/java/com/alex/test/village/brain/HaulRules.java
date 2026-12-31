package com.alex.test.village.brain;

import java.util.Set;

/**
 * What of the things a villager puts into storage is the day's haul, and what it only hands back (diary polish round 4,
 * docs/features/village-life/2026-12-28-diary-polish-review.md): a Bard's torches, empty buckets and bowls, an Enchanter's paper,
 * what a Cook took out and did not cook. One rule for the page, its title, its memories and the ribbons. Books keep every
 * {@code BANK} line; this only says which ones count. Plain Java, no Minecraft classes: items by their id, jobs by their name.
 */
public final class HaulRules {

    /** Nobody's day's work: light to work by, and what is left when a meal, a wash or a walk is over. */
    private static final Set<String> HANDED_BACK = Set.of("torch", "bucket", "bowl", "glass_bottle", "lead");
    private static final Set<String> FUEL = Set.of("coal", "charcoal", "stick");
    private static final Set<String> ENCHANTER_TAKES = Set.of("paper", "leather", "sugar_cane", "lapis_lazuli");
    /** What goes into its dishes. */
    private static final Set<String> COOK_TAKES = Set.of("wheat", "egg", "milk_bucket", "sugar", "cocoa_beans", "honey_bottle",
            "carrot", "potato", "beetroot", "pumpkin", "apple", "melon_slice", "sweet_berries", "gold_ingot", "gold_nugget",
            "red_mushroom", "brown_mushroom", "kelp", "beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon");
    private static final Set<String> SMITH_TAKES = Set.of("raw_iron", "raw_copper", "raw_gold", "leather", "feather", "string",
            "flint", "diamond", "cobblestone");
    /** Of a Builder's things only what it can have dug away: the rest may be blocks it fetched and did not need. */
    private static final Set<String> BUILDER_DIGS = Set.of("dirt", "coarse_dirt", "grass_block", "podzol", "rooted_dirt", "mud",
            "gravel", "sand", "red_sand", "clay_ball", "snowball");

    private HaulRules() {}

    /** Whether {@code item} counts as the haul of somebody with this job ({@code Profession.name()}; empty = not known). */
    public static boolean counts(String job, String item) {
        String id = item.startsWith("minecraft:") ? item.substring("minecraft:".length()) : item;
        // A Blacksmith makes buckets.
        if (HANDED_BACK.contains(id)) return id.equals("bucket") && job.equals("BLACKSMITH");
        return switch (job) {
            case "ENCHANTER" -> !ENCHANTER_TAKES.contains(id);
            case "COOK" -> !COOK_TAKES.contains(id) && !isFuel(id);
            case "BLACKSMITH" -> !SMITH_TAKES.contains(id) && !isFuel(id);
            case "BUILDER" -> BUILDER_DIGS.contains(id);
            default -> true;
        };
    }

    private static boolean isFuel(String id) {
        return FUEL.contains(id) || id.endsWith("_log") || id.endsWith("_wood") || id.endsWith("_planks");
    }

    /** The first job these lines name in a {@code TRADE} line, which has {@code before} columns in front of its kind; empty for none. */
    static String firstJob(Iterable<String> lines, int before) {
        for (String line : lines) {
            String[] part = line.split("\t");
            if (part.length > before + 1 && part[before].equals("TRADE")) return part[before + 1];
        }
        return "";
    }
}
