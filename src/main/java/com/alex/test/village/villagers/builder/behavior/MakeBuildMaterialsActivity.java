package com.alex.test.village.villagers.builder.behavior;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ChestActivity;
import com.alex.test.village.brain.CraftingBubble;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Kind;
import com.alex.test.village.villagers.builder.craft.RecipeBook;
import com.alex.test.village.villagers.builder.project.BuildOrders;
import com.alex.test.village.villagers.builder.project.BuildProjects;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import com.alex.test.village.villagers.builder.project.GivenBlocks;
import com.alex.test.village.villagers.builder.project.ShortWhy;
import com.alex.test.village.villagers.builder.settings.BuilderSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.google.common.base.Suppliers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The Builder making blocks an order is short of (rounds 5 and 6 of
 * docs/plans/2026-10-23-builder-makes-missing-blocks.md), from a {@link MaterialPlanner} plan:
 * fetches what the plan takes from storage, then works each step at a storage room's
 * stonecutter, crafting table or furnace (one villager per station, {@link CraftingStation}).
 *
 * <p>The furnace is only shown burning: what he smelts and burns goes from pack to pack, a lot at a time, and never
 * through the furnace's own slots, where a player's things may lie.
 *
 * <p>A village run uses the village's goods in the pack; what it makes is the village's
 * ({@code produce}). A given run uses one player's given blocks and puts what it makes back
 * in that player's given blocks: nothing is fetched or carried, nothing is mixed.
 *
 * <p>Interrupted, it leaves what it fetched or made in the pack, where the next plan counts it.
 */
public final class MakeBuildMaterialsActivity extends Activity {
    private enum Phase { FETCH, WALK, WORK, MAKE_WAY }

    /** Smelts he does at a time, one coal's worth: called away in the middle he loses no more than that. */
    private static final int SMELTS_PER_LOT = 8;
    /**
     * After this long at the furnace (80 seconds) he steps back for a moment, so that one who waits gets his turn: the
     * miner waits two minutes for it and then goes without torches. A lot more still fits in before that.
     */
    private static final int FURNACE_TURN = 20 * 80, MAKE_WAY_TICKS = 20;

    /** Fetch trips before the plan is made again from what storage really holds. */
    private static final int MAX_FETCHES = 8;
    /** Ending a walk further than this from the stand spot means the station can't be reached. */
    private static final double ARRIVE_SQ = 3.0 * 3.0;

    private final String item;
    private final int wanted;
    /** The player whose given blocks this run uses; null for the village's goods. */
    @Nullable private final UUID giver;
    /** The order it is made for. */
    private final BuildProjects.Project order;
    private MaterialPlanner.Plan plan;
    private Phase phase = Phase.FETCH;
    /** The plan's work piece by piece, and which one he is at. */
    private List<MaterialPlanner.Lot> lots = List.of();
    private int lot;
    /** Since when he has the station. */
    private long tookStation;
    /** He shows the furnace burning. */
    private boolean lit;
    private int fetches;
    private int carriedBefore = -1;
    private boolean replanned;
    @Nullable private FetchFromStorageActivity fetch;
    @Nullable private CraftingStation station;
    @Nullable private BlockPos stand;
    private int timer;
    private int made;
    private BuildStatus.Step doing = BuildStatus.Step.NONE;
    /** What the fetch trip running is for, or what is in the furnace. */
    @Nullable private Item handling;
    private ShortWhy failed = ShortWhy.NONE;
    /** His own site, passed on to the fetch trips ({@link ChestActivity#blameSpot}); null: no such place. */
    @Nullable private Predicate<BlockPos> ownSpot;
    /** Why the last walk or fetch trip failed. */
    private ChestActivity.Failure tripFailure = ChestActivity.Failure.NONE;

    MakeBuildMaterialsActivity(BuildProjects.Project order, MaterialPlanner.Plan plan, @Nullable UUID giver) {
        this.order = order;
        this.plan = plan;
        this.item = plan.item();
        this.wanted = plan.wanted();
        this.giver = giver;
    }

