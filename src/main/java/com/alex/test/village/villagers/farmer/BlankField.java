package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Comparator;

/**
 * The one crop for a hoed field in which nobody planted anything. It used to be whatever came first by name of what
 * the farmer carried, mostly beetroot. Game-independent, for plain JUnit tests.
 */
final class BlankField {
    private static final int FEWEST_SEEDS = 8;

    private BlankField() {}

    /**
     * @param ordered how many are waited for on the Stock tab, for a dish or as they are
     * @param food    whether villagers eat it or cook with it
     * @param has     how many the village has: stored, growing and planned
     * @param seeds   how many seeds can be had
     */
    record Crop(String id, int ordered, boolean food, int has, int seeds) {}

    /** {@code crops}: only those a working farmer may plant. Null when there is no seed at all. */
    @Nullable
    static String choose(Collection<Crop> crops, int plots) {
        int enough = Math.min(plots, Math.max(FEWEST_SEEDS, (plots + 1) / 2));
        return crops.stream().filter(crop -> crop.seeds() >= enough && crop.seeds() > 0)
                .min(Comparator.comparingInt((Crop crop) -> -crop.ordered())
                        .thenComparing(crop -> !crop.food())
                        .thenComparingInt(Crop::has)
                        .thenComparing(Crop::id))
                .or(() -> crops.stream().filter(crop -> crop.seeds() > 0)
                        .min(Comparator.comparingInt((Crop crop) -> -crop.seeds()).thenComparing(Crop::id)))
                .map(Crop::id).orElse(null);
    }
}
