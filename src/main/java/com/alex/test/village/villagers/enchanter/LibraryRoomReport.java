package com.alex.test.village.villagers.enchanter;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.LeisureActivity;
import com.alex.test.village.brain.LibraryActivity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.LibraryBuilding;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity;
import com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity.Supplies;
import com.alex.test.village.villagers.enchanter.settings.EnchanterSettingsSchema;
import com.alex.test.village.villagers.mage.behavior.MageOffDutyActivity;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * What the Library window shows of the room, its enchanters and its readers (12-28). What is written next comes from
 * the enchanter's own list ({@link EnchanterActivity#look}), the places to read from {@link LibraryActivity}, so the
 * window never promises something they then do not do. Looking changes nothing.
 */
public final class LibraryRoomReport {

    private LibraryRoomReport() {}

    /** The books the window looks ahead, and the parts a book's progress is told in: as many as its slip is wide. */
    private static final int MOST_NEXT = 8, PARTS = 22;

    /** An enchanting table, and the tile one writes from; null when there is none. */
    public record Table(BlockPos pos, @Nullable BlockPos stand) {}

    /**
     * The room. {@code shelves}: the bookshelves that count for stronger books; {@code others}: those that do not;
     * {@code chairs}: where a reader can sit; {@code spots}: tiles before a shelf where one stands to read;
     * {@code blocked}: tables nobody can get to. Not {@code loaded}: only what the village remembers.
     */
    public record Room(boolean loaded, List<BlockPos> floor, List<Table> tables, List<BlockPos> shelves, List<BlockPos> others,
                       List<BlockPos> chairs, List<BlockPos> spots, List<BlockPos> blocked) {}

    /** Whom a book is for. */
    public enum Purpose { ORDER, TOOL, SPARE, SALE }

    /** {@code kind}: an {@link EnchantBooks.Kind}'s id; {@code who}: who ordered it, or whose {@code tool} it is for. */
    public record Book(String kind, int level, int count, Purpose purpose, String who, String tool) {}

    /** What an enchanter does now; WAITING: reading, as it has nothing to write with; BREAK: everything else. */
    public enum Doing { READING, WRITING, PAPER, BINDING, FITTING, SELLING, WORKING, WAITING, ASLEEP, BREAK, FAR }

    /**
     * One enchanter of the village. {@code entityId} -1: too far away to be seen. {@code reason}: why it is not working;
     * {@code left} of {@code day}: the books it still writes today; {@code written}: how much of its book is, in 22nds;
     * {@code table}: the one of this library it holds; {@code place}: the tile of this library it reads or writes on.
     */
    public record Enchanter(int entityId, String name, int level, boolean inside, boolean elsewhere, Doing doing, WorkReason reason,
                            @Nullable Book book, int written, int left, int day, @Nullable BlockPos table, @Nullable BlockPos place) {
        public double share() { return written / (double) PARTS; }
    }

    /** Somebody reading here in its free time. {@code place}: its chair or tile, once it is there. */
    public record Reader(int entityId, String name, boolean inside, boolean mage, @Nullable BlockPos place) {}

    /** {@code unseen}: villagers too far away to know what they do. */
    public record People(List<Enchanter> enchanters, List<Reader> readers, int unseen) {}

    /** Why an ordered book is not on the enchanter's list. {@code need} of {@link Waiting}: the level or the shelves it takes. */
    public enum Why { NOBODY, NO_TABLE, SKILL, SHELVES, OFF }

    public record Waiting(Book book, Why why, int need) {}

    /**
     * What the village's best enchanter writes next and what would help it. {@code planner}: its entity number, -1 for
     * none; {@code supplies}: null without one. Both lists are empty when it writes in another library. All empty while
     * the storage is not {@code counted}.
     */
    public record Outlook(boolean counted, int planner, List<Book> next, List<Waiting> waiting, @Nullable Supplies supplies,
                          List<LibraryTips.Tip> tips) {}

    /** What keeps enchanters from writing here, the first thing to put right first. ELSEWHERE stops nothing. */
    public enum Problem { ROOM, WAY, NO_STORAGE, NO_TABLE, BLOCKED, NO_ENCHANTER, ENCHANTERS_OFF, ELSEWHERE }

    // ------------------------------------------------------------- the room

