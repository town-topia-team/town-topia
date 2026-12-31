package com.alex.test.village.raid.toller;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Whose ears ring after a blow of his: they cannot stop his next toll (docs/features/raids/2026-12-30-toller-hits-matter.plan.md, round 1).
 * One of these for each Toller, on the server only. No Minecraft in here, so it is tested.
 */
final class TollerRinging {

    /** What a blow did: nothing, or it costs them the toll to come, or the one that is on. */
    enum Costs { NOTHING, NEXT, THIS }

    private final Set<UUID> next = new HashSet<>();
    /** Whom the last toll was lost to. Kept until another begins: nobody loses two running. */
    private final Set<UUID> last = new HashSet<>();
    /** That toll has rung or was stopped. */
    private boolean over = true;

    /** {@code tollIsOn}: one is on that has not rung and could still be stopped. */
    Costs hit(UUID who, boolean tollIsOn) {
        if (last.contains(who) || next.contains(who)) return Costs.NOTHING;
        if (tollIsOn && !over) {
            last.add(who);
            return Costs.THIS;
        }
        next.add(who);
        return Costs.NEXT;
    }

    /** A toll begins. */
    void begins() {
        last.clear();
        last.addAll(next);
        next.clear();
        over = false;
    }

    /** It has rung or was stopped: whose ears are clear again. Empty when that was said already. */
    Set<UUID> ends() {
        if (over) return Set.of();
        over = true;
        return Set.copyOf(last);
    }

    /** Whether they cannot stop the toll that is on. */
    boolean loses(UUID who) {
        return !over && last.contains(who);
    }

    boolean rings(UUID who) {
        return next.contains(who) || loses(who);
    }

    /** All whose ears ring now. */
    Set<UUID> all() {
        if (next.isEmpty() && (over || last.isEmpty())) return Set.of();
        Set<UUID> all = new HashSet<>(next);
        if (!over) all.addAll(last);
        return all;
    }

    /** They died: a new body hears well. */
    void forget(UUID who) {
        next.remove(who);
        last.remove(who);
    }

    /** Another act, or he is done. */
    void clear() {
        next.clear();
        last.clear();
        over = true;
    }

    // For the save.

    Set<UUID> next() {
        return next;
    }

    Set<UUID> last() {
        return last;
    }

    boolean isOver() {
        return over;
    }

    void goOn(Set<UUID> next, Set<UUID> last, boolean over) {
        clear();
        this.next.addAll(next);
        this.last.addAll(last);
        this.over = over;
    }
}
