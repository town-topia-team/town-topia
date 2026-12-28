package com.alex.test.village.villagers.tradesman;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.MerchantStallBuilding;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.building.StallSpaceReader;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.tradesman.behavior.TradesmanActivity;
import com.alex.test.village.villagers.tradesman.settings.TradesmanSettingsSchema;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import com.alex.test.village.visitors.TravelerNight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the Merchant Stall's window shows of the stall, its barrels, the merchant and the village's tradesmen (12-28).
 * What will be sold comes from the tradesman's own rules ({@link TradesmanActivity#sales}), so the window never promises
 * a sale that then does not happen. Looking changes nothing.
 */
public final class StallRoomReport {

    private StallRoomReport() {}

    /** Sales the window lists, the newest; the totals count all. */
    private static final int MOST_SALES = 120;

    /**
     * The stall. {@code ground}: the tiles the merchant sets up and strolls on; {@code gaps}: for one in the open, the
     * places in its square nobody can stand on; {@code blocked}: barrels nobody can reach. Not {@code loaded}: only what
     * the village remembers.
     */
    public record Room(boolean loaded, boolean openAir, List<BlockPos> floor, List<BlockPos> ground, List<BlockPos> gaps,
                       List<BlockPos> barrels, List<BlockPos> blocked) {}

    /** AWAY: here, but out of sight; DONE: packed up for today. */
    public enum Visit { NONE, AWAY, COMING, HERE, DONE, LEAVING }

    /** MORNING: stays the night. */
    public enum Leaves { UNKNOWN, NOW, EVENING, MORNING }

    /** {@code entityId} -1: not in sight; {@code name}: empty when it has none of its own. */
    public record Merchant(int entityId, String name, Visit visit, Leaves leaves, boolean inside) {}

    /** What a tradesman does now; BREAK: everything but its job. */
    public enum Doing { LOADING, STORING, BOX, PAYING, ON_THE_WAY, WAITING, SELLING, ASLEEP, BREAK, FAR }

    public record Load(Item item, int count) {}

    /** {@code selling}: the good it shows the merchant now; {@code place}: the tile of this stall it works on. */
    public record Tradesman(int entityId, String name, boolean inside, Doing doing, WorkReason reason, @Nullable Item selling,
                            List<Load> pack, @Nullable BlockPos place) {}

    /** {@code unseen}: villagers too far away to know what they do. */
    public record People(Merchant merchant, List<Tradesman> tradesmen, int unseen) {}

    /** One kind of thing in the barrels, all slots together; {@code foreign}: not from this village. */
    public record Good(Item item, int count, boolean foreign) {}

    /** {@code used} of {@code slots} are taken. {@code goods}: what can be sold, without the emeralds. */
    public record Box(List<Good> contents, int used, int slots, int goods, int emeralds, int foreign) {
        static final Box EMPTY = new Box(List.of(), 0, 0, 0, 0, 0);
    }

    /** A good sold today. {@code box}: how many of the {@code units} come out of the barrels, the rest is surplus from storage. */
    public record Sale(Item item, int units, int box) {}

    /** {@code counted}: the storage could be looked at; {@code sales}: what the tradesman sells the merchant next. */
    public record Outlook(boolean counted, Box box, List<Sale> sales, List<StallTips.Tip> tips) {}

    /** What keeps the stall from selling, the first thing to put right first. */
    public enum Problem { ROOM, WAY, SECOND, NO_BARREL, BLOCKED, NO_TRADESMAN, TRADESMEN_OFF }

    // ------------------------------------------------------------- the stall

    /** Looks the stall over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, MerchantStallBuilding stall) {
        NavGraph graph = village.getGraph();
        boolean loaded = graph != null && !stall.getNavMeshBlocks().isEmpty() && RoomStations.loaded(level, stall);
        List<BlockPos> floor = RoomStations.floor(level, graph, stall, loaded);
        List<BlockPos> barrels = sorted(stall.getFunctionalBlocks());
        if (!loaded) return new Room(false, stall.isOpenAir(), floor, floor, List.of(), barrels, List.of());
        Set<BlockPos> blocked = new HashSet<>(RoomStations.boxedIn(village, level, stall, state -> state.is(Blocks.BARREL)));
        barrels.forEach(blocked::remove);
        return new Room(true, stall.isOpenAir(), floor, ground(village, level, stall, floor), gaps(stall), barrels, sorted(blocked));
    }

    /** Where the merchant can set up: the floor on the counter's level, as his own look at the stall has it. */
    private static List<BlockPos> ground(VillageManager village, ServerLevel level, MerchantStallBuilding stall, List<BlockPos> floor) {
        StallSpaceReader.Read read = village.getBellPos() == null ? null : StallSpaceReader.read(level, stall, village.getBellPos());
        if (read == null) return List.of();
        return floor.stream().filter(tile -> tile.getY() == read.floorY()
                && read.space().floor().stream().anyMatch(at -> at.x() == tile.getX() && at.z() == tile.getZ())).toList();
    }

