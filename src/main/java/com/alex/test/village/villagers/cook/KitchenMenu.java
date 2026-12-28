package com.alex.test.village.villagers.cook;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.building.KitchenStations;
import com.alex.test.village.villagers.cook.CookPlanner.Pantry;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.cook.behavior.CookActivity.Recipe;
import com.alex.test.village.villagers.cook.settings.CookSettings;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tradesman.settings.TradesmanSalePolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the Menu page and the Kitchen window show beside their switches: for every dish how many
 * are ready, how many the cooks could make, what is missing and who loves it, and the tips for the
 * whole kitchen, best first. Worked out on the server when the window opens, and sent with it.
 * {@code yours}: ingredients in storage that are a player's own, which the cook leaves alone.
 * {@code days}: how long the cooked food feeds the village.
 */
public record KitchenMenu(List<Line> lines, List<Tip> tips, List<Item> yours, float days) {

    /** What a dish is missing apart from ingredients. */
    public enum Needs { NOTHING, TABLE, STOVE, FUEL }

    /**
     * One dish. {@code ready}: cooked and there; {@code possible}: how many more the ingredients
     * would make, whether it is switched on or not; {@code missing}: ingredients there are too
     * few of for even one batch; {@code lovedBy}: up to {@link #NAMES} villagers whose favourite
     * it is, of {@code lovers} in all.
     */
    public record Line(Item dish, int ready, int possible, List<Item> missing, Needs needs,
                       List<String> lovedBy, int lovers) {}

    /** TABLE: there is none; TABLES: one more, as the cooks often wait for one ({@link KitchenQueue}). */
    public enum TipKind { NONE, INGREDIENTS, MORE, FUEL, CAMPFIRE, SMOKER, TABLE, TABLES, COOK, STORAGE }

    /**
     * The one change that helps most; with INGREDIENTS, what is missing and the dishes it adds; with MORE, what there
     * is too little of and the dish it is for.
     */
    public record Tip(TipKind kind, List<Item> items, List<Item> dishes) {
        static final Tip NONE = new Tip(TipKind.NONE, List.of(), List.of());

        /** What it is about: a second tip about the same is not given ({@link KitchenTips}). */
        private Set<Object> about() {
            return switch (kind) {
                case INGREDIENTS -> new HashSet<>(items);
                // Two answers to one question: something better to cook on.
                case CAMPFIRE, SMOKER -> Set.of(TipKind.SMOKER);
                default -> Set.of(kind);
            };
        }
    }

    public static final KitchenMenu EMPTY = new KitchenMenu(List.of(), List.of(), List.of(), 0);

    /** The tip that helps most. */
    public Tip tip() {
        return tips.isEmpty() ? Tip.NONE : tips.get(0);
    }

    /** Tips given at most. */
    private static final int MOST_TIPS = 5;

    /** Names on a dish's hover text; the rest is a number. */
    private static final int NAMES = 3;
    /** A tip is only given when the village would eat this much better (of 3, {@link KitchenOutlook#score}). */
    private static final double WORTH_A_TIP = 0.12;
    /** Storage further than this many ticks there and back is worth a tip; as near as {@link #NEAR_TRIP} would help. */
    private static final double FAR_TRIP = 600.0;
    private static final double NEAR_TRIP = 300.0;
    /** Coal for the "with fuel" question. */
    private static final int SOME_COAL = 32;
    /** Missing more than this many ingredients is no tip: too much to ask for at once. */
    private static final int MOST_MISSING = 2;

    // ------------------------------------------------------------- made on the server

    /** The menu of {@code cook}'s village; {@link #EMPTY} when it has none. */
    public static KitchenMenu of(NpcEntity cook) {
        if (cook.getProfession() != Profession.COOK || !(cook.level() instanceof ServerLevel level)) return EMPTY;
        VillageManager village = TradesmanSalePolicy.villageOf(cook);
        VillagerModel model = village == null ? null : village.getModel(cook.getNpcId());
        if (model == null) return EMPTY;
        Activity.Context ctx = new Activity.Context(model.brain(), model, village, level, cook);
        return of(village, CookSettings.of(cook), CookActivity.shownPantry(ctx), CookActivity.playersIngredients(ctx),
                model.brain().cookSkillLevel(), level.getGameTime(), false);
    }