    /** As {@link ChestActivity#blameSpot}: where he may have shut himself in. */
    void blameSpot(Predicate<BlockPos> spot) {
        ownSpot = spot;
    }

    /** Why the last walk or fetch trip failed; STUCK: he got nowhere from his own site. */
    ChestActivity.Failure tripFailure() {
        return tripFailure;
    }

    /** No way to the station: from his own site that is his own wall, not the station's fault. */
    private void noWay(Context ctx) {
        if (ownSpot != null && ownSpot.test(NavGraph.feetCell(ctx.npc()))) tripFailure = ChestActivity.Failure.STUCK;
    }

    // =========================================================================
    // Planning (asked by BuildSiteWork)
    // =========================================================================

    /** Half a second a craft, a quarter a cut, two seconds a smelt, as the plan says. */
    static int ticksPerRun(Kind kind) {
        return switch (kind) {
            case CUT -> 5;
            case CRAFT -> 10;
            case SMELT -> 40;
        };
    }


    /** Making {@code amount} of {@code item} for {@code order} from the village's goods (storage and the pack). */
    static MaterialPlanner.Plan villagePlan(Activity.Context ctx, BuildProjects.Project order, Item item, int amount) {
        return villagePlan(ctx, order, RecipeBook.id(item), amount, emptySlots(ctx));
    }

    private static MaterialPlanner.Plan villagePlan(Activity.Context ctx, BuildProjects.Project order, String item, int amount,
                                                    int packSlots) {
        MinecraftServer server = ctx.level().getServer();
        return MaterialPlanner.plan(RecipeBook.get(server),
                RecipeBook.villageLedger(ctx.level(), ctx.mgr(), ctx.npc(), false, order), RecipeBook.stations(ctx.mgr()),
                item, amount, packSlots);
    }

    /** Making something of what {@code giver} gave. */
    record OfGiven(UUID giver, MaterialPlanner.Plan plan) {}

    /**
     * Making it from one player's given blocks, the orderer's first; nothing goes in the pack, so the pack is no limit. Of
     * what the other things the orders lack will take only when nobody gave anything else that does. Null when none can be made.
     */
    @Nullable
    static OfGiven givenPlan(Activity.Context ctx, BuildProjects.Project order, Item item, int amount) {
        MinecraftServer server = ctx.level().getServer();
        List<UUID> givers = GivenBlocks.get(server).givers(order.villageId, order.orderedBy);
        if (givers.isEmpty()) return null;
        Map<String, Integer> needs = new HashMap<>();
        Map<Item, Integer> given = GivenBlocks.get(server).byVillage(order.villageId);
        BuildOrders.neededUpTo(server, order.villageId, order).forEach((one, n) -> {
            int lack = n - given.getOrDefault(one, 0) - BuildOrders.stored(ctx.mgr(), ctx.level(), one);
            if (lack > 0) needs.put(RecipeBook.id(one), lack);
        });
        MaterialPlanner.Book book = RecipeBook.get(server);
        MaterialPlanner.Stations stations = RecipeBook.givenStations(ctx.mgr());
        String id = RecipeBook.id(item);
        for (boolean keep : new boolean[]{true, false}) {
            for (UUID giver : givers) {
                Map<String, Integer> ledger = RecipeBook.givenLedger(server, ctx.mgr(), giver, false, order);
                if (keep) ledger = MaterialPlanner.besides(book, ledger, stations, id, needs);
                MaterialPlanner.Plan plan = MaterialPlanner.planGiven(book, ledger, stations, id, amount);
                if (plan.any()) return new OfGiven(giver, plan);
            }
        }
        return null;
    }

    /**
     * Why he can make none of {@code item} of the village's goods, given that {@code plan} makes none: that the village
     * keeps its last logs, coal and iron only when one could be made of those.
     */
    static ShortWhy whyNone(Activity.Context ctx, BuildProjects.Project order, Item item, MaterialPlanner.Plan plan) {
        return whyNone(ctx, item, plan.why(), RecipeBook.stations(ctx.mgr()),
                () -> RecipeBook.withTheLast(ctx.level(), ctx.mgr(), ctx.npc(), order));
    }

