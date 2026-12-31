package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.villagers.builder.craft.MaterialPlanner;
import com.alex.test.village.villagers.builder.craft.RecipeBook;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * What a player could hand the Builder for an order out of what they carry: the blocks as they are, logs and planks for
 * everything he makes of wood alone, and for other stairs and slabs their block. Only counted here. The desk shows it and
 * the give takes by it, so the two never say different things.
 *
 * <p>Wood is counted as he works it ({@link MaterialPlanner}): out of one giver's pile at a time, which shrinks with every
 * thing made of it. What players gave before makes its part first; only for the rest does he take more.
 *
 * @param takes  what leaves the player's pack
 * @param other  of the blocks short, how many come of something else the player carries
 * @param wanted the orders lack any of those blocks at all
 */
record GiveOffer(Map<Item, Integer> takes, Map<Item, Integer> other, boolean wanted) {

    /**
     * What the village has of a block, and what the Builder makes with. {@code makes}: he makes missing blocks at all.
     * {@code piles}: what each giver has given, the asking player's own last (it may be empty).
     */
    record Village(ToIntFunction<Item> given, ToIntFunction<Item> carried, ToIntFunction<Item> stored,
                   MaterialPlanner.Book book, MaterialPlanner.Stations stations, boolean makes, List<Map<Item, Integer>> piles) {
        /** Given by players, or in the Builder's pack. */
        int there(Item item) {
            return given.applyAsInt(item) + carried.applyAsInt(item);
        }

        /** As if nobody had given anything yet, and the Builder carried nothing. */
        Village bare() {
            return new Village(item -> 0, item -> 0, stored, book, stations, makes, List.of());
        }

        /** The same with a crafting table in a storage room. */
        Village withTable() {
            return new Village(given, carried, stored, book, new MaterialPlanner.Stations(true, stations.stonecutter(), stations.furnace()),
                    makes, piles);
        }
    }

    /** Stairs and slabs: a player may give their block instead, and the Builder makes them from it. */
    static boolean madeOfOneBlock(Item item) {
        ItemStack stack = new ItemStack(item);
        return stack.is(ItemTags.STAIRS) || stack.is(ItemTags.SLABS);
    }

    /** Logs and planks: what he takes from a player to make things of wood. */
    static boolean wood(Item item) {
        ItemStack stack = new ItemStack(item);
        return (stack.is(ItemTags.LOGS) || stack.is(ItemTags.BAMBOO_BLOCKS) || stack.is(ItemTags.PLANKS))
                && !RecipeBook.never(item) && !RecipeBook.valuable(item);
    }

    /** Wood, and what is left over of working it that goes into something else. */
    private static boolean ofWood(Item item) {
        return wood(item) || item == Items.STICK || new ItemStack(item).is(ItemTags.WOODEN_SLABS);
    }

    /**
     * Never more than the orders can use: what they lack ({@code all}, still needed by item, {@code needs} in it) after what
     * players gave and what the Builder carries, and of what he makes things from what is lacking in storage too.
     *
     * @param pack  what the player carries, plain stacks only
     * @param needs the one order's part
     */
    static GiveOffer of(Map<Item, Integer> pack, Map<Item, Integer> all, Map<Item, Integer> needs, Village village) {
        return of(pack, all, needs, all, village);
    }

    /**
     * @param first what this order and those before it still need: of what a player gives, that much of a block is kept to go
     *              in as it is ({@link RecipeBook#givenLedger}), also when storage has it. Only what is over is worked, so the
     *              logs of the walls are taken along with those for the stairs, or neither.
     */
    static GiveOffer of(Map<Item, Integer> pack, Map<Item, Integer> all, Map<Item, Integer> needs, Map<Item, Integer> first, Village village) {
        return of(pack, all, needs, first, village, covered(pack, all, village, GiveOffer::wood), GiveOffer::wood);
    }

    /** How many of {@code item} given now would go in as they are before any is worked, beside {@code taken} of them. */
    private static int kept(Map<Item, Integer> first, Village village, Item item, int taken) {
        return Math.max(0, first.getOrDefault(item, 0) - village.there(item) - taken);
    }

