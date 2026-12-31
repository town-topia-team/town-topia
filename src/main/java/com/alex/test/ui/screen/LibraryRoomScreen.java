package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.LibraryRoomMenu;
import com.alex.test.ui.LibraryRoomMenu.Snapshot;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.EnchantBooks;
import com.alex.test.village.villagers.enchanter.EnchanterBalance;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Book;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Doing;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Enchanter;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Outlook;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.People;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Problem;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Purpose;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Reader;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Room;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Table;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Waiting;
import com.alex.test.village.villagers.enchanter.LibraryTips;
import com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity.Supplies;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One Library, looked at from its token or through the Mayor (12-28), as {@link WorkRoomScreen} shows a room. The book
 * being written, the next ones and orders nobody can write yet hang before the shelves. The side panel counts the
 * shelves, says what is wrong or would help, shows the enchanters, and what each level of book takes. It only shows:
 * books are ordered on the Stock tab of the storage room.
 */
public final class LibraryRoomScreen extends WorkRoomScreen<LibraryRoomMenu> {
    private static final int TAB_TIPS = 1, TAB_ENCHANTERS = 2, TAB_BOOKS = 3;
    private static final int BOOK_H = 19;

    public LibraryRoomScreen(LibraryRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private People people() { return menu.snapshot().people(); }
    private Outlook outlook() { return menu.snapshot().outlook(); }

    /** The best enchanter in sight; 0 for none. */
    private int bestLevel() {
        return people().enchanters().stream().mapToInt(Enchanter::level).max().orElse(0);
    }

    /** The strongest book that can be written here now; with no enchanter in sight what the shelves allow. */
    private int bestBook() {
        int level = bestLevel(), shelves = room().shelves().size();
        return level > 0 ? EnchanterBalance.bookCap(level, shelves) : EnchanterBalance.shelfCap(shelves);
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.LIBRARY.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.ENCHANTER); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.library.key.place", "Place to work or read"); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.shelvedWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        for (Table table : room.tables()) places.add(new Place(table.pos(), table.stand()));
        for (BlockPos pos : room.shelves()) places.add(new Place(pos, null));
        for (BlockPos pos : room.others()) places.add(new Place(pos, null));
        for (BlockPos pos : room.chairs()) places.add(new Place(pos, null));
        return new Model(room.floor(), places, new HashSet<>(room.blocked()));
    }

    /** Every chair and tile somebody is at now, and who. */
    private Map<BlockPos, String> taken() {
        Map<BlockPos, String> taken = new LinkedHashMap<>();
        for (Reader reader : people().readers()) if (reader.place() != null) taken.put(reader.place(), reader.name());
        for (Enchanter one : people().enchanters()) if (one.place() != null) taken.put(one.place(), one.name());
        return taken;
    }

    /** Tables with somebody on the tile before them. */
    @Override Set<BlockPos> used() {
        Set<BlockPos> taken = taken().keySet(), used = new HashSet<>();
        for (Table table : room().tables()) if (table.stand() != null && taken.contains(table.stand())) used.add(table.pos());
        return used;
    }

    /** Where one can write or read, taken or not. */
    private Set<BlockPos> allPlaces() {
        Set<BlockPos> places = new LinkedHashSet<>(stands());
        places.addAll(room().chairs());
        places.addAll(room().spots());
        return places;
    }

    @Override Map<BlockPos, Integer> morePads() {
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        for (BlockPos chair : room().chairs()) pads.put(chair, SPOT);
        for (BlockPos spot : room().spots()) pads.put(spot, SPOT);
        for (BlockPos place : taken().keySet()) pads.put(place, USED);
        return pads;
    }

    /** Whoever reads here; an enchanter in its free time is among the workers already. */
    @Override Map<Integer, List<Component>> others() {
        Set<Integer> enchanters = new HashSet<>();
        for (Enchanter one : people().enchanters()) enchanters.add(one.entityId());
        Map<Integer, List<Component>> readers = new LinkedHashMap<>();
        for (Reader reader : people().readers()) {
            if (reader.inside() && !enchanters.contains(reader.entityId())) readers.put(reader.entityId(), readerTip(reader));
        }
        return readers;
    }

