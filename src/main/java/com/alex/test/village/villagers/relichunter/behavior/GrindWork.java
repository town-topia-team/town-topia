package com.alex.test.village.villagers.relichunter.behavior;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.relichunter.BrushSupply;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the Relic Hunter grinds at the Dig Site's grindstone (2026-12-21, the
 * Quarryman's work folded in; docs/features/relic-hunter/2026-12-21-quarryman-into-relic-hunter.plan.md):
 * stone into gravel, gravel or sandstone into sand, red sandstone into red
 * sand, two gravel into a flint. Each product is made up to its limit, counted
 * in storage and the pack; a stone is used only past what is kept of it, and
 * nothing the Stock tab holds back. The product made longest ago goes first.
 *
 * <p>Numbers as the add-on had them ({@link RelicHunterBalance}: 8 made at a
 * time, 12 from Strong Back; 50 ticks an item, gravel into sand twice as fast
 * from Fine Sand; Sifter and Deep Seams finds in {@link #extras}). The limits,
 * which stones, and how many of each are left come from the hunter's
 * Grindstone settings tab ({@link RelicHunterSettingsSchema}), read fresh in {@link #next}.
 */
public final class GrindWork {

    private GrindWork() {}

    public enum Product {
        GRAVEL(Items.GRAVEL, RelicHunterSettingsSchema.GRIND_GRAVEL),
        SAND(Items.SAND, RelicHunterSettingsSchema.GRIND_SAND),
        RED_SAND(Items.RED_SAND, RelicHunterSettingsSchema.GRIND_RED_SAND),
        FLINT(Items.FLINT, RelicHunterSettingsSchema.GRIND_FLINT);

        final Item item;
        /** The setting: made up to this many, stored and carried; 0 makes none. */
        final String limitSetting;

        Product(Item item, String limitSetting) {
            this.item = item;
            this.limitSetting = limitSetting;
        }
    }

    /** {@code inCount} of {@code in} give {@code outCount} of the product. */
    record Recipe(Product product, Item in, int inCount, int outCount) {}

    /** In the add-on's order: for sand, gravel before sandstone. */
    private static final List<Recipe> RECIPES = List.of(
            new Recipe(Product.SAND, Items.GRAVEL, 1, 1),
            new Recipe(Product.SAND, Items.SANDSTONE, 1, 4),
            new Recipe(Product.RED_SAND, Items.RED_SANDSTONE, 1, 4),
            new Recipe(Product.FLINT, Items.GRAVEL, 2, 1),
            new Recipe(Product.GRAVEL, Items.COBBLESTONE, 1, 1),
            new Recipe(Product.GRAVEL, Items.COBBLED_DEEPSLATE, 1, 1),
            new Recipe(Product.GRAVEL, Items.TUFF, 1, 1),
            new Recipe(Product.GRAVEL, Items.ANDESITE, 1, 1),
            new Recipe(Product.GRAVEL, Items.DIORITE, 1, 1),
            new Recipe(Product.GRAVEL, Items.GRANITE, 1, 1));

    /**
     * The stones: each ground only when on in "Stone it grinds", and only past
     * its "to leave" setting. Gravel is not a stone here: it is used down to
     * what the Stock tab holds back, as the add-on did.
     */
    private static final Set<Item> STONES = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.TUFF,
            Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.SANDSTONE, Items.RED_SANDSTONE);

    /** When each hunter last made each product. Memory only, server thread only; one small map per hunter. */
    private static final Map<UUID, Map<Product, Long>> LAST_MADE = new HashMap<>();

    /**
     * One batch: {@code sets} times the recipe, at the grindstone, how long, and
     * how many of the stone still have to be fetched.
     */
    public record Job(Recipe recipe, int sets, BlockPos station, int ticks, int fetch) {
        public Map<Item, Integer> needs() { return Map.of(recipe.in(), recipe.inCount() * sets); }

        public ItemStack made() { return new ItemStack(recipe.product().item, recipe.outCount() * sets); }

        public Item input() { return recipe.in(); }

        public String describe() {
            return "grind " + recipe.outCount() * sets + " " + switch (recipe.product()) {
                case GRAVEL -> "gravel";
                case SAND -> "sand";
                case RED_SAND -> "red sand";
                case FLINT -> "flint";
            };
        }
    }

    /**
     * The next batch, or null: no grindstone, every product at its limit, or no
     * stone to spare.
     */
    @Nullable
    public static Job next(Activity.Context ctx, DigSiteBuilding site) {
        BlockPos station = site.grindstone();
        if (station == null) return null;
        int level = ctx.brain().relicHunterSkillLevel();
        ProfessionSettings settings = ProfessionSettings.of(ctx.npc(), RelicHunterSettingsSchema.SCHEMA);
        Map<Item, Integer> stored = countStorage(ctx);
        Map<Product, Long> made = LAST_MADE.getOrDefault(ctx.npc().getNpcId(), Map.of());
        List<Product> order = new ArrayList<>(List.of(Product.values()));
        order.sort((a, b) -> Long.compare(made.getOrDefault(a, -1L), made.getOrDefault(b, -1L)));
        for (Product product : order) {
            int have = stored.getOrDefault(product.item, 0) + BrushSupply.count(ctx.npc(), product.item);
            int wanted = settings.getInt(product.limitSetting) - have;
            if (wanted <= 0) continue;
            for (Recipe recipe : RECIPES) {
                if (recipe.product() != product) continue;
                Job job = batch(ctx, settings, level, recipe, wanted, stored, station);
                if (job != null) return job;
            }
        }
        return null;
    }

    @Nullable
    private static Job batch(Activity.Context ctx, ProfessionSettings settings, int level, Recipe recipe,
                             int wanted, Map<Item, Integer> stored, BlockPos station) {
        Item in = recipe.in();
        int inStore = stored.getOrDefault(in, 0);
        int spare = inStore;
        if (STONES.contains(in)) {
            String id = BuiltInRegistries.ITEM.getKey(in).toString();
            if (!settings.isAllowed(RelicHunterSettingsSchema.GRIND_STONES, id)) return null;
            int left = Math.max(0, settings.getInt(RelicHunterSettingsSchema.stoneLeftId(id)));
            spare = Math.max(0, inStore - left);
        }
        int carried = BrushSupply.count(ctx.npc(), in);
        int fetchable = Math.min(spare, WorkshopWork.fetchable(ctx, in, inStore));
        int sets = Math.max(1, RelicHunterBalance.grindBatch(level) / recipe.outCount());
        sets = Math.min(sets, (carried + fetchable) / recipe.inCount());
        sets = Math.min(sets, (wanted + recipe.outCount() - 1) / recipe.outCount());
        if (sets < 1) return null;
        int fetch = Math.max(0, sets * recipe.inCount() - carried);
        int ticks = sets * Math.max(recipe.inCount(), recipe.outCount()) * RelicHunterBalance.GRIND_TICKS_PER_ITEM;
        // Fine Sand: gravel into sand twice as fast.
        if (gravelIntoSand(recipe) && level >= RelicHunterBalance.FINE_SAND_LEVEL) ticks /= 2;
        return new Job(recipe, sets, station, Math.max(20, ticks), fetch);
    }

    private static boolean gravelIntoSand(Recipe recipe) {
        return recipe.product() == Product.SAND && recipe.in() == Items.GRAVEL;
    }

    /**
     * What turns up besides the batch, rolled once per item ground: Sifter
     * (flint and clay from gravel into sand; coal making sand, red sand or
     * gravel) and Deep Seams (iron and gold nuggets, now and then a diamond).
     */
    public static List<ItemStack> extras(Job job, int level, net.minecraft.util.RandomSource random) {
        Map<Item, Integer> found = new java.util.LinkedHashMap<>();
        Recipe recipe = job.recipe();
        boolean sifter = level >= RelicHunterBalance.SIFTER_LEVEL;
        boolean seams = level >= RelicHunterBalance.DEEP_SEAMS_LEVEL;
        double coal = !sifter ? 0.0
                : recipe.product() == Product.SAND || recipe.product() == Product.RED_SAND
                ? RelicHunterBalance.SIFT_COAL_SAND
                : recipe.product() == Product.GRAVEL ? RelicHunterBalance.SIFT_COAL_GRAVEL : 0.0;
        for (int i = 0; i < job.sets(); i++) {
            if (sifter && gravelIntoSand(recipe)) {
                if (random.nextDouble() < RelicHunterBalance.SIFT_FLINT) found.merge(Items.FLINT, 1, Integer::sum);
                if (random.nextDouble() < RelicHunterBalance.SIFT_CLAY) found.merge(Items.CLAY_BALL, 1, Integer::sum);
            }
            if (random.nextDouble() < coal) found.merge(Items.COAL, 1, Integer::sum);
            if (seams) {
                if (random.nextDouble() < RelicHunterBalance.SEAM_IRON) found.merge(Items.IRON_NUGGET, 1, Integer::sum);
                if (random.nextDouble() < RelicHunterBalance.SEAM_GOLD) found.merge(Items.GOLD_NUGGET, 1, Integer::sum);
                if (random.nextDouble() < RelicHunterBalance.SEAM_DIAMOND) found.merge(Items.DIAMOND, 1, Integer::sum);
            }
        }
        List<ItemStack> stacks = new ArrayList<>();
        found.forEach((item, count) -> stacks.add(new ItemStack(item, count)));
        return stacks;
    }

    /** A batch was ground: that product waits behind the others next time. */
    public static void made(Activity.Context ctx, Job job) {
        LAST_MADE.computeIfAbsent(ctx.npc().getNpcId(), id -> new EnumMap<>(Product.class))
                .put(job.recipe().product(), ctx.level().getGameTime());
    }

    /** Every item this work looks at, counted in one pass over the storage rooms. */
    private static Map<Item, Integer> countStorage(Activity.Context ctx) {
        Set<Item> wanted = new HashSet<>();
        for (Recipe recipe : RECIPES) {
            wanted.add(recipe.in());
            wanted.add(recipe.product().item);
        }
        Map<Item, Integer> stored = new HashMap<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (var chest : storage.inventories(ctx.level())) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (stack.isEmpty() || !wanted.contains(stack.getItem())
                            || !storage.mayUse(ctx.level(), stack)) continue;
                    stored.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }
        return stored;
    }
}
