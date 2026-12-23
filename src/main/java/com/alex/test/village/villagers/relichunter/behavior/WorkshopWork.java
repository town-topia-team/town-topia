package com.alex.test.village.villagers.relichunter.behavior;

import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.relichunter.BrushSupply;
import com.alex.test.village.villagers.relichunter.DigWorld;
import com.alex.test.village.villagers.relichunter.RelicFinds;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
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

/**
 * What the Relic Hunter makes at the Dig Site's crafting table and furnace,
 * in this order, when the makings are there:
 * <ol>
 *   <li>ladders from sticks, while the ladders carried and stored would not
 *       hang the pit with four to spare;</li>
 *   <li>bricks from clay balls and charcoal or coal ("Making Pots" on), up to
 *       {@link #BRICKS_KEPT}, never burning the last {@link #FUEL_LEFT} fuel;</li>
 *   <li>a decorated pot: four of one sherd first, else as many sherds as
 *       there are, bricks for the other faces; plain bricks only with
 *       "Keeping Sherds" on;</li>
 *   <li>flower pots, then brick blocks (up to {@link #BRICK_BLOCKS_KEPT}),
 *       only from bricks past the {@link #BRICKS_FOR_POTS} kept for pots.</li>
 * </ol>
 * Everything is fetched from storage first; nothing is made from items the
 * Stock tab holds back. Storage is counted once per look ({@link Stock}): this
 * runs before every block and in every "any work?" check.
 */
public final class WorkshopWork {

    private WorkshopWork() {}

    /** Bricks left for pots before any go to flower pots or brick blocks. */
    public static final int BRICKS_FOR_POTS = 32;
    /** Pots kept waiting for the merchant before more are made. */
    public static final int POTS_KEPT = 8;
    /** Flower pots kept in storage. */
    public static final int FLOWER_POTS_KEPT = 4;
    /** Clay balls baked in one go, on one coal. */
    public static final int BRICKS_PER_BATCH = 8;
    /** Ticks per brick in the furnace. */
    public static final int TICKS_PER_BRICK = 40;
    /** Ticks for one crafting table job. */
    public static final int CRAFT_TICKS = 120;
    /** No more clay is baked once the bricks carried and stored reach this. */
    public static final int BRICKS_KEPT = BRICKS_FOR_POTS + 16;
    /** Brick blocks kept in storage; none made past this. */
    public static final int BRICK_BLOCKS_KEPT = 32;
    /** Coal and charcoal together left for the smith, the cook and the miners. */
    public static final int FUEL_LEFT = 16;

    public enum Kind { LADDERS, BRICKS, POT, FLOWER_POT, BRICK_BLOCKS }

    /**
     * One job: the items it needs in the pack, the station, how long, and
     * for a pot its four faces (BRICK for a brick face).
     */
    public record Job(Kind kind, Map<Item, Integer> needs, BlockPos station, int ticks, List<Item> faces, int batches) {
        public String describe() {
            return switch (kind) {
                case LADDERS -> "make ladders";
                case BRICKS -> "bake " + needs.getOrDefault(Items.CLAY_BALL, 0) + " bricks";
                case POT -> "make a pot";
                case FLOWER_POT -> "make a flower pot";
                case BRICK_BLOCKS -> "make " + batches + " brick blocks";
            };
        }
    }

    /** The next thing to make, or null. */
    @Nullable
    public static Job next(Activity.Context ctx, DigSiteBuilding site) {
        if (!site.hasWorkshop()) return null;
        BlockPos table = site.craftingTable();
        BlockPos furnace = site.furnace();
        ProfessionSettings settings = ProfessionSettings.of(ctx.npc(), RelicHunterSettingsSchema.SCHEMA);
        boolean pots = settings.getBool(RelicHunterSettingsSchema.MAKE_POTS);
        boolean bake = settings.getBool(RelicHunterSettingsSchema.BAKE_BRICKS);
        boolean flowerPotsOn = settings.getBool(RelicHunterSettingsSchema.MAKE_FLOWER_POTS);
        boolean blocksOn = settings.getBool(RelicHunterSettingsSchema.MAKE_BRICK_BLOCKS);
        Stock stock = new Stock(ctx, pots && !settings.getBool(RelicHunterSettingsSchema.KEEP_SHERDS));

        // Ladders: what the pit would take, and four to spare.
        int rungs = DigWorld.missingRungs(ctx.level(), site).size();
        int ladders = BrushSupply.ladders(ctx.npc()) + stock.stored(Items.LADDER);
        if (ladders < rungs + 4 && stock.have(Items.STICK) >= 7) {
            return new Job(Kind.LADDERS, Map.of(Items.STICK, 7), table, CRAFT_TICKS, List.of(), 1);
        }

        if (!pots && !bake && !flowerPotsOn && !blocksOn) return null;

        // Bricks: up to a batch of clay on one charcoal or coal, while the pile
        // is small and the village keeps fuel for its other jobs.
        int clay = stock.have(Items.CLAY_BALL);
        int bricksOwned = BrushSupply.count(ctx.npc(), Items.BRICK) + stock.stored(Items.BRICK);
        int fuelOwned = BrushSupply.count(ctx.npc(), Items.COAL) + stock.stored(Items.COAL)
                + BrushSupply.count(ctx.npc(), Items.CHARCOAL) + stock.stored(Items.CHARCOAL);
        Item fuel = stock.have(Items.CHARCOAL) > 0 ? Items.CHARCOAL : stock.have(Items.COAL) > 0 ? Items.COAL : null;
        if (bake && clay > 0 && fuel != null && bricksOwned < BRICKS_KEPT && fuelOwned > FUEL_LEFT) {
            int batch = Math.min(BRICKS_PER_BATCH, clay);
            Map<Item, Integer> needs = new LinkedHashMap<>();
            needs.put(Items.CLAY_BALL, batch);
            needs.put(fuel, 1);
            return new Job(Kind.BRICKS, needs, furnace, batch * TICKS_PER_BRICK, List.of(), 1);
        }

        int bricks = stock.have(Items.BRICK);
        int potsOwned = stock.stored(Items.DECORATED_POT) + BrushSupply.count(ctx.npc(), Items.DECORATED_POT);
        if (pots && potsOwned < POTS_KEPT) {
            List<Item> faces = potFaces(stock, settings.getBool(RelicHunterSettingsSchema.KEEP_SHERDS), bricks);
            if (faces != null) {
                Map<Item, Integer> needs = new LinkedHashMap<>();
                for (Item face : faces) needs.merge(face, 1, Integer::sum);
                return new Job(Kind.POT, needs, table, CRAFT_TICKS, faces, 1);
            }
        }

        // Bricks kept back for pots only while pots are made.
        int spare = pots ? bricks - BRICKS_FOR_POTS : bricks;
        int flowerPots = stock.stored(Items.FLOWER_POT);
        if (flowerPotsOn && spare >= 3 && flowerPots < FLOWER_POTS_KEPT) {
            return new Job(Kind.FLOWER_POT, Map.of(Items.BRICK, 3), table, CRAFT_TICKS, List.of(), 1);
        }
        int blocksRoom = BRICK_BLOCKS_KEPT - stock.stored(Items.BRICKS);
        if (blocksOn && spare >= 4 && blocksRoom > 0) {
            int blocks = Math.min(Math.min(8, spare / 4), blocksRoom);
            return new Job(Kind.BRICK_BLOCKS, Map.of(Items.BRICK, blocks * 4), table, CRAFT_TICKS, List.of(), blocks);
        }
        return null;
    }

