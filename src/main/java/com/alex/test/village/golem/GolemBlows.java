package com.alex.test.village.golem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

/**
 * Its moves as a shuffled pile: each comes once before any comes again, so all are equally common and never the same
 * twice in a row on purpose. One that does not fit now stays in the pile for later. No Minecraft types.
 */
final class GolemBlows {

    private final List<GolemBlow> pile = new ArrayList<>();
    private final IntUnaryOperator random;
    private final Predicate<GolemBlow> knows;

    /** {@code random}: a number from 0 up to, not with, the one given. */
    GolemBlows(IntUnaryOperator random) {
        this(random, blow -> true);
    }

    /** {@code knows}: the moves it has at all; the others never lie in the pile. */
    GolemBlows(IntUnaryOperator random, Predicate<GolemBlow> knows) {
        this.random = random;
        this.knows = knows;
    }

    /** Takes the first that fits; the swing always does. */
    GolemBlow draw(Predicate<GolemBlow> fits) {
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < pile.size(); i++) if (pile.get(i) == GolemBlow.SWING || fits.test(pile.get(i))) return pile.remove(i);
            shuffle();
        }
        return GolemBlow.SWING;
    }

    /** Whether this one may be used now; it is taken off the pile only then. */
    boolean take(GolemBlow blow) {
        if (pile.isEmpty()) shuffle();
        return pile.remove(blow);
    }

    boolean has(GolemBlow blow) {
        if (pile.isEmpty()) shuffle();
        return pile.contains(blow);
    }

    /** For trying one out: this is the next, whatever was left. */
    void only(GolemBlow blow) {
        pile.clear();
        pile.add(blow);
    }

    private void shuffle() {
        pile.clear();
        for (GolemBlow blow : GolemBlow.values()) if (knows.test(blow)) pile.add(blow);
        for (int i = pile.size() - 1; i > 0; i--) java.util.Collections.swap(pile, i, random.applyAsInt(i + 1));
    }
}