    private static List<BlockPos> gaps(MerchantStallBuilding stall) {
        BlockPos middle = stall.isOpenAir() ? stall.centerTile() : null;
        if (middle == null) return List.of();
        Set<Long> columns = new HashSet<>();
        for (BlockPos tile : stall.getNavMeshBlocks()) columns.add(BlockPos.asLong(tile.getX(), 0, tile.getZ()));
        BlockPos center = MerchantStallBuilding.openAreaCenter(stall.getItemFramePos(), stall.getInteriorDirection());
        int half = MerchantStallBuilding.OPEN_AREA_SIZE / 2;
        List<BlockPos> gaps = new ArrayList<>();
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int x = center.getX() + dx, z = center.getZ() + dz;
                if (!columns.contains(BlockPos.asLong(x, 0, z))) gaps.add(new BlockPos(x, middle.getY(), z));
            }
        }
        return gaps;
    }

    private static List<BlockPos> sorted(Collection<BlockPos> cells) {
        return cells.stream().map(BlockPos::immutable).distinct().sorted().toList();
    }

    // ------------------------------------------------------------- who is there

    public static People people(VillageManager village, ServerLevel level, MerchantStallBuilding stall) {
        List<Tradesman> tradesmen = new ArrayList<>();
        int unseen = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            // One out on a trip is not here to sell.
            if (npc == null && !village.isOnTrip(model.npcId)) unseen++;
            if (model.brain().profession() == Profession.TRADESMAN) tradesmen.add(tradesman(village, level, stall, model, npc));
        }
        tradesmen.sort(Comparator.comparing(Tradesman::name).thenComparingInt(Tradesman::entityId));
        return new People(merchant(village, level, stall), List.copyOf(tradesmen), unseen);
    }

    private static Tradesman tradesman(VillageManager village, ServerLevel level, MerchantStallBuilding stall, VillagerModel model, @Nullable NpcEntity npc) {
        String name = VillageManager.displayName(model);
        if (npc == null) return new Tradesman(-1, name, false, Doing.FAR, WorkReason.NONE, null, List.of(), null);
        TradesmanActivity work = model.brain().currentActivity() instanceof TradesmanActivity activity ? activity : null;
        Doing doing = npc.isSleeping() ? Doing.ASLEEP : work == null ? Doing.BREAK : switch (work.now()) {
            case LOADING -> Doing.LOADING;
            case STORING -> Doing.STORING;
            case BOX -> Doing.BOX;
            case PAYING -> Doing.PAYING;
            case ON_THE_WAY -> Doing.ON_THE_WAY;
            case WAITING -> Doing.WAITING;
            case SELLING -> Doing.SELLING;
        };
        List<Load> pack = new ArrayList<>();
        if (work != null) TradesmanActivity.carriedForSale(new Activity.Context(model.brain(), model, village, level, npc))
                .forEach((item, count) -> pack.add(new Load(item, count)));
        boolean inside = RoomStations.isInside(stall, npc);
        BlockPos feet = NavGraph.feetCell(npc);
        // Switched off a moment ago: the brain says so only at its next look.
        return new Tradesman(npc.getId(), name, inside, doing, works(npc) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF,
                work == null ? null : work.selling(), List.copyOf(pack),
                work != null && stall.getNavMeshBlocks().contains(feet) ? feet.immutable() : null);
    }

    private static Merchant merchant(VillageManager village, ServerLevel level, MerchantStallBuilding stall) {
        UUID id = village.visitors().activeMerchantId();
        if (id == null) return new Merchant(-1, "", Visit.NONE, Leaves.UNKNOWN, false);
        long now = level.getGameTime();
        Long departs = village.visitors().departureFor(id);
        Leaves leaves = departs == null || departs < 0 ? Leaves.UNKNOWN : departs <= now ? Leaves.NOW
                : TravelerLifecycleRules.staysPastSunrise(departs, now, level.getDayTime()) ? Leaves.MORNING : Leaves.EVENING;
        if (!(level.getEntity(id) instanceof VisitorEntity merchant) || !merchant.isAlive()) return new Merchant(-1, "", Visit.AWAY, leaves, false);
        Visit visit = merchant.isReturningHome() ? Visit.LEAVING
                : merchant.isClosingUp() || TravelerNight.takesOver(merchant, level) ? Visit.DONE
                : merchant.hasArrivedForTrading() ? Visit.HERE : Visit.COMING;
        return new Merchant(merchant.getId(), merchant.hasCustomName() ? merchant.getCustomName().getString() : "", visit, leaves, RoomStations.isInside(stall, merchant));
    }

    private static boolean works(NpcEntity tradesman) {
        return ProfessionSettings.of(tradesman, TradesmanSettingsSchema.SCHEMA).getBool(TradesmanSettingsSchema.WORK_ENABLED);
    }

    // ------------------------------------------------------------- the barrels, and what is sold next

    /** Counts the barrels and the storage. Not every tick. */
    public static Outlook outlook(VillageManager village, ServerLevel level, MerchantStallBuilding stall, Room room) {
        Box box = room.loaded() ? box(village, level, stall) : Box.EMPTY;
        VisitorEntity merchant = village.visitors().activeMerchantId() != null
                && level.getEntity(village.visitors().activeMerchantId()) instanceof VisitorEntity one ? one : null;
        boolean dry = merchant != null && merchant.takesNewSale() && merchant.purse() == 0;
        boolean counted = RoomStations.storageLoaded(village, level);
        List<Sale> sales = new ArrayList<>();
        if (counted && stall == SellBox.stall(village)) {
            VillagerModel seller = village.getVillagers().stream().filter(model -> model.puppet() != null && model.puppet().isAlive()
                    && model.puppet().getProfession() == Profession.TRADESMAN && works(model.puppet()))
                    .min(Comparator.comparing(VillageManager::displayName)).orElse(null);
            if (seller != null) {
                for (TradesmanActivity.Sale sale : TradesmanActivity.sales(new Activity.Context(seller.brain(), seller, village, level, seller.puppet()))) {
                    sales.add(new Sale(sale.item(), sale.units(), sale.box()));
                }
            }
        }
        return new Outlook(counted, box, List.copyOf(sales), room.loaded()
                ? StallTips.of(box.foreign(), room.barrels().size(), box.used(), box.slots(), room.openAir(), dry) : List.of());
    }

    /** By the sell box's own rules: emeralds are its takings, wherever they came from. */
    private static Box box(VillageManager village, ServerLevel level, MerchantStallBuilding stall) {
        Map<Item, Integer> own = new HashMap<>(), foreign = new HashMap<>();
        int used = 0, slots = 0, emeralds = 0;
        for (BlockPos pos : SellBox.barrels(level, stall)) {
            Container barrel = SellBox.container(level, pos);
            if (barrel == null) continue;
            slots += barrel.getContainerSize();
            for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                ItemStack stack = barrel.getItem(slot);
                if (stack.isEmpty()) continue;
                used++;
                if (stack.is(Items.EMERALD)) emeralds += stack.getCount();
                else (VillageItemOwnership.mayTrade(stack, village) ? own : foreign).merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        List<Good> contents = new ArrayList<>(listed(own, false));
        if (emeralds > 0) contents.add(new Good(Items.EMERALD, emeralds, false));
        contents.addAll(listed(foreign, true));
        return new Box(List.copyOf(contents), used, slots, own.values().stream().mapToInt(Integer::intValue).sum(), emeralds,
                foreign.values().stream().mapToInt(Integer::intValue).sum());
    }

    /** The biggest pile first; always in the same order, or the window would be sent again for nothing. */
    private static List<Good> listed(Map<Item, Integer> counts, boolean foreign) {
        return counts.entrySet().stream().sorted(Comparator.comparingInt((Map.Entry<Item, Integer> entry) -> -entry.getValue())
                .thenComparingInt(entry -> Item.getId(entry.getKey()))).map(entry -> new Good(entry.getKey(), entry.getValue(), foreign)).toList();
    }

    // ------------------------------------------------------------- what is wrong

    public static List<Problem> problems(VillageManager village, MerchantStallBuilding stall, Room room, People people) {
        List<Problem> problems = new ArrayList<>();
        if (!stall.isShapeValid()) problems.add(Problem.ROOM);
        else if (!stall.isValid()) problems.add(Problem.WAY);
        else if (SellBox.stall(village) != stall) problems.add(Problem.SECOND);
        if (stall.isShapeValid() && !room.openAir() && room.barrels().isEmpty() && room.blocked().isEmpty()) problems.add(Problem.NO_BARREL);
        if (!room.blocked().isEmpty()) problems.add(Problem.BLOCKED);
        if (people.tradesmen().isEmpty()) problems.add(Problem.NO_TRADESMAN);
        else if (people.tradesmen().stream().allMatch(one -> one.reason() == WorkReason.WORK_SWITCHED_OFF)) problems.add(Problem.TRADESMEN_OFF);
        return List.copyOf(problems);
    }

    // ------------------------------------------------------------- what was sold

    /** The books of all tradesmen in sight as one, the newest sale first. */
    public static TradesmanLedger.Snapshot sales(VillageManager village) {
        List<TradesmanLedger.Entry> entries = new ArrayList<>();
        int emeralds = 0, items = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || model.brain().profession() != Profession.TRADESMAN) continue;
            TradesmanLedger.Snapshot one = TradesmanLedger.snapshot(npc);
            entries.addAll(one.entries());
            emeralds += one.totalEmeralds();
            items += one.totalItems();
        }
        entries.sort(Comparator.comparingLong(TradesmanLedger.Entry::dayTime).reversed());
        return new TradesmanLedger.Snapshot(List.copyOf(entries.subList(0, Math.min(MOST_SALES, entries.size()))), emeralds, items);
    }

    /** The day it is, as the sales are dated. */
    public static long today(ServerLevel level) {
        return VillageDays.villageTime(level.getDayTime()) / 24_000L + 1;
    }
}
