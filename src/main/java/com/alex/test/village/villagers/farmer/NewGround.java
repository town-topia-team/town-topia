package com.alex.test.village.villagers.farmer;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Ground beside or in a field that nobody has hoed yet: what goes on it, where the farmer starts, and when he fetches
 * seed for it. No Minecraft in here, so it can be tested.
 */
final class NewGround {
    private NewGround() {}

    /**
     * What a field grows most, by crop id: the crop for ground too far from any plant to have a neighbour. It used to
     * get whatever the farmer carried: carrots in the corner of a wheat field.
     */
    static Optional<String> mainCrop(Collection<String> grown) {
        Map<String, Integer> counts = new HashMap<>();
        for (String crop : grown) counts.merge(crop, 1, Integer::sum);
        return mainCrop(counts);
    }

    /** {@link #mainCrop(Collection)} when the plots are counted already. */
    static Optional<String> mainCrop(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .min(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey);
    }

    /** Beside the plants first, so a field grows outward from what the player planted; then the nearest. */
    static boolean startsBefore(boolean beside, double distance, boolean otherBeside, double otherDistance) {
        return beside != otherBeside ? beside : distance < otherDistance;
    }

    /**
     * The seed worth a walk to the storage: the one most spots wait for, among those he carries none of. With some
     * left in the pack the seed is not what stops him, and more of it would only be carried back.
     */
    static <S> Optional<S> seedToFetch(Map<S, Integer> spots, ToIntFunction<S> carried, Predicate<S> toBeHad) {
        S best = null;
        for (Map.Entry<S, Integer> entry : spots.entrySet()) {
            if (best != null && entry.getValue() <= spots.get(best)) continue;
            if (carried.applyAsInt(entry.getKey()) == 0 && toBeHad.test(entry.getKey())) best = entry.getKey();
        }
        return Optional.ofNullable(best);
    }

    /** How much of a stored seed may go into new ground: half when people eat it too, and at least one. */
    static int mayTake(int stored, boolean food) {
        return food ? (stored + 1) / 2 : stored;
    }
}