    private static GiveOffer of(Map<Item, Integer> pack, Map<Item, Integer> all, Map<Item, Integer> needs, Map<Item, Integer> first,
                                Village village, @Nullable Covered covered, Predicate<Item> usable) {
        Map<Item, Integer> left = new HashMap<>(pack), takes = new LinkedHashMap<>(), other = new LinkedHashMap<>();
        // Still needed once the blocks taken as they are lie with the Builder.
        Map<Item, Integer> open = new HashMap<>(all), asItIs = new HashMap<>();
        boolean wanted = false;
        for (Map.Entry<Item, Integer> need : needs.entrySet()) {
            Item item = need.getKey();
            int missing = Math.min(need.getValue(), all.getOrDefault(item, 0) - village.there(item));
            if (missing <= 0) continue;
            wanted = true;
            for (Item kind : BuildItems.all(item)) {
                int amount = Math.min(missing, left.getOrDefault(kind, 0));
                if (amount <= 0) continue;
                left.merge(kind, -amount, Integer::sum);
                takes.merge(kind, amount, Integer::sum);
                open.merge(item, -amount, Integer::sum);
                asItIs.merge(item, amount, Integer::sum);
                missing -= amount;
            }
        }
        if (!village.makes()) return new GiveOffer(takes, other, wanted);
        // Planks taken as planks leave the logs somebody gave for them to the stairs.
        if (covered != null && !asItIs.isEmpty()) covered = covered(pack, open, village, usable);
        if (covered != null) ofWood(needs, first, village, covered, usable, left, asItIs, takes, other);
        Map<Item, Integer> lacking = lacking(open, village), room = new HashMap<>(), keeps = new HashMap<>();
        for (Map.Entry<Item, Integer> need : needs.entrySet()) {
            Item item = need.getKey();
            if (!lacking.containsKey(item)) continue;
            int lack = Math.min(need.getValue() - asItIs.getOrDefault(item, 0), lacking.get(item));
            for (String baseId : MaterialPlanner.bases(village.book(), village.stations(), RecipeBook.id(item))) {
                if (lack <= 0) break;
                Item base = RecipeBook.item(baseId);
                MaterialPlanner.Recipe way = MaterialPlanner.baseWay(village.book(), village.stations(), RecipeBook.id(item), baseId);
                if (way == null || wood(base) || RecipeBook.never(base) || RecipeBook.valuable(base)) continue;
                int most = room.computeIfAbsent(base, b -> open.getOrDefault(b, 0) + forMaking(lacking, village, b) - village.there(b));
                int keep = keeps.computeIfAbsent(base, b -> kept(first, village, b, asItIs.getOrDefault(b, 0)));
                int amount = Math.min(Math.min(most, left.getOrDefault(base, 0)) - keep,
                        MaterialPlanner.baseFor(village.book(), village.stations(), RecipeBook.id(item), baseId, lack));
                // Whole goes only: five blocks alone make no stairs, and would lie with him for nothing.
                int goes = Math.max(0, amount) / way.slots().size();
                if (goes <= 0) continue;
                amount = goes * way.slots().size() + keep;
                left.merge(base, -amount, Integer::sum);
                takes.merge(base, amount, Integer::sum);
                room.put(base, most - amount);
                keeps.put(base, 0);
                int made = Math.min(lack, goes * way.count());
                other.merge(item, made, Integer::sum);
                lack -= made;
            }
        }
        return new GiveOffer(takes, other, wanted);
    }

    // =========================================================================
    // Things of wood
    // =========================================================================

    /**
     * What is lacking of all that he makes of wood, once the wood players gave before is worked, each giver's by itself; and
     * what that leaves over of the asking player's own.
     */
    private record Covered(Map<Item, Integer> lacking, Map<String, Integer> rest) {}