    /**
     * The four faces of the next pot, or null when there is not enough:
     * four of one sherd, else every sherd there is up to four with bricks for
     * the rest, else four bricks.
     */
    @Nullable
    private static List<Item> potFaces(Stock stock, boolean keepSherds, int bricks) {
        Map<Item, Integer> sherds = new LinkedHashMap<>();
        if (!keepSherds) {
            for (Item sherd : RelicFinds.sherds()) {
                int n = stock.have(sherd);
                if (n > 0) sherds.put(sherd, n);
            }
        }
        for (Map.Entry<Item, Integer> entry : sherds.entrySet()) {
            if (entry.getValue() >= 4) return List.of(entry.getKey(), entry.getKey(), entry.getKey(), entry.getKey());
        }
        List<Item> faces = new ArrayList<>();
        List<Map.Entry<Item, Integer>> byCount = new ArrayList<>(sherds.entrySet());
        byCount.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        for (Map.Entry<Item, Integer> entry : byCount) {
            for (int i = 0; i < entry.getValue() && faces.size() < 4; i++) faces.add(entry.getKey());
        }
        int brickFaces = 4 - faces.size();
        if (bricks < brickFaces) return null;
        for (int i = 0; i < brickFaces; i++) faces.add(Items.BRICK);
        return faces;
    }

    /**
     * What the village's storage holds of every item the workshop looks at,
     * counted in one pass over the rooms (it was one pass per item, about thirty
     * with the sherds, before every block).
     */
    private static final class Stock {
        private final Activity.Context ctx;
        private final Map<Item, Integer> stored = new HashMap<>();

        Stock(Activity.Context ctx, boolean sherds) {
            this.ctx = ctx;
            Set<Item> wanted = new HashSet<>(List.of(Items.LADDER, Items.STICK, Items.CLAY_BALL, Items.COAL,
                    Items.CHARCOAL, Items.BRICK, Items.DECORATED_POT, Items.FLOWER_POT, Items.BRICKS));
            if (sherds) wanted.addAll(RelicFinds.sherds());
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
        }

        int stored(Item item) {
            return stored.getOrDefault(item, 0);
        }

        /** Carried and fetchable. */
        int have(Item item) {
            return BrushSupply.count(ctx.npc(), item) + fetchable(ctx, item, stored(item));
        }
    }

    /** Carried and fetchable, whichever the job may use. */
    static int have(Activity.Context ctx, Item item) {
        return BrushSupply.count(ctx.npc(), item) + fetchable(ctx, item);
    }

    /** How many of {@code item} the village's storage holds. */
    static int stored(Activity.Context ctx, Item item) {
        int stored = 0;
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) {
                stored += storage.countItem(ctx.level(), item);
            }
        }
        return stored;
    }

    /**
     * What a storage trip could bring back: the rooms' stock, less what the
     * Stock tab holds back, no more than the pack has room for.
     */
    static int fetchable(Activity.Context ctx, Item item) {
        return fetchable(ctx, item, stored(ctx, item));
    }

    static int fetchable(Activity.Context ctx, Item item, int stored) {
        if (stored <= 0) return 0;
        int free = StockReserves.get(ctx.level().getServer()).free(ctx.mgr(), ctx.level(), item,
                ctx.npc().getProfession());
        ItemStack sample = new ItemStack(item);
        com.alex.test.village.tokens.VillageTokenBinding.bind(sample, ctx.mgr());
        int room = ctx.npc().getInventory().capacityFor(sample);
        return Math.min(stored, Math.min(free, room));
    }
}
