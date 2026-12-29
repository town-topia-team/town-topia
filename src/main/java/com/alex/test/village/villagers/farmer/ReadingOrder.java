package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The fields that wait to be read, and whose turn it is. Those with new ground take every second turn, so neither a
 * village that is always being built in nor a busy farmer keeps the others waiting. No Minecraft in here.
 */
final class ReadingOrder<F> {
    private final Set<F> first = new LinkedHashSet<>();
    private final Set<F> again = new LinkedHashSet<>();
    private boolean firstHadItsTurn;

    /** New, or its ground is not what it was: it does not have to rest since it was read last. */
    void first(F field) {
        first.add(field);
    }

    /** Something in it changed. */
    void again(F field) {
        again.add(field);
    }

    boolean waits(F field) {
        return first.contains(field) || again.contains(field);
    }

    boolean isEmpty() {
        return first.isEmpty() && again.isEmpty();
    }

    /** Takes a field off the list: it is being read. */
    void done(F field) {
        first.remove(field);
        again.remove(field);
    }

    /** @param rested whether it is long enough ago that this field was read last */
    @Nullable
    F next(Predicate<F> rested) {
        F next = firstHadItsTurn || first.isEmpty() ? nextAgain(rested) : null;
        firstHadItsTurn = next == null && !first.isEmpty();
        if (firstHadItsTurn) next = first.iterator().next();
        if (next != null) done(next);
        return next;
    }

    @Nullable
    private F nextAgain(Predicate<F> rested) {
        for (F field : again) if (rested.test(field)) return field;
        return null;
    }

    void keepOnly(Set<F> fields) {
        first.retainAll(fields);
        again.retainAll(fields);
    }

    void clear() {
        first.clear();
        again.clear();
    }
}