    /** Null when the player carries no wood, or he makes nothing. */
    @Nullable
    private static Covered covered(Map<Item, Integer> pack, Map<Item, Integer> all, Village village, Predicate<Item> usable) {
        if (!village.makes() || pack.entrySet().stream().noneMatch(each -> each.getValue() > 0 && usable.test(each.getKey()))) return null;
        Map<Item, Integer> lacking = new LinkedHashMap<>();
        for (Item item : inTurn(village, all.keySet())) {
            int lack = all.get(item) - village.there(item) - village.stored().applyAsInt(item);
            if (lack > 0) lacking.put(item, lack);
        }
        // Planks somebody gave go in as planks first, as many as the orders place.
        Map<Item, Integer> placed = new HashMap<>();
        Map<String, Integer> rest = new HashMap<>();
        for (Map<Item, Integer> pile : village.piles()) {
            Map<String, Integer> spare = new HashMap<>();
            pile.forEach((item, n) -> {
                if (!ofWood(item)) return;
                int goesIn = Math.min(n, placed.computeIfAbsent(item, i -> Math.max(0, all.getOrDefault(i, 0) - village.carried().applyAsInt(i))));
                placed.merge(item, -goesIn, Integer::sum);
                if (n > goesIn) spare.put(RecipeBook.id(item), n - goesIn);
            });
            if (!spare.isEmpty()) lacking.replaceAll((item, lack) -> lack - make(village, spare, item, lack, null));
            rest = spare;
        }
        return new Covered(lacking, rest);
    }

    /** Those of {@code items} he makes of wood, in the order they are counted ({@link MaterialPlanner#inTurn}). */
    private static List<Item> inTurn(Village village, Set<Item> items) {
        Set<String> wooden = new HashSet<>();
        for (Item item : items) if (woodFor(village, item) != null) wooden.add(RecipeBook.id(item));
        List<Item> out = new ArrayList<>();
        for (String item : MaterialPlanner.inTurn(village.book(), wooden)) out.add(RecipeBook.item(item));
        return out;
    }

    private static int make(Village village, Map<String, Integer> pile, Item item, int wanted,
                            @Nullable BiConsumer<String, Integer> moved) {
        if (wanted <= 0 || pile.isEmpty()) return 0;
        return MaterialPlanner.make(village.book(), pile, village.stations().noFire(), RecipeBook.id(item), wanted, true,
                moved == null ? (input, n) -> {} : moved);
    }

    /** Adds the wood that makes what {@code needs} lacks: out of one pile, what is left of the player's own and what they carry. */
    private static void ofWood(Map<Item, Integer> needs, Map<Item, Integer> first, Village village, Covered covered, Predicate<Item> usable,
                               Map<Item, Integer> left, Map<Item, Integer> asItIs, Map<Item, Integer> takes, Map<Item, Integer> other) {
        Map<String, Integer> given = new HashMap<>(covered.rest()), pile = new HashMap<>(given), keeps = new HashMap<>();
        left.forEach((item, n) -> {
            if (n <= 0 || !usable.test(item)) return;
            int keep = kept(first, village, item, asItIs.getOrDefault(item, 0));
            if (n <= keep) return;
            pile.merge(RecipeBook.id(item), n - keep, Integer::sum);
            if (keep > 0) keeps.put(RecipeBook.id(item), keep);
        });
        for (Item item : inTurn(village, needs.keySet())) {
            int lack = Math.min(needs.get(item) - asItIs.getOrDefault(item, 0), covered.lacking().getOrDefault(item, 0));
            int[] carried = {0};
            int made = make(village, pile, item, lack, (input, n) -> {
                // Given ones first, and what an earlier step left over.
                int ofGiven = Math.max(n, -given.getOrDefault(input, 0)), ofPack = ofGiven - n;
                given.merge(input, ofGiven, Integer::sum);
                if (ofPack <= 0) return;
                Item one = RecipeBook.item(input);
                Integer keep = keeps.remove(input);
                int gone = ofPack + (keep == null ? 0 : keep);
                left.merge(one, -gone, Integer::sum);
                takes.merge(one, gone, Integer::sum);
                carried[0] += ofPack;
            });
            if (made > 0 && carried[0] > 0) other.merge(item, made, Integer::sum);
        }
    }

    /** By item, what {@link #woodFor} found (null for nothing), and what {@link #costs} did; for one recipe book and its stations. */
    private static final Map<Item, String> WOOD = new HashMap<>();
    private static final Map<String, Integer> COSTS = new HashMap<>();
    @Nullable private static MaterialPlanner.Book knownBook;
    @Nullable private static MaterialPlanner.Stations knownStations;

    private static void know(Village village) {
        if (knownBook == village.book() && village.stations().equals(knownStations) && COSTS.size() < 4096) return;
        WOOD.clear();
        COSTS.clear();
        knownBook = village.book();
        knownStations = village.stations();
    }