    /**
     * The menu of {@code village} with no cook at hand, for its Kitchen window; its storage must be
     * loaded. With no cook at work the tips are for the first one it gets.
     */
    public static KitchenMenu of(VillageManager village, ServerLevel level) {
        int levels = 0;
        int cooks = 0;
        for (VillagerModel villager : village.getVillagers()) {
            NpcEntity body = villager.puppet();
            if (body == null || body.getProfession() != Profession.COOK) continue;
            levels += villager.brain().cookSkillLevel();
            cooks++;
        }
        return of(village, CookSettings.shared(village), CookActivity.pantry(village, level),
                CookActivity.playersIngredients(village, level), cooks == 0 ? 1 : levels / cooks, level.getGameTime(), true);
    }

    private static KitchenMenu of(VillageManager village, CookSettings settings, Pantry pantry, Set<Item> yours,
                                  int level, long now, boolean forWindow) {
        VillageKitchens standing = VillageKitchens.of(village);
        // The window says what is wrong with a kitchen that does not stand. Its stove and table may well be there, so
        // it must not ask for them: no word on stations, and no tips before the room is put right.
        boolean broken = forWindow && standing == null;
        KitchenStations kitchen = standing != null ? standing
                : new NoKitchen(broken ? List.of(BlockPos.ZERO) : List.of());

        Map<Item, List<String>> lovers = new HashMap<>();
        int cooks = 0;
        for (VillagerModel villager : village.getVillagers()) {
            Item favourite = villager.brain().needs().diet.favourite();
            if (favourite != null) {
                lovers.computeIfAbsent(favourite, item -> new ArrayList<>()).add(VillageManager.displayName(villager));
            }
            NpcEntity body = villager.puppet();
            if (body != null && body.getProfession() == Profession.COOK && CookSettings.of(body).works()) cooks++;
        }
        if (forWindow) cooks = Math.max(1, cooks);

        List<Line> lines = new ArrayList<>();
        Pantry shelves = pantry.shelves();
        for (Recipe recipe : CookActivity.recipes()) {
            List<String> loved = lovers.getOrDefault(recipe.result(), List.of());
            lines.add(new Line(recipe.result(), shelves.have(recipe.result()),
                    CookPlanner.possible(shelves, settings, recipe) * recipe.outputPerBatch(),
                    CookPlanner.missing(shelves, settings, recipe), needs(kitchen, shelves, settings, recipe),
                    loved.stream().limit(NAMES).toList(), loved.size()));
        }
        int people = village.getVillagers().size();
        double days = people <= 0 ? 0 : CookPlanner.shelf(kitchen, pantry, settings, level, Set.of()).days();
        int tables = kitchen.getCraftingTablePositions().size();
        // Seen, not reckoned like the others, and only while food runs short: with plenty of it a wait costs nothing.
        boolean queue = tables > 0 && cooks > tables && days < KitchenBrain.DAYS_READY
                && KitchenQueue.oftenWaits(village.getVillageId(), now, tables);
        return new KitchenMenu(List.copyOf(lines),
                broken ? List.of() : tips(kitchen, pantry, settings, level, cooks, people, days, queue),
                yours.stream().sorted(Comparator.comparingInt(Item::getId)).toList(), (float) days);
    }

    private static Needs needs(KitchenStations kitchen, Pantry shelves, CookSettings settings, Recipe recipe) {
        if (!recipe.needsFurnace()) return kitchen.getCraftingTablePos() == null ? Needs.TABLE : Needs.NOTHING;
        if (CookPlanner.pickHeat(kitchen, recipe, true) == null) return Needs.STOVE;
        boolean fuel = CookPlanner.fuelSmelts(shelves, settings, recipe, 1) >= 1;
        return CookPlanner.pickHeat(kitchen, recipe, fuel) == null ? Needs.FUEL : Needs.NOTHING;
    }

    // ------------------------------------------------------------- the tip

    /** One "what if": the kitchen, pantry, trip and cooks as they would be then. */
    private record Case(Tip tip, KitchenStations kitchen, Pantry pantry, double trip, int cooks) {}

