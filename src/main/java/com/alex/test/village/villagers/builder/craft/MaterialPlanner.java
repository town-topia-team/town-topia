package com.alex.test.village.villagers.builder.craft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * How the Builder would make blocks it is short of, from a ledger of what it may use: which
 * recipes in which order, what it takes, the fuel, and how many it really gets, or why it
 * can't. No Minecraft here (items are ids like "minecraft:stone"), so it is unit tested;
 * {@link RecipeBook} turns the game's recipes and the village's storage into its inputs.
 *
 * <p>Rules (docs/plans/2026-10-23-builder-makes-missing-blocks.md): stonecutter, crafting
 * table and furnace recipes only, chains of at most {@link #MAX_DEPTH}, no loops; the best
 * way first (cut, then craft, then smelt; fewest items in), the way that makes the most when
 * none makes all; as many runs as the ledger pays for, never more than fit in the pack.
 * Planning is run by run on copies, so a run that can't finish takes nothing.
 */
public final class MaterialPlanner {
    private MaterialPlanner() {}

    /** Steps in one chain: an armour stand from cobblestone is four (stone, smooth stone, its slab, the stand). */
    public static final int MAX_DEPTH = 4;
    public static final int STACK = 64;

    /** The three kinds of recipes, in the order they are preferred. */
    public enum Kind {
        CUT("Cut", "stonecutter"), CRAFT("Craft", "crafting table"), SMELT("Smelt", "furnace");

        public final String verb, station;

        Kind(String verb, String station) {
            this.verb = verb;
            this.station = station;
        }
    }

    /** One recipe: each slot lists the items that fit it; {@code count} of {@code result} per run. */
    public record Recipe(Kind kind, List<List<String>> slots, String result, int count) {
        /** The slots grouped: each distinct list of items and how many of it one run takes. */
        Map<List<String>, Integer> perRun() {
            Map<List<String>, Integer> groups = new LinkedHashMap<>();
            for (List<String> slot : slots) groups.merge(slot, 1, Integer::sum);
            return groups;
        }

        /** Items in per item out, to rank ways of making the same thing. */
        double cost() {
            return slots.size() / (double) Math.max(1, count);
        }
    }

    /** Every recipe by its result, what each fuel smelts, and stack sizes other than 64. */
    public record Book(Map<String, List<Recipe>> recipes, Map<String, Double> fuel, Map<String, Integer> stackSizes) {
        public List<Recipe> recipesFor(String item) {
            return recipes.getOrDefault(item, List.of());
        }

        public int stackSize(String item) {
            return Math.max(1, stackSizes.getOrDefault(item, STACK));
        }

        /** The same book with every recipe of {@code kind} left out. */
        public Book without(Kind kind) {
            Map<String, List<Recipe>> kept = new HashMap<>();
            recipes.forEach((item, list) -> {
                List<Recipe> left = list.stream().filter(recipe -> recipe.kind() != kind).toList();
                if (!left.isEmpty()) kept.put(item, left);
            });
            return new Book(Map.copyOf(kept), fuel, stackSizes);
        }
    }

    /** The work stations of the storage rooms; the crafting table is always there. */
    public record Stations(boolean table, boolean stonecutter, boolean furnace) {
        public boolean has(Kind kind) {
            return switch (kind) {
                case CUT -> stonecutter;
                case CRAFT -> table;
                case SMELT -> furnace;
            };
        }

        /** The same without a furnace. */
        public Stations noFire() {
            return new Stations(table, stonecutter, false);
        }
    }

    /** What lies on one pile, and the stations it is worked at. {@code given}: by a player ({@link #planGiven}). */
    public record Pile(Map<String, Integer> ledger, Stations stations, boolean given) {}

    /** Why the planner makes nothing (or fewer than wanted). */
    public enum Why {
        NONE(""),
        NO_RECIPE("no recipe makes it"),
        NO_INPUTS("nothing spare to make it from"),
        NO_STONECUTTER("no stonecutter in the storage room"),
        NO_FURNACE("no furnace in the storage room"),
        NO_TABLE("no crafting table in the storage room"),
        NO_FUEL("no spare fuel to smelt with"),
        PACK_FULL("no more room in the Builder's pack");

        public final String words;

        Why(String words) {
            this.words = words;
        }

        static Why station(Kind kind) {
            return switch (kind) {
                case CUT -> NO_STONECUTTER;
                case CRAFT -> NO_TABLE;
                case SMELT -> NO_FURNACE;
            };
        }

        /** Which of two failures to tell the player: a missing station or fuel says more than "nothing to use". */
        int weight() {
            return switch (this) {
                case NONE -> 0;
                case NO_RECIPE -> 1;
                case NO_INPUTS -> 2;
                case PACK_FULL -> 3;
                case NO_TABLE, NO_STONECUTTER, NO_FURNACE -> 4;
                case NO_FUEL -> 5;
            };
        }
    }

    /** One step: {@code runs} of {@code recipe}, and the items it used (from storage or from earlier steps). */
    public record Step(Recipe recipe, int runs, Map<String, Integer> used) {
        public int gives() {
            return runs * recipe.count();
        }
    }

    /**
     * The answer. {@code makes} may be under {@code wanted} (a part is better than nothing; {@code why}
     * says what stopped it) or a little over (a run gives 4). {@code takes} and {@code fuel} come out of
     * the ledger; {@code leftover} is what the steps make beyond what they use, the result not included.
     */
    public record Plan(String item, int wanted, int makes, List<Step> steps, Map<String, Integer> takes,
                       Map<String, Integer> fuel, Map<String, Integer> leftover, Why why) {
        public boolean any() {
            return makes > 0;
        }

        /** All that has to be at hand before he starts: what goes in and what burns. */
        public Map<String, Integer> brings() {
            Map<String, Integer> all = new LinkedHashMap<>(takes);
            fuel.forEach((item, n) -> all.merge(item, n, Integer::sum));
            return all;
        }
    }

    /** Work done in one go: {@code runs} of {@code recipe}, and all it uses up, the fuel too. */
    public record Lot(Recipe recipe, int runs, Map<String, Integer> uses) {
        public int gives() {
            return runs * recipe.count();
        }
    }

    /**
     * The plan's steps as lots, in order: smelting at most {@code smelts} at a time, so that being called away half
     * way costs little, anything else a step at once. Fuel goes with the lot that lights it; what still burns then
     * serves the next.
     */
    public static List<Lot> lots(Book book, Plan plan, int smelts) {
        List<Lot> lots = new ArrayList<>();
        Map<String, Integer> fuel = new LinkedHashMap<>(plan.fuel());
        double burning = 0;
        for (Step step : plan.steps()) {
            if (step.recipe().kind() != Kind.SMELT) {
                lots.add(new Lot(step.recipe(), step.runs(), step.used()));
                continue;
            }
            Map<String, Integer> inputs = new LinkedHashMap<>(step.used());
            for (int done = 0; done < step.runs(); ) {
                int runs = Math.min(Math.max(1, smelts), step.runs() - done);
                Map<String, Integer> uses = new LinkedHashMap<>();
                move(inputs, uses, runs * step.recipe().slots().size());
                while (burning < runs) {
                    String lit = move(fuel, uses, 1);
                    if (lit == null) break;
                    burning += book.fuel().getOrDefault(lit, 0.0);
                }
                burning = Math.max(0, burning - runs);
                lots.add(new Lot(step.recipe(), runs, Collections.unmodifiableMap(uses)));
                done += runs;
            }
        }
        return List.copyOf(lots);
    }

    /** Moves {@code amount} items from the front of {@code from} to {@code to}; the last kind moved, null when there was none. */
    private static String move(Map<String, Integer> from, Map<String, Integer> to, int amount) {
        String last = null;
        for (Map.Entry<String, Integer> each : from.entrySet()) {
            int n = Math.min(amount, each.getValue());
            if (n <= 0) continue;
            each.setValue(each.getValue() - n);
            to.merge(each.getKey(), n, Integer::sum);
            last = each.getKey();
            amount -= n;
            if (amount == 0) break;
        }
        return last;
    }

    /**
     * Plans making {@code wanted} of {@code item} from {@code ledger} (what may be used, see
     * {@link #spare}), at {@code stations}, with at most {@code packSlots} pack slots for what it
     * takes and what it makes.
     */
    public static Plan plan(Book book, Map<String, Integer> ledger, Stations stations, String item, int wanted,
                            int packSlots) {
        List<Recipe> ways = ways(book, item);
        if (wanted <= 0) return new Plan(item, wanted, 0, List.of(), Map.of(), Map.of(), Map.of(), Why.NONE);
        if (ways.isEmpty()) return new Plan(item, wanted, 0, List.of(), Map.of(), Map.of(), Map.of(), Why.NO_RECIPE);
        ledger = within(book, ledger, item);
        Sim best = null;
        List<Recipe> bestOrder = List.of();
        // What stopped the way picked, and the most telling failure of all the ways (for "makes none").
        Why bestWhy = Why.NONE, worstWhy = Why.NONE;
        for (Recipe way : ways) {
            Sim sim = new Sim(book, ledger, stations);
            Set<String> path = Set.of(item);
            Why stopped = Why.NONE;
            List<Recipe> order = List.of();
            while (sim.made(item) < wanted) {
                Sim before = sim.copy();
                if (!sim.run(way, 1, path)) {
                    stopped = sim.why;
                    sim = before;
                    break;
                }
                List<Recipe> next = sim.order();
                if (next == null || packSlots < Integer.MAX_VALUE && Math.max(sim.slots(), sim.slotsAtWork(next)) > packSlots) {
                    stopped = next == null ? Why.NO_INPUTS : Why.PACK_FULL;
                    sim = before;
                    break;
                }
                order = next;
            }
            if (stopped.weight() > worstWhy.weight()) worstWhy = stopped;
            if (best == null || sim.made(item) > best.made(item)) {
                best = sim;
                bestOrder = order;
                bestWhy = stopped;
            }
            if (best.made(item) >= wanted) break;
        }
        int makes = best.made(item);
        Why why = makes >= wanted ? Why.NONE : makes == 0 ? worstWhy : bestWhy;
        if (makes < wanted && why == Why.NONE) why = Why.NO_INPUTS;
        Map<String, Integer> leftover = new LinkedHashMap<>(best.pool);
        leftover.remove(item);
        leftover.values().removeIf(n -> n <= 0);
        List<Step> steps = new ArrayList<>();
        for (Recipe recipe : bestOrder) {
            steps.add(new Step(recipe, best.runs.get(recipe), Collections.unmodifiableMap(best.used.get(recipe))));
        }
        return new Plan(item, wanted, makes, List.copyOf(steps), Collections.unmodifiableMap(best.taken),
                Collections.unmodifiableMap(best.fuelTaken), Collections.unmodifiableMap(leftover), why);
    }

    // =========================================================================
    // Many kinds out of one ledger
    // =========================================================================

    /** Most plans for one kind: each uses up one way to make it, and none has near as many. */
    private static final int MOST_WAYS = 16;

    /**
     * How many of each of {@code wants} (in that order) one ledger pays for: what one kind takes is gone for the next,
     * and what its steps leave over is there for it. Never more than wanted; a kind none can be made of is left out.
     * As the Builder does, the rest of a kind is made another way when the first way's input runs out.
     */
    public static Map<String, Integer> makes(Book book, Map<String, Integer> ledger, Stations stations,
                                             Map<String, Integer> wants) {
        Map<String, Integer> left = new HashMap<>(ledger), out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> want : wants.entrySet()) {
            int made = make(book, left, stations, want.getKey(), want.getValue(), false, (input, n) -> {});
            if (made > 0) out.put(want.getKey(), made);
        }
        return out;
    }

    /**
     * Makes up to {@code wanted} of {@code item} out of {@code left}, which shrinks by what goes into it and gets what is
     * left over: spare planks, and the last run's stairs beyond those wanted. How many of the wanted were made.
     *
     * @param given a player gave what is in {@code left} ({@link #planGiven})
     * @param moved told of each change of {@code left}: below zero what went in, above it what was left over
     */
    public static int make(Book book, Map<String, Integer> left, Stations stations, String item, int wanted, boolean given,
                           BiConsumer<String, Integer> moved) {
        BiConsumer<String, Integer> move = (each, n) -> {
            left.merge(each, n, Integer::sum);
            moved.accept(each, n);
        };
        int made = 0;
        for (int i = 0; i < MOST_WAYS && made < wanted; i++) {
            Plan plan = given ? planGiven(book, left, stations, item, wanted - made)
                    : plan(book, left, stations, item, wanted - made, Integer.MAX_VALUE);
            if (!plan.any()) break;
            plan.brings().forEach((input, n) -> move.accept(input, -n));
            plan.leftover().forEach(move);
            made += plan.makes();
        }
        if (made > wanted) move.accept(item, made - wanted);
        return Math.min(made, Math.max(0, wanted));
    }

    /** The same out of several piles one after the other: each makes what those before it could not, and none is mixed with another. */
    public static Map<String, Integer> makes(Book book, List<Pile> piles, Map<String, Integer> wants) {
        Map<String, Integer> open = new LinkedHashMap<>(wants), out = new LinkedHashMap<>();
        for (Pile pile : piles) {
            Map<String, Integer> made = new LinkedHashMap<>();
            if (pile.given()) {
                Map<String, Integer> left = new HashMap<>(pile.ledger());
                for (String item : inTurn(book, open.keySet())) {
                    made.put(item, make(book, left, pile.stations(), item, open.get(item), true, (input, n) -> {}));
                }
            } else {
                made = makes(book, pile.ledger(), pile.stations(), open);
            }
            made.forEach((item, n) -> {
                if (n <= 0) return;
                out.merge(item, n, Integer::sum);
                open.merge(item, -n, Integer::sum);
            });
        }
        return out;
    }

    // =========================================================================
    // What players gave
    // =========================================================================

    /**
     * {@link #plan} out of what one player gave, which was counted out for certain things: an oak fence is all of oak, its
     * sticks too, as long as there is oak for it. By itself the planner takes the biggest pile for "any planks", and then
     * the spruce door is short of what went into the sticks.
     */
    public static Plan planGiven(Book book, Map<String, Integer> ledger, Stations stations, String item, int wanted) {
        Map<String, Integer> own = new HashMap<>(ledger);
        own.keySet().retainAll(kin(book, item));
        Plan plan = plan(book, own, stations, item, wanted, Integer.MAX_VALUE);
        return plan.any() || own.size() == ledger.size() ? plan : plan(book, ledger, stations, item, wanted, Integer.MAX_VALUE);
    }

    /**
     * What of {@code ledger} may go into {@code item} while the orders lack {@code needs} too: a chest is made of what the
     * fences and doors leave over.
     */
    public static Map<String, Integer> besides(Book book, Map<String, Integer> ledger, Stations stations, String item, Map<String, Integer> needs) {
        Map<String, Integer> left = new HashMap<>(ledger), spare = new HashMap<>();
        int choices = kin(book, item).size();
        for (String other : inTurn(book, needs.keySet())) {
            if (kin(book, other).size() >= choices) break;
            make(book, left, stations, other, needs.get(other), true, (input, n) -> spare.put(input, Math.max(0, spare.getOrDefault(input, 0) + n)));
        }
        // What the others would leave over of their own work isn't there yet.
        spare.forEach((input, n) -> left.merge(input, -n, Integer::sum));
        return left;
    }

    /** {@code items}, those first that can be made of the fewest things: what an oak door leaves over still does for a chest. */
    public static List<String> inTurn(Book book, Set<String> items) {
        List<String> out = new ArrayList<>(items);
        out.sort(Comparator.<String>comparingInt(item -> kin(book, item).size()).thenComparing(Comparator.naturalOrder()));
        return out;
    }

    /** What was found for one book ({@link #kin}); asked on the server thread and off it. */
    private record Kin(Book book, Map<String, Set<String>> of) {}
    private static volatile Kin known = new Kin(null, Map.of());

    /**
     * All that can end up in {@code item} at the table and the stonecutter. Where a step takes one of many and the item
     * itself needs a certain one of them, only that: oak logs and planks for an oak fence, though its sticks are made of any.
     */
    private static Set<String> kin(Book book, String item) {
        Kin now = known;
        if (now.book() != book) known = now = new Kin(book, new ConcurrentHashMap<>());
        return now.of().computeIfAbsent(item, key -> {
            Set<String> certain = new HashSet<>(), seen = new HashSet<>(Set.of(key));
            for (Recipe way : book.recipesFor(key)) {
                for (List<String> slot : way.slots()) if (way.kind() != Kind.SMELT && slot.size() == 1) certain.addAll(slot);
            }
            List<String> layer = List.of(key);
            for (int depth = 0; depth < MAX_DEPTH; depth++) {
                List<String> next = new ArrayList<>();
                for (String each : layer) {
                    for (Recipe way : book.recipesFor(each)) {
                        if (way.kind() == Kind.SMELT) continue;
                        for (List<String> slot : way.slots()) {
                            boolean one = slot.stream().anyMatch(certain::contains);
                            for (String input : slot) if ((!one || certain.contains(input)) && seen.add(input)) next.add(input);
                        }
                    }
                }
                layer = next;
            }
            seen.remove(key);
            return Set.copyOf(seen);
        });
    }

    /** The part of {@code ledger} that can end up in {@code item}: planning copies its ledger with every run, so a short one is fast. */
    private static Map<String, Integer> within(Book book, Map<String, Integer> ledger, String item) {
        Set<String> seen = new HashSet<>(Set.of(item));
        List<String> layer = List.of(item);
        boolean smelts = false;
        for (int depth = 0; depth < MAX_DEPTH; depth++) {
            List<String> next = new ArrayList<>();
            for (String each : layer) {
                for (Recipe way : book.recipesFor(each)) {
                    smelts |= way.kind() == Kind.SMELT;
                    for (List<String> slot : way.slots()) {
                        for (String input : slot) if (seen.add(input)) next.add(input);
                    }
                }
            }
            layer = next;
        }
        if (smelts) seen.addAll(book.fuel().keySet());
        Map<String, Integer> out = new HashMap<>();
        for (String each : seen) {
            int have = ledger.getOrDefault(each, 0);
            if (have > 0) out.put(each, have);
        }
        return out;
    }

    // =========================================================================
    // Made from one block (stairs, slabs)
    // =========================================================================

    /**
     * The items {@code item} can be made of alone at {@code stations}, best way first: stairs from
     * their block, slabs too, and at a stonecutter also from the block that block is cut from.
     * No furnace recipes (those take fuel as well).
     */
    public static List<String> bases(Book book, Stations stations, String item) {
        List<String> out = new ArrayList<>();
        for (Recipe way : ways(book, item)) {
            if (way.kind() == Kind.SMELT || !stations.has(way.kind()) || way.slots().isEmpty()) continue;
            for (String base : way.slots().get(0)) {
                if (!out.contains(base) && way.slots().stream().allMatch(slot -> slot.contains(base))) out.add(base);
            }
        }
        return out;
    }

    /** The way {@link #plan} would make {@code item} of {@code base} alone at {@code stations}, or null. */
    public static Recipe baseWay(Book book, Stations stations, String item, String base) {
        for (Recipe way : ways(book, item)) {
            if (way.kind() == Kind.SMELT || !stations.has(way.kind()) || way.slots().isEmpty() || way.count() <= 0) {
                continue;
            }
            if (way.slots().stream().allMatch(slot -> slot.contains(base))) return way;
        }
        return null;
    }

    /**
     * How many {@code base} make {@code wanted} of {@code item} by {@link #baseWay}: vanilla stairs
     * take 6 for 4 at the table and 1 for 1 at the stonecutter, slabs 3 for 6 and 1 for 2. 0 when
     * there is no such way or none are wanted.
     */
    public static int baseFor(Book book, Stations stations, String item, String base, int wanted) {
        Recipe way = wanted <= 0 ? null : baseWay(book, stations, item, base);
        if (way == null) return 0;
        int runs = (wanted + way.count() - 1) / way.count();
        return runs * way.slots().size();
    }

    /** The ways to make {@code item}, best first: cut, craft, smelt, then fewest items in per item out. */
    static List<Recipe> ways(Book book, String item) {
        List<Recipe> ways = new ArrayList<>(book.recipesFor(item));
        ways.sort(Comparator.comparing((Recipe r) -> r.kind().ordinal()).thenComparingDouble(Recipe::cost));
        return ways;
    }

    /** A planning run on its own copy of the ledger. */
    private static final class Sim {
        final Book book;
        final Stations stations;
        /** What is still there to take. */
        final Map<String, Integer> ledger;
        final Map<String, Integer> taken, fuelTaken;
        /** Made and not used yet: the result, and spare from steps that give more than one. */
        final Map<String, Integer> pool;
        /** Runs per recipe, in the order each first finished; the order to work them in is {@link #order}. */
        final LinkedHashMap<Recipe, Integer> runs;
        final Map<Recipe, Map<String, Integer>> used;
        /** Smelts left from fuel already burned. */
        double fuelLeft;
        Why why = Why.NONE;

        Sim(Book book, Map<String, Integer> ledger, Stations stations) {
            this.book = book;
            this.stations = stations;
            this.ledger = new HashMap<>(ledger);
            this.taken = new LinkedHashMap<>();
            this.fuelTaken = new LinkedHashMap<>();
            this.pool = new LinkedHashMap<>();
            this.runs = new LinkedHashMap<>();
            this.used = new HashMap<>();
        }

        Sim copy() {
            Sim copy = new Sim(book, ledger, stations);
            copy.taken.putAll(taken);
            copy.fuelTaken.putAll(fuelTaken);
            copy.pool.putAll(pool);
            copy.runs.putAll(runs);
            for (Map.Entry<Recipe, Map<String, Integer>> each : used.entrySet()) {
                copy.used.put(each.getKey(), new LinkedHashMap<>(each.getValue()));
            }
            copy.fuelLeft = fuelLeft;
            copy.why = why;
            return copy;
        }

        /** Restores this run's state from {@code other} (a copy made before a try that failed). */
        void restore(Sim other) {
            ledger.clear();
            ledger.putAll(other.ledger);
            taken.clear();
            taken.putAll(other.taken);
            fuelTaken.clear();
            fuelTaken.putAll(other.fuelTaken);
            pool.clear();
            pool.putAll(other.pool);
            runs.clear();
            runs.putAll(other.runs);
            used.clear();
            used.putAll(other.used);
            fuelLeft = other.fuelLeft;
        }

        int made(String item) {
            return pool.getOrDefault(item, 0);
        }

        /**
         * The recipes in the order they can be worked, each in one go: what makes a thing before what uses it. Not the
         * order they first ran in: with a few planks in storage the first stairs come of those, and the logs are only
         * touched later, but the planks from the logs must be there before the stairs are begun. Null when two of them
         * would each need what the other makes.
         */
        List<Recipe> order() {
            List<Recipe> left = new ArrayList<>(runs.keySet()), out = new ArrayList<>(left.size());
            while (!left.isEmpty()) {
                Recipe next = null;
                for (Recipe each : left) {
                    Map<String, Integer> uses = used.get(each);
                    if (left.stream().noneMatch(other -> other != each && uses.containsKey(other.result()))) {
                        next = each;
                        break;
                    }
                }
                if (next == null) return null;
                left.remove(next);
                out.add(next);
            }
            return out;
        }

        /** The most slots the pack has in use at any moment of the work, with all of it brought before the first step. */
        int slotsAtWork(List<Recipe> order) {
            Map<String, Integer> pack = new HashMap<>(taken);
            fuelTaken.forEach((item, n) -> pack.merge(item, n, Integer::sum));
            int most = 0;
            for (Recipe recipe : order) {
                // Smelting is done in lots, so what goes in and what comes out lie in the pack side by side.
                boolean lots = recipe.kind() == Kind.SMELT;
                if (!lots) used.get(recipe).forEach((item, n) -> pack.merge(item, -n, Integer::sum));
                pack.merge(recipe.result(), runs.get(recipe) * recipe.count(), Integer::sum);
                most = Math.max(most, slotsFor(pack));
                if (lots) used.get(recipe).forEach((item, n) -> pack.merge(item, -n, Integer::sum));
            }
            return most;
        }

        /** Pack slots for what is taken (the fetch) plus what is made. */
        int slots() {
            return slotsFor(taken) + slotsFor(fuelTaken) + slotsFor(pool);
        }

        private int slotsFor(Map<String, Integer> items) {
            int slots = 0;
            for (Map.Entry<String, Integer> each : items.entrySet()) slots += slotsFor(each.getKey(), each.getValue());
            return slots;
        }

        private int slotsFor(String item, int count) {
            int stack = book.stackSize(item);
            return count <= 0 ? 0 : (count + stack - 1) / stack;
        }

        /**
         * One run of {@code recipe}: gathers its inputs (made ones first, then the ledger, then
         * made on the spot), then the station and fuel. False, with {@link #why}, when it can't;
         * the caller throws this copy away then.
         */
        boolean run(Recipe recipe, int depth, Set<String> path) {
            Map<String, Integer> usedNow = new LinkedHashMap<>();
            for (Map.Entry<List<String>, Integer> group : recipe.perRun().entrySet()) {
                if (!gather(group.getKey(), group.getValue(), depth, path, usedNow)) return false;
            }
            if (!stations.has(recipe.kind())) {
                why = Why.station(recipe.kind());
                return false;
            }
            if (recipe.kind() == Kind.SMELT && !burn()) {
                why = Why.NO_FUEL;
                return false;
            }
            pool.merge(recipe.result(), recipe.count(), Integer::sum);
            runs.merge(recipe, 1, Integer::sum);
            Map<String, Integer> usedBy = used.computeIfAbsent(recipe, key -> new LinkedHashMap<>());
            usedNow.forEach((item, n) -> usedBy.merge(item, n, Integer::sum));
            return true;
        }

        /** {@code need} items of any of {@code items}, into {@code usedNow}. */
        private boolean gather(List<String> items, int need, int depth, Set<String> path, Map<String, Integer> usedNow) {
            // Made earlier and not used yet (the planks left from the last log).
            for (String item : items) {
                if (need == 0) return true;
                int have = pool.getOrDefault(item, 0);
                if (have <= 0 || path.contains(item)) continue;
                int take = Math.min(have, need);
                pool.put(item, have - take);
                usedNow.merge(item, take, Integer::sum);
                need -= take;
            }
            // From the ledger: the biggest pile first ("any planks").
            while (need > 0) {
                String biggest = null;
                for (String item : items) {
                    if (path.contains(item) || ledger.getOrDefault(item, 0) <= 0) continue;
                    if (biggest == null || ledger.get(item) > ledger.get(biggest)) biggest = item;
                }
                if (biggest == null) break;
                int take = Math.min(ledger.get(biggest), need);
                ledger.merge(biggest, -take, Integer::sum);
                taken.merge(biggest, take, Integer::sum);
                usedNow.merge(biggest, take, Integer::sum);
                need -= take;
            }
            if (need == 0) return true;
            // Made on the spot, one run at a time, from the item with the most to make it from.
            if (depth >= MAX_DEPTH) {
                why = Why.NO_INPUTS;
                return false;
            }
            List<String> order = new ArrayList<>(items);
            order.removeIf(path::contains);
            order.sort(Comparator.comparingInt(this::potential).reversed());
            Why failed = Why.NO_INPUTS;
            for (String item : order) {
                Set<String> deeper = new HashSet<>(path);
                deeper.add(item);
                while (need > 0) {
                    boolean made = false;
                    for (Recipe way : ways(book, item)) {
                        // The last step a chain may have: no use trying it (that takes a copy) with too little at hand.
                        if (depth + 1 >= MAX_DEPTH && !atHand(way, deeper)) continue;
                        Sim before = copy();
                        if (run(way, depth + 1, deeper)) {
                            made = true;
                            break;
                        }
                        if (why.weight() > failed.weight()) failed = why;
                        restore(before);
                    }
                    if (!made) break;
                    int take = Math.min(pool.getOrDefault(item, 0), need);
                    pool.merge(item, -take, Integer::sum);
                    usedNow.merge(item, take, Integer::sum);
                    need -= take;
                }
                if (need == 0) return true;
            }
            why = failed;
            return false;
        }

        /** One run's inputs are there without making any: false means that {@link #run} would find too little. */
        private boolean atHand(Recipe way, Set<String> path) {
            for (Map.Entry<List<String>, Integer> group : way.perRun().entrySet()) {
                int there = 0;
                for (String item : group.getKey()) {
                    if (!path.contains(item)) there += pool.getOrDefault(item, 0) + ledger.getOrDefault(item, 0);
                }
                if (there < group.getValue()) return false;
            }
            return true;
        }

        /** Roughly how much of {@code item} the ledger could make: its best recipe's scarcest input pile. */
        private int potential(String item) {
            int best = 0;
            for (Recipe way : book.recipesFor(item)) {
                int scarce = Integer.MAX_VALUE;
                for (List<String> slot : way.perRun().keySet()) {
                    int pile = 0;
                    for (String input : slot) pile = Math.max(pile, ledger.getOrDefault(input, 0));
                    scarce = Math.min(scarce, pile);
                }
                if (scarce != Integer.MAX_VALUE) best = Math.max(best, scarce);
            }
            return best;
        }

        /** One smelt's worth of fuel: what is left burning, else the best fuel in the ledger. */
        private boolean burn() {
            while (fuelLeft < 1) {
                String best = null;
                for (Map.Entry<String, Double> fuel : book.fuel().entrySet()) {
                    if (fuel.getValue() <= 0 || ledger.getOrDefault(fuel.getKey(), 0) <= 0) continue;
                    if (best == null || fuel.getValue() > book.fuel().get(best)
                            || fuel.getValue().equals(book.fuel().get(best)) && ledger.get(fuel.getKey()) > ledger.get(best)) {
                        best = fuel.getKey();
                    }
                }
                if (best == null) return false;
                ledger.merge(best, -1, Integer::sum);
                fuelTaken.merge(best, 1, Integer::sum);
                fuelLeft += book.fuel().get(best);
            }
            fuelLeft -= 1;
            return true;
        }
    }

    // =========================================================================
    // What may be used
    // =========================================================================

    /** A floor: these items together always keep at least {@code keep} back. */
    public record Floor(Set<String> items, int keep) {}

    /**
     * The ledger: what is stored (village goods the Builder may take) plus what the Builder
     * carries, less what the village's orders still need as that very item, less the floors;
     * never anything {@code never} names, valuables only with {@code useValuables}.
     */
    public static Map<String, Integer> spare(Map<String, Integer> stored, Map<String, Integer> carried,
                                             Map<String, Integer> ordersNeed, List<Floor> floors,
                                             Predicate<String> never, Predicate<String> valuable,
                                             boolean useValuables) {
        Map<String, Integer> spare = new HashMap<>(stored);
        carried.forEach((item, n) -> spare.merge(item, n, Integer::sum));
        spare.keySet().removeIf(item -> never.test(item) || !useValuables && valuable.test(item));
        ordersNeed.forEach((item, n) -> spare.computeIfPresent(item, (key, have) -> have - n));
        for (Floor floor : floors) {
            List<String> piles = new ArrayList<>();
            for (String item : floor.items()) {
                if (spare.getOrDefault(item, 0) > 0) piles.add(item);
            }
            // Kept from the biggest pile first: of 400 oak and 30 spruce logs the spruce can be used too.
            piles.sort(Comparator.<String>comparingInt(spare::get).reversed().thenComparing(Comparator.naturalOrder()));
            int keep = floor.keep();
            for (String item : piles) {
                int kept = Math.min(keep, spare.get(item));
                spare.put(item, spare.get(item) - kept);
                keep -= kept;
            }
        }
        spare.values().removeIf(n -> n <= 0);
        return spare;
    }
}
