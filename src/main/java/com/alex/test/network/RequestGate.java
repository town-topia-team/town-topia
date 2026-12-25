package com.alex.test.network;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * One request in flight per asker, and a short wait between the start of one and the start of the next. A request
 * that comes too soon is not answered at once: it waits as the asker's next one, and a newer one replaces it, so an
 * asker never has more than one answer being made and one waiting, however fast it sends. Times are server ticks.
 * Used on the server thread only.
 *
 * @param <K> who asks (a player's id)
 * @param <R> what is asked
 */
public final class RequestGate<K, R> {

    private final int cooldown;
    /** A request whose answer never came back is let go after this many ticks, so an asker is never stuck. */
    private final int giveUpAfter;
    private final Map<K, State<R>> askers = new HashMap<>();
    /** Numbers every started request, so a late answer can't end a newer one's turn. */
    private long turns;

    private static final class State<R> {
        boolean busy;
        long turn;
        long started = Long.MIN_VALUE / 2;
        @Nullable R waiting;
    }

    public RequestGate(int cooldown, int giveUpAfter) {
        this.cooldown = cooldown;
        this.giveUpAfter = giveUpAfter;
    }

    /** The request to start now (then marked in flight), or null when it waits for the one before it. */
    @Nullable
    public R offer(K asker, R request, long now) {
        State<R> state = askers.computeIfAbsent(asker, key -> new State<>());
        if (free(state, now)) return start(state, request, now);
        state.waiting = request;
        return null;
    }

    /** The number of the asker's latest started request (0 for none), to hand back to {@link #done}. */
    public long turn(K asker) {
        State<R> state = askers.get(asker);
        return state == null ? 0 : state.turn;
    }

    /** The answer to request {@code turn} is out. One for an older request (given up on) changes nothing. */
    public void done(K asker, long turn) {
        State<R> state = askers.get(asker);
        if (state == null || state.turn != turn) return;
        state.busy = false;
    }

    /** Waiting requests whose turn has come, each now marked in flight. Askers with nothing left are dropped. */
    public List<Map.Entry<K, R>> due(long now) {
        if (askers.isEmpty()) return List.of();
        List<Map.Entry<K, R>> due = new ArrayList<>();
        Iterator<Map.Entry<K, State<R>>> it = askers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<K, State<R>> entry = it.next();
            State<R> state = entry.getValue();
            if (state.waiting != null && free(state, now)) {
                due.add(Map.entry(entry.getKey(), start(state, state.waiting, now)));
            } else if (state.waiting == null && free(state, now)) {
                it.remove();
            }
        }
        return due;
    }

    public void forget(K asker) {
        askers.remove(asker);
    }

    public void clear() {
        askers.clear();
    }

    int size() {
        return askers.size();
    }

    private boolean free(State<R> state, long now) {
        long since = now - state.started;
        return since >= cooldown && (!state.busy || since >= giveUpAfter);
    }

    private R start(State<R> state, R request, long now) {
        state.busy = true;
        state.turn = ++turns;
        state.started = now;
        state.waiting = null;
        return request;
    }
}
