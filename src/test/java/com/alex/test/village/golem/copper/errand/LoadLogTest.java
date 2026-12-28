package com.alex.test.village.golem.copper.errand;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Two golems carry between chests and a villager; the server dies at a random moment, with every place saved at a moment of its own. */
class LoadLogTest {

    private static final int PLACES = 4, VILLAGER = 3;

    private static final class Place {
        final Map<String, Integer> has = new HashMap<>();
        final Map<UUID, long[]> marks = new HashMap<>();

        Place copy() {
            Place p = new Place();
            p.has.putAll(has);
            marks.forEach((k, v) -> p.marks.put(k, v.clone()));
            return p;
        }
    }

    private static final class Pretend implements LoadLog.World<String, Integer> {
        Place[] places = new Place[PLACES];
        LoadLog<String, Integer> log;
        final Set<Integer> away = new HashSet<>();
        int room = Integer.MAX_VALUE;

        @Override public State state(Integer p) { return away.contains(p) ? State.LATER : State.HERE; }
        @Override public long mark(Integer p, UUID g) { return places[p].marks.getOrDefault(g, new long[2])[0]; }
        @Override public int marked(Integer p, UUID g) { return (int) places[p].marks.getOrDefault(g, new long[2])[1]; }
        @Override public int take(Integer p, String s, int n, UUID g, long number) {
            int got = Math.min(n, places[p].has.getOrDefault(s, 0));
            places[p].has.merge(s, -got, Integer::sum);
            places[p].marks.put(g, new long[]{number, got});
            return got;
        }
        @Override public int put(Integer p, String s, int n, UUID g, long number) {
            int in = Math.min(n, room);
            places[p].has.merge(s, in, Integer::sum);
            places[p].marks.put(g, new long[]{number, in});
            return in;
        }
        @Override public void stow(String s, int n, Integer origin) { log.strand(s, n, origin); }
    }

    /** Written to the file and read again, as GolemLoads does it. */
    private static LoadLog<String, Integer> copy(LoadLog<String, Integer> log) {
        LoadLog<String, Integer> out = new LoadLog<>();
        out.last = log.last;
        log.golems.forEach((id, own) -> {
            if (own.base != null) out.had(id, own.base);
            own.steps.forEach(step -> out.did(id, step));
        });
        log.limbo.forEach(one -> out.did(one.golem(), one.step()));
        log.kept.forEach(out::owes);
        return out;
    }

    /** The world is saved, but without a place that was saved a moment before; the next time that one is in it. */
    private static void save(Pretend w, Place[] disk, boolean[] skipped, Random dice) {
        for (int p = 0; p < PLACES; p++) {
            skipped[p] = !skipped[p] && dice.nextInt(3) == 0;
            if (!skipped[p]) disk[p] = w.places[p].copy();
        }
    }

    private static int total(Pretend w, LoadLog<String, Integer> log, String thing) {
        int n = 0;
        for (Place p : w.places) n += p.has.getOrDefault(thing, 0);
        for (LoadLog.Own<String, Integer> own : log.golems.values()) if (own.now != null && own.now.thing().equals(thing)) n += own.now.count();
        for (LoadLog.Owed<String, Integer> one : log.owed) if (one.step().thing().equals(thing)) n += one.step().count();
        return n;
    }