    /** Looks the room over. Reads its blocks, so not every tick. */
    public static Room room(VillageManager village, ServerLevel level, LibraryBuilding library) {
        NavGraph graph = village.getGraph();
        boolean loaded = graph != null && !library.getNavMeshBlocks().isEmpty() && RoomStations.loaded(level, library);
        List<BlockPos> floor = RoomStations.floor(level, graph, library, loaded);
        List<BlockPos> shelves = sorted(library.getBookshelves());
        List<Table> tables = new ArrayList<>();
        Set<BlockPos> blocked = new HashSet<>();
        for (BlockPos pos : sorted(library.getEnchantingTables())) {
            BlockPos stand = loaded ? library.getWalkTargetBeside(pos, graph, library.getDoorPos()) : null;
            tables.add(new Table(pos, stand == null ? null : stand.immutable()));
            if (loaded && stand == null) blocked.add(pos);
        }
        if (!loaded) return new Room(false, floor, List.copyOf(tables), shelves, List.of(), List.of(), List.of(), List.of());
        blocked.addAll(RoomStations.boxedIn(village, level, library, state -> state.is(Blocks.ENCHANTING_TABLE)));
        // A second row, or one behind another: only shelves level with the floor and right beside it count.
        Set<BlockPos> others = new HashSet<>(RoomStations.boxedIn(village, level, library, state -> state.is(Blocks.BOOKSHELF)));
        shelves.forEach(others::remove);
        return new Room(true, floor, List.copyOf(tables), shelves, sorted(others),
                sorted(LibraryActivity.suitableChairs(level, graph, library).stream().map(VillageChairs.Chair::pos).toList()),
                sorted(LibraryActivity.standingSpots(graph, library)), sorted(blocked));
    }

    private static List<BlockPos> sorted(Collection<BlockPos> cells) {
        return cells.stream().map(BlockPos::immutable).distinct().sorted().toList();
    }

    // ------------------------------------------------------------- who is there