    private static ShortWhy whyNone(Activity.Context ctx, Item item, MaterialPlanner.Why why, MaterialPlanner.Stations stations,
                                    Supplier<Map<String, Integer>> withTheLast) {
        if ((why == MaterialPlanner.Why.NO_INPUTS || why == MaterialPlanner.Why.NO_FUEL)
                && MaterialPlanner.plan(RecipeBook.get(ctx.level().getServer()), withTheLast.get(), stations,
                RecipeBook.id(item), 1, Integer.MAX_VALUE).any()) {
            return ShortWhy.KEEPS_LAST;
        }
        return ShortWhy.of(why);
    }

    /** With "Make Missing Blocks" off: that this is why, unless nothing makes it anyway. */
    static ShortWhy whyOff(Activity.Context ctx, Item item) {
        return RecipeBook.get(ctx.level().getServer()).recipes().containsKey(RecipeBook.id(item)) && !RecipeBook.valuable(item)
                ? ShortWhy.MAKING_OFF : ShortWhy.NONE;
    }

    /**
     * Those of {@code items} he could make at least one of now for {@code order}, as {@code BuildSiteWork.make} would; the
     * goods are counted once for all. Of the others, into {@code whyNot}, why not.
     */
    static List<Item> makeable(Activity.Context ctx, BuildProjects.Project order, List<Item> items, Map<Item, ShortWhy> whyNot) {
        MinecraftServer server = ctx.level().getServer();
        MaterialPlanner.Book book = RecipeBook.get(server);
        MaterialPlanner.Stations stations = RecipeBook.stations(ctx.mgr());
        List<Map<String, Integer>> given = new ArrayList<>();
        for (UUID giver : GivenBlocks.get(server).givers(order.villageId, order.orderedBy)) {
            given.add(RecipeBook.givenLedger(server, ctx.mgr(), giver, false, order));
        }
        Map<String, Integer> village = RecipeBook.villageLedger(ctx.level(), ctx.mgr(), ctx.npc(), false, order);
        Supplier<Map<String, Integer>> withTheLast = Suppliers.memoize(() -> RecipeBook.withTheLast(ctx.level(), ctx.mgr(), ctx.npc(), order));
        int slots = emptySlots(ctx);
        List<Item> out = new ArrayList<>();
        for (Item item : items) {
            String id = RecipeBook.id(item);
            MaterialPlanner.Plan plan = MaterialPlanner.plan(book, village, stations, id, 1, slots);
            if (plan.any() || given.stream().anyMatch(ledger -> MaterialPlanner.plan(book, ledger, stations.noFire(), id, 1, Integer.MAX_VALUE).any())) {
                out.add(item);
            } else {
                whyNot.put(item, whyNone(ctx, item, plan.why(), stations, withTheLast));
            }
        }
        return out;
    }

    /**
     * For the desk, before anything is ordered: how many of each of {@code wanted} he could make of the village's goods,
     * once {@code before} (what the waiting orders lack) is made. {@code needed} is everything the building looked at takes:
     * those blocks go in as they are. Storage is read here, on the server thread; asking the supplier for the
     * answer needs no game and may take a moment, so that belongs on another thread.
     */
    public static Supplier<Map<Item, Integer>> canMake(ServerLevel level, VillageManager village, NpcEntity builder,
                                                       Map<Item, Integer> needed, Map<Item, Integer> before,
                                                       Map<Item, Integer> wanted) {
        if (!on(builder)) return Map::of;
        return canMake(level, List.of(new MaterialPlanner.Pile(RecipeBook.villageLedger(level, village, builder, false, needed),
                RecipeBook.stations(village), false)), before, wanted);
    }