    @Test
    void nothingIsLostOrDoubledWheneverTheServerDies() {
        for (int seed = 0; seed < 40_000; seed++) {
            Random dice = new Random(seed * 7919L);
            Pretend w = new Pretend();
            Place[] disk = new Place[PLACES];
            for (int i = 0; i < PLACES; i++) {
                w.places[i] = new Place();
                if (i != VILLAGER) { w.places[i].has.put("a", 100); w.places[i].has.put("b", 100); }
                disk[i] = w.places[i].copy();
            }
            LoadLog<String, Integer> log = new LoadLog<>();
            LoadLog<String, Integer> written = copy(log);
            UUID[] ids = {new UUID(0, 1), new UUID(0, 2)};
            long[] planned = new long[2];
            boolean[] skipped = new boolean[PLACES];
            int moments = dice.nextInt(60);
            for (int m = 0; m < moments; m++) {
                int g = dice.nextInt(2);
                LoadLog.Load<String, Integer> load = log.carried(ids[g]);
                if (planned[g] == 0) {
                    int place = dice.nextInt(load == null ? VILLAGER : PLACES);
                    planned[g] = log.plan(ids[g], load == null ? LoadLog.Kind.TAKE : place == VILLAGER ? LoadLog.Kind.GIVE : LoadLog.Kind.PUT,
                            place, load == null ? (dice.nextBoolean() ? "a" : "b") : load.thing(), load == null ? 1 + dice.nextInt(20) : load.count());
                    written = copy(log);                          // always before the deed
                } else if (dice.nextInt(5) == 0) {
                    log.cancel(ids[g]);
                    planned[g] = 0;
                } else {
                    LoadLog.Step<String, Integer> step = log.golems.get(ids[g]).steps.getLast();
                    int n = step.kind() == LoadLog.Kind.TAKE ? w.take(step.place(), step.thing(), step.count(), ids[g], step.number())
                            : w.put(step.place(), step.thing(), 1 + dice.nextInt(step.count()), ids[g], step.number());
                    log.done(ids[g], n);
                    planned[g] = 0;
                }
                if (dice.nextInt(4) == 0) { int p = dice.nextInt(PLACES); disk[p] = w.places[p].copy(); }     // that chunk is saved
                if (dice.nextInt(20) == 0) {
                    save(w, disk, skipped, dice);
                    log.worldSaved();
                    written = copy(log);
                }
            }
            for (int crash = 0; crash < 4; crash++) {                 // and again and again, right after the start
                Pretend back = new Pretend();
                for (int p = 0; p < PLACES; p++) back.places[p] = disk[p].copy();
                if (dice.nextBoolean()) back.away.add(VILLAGER);
                LoadLog<String, Integer> again = copy(written);
                back.log = again;
                again.replay(back);
                String at = "seed " + seed + " crash " + crash;
                if (back.away.isEmpty() && again.owed.isEmpty()) {     // else he has yet to say what he got
                    assertEquals(300, total(back, again, "a"), at);
                    assertEquals(300, total(back, again, "b"), at);
                }
                for (int saves = dice.nextInt(4); saves > 0; saves--) {
                    save(back, disk, skipped, dice);
                    again.worldSaved();
                    written = copy(again);
                }
                if (!back.away.isEmpty() && dice.nextBoolean()) continue;       // dies before he is back
                back.away.clear();
                again.cameBack(VILLAGER, back);
                assertEquals(300, total(back, again, "a"), at);
                assertEquals(300, total(back, again, "b"), at);
                assertEquals(0, again.owed.size());
                // What the start changed reached the disk only here and there.
                for (int p = 0; p < VILLAGER; p++) if (dice.nextBoolean()) disk[p] = back.places[p].copy();
            }
        }
    }

    @Test
    void aProperStopChangesNothing() {
        Pretend w = new Pretend();
        for (int i = 0; i < PLACES; i++) w.places[i] = new Place();
        w.places[0].has.put("a", 64);
        LoadLog<String, Integer> log = new LoadLog<>();
        UUID g = new UUID(0, 1);
        long n = log.plan(g, LoadLog.Kind.TAKE, 0, "a", 64);
        log.done(g, w.take(0, "a", 64, g, n));
        log.worldSaved();
        LoadLog<String, Integer> back = copy(log);
        back.replay(w);
        assertEquals(new LoadLog.Load<>("a", 64, 0), back.carried(g));
        n = back.plan(g, LoadLog.Kind.PUT, 1, "a", 64);
        back.done(g, w.put(1, "a", 64, g, n));
        assertNull(back.carried(g));
        back.worldSaved();
        back.worldSaved();
        assertEquals(List.of(), List.copyOf(back.golems.keySet()));
    }
}