    /** The one kind of logs that makes {@code item} by itself, or of planks when no logs do; null when it takes more than wood. */
    @Nullable
    private static String woodFor(Village village, Item item) {
        know(village);
        if (!WOOD.containsKey(item)) WOOD.put(item, findWood(village, RecipeBook.id(item)));
        return WOOD.get(item);
    }

    @Nullable
    private static String findWood(Village village, String item) {
        // All that can end up in it, the nearest first.
        Set<String> seen = new HashSet<>(Set.of(item));
        List<String> layer = List.of(item), logs = new ArrayList<>(), planks = new ArrayList<>();
        for (int depth = 0; depth < MaterialPlanner.MAX_DEPTH; depth++) {
            List<String> next = new ArrayList<>();
            for (String each : layer) {
                for (MaterialPlanner.Recipe way : village.book().recipesFor(each)) {
                    if (way.kind() == MaterialPlanner.Kind.SMELT) continue;
                    for (List<String> slot : way.slots()) {
                        for (String input : slot) if (seen.add(input)) next.add(input);
                    }
                }
            }
            for (String each : next) {
                Item one = RecipeBook.item(each);
                if (wood(one)) (new ItemStack(one).is(ItemTags.PLANKS) ? planks : logs).add(each);
            }
            layer = next;
        }
        logs.addAll(planks);
        for (String each : logs) {
            if (make(village, new HashMap<>(Map.of(each, MaterialPlanner.STACK)), RecipeBook.item(item), 1, null) > 0) return each;
        }
        return null;
    }

    /** How many {@code wood} make {@code amount} of {@code item}. */
    private static int costs(Village village, Item item, String wood, int amount) {
        know(village);
        return COSTS.computeIfAbsent(amount + " " + RecipeBook.id(item), key -> {
            Map<String, Integer> pile = new HashMap<>(Map.of(wood, PLENTY));
            make(village, pile, item, amount, null);
            return PLENTY - pile.get(wood);
        });
    }

    // =========================================================================
    // What the desk and the hand ask
    // =========================================================================

    /** More than any order takes. */
    static final int PLENTY = 1 << 24;

    /**
     * How many of {@code item} he would take at most out of a player's hand, however many they hold. A stack too small to
     * make anything yet is taken too: the next one goes on top of it.
     */
    static int most(Item item, Map<Item, Integer> all, Village village) {
        if (wood(item)) return of(Map.of(item, PLENTY), all, all, village).takes().getOrDefault(item, 0);
        Item counted = BuildItems.counted(item);
        return Math.max(0, all.getOrDefault(counted, 0) + forMaking(lacking(all, village), village, item) - village.there(counted));
    }

    /** What he makes of {@code amount} of {@code item} out of a player's hand, of the {@code most} he would take. */
    static Map<Item, Integer> becomes(Item item, int amount, int most, Map<Item, Integer> all, Village village) {
        Map<Item, Integer> out = of(Map.of(item, amount), all, all, village).other();
        // Too few to make anything yet: what they are for.
        if (out.isEmpty()) out = of(Map.of(item, most), all, all, village).other();
        return out.isEmpty() ? of(Map.of(item, PLENTY), all, all, village.bare()).other() : out;
    }

    /**
     * What of {@code pile}, all that one player gave, no order can use: neither as it is nor to make something from.
     * What others gave or storage holds counts as if it weren't there, and a crafting table as if it were, so never too much.
     *
     * @param all what the village's orders still need, by item
     */
    static Map<Item, Integer> spare(Map<Item, Integer> pile, Map<Item, Integer> all, Village village) {
        Village alone = new Village(item -> 0, item -> 0, item -> 0, village.book(), village.stations(), village.makes(), List.of()).withTable();
        Map<Item, Integer> used = of(pile, all, all, all, alone, covered(pile, all, alone, GiveOffer::ofWood), GiveOffer::ofWood).takes();
        Map<Item, Integer> out = new LinkedHashMap<>();
        pile.forEach((item, n) -> {
            int left = n - used.getOrDefault(item, 0);
            if (left > 0) out.put(item, left);
        });
        return out;
    }

    /** {@link #other} for each of {@code needs} as if it were the only one given: what the desk says beside its row. */
    static Map<Item, Integer> each(Map<Item, Integer> pack, Map<Item, Integer> all, Map<Item, Integer> needs, Village village) {
        return each(pack, all, needs, all, village);
    }