    public static People people(VillageManager village, ServerLevel level, LibraryBuilding library) {
        List<Enchanter> enchanters = new ArrayList<>();
        List<Reader> readers = new ArrayList<>();
        int unseen = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            // One out on a trip is not here to write or read.
            if (npc == null && !village.isOnTrip(model.npcId)) unseen++;
            if (model.brain().profession() == Profession.ENCHANTER) enchanters.add(enchanter(village, level, library, model, npc));
            if (npc == null || !npc.isAlive()) continue;
            Reader reader = reader(library, model, npc);
            if (reader != null) readers.add(reader);
        }
        enchanters.sort(Comparator.comparing(Enchanter::name).thenComparingInt(Enchanter::entityId));
        readers.sort(Comparator.comparing(Reader::name).thenComparingInt(Reader::entityId));
        return new People(List.copyOf(enchanters), List.copyOf(readers), unseen);
    }

    private static Enchanter enchanter(VillageManager village, ServerLevel level, LibraryBuilding library, VillagerModel model, @Nullable NpcEntity npc) {
        String name = VillageManager.displayName(model);
        if (npc == null) {
            return new Enchanter(-1, name, 0, false, false, Doing.FAR, WorkReason.NONE, null, 0, 0, 0, null, null);
        }
        Activity current = model.brain().currentActivity();
        EnchanterActivity work = current instanceof EnchanterActivity activity ? activity : null;
        Doing doing = npc.isSleeping() ? Doing.ASLEEP : work == null ? Doing.BREAK : switch (work.now()) {
            case READING -> Doing.READING;
            case WRITING -> Doing.WRITING;
            case PAPER -> Doing.PAPER;
            case BINDING -> Doing.BINDING;
            case FITTING -> Doing.FITTING;
            case SELLING -> Doing.SELLING;
            case ON_THE_WAY -> Doing.WORKING;
        };
        BlockPos table = work == null ? null : work.table(), place = work == null ? null : work.place();
        // Out of lapis or blank books it reads at a shelf in its free time.
        if (doing == Doing.BREAK && current instanceof LeisureActivity leisure
                && leisure.currentSub() instanceof EnchanterActivity shelf && shelf.isReading()) {
            doing = Doing.WAITING;
            place = shelf.place();
        }
        boolean here = table != null && library.getEnchantingTables().contains(table);
        // Without a table yet: the library it is going to.
        boolean elsewhere = table != null ? !here : work != null
                && EnchanterActivity.libraryOf(new Activity.Context(model.brain(), model, village, level, npc)) != library;
        // Switched off a moment ago: the brain says so only at its next look.
        WorkReason reason = works(npc) ? npc.workReason() : WorkReason.WORK_SWITCHED_OFF;
        int skill = model.brain().enchanterSkillLevel();
        return new Enchanter(npc.getId(), name, skill, RoomStations.isInside(library, npc), elsewhere, doing, reason,
                work == null || work.book() == null ? null : book(work.book(), 1),
                work == null ? 0 : (int) Math.round(work.written() * PARTS),
                EnchanterActivity.booksLeftToday(npc, skill, level.getDayTime()), EnchanterBalance.booksPerDay(skill),
                here ? table.immutable() : null,
                place != null && library.getNavMeshBlocks().contains(place) ? place.immutable() : null);
    }

    /** Null for everybody who does not read here. */
    @Nullable
    private static Reader reader(LibraryBuilding library, VillagerModel model, NpcEntity npc) {
        Activity current = model.brain().currentActivity();
        BlockPos place;
        boolean there, mage = false;
        if (current instanceof LibraryActivity visit && visit.library() == library) {
            place = visit.place();
            there = visit.isSettled();
        } else if (current instanceof MageOffDutyActivity study && study.studyPlace() != null
                && library.getNavMeshBlocks().contains(study.studyPlace())) {
            place = study.studyPlace();
            there = study.isThere();
            mage = true;
        } else return null;
        return new Reader(npc.getId(), VillageManager.displayName(model), RoomStations.isInside(library, npc), mage,
                there && place != null ? place.immutable() : null);
    }

    private static boolean works(NpcEntity enchanter) {
        return ProfessionSettings.of(enchanter, EnchanterSettingsSchema.SCHEMA).getBool(EnchanterSettingsSchema.WORK_ENABLED);
    }

    // ------------------------------------------------------------- what is written next, and what would help

    private static Book book(EnchantNeeds.Wish wish, int count) {
        Purpose purpose = wish.order() != null ? Purpose.ORDER : wish.worker() != null ? Purpose.TOOL
                : wish.forSale() ? Purpose.SALE : Purpose.SPARE;
        return new Book(wish.kind().id(), wish.bookLevel(), count, purpose, wish.workerName(),
                purpose == Purpose.TOOL ? wish.toolLabel() : "");
    }

    /** Counts the storage and everybody's tools, and asks the best enchanter's own list. Not every tick. */
    public static Outlook outlook(VillageManager village, ServerLevel level, LibraryBuilding library, Room room) {
        VillagerModel best = null;
        int working = 0, tables = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.getProfession() != Profession.ENCHANTER || !works(npc)) continue;
            working++;
            if (best == null || model.brain().enchanterSkillLevel() > best.brain().enchanterSkillLevel()) best = model;
        }
        for (Building building : village.getBuildings()) {
            if (building instanceof LibraryBuilding one && one.isValid()) tables += one.getEnchantingTables().size();
        }
        // What the room lacks can be said without the storage.
        boolean counted = RoomStations.storageLoaded(village, level);
        EnchanterActivity.Look look = !counted || best == null ? null
                : EnchanterActivity.look(new Activity.Context(best.brain(), best, village, level, best.puppet()));
        List<Book> next = new ArrayList<>();
        List<Waiting> waiting = new ArrayList<>();
        LibraryTips.Stock stock = LibraryTips.Stock.NONE;
        if (look != null) {
            List<EnchantNeeds.Wish> wishes = new ArrayList<>(look.wishes());
            Supplies has = look.supplies();
            if (!wishes.isEmpty()) {
                stock = new LibraryTips.Stock(wishes.get(0).bookLevel(), has.stored(), has.lapis(), has.reserve(), has.books(), has.binds());
            }
            EnchantNeeds.Wish now = best.brain().currentActivity() instanceof EnchanterActivity work ? work.book() : null;
            if (now != null) takeOut(wishes, now);
            if (look.library() == library && !library.getEnchantingTables().isEmpty()) next.addAll(grouped(wishes));
        }
        if (counted && (look == null || look.library() == library || look.library() == null)) waiting.addAll(waiting(village, level, best, look));
        return new Outlook(counted, best == null ? -1 : best.puppet().getId(), List.copyOf(next), List.copyOf(waiting),
                look == null ? null : look.supplies(),
                room.loaded() ? LibraryTips.of(stock, room.shelves().size(), working, tables, room.chairs().size()) : List.of());
    }

    /** The book it writes now is still on its list. */
    private static void takeOut(List<EnchantNeeds.Wish> wishes, EnchantNeeds.Wish now) {
        for (EnchantNeeds.Wish wish : wishes) {
            if (!isSame(wish, now)) continue;
            wishes.remove(wish);
            return;
        }
    }

    private static boolean isSame(EnchantNeeds.Wish one, EnchantNeeds.Wish other) {
        return one.kind() == other.kind() && one.bookLevel() == other.bookLevel() && Objects.equals(one.worker(), other.worker())
                && one.toolLabel().equals(other.toolLabel()) && Objects.equals(one.order(), other.order());
    }

    /** An order of two books is two wishes in a row: told as one with its number. */
    private static List<Book> grouped(List<EnchantNeeds.Wish> wishes) {
        List<Book> books = new ArrayList<>();
        for (int i = 0; i < wishes.size() && books.size() < MOST_NEXT; ) {
            int from = i;
            while (i < wishes.size() && isSame(wishes.get(from), wishes.get(i))) i++;
            books.add(book(wishes.get(from), i - from));
        }
        return books;
    }

    /** The player's orders nobody can write now, by the rules {@link EnchanterActivity} passes them over by. */
    private static List<Waiting> waiting(VillageManager village, ServerLevel level, @Nullable VillagerModel best, @Nullable EnchanterActivity.Look look) {
        List<Waiting> waiting = new ArrayList<>();
        for (BookOrders.Want want : BookOrders.get(level.getServer()).wants(village.getVillageId())) {
            Book book = new Book(want.kind().id(), want.level(), want.units(), Purpose.ORDER, want.by(), "");
            if (best == null || look == null) {
                waiting.add(new Waiting(book, Why.NOBODY, 0));
                continue;
            }
            int skill = best.brain().enchanterSkillLevel(), learned = Math.max(want.kind().unlockLevel(), EnchanterBalance.levelFor(want.level()));
            int shelves = look.library() == null ? 0 : look.library().bookshelfCount();
            if (look.library() == null || look.library().getEnchantingTables().isEmpty()) waiting.add(new Waiting(book, Why.NO_TABLE, 0));
            else if (skill < learned) waiting.add(new Waiting(book, Why.SKILL, learned));
            else if (want.level() > EnchanterBalance.shelfCap(shelves)) {
                waiting.add(new Waiting(book, Why.SHELVES, EnchanterBalance.shelvesFor(want.level())));
            } else if (!ProfessionSettings.of(best.puppet(), EnchanterSettingsSchema.SCHEMA)
                    .isAllowed(EnchanterSettingsSchema.ALLOWED_ENCHANTMENTS, want.kind().id())) {
                waiting.add(new Waiting(book, Why.OFF, 0));
            }
        }
        return waiting;
    }

    // ------------------------------------------------------------- what is wrong

    public static List<Problem> problems(VillageManager village, LibraryBuilding library, Room room, People people, ServerLevel level) {
        List<Problem> problems = new ArrayList<>();
        if (!library.isShapeValid()) problems.add(Problem.ROOM);
        else if (!library.isValid()) problems.add(Problem.WAY);
        if (village.getBuildings().stream().noneMatch(b -> b instanceof StorageBuilding && b.isValid())) problems.add(Problem.NO_STORAGE);
        if (library.isShapeValid() && room.tables().isEmpty() && room.blocked().isEmpty()) problems.add(Problem.NO_TABLE);
        if (!room.blocked().isEmpty()) problems.add(Problem.BLOCKED);
        List<Enchanter> enchanters = people.enchanters();
        if (enchanters.isEmpty()) problems.add(Problem.NO_ENCHANTER);
        else if (enchanters.stream().allMatch(one -> one.reason() == WorkReason.WORK_SWITCHED_OFF)) problems.add(Problem.ENCHANTERS_OFF);
        else if (library.isValid() && !room.tables().isEmpty() && writesElsewhere(village, level, library)) problems.add(Problem.ELSEWHERE);
        return List.copyOf(problems);
    }

    /**
     * Every enchanter that can be asked would go to another library, and there is a table for each: at night, with all
     * tables free, each would pick the same one, and by day the second then comes here.
     */
    private static boolean writesElsewhere(VillageManager village, ServerLevel level, LibraryBuilding library) {
        int asked = 0;
        Set<LibraryBuilding> picked = new HashSet<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.getProfession() != Profession.ENCHANTER || !works(npc)) continue;
            asked++;
            LibraryBuilding goes = EnchanterActivity.libraryOf(new Activity.Context(model.brain(), model, village, level, npc));
            if (goes == null || goes == library) return false;
            picked.add(goes);
        }
        return asked > 0 && asked <= picked.stream().mapToInt(one -> one.getEnchantingTables().size()).sum();
    }

    /** The book the one whose list is shown is at: once it changes, the list is out of date. */
    @Nullable
    public static Book bookNow(People people, Outlook outlook) {
        for (Enchanter one : people.enchanters()) if (one.entityId() >= 0 && one.entityId() == outlook.planner()) return one.book();
        return null;
    }
}
