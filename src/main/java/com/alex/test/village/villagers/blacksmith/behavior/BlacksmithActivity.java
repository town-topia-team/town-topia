package com.alex.test.village.villagers.blacksmith.behavior;

import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillagerModel;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingBubble;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.ForgeBuilding;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.blacksmith.BlacksmithBalance;
import com.alex.test.village.villagers.blacksmith.ForgeBill;
import com.alex.test.village.villagers.blacksmith.ForgeFuel;
import com.alex.test.village.villagers.blacksmith.ForgeOrder;
import com.alex.test.village.villagers.blacksmith.ForgeOrderBook;
import com.alex.test.village.villagers.blacksmith.ForgeOrderBook.ToolKind;
import com.alex.test.village.villagers.blacksmith.ForgeRecycling;
import com.alex.test.village.villagers.blacksmith.ForgeSavings;
import com.alex.test.village.villagers.blacksmith.ForgeTips;
import com.alex.test.village.villagers.blacksmith.GearMending;
import com.alex.test.village.villagers.blacksmith.MendingRules;
import com.alex.test.village.villagers.blacksmith.IronWatch;
import com.alex.test.village.villagers.blacksmith.SmithClips;
import com.alex.test.village.villagers.blacksmith.SmithPlace;
import com.alex.test.village.villagers.blacksmith.settings.BlacksmithSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.BookFitting;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.supplies.BucketNeeds;
import com.alex.test.village.villagers.supplies.GoldNeeds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BlastFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SmithingTableBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Blacksmith's working day: keep the village equipped, and melt down what
 * it no longer uses.
 *
 * <p>Each pass builds a short queue of jobs from what the village actually
 * needs, most urgent first (see {@link Planner}):
 * <ol>
 *   <li>someone's tool is missing or down to its last quarter -- the
 *       replacement goes to storage before the old one breaks;</li>
 *   <li>old things that waited a day unclaimed are melted down ({@link ForgeRecycling}):
 *       metal, gems and leather here, wood and stone after everything else;</li>
 *   <li>shears, brushes and a bucket for the wash cauldrons;</li>
 *   <li>shields, armour and better tools, in one fixed order for each
 *       material; the next piece waits for its material ({@link ForgeOrder});</li>
 *   <li>buckets for the rancher's milk while the cook wants a cake;</li>
 *   <li>one spare of each tool for the whole village.</li>
 * </ol>
 * With nothing in the queue it smelts the miner's raw gold, as much as the
 * cook wants for golden food ({@link GoldNeeds}); raw gold already in hand
 * goes into the furnace after the iron. After that, with "Smelting" on,
 * it smelts the rest of the raw iron and gold, and all raw copper, into ingots,
 * which the forge can still use (not copper) and the tradesman can sell (raw
 * ore never sells). While nobody is near ({@link #workOffline}) both are done once
 * nothing is left to forge; old tools are never melted down there.
 * Materials for the whole queue are fetched together,
 * raw iron is smelted in batches against a fuel credit, and finished work is
 * banked together. The smith never hands anything to anyone directly; the
 * workers' own upgrade logic finds new tools in storage.
 */
public final class BlacksmithActivity extends WorkActivity {

    /** Jobs planned ahead, so their materials come in one trip. */
    private static final int QUEUE_SIZE = 4;

    /** Raw iron (and raw gold with it) smelted per furnace visit at most. */
    private static final int MAX_SMELT_BATCH = 16;

    private static final String FETCH_RAW_GOLD = "fetch_raw_gold";
    /** After a raw gold fetch fails, gold trips wait this long (5 minutes). */
    private static final long GOLD_PAUSE_TICKS = 6000;
    private static final String FETCH_SPARE_ORE = "fetch_spare_ore";
    /** Spare raw iron and gold worth a furnace trip of their own. */
    private static final int SPARE_MIN_LOAD = 8;
    /**
     * Smiths whose spare ore fetch failed, and the game time spare smelting may
     * start again. Kept across work sessions, not saved.
     */
    private static final Map<java.util.UUID, Long> SPARE_PAUSED_UNTIL = new java.util.HashMap<>();
    private static final String FETCH_OLD_TOOL = "fetch_old_tool";
    /** The same for an old tool to melt down that he could not get, or that another smith took first. */
    private static final Map<java.util.UUID, Long> OLD_PAUSED_UNTIL = new java.util.HashMap<>();
    /** When a smith last went to put ingots for mending into storage ({@link #readyForMending}). */
    private static final Map<java.util.UUID, Long> BANKED_FOR_MENDING = new java.util.HashMap<>();

    private static final String FETCH_FUEL = "fetch_fuel";

    /** Ticks of station work that earn one minute's experience. */
    private static final int WORK_XP_TICKS = 1200;

    // =========================================================================
    // Materials and recipes
    // =========================================================================

    /** Everything a recipe can cost, by index into {@link Recipe#cost}. */
    enum Mat {
        /**
         * Any stone a stone tool takes, as vanilla's stone_tool_materials: a
         * miner digging below Y 0 brings home cobbled deepslate, not cobblestone.
         */
        COBBLE(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.BLACKSTONE),
        IRON(Items.IRON_INGOT),
        LEATHER(Items.LEATHER),
        DIAMOND(Items.DIAMOND),
        NETHERITE(Items.NETHERITE_INGOT),
        TEMPLATE(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
        NETHERRACK(Items.NETHERRACK),
        /** For a brush. */
        COPPER(Items.COPPER_INGOT),
        /** For a brush; never the feathers the archers keep for arrows. */
        FEATHER(Items.FEATHER),
        /** One log or two planks: the handle. */
        WOOD(null);

        /** The item an order card shows for it. */
        @Nullable final Item item;
        /** Every item that pays for it, {@link #item} first; empty for WOOD. */
        final List<Item> items;

        Mat(@Nullable Item item, Item... alternatives) {
            this.item = item;
            List<Item> all = new java.util.ArrayList<>();
            if (item != null) all.add(item);
            all.addAll(List.of(alternatives));
            this.items = List.copyOf(all);
        }
    }

    private static final Mat[] MATS = Mat.values();

    enum Station { ANVIL, SMITHING }

    /**
     * One thing the forge can make.
     *
     * @param tier      {@code ForgeOrderBook} tier of the result, or -1
     * @param kind      the tool kind this equips, or null
     * @param armorSlot index into {@link ForgeOrderBook#ARMOR_SLOTS}, or -1
     */
    record Recipe(Item result, int count, int tier, @Nullable ToolKind kind, int armorSlot,
                  int[] cost, Station station) {
        int cost(Mat mat) {
            return cost[mat.ordinal()];
        }
    }

    /**
     * A queued job: make a recipe, or melt down one old tool. {@code order} is the Stock
     * tab row it is made for, or null for the village's own needs. {@code canWait}: nobody lacks
     * it, it is only better than what they have, or a spare.
     */
    record Job(@Nullable Recipe recipe, @Nullable ForgeOrderBook.Recyclable recycle, String reason,
               @Nullable StockReserves.Want order, boolean canWait) {
        Job(@Nullable Recipe recipe, @Nullable ForgeOrderBook.Recyclable recycle, String reason) {
            this(recipe, recycle, reason, null, false);
        }

        String label() {
            return recipe != null
                    ? recipe.result().getDescription().getString()
                    : "recycle " + recycle.stack().getHoverName().getString();
        }

        int cost(Mat mat) {
            return recipe == null ? 0 : recipe.cost(mat);
        }
    }

    private static int[] cost(Object... pairs) {
        int[] cost = new int[MATS.length];
        for (int i = 0; i < pairs.length; i += 2) {
            cost[((Mat) pairs[i]).ordinal()] = (Integer) pairs[i + 1];
        }
        return cost;
    }

    /** Head material per tool kind: axe and pickaxe 3, sword and hoe 2. */
    private static int headCost(ToolKind kind) {
        return kind == ToolKind.AXE || kind == ToolKind.PICKAXE ? 3 : 2;
    }

    /** Material per {@link ForgeOrderBook#ARMOR_SLOTS} index: chest 8, head 5, legs 7, feet 4. */
    private static final int[] ARMOR_COST = {8, 5, 7, 4};

    private static final Map<ToolKind, Item[]> TOOL_ITEMS = new EnumMap<>(Map.of(
            // indexed by tier: wood, stone, iron, diamond, netherite
            ToolKind.AXE, new Item[]{Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE,
                    Items.DIAMOND_AXE, Items.NETHERITE_AXE},
            ToolKind.PICKAXE, new Item[]{Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
                    Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE},
            ToolKind.HOE, new Item[]{Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE,
                    Items.DIAMOND_HOE, Items.NETHERITE_HOE},
            ToolKind.SWORD, new Item[]{Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD,
                    Items.DIAMOND_SWORD, Items.NETHERITE_SWORD}));

    /** Indexed [slot][tier]; tier 0 is leather, 1 (stone) has no armour. */
    private static final Item[][] ARMOR_ITEMS = {
            {Items.LEATHER_CHESTPLATE, null, Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE},
            {Items.LEATHER_HELMET, null, Items.IRON_HELMET, Items.DIAMOND_HELMET, Items.NETHERITE_HELMET},
            {Items.LEATHER_LEGGINGS, null, Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS, Items.NETHERITE_LEGGINGS},
            {Items.LEATHER_BOOTS, null, Items.IRON_BOOTS, Items.DIAMOND_BOOTS, Items.NETHERITE_BOOTS}};

    @Nullable
    static Recipe toolRecipe(ToolKind kind, int tier) {
        Item item = TOOL_ITEMS.get(kind)[tier];
        int head = headCost(kind);
        return switch (tier) {
            case ForgeOrderBook.TIER_STONE -> new Recipe(item, 1, tier, kind, -1,
                    cost(Mat.COBBLE, head, Mat.WOOD, 1), Station.ANVIL);
            case ForgeOrderBook.TIER_IRON -> new Recipe(item, 1, tier, kind, -1,
                    cost(Mat.IRON, head, Mat.WOOD, 1), Station.ANVIL);
            case ForgeOrderBook.TIER_DIAMOND -> new Recipe(item, 1, tier, kind, -1,
                    cost(Mat.DIAMOND, head, Mat.WOOD, 1), Station.ANVIL);
            // Forged as diamond and upgraded at once: the diamond cost plus
            // the ingot and the template the smithing table eats.
            case ForgeOrderBook.TIER_NETHERITE -> new Recipe(item, 1, tier, kind, -1,
                    cost(Mat.DIAMOND, head, Mat.WOOD, 1, Mat.NETHERITE, 1, Mat.TEMPLATE, 1),
                    Station.SMITHING);
            default -> null;
        };
    }

    @Nullable
    static Recipe armorRecipe(int slot, int tier) {
        Item item = ARMOR_ITEMS[slot][tier];
        if (item == null) return null;
        int n = ARMOR_COST[slot];
        return switch (tier) {
            case ForgeOrderBook.TIER_WOOD -> new Recipe(item, 1, tier, null, slot,
                    cost(Mat.LEATHER, n), Station.ANVIL);
            case ForgeOrderBook.TIER_IRON -> new Recipe(item, 1, tier, null, slot,
                    cost(Mat.IRON, n), Station.ANVIL);
            case ForgeOrderBook.TIER_DIAMOND -> new Recipe(item, 1, tier, null, slot,
                    cost(Mat.DIAMOND, n), Station.ANVIL);
            case ForgeOrderBook.TIER_NETHERITE -> new Recipe(item, 1, tier, null, slot,
                    cost(Mat.DIAMOND, n, Mat.NETHERITE, 1, Mat.TEMPLATE, 1), Station.SMITHING);
            default -> null;
        };
    }

    /** The recipe that makes exactly {@code item}, or null. */
    @Nullable
    static Recipe recipeFor(Item item) {
        if (item == SHIELD.result()) return SHIELD;
        if (item == SHEARS.result()) return SHEARS;
        if (item == BRUSH.result()) return BRUSH;
        if (item == BUCKET.result()) return BUCKET;
        if (item == TEMPLATE_COPY.result()) return TEMPLATE_COPY;
        for (ToolKind kind : ToolKind.values()) {
            for (int tier = ForgeOrderBook.TIER_STONE; tier <= ForgeOrderBook.TIER_NETHERITE; tier++) {
                if (TOOL_ITEMS.get(kind)[tier] == item) return toolRecipe(kind, tier);
            }
        }
        for (int slot = 0; slot < ARMOR_ITEMS.length; slot++) {
            for (int tier = 0; tier < ARMOR_ITEMS[slot].length; tier++) {
                if (ARMOR_ITEMS[slot][tier] == item) return armorRecipe(slot, tier);
            }
        }
        return null;
    }

    /** Stands for "one log or two planks" in {@link OrderInfo#materials}. */
    public static final Item WOOD_STAND_IN = Items.OAK_LOG;

    /**
     * What one forge batch of an item gives and costs, for the storage room's Stock tab.
     *
     * @param count         items one batch makes (two for a template copy)
     * @param materials     cost by item; wood is {@link #WOOD_STAND_IN}
     * @param level         smith level that can make it
     * @param smithingTable netherite: needs a smithing table at the forge
     */
    public record OrderInfo(int count, Map<Item, Integer> materials, int level, boolean smithingTable) {}

    /** {@link OrderInfo} for {@code item}, or null when the forge does not make it. */
    @Nullable
    public static OrderInfo orderInfo(Item item) {
        Recipe recipe = recipeFor(item);
        if (recipe == null) return null;
        Map<Item, Integer> materials = new java.util.LinkedHashMap<>();
        for (Mat mat : MATS) {
            int n = recipe.cost(mat);
            if (n > 0) materials.put(mat == Mat.WOOD ? WOOD_STAND_IN : mat.item, n);
        }
        return new OrderInfo(recipe.count(), materials, orderLevel(recipe), recipe.station() == Station.SMITHING);
    }

    /** Smith level a recipe needs: diamond 25, netherite 75, a template copy 100. */
    private static int orderLevel(Recipe recipe) {
        if (recipe == TEMPLATE_COPY) return BlacksmithBalance.TEMPLATE_LEVEL;
        for (int level = 1; level <= BlacksmithBalance.MAX_LEVEL; level++) {
            if (BlacksmithBalance.maxTier(level) >= recipe.tier()) return level;
        }
        return BlacksmithBalance.MAX_LEVEL;
    }

    /** A single ingot and the handle wood (vanilla's six planks would be dearer). */
    static final Recipe SHIELD = new Recipe(Items.SHIELD, 1, ForgeOrderBook.TIER_IRON, null, -1,
            cost(Mat.IRON, 1, Mat.WOOD, 1), Station.ANVIL);
    static final Recipe SHEARS = new Recipe(Items.SHEARS, 1, ForgeOrderBook.TIER_IRON, null, -1,
            cost(Mat.IRON, 2), Station.ANVIL);
    /** Vanilla's brush: a copper ingot, a feather and a stick (the handle). For the Relic Hunters. */
    static final Recipe BRUSH = new Recipe(Items.BRUSH, 1, -1, null, -1,
            cost(Mat.COPPER, 1, Mat.FEATHER, 1, Mat.WOOD, 1), Station.ANVIL);
    /** Level 100: vanilla's copy recipe, one template in, two out. */
    static final Recipe TEMPLATE_COPY = new Recipe(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 2, -1,
            null, -1, cost(Mat.DIAMOND, 7, Mat.NETHERRACK, 1, Mat.TEMPLATE, 1), Station.ANVIL);
    /** Vanilla's bucket: three ingots. For the farmers' cauldrons and the rancher's milk (BucketNeeds). */
    static final Recipe BUCKET = new Recipe(Items.BUCKET, 1, ForgeOrderBook.TIER_IRON, null, -1,
            cost(Mat.IRON, 3), Station.ANVIL);
    /**
     * Stands for a furnace visit that smelts raw gold for the kitchen
     * (GoldNeeds); never crafted, so it costs nothing at the anvil.
     */
    private static final Recipe SMELT_GOLD = new Recipe(Items.GOLD_INGOT, 1, -1, null, -1,
            cost(), Station.ANVIL);
    /**
     * Stands for a furnace visit that smelts spare raw iron and gold into
     * ingots to sell ("Smelting"); never crafted, so it costs nothing.
     */
    private static final Recipe SMELT_SPARE = new Recipe(Items.IRON_INGOT, 1, -1, null, -1,
            cost(), Station.ANVIL);

    // =========================================================================
    // State
    // =========================================================================

    private enum Phase { SMELT, CRAFT, RECYCLE }

    @Nullable private Job job;
    /** The jobs still to be made as he last planned them, the one he is on included; only looked at ({@link #making}). */
    private List<Job> planned = List.of();
    @Nullable private Phase phase;
    @Nullable private MoveActivity move;
    @Nullable private Activity sub;
    private boolean finishAfterSub;
    /** His forge, block and tile: two smiths never share one. {@link #station} and {@link #stand} are taken from it. */
    private final SmithPlace place = new SmithPlace();
    /** What he waits for while another smith has it; null when he does not wait. */
    @Nullable private SmithPlace.Use waitingFor;
    @Nullable private BlockPos station;
    /** The room tile he works {@link #station} from. */
    @Nullable private BlockPos stand;
    /** The last step onto {@link #stand}'s middle, square to the station, before the work starts; null otherwise. */
    @Nullable private CraftingStation settling;
    /** Blocks from the floor to over his head: the bubble floats above it, off his hands and his work. */
    private static final float HEAD_TOP = 2.3f;
    private int workTimer;
    private int smeltTicksPerItem;
    private int smeltCount;
    /** Smelts the fuel already burned still pays for; goes cold when the session ends. */
    private float smeltCredit;
    /** Trips made for this load's fuel. */
    private int fuelTrips;

    /** Handles his planned jobs still need: that wood never goes into the furnace. */
    private int handlesPlanned;
    /** Raw gold in this furnace load, smelted after the iron. */
    private int goldThisLoad;
    /** Raw copper in this furnace load (spare ore visits only), smelted last. */
    private int copperThisLoad;
    /**
     * Smiths whose raw gold fetch failed (chest out of reach), and the game time
     * gold trips may start again. Kept across work sessions, not saved.
     */
    private static final Map<java.util.UUID, Long> GOLD_PAUSED_UNTIL = new java.util.HashMap<>();
    private int stationTicks;
    /** The visit to the furnace being shown, and the ticks since it began. */
    @Nullable private SmithClips.Furnace furnaceVisit;
    private int visitTicks;
    private boolean furnaceLit;
    private boolean workedThisSession;

    // =========================================================================
    // WorkActivity contract
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        if (!settings(ctx).getBool(BlacksmithSettingsSchema.WORK_ENABLED)) {
            return Status.DONE;
        }

        // A worker waiting with an enchanted book is served between two steps
        // of the smith's own work; a walk under way is dropped and re-planned.
        if (sub == null && workTimer == 0 && BookFitting.hasCustomer(ctx)) {
            Activity serve = BookFitting.serve(ctx, place);
            if (serve != null) {
                // Standing at a station he keeps it while they talk, so no other smith steps onto his tile.
                if (move != null || waitingFor != null) place.leave(ctx);
                waitingFor = null;
                if (move != null || settling != null) {
                    if (move != null) move.stop(ctx);
                    move = null;
                    settling = null;
                    job = null;
                    phase = null;
                }
                sub = serve;
                finishAfterSub = false;
                workedThisSession = true;
                return Status.RUNNING;
            }
        }

        if (sub != null) {
            // Off to storage: the next smith may have his block and tile. A book is fitted at them.
            if (!"fit_book".equals(sub.name())) place.leave(ctx);
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            sub.stop(ctx);
            String subName = sub.name();
            sub = null;
            if (finishAfterSub) return Status.DONE;
            // A book fitting that fell through is no reason to stop the forge.
            if ("fit_book".equals(subName)) return Status.RUNNING;
            // Nor is raw gold it could not reach: the kitchen's gold waits a while.
            if (FETCH_RAW_GOLD.equals(subName) && status == Status.FAILED) {
                GOLD_PAUSED_UNTIL.put(ctx.npc().getNpcId(), ctx.level().getGameTime() + GOLD_PAUSE_TICKS);
                diary(ctx, "SMITH could not fetch raw gold; leaving it for now");
                return Status.RUNNING;
            }
            // Spare ore it could not reach waits too: it was only ever extra work.
            if (FETCH_SPARE_ORE.equals(subName) && status == Status.FAILED) {
                SPARE_PAUSED_UNTIL.put(ctx.npc().getNpcId(), ctx.level().getGameTime() + GOLD_PAUSE_TICKS);
                diary(ctx, "SMITH could not fetch spare ore; leaving it for now");
                return Status.RUNNING;
            }
            // Old tools come before new pieces: one he cannot get at must not keep him from making them.
            if (FETCH_OLD_TOOL.equals(subName) && status == Status.FAILED) {
                OLD_PAUSED_UNTIL.put(ctx.npc().getNpcId(), ctx.level().getGameTime() + GOLD_PAUSE_TICKS);
                diary(ctx, "SMITH could not fetch the old tool; leaving old tools for now");
                job = null;
                return Status.RUNNING;
            }
            // Fuel he could not get: he goes with what he has, or tries the other kind (fetchFuel counts the trips).
            if (FETCH_FUEL.equals(subName) && status == Status.FAILED) {
                diary(ctx, "SMITH could not fetch fuel; going with what is in hand");
                return Status.RUNNING;
            }
            if (status == Status.FAILED) {
                // The planner only knows storage holds the input, not that this
                // smith can reach it. Planning again straight away asked for the
                // same fetch every other tick until the write-off expired; stop,
                // and let the brain's work backoff pace the retry.
                diary(ctx, "SMITH " + subName + " failed; stopping for now");
                job = null;
                return Status.FAILED;
            }
            return Status.RUNNING;
        }

        if (move != null) {
            Status status = move.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            move.stop(ctx);
            move = null;
            if (status == Status.FAILED) {
                diary(ctx, "SMITH could not reach station " + station);
                SmithPlace.Use use = phase == Phase.SMELT ? SmithPlace.Use.FURNACE
                        : phase == Phase.CRAFT && job != null && job.recipe() != null
                                && job.recipe().station() == Station.SMITHING ? SmithPlace.Use.SMITHING : SmithPlace.Use.ANVIL;
                job = null;
                phase = null;
                // Another one just as good: on with what he carries, not back to storage with all of it.
                ForgeBuilding forge = place.forge(ctx);
                return forge != null && place.look(ctx, forge, use) == SmithPlace.Access.MINE ? chooseNext(ctx) : depositOrFinish(ctx);
            }
            settling = new CraftingStation(station);
            return Status.RUNNING;
        }

        if (settling != null) {
            if (settling.settle(ctx, stand)) {
                settling = null;
                beginStationWork(ctx);
            }
            return Status.RUNNING;
        }

        if (workTimer > 0) {
            tickStationWork(ctx);
            return Status.RUNNING;
        }

        if (waitingFor != null) return tickWaiting(ctx, waitingFor);

        return chooseNext(ctx);
    }

    @Override
    public void doStop(Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        settling = null;
        waitingFor = null;
        fuelTrips = 0;
        extinguishFurnace(ctx);
        place.release(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.npc().setCookProp(ItemStack.EMPTY);
        ctx.model().stopMoving();
    }

    @Override
    public boolean isMovingPhase() {
        return move != null || waitingFor != null && place.isWalkingToWait();
    }

    // =========================================================================
    // Choosing the next step
    // =========================================================================

    /**
     * Free slots kept clear before the smith starts another job. A villager
     * carries nine stacks; a smith that kept its finished work filled up and
     * then could not pick up anything, not even bread.
     */
    private static final int FREE_SLOTS_BEFORE_NEXT_JOB = 2;

    private Status chooseNext(Context ctx) {
        ForgeBuilding forge = place.forge(ctx);
        if (forge == null) return depositOrFinish(ctx);

        // An old tool already in hand is melted down before anything else, so
        // an interrupted trip never leaves it riding around in the pack.
        int carriedOld = carriedRecyclableSlot(ctx);
        if (carriedOld >= 0) {
            job = new Job(null, new ForgeOrderBook.Recyclable(
                    ctx.npc().getInventory().getSlot(carriedOld).copyWithCount(1), BlockPos.ZERO),
                    "old tool in hand");
            phase = Phase.RECYCLE;
            return goTo(ctx, forge, SmithPlace.Use.ANVIL);
        }

        // What he made next would have nowhere to go.
        if (isStuffed(ctx)) {
            job = null;
            diary(ctx, "SMITH pack and storage are full; stopping");
            return workedThisSession ? Status.DONE : Status.FAILED;
        }

        List<Job> queue = plan(ctx, smeltCredit, forge);
        planned = queue;
        handlesPlanned = queueCost(queue, Mat.WOOD);
        if (queue.isEmpty()) {
            job = null;
            // Nothing to forge: smelt the raw gold the kitchen wants.
            Status gold = smeltGold(ctx, forge);
            if (gold != null) return gold;
            // Then the miner's spare ore, into ingots the tradesman can sell.
            Status spare = smeltSpare(ctx, forge);
            if (spare != null) return spare;
            return depositOrFinish(ctx);
        }
        if (queue.get(0).canWait()) {
            job = null;
            Status ahead = readyForMending(ctx, forge);
            if (ahead != null) return ahead;
        }
        job = queue.get(0);
        // An order being made by this smith is not planned again by another.
        if (job.order() != null && job.order().once() && job.recipe() != null) {
            StockReserves.get(ctx.level().getServer()).claim(ctx.mgr().getVillageId(), job.order().row(),
                    ctx.npc().getNpcId(), job.recipe().count(), ctx.level().getGameTime());
        }

        if (freeSlots(ctx) < FREE_SLOTS_BEFORE_NEXT_JOB
                && DepositActivity.countDepositable(ctx) > 0) {
            diary(ctx, "SMITH banking finished work before the next job");
            job = null;
            sub = new DepositActivity();
            finishAfterSub = false;
            return Status.RUNNING;
        }

        if (job.recycle() != null) {
            diary(ctx, "SMITH fetching " + job.label() + " (" + job.reason() + ")");
            sub = FetchFromStorageActivity.forItemAtStorage(
                    job.recycle().stack(), 1, FETCH_OLD_TOOL, job.recycle().storageDoor());
            finishAfterSub = false;
            return Status.RUNNING;
        }

        Recipe recipe = job.recipe();
        // Plain materials, the whole queue's worth in one trip.
        for (Mat mat : MATS) {
            if (mat == Mat.IRON || mat == Mat.WOOD || recipe.cost(mat) == 0) continue;
            int carried = countMat(ctx, mat);
            if (carried >= recipe.cost(mat)) continue;
            int stored = storedAvailable(ctx, mat, job.order() != null);
            if (carried + stored < recipe.cost(mat)) {
                job = null;
                return depositOrFinish(ctx);
            }
            // Stone comes as whichever kind storage holds most of; when that
            // is not enough, the next pass fetches another kind.
            Map<Item, Integer> totals = storedTotals(ctx);
            Item fetch = mostStored(totals, mat);
            int wanted = Math.min(Math.min(stored, totals.getOrDefault(fetch, 0)),
                    Math.max(recipe.cost(mat), queueCost(queue, mat)) - carried);
            sub = FetchFromStorageActivity.forItem(new ItemStack(fetch), wanted,
                    "fetch_" + BuiltInRegistries.ITEM.getKey(fetch).getPath());
            finishAfterSub = false;
            return Status.RUNNING;
        }
        if (recipe.cost(Mat.WOOD) > 0 && woodUnits(ctx) < recipe.cost(Mat.WOOD)) {
            if (storageWith(ctx, StorageBuilding.ResourceType.WOOD) == null) {
                job = null;
                return depositOrFinish(ctx);
            }
            sub = FetchFromStorageActivity.forResource(StorageBuilding.ResourceType.WOOD,
                    Math.max(1, queueCost(queue, Mat.WOOD)), "fetch_wood");
            finishAfterSub = false;
            return Status.RUNNING;
        }
        if (recipe.cost(Mat.IRON) > 0 && countItem(ctx, Items.IRON_INGOT) < recipe.cost(Mat.IRON)) {
            return gatherIron(ctx, forge, recipe, queue);
        }

        // Everything in hand — to the anvil, or the smithing table for netherite.
        phase = Phase.CRAFT;
        diary(ctx, "SMITH next: " + job.label() + " (" + job.reason() + ")"
                + (queue.size() > 1 ? ", then " + queue.size() + " queued" : ""));
        return goTo(ctx, forge, recipe.station() == Station.SMITHING ? SmithPlace.Use.SMITHING : SmithPlace.Use.ANVIL);
    }

    /**
     * Ingots short: smelt what is carried, else fetch ingots, else fetch raw
     * iron in a furnace-sized batch. Leftover ingots are banked with the work.
     */
    private Status gatherIron(Context ctx, ForgeBuilding forge, Recipe recipe, List<Job> queue) {
        int ingots = countItem(ctx, Items.IRON_INGOT);
        int raw = countItem(ctx, Items.RAW_IRON);
        int shortForJob = recipe.cost(Mat.IRON) - ingots;
        int shortForQueue = Math.max(shortForJob, queueCost(queue, Mat.IRON) - ingots);

        if (raw >= shortForJob) {
            // Off to the furnace anyway: the kitchen's raw gold rides along.
            int ironLoad = Math.min(raw, MAX_SMELT_BATCH);
            Status gold = fetchRawGold(ctx, MAX_SMELT_BATCH - ironLoad);
            if (gold != null) return gold;
            if (fetchFuel(ctx, ironLoad + goldForLoad(ctx, MAX_SMELT_BATCH - ironLoad))) return Status.RUNNING;
            handlesPlanned = ForgeFuel.handlesKept(carriedWood(ctx, ItemTags.LOGS), carriedWood(ctx, ItemTags.PLANKS),
                    handlesPlanned, recipe.cost(Mat.WOOD));
            if (!canSmelt(ctx, handlesPlanned)) {
                job = null;
                return depositOrFinish(ctx);
            }
            phase = Phase.SMELT;
            return goTo(ctx, forge, SmithPlace.Use.FURNACE);
        }

        int[] stored = storedIron(ctx, job != null && job.order() != null);
        if (stored[0] > 0) {
            sub = FetchFromStorageActivity.forItem(new ItemStack(Items.IRON_INGOT),
                    Math.min(stored[0], shortForQueue), "fetch_ingots");
            finishAfterSub = false;
            return Status.RUNNING;
        }
        if (stored[1] > 0) {
            // A full furnace load when there is that much: one coal smelts eight.
            int want = Math.min(stored[1], Math.min(MAX_SMELT_BATCH, Math.max(shortForQueue - raw, 8)));
            sub = FetchFromStorageActivity.forItem(new ItemStack(Items.RAW_IRON), want, "fetch_raw_iron");
            finishAfterSub = false;
            return Status.RUNNING;
        }
        job = null;
        return depositOrFinish(ctx);
    }

    /**
     * Sets off for the fuel a furnace load still lacks ({@link ForgeFuel#fetch}): enough for all of it, coal
     * before wood. False when he goes with what he has: enough, nothing more to get, or trips enough
     * ({@link ForgeFuel#mayFetch}).
     */
    private boolean fetchFuel(Context ctx, int load) {
        return fetchFuel(ctx, load, false);
    }

    /** As above; {@code toSell}: for ore that is only sold, which never burns the village's last coal and wood. */
    private boolean fetchFuel(Context ctx, int load, boolean toSell) {
        int handle = job != null && job.recipe() != null ? job.recipe().cost(Mat.WOOD) : 0;
        if (!ForgeFuel.mayFetch(fuelTrips, canSmelt(ctx, handle))) return false;
        int coal = storedFree(ctx, Items.COAL);
        int charcoal = storedFree(ctx, Items.CHARCOAL);
        float perCoal = BlacksmithBalance.smeltsPerCoal(level(ctx));
        int wood = ForgeFuel.burnable(carriedWood(ctx, ItemTags.LOGS), carriedWood(ctx, ItemTags.PLANKS), handlesPlanned);
        int woodStored = storedWoodCounts(ctx, ItemTags.LOGS) + storedWoodCounts(ctx, ItemTags.PLANKS);
        ForgeFuel.Fetch fetch = toSell
                ? ForgeFuel.fetchToSpare(load, smeltCredit, perCoal, carriedCoal(ctx), wood, coal + charcoal, woodStored)
                : ForgeFuel.fetch(load, smeltCredit, perCoal, carriedCoal(ctx), wood, coal + charcoal, woodStored);
        if (fetch.none()) return false;
        fuelTrips++;
        if (fetch.coal() > 0) {
            boolean charred = charcoal > coal;
            sub = FetchFromStorageActivity.forItem(new ItemStack(charred ? Items.CHARCOAL : Items.COAL),
                    Math.min(fetch.coal(), charred ? charcoal : coal), FETCH_FUEL);
        } else {
            // Handles he has no wood for yet come along, or this trip's logs would be kept for them.
            sub = FetchFromStorageActivity.forResource(StorageBuilding.ResourceType.WOOD,
                    fetch.wood() + Math.max(0, handlesPlanned - woodUnits(ctx)), FETCH_FUEL);
        }
        finishAfterSub = false;
        return true;
    }

    /** Whether the fire and the fuel in his pack smelt at least one ingot, the wood for {@code handles} kept. */
    private boolean canSmelt(Context ctx, int handles) {
        return ForgeFuel.pays(1, smeltCredit, BlacksmithBalance.smeltsPerCoal(level(ctx)), carriedCoal(ctx),
                carriedWood(ctx, ItemTags.LOGS), carriedWood(ctx, ItemTags.PLANKS), handles);
    }

    /** Whether the village has fuel for a load with nothing to forge: the pack, and the storage he can reach. */
    private static boolean villageCanSmelt(Context ctx) {
        return carriedCoal(ctx) > 0 || carriedWood(ctx, ItemTags.LOGS) > 0 || carriedWood(ctx, ItemTags.PLANKS) > 0
                || storedFree(ctx, Items.COAL) > 0 || storedFree(ctx, Items.CHARCOAL) > 0
                || storedWoodCounts(ctx, ItemTags.LOGS) > 0 || storedWoodCounts(ctx, ItemTags.PLANKS) > 0;
    }

    /** Whether there is fuel for a load of ore that is only sold: carried, or above the village's last coal and wood. */
    private static boolean hasFuelToSpare(Context ctx, float smeltCredit) {
        return ForgeFuel.toSpare(smeltCredit, BlacksmithBalance.smeltsPerCoal(level(ctx)), carriedCoal(ctx),
                carriedWood(ctx, ItemTags.LOGS) + carriedWood(ctx, ItemTags.PLANKS),
                storedFree(ctx, Items.COAL) + storedFree(ctx, Items.CHARCOAL),
                storedWoodCounts(ctx, ItemTags.LOGS) + storedWoodCounts(ctx, ItemTags.PLANKS)) >= SPARE_MIN_LOAD;
    }

    private static int queueCost(List<Job> queue, Mat mat) {
        int total = 0;
        for (Job queued : queue) total += queued.cost(mat);
        return total;
    }

    // =========================================================================
    // Gold for the kitchen
    // =========================================================================

    /** Raw gold this load may take: what the kitchen still wants, carried first, at most {@code room}. */
    private static int goldForLoad(Context ctx, int room) {
        if (room <= 0) return 0;
        int wanted = GoldNeeds.ingotsWanted(ctx.mgr(), ctx.level());
        return Math.min(countItem(ctx, Items.RAW_GOLD), Math.min(room, wanted));
    }

    /**
     * Fetches the raw gold a furnace load has room for, when the kitchen wants
     * gold and storage has some. Null when there is nothing to fetch.
     */
    @Nullable
    private Status fetchRawGold(Context ctx, int room) {
        if (room <= 0 || goldPaused(ctx)) return null;
        int wanted = Math.min(room, GoldNeeds.ingotsWanted(ctx.mgr(), ctx.level()));
        int toFetch = wanted - countItem(ctx, Items.RAW_GOLD);
        if (toFetch <= 0) return null;
        int stored = storedRawGold(ctx);
        if (stored <= 0) return null;
        sub = FetchFromStorageActivity.forItem(new ItemStack(Items.RAW_GOLD),
                Math.min(stored, toFetch), FETCH_RAW_GOLD);
        finishAfterSub = false;
        return Status.RUNNING;
    }

    /**
     * With no forge job queued: fetch the raw gold the kitchen wants and the
     * fuel for it, then smelt it. Null when no gold is wanted, or there is
     * none to smelt or nothing to burn.
     */
    @Nullable
    private Status smeltGold(Context ctx, ForgeBuilding forge) {
        if (forge.getBestFurnacePos() == null) return null;
        Status fetch = fetchRawGold(ctx, MAX_SMELT_BATCH);
        if (fetch != null) return fetch;
        int load = goldForLoad(ctx, MAX_SMELT_BATCH);
        if (load <= 0) return null;
        if (fetchFuel(ctx, load)) return Status.RUNNING;
        // The furnace leaves the wood for the planned handles alone, so it does not count here either.
        if (!canSmelt(ctx, handlesPlanned)) return null;
        job = new Job(SMELT_GOLD, null, "gold for the kitchen");
        phase = Phase.SMELT;
        diary(ctx, "SMITH next: smelting " + load + " raw gold for the kitchen");
        return goTo(ctx, forge, SmithPlace.Use.FURNACE);
    }

    // =========================================================================
    // Spare ore to sell
    // =========================================================================

    /**
     * With nothing to forge and no gold for the kitchen: smelts the miner's
     * spare raw iron, raw gold and raw copper into ingots. The forge uses iron
     * and gold later as readily as raw ore, and meanwhile the tradesman can sell
     * them (iron 6, gold 7, copper 3 a stack), which raw ore never sells for.
     * Copper only ever sells, so it is fetched and smelted after the other two.
     * Only a furnace load of {@link #SPARE_MIN_LOAD} or more is worth a trip;
     * what is already carried always goes in. Null when there is nothing to do.
     */
    @Nullable
    private Status smeltSpare(Context ctx, ForgeBuilding forge) {
        boolean spare = settings(ctx).getBool(BlacksmithSettingsSchema.SMELT_SPARE_ORE);
        int mending = ingotsForMending(ctx);
        if (!spare && mending <= 0) return null;
        if (forge.getBestFurnacePos() == null) return null;
        if (mending <= 0 && !hasFuelToSpare(ctx, smeltCredit)) return null;
        // Bank finished ingots first rather than stuffing the pack.
        if (freeSlots(ctx) < FREE_SLOTS_BEFORE_NEXT_JOB && DepositActivity.countDepositable(ctx) > 0) {
            sub = new DepositActivity();
            finishAfterSub = false;
            return Status.RUNNING;
        }
        int carried = carriedSpareOre(ctx);
        if (carried < MAX_SMELT_BATCH && !sparePaused(ctx) && (spare || countItem(ctx, Items.RAW_IRON) < mending)) {
            int storedIron = storedRaw(ctx, Items.RAW_IRON);
            int storedGold = spare ? storedRaw(ctx, Items.RAW_GOLD) : 0;
            int storedCopper = spare ? storedRaw(ctx, Items.RAW_COPPER) : 0;
            int stored = storedIron + storedGold + storedCopper;
            if (stored > 0 && (mending > 0 || carried + stored >= SPARE_MIN_LOAD)) {
                Item fetch = storedIron > 0 ? Items.RAW_IRON : storedGold > 0 ? Items.RAW_GOLD : Items.RAW_COPPER;
                int amount = Math.min(MAX_SMELT_BATCH - carried, fetch == Items.RAW_IRON ? storedIron
                        : fetch == Items.RAW_GOLD ? storedGold : storedCopper);
                if (!spare) amount = Math.min(amount, mending - countItem(ctx, Items.RAW_IRON));
                sub = FetchFromStorageActivity.forItem(new ItemStack(fetch), amount, FETCH_SPARE_ORE);
                finishAfterSub = false;
                return Status.RUNNING;
            }
        }
        int load = Math.min(MAX_SMELT_BATCH, carried);
        if (load <= 0) return null;
        if (fetchFuel(ctx, load, mending <= 0)) return Status.RUNNING;
        if (!canSmelt(ctx, handlesPlanned)) return null;
        job = new Job(SMELT_SPARE, null, "spare ore to sell");
        phase = Phase.SMELT;
        diary(ctx, "SMITH next: smelting " + load + " spare raw ore into ingots to sell");
        return goTo(ctx, forge, SmithPlace.Use.FURNACE);
    }

    /**
     * Before he makes something that is only better than before: the ingots somebody comes for with a worn tool, which
     * may break meanwhile. The ore goes in with a whole furnace load, so it costs him hardly a trip. Null when they
     * lie in storage, or there is nothing he can do about it now.
     */
    @Nullable
    private Status readyForMending(Context ctx, ForgeBuilding forge) {
        int wanted = GearMending.kept(ctx.mgr(), ctx.level()).getOrDefault(Items.IRON_INGOT, 0);
        if (wanted == 0) return null;
        return switch (MendingRules.ready(wanted, storedRaw(ctx, Items.IRON_INGOT), countItem(ctx, Items.IRON_INGOT),
                ingotsForMending(ctx))) {
            case YES -> null;
            case SMELT -> villageCanSmelt(ctx) && place.look(ctx, forge, SmithPlace.Use.FURNACE) == SmithPlace.Access.MINE
                    ? smeltSpare(ctx, forge) : null;
            case BANK -> {
                long now = ctx.level().getGameTime();
                // Once a minute, and not with the storage full: he would do nothing else.
                Long last = BANKED_FOR_MENDING.get(ctx.npc().getNpcId());
                if (last != null && now < last + 1200 && now >= last
                        || !DepositActivity.canDeposit(ctx, Items.IRON_INGOT)) yield null;
                BANKED_FOR_MENDING.put(ctx.npc().getNpcId(), now);
                sub = new DepositActivity();
                finishAfterSub = false;
                yield Status.RUNNING;
            }
        };
    }

    private static boolean sparePaused(Context ctx) {
        return paused(ctx, SPARE_PAUSED_UNTIL);
    }

    private static boolean paused(Context ctx, Map<java.util.UUID, Long> pauses) {
        Long until = pauses.get(ctx.npc().getNpcId());
        if (until == null) return false;
        long now = ctx.level().getGameTime();
        if (now < until && until - now <= GOLD_PAUSE_TICKS) return true;
        pauses.remove(ctx.npc().getNpcId());
        return false;
    }

    /**
     * Ingots somebody comes for to have a tool mended ({@link GearMending}) that are not in storage yet, as far as
     * there is raw iron for them that he does not leave the player. Smelted even one by one, and with "Smelt spare
     * ore" off.
     */
    private static int ingotsForMending(Context ctx) {
        int wanted = GearMending.kept(ctx.mgr(), ctx.level()).getOrDefault(Items.IRON_INGOT, 0);
        if (wanted == 0) return 0;
        int ingots = storedRaw(ctx, Items.IRON_INGOT);
        int raw = storedRaw(ctx, Items.RAW_IRON);
        int reserve = BlacksmithSettingsSchema.ironReserve(settings(ctx).getInt(BlacksmithSettingsSchema.SAVE_MATERIALS));
        int lacking = wanted - ingots - countItem(ctx, Items.IRON_INGOT);
        return Math.max(0, Math.min(lacking, countItem(ctx, Items.RAW_IRON) + Math.min(raw, ingots + raw - reserve)));
    }

    /** Raw iron, gold and copper in the smith's pack: what a spare ore visit smelts. */
    private static int carriedSpareOre(Context ctx) {
        return countItem(ctx, Items.RAW_IRON) + countItem(ctx, Items.RAW_GOLD) + countItem(ctx, Items.RAW_COPPER);
    }

    /** {@code item} in the village's storage. */
    private static int storedRaw(Context ctx, Item item) {
        int total = 0;
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) {
                total += storage.countItem(ctx.level(), item);
            }
        }
        return total;
    }

    /** Whether there is spare ore to smelt and fuel for it: work for a smith with nothing to forge. */
    private static boolean hasSpareToSmelt(Context ctx, ForgeBuilding forge) {
        if (forge.getBestFurnacePos() == null) return false;
        if (ingotsForMending(ctx) > 0 && (!sparePaused(ctx) || countItem(ctx, Items.RAW_IRON) > 0)) return villageCanSmelt(ctx);
        if (!settings(ctx).getBool(BlacksmithSettingsSchema.SMELT_SPARE_ORE)) return false;
        int carried = carriedSpareOre(ctx);
        if (carried <= 0 && (sparePaused(ctx) || storedRaw(ctx, Items.RAW_IRON) + storedRaw(ctx, Items.RAW_GOLD)
                + storedRaw(ctx, Items.RAW_COPPER) < SPARE_MIN_LOAD)) return false;
        return hasFuelToSpare(ctx, 0f);
    }

    /** Whether this smith's last raw gold fetch failed within the last {@link #GOLD_PAUSE_TICKS}. */
    private static boolean goldPaused(Context ctx) {
        return paused(ctx, GOLD_PAUSED_UNTIL);
    }

    /** Raw gold in the village's storage. */
    private static int storedRawGold(Context ctx) {
        int total = 0;
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) {
                total += storage.countItem(ctx.level(), Items.RAW_GOLD);
            }
        }
        return total;
    }

    /** Whether there is raw gold the kitchen wants and fuel to smelt it: work for a smith with nothing to forge. */
    private static boolean hasGoldToSmelt(Context ctx, ForgeBuilding forge) {
        if (forge.getBestFurnacePos() == null) return false;
        if (GoldNeeds.ingotsWanted(ctx.mgr(), ctx.level()) <= 0) return false;
        if (countItem(ctx, Items.RAW_GOLD) <= 0 && (goldPaused(ctx) || storedRawGold(ctx) <= 0)) return false;
        return villageCanSmelt(ctx);
    }

    // =========================================================================
    // Looked at from the forge's window
    // =========================================================================

    /** One thing on his list; {@code ordered}: for the player's Stock tab, {@code melting}: an old tool to melt down. */
    public record Making(Item item, int count, boolean ordered, boolean melting) {
        private static Making of(Job job) {
            return job.recipe() == null ? new Making(job.recycle().stack().getItem(), 1, false, true)
                    : new Making(job.recipe().result(), job.recipe().count(), job.order() != null, false);
        }
    }

    /**
     * What a smith would do next with the village as it is.
     *
     * @param next   what he makes, the first one first
     * @param saving the iron piece he keeps iron for, or null
     * @param iron   iron he has for it, of the {@code needed}
     * @param tips   what would have him make more, the first thing to do first
     * @param makes  whether he may and can make an item at all
     */
    public record Look(List<Making> next, @Nullable Item saving, int iron, int needed, List<ForgeTips.Tip> tips,
                       java.util.function.Predicate<Item> makes) {}

    /** What he is on, first, and what he has set out to make after it. */
    public List<Making> making() {
        List<Making> out = new java.util.ArrayList<>();
        if (job != null) out.add(Making.of(job));
        for (Job later : planned) if (later != job) out.add(Making.of(later));
        return out;
    }

    /** At the anvil, the smithing table or the furnace right now. */
    public boolean isAtStation() {
        return workTimer > 0;
    }

    /** At the furnace, or on his way there. */
    public boolean isSmelting() {
        return phase == Phase.SMELT;
    }

    /**
     * Plans for this smith without doing or noting anything; null while there is no forge to work in. Counts the
     * storage, so only while that is loaded.
     */
    @Nullable
    public static Look look(Context ctx, int smiths) {
        ForgeBuilding forge = SmithPlace.forgeOf(ctx.mgr(), ctx.model().npcId);
        if (forge == null) return null;
        Planner planner = new Planner(ctx, 0f, forge, true, null);
        planner.looking = true;
        List<ForgeOrder.Piece> now = new Planner(planner, null).everyPiece();
        Map<ForgeTips.Kind, Integer> gains = new EnumMap<>(ForgeTips.Kind.class);
        for (ForgeTips.Kind kind : ForgeTips.Kind.values()) {
            if (planner.couldChange(kind)) gains.put(kind, ForgeTips.gain(now, new Planner(planner, kind).everyPiece()));
        }
        BlockPos furnace = forge.getBestFurnacePos();
        boolean blastFurnace = furnace == null || forge.isBlastFurnace(furnace);
        List<Making> next = planner.run().stream().map(Making::of).toList();
        Recipe saving = planner.saving == null ? null : recipe(planner.saving);
        return new Look(next, saving == null ? null : saving.result(),
                saving == null ? 0 : Math.max(0, planner.budget[Mat.IRON.ordinal()]), saving == null ? 0 : saving.cost(Mat.IRON),
                ForgeTips.pick(now.size(), gains, blastFurnace, smiths), item -> {
                    Recipe recipe = recipeFor(item);
                    return recipe != null && recipe.tier() <= planner.maxTier && planner.switchedOn(recipe);
                });
    }

    // =========================================================================
    // Planning
    // =========================================================================

    private static ProfessionSettings settings(Context ctx) {
        return ProfessionSettings.of(ctx.npc(), BlacksmithSettingsSchema.SCHEMA);
    }

    private static int level(Context ctx) {
        return Math.max(1, ctx.brain().blacksmithSkillLevel());
    }

    /** The next few jobs, most urgent first. Empty when the village wants nothing. */
    static List<Job> plan(Context ctx, float smeltCredit, ForgeBuilding forge) {
        return new Planner(ctx, smeltCredit, forge, true, null).run();
    }

    /**
     * Turns the village's stock into an ordered list of jobs.
     *
     * <p>Every job it queues is charged against a budget of what storage and the
     * smith's pack hold (minus what "Save materials for me" keeps back), and
     * counted as already made, so the queue never asks for the same axe twice
     * or for materials that are not there. What comes first is {@link ForgeOrder}'s:
     * the next iron piece waits for its iron ({@link #saving}) instead of a smaller
     * one being made. A job that cannot be afforded is never half-fetched.
     */
    private static final class Planner implements ForgeOrder.Village {
        private final Context ctx;
        private final ForgeOrderBook.Stock stock;
        private final int[] budget = new int[MATS.length];
        private final int maxTier;
        /** "Best material" alone, whatever he has learned, and whether there is no smithing table for netherite. */
        private final int cap;
        private final boolean noTable;
        private final int level;
        private final boolean workersFirst;
        /** The village day, for {@link IronWatch}. */
        private final long day;
        /** The iron piece the next iron is kept for, or null; known after {@link #run}. */
        @Nullable private ForgeOrder.Piece saving;
        /** The first thing the village lacks and he cannot pay, and what for: coal when only the fire is short. */
        @Nullable private Recipe wanting;
        @Nullable private Item lacking;
        /** An order or a stock of the player's he cannot make now; the Stock tab says why. */
        private boolean orderWaits;
        /** Off once only extras are left: a spare he cannot pay is nothing the village lacks. */
        private boolean noting = true;
        /** From here on what is planned is an improvement or a spare ({@link Job#canWait}). */
        private boolean canWait;
        private final boolean recycle;
        private final ProfessionSettings settings;
        private final List<Job> jobs = new ArrayList<>();

        // What the queue will add, on top of stock.
        private final int[][] plannedTools = new int[ToolKind.values().length][ForgeOrderBook.TIER_NETHERITE + 1];
        private final int[][] plannedArmor = new int[ForgeOrderBook.ARMOR_SLOTS.length][ForgeOrderBook.TIER_NETHERITE + 1];
        private int plannedShields;
        private int plannedShears;
        private int plannedBrushes;
        private int plannedBuckets;
        /** What other smiths are making for the Stock tab's always rows. */
        private final Map<Item, Integer> keptByOthers = new java.util.HashMap<>();
        /** Buckets the wash cauldrons and the rancher's milk lack (BucketNeeds), counted once per pass. */
        private final int farmBucketsShort;
        private final int milkBucketsShort;
        // Budget for the Stock tab rows: everything, "Save materials" included.
        private final int[] orderBudget = new int[MATS.length];
        // Highest tier the smith can make at all; rows ignore "Best material".
        private final int orderTier;
        // The fire: raw iron is only planned with what the coal and the wood besides the handles smelt.
        private final float smeltCredit;
        private int coal;
        private int logs;
        private int planks;
        /** All the village's iron, as {@link #ironTotal} counts it, before anything is planned. */
        private int villageIron;
        /** Ingots he may use without smelting: for the village's needs, and for the Stock tab rows. */
        private int ingots;
        private int orderIngots;
        private int ironPlanned;
        private int woodPlanned;
        /** Ingots left in storage for tools to be mended ({@link GearMending}). */
        private int ironForMending;

        /** Once orders already forged away, told to the Stock tab only at the away WRITE; null live. */
        @Nullable private final AwayOrderBook awayOrders;
        /** Planning for the forge's window: nothing is noted down for the village. */
        private boolean looking;
        /** As if every product were switched on. */
        private final boolean anyProduct;

        /**
         * @param meltDown   whether old tools may be queued for melting down: false away, where
         *                   they are never melted and only kept the queue's places (old bug S1)
         * @param awayOrders the new away calculator's orders made so far, taken off what the rows ask
         */
        Planner(Context ctx, float smeltCredit, ForgeBuilding forge, boolean meltDown,
                @Nullable AwayOrderBook awayOrders) {
            this.ctx = ctx;
            this.awayOrders = awayOrders;
            ProfessionSettings settings = settings(ctx);
            this.settings = settings;
            this.level = level(ctx);
            this.workersFirst = settings.getInt(BlacksmithSettingsSchema.FOCUS) == BlacksmithSettingsSchema.FOCUS_WORKERS;
            this.day = awayOrders != null ? awayOrders.day() : VillageDays.dayIndex(ctx.level().getDayTime());
            this.recycle = meltDown && settings.getBool(BlacksmithSettingsSchema.RECYCLE);
            this.anyProduct = false;
            this.cap = switch (settings.getInt(BlacksmithSettingsSchema.BEST_MATERIAL)) {
                case BlacksmithSettingsSchema.MATERIAL_STONE -> ForgeOrderBook.TIER_STONE;
                case BlacksmithSettingsSchema.MATERIAL_IRON -> ForgeOrderBook.TIER_IRON;
                case BlacksmithSettingsSchema.MATERIAL_DIAMOND -> ForgeOrderBook.TIER_DIAMOND;
                default -> ForgeOrderBook.TIER_NETHERITE;
            };
            int tier = Math.min(cap, BlacksmithBalance.maxTier(level));
            // Netherite needs somewhere to do the upgrade.
            this.noTable = SmithPlace.tableForge(ctx.mgr(), forge) == null;
            if (tier == ForgeOrderBook.TIER_NETHERITE && noTable) {
                tier = ForgeOrderBook.TIER_DIAMOND;
            }
            this.maxTier = tier;
            int skillTier = BlacksmithBalance.maxTier(level);
            if (skillTier == ForgeOrderBook.TIER_NETHERITE && noTable) {
                skillTier = ForgeOrderBook.TIER_DIAMOND;
            }
            this.orderTier = skillTier;
            this.stock = ForgeOrderBook.stock(ctx, awayOrders == null);
            this.farmBucketsShort = BucketNeeds.farmBucketsToMake(ctx.mgr(), ctx.level());
            this.milkBucketsShort = BucketNeeds.milkBucketsToMake(ctx.mgr(), ctx.level());
            this.smeltCredit = smeltCredit;
            fillBudget(settings.getInt(BlacksmithSettingsSchema.SAVE_MATERIALS));
        }

        /**
         * {@code now}, before it has planned anything, with one thing changed (null: nothing): what
         * {@link ForgeTips} asks. Only for {@link #everyPiece}, never to work from.
         */
        private Planner(Planner now, @Nullable ForgeTips.Kind changed) {
            ctx = now.ctx;
            awayOrders = null;
            looking = true;
            settings = now.settings;
            level = now.level;
            workersFirst = now.workersFirst;
            day = now.day;
            recycle = false;
            cap = now.cap;
            noTable = now.noTable;
            orderTier = now.orderTier;
            maxTier = changed == ForgeTips.Kind.MATERIAL ? now.orderTier
                    : changed == ForgeTips.Kind.TABLE ? Math.min(cap, BlacksmithBalance.maxTier(level)) : now.maxTier;
            anyProduct = changed == ForgeTips.Kind.PRODUCTS;
            stock = now.stock;
            farmBucketsShort = now.farmBucketsShort;
            milkBucketsShort = now.milkBucketsShort;
            smeltCredit = now.smeltCredit;
            System.arraycopy(now.budget, 0, budget, 0, MATS.length);
            System.arraycopy(now.orderBudget, 0, orderBudget, 0, MATS.length);
            logs = now.logs;
            planks = now.planks;
            villageIron = now.villageIron;
            orderIngots = now.orderIngots;
            ingots = changed == ForgeTips.Kind.RESERVE ? now.orderIngots : now.ingots;
            coal = now.coal + (changed == ForgeTips.Kind.FUEL ? PLENTY : 0);
            if (changed == ForgeTips.Kind.RESERVE) System.arraycopy(orderBudget, 0, budget, 0, MATS.length);
            Mat plenty = changed == null ? null : switch (changed) {
                case WOOD -> Mat.WOOD;
                case STONE -> Mat.COBBLE;
                case IRON -> Mat.IRON;
                case LEATHER -> Mat.LEATHER;
                case DIAMONDS -> Mat.DIAMOND;
                default -> null;
            };
            if (plenty != null) {
                budget[plenty.ordinal()] += PLENTY;
                orderBudget[plenty.ordinal()] += PLENTY;
            }
            if (plenty == Mat.IRON) {
                ingots += PLENTY;
                orderIngots += PLENTY;
            }
        }

        /** More than {@link ForgeTips#MOST_PIECES} pieces can cost. */
        private static final int PLENTY = 10_000;

        /** Whether trying a change is worth the counting. */
        private boolean couldChange(ForgeTips.Kind kind) {
            return switch (kind) {
                case WOOD, STONE, FUEL, IRON, LEATHER, DIAMONDS -> true;
                case TABLE -> noTable && Math.min(cap, BlacksmithBalance.maxTier(level)) >= ForgeOrderBook.TIER_NETHERITE;
                case RESERVE -> settings.getInt(BlacksmithSettingsSchema.SAVE_MATERIALS) != BlacksmithSettingsSchema.SAVE_NONE;
                case MATERIAL -> maxTier < orderTier;
                case PRODUCTS -> BlacksmithSettingsSchema.PRODUCT_IDS.stream()
                        .anyMatch(id -> !settings.isAllowed(BlacksmithSettingsSchema.PRODUCTS, id));
                case BLAST_FURNACE, SMITH -> false;
            };
        }

        /** Every tool and piece of armour the materials pay for, after the player's own orders. */
        private List<ForgeOrder.Piece> everyPiece() {
            countOtherSmiths();
            playerRows();
            return ForgeTips.pieces(this, workersFirst, piece -> {
                charge(recipe(piece));
                countAsMade(recipe(piece));
            });
        }

        private void fillBudget(int save) {
            Map<Item, Integer> stored = storedTotals(ctx);
            for (Mat mat : MATS) {
                if (mat.item == null || mat == Mat.IRON) continue;
                budget[mat.ordinal()] = countMat(ctx, mat) + storedMat(stored, mat);
            }
            budget[Mat.DIAMOND.ordinal()] = countItem(ctx, Items.DIAMOND) + Math.max(0,
                    stored.getOrDefault(Items.DIAMOND, 0)
                            - BlacksmithSettingsSchema.diamondReserve(save));
            int storedIngots = stored.getOrDefault(Items.IRON_INGOT, 0);
            int storedIron = storedIngots + stored.getOrDefault(Items.RAW_IRON, 0);
            // What somebody comes for to have a tool mended is not his; away nobody comes.
            Map<Item, Integer> mending = awayOrders != null ? Map.of() : GearMending.kept(ctx.mgr(), ctx.level());
            for (Mat mat : new Mat[]{Mat.DIAMOND, Mat.NETHERITE}) {
                budget[mat.ordinal()] = Math.max(0, budget[mat.ordinal()] - mending.getOrDefault(mat.item, 0));
            }
            ironForMending = mending.getOrDefault(Items.IRON_INGOT, 0);
            int reserve = BlacksmithSettingsSchema.ironReserve(save);
            int free = Math.max(0, storedIron - reserve - ironForMending);
            int carriedIngots = countItem(ctx, Items.IRON_INGOT);
            // The ingots he has just smelted for it, or out of the player's share, are not his until they lie in storage.
            int notHis = MendingRules.fromHisPack(ironForMending, storedIron, reserve);
            budget[Mat.IRON.ordinal()] = Math.max(0, carriedIngots + countItem(ctx, Items.RAW_IRON) - notHis) + free;
            // Ingots first, as he takes them (storedIron); the rest is raw and needs the fire (smeltable).
            ingots = Math.max(0, carriedIngots - notHis) + Math.min(Math.max(0, storedIngots - ironForMending), free);
            orderIngots = carriedIngots + storedIngots;
            // Handles, as payment counts them: a log is one, two planks are one (a stored plank
            // counted as a whole handle planned twice the tools the wood pays for, live and away).
            int storedLogs = storedWoodCounts(ctx, ItemTags.LOGS);
            int storedPlanks = storedWoodCounts(ctx, ItemTags.PLANKS);
            budget[Mat.WOOD.ordinal()] = woodUnits(ctx) + storedLogs + storedPlanks / 2;
            logs = carriedWood(ctx, ItemTags.LOGS) + storedLogs;
            planks = carriedWood(ctx, ItemTags.PLANKS) + storedPlanks;
            coal = carriedCoal(ctx) + storedFree(ctx, Items.COAL) + storedFree(ctx, Items.CHARCOAL);
            // Feathers held for the player's arrows are not in storage for him either.
            budget[Mat.FEATHER.ordinal()] = countItem(ctx, Items.FEATHER)
                    + Math.min(stored.getOrDefault(Items.FEATHER, 0), stockFree(ctx, Items.FEATHER));
            // Feathers the archers keep for arrows are theirs, not the brushes'.
            budget[Mat.FEATHER.ordinal()] = Math.max(0, budget[Mat.FEATHER.ordinal()]
                    - com.alex.test.village.villagers.archer.ArcherSupplies.keptForArchers(ctx.mgr(), Items.FEATHER));
            // Templates the player keeps in the Stock tab are not the smith's to spend.
            budget[Mat.TEMPLATE.ordinal()] = Math.max(0, budget[Mat.TEMPLATE.ordinal()]
                    - reserves().lockedAmount(ctx.mgr().getVillageId(),
                            Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
            // The player's own rows may spend what "Save materials" keeps back for them.
            System.arraycopy(budget, 0, orderBudget, 0, MATS.length);
            orderBudget[Mat.DIAMOND.ordinal()] = countItem(ctx, Items.DIAMOND)
                    + stored.getOrDefault(Items.DIAMOND, 0);
            orderBudget[Mat.NETHERITE.ordinal()] = countItem(ctx, Items.NETHERITE_INGOT)
                    + stored.getOrDefault(Items.NETHERITE_INGOT, 0);
            villageIron = carriedIngots + countItem(ctx, Items.RAW_IRON) + storedIron;
            orderBudget[Mat.IRON.ordinal()] = villageIron;
        }

        /** Whether the fire pays for the raw iron of everything planned and this one, the handles' wood kept. */
        private boolean smeltable(Recipe recipe, int freeIngots) {
            return ForgeFuel.pays(ironPlanned + recipe.cost(Mat.IRON) - freeIngots, smeltCredit,
                    BlacksmithBalance.smeltsPerCoal(level), coal, logs, planks, woodPlanned + recipe.cost(Mat.WOOD));
        }

        /** Charges a planned job's materials. */
        private void charge(Recipe recipe) {
            for (Mat mat : MATS) {
                budget[mat.ordinal()] -= recipe.cost(mat);
                orderBudget[mat.ordinal()] -= recipe.cost(mat);
            }
            ironPlanned += recipe.cost(Mat.IRON);
            woodPlanned += recipe.cost(Mat.WOOD);
        }

        List<Job> run() {
            // Away the smiths work one after the other: none is busy with anything.
            if (awayOrders == null) countOtherSmiths();
            // The player's Stock tab rows come before anything the village needs.
            playerRows();
            while (!full()) {
                ForgeOrder.Piece piece = ForgeOrder.atOnce(this, workersFirst);
                if (piece == null) break;
                take(recipe(piece), "a " + name(piece.thing()) + " is missing or wearing out");
            }
            recycling(false);
            shears();
            brushes();
            farmBuckets();
            templateCopy();
            canWait = true;
            IronWatch watch = watchIron();
            boolean givenUp = watch.givenUp(day);
            ForgeOrder.Choice choice = ForgeOrder.next(this, workersFirst, givenUp);
            while (!full() && choice.piece() != null) {
                take(recipe(choice.piece()), choice.gaveUp() ? "no more iron came, the best it pays for"
                        : choice.piece().tier() <= ForgeOrderBook.TIER_WOOD ? "leather until there is iron" : "next in line");
                // One piece, then the days without iron count anew (ironSpent, once it is made).
                givenUp &= !choice.gaveUp();
                choice = ForgeOrder.next(this, workersFirst, givenUp);
            }
            saving = choice.saving();
            holdIron();
            if (choice.piece() == null && saving == null) nothingToSaveFor();
            noting = false;
            // Milk is for cake, a treat: only once no iron is saved for the village's own gear.
            if (saving == null) milkBuckets();
            spares();
            recycling(true);
            return jobs;
        }

        /** Whether the village's iron still grows, looked at on every planning. */
        private IronWatch watchIron() {
            IronWatch last = watch(ctx, awayOrders);
            IronWatch now = last == null ? IronWatch.start(villageIron, day) : last.see(villageIron, day);
            if (!looking) keepWatch(ctx, awayOrders, now);
            return now;
        }

        /**
         * Days with nothing to save for are no days without iron: a guard who joins later gets the whole two days.
         * Not while another smith, set otherwise, still saves: his days go on.
         */
        private void nothingToSaveFor() {
            if (looking || awayOrders != null) return;
            if (ForgeSavings.get(ctx.level().getServer()).held(ctx.mgr().getVillageId(), ctx.level().getGameTime()) == 0) {
                keepWatch(ctx, null, IronWatch.start(villageIron, day));
            }
        }

        /**
         * What he saves for stays in storage: the Sculptor, the Builder and the tradesman leave that much
         * ({@code StockReserves}), on top of what he leaves the player and besides what he carries. Not away: none
         * of them works then, and a preview changes nothing.
         */
        private void holdIron() {
            if (awayOrders != null || looking) return;
            int needed = (saving == null ? 0 : recipe(saving).cost(Mat.IRON)) + ironForMending;
            int amount = needed == 0 ? 0 : needed
                    + BlacksmithSettingsSchema.ironReserve(settings.getInt(BlacksmithSettingsSchema.SAVE_MATERIALS))
                    - countItem(ctx, Items.IRON_INGOT) - countItem(ctx, Items.RAW_IRON);
            ForgeSavings.get(ctx.level().getServer()).hold(ctx.mgr().getVillageId(), ctx.npc().getNpcId(), amount,
                    ctx.level().getGameTime());
        }

        // ForgeOrder.Village: what the village has, planned jobs included.

        @Override
        public int users(ForgeOrder.Thing thing, int tier) {
            ToolKind kind = kindOf(thing);
            if (kind != null) return tier > ForgeOrderBook.TIER_IRON ? stock.fineUsers(kind) : stock.users(kind);
            return thing == ForgeOrder.Thing.SHIELD ? stock.shieldUsers() : stock.defenders();
        }

        @Override
        public int fresh(ForgeOrder.Thing thing, int tier) {
            ToolKind kind = kindOf(thing);
            if (kind == null) return atLeast(thing, tier);
            if (tier <= ForgeOrderBook.TIER_IRON) return freshTools(kind);
            int planned = 0;
            for (int t = ForgeOrderBook.TIER_DIAMOND; t <= ForgeOrderBook.TIER_NETHERITE; t++) {
                planned += plannedTools[kind.ordinal()][t];
            }
            return stock.freshFine(kind) + planned;
        }

        @Override
        public int atLeast(ForgeOrder.Thing thing, int tier) {
            ToolKind kind = kindOf(thing);
            if (kind != null) return toolsAtLeast(kind, tier);
            return thing == ForgeOrder.Thing.SHIELD ? stock.freshShields() + plannedShields : armorAtLeast(slotOf(thing), tier);
        }

        @Override
        public int wouldTake(ForgeOrder.Thing thing, int tier) {
            ToolKind kind = kindOf(thing);
            return kind == null ? 0 : stock.wouldTake(kind, TOOL_ITEMS.get(kind)[tier]);
        }

        @Override
        public int lying(ForgeOrder.Thing thing, int tier) {
            ToolKind kind = kindOf(thing);
            if (kind == null) return 0;
            int planned = 0;
            for (int t = tier; t <= ForgeOrderBook.TIER_NETHERITE; t++) planned += plannedTools[kind.ordinal()][t];
            return stock.lying(kind, tier) + planned;
        }

        @Override
        public int axesWaited() {
            return stock.axesWaited();
        }

        @Override
        public boolean mayMake(ForgeOrder.Piece piece) {
            Recipe recipe = recipe(piece);
            return recipe != null && recipe.tier() <= maxTier && switchedOn(recipe);
        }

        @Override
        public boolean canPay(ForgeOrder.Piece piece) {
            return affordable(recipe(piece));
        }

        @Override
        public boolean lacksMaterial(ForgeOrder.Piece piece) {
            Recipe recipe = recipe(piece);
            for (Mat mat : MATS) {
                if (mat != Mat.WOOD && budget[mat.ordinal()] < recipe.cost(mat)) return true;
            }
            return false;
        }

        private boolean full() {
            return jobs.size() >= QUEUE_SIZE;
        }

        /** The Products tab: an item switched off is never made. */
        private boolean switchedOn(Recipe recipe) {
            return anyProduct || settings.isAllowed(BlacksmithSettingsSchema.PRODUCTS,
                    BuiltInRegistries.ITEM.getKey(recipe.result()).getPath());
        }

        private boolean affordable(@Nullable Recipe recipe) {
            if (recipe == null || !switchedOn(recipe)) return false;
            Item lacks = lacks(recipe, budget, ingots);
            // Not what is nice to have: leather, diamonds, feathers for a brush.
            if (lacks == Items.IRON_INGOT || lacks == Items.COBBLESTONE || lacks == Items.OAK_LOG || lacks == Items.COAL) {
                noteLacking(recipe, lacks);
            }
            return lacks == null;
        }

        /** What he is short of for {@code recipe}, iron first; coal when only the fire is short, null when he can pay it. */
        @Nullable
        private Item lacks(Recipe recipe, int[] budget, int freeIngots) {
            if (budget[Mat.IRON.ordinal()] < recipe.cost(Mat.IRON)) return Items.IRON_INGOT;
            for (Mat mat : MATS) {
                if (budget[mat.ordinal()] < recipe.cost(mat)) return mat.item != null ? mat.item : Items.OAK_LOG;
            }
            return smeltable(recipe, freeIngots) ? null : Items.COAL;
        }

        /** Keeps the first one, but a plain stone tool somebody has to work without comes before any iron. */
        private void noteLacking(Recipe recipe, Item lacks) {
            if (!noting || wanting != null
                    && (recipe.tier() != ForgeOrderBook.TIER_STONE || wanting.tier() == ForgeOrderBook.TIER_STONE)) return;
            wanting = recipe;
            lacking = lacks;
        }

        /** After {@link #run} found nothing to make: why, for the villager's screen. */
        private boolean becauseNothingToMake() {
            // The player asked for that one, and it comes before all the rest.
            if (orderWaits) return WorkTrouble.because(WorkReason.ORDER_WAITS);
            if (lacking == Items.IRON_INGOT && saving != null) return WorkTrouble.because(WorkReason.NEEDS_IRON, lacking);
            if (lacking != null) return WorkTrouble.because(WorkReason.NEEDS_MATERIALS, lacking);
            return WorkTrouble.because(WorkReason.ALL_WELL);
        }

        /** Queues a job and charges its materials; it counts towards what the workers still need. */
        private void take(Recipe recipe, String reason) {
            charge(recipe);
            countAsMade(recipe);
            jobs.add(new Job(recipe, null, reason, null, canWait));
        }

        private void countAsMade(Recipe recipe) {
            if (recipe.kind() != null) plannedTools[recipe.kind().ordinal()][recipe.tier()]++;
            if (recipe.armorSlot() >= 0) plannedArmor[recipe.armorSlot()][recipe.tier()]++;
            if (recipe == SHIELD) plannedShields++;
            if (recipe == SHEARS) plannedShears++;
            if (recipe == BRUSH) plannedBrushes++;
            if (recipe == BUCKET) plannedBuckets++;
        }

        /**
         * What another smith is on right now counts as made, or both make the one missing tool; and what he still has
         * to fetch for it is not for the village's less urgent work. Read off his running work, so it ends with it
         * (stopped, fled, gave up, dead, unloaded) and nothing is saved. Once orders are left out: they have a claim
         * of their own ({@link StockReserves#claim}).
         */
        private void countOtherSmiths() {
            for (VillagerModel model : ctx.mgr().getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || !npc.isAlive() || model.npcId.equals(ctx.model().npcId)) continue;
                if (!(model.brain().currentActivity() instanceof BlacksmithActivity other) || other.job == null) continue;
                Recipe recipe = other.job.recipe();
                StockReserves.Want order = other.job.order();
                if (recipe == null || order != null && order.once()) continue;
                if (order == null) countAsMade(recipe);
                else keptByOthers.merge(recipe.result(), recipe.count(), Integer::sum);
                Context his = new Context(model.brain(), model, ctx.mgr(), ctx.level(), npc);
                for (Mat mat : MATS) {
                    int has = mat == Mat.WOOD ? woodUnits(his)
                            : countMat(his, mat) + (mat == Mat.IRON ? countItem(his, Items.RAW_IRON) : 0);
                    budget[mat.ordinal()] -= Math.max(0, recipe.cost(mat) - has);
                }
            }
        }

        private int freshTools(ToolKind kind) {
            int planned = 0;
            for (int n : plannedTools[kind.ordinal()]) planned += n;
            return stock.fresh(kind) + planned;
        }

        private int toolsAtLeast(ToolKind kind, int tier) {
            int planned = 0;
            for (int t = tier; t <= ForgeOrderBook.TIER_NETHERITE; t++) planned += plannedTools[kind.ordinal()][t];
            return stock.ownedAtLeast(kind, tier) + planned;
        }

        private int armorAtLeast(int slot, int tier) {
            int planned = 0;
            for (int t = tier; t <= ForgeOrderBook.TIER_NETHERITE; t++) planned += plannedArmor[slot][t];
            return stock.armorAtLeast(slot, tier) + planned;
        }

        /** {@code cheap}: the wood and stone ones; a guard waited with a bare chest while he broke up wooden hoes. */
        private void recycling(boolean cheap) {
            if (!recycle || awayOrders == null && paused(ctx, OLD_PAUSED_UNTIL)) return;
            for (ForgeOrderBook.Recyclable old : stock.recyclables()) {
                if (full()) return;
                ForgeRecycling.Salvage salvage = ForgeRecycling.salvageOf(old.stack().getItem());
                if (salvage == null || salvage.cheap() != cheap) continue;
                jobs.add(new Job(null, old, "unclaimed for a day", null, canWait));
            }
        }

        /**
         * A brush for each Relic Hunter, and one spare. Feathers the archers
         * keep for arrows (ArcherSupplies) are never spent on one.
         */
        private void brushes() {
            int users = stock.brushUsers();
            if (users <= 0) return;
            while (!full() && stock.freshBrushes() + plannedBrushes < users + 1 && affordable(BRUSH)) {
                take(BRUSH, "a brush for the Delver");
            }
        }

        private void shears() {
            while (!full() && stock.freshShears() + plannedShears < stock.shearsUsers()
                    && maxTier >= ForgeOrderBook.TIER_IRON && affordable(SHEARS)) {
                take(SHEARS, "shears for the flock or the berries");
            }
        }

        /**
         * A bucket or two for the wash cauldrons. Cheap, and the farmers bring
         * them back, so it comes early.
         */
        private void farmBuckets() {
            buckets(farmBucketsShort, "a bucket for the wash cauldrons");
        }

        /**
         * Buckets for the rancher to milk while the cook wants a cake: the cake
         * uses the bucket up, so only one cake's worth is kept going round.
         */
        private void milkBuckets() {
            buckets(farmBucketsShort + milkBucketsShort, "a bucket for the rancher's milk");
        }

        /** Buckets until {@code wanted} are planned in this pass. */
        private void buckets(int wanted, String reason) {
            while (!full() && plannedBuckets < wanted
                    && maxTier >= ForgeOrderBook.TIER_IRON && affordable(BUCKET)) {
                take(BUCKET, reason);
            }
        }

        /**
         * Level 100: keep a second netherite template, so the last one is never
         * spent on an upgrade with no way to get another.
         */
        private void templateCopy() {
            if (full() || level < BlacksmithBalance.TEMPLATE_LEVEL) return;
            int templates = budget[Mat.TEMPLATE.ordinal()];
            if (templates >= 1 && templates < 2 && affordable(TEMPLATE_COPY)) {
                take(TEMPLATE_COPY, "copying the netherite template");
            }
        }

        private StockReserves reserves() {
            return StockReserves.get(ctx.level().getServer());
        }

        /**
         * The storage room's Stock tab rows: once orders oldest first, then what the
         * always rows are short. Made as exactly that item, within the smith's skill and
         * stations only: the Products tab, "Best material" and "Save materials" are the
         * village's limits, not the player's. Whatever cannot be queued now keeps its
         * materials out of the village's own jobs below.
         */
        private void playerRows() {
            int[] holdBack = new int[MATS.length];
            for (StockReserves.Want want : reserves().wants(ctx.mgr(), ctx.level(),
                    Profession.BLACKSMITH, ctx.npc().getNpcId())) {
                Recipe recipe = recipeFor(want.item());
                if (recipe == null) continue;
                boolean able = recipe.tier() <= orderTier
                        && (recipe != TEMPLATE_COPY || level >= BlacksmithBalance.TEMPLATE_LEVEL);
                int units = want.units();
                if (awayOrders != null && want.once() && want.row() != null) units -= awayOrders.madeAway(want.row());
                if (!want.once()) units -= keptByOthers.getOrDefault(want.item(), 0);
                while (able && units > 0 && !full() && orderAffordable(recipe)) {
                    takeOrder(recipe, want);
                    units -= recipe.count();
                }
                if (units <= 0) continue;
                orderWaits |= !full();
                int batches = (units + recipe.count() - 1) / recipe.count();
                for (Mat mat : MATS) holdBack[mat.ordinal()] += recipe.cost(mat) * batches;
            }
            for (Mat mat : MATS) {
                if (mat != Mat.WOOD) budget[mat.ordinal()] -= holdBack[mat.ordinal()];
            }
        }

        private boolean orderAffordable(Recipe recipe) {
            return lacks(recipe, orderBudget, orderIngots) == null;
        }

        /** Queues a job for a row. It is the player's work, not the workers', so no worker need counts it. */
        private void takeOrder(Recipe recipe, StockReserves.Want want) {
            charge(recipe);
            jobs.add(new Job(recipe, null, want.once() ? "ordered in the storage room" : "kept in stock", want, false));
        }

        /**
         * One spare per kind for the whole village, of stone until the iron has nothing better to do.
         * With nobody using a kind yet, one cheap stone tool so the next hire is not empty-handed.
         */
        private void spares() {
            for (ForgeOrder.Thing thing : ForgeOrder.Thing.values()) {
                if (!thing.isTool()) continue;
                if (full()) return;
                ToolKind kind = kindOf(thing);
                if (stock.users(kind) > 0) {
                    ForgeOrder.Piece spare = ForgeOrder.spare(this, thing, workersFirst);
                    if (spare != null) take(recipe(spare), "a spare " + name(thing));
                } else if (toolsAtLeast(kind, ForgeOrderBook.TIER_STONE) == 0) {
                    Recipe stone = toolRecipe(kind, ForgeOrderBook.TIER_STONE);
                    if (affordable(stone)) take(stone, "a " + name(thing) + " for the next hire");
                }
            }
        }
    }

    private static String name(ForgeOrder.Thing thing) {
        return thing.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The tool kind of a {@link ForgeOrder.Thing}, or null for shields and armour. */
    @Nullable
    private static ToolKind kindOf(ForgeOrder.Thing thing) {
        return switch (thing) {
            case PICKAXE -> ToolKind.PICKAXE;
            case AXE -> ToolKind.AXE;
            case HOE -> ToolKind.HOE;
            case SWORD -> ToolKind.SWORD;
            default -> null;
        };
    }

    /** The {@link ForgeOrderBook#ARMOR_SLOTS} index of a piece of armour. */
    private static int slotOf(ForgeOrder.Thing thing) {
        return switch (thing) {
            case CHESTPLATE -> 0;
            case HELMET -> 1;
            case LEGGINGS -> 2;
            case BOOTS -> 3;
            default -> throw new IllegalArgumentException(thing.name());
        };
    }

    /** What makes a piece, or null when there is no such thing (stone armour). */
    @Nullable
    private static Recipe recipe(ForgeOrder.Piece piece) {
        ToolKind kind = kindOf(piece.thing());
        if (kind != null) return toolRecipe(kind, piece.tier());
        return piece.thing() == ForgeOrder.Thing.SHIELD ? SHIELD : armorRecipe(slotOf(piece.thing()), piece.tier());
    }

    /** Iron, ingots and raw, in the village's storage and the smith's pack. */
    private static int ironTotal(Context ctx) {
        Map<Item, Integer> stored = storedTotals(ctx);
        return countItem(ctx, Items.IRON_INGOT) + countItem(ctx, Items.RAW_IRON)
                + stored.getOrDefault(Items.IRON_INGOT, 0) + stored.getOrDefault(Items.RAW_IRON, 0);
    }

    @Nullable
    private static IronWatch watch(Context ctx, @Nullable AwayOrderBook away) {
        return away != null ? away.iron(ctx) : ForgeSavings.get(ctx.level().getServer()).watch(ctx.mgr().getVillageId());
    }

    private static void keepWatch(Context ctx, @Nullable AwayOrderBook away, IronWatch watch) {
        if (away != null) away.iron(watch);
        else ForgeSavings.get(ctx.level().getServer()).watch(ctx.mgr().getVillageId(), watch);
    }

    /** After he used iron: a piece of his own iron list starts the village's days anew ({@link IronWatch}). */
    private static void ironSpent(Context ctx, Job made, @Nullable AwayOrderBook away) {
        Recipe recipe = made.recipe();
        if (recipe == null || recipe.cost(Mat.IRON) <= 0) return;
        int iron = ironTotal(ctx);
        IronWatch last = watch(ctx, away);
        boolean hisList = made.order() == null && recipe.tier() == ForgeOrderBook.TIER_IRON
                && (recipe.kind() != null || recipe.armorSlot() >= 0);
        long day = away != null ? away.day() : VillageDays.dayIndex(ctx.level().getDayTime());
        keepWatch(ctx, away, hisList || last == null ? IronWatch.start(iron, day) : last.spent(iron));
    }

    /** Iron went into somebody's worn tool ({@link GearMending}): what comes after it counts as new iron. */
    public static void ironMended(Context smith) {
        IronWatch last = watch(smith, null);
        if (last != null) keepWatch(smith, null, last.spent(ironTotal(smith)));
    }

    private static final java.util.Set<Item> PLAN_ITEMS = java.util.Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE,
            Items.BLACKSTONE, Items.IRON_INGOT, Items.RAW_IRON, Items.LEATHER, Items.DIAMOND, Items.NETHERITE_INGOT,
            Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, Items.NETHERRACK, Items.COPPER_INGOT, Items.FEATHER);

    /**
     * Usable totals of every plan material across valid storage rooms, in one pass. Not what lies in a chest he could
     * not get to a moment ago: he would set off for it again and again, and make nothing else.
     */
    private static Map<Item, Integer> storedTotals(Context ctx) {
        Map<Item, Integer> totals = new java.util.HashMap<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (var chest : StorageBuilding.inventories(ctx.level(), reachable(ctx, storage.getFunctionalBlocks()))) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (PLAN_ITEMS.contains(stack.getItem()) && storage.mayUse(ctx.level(), stack)) {
                        totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    }
                }
            }
        }
        return totals;
    }

    /**
     * What storage holds of a plain material, minus the player's diamond reserve. A Stock
     * tab row may use the reserve: the player asked for it.
     */
    private static int storedAvailable(Context ctx, Mat mat, boolean forOrder) {
        int stored = storedMat(storedTotals(ctx), mat);
        if (mat == Mat.DIAMOND && !forOrder) {
            stored -= BlacksmithSettingsSchema.diamondReserve(
                    settings(ctx).getInt(BlacksmithSettingsSchema.SAVE_MATERIALS));
        }
        if ((mat == Mat.DIAMOND || mat == Mat.NETHERITE) && !forOrder) {
            stored -= GearMending.kept(ctx.mgr(), ctx.level()).getOrDefault(mat.item, 0);
        }
        return Math.max(0, stored);
    }

    /** {ingots, raw iron} the smith may take from storage, ingots first, after the reserve. */
    private static int[] storedIron(Context ctx, boolean forOrder) {
        Map<Item, Integer> stored = storedTotals(ctx);
        int ingots = stored.getOrDefault(Items.IRON_INGOT, 0);
        int raw = stored.getOrDefault(Items.RAW_IRON, 0);
        int mending = forOrder ? 0 : GearMending.kept(ctx.mgr(), ctx.level()).getOrDefault(Items.IRON_INGOT, 0);
        int free = forOrder ? ingots + raw : Math.max(0, ingots + raw - mending - BlacksmithSettingsSchema.ironReserve(
                settings(ctx).getInt(BlacksmithSettingsSchema.SAVE_MATERIALS)));
        int takeIngots = Math.min(Math.max(0, ingots - mending), free);
        int takeRaw = Math.min(raw, free - takeIngots);
        return new int[]{takeIngots, takeRaw};
    }

    // =========================================================================
    // Station work
    // =========================================================================

    /**
     * Heads for a block to do {@link #job} at, or starts work if already beside it. The block and the tile are his
     * from here on; while other smiths have them he does something else at the furnace, or waits.
     *
     * <p>FAILED when there is no such block he can stand at: the session ends, since planning again next tick
     * finds the same.
     */
    private Status goTo(Context ctx, ForgeBuilding forge, SmithPlace.Use use) {
        SmithPlace.Access access = place.take(ctx, forge, use);
        if (access == SmithPlace.Access.BUSY) return whileTaken(ctx, forge, use);
        if (access == SmithPlace.Access.NONE) {
            diary(ctx, "SMITH no " + use + " to stand at");
            job = null;
            phase = null;
            return Status.FAILED;
        }
        station = place.station();
        // At the anvil, one of its two long sides when he can (ForgeBuilding.getStandBeside).
        stand = place.stand();
        // All the way onto the tile, then the last step onto its middle (settling). A walk that counted as
        // arrived within 2 blocks, and a start from up to a tile off, measured through walls: he worked
        // outside the forge, against the wall behind the anvil (players saw it, 10-25).
        if (NavGraph.feetCell(ctx.npc()).equals(stand)) {
            settling = new CraftingStation(station);
        } else {
            move = new MoveActivity(stand, VillagerModel.WALK_SPEED, true);
        }
        return Status.RUNNING;
    }

    /**
     * Another smith has the {@code use} he needs. With room in his pack and the furnace free he smelts the kitchen's
     * gold or spare ore meanwhile, as with nothing to forge; else he waits.
     */
    private Status whileTaken(Context ctx, ForgeBuilding forge, SmithPlace.Use use) {
        job = null;
        phase = null;
        if (use != SmithPlace.Use.FURNACE && freeSlots(ctx) >= FREE_SLOTS_BEFORE_NEXT_JOB
                && place.look(ctx, forge, SmithPlace.Use.FURNACE) == SmithPlace.Access.MINE) {
            Status other = smeltGold(ctx, forge);
            if (other == null) other = smeltSpare(ctx, forge);
            if (other != null) return other;
        }
        diary(ctx, "SMITH the " + use + " is taken or was out of reach a moment ago; waiting");
        waitingFor = use;
        return Status.RUNNING;
    }

    /**
     * Waits for a {@code use} to come free, before any clip starts. Then he plans anew: the other smith may have
     * just made what he was going to.
     */
    private Status tickWaiting(Context ctx, SmithPlace.Use use) {
        ForgeBuilding forge = place.forge(ctx);
        if (forge == null || place.look(ctx, forge, use) != SmithPlace.Access.BUSY) {
            waitingFor = null;
            return chooseNext(ctx);
        }
        if (place.keepWaiting(ctx, forge, use)) return Status.RUNNING;
        diary(ctx, "SMITH gave up waiting for the " + use);
        waitingFor = null;
        return depositOrFinish(ctx);
    }

    private void beginStationWork(Context ctx) {
        if (job == null || phase == null || station == null) return;
        int level = level(ctx);
        switch (phase) {
            case SMELT -> {
                int raw = Math.min(countItem(ctx, Items.RAW_IRON), MAX_SMELT_BATCH);
                // Raw gold goes in after the iron: what the kitchen wants, or on
                // a spare ore visit, all that is carried.
                goldThisLoad = job.recipe() == SMELT_SPARE
                        ? Math.min(countItem(ctx, Items.RAW_GOLD), MAX_SMELT_BATCH - raw)
                        : goldForLoad(ctx, MAX_SMELT_BATCH - raw);
                // Copper is never forged, so it only goes in on a spare ore visit, last.
                copperThisLoad = job.recipe() == SMELT_SPARE
                        ? Math.min(countItem(ctx, Items.RAW_COPPER), MAX_SMELT_BATCH - raw - goldThisLoad)
                        : 0;
                int load = raw + goldThisLoad + copperThisLoad;
                float perCoal = BlacksmithBalance.smeltsPerCoal(level);
                while (smeltCredit < load) {
                    Item fuel = nextFuel(ctx);
                    if (fuel == null || !consumeItems(ctx, fuel, 1)) break;
                    smeltCredit += fuel == Items.COAL || fuel == Items.CHARCOAL
                            ? perCoal : perCoal * ForgeFuel.WOOD_SHARE;
                }
                smeltCount = Math.min(load, (int) smeltCredit);
                if (smeltCount <= 0) {
                    phase = null;
                    job = null;
                    return;
                }
                fuelTrips = 0;
                smeltCredit -= smeltCount;
                boolean blast = ctx.level().getBlockState(station).getBlock() instanceof BlastFurnaceBlock;
                smeltTicksPerItem = Math.max(1, BlacksmithBalance.smeltTicksPerItem(level) / (blast ? 2 : 1));
                workTimer = smeltCount * smeltTicksPerItem;
                lightFurnace(ctx, true);
            }
            case CRAFT, RECYCLE -> workTimer = BlacksmithBalance.craftTicks(level);
        }
        CraftingStation.holdPlace(ctx.npc(), stand, station);
        startWorkClip(ctx);
        diary(ctx, "SMITH " + phase + (phase == Phase.SMELT ? " x" + smeltCount : " " + job.label()));
    }

    /** Starts the clip that shows what is left of the job, played once and paced to end with it (tools/smith). */
    private void startWorkClip(Context ctx) {
        switch (phase) {
            case SMELT -> {
                furnaceVisit = SmithClips.Furnace.of(workTimer);
                visitTicks = 0;
            }
            case RECYCLE -> {
                int slot = carriedRecyclableSlot(ctx);
                play(ctx, SmithClips.melting(workTimer), slot < 0 ? ItemStack.EMPTY : ctx.npc().getInventory().getSlot(slot));
            }
            case CRAFT -> {
                Recipe recipe = job.recipe();
                if (recipe == null) return;
                boolean metalTool = recipe.kind() != null && recipe.tier() > ForgeOrderBook.TIER_STONE;
                play(ctx, SmithClips.making(recipe.station() == Station.SMITHING, metalTool, workTimer),
                        new ItemStack(recipe.result()));
            }
        }
    }

    private static void play(Context ctx, @Nullable SmithClips.Play clip, ItemStack shown) {
        if (clip == null) return;
        ctx.npc().setCookProp(shown);
        ctx.npc().startWorkAnimation(clip.clip(), clip.speed());
    }

    private void tickStationWork(Context ctx) {
        // The anvil, table or furnace broken under his hands: he stops. Nothing is used up before the end of a job.
        if (!worksAt(ctx.level().getBlockState(station).getBlock())) {
            extinguishFurnace(ctx);
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
            ctx.npc().setCookProp(ItemStack.EMPTY);
            workTimer = 0;
            phase = null;
            job = null;
            return;
        }
        // On his spot and square to the station the whole time (a player's window turns him to face them).
        CraftingStation.holdPlace(ctx.npc(), stand, station);
        if (CraftingBubble.due(ctx.level(), station)) CraftingBubble.working(ctx.level(), station, beingMade(ctx), HEAD_TOP);
        // Held up (a player's window, a cleric), he was put to standing: on with what is left of the job.
        if (ctx.npc().getAnimation() == VillagerAnimationState.IDLE) startWorkClip(ctx);
        if (phase == Phase.SMELT && furnaceVisit != null) {
            SmithClips.Play next = furnaceVisit.startingOn(visitTicks++);
            if (next != null) {
                Item ingot = beingMade(ctx);
                play(ctx, next, ingot == null ? ItemStack.EMPTY : new ItemStack(ingot));
            }
        }
        workTimer--;
        if (++stationTicks >= WORK_XP_TICKS) {
            stationTicks = 0;
            ctx.brain().onBlacksmithExperience(ctx, BlacksmithBalance.WORK_POINTS_PER_MINUTE);
        }

        if (phase == Phase.SMELT && workTimer % smeltTicksPerItem == 0) {
            Item ingot = null;
            if (consumeItems(ctx, Items.RAW_IRON, 1)) {
                ingot = Items.IRON_INGOT;
            } else if (goldThisLoad > 0 && consumeItems(ctx, Items.RAW_GOLD, 1)) {
                goldThisLoad--;
                ingot = Items.GOLD_INGOT;
                GoldNeeds.forget(ctx.mgr());
            } else if (copperThisLoad > 0 && consumeItems(ctx, Items.RAW_COPPER, 1)) {
                copperThisLoad--;
                ingot = Items.COPPER_INGOT;
            }
            if (ingot != null) {
                pocket(ctx, VillageItemOwnership.produce(new ItemStack(ingot), ctx.mgr()));
                ctx.level().playSound(null, station, SoundEvents.FURNACE_FIRE_CRACKLE,
                        SoundSource.BLOCKS, 0.5f, 1.0f);
                ctx.brain().onBlacksmithExperience(ctx, BlacksmithBalance.SMELT_POINTS_PER_INGOT);
                if (workTimer <= 0) CraftingBubble.made(ctx.level(), station, new ItemStack(ingot), HEAD_TOP);
            }
        }

        if (workTimer > 0) return;

        if (phase == Phase.CRAFT && job != null && job.recipe() != null) {
            finishCraft(ctx, job.recipe());
        } else if (phase == Phase.RECYCLE && job != null) {
            finishRecycle(ctx);
        }
        extinguishFurnace(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.npc().setCookProp(ItemStack.EMPTY);
        if (phase == Phase.SMELT) workedThisSession = true;
        else if (job != null) planned = planned.stream().filter(later -> later != job).toList();
        phase = null;
        job = null;
    }

    private boolean worksAt(Block block) {
        return phase == Phase.SMELT ? block instanceof AbstractFurnaceBlock : block instanceof AnvilBlock || block instanceof SmithingTableBlock;
    }

    /**
     * What the bubble over the station shows while he works: the tool or armour on the anvil, or the
     * ingot the furnace gives next (iron, then gold, then copper, the order they are smelted in).
     * Nothing while an old tool is melted down: what comes back is only known at the end.
     */
    @Nullable
    private Item beingMade(Context ctx) {
        if (phase == Phase.CRAFT) return job != null && job.recipe() != null ? job.recipe().result() : null;
        if (phase != Phase.SMELT) return null;
        if (countItem(ctx, Items.RAW_IRON) > 0) return Items.IRON_INGOT;
        if (goldThisLoad > 0) return Items.GOLD_INGOT;
        return copperThisLoad > 0 ? Items.COPPER_INGOT : null;
    }

    private void finishCraft(Context ctx, Recipe recipe) {
        if (!pay(ctx, recipe)) {
            diary(ctx, "SMITH could not pay for " + job.label() + "; nothing used");
            return;
        }
        int level = level(ctx);
        ItemStack made = VillageItemOwnership.produce(new ItemStack(recipe.result(), recipe.count()), ctx.mgr());
        boolean tempered = made.isDamageableItem()
                && ctx.level().random.nextFloat() < BlacksmithBalance.temperedChance(level);
        if (tempered) {
            Holder<Enchantment> unbreaking = ctx.level().registryAccess()
                    .registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.UNBREAKING);
            made.enchant(unbreaking, 1);
        }
        pocket(ctx, made);
        CraftingBubble.made(ctx.level(), station, made, HEAD_TOP);
        if (recipe == BUCKET) BucketNeeds.forget(ctx.mgr());
        // No sound here: each player's own game plays the last blow as it lands (SmithBlows).
        diary(ctx, "SMITH crafted " + job.label() + (tempered ? " (tempered)" : ""));
        ironSpent(ctx, job, null);
        if (job.order() != null && job.order().once()) {
            StockReserves.get(ctx.level().getServer()).onMade(ctx.mgr().getVillageId(), job.order().row(),
                    ctx.npc().getNpcId(), recipe.result(), recipe.count());
        }
        float points = BlacksmithBalance.craftPoints(Math.max(0, recipe.tier()));
        if (recipe.armorSlot() >= 0) points *= ARMOR_COST[recipe.armorSlot()] / 4f;
        ctx.brain().onBlacksmithCraft(ctx, points);
        workedThisSession = true;
    }

    /**
     * Melts the old tool down. Material comes back in proportion to the
     * durability left and the smith's recovery rate; fractions go into a running
     * total kept on the smith, and only whole items come out.
     */
    private void finishRecycle(Context ctx) {
        int slot = carriedRecyclableSlot(ctx);
        if (slot < 0) return;
        InventoryManager inv = ctx.npc().getInventory();
        ItemStack old = inv.getSlot(slot).copyWithCount(1);
        ForgeRecycling.Salvage salvage = ForgeRecycling.salvageOf(old.getItem());
        if (salvage == null || !inv.reduceSlot(slot, 1)) return;
        float share = ForgeRecycling.durabilityLeft(old) * BlacksmithBalance.recoveryRate(level(ctx));
        int back = credit(ctx, salvage.material(), salvage.count() * share);
        if (salvage.netheriteScrap() > 0) {
            credit(ctx, Items.NETHERITE_SCRAP, salvage.netheriteScrap() * share);
        }
        if (back > 0) CraftingBubble.made(ctx.level(), station, new ItemStack(salvage.material()), HEAD_TOP);
        diary(ctx, String.format("SMITH recycled %s at %d%% -> %d %s",
                old.getHoverName().getString(), Math.round(ForgeRecycling.durabilityLeft(old) * 100),
                back, salvage.material().getDescription().getString()));
        ctx.brain().onBlacksmithExperience(ctx, BlacksmithBalance.RECYCLE_POINTS);
        workedThisSession = true;
    }

    private static final String TAG_SCRAP = "SmithScrap";

    /** Adds to the smith's running total of {@code material} and hands out the whole items. */
    private static int credit(Context ctx, Item material, float amount) {
        CompoundTag data = ctx.npc().getBrainData();
        CompoundTag scrap = data.getCompound(TAG_SCRAP);
        String key = BuiltInRegistries.ITEM.getKey(material).toString();
        float total = scrap.getFloat(key) + amount;
        int whole = (int) Math.floor(total + 1e-4f);
        scrap.putFloat(key, Math.max(0f, total - whole));
        data.put(TAG_SCRAP, scrap);
        if (whole > 0) {
            pocket(ctx, VillageItemOwnership.produce(new ItemStack(material, whole), ctx.mgr()));
        }
        return whole;
    }

    /** Into his pack, or at his feet when that is full: never gone. */
    private static void pocket(Context ctx, ItemStack made) {
        if (!ctx.npc().getInventory().addItem(made)) ItemLossLog.drop(ctx, made.copy(), "no room in the smith's pack");
    }

    /** Slot of a carried tool that is stamped and due for melting down, or -1. */
    private static int carriedRecyclableSlot(Context ctx) {
        InventoryManager inv = ctx.npc().getInventory();
        long now = ctx.level().getGameTime();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            if (inv.mayUseAsMaterial(inv.getSlot(i)) && ForgeRecycling.isRecyclable(inv.getSlot(i), now)) return i;
        }
        return -1;
    }

    /** Whether his pack is full of things for storage, and no storage room he can get to takes any of them. */
    private static boolean isStuffed(Context ctx) {
        return freeSlots(ctx) == 0 && DepositActivity.countPotentiallyDepositable(ctx) > 0
                && DepositActivity.countDepositable(ctx) == 0;
    }

    /** Empty inventory slots the villager still has. */
    private static int freeSlots(Context ctx) {
        InventoryManager inv = ctx.npc().getInventory();
        int free = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            if (inv.getSlot(i).isEmpty()) free++;
        }
        return free;
    }

    private Status depositOrFinish(Context ctx) {
        if (DepositActivity.countDepositable(ctx) > 0) {
            sub = new DepositActivity();
            finishAfterSub = true;
            return Status.RUNNING;
        }
        return workedThisSession ? Status.DONE : Status.FAILED;
    }

    // =========================================================================
    // Furnace theatre
    // =========================================================================

    private void lightFurnace(Context ctx, boolean lit) {
        if (station == null) return;
        BlockState state = ctx.level().getBlockState(station);
        if (state.getBlock() instanceof AbstractFurnaceBlock
                && state.hasProperty(AbstractFurnaceBlock.LIT)) {
            ctx.level().setBlock(station, state.setValue(AbstractFurnaceBlock.LIT, lit), 3);
            furnaceLit = lit;
        }
    }

    private void extinguishFurnace(Context ctx) {
        if (furnaceLit) lightFurnace(ctx, false);
    }

    // =========================================================================
    // Inventory helpers
    // =========================================================================

    private static int countItem(Context ctx, Item item) {
        int total = 0;
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (stack.getItem() == item && inv.mayUseAsMaterial(stack)) total += stack.getCount();
        }
        return total;
    }

    /** Handles the pack pays for: one per log, one per two planks. */
    private static int woodUnits(Context ctx) {
        InventoryManager inv = ctx.npc().getInventory();
        int logs = 0;
        int planks = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!inv.mayUseAsMaterial(stack)) continue;
            if (stack.is(ItemTags.LOGS)) logs += stack.getCount();
            else if (stack.is(ItemTags.PLANKS)) planks += stack.getCount();
        }
        return logs + planks / 2;
    }

    /** Takes all {@code recipe} costs out of the pack, or nothing when any of it is short. */
    private static boolean pay(Context ctx, Recipe recipe) {
        InventoryManager inv = ctx.npc().getInventory();
        int[] counts = new int[InventoryManager.SIZE];
        for (int i = 0; i < counts.length; i++) {
            if (inv.mayUseAsMaterial(inv.getSlot(i))) counts[i] = inv.getSlot(i).getCount();
        }
        ForgeBill bill = new ForgeBill(counts);
        for (Mat mat : MATS) {
            int left = recipe.cost(mat);
            if (left == 0) continue;
            if (mat == Mat.WOOD) {
                if (!bill.handles(i -> inv.getSlot(i).is(ItemTags.LOGS), i -> inv.getSlot(i).is(ItemTags.PLANKS), left)) return false;
                continue;
            }
            for (Item item : mat.items) {
                int n = Math.min(left, countItem(ctx, item));
                if (n > 0 && bill.take(i -> inv.getSlot(i).getItem() == item, n)) left -= n;
            }
            if (left > 0) return false;
        }
        int[] taken = bill.taken();
        for (int i = 0; i < taken.length; i++) {
            if (taken[i] > 0) inv.reduceSlot(i, taken[i]);
        }
        return true;
    }

    /** What goes into the furnace next: coal, then the wood no planned handle needs; null when that is all. */
    @Nullable
    private Item nextFuel(Context ctx) {
        if (countItem(ctx, Items.COAL) > 0) return Items.COAL;
        if (countItem(ctx, Items.CHARCOAL) > 0) return Items.CHARCOAL;
        net.minecraft.tags.TagKey<Item> kind = switch (ForgeFuel.nextWood(carriedWood(ctx, ItemTags.LOGS),
                carriedWood(ctx, ItemTags.PLANKS), handlesPlanned)) {
            case PLANK -> ItemTags.PLANKS;
            case LOG -> ItemTags.LOGS;
            case NONE -> null;
        };
        if (kind == null) return null;
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (inv.mayUseAsMaterial(stack) && stack.is(kind)) return stack.getItem();
        }
        return null;
    }

    private static int carriedCoal(Context ctx) {
        return countItem(ctx, Items.COAL) + countItem(ctx, Items.CHARCOAL);
    }

    /** Logs or planks ({@code kind}) in the pack, any wood. */
    private static int carriedWood(Context ctx, net.minecraft.tags.TagKey<Item> kind) {
        InventoryManager inv = ctx.npc().getInventory();
        int total = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (inv.mayUseAsMaterial(stack) && stack.is(kind)) total += stack.getCount();
        }
        return total;
    }

    /** What the pack holds of everything that pays for {@code mat}. */
    private static int countMat(Context ctx, Mat mat) {
        int total = 0;
        for (Item item : mat.items) total += countItem(ctx, item);
        return total;
    }

    /** {@code stored}'s total of everything that pays for {@code mat}. */
    private static int storedMat(Map<Item, Integer> stored, Mat mat) {
        int total = 0;
        for (Item item : mat.items) total += stored.getOrDefault(item, 0);
        return total;
    }

    /** The item of {@code mat} storage holds most of; {@link Mat#item} on a tie or when there is none. */
    private static Item mostStored(Map<Item, Integer> stored, Mat mat) {
        Item best = mat.item;
        for (Item item : mat.items) {
            if (stored.getOrDefault(item, 0) > stored.getOrDefault(best, 0)) best = item;
        }
        return best;
    }


    private static boolean consumeItems(Context ctx, Item item, int amount) {
        InventoryManager inv = ctx.npc().getInventory();
        int remaining = amount;
        for (int i = 0; i < InventoryManager.SIZE && remaining > 0; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!inv.mayUseAsMaterial(stack) || stack.getItem() != item) continue;
            int take = Math.min(remaining, stack.getCount());
            inv.reduceSlot(i, take);
            remaining -= take;
        }
        return remaining == 0;
    }

    // =========================================================================
    // Village queries
    // =========================================================================

    /** The village's first forge, for the away smith; at work each has his own ({@link SmithPlace#forgeOf}). */
    @Nullable
    private static ForgeBuilding findForge(Context ctx) {
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof ForgeBuilding forge && forge.isValid()) return forge;
        }
        return null;
    }

    @Nullable
    private static StorageBuilding storageWith(Context ctx, StorageBuilding.ResourceType type) {
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()
                    && storage.hasResource(ctx.level(), type)) {
                return storage;
            }
        }
        return null;
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }

    /** Cheap pre-check for brain scoring: is there anything to make or melt down? */
    public static boolean hasWork(Context ctx) {
        if (!settings(ctx).getBool(BlacksmithSettingsSchema.WORK_ENABLED)) return WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        ForgeBuilding forge = SmithPlace.forgeOf(ctx.mgr(), ctx.model().npcId);
        if (forge == null) return WorkTrouble.because(WorkReason.NO_WORKPLACE);
        if (carriedRecyclableSlot(ctx) >= 0) return true;
        if (isStuffed(ctx)) return WorkTrouble.because(WorkReason.STORAGE_FULL);
        Planner planner = new Planner(ctx, 0f, forge, true, null);
        return !planner.run().isEmpty() || hasGoldToSmelt(ctx, forge) || hasSpareToSmelt(ctx, forge)
                || planner.becauseNothingToMake();
    }


    // =========================================================================
    // Offline catch-up
    // =========================================================================

    /** Planning passes the catch-up runs at most; each queues up to {@link #QUEUE_SIZE} jobs. */
    private static final int OFFLINE_MAX_PASSES = 250;

    /** Spare ore a smelting visit takes, in the live order: iron, gold, then copper (only ever sold). */
    private static final Item[][] SPARE_ORE = {
            {Items.RAW_IRON, Items.IRON_INGOT}, {Items.RAW_GOLD, Items.GOLD_INGOT}, {Items.RAW_COPPER, Items.COPPER_INGOT}};

    /**
     * What the smith made while nobody was near.
     *
     * @param made     items made (into storage; away, a Stock tab order's into the smith's pack)
     * @param used     materials taken, raw ore and fuel included
     * @param points   forge points earned, before the daily rule (away: already paid)
     * @param jobs     items forged
     * @param smelted  ingots smelted on their own: gold for the kitchen, spare ore to sell
     * @param sessions queues worked through (live fetches a queue's materials together and banks together)
     * @param ticks    work time used
     * @param stop     why the work ended while there was more to do ("time", "storage full",
     *                 "no fuel to smelt"), else null
     */
    public record OfflineWork(Map<Item, Integer> made, Map<Item, Integer> used, float points, int jobs,
                              int smelted, int sessions, long ticks, @Nullable String stop) {}

    /**
     * Where the new away calculator keeps the Stock tab once orders forged away: told to
     * the Stock tab at its WRITE, so a preview, or a catch-up begun again after a restart,
     * changes no order.
     */
    public interface AwayOrderBook {
        /** Units already made away for once row {@code row}. */
        int madeAway(UUID row);

        /** {@code count} of {@code item} made for {@code row}; {@code stored}: put in storage, else kept in the pack. */
        void made(UUID row, Item item, UUID maker, int count, boolean stored);

        /** The village day being worked. */
        long day();

        /** Whether the village's iron still grows, as of the run so far ({@link ForgeSavings} before its first day). */
        @Nullable
        IronWatch iron(Context ctx);

        void iron(IronWatch watch);
    }

    /**
     * What the away calculator ({@code economy/away/jobs/BlacksmithAway}) gives {@link #workOffline}.
     *
     * @param payNow    forge points paid at once, job by job, so a level-up counts for the next job (S7)
     * @param tripTicks a storage trip per queue and per furnace load
     * @param orders    the run's once orders, told at WRITE
     */
    public record AwayHooks(java.util.function.Consumer<Float> payNow, long tripTicks, AwayOrderBook orders) {}

    /**
     * The smith's work while the village was unloaded, planned exactly as live:
     * only what the village is short of (missing and worn tools, a pair of shears
     * per rancher and per farmer growing berries or cocoa, a shield per guard, armour, upgrades, one spare per
     * kind, the Stock tab rows). Paid from the smith's pack and the storage chests
     * it can reach, above what the Stock tab holds; stops when the plan is empty,
     * the time is used up or storage is full. With nothing left to forge it smelts
     * the kitchen's gold and, with "Smelting" on, the spare ore, as live.
     *
     * <p>Fixed in round 9 of the away calculator rebuild:
     * old tools are never melted down away and no longer fill the queue (S1); wood
     * burns as fuel as live, and raw iron with no fuel at all stays raw (S2); a job
     * is counted before anything is taken and every part checked, short ones put
     * back (S3); chests the smith wrote off as out of reach are skipped, as the
     * enchanter (S4); gold and spare ore (S5); the skill is read again for every
     * job, so a level-up counts at once (S7); a once order put in
     * storage is told as delivered too, or the Stock tab took it for lost and had
     * it made again (S10).
     */
    public static OfflineWork workOffline(Context ctx, long workTicks, AwayHooks hooks) {
        Offline work = new Offline(ctx, workTicks, hooks);
        work.run();
        return work.result();
    }

    /** One run of {@link #workOffline}. */
    private static final class Offline {
        private final Context ctx;
        private final long workTicks;
        private final AwayHooks hooks;
        private final long tripTicks;
        private final Map<Item, Integer> made = new java.util.LinkedHashMap<>();
        private final Map<Item, Integer> used = new java.util.LinkedHashMap<>();
        @Nullable private ForgeBuilding forge;
        private long ticksLeft;
        private float points;
        /** Smelts the part-used fuel still pays for. */
        private float fuelCredit;
        private int jobs;
        private int smelted;
        private int sessions;
        @Nullable private String stop;

        Offline(Context ctx, long workTicks, AwayHooks hooks) {
            this.ctx = ctx;
            this.workTicks = workTicks;
            this.hooks = hooks;
            this.tripTicks = hooks.tripTicks();
            this.ticksLeft = workTicks;
        }

        OfflineWork result() {
            return new OfflineWork(made, used, points, jobs, smelted, sessions, workTicks - ticksLeft, stop);
        }

        void run() {
            forge = findForge(ctx);
            if (forge == null) return;
            // Counts kept for 100 ticks would be another away day's: many steps run in one tick.
            BucketNeeds.forget(ctx.mgr());
            GoldNeeds.forget(ctx.mgr());
            boolean planEmpty = false;
            for (int pass = 0; pass < OFFLINE_MAX_PASSES && stop == null; pass++) {
                List<Job> queue = new Planner(ctx, fuelCredit, forge, false,
                        hooks.orders()).run();
                if (queue.isEmpty()) {
                    planEmpty = true;
                    break;
                }
                boolean madeAny = false;
                for (Job job : queue) {
                    // Melt-down jobs are never planned away (S1); the check stays for safety.
                    if (job.recipe() == null) continue;
                    // The queue's materials come in one trip and its work is banked in one.
                    if (forgeOne(job, madeAny ? 0L : tripTicks)) madeAny = true;
                    if (stop != null) break;
                }
                if (!madeAny) break;
                sessions++;
            }
            // As live: the kitchen's gold and the spare ore only once there is nothing to forge.
            if (planEmpty && stop == null) smeltLeftovers();
        }

        /** One job, paid in full or not made. True when it was made. */
        private boolean forgeOne(Job job, long trip) {
            Recipe recipe = job.recipe();
            int level = level(ctx);
            int ingots = countItem(ctx, Items.IRON_INGOT) + storedFree(ctx, Items.IRON_INGOT);
            int raw = Math.max(0, recipe.cost(Mat.IRON) - ingots);
            long work = BlacksmithBalance.craftTicks(level) + (long) raw * smeltTicks(level);
            if (trip + work > ticksLeft) {
                stop = "time";
                return false;
            }
            ItemStack product = VillageItemOwnership.produce(
                    new ItemStack(recipe.result(), recipe.count()), ctx.mgr());
            // A full storage room stalls the live smith too.
            StorageBuilding room = roomFor(ctx, product);
            if (room == null) {
                stop = "storage full";
                return false;
            }
            Payment pay = new Payment();
            int smeltedForJob = pay.forRecipe(recipe, raw, level);
            if (smeltedForJob < 0) {
                pay.refund();
                return false;
            }
            pay.count();

            if (product.isDamageableItem()
                    && ctx.level().random.nextFloat() < BlacksmithBalance.temperedChance(level)) {
                Holder<Enchantment> unbreaking = ctx.level().registryAccess()
                        .registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.UNBREAKING);
                product.enchant(unbreaking, 1);
            }
            made.merge(recipe.result(), recipe.count(), Integer::sum);
            boolean once = job.order() != null && job.order().once() && job.order().row() != null;
            // Away, a once order stays in the pack as live after the anvil: on its way, kept from
            // the workers' later away days, banked by the smith after you are back.
            boolean kept = once && ctx.npc().getInventory().addItem(product.copy());
            if (!kept) {
                room.depositItems(ctx.level(), product);
                if (!product.isEmpty()) ctx.npc().getInventory().addItem(product);
            }
            if (recipe == BUCKET) BucketNeeds.forget(ctx.mgr());
            // Told at WRITE; one put in storage is told as delivered too (S10).
            if (once) {
                hooks.orders().made(job.order().row(), recipe.result(), ctx.npc().getNpcId(),
                        recipe.count(), !kept);
            }
            StockReserves.get(ctx.level().getServer()).forgetCounts();
            ironSpent(ctx, job, hooks.orders());

            float craft = BlacksmithBalance.craftPoints(Math.max(0, recipe.tier()));
            if (recipe.armorSlot() >= 0) craft *= ARMOR_COST[recipe.armorSlot()] / 4f;
            earn(craft + smeltedForJob * BlacksmithBalance.SMELT_POINTS_PER_INGOT
                    + work / (float) WORK_XP_TICKS * BlacksmithBalance.WORK_POINTS_PER_MINUTE);
            ticksLeft -= trip + work;
            jobs++;
            return true;
        }

        /**
         * With nothing left to forge (S5): the raw gold the kitchen wants ({@link GoldNeeds}),
         * then with "Smelting" on the spare raw iron, gold and copper into ingots to sell, as
         * live {@code smeltGold} and {@code smeltSpare}: loads of {@link #MAX_SMELT_BATCH} at
         * most, a trip to storage only for {@link #SPARE_MIN_LOAD} or more, what is carried always.
         */
        private void smeltLeftovers() {
            if (forge.getBestFurnacePos() == null) return;
            GoldNeeds.forget(ctx.mgr());
            int gold = Math.min(GoldNeeds.ingotsWanted(ctx.mgr(), ctx.level()), have(Items.RAW_GOLD));
            while (gold > 0 && stop == null) {
                int[] wants = new int[SPARE_ORE.length];
                wants[1] = Math.min(gold, MAX_SMELT_BATCH);
                int load = smeltLoad(wants, countItem(ctx, Items.RAW_GOLD) >= wants[1] ? 0L : tripTicks);
                if (load <= 0) break;
                gold -= load;
                GoldNeeds.forget(ctx.mgr());
            }
            if (stop != null || !settings(ctx).getBool(BlacksmithSettingsSchema.SMELT_SPARE_ORE)) return;
            while (stop == null) {
                int carried = carriedSpareOre(ctx);
                int stored = 0;
                for (Item[] ore : SPARE_ORE) stored += storedFree(ctx, ore[0]);
                if (carried <= 0 && stored < SPARE_MIN_LOAD) return;
                // As live: what is only sold never burns the village's last coal and wood.
                if (ForgeFuel.toSpare(fuelCredit, BlacksmithBalance.smeltsPerCoal(level(ctx)), 0, 0,
                        have(Items.COAL) + have(Items.CHARCOAL), carriedWood(ctx, ItemTags.LOGS) + carriedWood(ctx, ItemTags.PLANKS)
                                + storedWoodCounts(ctx, ItemTags.LOGS) + storedWoodCounts(ctx, ItemTags.PLANKS))
                        < Math.min(MAX_SMELT_BATCH, carried + stored)) return;
                int[] wants = new int[SPARE_ORE.length];
                int room = MAX_SMELT_BATCH;
                for (int i = 0; i < SPARE_ORE.length; i++) {
                    // Storage is only worth the walk for a full enough load.
                    int from = countItem(ctx, SPARE_ORE[i][0])
                            + (carried + stored >= SPARE_MIN_LOAD ? storedFree(ctx, SPARE_ORE[i][0]) : 0);
                    wants[i] = Math.min(room, from);
                    room -= wants[i];
                }
                boolean fetch = false;
                for (int i = 0; i < SPARE_ORE.length; i++) fetch |= wants[i] > countItem(ctx, SPARE_ORE[i][0]);
                if (smeltLoad(wants, fetch ? tripTicks : 0L) <= 0) return;
            }
        }

        /**
         * One furnace load, {@code wants[i]} of {@link #SPARE_ORE}'s ore {@code i}: time, room for
         * the ingots and fuel first, then the ore taken and the ingots stored. How many smelted.
         */
        private int smeltLoad(int[] wants, long trip) {
            int level = level(ctx);
            int load = 0;
            for (int want : wants) load += want;
            if (load <= 0) return 0;
            long work = (long) load * smeltTicks(level);
            if (trip + work > ticksLeft) {
                stop = "time";
                return 0;
            }
            List<ItemStack> ingots = new ArrayList<>();
            for (int i = 0; i < wants.length; i++) {
                if (wants[i] <= 0) continue;
                ItemStack out = VillageItemOwnership.produce(new ItemStack(SPARE_ORE[i][1], wants[i]), ctx.mgr());
                if (roomFor(ctx, out) == null) {
                    stop = "storage full";
                    return 0;
                }
                ingots.add(out);
            }
            Payment pay = new Payment();
            for (int i = 0; i < wants.length; i++) {
                if (wants[i] > 0 && pay.take(SPARE_ORE[i][0], wants[i]) < wants[i]) {
                    pay.refund();
                    return 0;
                }
            }
            if (!pay.burn(load, level)) {
                pay.refund();
                stop = "no fuel to smelt";
                return 0;
            }
            pay.count();
            for (ItemStack out : ingots) {
                made.merge(out.getItem(), out.getCount(), Integer::sum);
                StorageBuilding room = roomFor(ctx, out);
                if (room != null) room.depositItems(ctx.level(), out);
                if (!out.isEmpty()) ctx.npc().getInventory().addItem(out);
            }
            StockReserves.get(ctx.level().getServer()).forgetCounts();
            earn(load * BlacksmithBalance.SMELT_POINTS_PER_INGOT
                    + work / (float) WORK_XP_TICKS * BlacksmithBalance.WORK_POINTS_PER_MINUTE);
            ticksLeft -= trip + work;
            smelted += load;
            return load;
        }

        /** Ticks an ingot takes at the forge's best furnace: a blast furnace halves it, as live. */
        private int smeltTicks(int level) {
            BlockPos furnace = forge.getBestFurnacePos();
            // Never loads a chunk: an unloaded furnace counts as a plain one.
            boolean blast = furnace != null && ctx.level().isLoaded(furnace)
                    && ctx.level().getBlockState(furnace).getBlock() instanceof BlastFurnaceBlock;
            return Math.max(1, BlacksmithBalance.smeltTicksPerItem(level) / (blast ? 2 : 1));
        }

        private void earn(float earned) {
            if (earned <= 0f) return;
            points += earned;
            hooks.payNow().accept(earned);
        }

        /** {@code item} the smith may take: its pack, then the storage chests it can reach. */
        private int have(Item item) {
            return countItem(ctx, item) + storedFree(ctx, item);
        }

        /** One job's payment: what came out, so a short one can be put back (S3). */
        private final class Payment {
            private final List<ItemStack> taken = new ArrayList<>();
            private final float creditBefore = fuelCredit;

            /**
             * A recipe's whole price, counted before anything is taken, then taken and every part
             * checked. The ingots smelted for it, or -1 when it could not be paid ({@link #refund}).
             */
            int forRecipe(Recipe recipe, int raw, int level) {
                if (raw > 0 && forge.getBestFurnacePos() == null) return -1;
                int logs = carriedWood(ctx, ItemTags.LOGS) + storedWoodCounts(ctx, ItemTags.LOGS);
                int planks = carriedWood(ctx, ItemTags.PLANKS) + storedWoodCounts(ctx, ItemTags.PLANKS);
                if (logs + planks / 2 < recipe.cost(Mat.WOOD)) return -1;
                // As the planner counts it: handles from logs, the planks into the fire.
                if (!ForgeFuel.pays(raw, fuelCredit, BlacksmithBalance.smeltsPerCoal(level),
                        have(Items.COAL) + have(Items.CHARCOAL), logs, planks, recipe.cost(Mat.WOOD))) return -1;
                for (Mat mat : MATS) {
                    int n = recipe.cost(mat);
                    if (n == 0 || mat == Mat.WOOD) continue;
                    int there = 0;
                    for (Item item : mat.items) there += have(item);
                    if (mat == Mat.IRON) there += have(Items.RAW_IRON);
                    if (there < n) return -1;
                }

                for (int i = 0; i < recipe.cost(Mat.WOOD); i++) {
                    if (!woodUnit()) return -1;
                }
                int smelts = 0;
                for (Mat mat : MATS) {
                    int n = recipe.cost(mat);
                    if (n == 0 || mat == Mat.WOOD) continue;
                    int left = n;
                    for (Item item : mat.items) left -= take(item, left);
                    if (mat == Mat.IRON && left > 0) {
                        int rawTaken = take(Items.RAW_IRON, left);
                        left -= rawTaken;
                        smelts = rawTaken;
                    }
                    if (left > 0) return -1;
                }
                if (smelts > 0 && !burn(smelts, level)) return -1;
                return smelts;
            }

            /**
             * Fuel for {@code smelts} ingots: the part-used load first, then coal and charcoal down to
             * the last few, planks, logs (planks first: they pay half a handle), then the last coal.
             * Wood burns as live (S2).
             */
            boolean burn(int smelts, int level) {
                float perCoal = BlacksmithBalance.smeltsPerCoal(level);
                fuelCredit -= smelts;
                if (fuelCredit >= 0f) return true;
                int coal = have(Items.COAL) + have(Items.CHARCOAL);
                int wood = carriedWood(ctx, ItemTags.LOGS) + carriedWood(ctx, ItemTags.PLANKS)
                        + storedWoodCounts(ctx, ItemTags.LOGS) + storedWoodCounts(ctx, ItemTags.PLANKS);
                while (fuelCredit < 0f) {
                    if (ForgeFuel.burnsCoal(coal, wood)) {
                        if (take(Items.COAL, 1) != 1 && take(Items.CHARCOAL, 1) != 1) return false;
                        coal--;
                        fuelCredit += perCoal;
                    } else if (wood <= 0) {
                        return false;
                    } else if (takeWood(ItemTags.PLANKS, 1) == 1 || takeWood(ItemTags.LOGS, 1) == 1) {
                        wood--;
                        fuelCredit += perCoal * ForgeFuel.WOOD_SHARE;
                    } else {
                        wood = 0;
                    }
                }
                return true;
            }

            /** Up to {@code amount} of {@code item}, the pack first, then reachable storage. How many came. */
            int take(Item item, int amount) {
                if (amount <= 0) return 0;
                InventoryManager inv = ctx.npc().getInventory();
                int left = amount;
                for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
                    ItemStack stack = inv.getSlot(i);
                    if (!inv.mayUseAsMaterial(stack) || stack.getItem() != item) continue;
                    int n = Math.min(left, stack.getCount());
                    taken.add(stack.copyWithCount(n));
                    inv.reduceSlot(i, n);
                    left -= n;
                }
                if (left > 0) left -= takeStored(ctx, item, left, taken);
                return amount - left;
            }

            /** One handle: a log, else two planks, which are worth more in the fire ({@link ForgeFuel#burnable}). */
            boolean woodUnit() {
                return takeWood(ItemTags.LOGS, 1) == 1 || takeWood(ItemTags.PLANKS, 2) == 2;
            }

            /** Up to {@code amount} logs or planks, any wood, the pack first. How many came. */
            int takeWood(net.minecraft.tags.TagKey<Item> kind, int amount) {
                InventoryManager inv = ctx.npc().getInventory();
                int left = amount;
                for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
                    ItemStack stack = inv.getSlot(i);
                    if (!inv.mayUseAsMaterial(stack) || !stack.is(kind)) continue;
                    int n = Math.min(left, stack.getCount());
                    taken.add(stack.copyWithCount(n));
                    inv.reduceSlot(i, n);
                    left -= n;
                }
                if (left > 0) left -= takeStoredWood(ctx, kind, left, taken);
                return amount - left;
            }


            /** Puts everything taken back: the pack first, then storage; the part-used fuel as it was. */
            void refund() {
                fuelCredit = creditBefore;
                InventoryManager inv = ctx.npc().getInventory();
                for (ItemStack stack : taken) {
                    if (inv.addItem(stack.copy())) continue;
                    ItemStack rest = stack.copy();
                    for (Building building : ctx.mgr().getBuildings()) {
                        if (rest.isEmpty()) break;
                        if (building instanceof StorageBuilding storage && storage.isValid()) {
                            storage.depositItems(ctx.level(), rest);
                        }
                    }
                }
                taken.clear();
                StockReserves.get(ctx.level().getServer()).forgetCounts();
            }

            /** The payment went through: counted as used. */
            void count() {
                for (ItemStack stack : taken) used.merge(stack.getItem(), stack.getCount(), Integer::sum);
                taken.clear();
            }
        }
    }

    /** First storage room with space for the whole stack, or null. */
    @Nullable
    private static StorageBuilding roomFor(Context ctx, ItemStack stack) {
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()
                    && storage.canAcceptAll(ctx.level(), stack)) {
                return storage;
            }
        }
        return null;
    }

    /** Chests the smith wrote off as out of reach for now, as the enchanter's {@code storageAvailable} (S4). */
    private static List<BlockPos> reachable(Context ctx, java.util.Collection<BlockPos> chests) {
        long now = ctx.level().getGameTime();
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos pos : chests) {
            if (!ctx.brain().isChestUnreachable(pos, now)) result.add(pos);
        }
        return result;
    }

    /** What the Stock tab leaves the smith of {@code item}: MAX_VALUE when it holds none back. */
    private static int stockFree(Context ctx, Item item) {
        return StockReserves.get(ctx.level().getServer()).free(ctx.mgr(), ctx.level(), item, Profession.BLACKSMITH);
    }

    /** {@code item} in the storage chests the smith can reach, above what the Stock tab holds back. */
    private static int storedFree(Context ctx, Item item) {
        ItemStack wanted = new ItemStack(item);
        int found = 0;
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            List<BlockPos> chests = reachable(ctx, storage.findChestsWithItem(ctx.level(), wanted));
            for (var chest : StorageBuilding.inventories(ctx.level(), chests)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (stack.getItem() == item && storage.mayUse(ctx.level(), stack)) found += stack.getCount();
                }
            }
        }
        return found <= 0 ? 0 : Math.min(found, stockFree(ctx, item));
    }

    /**
     * Takes up to {@code amount} of {@code item} from the reachable chests into {@code into}. One
     * withdrawal hands over one kind of stack (the village's own or unbound), so a chest is asked
     * until it has none left (S3). How many came.
     */
    private static int takeStored(Context ctx, Item item, int amount, List<ItemStack> into) {
        int left = Math.min(amount, stockFree(ctx, item));
        int wanted = left;
        ItemStack sample = new ItemStack(item);
        for (Building building : ctx.mgr().getBuildings()) {
            if (left <= 0) break;
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (BlockPos pos : reachable(ctx, storage.findChestsWithItem(ctx.level(), sample))) {
                while (left > 0) {
                    ItemStack got = storage.withdrawItemFromChest(ctx.level(), pos, sample, left);
                    if (got.isEmpty()) break;
                    left -= got.getCount();
                    into.add(got);
                }
                if (left <= 0) break;
            }
        }
        if (left < wanted) StockReserves.get(ctx.level().getServer()).forgetCounts();
        return wanted - left;
    }

    /** Logs or planks ({@code kind}) in the reachable chests, each wood above what the Stock tab holds. */
    private static int storedWoodCounts(Context ctx, net.minecraft.tags.TagKey<Item> kind) {
        Map<Item, Integer> counts = new java.util.HashMap<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            List<BlockPos> chests = reachable(ctx,
                    storage.findChestsWithResource(ctx.level(), StorageBuilding.ResourceType.WOOD));
            for (var chest : StorageBuilding.inventories(ctx.level(), chests)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (stack.is(kind) && storage.mayUse(ctx.level(), stack)) {
                        counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    }
                }
            }
        }
        int total = 0;
        for (Map.Entry<Item, Integer> entry : counts.entrySet()) {
            total += Math.min(entry.getValue(), stockFree(ctx, entry.getKey()));
        }
        return total;
    }


    /** Takes up to {@code amount} logs or planks ({@code kind}), any wood, from the reachable chests. */
    private static int takeStoredWood(Context ctx, net.minecraft.tags.TagKey<Item> kind, int amount,
                                      List<ItemStack> into) {
        int left = amount;
        Map<Item, Integer> freeLeft = new java.util.HashMap<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (left <= 0) break;
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            List<BlockPos> chests = reachable(ctx,
                    storage.findChestsWithResource(ctx.level(), StorageBuilding.ResourceType.WOOD));
            boolean changed = false;
            for (var chest : StorageBuilding.inventories(ctx.level(), chests)) {
                for (int i = 0; i < chest.size() && left > 0; i++) {
                    ItemStack stack = chest.peek(i);
                    if (stack.isEmpty() || !stack.is(kind) || !storage.mayUse(ctx.level(), stack)) continue;
                    // Read before the take: an emptied stack says air.
                    Item wood = stack.getItem();
                    int free = freeLeft.computeIfAbsent(wood, item -> stockFree(ctx, item));
                    int n = Math.min(left, Math.min(free, stack.getCount()));
                    if (n <= 0) continue;
                    ItemStack got = chest.take(i, n);
                    if (got.isEmpty()) continue;
                    into.add(got);
                    left -= got.getCount();
                    freeLeft.put(wood, free - got.getCount());
                    changed = true;
                }
                if (left <= 0) break;
            }
            if (changed) storage.invalidateContentIndex();
        }
        if (left < amount) StockReserves.get(ctx.level().getServer()).forgetCounts();
        return amount - left;
    }
}