    /** {@code queue}: the cooks often wait for a crafting table. */
    private static List<Tip> tips(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level, int cooks,
                                  int people, double days, boolean queue) {
        if (people <= 0 || cooks <= 0) return List.of();
        List<Case> cases = new ArrayList<>();
        double trip = pantry.trip();
        boolean oven = kitchen.getHeatPos(HeatSource.SMOKER) != null || kitchen.getHeatPos(HeatSource.FURNACE) != null;
        if (oven) {
            Pantry fuelled = pantry.copy();
            fuelled.add(Items.COAL, SOME_COAL);
            cases.add(new Case(just(TipKind.FUEL), kitchen, fuelled, trip, cooks));
        }
        if (kitchen.getHeatPos(HeatSource.CAMPFIRE) == null && !oven) {
            cases.add(new Case(just(TipKind.CAMPFIRE), new With(kitchen, HeatSource.CAMPFIRE), pantry, trip, cooks));
        }
        if (kitchen.getHeatPos(HeatSource.SMOKER) == null) {
            cases.add(new Case(just(TipKind.SMOKER), new With(kitchen, HeatSource.SMOKER), pantry, trip, cooks));
        }
        if (kitchen.getCraftingTablePos() == null) {
            cases.add(new Case(just(TipKind.TABLE), new With(kitchen, null), pantry, trip, cooks));
        }
        for (Set<Item> missing : missingSets(pantry.shelves(), settings)) {
            Pantry stocked = pantry.copy();
            List<Item> dishes = new ArrayList<>();
            for (Recipe recipe : CookActivity.recipes()) {
                if (!mayTip(recipe, settings)) continue;
                List<Item> lacks = CookPlanner.missing(pantry.shelves(), settings, recipe);
                if (lacks.isEmpty() || !missing.containsAll(lacks)) continue;
                dishes.add(recipe.result());
                // About one of the dish for each villager.
                for (Item item : lacks) {
                    int want = recipe.inputsPerBatch().get(item) * Math.max(4, people);
                    stocked.add(item, Math.max(0, want - stocked.count(item)));
                }
            }
            cases.add(new Case(new Tip(TipKind.INGREDIENTS, List.copyOf(missing), dishes), kitchen, stocked, trip, cooks));
        }
        // The simplest help of all: more of what there already is, as long as the food does not last two days.
        if (days < KitchenBrain.DAYS_READY) {
            for (Recipe recipe : CookActivity.recipes()) {
                if (!mayTip(recipe, settings) || needs(kitchen, pantry.shelves(), settings, recipe) != Needs.NOTHING
                        || !CookPlanner.missing(pantry.shelves(), settings, recipe).isEmpty()) continue;
                Pantry stocked = pantry.copy();
                List<Item> few = new ArrayList<>();
                // Enough to feed everyone these two days: one dish each is soon eaten, and would look like no help.
                int batches = (int) Math.ceil(people * KitchenBrain.DAYS_READY * KitchenBrain.NUTRITION_A_DAY
                        / Math.max(1, recipe.nutrition() * recipe.outputPerBatch()));
                for (Map.Entry<Item, Integer> part : recipe.inputsPerBatch().entrySet()) {
                    int lacks = part.getValue() * Math.max(4, batches) - stocked.count(part.getKey());
                    if (lacks <= 0 || CookPlanner.isSideJob(part.getKey())) continue;
                    stocked.add(part.getKey(), lacks);
                    few.add(part.getKey());
                }
                if (few.isEmpty()) continue;
                cases.add(new Case(new Tip(TipKind.MORE, List.copyOf(few), List.of(recipe.result())), kitchen, stocked, trip, cooks));
            }
        }
        cases.add(new Case(just(TipKind.COOK), kitchen, pantry, trip, cooks + 1));
        if (trip > FAR_TRIP) cases.add(new Case(just(TipKind.STORAGE), kitchen, pantry, NEAR_TRIP, cooks));

        double now = score(new Case(Tip.NONE, kitchen, pantry, trip, cooks), settings, level, people);
        List<KitchenTips.Idea<Tip>> ideas = new ArrayList<>();
        for (Case change : cases) {
            ideas.add(new KitchenTips.Idea<>(change.tip(), score(change, settings, level, people), change.tip().about()));
        }
        List<Tip> tips = KitchenTips.pick(now, WORTH_A_TIP, queue ? MOST_TIPS - 1 : MOST_TIPS, ideas);
        // First: it costs next to nothing, and one more cook would only wait as well.
        if (queue) tips.add(0, just(TipKind.TABLES));
        return tips;
    }

    private static Tip just(TipKind kind) {
        return new Tip(kind, List.of(), List.of());
    }

    private static double score(Case change, CookSettings settings, int level, int people) {
        Pantry shelves = change.pantry().shelves();
        return KitchenOutlook.score(people, Math.max(0, shelves.count(Items.WHEAT) - shelves.kept()),
                CookPlanner.shelf(change.kitchen(), change.pantry(), settings, level, Set.of()).dishes(),
                change.trip(), change.cooks(), CookBalance.batchesPerVisit(level), CookBalance.carryItems(level));
    }