    /** {@code first}: as in {@link #of(Map, Map, Map, Map, Village)}. */
    static Map<Item, Integer> each(Map<Item, Integer> pack, Map<Item, Integer> all, Map<Item, Integer> needs, Map<Item, Integer> first,
                                   Village village) {
        Map<Item, Integer> out = new HashMap<>();
        if (!village.makes()) return out;
        Covered covered = covered(pack, all, village, GiveOffer::wood);
        needs.forEach((item, need) -> {
            boolean ofWood = covered != null && covered.lacking().getOrDefault(item, 0) > 0;
            if (!ofWood && (!madeOfOneBlock(item) || MaterialPlanner.bases(village.book(), village.stations(), RecipeBook.id(item)).stream()
                    .noneMatch(base -> pack.getOrDefault(RecipeBook.item(base), 0) > 0))) return;
            int n = of(pack, all, Map.of(item, need), first, village, covered, GiveOffer::wood).other().getOrDefault(item, 0);
            if (n > 0) out.put(item, n);
        });
        return out;
    }

    /**
     * The stairs and slabs of {@code all} (still needed by item), with how many of each nobody gave, the Builder doesn't
     * carry and storage doesn't hold: what he would make from a player's given blocks (he uses those before the village's).
     */
    static Map<Item, Integer> lacking(Map<Item, Integer> all, Village village) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        all.forEach((item, need) -> {
            if (madeOfOneBlock(item)) out.put(item, need - village.there(item) - village.stored().applyAsInt(item));
        });
        return out;
    }

    /**
     * How many of {@code base} would make what is {@code lacking}, at vanilla ratios by the storage rooms' stations (6 for 4
     * stairs at the table, 1 for 1 at a stonecutter; slabs 3 for 6, 1 for 2). Not counted: what is needed as {@code base}
     * itself, nor what was given. None of what the Builder never makes blocks from (food, valuables, the mod's items).
     */
    static int forMaking(Map<Item, Integer> lacking, Village village, Item base) {
        if (!village.makes() || lacking.isEmpty() || RecipeBook.never(base) || RecipeBook.valuable(base)) return 0;
        String baseId = RecipeBook.id(base);
        int total = 0;
        for (Map.Entry<Item, Integer> each : lacking.entrySet()) {
            total += MaterialPlanner.baseFor(village.book(), village.stations(), RecipeBook.id(each.getKey()), baseId, each.getValue());
        }
        return total;
    }

    /**
     * The same with what goes in as it is before any is worked: 20 logs in the walls and 21 for the stairs are 41, also when
     * storage has the 20 (given ones go in first). Less what is {@code lacking} of it: that stands in a row of its own.
     */
    @Nullable
    static Map.Entry<Item, Integer> instead(Village village, Item item, int amount, Map<Item, Integer> first, Map<Item, Integer> lacking) {
        Map.Entry<Item, Integer> bring = instead(village, item, amount);
        if (bring == null) return null;
        int too = kept(first, village, bring.getKey(), 0) - lacking.getOrDefault(bring.getKey(), 0);
        return too <= 0 ? bring : Map.entry(bring.getKey(), bring.getValue() + too);
    }

    /**
     * What to bring instead of {@code amount} of {@code item}, and how many of it: logs for what is made of wood, for other
     * stairs and slabs their block. Null when only the block itself does.
     */
    @Nullable
    static Map.Entry<Item, Integer> instead(Village village, Item item, int amount) {
        if (!village.makes() || amount <= 0) return null;
        String wood = woodFor(village, item);
        if (wood != null) return Map.entry(RecipeBook.item(wood), costs(village, item, wood, amount));
        if (!madeOfOneBlock(item)) return null;
        for (String baseId : MaterialPlanner.bases(village.book(), village.stations(), RecipeBook.id(item))) {
            Item base = RecipeBook.item(baseId);
            if (RecipeBook.never(base) || RecipeBook.valuable(base)) continue;
            int count = MaterialPlanner.baseFor(village.book(), village.stations(), RecipeBook.id(item), baseId, amount);
            if (count > 0) return Map.entry(base, count);
        }
        return null;
    }
}