    /**
     * The same for an {@code order} that stands in the list: as he does, first of what each player gave, then of the
     * village's goods.
     */
    public static Supplier<Map<Item, Integer>> canMake(ServerLevel level, VillageManager village, NpcEntity builder,
                                                       BuildProjects.Project order, Map<Item, Integer> before,
                                                       Map<Item, Integer> wanted) {
        if (!on(builder)) return Map::of;
        MaterialPlanner.Stations stations = RecipeBook.stations(village);
        List<MaterialPlanner.Pile> piles = new ArrayList<>();
        List<UUID> givers = GivenBlocks.get(level.getServer()).givers(order.villageId, order.orderedBy);
        for (Map<String, Integer> pile : RecipeBook.givenLedgers(level.getServer(), village, givers, order)) {
            piles.add(new MaterialPlanner.Pile(pile, stations.noFire(), true));
        }
        piles.add(new MaterialPlanner.Pile(RecipeBook.villageLedger(level, village, builder, false, order), stations, false));
        return canMake(level, piles, before, wanted);
    }

    /** "Make Missing Blocks" is on for him. */
    public static boolean on(NpcEntity builder) {
        return ProfessionSettings.of(builder, BuilderSettingsSchema.SCHEMA).getBool(BuilderSettingsSchema.MAKE_MISSING);
    }

    private static Supplier<Map<Item, Integer>> canMake(ServerLevel level, List<MaterialPlanner.Pile> piles,
                                                        Map<Item, Integer> before, Map<Item, Integer> wanted) {
        MaterialPlanner.Book book = RecipeBook.get(level.getServer());
        Map<String, Integer> wants = new LinkedHashMap<>();
        before.forEach((item, n) -> wants.put(RecipeBook.id(item), n));
        wanted.forEach((item, n) -> wants.merge(RecipeBook.id(item), n, Integer::sum));
        return () -> {
            Map<String, Integer> made = MaterialPlanner.makes(book, piles, wants);
            Map<Item, Integer> out = new HashMap<>();
            wanted.forEach((item, n) -> {
                // Of a kind that both lack, the orders get theirs first.
                int rest = made.getOrDefault(RecipeBook.id(item), 0) - before.getOrDefault(item, 0);
                if (rest > 0) out.put(item, Math.min(n, rest));
            });
            return out;
        };
    }

    /** The order's line: "Making 64 Oak Stairs: crafting", "Making 64 Stone Bricks: smelting Cobblestone". */
    BuildStatus status() {
        return BuildStatus.making(RecipeBook.item(item), plan.makes(), giver != null, doing,
                doing == BuildStatus.Step.FETCHING || doing == BuildStatus.Step.SMELTING ? handling : null);
    }

    /** Why it stopped, for the order's waiting line; NONE when it didn't fail. */
    ShortWhy failed() {
        return failed;
    }

    // =========================================================================
    // Ticking
    // =========================================================================

    @Override
    protected void start(Context ctx) {
        diary(ctx, "BUILDER making " + plan.makes() + " " + name(item) + (giver == null ? "" : " from given blocks")
                + ": takes " + list(plan.brings()));
        DynamicVillages.LOGGER.debug("[BuilderCraft] {} making {} x{} (wanted {}), {} steps, takes {}, burns {}, given={}",
                ctx.npc().getName().getString(), item, plan.makes(), wanted, plan.steps().size(), plan.takes(),
                plan.fuel(), giver);
        if (giver != null) phase = null;
    }

    @Override
    protected Status tick(Context ctx) {
        if (phase == null) return beginWork(ctx);
        return switch (phase) {
            case FETCH -> fetchTick(ctx);
            case WALK -> walkTick(ctx);
            case WORK -> workTick(ctx);
            case MAKE_WAY -> makeWayTick(ctx);
        };
    }

