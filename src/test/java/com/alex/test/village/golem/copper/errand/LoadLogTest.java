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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two golems carry between chests and a villager, both ways; the server dies at a random moment, with every place saved at a moment of its own. */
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
        @Override public boolean isSomebody(Integer p) { return p == VILLAGER; }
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
        log.kept.forEach(one -> out.owes(new LoadLog.Owed<>(one.golem(), one.step(), one.held())));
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
        for (LoadLog.Owed<String, Integer> one : log.owed) if (one.step().kind() != LoadLog.Kind.TAKE && one.step().thing().equals(thing)) n += one.step().count();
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
                    int place = dice.nextInt(PLACES), count = load == null ? 1 + dice.nextInt(20) : load.count();
                    String thing = load != null ? load.thing() : dice.nextBoolean() ? "a" : "b";
                    if (load == null && place == VILLAGER) {
                        // As in the game: only what it sees in his pack, and one golem at a time.
                        count = Math.min(count, w.places[VILLAGER].has.getOrDefault(thing, 0));
                        LoadLog.Step<String, Integer> other = log.planned(ids[1 - g]);
                        if (count == 0 || other != null && other.kind() == LoadLog.Kind.TAKE && other.place() == VILLAGER) continue;
                    }
                    planned[g] = log.plan(ids[g], load == null ? LoadLog.Kind.TAKE : place == VILLAGER ? LoadLog.Kind.GIVE : LoadLog.Kind.PUT, place, thing, count);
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

    /** Some moments of a day: the worker gathers, two golems carry; answers what is on the disk of the log at the end. {@code field}: what still grows, saved at once. */
    private static LoadLog<String, Integer> play(Pretend w, LoadLog<String, Integer> log, LoadLog<String, Integer> written, UUID[] ids, int[] field, Place[] disk, boolean[] skipped, int moments, Random dice) {
        String[] things = {"a", "b"};
        long[] planned = new long[ids.length];
        for (int m = 0; m < moments; m++) {
            boolean here = !w.away.contains(VILLAGER);
            if (here && dice.nextInt(3) == 0) {
                int kind = dice.nextInt(2), some = Math.min(1 + dice.nextInt(20), field[kind]);
                field[kind] -= some;
                w.places[VILLAGER].has.merge(things[kind], some, Integer::sum);
            }
            int g = dice.nextInt(ids.length);
            LoadLog.Load<String, Integer> load = log.carried(ids[g]);
            if (planned[g] == 0) {
                int place = here && dice.nextInt(3) == 0 ? VILLAGER : dice.nextInt(VILLAGER);
                String thing = load == null ? things[dice.nextInt(2)] : load.thing();
                int count = load == null ? Math.min(1 + dice.nextInt(20), w.places[place].has.getOrDefault(thing, 0)) : load.count();
                boolean busy = false;
                for (UUID other : ids) busy |= log.planned(other) != null && log.planned(other).kind() == LoadLog.Kind.TAKE && log.planned(other).place() == place;
                if (count == 0 || load == null && busy) continue;
                planned[g] = log.plan(ids[g], load == null ? LoadLog.Kind.TAKE : place == VILLAGER ? LoadLog.Kind.GIVE : LoadLog.Kind.PUT, place, thing, count);
                written = copy(log);
            } else if (dice.nextInt(6) == 0) {
                log.cancel(ids[g]);
                planned[g] = 0;
            } else {
                LoadLog.Step<String, Integer> step = log.planned(ids[g]);
                int n = step.kind() == LoadLog.Kind.TAKE ? w.take(step.place(), step.thing(), step.count(), ids[g], step.number())
                        : w.put(step.place(), step.thing(), dice.nextInt(3) == 0 ? 1 + dice.nextInt(step.count()) : step.count(), ids[g], step.number());
                log.done(ids[g], n);
                planned[g] = 0;
                if (step.kind() == LoadLog.Kind.TAKE && step.place() == VILLAGER) written = copy(log);         // GolemLoads.receive
            }
            if (dice.nextInt(4) == 0) { int p = dice.nextInt(VILLAGER); disk[p] = w.places[p].copy(); }      // blocks: every few seconds
            if (dice.nextInt(20) == 0) {
                save(w, disk, skipped, dice);
                log.worldSaved();
                written = copy(log);
            }
        }
        return written;
    }

    /** Blocks reach the disk soon, he only with the world: what a golem took from him is the only one there is, whatever his saved pack says. */
    @Test
    void whatAGolemTookFromAWorkerIsNeitherLostNorThereTwice() {
        int old = 0, looked = 0;
        for (int seed = 0; seed < 60_000; seed++) {
            Random dice = new Random(seed * 104729L);
            Pretend w = new Pretend();
            Place[] disk = new Place[PLACES];
            for (int i = 0; i < PLACES; i++) {
                w.places[i] = new Place();
                if (i != VILLAGER) for (String thing : List.of("a", "b")) w.places[i].has.put(thing, 100);
                disk[i] = w.places[i].copy();
            }
            int[] field = {100, 100}, before = {400, 400};
            UUID[] ids = {new UUID(0, 1), new UUID(0, 2)};
            boolean[] skipped = new boolean[PLACES];
            LoadLog<String, Integer> log = new LoadLog<>(), written = play(w, log, copy(log), ids, field, disk, skipped, dice.nextInt(40), dice);
            Place his = w.places[VILLAGER];
            for (int crash = 0; crash < 5; crash++) {
                Pretend back = new Pretend();
                for (int p = 0; p < PLACES; p++) back.places[p] = disk[p].copy();
                if (dice.nextInt(3) > 0) back.away.add(VILLAGER);
                LoadLog<String, Integer> again = copy(written);
                back.log = again;
                // One who is in the world already when the server starts was asked as he came in, before the log is gone through.
                if (back.away.isEmpty()) again.cameBack(VILLAGER, back);
                again.replay(back);
                // The golems go on, whether he is back or not.
                written = play(back, again, written, ids, field, disk, skipped, dice.nextInt(12), dice);
                if (!back.away.isEmpty() && dice.nextInt(3) == 0) continue;       // dies before he is back
                back.away.clear();
                again.cameBack(VILLAGER, back);
                String at = "seed " + seed + " crash " + crash;
                assertEquals(0, again.owed.size(), at);
                for (int kind = 0; kind < 2; kind++) {
                    String thing = kind == 0 ? "a" : "b";
                    int now = total(back, again, thing) + field[kind];
                    assertTrue(now <= before[kind], at + ": there twice, " + now + " of " + before[kind]);
                    // What he had gathered since he was saved and still had on him is gone, as it is without any golem.
                    assertTrue(before[kind] - now <= his.has.getOrDefault(thing, 0), at + ": lost, " + now + " of " + before[kind]);
                    if (now < before[kind]) old++;
                    before[kind] = now;
                    looked++;
                }
                written = play(back, again, written, ids, field, disk, skipped, dice.nextInt(12), dice);
                his = back.places[VILLAGER];
            }
        }
        assertTrue(looked > 200_000 && old > 3_000, looked + " looked at, " + old + " with an old pack");
    }

    /** The plain case: 20 on him when he is saved, 20 more from the field, all 40 taken; then the server dies before his next save. */
    @Test
    void aGolemKeepsWhatIsMissingInHisOldPack() {
        for (boolean here : new boolean[] {true, false}) {
            Pretend w = new Pretend();
            for (int i = 0; i < PLACES; i++) w.places[i] = new Place();
            w.places[VILLAGER].has.put("a", 20);
            LoadLog<String, Integer> log = new LoadLog<>();
            w.log = log;
            UUID g = new UUID(0, 1);
            log.plan(g, LoadLog.Kind.TAKE, VILLAGER, "a", 40);
            log.done(g, 40);
            log.plan(g, LoadLog.Kind.PUT, 0, "a", 40);
            LoadLog<String, Integer> back = copy(log);
            w.log = back;
            if (!here) w.away.add(VILLAGER);
            back.replay(w);
            w.away.clear();
            back.cameBack(VILLAGER, w);
            assertEquals(40, back.carried(g).count());
            assertEquals(0, w.places[VILLAGER].has.get("a"));
        }
    }

    /** Somebody is in the world before the log is gone through: what did not fit in his pack is not forgotten by that. */
    @Test
    void whatWasFoundBeforeTheLogIsGoneThroughStays() {
        Pretend w = new Pretend();
        for (int i = 0; i < PLACES; i++) w.places[i] = new Place();
        LoadLog<String, Integer> log = new LoadLog<>();
        w.log = log;
        w.room = 5;
        log.owes(new LoadLog.Owed<>(new UUID(0, 1), new LoadLog.Step<>(1, LoadLog.Kind.GIVE, VILLAGER, "a", 20, true)));
        log.cameBack(VILLAGER, w);
        log.replay(w);
        assertEquals(20, total(w, log, "a"));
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
