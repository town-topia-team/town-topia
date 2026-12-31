package com.alex.test.village.golem.copper.errand;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What every copper golem carries, as a log written before the deed. Chests, villagers and the world reach the disk at
 * different moments, so after a crash nothing can be told from counting. Every step therefore has a number and is written
 * down when the golem's hands set out ({@link #plan}); the place keeps the number of the last step done to it in the same
 * save as its things ({@link World#mark}). After a crash {@link #replay} goes through the steps: a number the place knows
 * was done; one it does not know is done again if it had been finished, and never happened if it was only planned.
 *
 * <p>Blocks are saved every ten seconds or so, villagers only with the whole world. What a golem took from one may so be missing in his saved pack:
 * he had gathered it since. The field it came from is saved without it, and the golem has the only one there is: it keeps all of it.
 *
 * <p>No Minecraft types: {@code S} is a kind of thing (without a count), {@code P} a place. Tested with a crash at every moment.
 */
public final class LoadLog<S, P> {

    public enum Kind { TAKE, PUT, GIVE }

    /** @param count how many; for one not {@code done} how many were meant */
    public record Step<S, P>(long number, Kind kind, P place, S thing, int count, boolean done) {}

    /** @param origin where it was taken from */
    public record Load<S, P>(S thing, int count, P origin) {}

    /** The world as it was saved. */
    public interface World<S, P> {
        enum State { HERE, GONE, LATER }

        /** LATER: a villager who is not in the world yet. */
        State state(P place);
        /** The last step of this golem the place knows of, 0 for none; and how many went over in it. */
        long mark(P place, UUID golem);
        int marked(P place, UUID golem);
        /** Both do it and leave the mark; they answer how many it really was. */
        int take(P place, S thing, int count, UUID golem, long number);
        int put(P place, S thing, int count, UUID golem, long number);
        /** Things with no golem to carry them: into any storage. */
        void stow(S thing, int count, P origin);
        /** A villager: saved later than what he gathers is gone from the world. */
        boolean isSomebody(P place);
    }

    /** What it had two world saves ago ({@link #worldSaved}), and the steps since. */
    static final class Own<S, P> {
        @Nullable Load<S, P> base, now;
        final List<Step<S, P>> steps = new ArrayList<>();
    }

    /**
     * Given to or taken from somebody who was not back yet when the log was gone through.
     *
     * @param held so many of them nobody has until he is back
     */
    public record Owed<S, P>(UUID golem, Step<S, P> step, int held) {
        /** What had been taken from him the golem has. */
        public Owed(UUID golem, Step<S, P> step) {
            this(golem, step, step.kind() == Kind.TAKE && step.done() ? 0 : step.count());
        }
    }

    final Map<UUID, Own<S, P>> golems = new LinkedHashMap<>();
    final List<Owed<S, P>> owed = new ArrayList<>();
    /** For the file: the steps behind what is {@link #owed} since this start; and what was owed already when the world was last saved. */
    final List<Owed<S, P>> limbo = new ArrayList<>(), kept = new ArrayList<>();
    long last;

    /** How things stood at the last world save. */
    private record Snapshot<S, P>(Map<UUID, Load<S, P>> had, Set<Long> done, List<Owed<S, P>> owed) {}
    @Nullable private Snapshot<S, P> lately;

    @Nullable
    public Load<S, P> carried(UUID golem) {
        Own<S, P> own = golems.get(golem);
        return own == null ? null : own.now;
    }

    /** Its hands set out. Write the log now; the deed itself follows a few ticks later, or {@link #cancel}. */
    public long plan(UUID golem, Kind kind, P place, S thing, int count) {
        cancel(golem);
        golems.computeIfAbsent(golem, g -> new Own<>()).steps.add(new Step<>(++last, kind, place, thing, count, false));
        return last;
    }

    /** It did not come to it. */
    public void cancel(UUID golem) {
        Own<S, P> own = golems.get(golem);
        if (own == null) return;
        own.steps.removeIf(step -> !step.done());
        forgetIdle(golem, own);
    }

    /** The planned step was done with that many; the place has its mark already. */
    public void done(UUID golem, int count) {
        Own<S, P> own = golems.get(golem);
        if (own == null || own.steps.isEmpty() || own.steps.getLast().done()) throw new IllegalStateException("nothing planned");
        Step<S, P> step = own.steps.removeLast();
        if (count > 0) {
            Step<S, P> did = new Step<>(step.number(), step.kind(), step.place(), step.thing(), count, true);
            own.steps.add(did);
            own.now = after(own.now, did, count);
        }
        forgetIdle(golem, own);
    }

    @Nullable
    private static <S, P> Load<S, P> after(@Nullable Load<S, P> held, Step<S, P> step, int count) {
        int had = held == null ? 0 : held.count();
        int has = step.kind() == Kind.TAKE ? had + count : had - count;
        if (has <= 0) return null;
        return had == 0 ? new Load<>(step.thing(), has, step.place()) : new Load<>(held.thing(), has, held.origin());
    }

    private void forgetIdle(UUID golem, Own<S, P> own) {
        if (own.steps.isEmpty() && own.base == null && own.now == null) golems.remove(golem);
    }

    /** What its hands have set out for. */
    @Nullable
    public Step<S, P> planned(UUID golem) {
        Own<S, P> own = golems.get(golem);
        return own == null || own.steps.isEmpty() || own.steps.getLast().done() ? null : own.steps.getLast();
    }

    /** Who carries something the log on the disk knows of too (not yet so: {@link #strand}). */
    public List<UUID> settledLoads() {
        List<UUID> out = new ArrayList<>();
        golems.forEach((golem, own) -> { if (own.now != null && (own.base != null || !own.steps.isEmpty())) out.add(golem); });
        return out;
    }

    /**
     * Things without a golem, found while a crash was put right. The old steps still lead to them, so they are written down, and may be
     * brought away, only once the world has been saved ({@link #settledLoads}); before that a second crash would find them twice.
     */
    public void strand(S thing, int count, P origin) {
        Own<S, P> own = new Own<>();
        own.now = new Load<>(thing, count, origin);
        golems.put(UUID.randomUUID(), own);
    }

    public List<Owed<S, P>> owed() { return owed; }

    /** Read from the file; then {@link #replay}. */
    void had(UUID golem, Load<S, P> load) {
        Own<S, P> own = golems.computeIfAbsent(golem, g -> new Own<>());
        own.base = own.now = load;
    }

    void owes(Owed<S, P> one) {
        owed.add(one);
        kept.add(one);
    }

    void did(UUID golem, Step<S, P> step) {
        golems.computeIfAbsent(golem, g -> new Own<>()).steps.add(step);
    }

    /**
     * The world has been saved, but Minecraft leaves out chunks it saved a moment before. So only what was done by the save before this one is
     * surely on the disk, and is let go of now. Answers up to which number no mark is needed any more.
     */
    public long worldSaved() {
        if (lately != null) {
            for (UUID golem : List.copyOf(golems.keySet())) {
                Own<S, P> own = golems.get(golem);
                own.steps.removeIf(step -> lately.done().contains(step.number()));
                if (lately.had().containsKey(golem)) own.base = lately.had().get(golem);
                forgetIdle(golem, own);
            }
            // Those who have not come back yet are still to be asked, with the old steps gone.
            limbo.clear();
            kept.clear();
            kept.addAll(lately.owed());
        }
        Map<UUID, Load<S, P>> had = new HashMap<>();
        Set<Long> done = new HashSet<>();
        golems.forEach((golem, own) -> {
            had.put(golem, own.now);
            for (Step<S, P> step : own.steps) if (step.done()) done.add(step.number());
        });
        lately = new Snapshot<>(had, done, new ArrayList<>(owed));
        long needed = last + 1;
        for (Own<S, P> own : golems.values()) for (Step<S, P> step : own.steps) needed = Math.min(needed, step.number());
        for (List<Owed<S, P>> list : List.of(owed, kept, limbo)) for (Owed<S, P> one : list) needed = Math.min(needed, one.step().number());
        return needed - 1;
    }

    /** Once, at the start. After a proper stop there is nothing in it to do. The steps stay until the world was saved twice, so a second crash is no different. */
    public void replay(World<S, P> world) {
        // In the order it happened, all golems together: one may have taken what another had just put there.
        List<Owed<S, P>> all = new ArrayList<>();
        golems.forEach((golem, own) -> {
            for (Step<S, P> step : own.steps) all.add(new Owed<>(golem, step));
            // Neither: found a moment ago, for somebody who was in the world before this ({@link #strand}).
            if (own.steps.isEmpty() && own.base == null) return;
            own.steps.clear();
            own.now = own.base;
        });
        all.sort(java.util.Comparator.comparingLong(one -> one.step().number()));
        for (Owed<S, P> one : all) redo(one.golem(), golems.get(one.golem()), one.step(), world);
        for (UUID golem : List.copyOf(golems.keySet())) forgetIdle(golem, golems.get(golem));
    }

    private void redo(UUID golem, Own<S, P> own, Step<S, P> step, World<S, P> world) {
        World.State state = world.state(step.place());
        boolean known = state == World.State.HERE && world.mark(step.place(), golem) >= step.number();
        boolean fromSomebody = step.kind() == Kind.TAKE && world.isSomebody(step.place());
        int count = known ? went(step, golem, world) : step.done() ? step.count() : 0;
        if (step.kind() != Kind.TAKE) count = Math.min(count, own.now == null ? 0 : own.now.count());
        if (state == World.State.LATER && step.kind() == Kind.TAKE) {
            // The golem has it, if its hands had done it. Whether it is still in his pack as well he will tell when he is back.
            owed.add(new Owed<>(golem, step));
            limbo.add(new Owed<>(golem, step));
            if (step.done()) own.now = after(cleared(own, step, world), step, step.count());
            return;
        }
        if (state == World.State.LATER) {
            // In his pack or not: he will tell when he is back. Until then nobody else has it.
            int meant = Math.min(step.count(), own.now == null ? 0 : own.now.count());
            if (meant <= 0) return;
            owed.add(new Owed<>(golem, new Step<>(step.number(), step.kind(), step.place(), step.thing(), meant, step.done())));
            own.now = after(own.now, step, meant);
            limbo.add(new Owed<>(golem, step));
            return;
        }
        if (!step.done() && !known) return;
        if (!known && state == World.State.HERE) {
            int went = step.kind() == Kind.TAKE ? world.take(step.place(), step.thing(), count, golem, step.number())
                    : world.put(step.place(), step.thing(), count, golem, step.number());
            if (!fromSomebody) count = went;
        }
        if (step.kind() == Kind.TAKE) own.now = cleared(own, step, world);
        if (count <= 0) return;
        own.steps.add(new Step<>(step.number(), step.kind(), step.place(), step.thing(), count, true));
        own.now = after(own.now, step, count);
    }

    /**
     * How many went over in a step the place knows of. Its mark tells of the last one there only; done again it can be fewer than were meant.
     * What was taken from somebody the golem has, however little of it was in his saved pack.
     */
    private static <S, P> int went(Step<S, P> step, UUID golem, World<S, P> world) {
        if (step.done() && step.kind() == Kind.TAKE && world.isSomebody(step.place())) return step.count();
        if (world.mark(step.place(), golem) == step.number()) return world.marked(step.place(), golem);
        return step.done() ? step.count() : 0;
    }

    /** Its hands for another thing: it could not get rid of the last one this time. */
    @Nullable
    private static <S, P> Load<S, P> cleared(Own<S, P> own, Step<S, P> step, World<S, P> world) {
        if (own.now == null || own.now.thing().equals(step.thing())) return own.now;
        world.stow(own.now.thing(), own.now.count(), own.now.origin());
        return null;
    }

    /** Somebody is back in the world: what he was given or gave away and does not know of. {@code true} when there was anything. */
    public boolean cameBack(P place, World<S, P> world) {
        boolean any = false;
        for (Owed<S, P> one : List.copyOf(owed)) {
            if (!one.step().place().equals(place)) continue;
            owed.remove(one);
            any = true;
            Step<S, P> step = one.step();
            boolean known = world.mark(place, one.golem()) >= step.number();
            if (step.kind() == Kind.TAKE && step.done() && one.held() == 0) {
                // The golem has it: out of his pack, as far as it is in there.
                if (!known) world.take(place, step.thing(), step.count(), one.golem(), step.number());
                continue;
            }
            int went = known ? went(step, one.golem(), world) : 0;
            if (!known && step.done() && step.count() > 0) went = step.kind() == Kind.TAKE ? world.take(place, step.thing(), step.count(), one.golem(), step.number())
                    : world.put(place, step.thing(), step.count(), one.golem(), step.number());
            // Taken a moment before the end, and the golem never knew; or only part of what was given had gone over: into any storage.
            int left = step.kind() == Kind.TAKE ? went : one.held() - went;
            if (left > 0) world.stow(step.thing(), left, step.place());
            told(one, went, step.kind() == Kind.TAKE ? left : one.held());
        }
        return any;
    }

    /** For a crash before the world was saved twice: how it really was with him is known now. */
    private void told(Owed<S, P> one, int went, int held) {
        Step<S, P> step = one.step();
        Owed<S, P> now = new Owed<>(one.golem(), new Step<>(step.number(), step.kind(), step.place(), step.thing(), went, true), held);
        List<List<Owed<S, P>>> lists = new ArrayList<>(List.of(limbo, kept));
        if (lately != null) lists.add(lately.owed());
        for (List<Owed<S, P>> list : lists) {
            // Gone through again the golem has what did not go over; asked again he has to be told what is left of it.
            boolean anything = went > 0 || list != limbo && held > 0;
            list.replaceAll(each -> each.golem().equals(now.golem()) && each.step().number() == step.number() ? now : each);
            if (!anything) list.removeIf(each -> each.golem().equals(now.golem()) && each.step().number() == step.number());
        }
    }

    /** The golem is no more; what it carried is the caller's now. */
    public void forget(UUID golem) {
        golems.remove(golem);
    }
}