    @Override
    public void stop(Context ctx) {
        if (fetch != null) fetch.stop(ctx);
        fetch = null;
        letGo(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }

    @Override
    public String name() {
        return "build_make";
    }

    // =========================================================================
    // Fetching what the plan takes
    // =========================================================================

    private Status fetchTick(Context ctx) {
        if (fetch != null) {
            if (fetch.tickOuter(ctx) == Status.RUNNING) return Status.RUNNING;
            tripFailure = fetch.failure();
            fetch.stop(ctx);
            fetch = null;
            if (ownSpot != null && tripFailure == ChestActivity.Failure.STUCK) {
                return fail(ctx, ShortWhy.OFF_SITE, "can't get off the site");
            }
        }
        Map.Entry<String, Integer> missing = missing(ctx);
        if (missing == null) return beginWork(ctx);
        int carried = carriedOfPlan(ctx);
        if (fetches >= MAX_FETCHES || fetches > 0 && carried <= carriedBefore) {
            // Storage held less than planned (someone took some, or it was spread thin): plan
            // again from what is really there, once.
            if (replanned) return fail(ctx, tooLittle(), "not enough in storage to make it from");
            replanned = true;
            MaterialPlanner.Plan again = villagePlan(ctx, order, item, wanted, emptySlots(ctx) + slotsHolding(ctx));
            if (!again.any()) {
                return again.why() == MaterialPlanner.Why.PACK_FULL ? fail(ctx, ShortWhy.PACK_FULL, "no room in its pack")
                        : fail(ctx, tooLittle(), "not enough in storage to make it from");
            }
            plan = again;
            fetches = 0;
            diary(ctx, "BUILDER storage had less: now making " + plan.makes() + " " + name(item)
                    + ", takes " + list(plan.brings()));
            missing = missing(ctx);
            if (missing == null) return beginWork(ctx);
        }
        Item wantedItem = RecipeBook.item(missing.getKey());
        int stored = BuildOrders.stored(ctx.mgr(), ctx.level(), wantedItem);
        if (stored <= 0) return fail(ctx, ShortWhy.TOO_LITTLE, "no " + name(missing.getKey()) + " left in storage");
        int amount = Math.min(Math.min(missing.getValue(), stored), new ItemStack(wantedItem).getMaxStackSize());
        carriedBefore = carried;
        fetches++;
        fetch = FetchFromStorageActivity.forItem(BuildSiteWork.villagesOwn(ctx, wantedItem), amount, "fetch_build");
        if (ownSpot != null) fetch.blameSpot(ownSpot);
        doing = BuildStatus.Step.FETCHING;
        handling = wantedItem;
        return Status.RUNNING;
    }

    /** The trips brought too little: storage has no more, or he can't get to the chest that has it. */
    private ShortWhy tooLittle() {
        return tripFailure == ChestActivity.Failure.UNREACHABLE ? ShortWhy.FAR_STORAGE : ShortWhy.TOO_LITTLE;
    }

    /** The first input or fuel the pack still lacks, and how many. */
    @Nullable
    private Map.Entry<String, Integer> missing(Context ctx) {
        for (Map.Entry<String, Integer> take : plan.brings().entrySet()) {
            int lacking = take.getValue() - carried(ctx, RecipeBook.item(take.getKey()));
            if (lacking > 0) return Map.entry(take.getKey(), lacking);
        }
        return null;
    }

    private int carriedOfPlan(Context ctx) {
        int total = 0;
        for (String input : plan.brings().keySet()) total += carried(ctx, RecipeBook.item(input));
        return total;
    }

    /** Pack slots holding what the plan takes: room the plan made again may count on. */
    private int slotsHolding(Context ctx) {
        InventoryManager pack = ctx.npc().getInventory();
        Map<String, Integer> brings = plan.brings();
        int slots = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (!stack.isEmpty() && brings.containsKey(RecipeBook.id(stack.getItem()))) slots++;
        }
        return slots;
    }

    // =========================================================================
    // Working the steps
    // =========================================================================

    /** All that goes in is at hand: to work. */
    private Status beginWork(Context ctx) {
        lots = MaterialPlanner.lots(RecipeBook.get(ctx.level().getServer()), plan, SMELTS_PER_LOT);
        return beginLot(ctx, 0);
    }

