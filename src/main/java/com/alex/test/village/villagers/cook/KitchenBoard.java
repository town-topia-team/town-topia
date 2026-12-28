package com.alex.test.village.villagers.cook;

import com.alex.test.village.villagers.cook.CookPlanner.Plan;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The slate in the kitchen: what each cook has set out to make, what it has made and not put in
 * storage yet, and the dishes it leaves for a while because something for them could not be
 * fetched. So two cooks do not make the same dish twice over, and what a cook carries for its
 * dishes is known to be neither its lunch nor something to put back.
 *
 * <p>In memory only, on the server's thread, by villager. A reload wipes it: at worst a cook
 * puts its ingredients back once and starts a new list.
 */
public final class KitchenBoard {

    /** A list nobody has worked on for this long is forgotten: a meal or a talk is shorter. */
    private static final long LIST_TICKS = 2_400L;
    /** How long a dish is left after its ingredient could not be fetched. */
    public static final long LEAVE_TICKS = 1_200L;

    private static final class Slate {
        final UUID village;
        List<Plan> list = List.of();
        long touched;
        final Map<Item, Integer> made = new HashMap<>();
        /** Of {@link #made}: for a Stock tab order, so the player's. */
        final Map<Item, Integer> ordered = new HashMap<>();
        final Map<Item, Long> left = new HashMap<>();

        Slate(UUID village) {
            this.village = village;
        }
    }

    private static final Map<UUID, Slate> SLATES = new HashMap<>();

    private KitchenBoard() {}

    /** The world closed. */
    public static void clear() {
        SLATES.clear();
    }

    /** Wipes all that is noted about {@code cook}; returns the list it had, however old. */
    public static List<Plan> forget(UUID cook) {
        Slate slate = SLATES.remove(cook);
        return slate == null ? List.of() : slate.list;
    }

    private static Slate slate(UUID village, UUID cook) {
        Slate slate = SLATES.get(cook);
        if (slate == null || !slate.village.equals(village)) {
            slate = new Slate(village);
            SLATES.put(cook, slate);
        }
        return slate;
    }

    // ---------------------------------------------------------------- the list

    /** {@code cook}'s dishes still to make; an empty list wipes it. */
    public static void write(UUID village, UUID cook, List<Plan> list, long now) {
        Slate slate = slate(village, cook);
        slate.list = List.copyOf(list);
        slate.touched = now;
    }

    /**
     * {@code cook} is at work, whatever it is doing for its list: a long walk to storage or a wait
     * for a busy stove is no reason to forget it. One already forgotten stays forgotten.
     */
    public static void touch(UUID cook, long now) {
        Slate slate = SLATES.get(cook);
        if (slate != null && now - slate.touched <= LIST_TICKS && now >= slate.touched) slate.touched = now;
    }

    /** What {@code cook} is still to make, or nothing when it stopped working on it. */
    public static List<Plan> list(UUID cook, long now) {
        Slate slate = SLATES.get(cook);
        return slate == null || now - slate.touched > LIST_TICKS || now < slate.touched ? List.of() : slate.list;
    }

    /**
     * What {@code cook} must carry for its list: every input the list does not make itself (a
     * stew's bowls and a pie's sugar are made on the way).
     */
    public static Map<Item, Integer> needs(List<Plan> list) {
        Map<Item, Integer> needs = new LinkedHashMap<>();
        Map<Item, Integer> onTheWay = new HashMap<>();
        for (Plan plan : list) {
            for (Map.Entry<Item, Integer> input : plan.recipe().inputsPerBatch().entrySet()) {
                int wanted = input.getValue() * plan.batches();
                int ready = Math.min(wanted, onTheWay.getOrDefault(input.getKey(), 0));
                if (ready > 0) onTheWay.merge(input.getKey(), -ready, Integer::sum);
                if (wanted > ready) needs.merge(input.getKey(), wanted - ready, Integer::sum);
            }
            if (CookPlanner.isSideJob(plan.recipe().result()) && plan.recipe().result() != Items.CHARCOAL) {
                onTheWay.merge(plan.recipe().result(), plan.batches() * plan.recipe().outputPerBatch(), Integer::sum);
            }
        }
        return needs;
    }

