package com.alex.test.village.letters;

import java.util.Map;
import java.util.Set;

/**
 * What the wishes look at, read from the village once per check. Buildings by token type name
 * ({@code ItemFrameTokenRegistry.TokenType}), workers by {@code Profession} name.
 */
public record VillageFacts(Set<String> buildings, Map<String, Integer> workers, int villagers, int children,
                           int penAnimals, int flowers, int raidsWon, boolean raidsOff, boolean birthsOff,
                           boolean freeBed) {

    VillageFacts withFreeBed(boolean free) {
        return new VillageFacts(buildings, workers, villagers, children, penAnimals, flowers, raidsWon, raidsOff, birthsOff, free);
    }
}