    /** Walks to lot {@code index}'s station, or works on at the same one; DONE after the last. */
    private Status beginLot(Context ctx, int index) {
        lot = index;
        if (index >= lots.size()) return done(ctx);
        Kind kind = lots.get(index).recipe().kind();
        Station found = nearestStation(ctx, kind, station != null ? station.table() : null);
        if (found == null) return fail(ctx, ShortWhy.noStation(kind), "no " + kind.station + " in the storage room");
        if (station != null && station.table().equals(found.pos())) {
            if (kind == Kind.SMELT && ctx.level().getGameTime() - tookStation >= FURNACE_TURN) makeWay(ctx);
            else startWork(ctx);
            return Status.RUNNING;
        }
        letGo(ctx);
        station = new CraftingStation(found.pos());
        stand = station.standFor(ctx, found.storage());
        if (stand == null) {
            noWay(ctx);
            return fail(ctx, ShortWhy.farStation(kind), "can't reach the " + kind.station);
        }
        resetMove();
        phase = Phase.WALK;
        doing = BuildStatus.Step.to(kind);
        return Status.RUNNING;
    }

    private Status walkTick(Context ctx) {
        Kind kind = lots.get(lot).recipe().kind();
        if (!moveTo(ctx, stand, VillagerModel.WALK_SPEED)) return Status.RUNNING;
        if (ctx.npc().blockPosition().distSqr(stand) > ARRIVE_SQ) {
            noWay(ctx);
            return fail(ctx, ShortWhy.farStation(kind), "can't reach the " + kind.station);
        }
        switch (station.acquire(ctx)) {
            case WAIT -> {
                doing = BuildStatus.Step.waitFor(kind);
                return Status.RUNNING;
            }
            case GIVE_UP -> {
                return fail(ctx, ShortWhy.busyStation(kind), "the " + kind.station + " was busy");
            }
            case MINE -> { }
        }
        if (!station.settle(ctx, stand)) return Status.RUNNING;
        tookStation = ctx.level().getGameTime();
        startWork(ctx);
        return Status.RUNNING;
    }