    /** The dishes of {@code list} that cannot be made without {@code item}, straight or through bowls and sugar. */
    public static Set<Item> dishesWith(List<Plan> list, Item item) {
        Set<Item> lost = new HashSet<>(Set.of(item));
        Set<Item> dishes = new HashSet<>();
        for (Plan plan : list) {
            if (plan.recipe().inputsPerBatch().keySet().stream().noneMatch(lost::contains)) continue;
            Item result = plan.recipe().result();
            if (CookPlanner.isSideJob(result) && result != Items.CHARCOAL) lost.add(result);
            else dishes.add(result);
        }
        return dishes;
    }

    /** {@code plan}'s dish, or the dishes it is made for when it is bowls, planks or sugar. */
    public static Set<Item> dishesOf(List<Plan> list, Plan plan) {
        Item result = plan.recipe().result();
        return CookPlanner.isSideJob(result) && result != Items.CHARCOAL ? dishesWith(list, result) : Set.of(result);
    }

    // ---------------------------------------------------------------- made, not in storage yet

    public static void made(UUID village, UUID cook, Item dish, int count, boolean ordered) {
        if (CookPlanner.isSideJob(dish)) return;
        Slate slate = slate(village, cook);
        slate.made.merge(dish, count, Integer::sum);
        if (ordered) slate.ordered.merge(dish, count, Integer::sum);
    }

    /** {@code cook} was at storage: what it made is on the shelf now. */
    public static void banked(UUID cook) {
        Slate slate = SLATES.get(cook);
        if (slate == null) return;
        slate.made.clear();
        slate.ordered.clear();
    }

    /** Dishes {@code cook} made and still carries, by dish. */
    public static Map<Item, Integer> madeBy(UUID cook) {
        Slate slate = SLATES.get(cook);
        return slate == null ? Map.of() : slate.made;
    }

    /**
     * What the village's cooks but {@code me} have made and not put in storage yet, the player's orders aside: what a
     * window may call ready. What is only on their lists ({@link #others}) is not.
     */
    public static Map<Item, Integer> onTheWay(UUID village, @Nullable UUID me, long now) {
        Map<Item, Integer> made = new HashMap<>();
        for (Map.Entry<UUID, Slate> entry : SLATES.entrySet()) {
            Slate slate = entry.getValue();
            if (entry.getKey().equals(me) || !slate.village.equals(village)) continue;
            if (now - slate.touched > LIST_TICKS || now < slate.touched) continue;
            slate.made.forEach((dish, count) -> made.merge(dish, count - slate.ordered.getOrDefault(dish, 0), Integer::sum));
        }
        return made;
    }

    /** What the village's other cooks are making or bringing to storage: as good as on the shelf. */
    public static Map<Item, Integer> others(UUID village, @Nullable UUID me, long now) {
        Map<Item, Integer> coming = new HashMap<>();
        for (Map.Entry<UUID, Slate> entry : SLATES.entrySet()) {
            Slate slate = entry.getValue();
            if (entry.getKey().equals(me) || !slate.village.equals(village)) continue;
            if (now - slate.touched > LIST_TICKS || now < slate.touched) continue;
            for (Plan plan : slate.list) {
                // An order is the player's own, not the shelf's.
                if (plan.order() != null || CookPlanner.isSideJob(plan.recipe().result())) continue;
                coming.merge(plan.recipe().result(), plan.batches() * plan.recipe().outputPerBatch(), Integer::sum);
            }
            slate.made.forEach((dish, count) ->
                    coming.merge(dish, count - slate.ordered.getOrDefault(dish, 0), Integer::sum));
        }
        return coming;
    }

    // ---------------------------------------------------------------- dishes left alone

    /** {@code cook} could not get what {@code dish} needs: another dish first, this one later. */
    public static void leave(UUID village, UUID cook, Item dish, long now) {
        slate(village, cook).left.put(dish, now + LEAVE_TICKS);
    }

    /** The dishes {@code cook} leaves alone for now. */
    public static Set<Item> left(UUID cook, long now) {
        Slate slate = SLATES.get(cook);
        if (slate == null || slate.left.isEmpty()) return Set.of();
        slate.left.values().removeIf(until -> until <= now || until > now + LEAVE_TICKS);
        return slate.left.isEmpty() ? Set.of() : new HashSet<>(slate.left.keySet());
    }

}