    private static List<Component> readerTip(Reader reader) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(reader.name()));
        String doing = reader.place() == null ? Tr.s("screen.dynamicvillages.library.reader.coming", "Came to read")
                : reader.mage() ? Tr.s("screen.dynamicvillages.library.reader.mage", "Studying magic")
                : Tr.s("screen.dynamicvillages.library.reader.reading", "Reading");
        lines.add(Component.literal(doing).withColor(USED));
        return lines;
    }

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        Map<BlockPos, String> taken = taken(), holders = new HashMap<>(), writers = new HashMap<>();
        for (Enchanter one : people().enchanters()) if (one.table() != null) holders.put(one.table(), one.name());
        for (BlockPos pos : room.blocked()) tip(pos, named(world, pos, Items.ENCHANTING_TABLE), blockedTip());
        for (Table table : room.tables()) {
            if (room.blocked().contains(table.pos())) continue;
            tip(table.pos(), named(world, table.pos(), Items.ENCHANTING_TABLE), tableTip(), useTip(holders.get(table.pos())));
            if (table.stand() != null && taken.containsKey(table.stand())) writers.put(table.pos(), taken.get(table.stand()));
        }
        for (BlockPos pos : room.shelves()) tip(pos, named(world, pos, Items.BOOKSHELF), shelfTip());
        for (BlockPos pos : room.others()) tip(pos, named(world, pos, Items.BOOKSHELF), otherTip());
        for (BlockPos pos : room.chairs()) tip(pos, named(world, pos, ModItems.WOODEN_CHAIR.get()), chairTip(), useTip(taken.get(pos)));
        Set<BlockPos> stands = new HashSet<>(stands()), told = new HashSet<>(room.chairs());
        for (BlockPos tile : room.spots()) {
            if (stands.contains(tile) || !told.add(tile)) continue;
            tip(tile, Tr.lines("screen.dynamicvillages.library.view.spot", "Somebody can stand here and\nread at the shelf."), useTip(taken.get(tile)));
        }
        taken.forEach((tile, name) -> {
            if (!stands.contains(tile) && !told.contains(tile)) tip(tile, useTip(name));
        });
        describeShared(writers, Tr.lines("screen.dynamicvillages.library.view.stand", "The enchanter writes here.\nKeep it free."));
    }

    private static List<Component> tableTip() {
        return Tr.lines("screen.dynamicvillages.library.view.table", "One enchanter writes its\nbooks here.");
    }

    private static List<Component> shelfTip() {
        return Tr.lines("screen.dynamicvillages.library.view.shelf", "The more shelves, the stronger\nthe books. Up to %s count.", LibraryTips.mostShelves());
    }

    private static List<Component> otherTip() {
        return Tr.lines("screen.dynamicvillages.library.view.other", "Doesn't count for stronger books.\nA shelf counts when it stands on the\nfloor with a free tile beside it.");
    }

    private static List<Component> chairTip() {
        return Tr.lines("screen.dynamicvillages.library.view.chair", "A place to sit and read.");
    }

    private static List<Component> blockedTip() {
        return Tr.lines("screen.dynamicvillages.kitchen.view.blocked", "Nobody can use this.\nIt must stand on the floor with\na free tile right beside it.");
    }

    // =========================================================================
    // The enchanters and their books
    // =========================================================================

    @Override List<Worker> workers() {
        return people().enchanters().stream().map(this::worker).toList();
    }

    private Worker worker(Enchanter one) {
        List<Work> list = new ArrayList<>();
        // What it writes in another library hangs there.
        if (!one.elsewhere()) {
            if (one.doing() == Doing.PAPER) list.add(blank(Items.PAPER));
            if (one.doing() == Doing.BINDING) list.add(blank(Items.BOOK));
            if (one.book() != null) list.add(work(one.book(), one.doing() == Doing.WRITING, one.share()));
            if (one.entityId() >= 0 && one.entityId() == outlook().planner()) {
                for (Book book : outlook().next()) list.add(work(book, false, 1));
            }
        }
        return new Worker(one.entityId(), one.name(), one.level(), one.inside(), doing(one),
                one.doing() == Doing.FAR ? StorageUi.MUTED : inkOf(isAtWork(one), one.doing() == Doing.ASLEEP, one.reason()), enchanterTip(one), list);
    }

    private static Work blank(Item item) {
        List<Component> words = new ArrayList<>(List.of(item.getDescription()));
        words.addAll(Tr.lines("screen.dynamicvillages.library.blank", "Being made now, for\nblank books"));
        return new Work(item, 1, true, false, false, words);
    }

    /** The corner of its picture shows the book's level; how many of it is in the words. */
    private static Work work(Book book, boolean now, double share) {
        List<Component> words = new ArrayList<>(List.of(title(book)));
        words.add(purpose(book));
        words.addAll(now ? Tr.lines("screen.dynamicvillages.library.step.now", "Being written now")
                : Tr.lines("screen.dynamicvillages.library.step.next", "To be written next"));
        return new Work(Items.ENCHANTED_BOOK, book.count(), now, book.purpose() == Purpose.ORDER, false, words, share, EnchantBooks.roman(book.level()));
    }

    /** As Minecraft names it, in the player's language. */
    private static Component title(Book book) {
        EnchantBooks.Kind kind = EnchantBooks.byId(book.kind());
        String name = kind == null ? book.kind() : name(kind);
        if (kind == null || kind.maxLevel() > 1) name += " " + EnchantBooks.roman(book.level());
        return Component.literal(book.count() > 1 ? name + " x" + book.count() : name);
    }

    private static String name(EnchantBooks.Kind kind) {
        return Component.translatableWithFallback(Util.makeDescriptionId("enchantment", ResourceLocation.parse(kind.id())), kind.label()).getString();
    }

    private static Component purpose(Book book) {
        return (switch (book.purpose()) {
            case ORDER -> book.who().isBlank() ? Tr.c("screen.dynamicvillages.library.for.order", "Ordered in a storage room")
                    : Tr.c("screen.dynamicvillages.library.for.order_by", "Ordered by %s in a storage room", book.who());
            case TOOL -> Tr.c("screen.dynamicvillages.library.for.tool", "For %1$s: %2$s", book.who(), thing(book.tool()));
            case SPARE -> Tr.c("screen.dynamicvillages.library.for.spare", "A spare for new tools");
            case SALE -> Tr.c("screen.dynamicvillages.library.for.sale", "To sell to the visiting merchant");
        }).withColor(StorageUi.MUTED);
    }

    /** {@code tool}: the enchanter's own word for it. */
    private static String thing(String tool) {
        return switch (tool) {
            case "pickaxe" -> Tr.s("screen.dynamicvillages.forge.thing.pickaxe", "Pickaxe");
            case "axe" -> Tr.s("screen.dynamicvillages.forge.thing.axe", "Axe");
            case "hoe" -> Tr.s("screen.dynamicvillages.forge.thing.hoe", "Hoe");
            case "sword" -> Tr.s("screen.dynamicvillages.forge.thing.sword", "Sword");
            case "shield" -> Tr.s("screen.dynamicvillages.forge.thing.shield", "Shield");
            case "helmet" -> Tr.s("screen.dynamicvillages.forge.thing.helmet", "Helmet");
            case "chestplate" -> Tr.s("screen.dynamicvillages.forge.thing.chestplate", "Chestplate");
            case "leggings" -> Tr.s("screen.dynamicvillages.forge.thing.leggings", "Leggings");
            case "boots" -> Tr.s("screen.dynamicvillages.forge.thing.boots", "Boots");
            case "bow" -> Items.BOW.getDescription().getString();
            default -> tool;
        };
    }

    private static boolean isAtWork(Enchanter one) {
        return switch (one.doing()) {
            case READING, WRITING, PAPER, BINDING, FITTING, SELLING, WORKING -> true;
            case WAITING, ASLEEP, BREAK, FAR -> false;
        };
    }

    private static String doing(Enchanter one) {
        if (one.elsewhere() && isAtWork(one)) return Tr.s("screen.dynamicvillages.library.enchanter.elsewhere", "At work in another library");
        return switch (one.doing()) {
            case READING -> Tr.s("screen.dynamicvillages.library.enchanter.reading", "Reading up on a book");
            case WRITING -> Tr.s("screen.dynamicvillages.library.enchanter.writing", "Writing a book");
            case PAPER -> Tr.s("screen.dynamicvillages.library.enchanter.paper", "Pressing paper");
            case BINDING -> Tr.s("screen.dynamicvillages.library.enchanter.binding", "Binding a blank book");
            case FITTING -> Tr.s("screen.dynamicvillages.library.enchanter.fitting", "Enchanting somebody's tool");
            case SELLING -> Tr.s("screen.dynamicvillages.library.enchanter.selling", "Selling a book");
            case WORKING -> Tr.s("screen.dynamicvillages.kitchen.cook.working", "At work");
            case WAITING -> Tr.s("screen.dynamicvillages.library.enchanter.waiting", "Reading while it waits");
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case FAR -> Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see");
            case BREAK -> one.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(one.reason(), Profession.ENCHANTER);
        };
    }

    private static List<Component> enchanterTip(Enchanter one) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(one.name()));
        boolean idle = one.doing() == Doing.BREAK || one.doing() == Doing.WAITING;
        lines.add(Component.literal(doing(one)).withColor(isAtWork(one) ? USED : idle ? WorkReasonText.colour(one.reason()) : StorageUi.MUTED));
        if (idle && one.reason() != WorkReason.NONE) {
            if (one.doing() == Doing.WAITING) lines.add(Component.literal(WorkReasonText.title(one.reason(), Profession.ENCHANTER)));
            lines.addAll(WorkReasonText.fix(one.reason(), Profession.ENCHANTER));
        }
        return lines;
    }

    /** Orders that are not on the enchanter's list, each with why. */
    @Override String slipTitle() { return Tr.s("screen.dynamicvillages.library.slips", "Books now and next"); }

    @Override List<Slip> moreSlips(boolean anyWork) {
        List<Slip> slips = new ArrayList<>();
        for (Waiting waiting : outlook().waiting()) {
            List<Component> words = new ArrayList<>(List.of(title(waiting.book()), purpose(waiting.book())));
            words.add(Component.literal(why(waiting)).withColor(StorageUi.GOLD));
            slips.add(new Slip(new ItemStack(Items.ENCHANTED_BOOK), EnchantBooks.roman(waiting.book().level()), 0, 1, true, words, List.of()));
        }
        return slips;
    }

    private static String why(Waiting waiting) {
        return switch (waiting.why()) {
            case NOBODY -> Tr.s("screen.dynamicvillages.library.why.nobody", "Waits for an enchanter");
            case NO_TABLE -> Tr.s("screen.dynamicvillages.library.why.table", "Waits for an enchanting table");
            case SKILL -> Tr.s("screen.dynamicvillages.library.why.skill", "Waits for an enchanter of level %s", waiting.need());
            case SHELVES -> Tr.s("screen.dynamicvillages.library.why.shelves", "Waits for a library with %s bookshelves", waiting.need());
            case OFF -> Tr.s("screen.dynamicvillages.library.why.off", "Switched off in the enchanter's settings");
        };
    }

    @Override String noSlips() {
        return outlook().counted() ? Tr.s("screen.dynamicvillages.library.slips.none", "No book to write now")
                : Tr.s("screen.dynamicvillages.library.slips.far", "The storage room is not loaded");
    }

    // =========================================================================
    // Tips: what is wrong, then what would help
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot library = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : library.problems()) tips.add(tipOf(problem, library.room()));
        for (LibraryTips.Tip idea : library.outlook().tips()) tips.add(tipOf(idea));
        return tips;
    }

    private static Tip tipOf(Problem problem, Room room) {
        Item icon = switch (problem) {
            case ROOM, WAY -> Items.OAK_DOOR;
            case NO_STORAGE -> Items.CHEST;
            case NO_TABLE, BLOCKED -> Items.ENCHANTING_TABLE;
            case NO_ENCHANTER -> VillagerJobManager.tokenItem(Profession.ENCHANTER);
            case ENCHANTERS_OFF -> Items.COMPARATOR;
            case ELSEWHERE -> ModItems.LIBRARY.get();
        };
        String how = switch (problem) {
            case ROOM -> Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token.");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door.");
            case NO_STORAGE -> Tr.s("screen.dynamicvillages.library.tip.storage.how", "The enchanter takes its lapis and books from a storage room and brings what it wrote back to it. Build one with a chest inside.");
            case NO_TABLE -> Tr.s("screen.dynamicvillages.library.tip.table.how", "Put one inside with a free tile beside it. Each enchanter needs one.");
            case BLOCKED -> Tr.s("screen.dynamicvillages.library.tip.blocked.how", "Red in the room. An enchanting table must stand on the floor with a free tile right beside it.");
            case NO_ENCHANTER -> Tr.s("screen.dynamicvillages.library.tip.enchanter.how", "Give a villager the Enchanter job.");
            case ENCHANTERS_OFF -> Tr.s("screen.dynamicvillages.library.tip.off.how", "Open an enchanter's settings and switch Working on.");
            case ELSEWHERE -> Tr.s("screen.dynamicvillages.library.tip.elsewhere.how", "They go where a table is free and there are the most bookshelves. Villagers still come here to read.");
        };
        return new Tip(problem != Problem.ELSEWHERE, icon, titleOf(problem, room), how, problem == Problem.BLOCKED ? room.blocked() : List.of());
    }

    private static String titleOf(Problem problem, Room room) {
        return switch (problem) {
            case ROOM -> Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here");
            case NO_STORAGE -> Tr.s("screen.dynamicvillages.kitchen.tip.storage", "No storage room");
            case NO_TABLE -> Tr.s("screen.dynamicvillages.library.tip.table", "No enchanting table");
            case BLOCKED -> Tr.s("screen.dynamicvillages.kitchen.tip.blocked", "Nobody can use: %s", room.blocked().size());
            case NO_ENCHANTER -> Tr.s("screen.dynamicvillages.library.tip.enchanter", "The village has no enchanter");
            case ENCHANTERS_OFF -> Tr.s("screen.dynamicvillages.library.tip.off", "Writing books is switched off");
            case ELSEWHERE -> Tr.s("screen.dynamicvillages.library.tip.elsewhere", "Books are written elsewhere");
        };
    }

    private Tip tipOf(LibraryTips.Tip idea) {
        int count = idea.count();
        return switch (idea.kind()) {
            case LAPIS -> idea(Items.LAPIS_LAZULI, Tr.s("screen.dynamicvillages.library.idea.lapis", "More lapis lazuli"),
                    Tr.s("screen.dynamicvillages.library.idea.lapis.how", "The next book takes %s more. Miners dig it up. Lapis you put in storage yourself doesn't count.", count));
            case LAPIS_KEPT -> idea(Items.LAPIS_LAZULI, Tr.s("screen.dynamicvillages.library.idea.kept", "The lapis is kept for you"),
                    Tr.s("screen.dynamicvillages.library.idea.kept.how", "The enchanter leaves %s in storage for you, so the next book waits. Lower Lapis to leave for me in its settings, or wait for miners to bring more.", count));
            case LAPIS_HELD -> idea(Items.LAPIS_LAZULI, Tr.s("screen.dynamicvillages.library.idea.held", "The lapis is held back"),
                    Tr.s("screen.dynamicvillages.library.idea.held.how", "Orders in a storage room keep it for something else, so the next book waits."));
            case BLANKS -> idea(Items.BOOK, Tr.s("screen.dynamicvillages.library.idea.blanks", "No blank book to use"),
                    Tr.s("screen.dynamicvillages.library.idea.blanks.how", "With Paper and Book Crafting on in its settings, the enchanter makes them from a Farmer's sugar cane and a Butcher's leather. Things you put in storage yourself don't count."));
            case TABLE -> idea(Items.ENCHANTING_TABLE, count == 1 ? Tr.s("screen.dynamicvillages.library.idea.table", "1 more enchanting table")
                    : Tr.s("screen.dynamicvillages.library.idea.tables", "%s more enchanting tables", count),
                    Tr.s("screen.dynamicvillages.library.idea.table.how", "Only one enchanter can write at a table, so the others have to wait."));
            case SHELVES -> idea(Items.BOOKSHELF, count == 1 ? Tr.s("screen.dynamicvillages.library.idea.shelf", "1 more bookshelf")
                    : Tr.s("screen.dynamicvillages.library.idea.shelves", "%s more bookshelves", count), shelvesHow(idea.level()));
            case CHAIRS -> idea(ModItems.WOODEN_CHAIR.get(), Tr.s("screen.dynamicvillages.library.idea.chairs", "A chair to read in"),
                    Tr.s("screen.dynamicvillages.library.idea.chairs.how", "In the evening villagers come here to read. Put a chair near a bookshelf, not facing a wall."));
        };
    }

    private String shelvesHow(int opens) {
        int needed = LibraryTips.shelvesNeeded(opens);
        // 15 are enough for both of the last two.
        boolean both = opens < LibraryTips.BOOK_LEVELS && LibraryTips.shelvesNeeded(opens + 1) == needed;
        String how = both ? Tr.s("screen.dynamicvillages.library.idea.shelves.both", "With %1$s the library is good enough for books of level %2$s and %3$s.",
                needed, EnchantBooks.roman(opens), EnchantBooks.roman(opens + 1))
                : Tr.s("screen.dynamicvillages.library.idea.shelves.how", "With %1$s the library is good enough for books of level %2$s.", needed, EnchantBooks.roman(opens));
        int level = bestLevel(), learned = EnchanterBalance.levelFor(opens);
        return level > 0 && level < learned
                ? how + " " + Tr.s("screen.dynamicvillages.library.idea.shelves.learn", "An enchanter learns to write them at level %s.", learned) : how;
    }

    private static Tip idea(Item icon, String title, String how) {
        return new Tip(false, icon, title, how, List.of());
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.BOOKSHELF, Tr.s("screen.dynamicvillages.kitchen.tab.room", "Room"), null),
                new Tab(Items.BELL, tips.isEmpty() ? Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips")
                        : Tr.s("screen.dynamicvillages.kitchen.tab.tips_count", "Tips (%s)", tips.size()), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.library.tab.enchanters", "Enchanter"), null),
                new Tab(Items.ENCHANTED_BOOK, Tr.s("screen.dynamicvillages.library.tab.books", "Books"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_ENCHANTERS -> renderEnchanters(graphics, x, y, width, mouseX, mouseY, hoverY);
            case TAB_BOOKS -> renderBooks(graphics, x, y, width, mouseX, hoverY);
            default -> renderRoom(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** How strong a book gets here, who writes, and the bookshelves with a notch where stronger books begin. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot library = menu.snapshot();
        // A table in a bad corner does not keep the others from being used.
        Problem trouble = library.problems().stream().filter(problem -> problem != Problem.ELSEWHERE
                && (problem != Problem.BLOCKED || library.room().tables().stream().allMatch(table -> table.stand() == null))).findFirst().orElse(null);
        graphics.drawString(font, trim(trouble != null ? titleOf(trouble, library.room())
                : Tr.s("screen.dynamicvillages.library.status.books", "Books up to level %s", EnchantBooks.roman(bestBook())), width), x, y,
                trouble != null ? StorageUi.DENIED : StorageUi.TEXT, false);

        int enchanters = library.people().enchanters().size(), level = bestLevel();
        String who = enchanters == 0 ? Tr.s("screen.dynamicvillages.library.status.nobody", "No enchanter")
                : level == 0 ? Tr.s("screen.dynamicvillages.library.status.unseen", "No enchanter in sight now")
                : enchanters == 1 ? Tr.s("screen.dynamicvillages.library.status.enchanter", "1 enchanter of level %s", level)
                : Tr.s("screen.dynamicvillages.library.status.enchanters", "%1$s enchanters, the best level %2$s", enchanters, level);
        graphics.drawString(font, trim(who, width), x, y + 11, StorageUi.MUTED, false);

        int most = LibraryTips.mostShelves(), shelves = library.room().shelves().size();
        String share = Tr.s("screen.dynamicvillages.forge.status.share", "%1$s of %2$s", Math.min(shelves, most), most);
        graphics.renderFakeItem(new ItemStack(Items.BOOKSHELF), x - 1, y + 21);
        graphics.drawString(font, share, x + width - font.width(share), y + 25, StorageUi.TEXT, false);
        int barX = x + 19, barW = width - 19 - font.width(share) - 6;
        WorkRoomLook.bar(graphics, barX, y + 26, barW, shelves / (double) most, StorageUi.ACCENT);
        for (int book = 2; book <= LibraryTips.BOOK_LEVELS; book++) {
            int needed = LibraryTips.shelvesNeeded(book);
            if (needed < most) WorkRoomLook.notch(graphics, barX, y + 26, barW, needed / (double) most);
        }
        hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.library.card.tip",
                "Bookshelves make stronger books:\n%1$s for level II, %2$s for III and\n%3$s for IV and V.",
                LibraryTips.shelvesNeeded(2), LibraryTips.shelvesNeeded(3), LibraryTips.shelvesNeeded(4)), library.room().shelves());
    }

    /** What the library has, one line each; hovering one lights its spots up in the room. */
    private int renderRoom(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Room room = room();
        if (menu.snapshot().problems().contains(Problem.ROOM)) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.no_room", "There is no closed room to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        y = piece(graphics, Items.BOOKSHELF, Tr.s("screen.dynamicvillages.library.row.shelves", "Bookshelves"), false, shelfTip(), room.shelves(), x, y, width, mouseX, mouseY);
        y = piece(graphics, Items.ENCHANTING_TABLE, Tr.s("screen.dynamicvillages.library.row.tables", "Enchanting tables"), false, tableTip(),
                room.tables().stream().map(Table::pos).toList(), x, y, width, mouseX, mouseY);
        if (!room.loaded()) return notLoaded(graphics, x, y + 4, width);
        y = piece(graphics, ModItems.WOODEN_CHAIR.get(), Tr.s("screen.dynamicvillages.library.row.chairs", "Chairs to read in"), false,
                Tr.lines("screen.dynamicvillages.library.row.chairs.tip", "Chairs near a bookshelf that\ndon't face a wall."), room.chairs(), x, y, width, mouseX, mouseY) + 4;
        Set<BlockPos> taken = taken().keySet();
        List<BlockPos> free = allPlaces().stream().filter(place -> !taken.contains(place)).toList();
        y = count(graphics, Tr.s("screen.dynamicvillages.library.row.used", "In use now"), taken.size(), USED, taken, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.library.row.used.tip", "Where somebody writes or\nreads right now."));
        y = count(graphics, Tr.s("screen.dynamicvillages.library.row.free", "Free places"), free.size(), SPOT, free, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.library.row.free.tip", "Tiles and chairs where somebody\ncan write or read."));
        if (!room.others().isEmpty()) {
            y = piece(graphics, Items.BOOKSHELF, Tr.s("screen.dynamicvillages.library.row.others", "Shelves that don't count"), false, otherTip(), room.others(), x, y, width, mouseX, mouseY);
        }
        if (!room.blocked().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.kitchen.row.blocked", "Nobody can use"), room.blocked().size(), BAD, room.blocked(), x, y, width, mouseX, mouseY, blockedTip());
        }
        return drawNote(graphics, Tr.s("screen.dynamicvillages.library.row.note", "In the evening villagers come here to read."), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    private int notLoaded(GuiGraphics graphics, int x, int y, int width) {
        return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers."), x, y, width, StorageUi.MUTED);
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        if (!room().loaded()) return notLoaded(graphics, x, y, width);
        if (!outlook().counted()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.tips.far", "The storage room is not loaded, so what else would help can't be said now."), x, y, width, StorageUi.MUTED);
        }
        if (!tips.isEmpty()) return y;
        return bestLevel() == 0 ? drawNote(graphics, noneSeen(), x, y, width, StorageUi.MUTED)
                : drawNote(graphics, Tr.s("screen.dynamicvillages.library.tips.fine", "All is well. The library has everything it needs."), x, y, width, StorageUi.ACCENT);
    }

    private static String noneSeen() {
        return Tr.s("screen.dynamicvillages.library.enchanters.unseen", "No enchanter is near enough to be seen.");
    }

    // ------------------------------------------------------------- the enchanters

    /** Each enchanter with what is left of its day, then what there is to write with. */
    private int renderEnchanters(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        List<Worker> workers = workers();
        if (workers.isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.library.enchanters.none", "Nobody writes books yet. Give a villager the Enchanter job."), x, y, width, StorageUi.MUTED) + 5;
        }
        for (int i = 0; i < workers.size(); i++) {
            Enchanter one = people().enchanters().get(i);
            y = renderWorkers(graphics, List.of(workers.get(i)), 0, "", "", List.of(), x, y, width, mouseX, mouseY, hoverY) - 1;
            if (one.doing() != Doing.FAR) {
                y = thing(graphics, Items.ENCHANTED_BOOK, Tr.s("screen.dynamicvillages.library.row.left", "Books left today"),
                        Tr.s("screen.dynamicvillages.forge.status.share", "%1$s of %2$s", one.left(), one.day()), one.left() == 0, false,
                        Tr.lines("screen.dynamicvillages.library.row.left.tip", "Better enchanters write more\nbooks a day."), List.of(), x, y, width, mouseX, hoverY);
            }
            y += 5;
        }
        Supplies has = outlook().supplies();
        if (has != null) {
            y = thing(graphics, Items.LAPIS_LAZULI, Tr.s("screen.dynamicvillages.library.row.lapis", "Lapis in storage"), has.stored() + "", has.stored() == 0, false,
                    has.reserve() > 0 ? Tr.lines("screen.dynamicvillages.library.row.lapis.tip", "The village's own. The enchanter\nleaves %s of it for you.", has.reserve())
                            : Tr.lines("screen.dynamicvillages.library.row.lapis.tip_all", "The village's own. What you\nput in yourself is not counted."), List.of(), x, y, width, mouseX, hoverY);
            y = thing(graphics, Items.BOOK, Tr.s("screen.dynamicvillages.library.row.blanks", "Blank books"), has.books() + "", has.books() == 0, false,
                    has.binds() ? Tr.lines("screen.dynamicvillages.library.row.blanks.tip", "Every enchanted book starts as\none. There is enough to make more.")
                            : Tr.lines("screen.dynamicvillages.library.row.blanks.tip_none", "Every enchanted book starts as one."), List.of(), x, y, width, mouseX, hoverY);
        } else if (!outlook().counted()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.library.supplies.far", "The storage room is not loaded, so lapis and books can't be counted now."), x, y, width, StorageUi.MUTED);
        }
        return y;
    }

    // ------------------------------------------------------------- what each level of book takes

    private int renderBooks(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        int shelves = room().shelves().size(), level = bestLevel(), best = bestBook();
        String shelfHead = Tr.s("screen.dynamicvillages.library.books.shelves", "Shelves"), levelHead = Tr.s("screen.dynamicvillages.library.books.enchanter", "Enchanter");
        int levelX = x + width - 4, shelfX = levelX - Math.max(font.width(levelHead), 30) - 10;
        graphics.drawString(font, shelfHead, shelfX - font.width(shelfHead), y + 1, StorageUi.MUTED, false);
        graphics.drawString(font, levelHead, levelX - font.width(levelHead), y + 1, StorageUi.MUTED, false);
        y += 13;
        for (int book = 1; book <= LibraryTips.BOOK_LEVELS; book++) {
            int needShelves = LibraryTips.shelvesNeeded(book), needLevel = EnchanterBalance.levelFor(book);
            boolean hover = StorageUi.inside(mouseX, mouseY, x, y, width, BOOK_H);
            WorkRoomLook.band(graphics, x, y, width, BOOK_H - 1, hover);
            graphics.renderFakeItem(new ItemStack(Items.ENCHANTED_BOOK), x + 4, y + 1);
            if (book > best) WorkRoomLook.fade(graphics, x + 3, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT, hover);
            if (book == best) graphics.fill(x, y, x + 2, y + BOOK_H - 1, StorageUi.ACCENT);
            String shelfText = needShelves + "", levelText = needLevel + "";
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.library.books.level", "Level %s", EnchantBooks.roman(book)), shelfX - 20 - x - 26), x + 26, y + 5,
                    book == best ? StorageUi.ACCENT : book < best ? StorageUi.TEXT : StorageUi.MUTED, false);
            graphics.drawString(font, shelfText, shelfX - font.width(shelfText), y + 5, shelves >= needShelves ? StorageUi.TEXT : StorageUi.DENIED, false);
            // Nobody in sight: whether it is reached can't be said.
            graphics.drawString(font, levelText, levelX - font.width(levelText), y + 5,
                    level == 0 ? StorageUi.MUTED : level >= needLevel ? StorageUi.TEXT : StorageUi.DENIED, false);
            hit(x, y, width, BOOK_H, null, bookTip(book, best, needShelves, needLevel), List.of());
            y += BOOK_H;
        }
        return drawNote(graphics, Tr.s("screen.dynamicvillages.library.books.note", "Order a book on the Orders tab of the storage room."), x + 1, y + 5, width - 2, StorageUi.MUTED);
    }

    private static List<Component> bookTip(int book, int best, int shelves, int level) {
        List<Component> lines = new ArrayList<>();
        lines.add(Tr.c("screen.dynamicvillages.library.books.level", "Level %s", EnchantBooks.roman(book)));
        if (book == best) lines.add(Tr.c("screen.dynamicvillages.library.books.best", "The strongest that can be written now").withColor(StorageUi.ACCENT));
        lines.addAll(shelves == 0 ? Tr.lines("screen.dynamicvillages.library.books.takes_any", "Any enchanter with a table\ncan write these.")
                : Tr.lines("screen.dynamicvillages.library.books.takes", "Takes %1$s bookshelves and an\nenchanter of level %2$s.", shelves, level));
        lines.addAll(Tr.lines("screen.dynamicvillages.library.books.uses", "Uses a blank book and %s lapis lazuli.", EnchanterBalance.lapisFor(book)));
        List<String> learned = level <= 1 ? List.of() : EnchantBooks.KINDS.stream().filter(kind -> kind.unlockLevel() == level).map(LibraryRoomScreen::name).toList();
        if (!learned.isEmpty()) {
            lines.addAll(Tr.lines("screen.dynamicvillages.library.books.learned", "Learned at level %1$s too: %2$s", level, String.join(", ", learned)));
        }
        return lines;
    }
}