    /** Lets go of the furnace and stands by for a moment, then waits for it like anybody. */
    private void makeWay(Context ctx) {
        letGo(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        timer = MAKE_WAY_TICKS;
        phase = Phase.MAKE_WAY;
    }

    private Status makeWayTick(Context ctx) {
        if (--timer > 0) return Status.RUNNING;
        resetMove();
        phase = Phase.WALK;
        return Status.RUNNING;
    }

    private void startWork(Context ctx) {
        MaterialPlanner.Lot now = lots.get(lot);
        Kind kind = now.recipe().kind();
        timer = Math.max(1, now.runs() * ticksPerRun(kind));
        phase = Phase.WORK;
        doing = BuildStatus.Step.at(kind);
        if (kind == Kind.SMELT) {
            handling = RecipeBook.item(now.uses().keySet().iterator().next());
            light(ctx, true);
        }
        ctx.npc().setAnimation(clip(kind));
    }

    /** The furnace has the clip the miner has at it, table and stonecutter the calmer one. */
    private static VillagerAnimationState clip(Kind kind) {
        return kind == Kind.SMELT ? VillagerAnimationState.CRAFTING : VillagerAnimationState.CRAFT_TABLE;
    }

    private Status workTick(Context ctx) {
        MaterialPlanner.Lot now = lots.get(lot);
        CraftingStation.face(ctx.npc(), station.table());
        if (CraftingBubble.due(ctx.level(), station.table())) {
            CraftingBubble.working(ctx.level(), station.table(), RecipeBook.item(now.recipe().result()));
        }
        ctx.npc().setAnimation(clip(now.recipe().kind()));
        if (now.recipe().kind() == Kind.CUT && timer % 10 == 0) {
            ctx.level().playSound(null, station.table(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS,
                    0.6f, 1.0f);
        }
        if (--timer > 0) return Status.RUNNING;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        if (now.recipe().kind() == Kind.SMELT && !isFurnace(ctx)) {
            return fail(ctx, ShortWhy.NO_FURNACE, "the furnace was taken away");
        }
        if (!(giver == null ? swapInPack(ctx, now) : swapGiven(ctx, now))) {
            return fail(ctx, ShortWhy.TOO_LITTLE, "what it fetched went missing");
        }
        // A fresh copy for the eye: the real blocks are in the pack, or with the player who gave them.
        CraftingBubble.made(ctx.level(), station.table(), new ItemStack(RecipeBook.item(now.recipe().result())));
        if (now.recipe().result().equals(item)) made += now.gives();
        // The same station next is worked on without letting go of it (beginLot).
        return beginLot(ctx, lot + 1);
    }

    // The fire --------------------------------------------------------------

    private boolean isFurnace(Context ctx) {
        return ctx.level().getBlockState(station.table()).getBlock() instanceof AbstractFurnaceBlock;
    }

    /**
     * Shows the furnace burning while he works it. A player's own fire in it stays when he leaves, and one that a
     * world closed in the middle of his work left showing goes out: the furnace itself knows whether it burns.
     */
    private void light(Context ctx, boolean on) {
        if (station == null || !on && !lit) return;
        lit = on;
        BlockPos pos = station.table();
        if (!ctx.level().isLoaded(pos) || !isFurnace(ctx)) return;
        BlockState state = ctx.level().getBlockState(pos);
        boolean show = on || burns(ctx.level(), pos);
        if (state.getValue(AbstractFurnaceBlock.LIT) == show) return;
        ctx.level().setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, show), Block.UPDATE_ALL);
    }

    /** Fuel burns in it that somebody put in. */
    private static boolean burns(ServerLevel level, BlockPos pos) {
        BlockEntity furnace = level.getBlockEntity(pos);
        return furnace != null && furnace.saveWithoutMetadata(level.registryAccess()).getShort("BurnTime") > 0;
    }

    /** The station is free again, and its fire out. */
    private void letGo(Context ctx) {
        light(ctx, false);
        if (station != null) station.release(ctx);
    }

    /** The lot's inputs and fuel out of the pack, its result in, tied to the village. */
    private boolean swapInPack(Context ctx, MaterialPlanner.Lot now) {
        for (Map.Entry<String, Integer> input : now.uses().entrySet()) {
            if (carried(ctx, RecipeBook.item(input.getKey())) < input.getValue()) return false;
        }
        for (Map.Entry<String, Integer> input : now.uses().entrySet()) {
            takeFromPack(ctx, RecipeBook.item(input.getKey()), input.getValue());
        }
        Item result = RecipeBook.item(now.recipe().result());
        int left = now.gives();
        int stack = Math.max(1, new ItemStack(result).getMaxStackSize());
        while (left > 0) {
            ItemStack made = VillageItemOwnership.produce(new ItemStack(result, Math.min(left, stack)), ctx.mgr());
            left -= Math.min(left, stack);
            if (made.isEmpty()) continue;
            if (!ctx.npc().getInventory().addItem(made)) ItemLossLog.pop(ctx, ctx.npc().blockPosition(), made, "build_make");
        }
        return true;
    }

    /** The lot's inputs and fuel out of the giver's given blocks, its result back into them. */
    private boolean swapGiven(Context ctx, MaterialPlanner.Lot now) {
        GivenBlocks given = GivenBlocks.get(ctx.level().getServer());
        UUID village = ctx.mgr().getVillageId();
        for (Map.Entry<String, Integer> input : now.uses().entrySet()) {
            // The player may have taken some back while the Builder walked.
            if (given.count(village, giver, RecipeBook.item(input.getKey())) < input.getValue()) return false;
        }
        for (Map.Entry<String, Integer> input : now.uses().entrySet()) {
            given.takeBack(village, giver, RecipeBook.item(input.getKey()), input.getValue());
        }
        given.add(village, giver, RecipeBook.item(now.recipe().result()), now.gives());
        BuildOrders.changed(ctx.level().getServer(), village);
        return true;
    }