    /** What the dishes on the Menu are missing, each combination once: only what villagers can bring. */
    private static Set<Set<Item>> missingSets(Pantry shelves, CookSettings settings) {
        Set<Set<Item>> sets = new LinkedHashSet<>();
        for (Recipe recipe : CookActivity.recipes()) {
            if (!mayTip(recipe, settings)) continue;
            List<Item> missing = CookPlanner.missing(shelves, settings, recipe);
            if (!missing.isEmpty() && missing.size() <= MOST_MISSING) sets.add(new LinkedHashSet<>(missing));
        }
        return sets;
    }

    private static boolean mayTip(Recipe recipe, CookSettings settings) {
        KitchenBrain.Kind kind = CookPlanner.kind(recipe.result());
        return (kind == KitchenBrain.Kind.MEAL || kind == KitchenBrain.Kind.BREAD)
                && settings.allowsRecipe(recipe.result()) && CookPlanner.villageGrows(recipe);
    }

    /** A kitchen with one station more: {@code heat}, or a crafting table for null. */
    private record With(KitchenStations kitchen, @Nullable HeatSource heat) implements KitchenStations {
        @Override
        @Nullable
        public BlockPos getHeatPos(HeatSource kind) {
            return kind == heat ? BlockPos.ZERO : kitchen.getHeatPos(kind);
        }

        @Override
        @Nullable
        public BlockPos getCraftingTablePos() {
            return heat == null ? BlockPos.ZERO : kitchen.getCraftingTablePos();
        }

        @Override
        public List<BlockPos> getHeatPositions(HeatSource kind) {
            return kind == heat ? List.of(BlockPos.ZERO) : kitchen.getHeatPositions(kind);
        }

        @Override
        public List<BlockPos> getCraftingTablePositions() {
            return heat == null ? List.of(BlockPos.ZERO) : kitchen.getCraftingTablePositions();
        }
    }

    /** A village whose kitchen is gone or not finished: with nothing in it, or taken as if it had everything. */
    private record NoKitchen(List<BlockPos> stations) implements KitchenStations {
        @Override
        @Nullable
        public BlockPos getHeatPos(HeatSource kind) {
            return getCraftingTablePos();
        }

        @Override
        @Nullable
        public BlockPos getCraftingTablePos() {
            return stations.isEmpty() ? null : stations.get(0);
        }

        @Override
        public List<BlockPos> getHeatPositions(HeatSource kind) {
            return stations;
        }

        @Override
        public List<BlockPos> getCraftingTablePositions() {
            return stations;
        }
    }

    // ------------------------------------------------------------- sent to the player

    @Nullable
    public Line line(String dishId) {
        for (Line line : lines) {
            if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(line.dish()).toString().equals(dishId)) return line;
        }
        return null;
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeCollection(lines, (buf, line) -> {
            writeItem(buf, line.dish());
            buf.writeVarInt(line.ready());
            buf.writeVarInt(line.possible());
            buf.writeCollection(line.missing(), KitchenMenu::writeItem);
            buf.writeEnum(line.needs());
            buf.writeCollection(line.lovedBy(), FriendlyByteBuf::writeUtf);
            buf.writeVarInt(line.lovers());
        });
        buffer.writeCollection(tips, (buf, tip) -> {
            buf.writeEnum(tip.kind());
            buf.writeCollection(tip.items(), KitchenMenu::writeItem);
            buf.writeCollection(tip.dishes(), KitchenMenu::writeItem);
        });
        buffer.writeCollection(yours, KitchenMenu::writeItem);
        buffer.writeFloat(days);
    }

    public static KitchenMenu read(FriendlyByteBuf buffer) {
        List<Line> lines = buffer.readCollection(ArrayList::new, buf -> new Line(readItem(buf), buf.readVarInt(),
                buf.readVarInt(), readItems(buf), buf.readEnum(Needs.class),
                buf.readCollection(ArrayList::new, FriendlyByteBuf::readUtf), buf.readVarInt()));
        List<Tip> tips = buffer.readCollection(ArrayList::new, buf ->
                new Tip(buf.readEnum(TipKind.class), readItems(buf), readItems(buf)));
        return new KitchenMenu(lines, tips, readItems(buffer), buffer.readFloat());
    }

    public static void writeItem(FriendlyByteBuf buffer, Item item) {
        buffer.writeVarInt(Item.getId(item));
    }

    public static Item readItem(FriendlyByteBuf buffer) {
        return Item.byId(buffer.readVarInt());
    }

    private static List<Item> readItems(FriendlyByteBuf buffer) {
        return buffer.readCollection(ArrayList::new, KitchenMenu::readItem);
    }
}