    private Status done(Context ctx) {
        letGo(ctx);
        station = null;
        if (made <= 0) return fail(ctx, ShortWhy.TOO_LITTLE, "made none");
        String from = list(plan.takes()) + (plan.fuel().isEmpty() ? "" : ", burnt " + list(plan.fuel()))
                + (giver == null ? "" : " given");
        diary(ctx, "BUILDER made " + made + " " + name(item) + " from " + from);
        DynamicVillages.LOGGER.debug("[BuilderCraft] {} made {} x{} from {}{}", ctx.npc().getName().getString(),
                item, made, plan.takes(), giver == null ? "" : " (given)");
        return Status.DONE;
    }

    /** {@code detail}: for the log, in English. */
    private Status fail(Context ctx, ShortWhy why, String detail) {
        failed = why;
        diary(ctx, "BUILDER couldn't make " + name(item) + ": " + detail);
        DynamicVillages.LOGGER.debug("[BuilderCraft] {} gave up making {}: {}", ctx.npc().getName().getString(), item, detail);
        return Status.FAILED;
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private record Station(StorageBuilding storage, BlockPos pos) {}

    /**
     * The storage rooms' stonecutter, crafting table or furnace to work, of
     * every one in every room ({@link CraftingStation#pick}): the one this
     * builder holds, else the nearest free one, else the nearest. Only each
     * room's first used to count, so a second one stood unused.
     */
    @Nullable
    private static Station nearestStation(Context ctx, Kind kind, @Nullable BlockPos current) {
        List<BlockPos> stations = new ArrayList<>();
        Map<BlockPos, StorageBuilding> roomOf = new HashMap<>();
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            List<BlockPos> positions = switch (kind) {
                case CUT -> storage.getStonecutterPositions();
                case CRAFT -> storage.getCraftingTablePositions();
                case SMELT -> storage.getFurnacePositions();
            };
            for (BlockPos pos : positions) {
                if (roomOf.putIfAbsent(pos, storage) == null) stations.add(pos);
            }
        }
        BlockPos pos = CraftingStation.pick(ctx, stations, current);
        return pos == null ? null : new Station(roomOf.get(pos), pos);
    }

    /** A village good with nothing on it but the village's mark, as the ledger counts it. */
    private static boolean plain(ItemStack stack) {
        return RecipeBook.plainGood(stack);
    }

    private static int carried(Context ctx, Item item) {
        InventoryManager pack = ctx.npc().getInventory();
        int count = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (stack.is(item) && plain(stack) && pack.mayUseAsMaterial(stack)) count += stack.getCount();
        }
        return count;
    }

    private static void takeFromPack(Context ctx, Item item, int amount) {
        InventoryManager pack = ctx.npc().getInventory();
        int left = amount;
        for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
            ItemStack stack = pack.getSlot(i);
            if (!stack.is(item) || !plain(stack) || !pack.mayUseAsMaterial(stack)) continue;
            int used = Math.min(left, stack.getCount());
            pack.reduceSlot(i, used);
            left -= used;
        }
    }

    private static int emptySlots(Context ctx) {
        int empty = 0;
        for (ItemStack stack : ctx.npc().getInventory().getSlots()) if (stack.isEmpty()) empty++;
        return empty;
    }

    /** "16 Oak Log, 4 Cobblestone". */
    private static String list(Map<String, Integer> items) {
        if (items.isEmpty()) return "nothing";
        List<String> parts = new ArrayList<>();
        items.forEach((id, n) -> parts.add(String.format(Locale.ROOT, "%d %s", n, name(id))));
        return String.join(", ", parts);
    }

    static String name(String id) {
        return new ItemStack(RecipeBook.item(id)).getHoverName().getString();
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }
}
