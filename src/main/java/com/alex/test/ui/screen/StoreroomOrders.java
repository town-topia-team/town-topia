package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.BookOrderPayloads;
import com.alex.test.network.StorageRoomPayloads;
import com.alex.test.network.StorageRoomPayloads.StockDoneView;
import com.alex.test.network.StorageRoomPayloads.StockRowView;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.ui.screen.StorageOrderList.Full;
import com.alex.test.ui.screen.StorageOrderList.Maker;
import com.alex.test.ui.screen.StorageOrderList.Order;
import com.alex.test.village.economy.StockOrderStatus;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.blacksmith.behavior.BlacksmithActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.BookOrders;
import com.alex.test.village.villagers.enchanter.EnchantBooks;
import com.alex.test.village.villagers.enchanter.EnchanterBalance;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The storage window's Orders tab: what the players asked the blacksmith, the cook, the archers and
 * the enchanter to make. One list for all four; an order opens on a click. New ones are chosen on a page of their own.
 */
final class StoreroomOrders {
    private static final int OPEN = 0, NEW = 1, FINISHED = 2;
    private static final int REFRESH_TICKS = 40, REFRESH_AWAY_TICKS = 100, WAIT_TICKS = 60, SAID_TICKS = 100;
    /** A waiting slip's line: the gold of the texts is too pale on paper. */
    private static final int ROW_H = 23, ROW_STEP = 25, BUTTON = 14, CHOICE_H = 20;

    /** Something that can be ordered; {@code reason}: why not now, empty when it can be. */
    private record Choice(Maker maker, String thing, int level, String reason) {}
    private record Done(Maker maker, String thing, int level, int count, String outcome, boolean cancelled, String full, String when, int day) {}

    private final StoreroomScreen screen;
    private final StorageRoomMenu menu;
    private int page = OPEN;
    @Nullable private Maker maker;
    /** The order that lies open, and whether the page is to scroll to it. */
    @Nullable private UUID opened;
    private boolean reveal;
    private EditBox search;
    private String query = "";
    private int asked;
    /** The orders there were before the last new one was sent, until it shows up; and for how long to wait. */
    @Nullable private Set<UUID> before;
    private Maker sentTo = Maker.COOK;
    private int waiting;
    private String said = "";
    private int saidFor;

    StoreroomOrders(StoreroomScreen screen, StorageRoomMenu menu) {
        this.screen = screen;
        this.menu = menu;
    }

    EditBox makeSearch(Font font) {
        search = new EditBox(font, 0, 0, 100, 16, Tr.c("screen.dynamicvillages.orders.search", "Search"));
        search.setMaxLength(64);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            screen.scrollTo(0);
        });
        search.visible = false;
        return search;
    }

    // =========================================================================
    // Data
    // =========================================================================

    void refresh() {
        asked = 0;
        PacketDistributor.sendToServer(new StorageRoomPayloads.StockRequest(menu.frameId()));
    }

    void tick(boolean shown) {
        if (saidFor > 0) saidFor--;
        if (++asked >= (shown ? REFRESH_TICKS : REFRESH_AWAY_TICKS)) refresh();
        if (before == null) return;
        Order added = StorageOrderList.added(orders(), before, sentTo);
        if (added != null) {
            before = null;
            show(added.id());
        } else if (--waiting <= 0) {
            before = null;
            say(Tr.s("screen.dynamicvillages.orders.not_taken", "The order was not taken. Try again."));
        }
    }

    private void say(String words) {
        said = words;
        saidFor = SAID_TICKS;
    }

    /** Opens this order in the list. */
    private void show(UUID order) {
        page = OPEN;
        if (maker != null && orders().stream().noneMatch(each -> each.id().equals(order) && each.maker() == maker)) maker = null;
        opened = order;
        reveal = true;
    }

    @Nullable private static Maker makerOf(Item item) {
        Profession who = StockReserves.producerOf(item);
        return who == Profession.BLACKSMITH ? Maker.SMITH : who == Profession.COOK ? Maker.COOK : who == Profession.ARCHER ? Maker.ARCHER : null;
    }

    /** Every open order, of things and of books. */
    private List<Order> orders() {
        List<Order> all = new ArrayList<>();
        for (StockRowView row : menu.stockStatus().rows()) {
            Maker who = makerOf(item(row.item().toString()));
            if (who == null) continue;
            all.add(new Order(row.id(), who, row.item().toString(), 0, row.count(), row.once(), row.forPlayer(), row.made(),
                    !row.once() ? row.have() : row.forPlayer() ? row.made() : row.delivered(), row.once() && row.forPlayer() ? row.ready() : 0, row.status(), row.tone(), row.by()));
        }
        for (BookOrderPayloads.RowView row : menu.bookStatus().rows()) {
            all.add(new Order(row.id(), Maker.ENCHANTER, row.kind(), row.level(), row.count(), row.once(), true, row.made(),
                    row.once() ? row.made() : row.stored(), row.once() ? row.stored() : 0, row.status(), row.tone(), row.by()));
        }
        return all;
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }

    private static ItemStack picture(Maker maker, String thing) {
        return new ItemStack(maker == Maker.ENCHANTER ? Items.ENCHANTED_BOOK : item(thing));
    }

    private static String name(Item item) {
        return item == BlacksmithActivity.WOOD_STAND_IN ? Tr.s("screen.dynamicvillages.orders.wood", "Wood (any log, or 2 planks)") : item.getDescription().getString();
    }

    private static String name(Maker maker, String thing, int level) {
        if (maker != Maker.ENCHANTER) return name(item(thing));
        EnchantBooks.Kind kind = EnchantBooks.byId(thing);
        return kind == null ? thing : EnchantBooks.name(kind, level);
    }

    /** "2/5 made, 1 ready", "2/5 stored", "3/8 in storage". */
    private static String progress(Order order) {
        if (!order.once()) return Tr.s("screen.dynamicvillages.orders.in_storage", "%1$s/%2$s in storage", order.done(), order.count());
        if (!order.forPlayer()) return Tr.s("screen.dynamicvillages.orders.stored", "%1$s/%2$s stored", order.done(), order.count());
        return order.ready() > 0 ? Tr.s("screen.dynamicvillages.orders.made_ready", "%1$s/%2$s made, %3$s ready", order.made(), order.count(), order.ready())
                : Tr.s("screen.dynamicvillages.orders.made", "%1$s/%2$s made", order.made(), order.count());
    }

    private static int ink(int tone) {
        return switch (tone) {
            case StockOrderStatus.FINE -> StorageUi.ACCENT;
            case StockOrderStatus.WAITING -> StorageUi.GOLD;
            case StockOrderStatus.BLOCKED -> StorageUi.DENIED;
            default -> StorageUi.MUTED;
        };
    }

    // =========================================================================
    // Changes: the same messages as ever, shown here at once
    // =========================================================================

    private void edit(Order order, int count, boolean once, boolean forPlayer) {
        if (order.book()) {
            BookOrderPayloads.Status old = menu.bookStatus();
            menu.setBookStatus(new BookOrderPayloads.Status(old.frameId(), old.rows().stream().map(row -> !row.id().equals(order.id()) ? row
                    : new BookOrderPayloads.RowView(row.id(), row.kind(), row.level(), count, once, row.made(), row.stored(), row.status(), row.tone(), row.by())).toList(),
                    old.history(), old.choices(), old.header()));
            PacketDistributor.sendToServer(new BookOrderPayloads.Edit(menu.frameId(), order.id(), count, once));
            return;
        }
        menu.editStockRowLocally(order.id(), count, once, forPlayer);
        PacketDistributor.sendToServer(new StorageRoomPayloads.StockEdit(menu.frameId(), order.id(), count, once, forPlayer));
    }

    /** What the order is now: two clicks can come before the next frame. */
    @Nullable private Order now(UUID id) {
        for (Order order : orders()) if (order.id().equals(id)) return order;
        return null;
    }

    private void step(UUID id, int by) {
        Order order = now(id);
        if (order == null) return;
        int wanted = order.clamp(order.count() + by * (Screen.hasShiftDown() ? order.book() ? 5 : 10 : 1));
        if (wanted != order.count()) edit(order, wanted, order.once(), order.forPlayer());
    }

    private void once(UUID id, boolean once) {
        Order order = now(id);
        if (order == null || order.once() == once) return;
        if (once && StorageOrderList.onceFull(orders(), order.maker())) {
            say(fullWords(order.maker(), Full.ONCE));
            return;
        }
        edit(order, order.switched(once), once, order.forPlayer());
    }

    private void forPlayer(UUID id, boolean forPlayer) {
        Order order = now(id);
        if (order != null && !order.book() && order.forPlayer() != forPlayer) edit(order, order.count(), order.once(), forPlayer);
    }

    private void remove(UUID id) {
        Order order = now(id);
        if (order == null) return;
        if (order.book()) {
            BookOrderPayloads.Status old = menu.bookStatus();
            menu.setBookStatus(new BookOrderPayloads.Status(old.frameId(), old.rows().stream().filter(row -> !row.id().equals(id)).toList(), old.history(), old.choices(), old.header()));
            PacketDistributor.sendToServer(new BookOrderPayloads.Remove(menu.frameId(), id));
        } else {
            menu.removeStockRowLocally(id);
            PacketDistributor.sendToServer(new StorageRoomPayloads.StockRemove(menu.frameId(), id));
        }
    }

    /** One, once, for the player: the rest is set on the order itself, which opens when the server has taken it. */
    private void add(Choice choice) {
        if (before != null || StorageOrderList.full(orders(), choice.maker(), true) != Full.NO) return;
        before = orders().stream().map(Order::id).collect(Collectors.toCollection(HashSet::new));
        sentTo = choice.maker();
        waiting = WAIT_TICKS;
        if (choice.maker() == Maker.ENCHANTER) PacketDistributor.sendToServer(new BookOrderPayloads.Add(menu.frameId(), choice.thing(), choice.level(), true, 1));
        else PacketDistributor.sendToServer(new StorageRoomPayloads.StockAdd(menu.frameId(), ResourceLocation.parse(choice.thing()), true, true, 1));
    }

    private static String makerName(Maker maker) {
        Profession who = switch (maker) {
            case SMITH -> Profession.BLACKSMITH;
            case COOK -> Profession.COOK;
            case ARCHER -> Profession.ARCHER;
            case ENCHANTER -> Profession.ENCHANTER;
        };
        return who.shownName();
    }

    private static String fullWords(Maker maker, Full full) {
        return full == Full.ONCE ? Tr.s("screen.dynamicvillages.orders.full.once", "%1$s: %2$s orders to make once are the most. Remove one, or wait until one is finished.", makerName(maker), StockReserves.MAX_OPEN_ORDERS)
                : Tr.s("screen.dynamicvillages.orders.full.rows", "%1$s: %2$s orders are the most. Remove one first.", makerName(maker), StorageOrderList.mostRows(maker));
    }

    int count() { return orders().size(); }
    /** Something keeps an order from being made: the tab's number turns red. */
    boolean stuck() { return StorageOrderList.with(orders(), StockOrderStatus.BLOCKED) > 0; }

    /** Name, how far, why, what it takes, who asked. */
    private List<Component> words(Order order) {
        List<Component> words = new ArrayList<>();
        words.add(Component.literal(name(order.maker(), order.thing(), order.level())));
        words.add(StoreroomScreen.grey(Component.literal(progress(order))));
        if (!order.status().isEmpty()) words.add(Component.literal(order.status()).withStyle(style -> style.withColor(ink(order.tone()) & 0xFFFFFF)));
        cost(order.maker(), order.thing(), order.level(), words);
        if (!order.by().isEmpty()) words.add(Tr.c("screen.dynamicvillages.orders.ordered_by", "Ordered by %s", order.by()).withStyle(ChatFormatting.DARK_GRAY));
        return words;
    }

    /** What one takes, with what storage holds of it. */
    private void cost(Maker maker, String thing, int level, List<Component> words) {
        if (maker == Maker.ENCHANTER) {
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.orders.book.each_takes", "Each takes a book and %s lapis", EnchanterBalance.lapisFor(level))));
            return;
        }
        Item item = item(thing);
        Map<Item, Integer> cost = StockOrderStatus.unitCost(item);
        if (cost.isEmpty()) return;
        words.add(StoreroomScreen.grey(maker == Maker.SMITH ? Tr.c("screen.dynamicvillages.orders.cost.smith", "Made by the blacksmith from:")
                : maker == Maker.COOK ? Tr.c("screen.dynamicvillages.orders.cost.cook", "Cooked from:")
                : item == Items.ARROW ? Tr.c("screen.dynamicvillages.orders.cost.arrows", "4 made by an archer from (6 at a fletching table):")
                : Tr.c("screen.dynamicvillages.orders.cost.archer", "Made by an archer from:")));
        cost.forEach((part, needed) -> {
            int have = menu.total(part) + (part == Items.IRON_INGOT ? menu.total(Items.RAW_IRON) : 0);
            words.add(Tr.c("screen.dynamicvillages.orders.cost.line", "  %1$s %2$s  (%3$s stored)", needed, name(part), have)
                    .withStyle(have >= needed ? ChatFormatting.GRAY : ChatFormatting.GOLD));
        });
    }

    // =========================================================================
    // The card
    // =========================================================================

    void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Font font = screen.font();
        List<Order> shown = StorageOrderList.shown(orders(), maker);
        graphics.renderFakeItem(maker == null ? new ItemStack(Items.WRITABLE_BOOK) : new ItemStack(token(maker)), x - 1, y + 1);
        String title = shown.isEmpty() ? Tr.s("screen.dynamicvillages.orders.none", "Nothing ordered") : shown.size() == 1 ? Tr.s("screen.dynamicvillages.orders.one", "1 order")
                : Tr.s("screen.dynamicvillages.orders.many", "%s orders", shown.size());
        graphics.drawString(font, screen.trim(title, width - 21), x + 21, y, StorageUi.TEXT, false);
        int ready = shown.stream().mapToInt(Order::ready).sum(), waits = StorageOrderList.with(shown, StockOrderStatus.WAITING), stuck = StorageOrderList.with(shown, StockOrderStatus.BLOCKED);
        List<Component> parts = new ArrayList<>();
        if (ready > 0) parts.add(Tr.c("screen.dynamicvillages.orders.sum.ready", "%s ready to take", ready).withStyle(style -> style.withColor(StorageUi.ACCENT & 0xFFFFFF)));
        if (stuck > 0) parts.add(Tr.c("screen.dynamicvillages.orders.sum.stuck", "%s stuck", stuck).withStyle(style -> style.withColor(StorageUi.DENIED & 0xFFFFFF)));
        if (waits > 0) parts.add(Tr.c("screen.dynamicvillages.orders.sum.waiting", "%s waiting", waits).withStyle(style -> style.withColor(StorageUi.GOLD & 0xFFFFFF)));
        if (parts.isEmpty()) parts.add(maker != null ? Component.literal(makerName(maker)) : shown.isEmpty() ? Tr.c("screen.dynamicvillages.orders.sum.empty", "New: pick what to make") : Tr.c("screen.dynamicvillages.orders.sum.fine", "All going well"));
        int at = x + 21;
        for (Component part : parts) {
            if (at > x + 21 && at + font.width(part) > x + width) break;
            graphics.drawString(font, part, at, y + 11, StorageUi.MUTED, false);
            at += font.width(part) + 7;
        }
        int[] done = StorageOrderList.progress(shown);
        if (done[1] > 0) {
            String words = done[0] + "/" + done[1];
            graphics.drawString(font, words, x + width - font.width(words), y + 26, StorageUi.TEXT, false);
            WorkRoomLook.bar(graphics, x + 1, y + 27, width - font.width(words) - 6, done[0] / (double) done[1], StorageUi.ACCENT);
        }
        List<Component> words = new ArrayList<>();
        words.add(Component.literal(title));
        words.addAll(parts);
        if (done[1] > 0) words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.orders.sum.done", "%1$s of %2$s made", done[0], done[1])));
        if (maker != null) words.addAll(about(maker));
        screen.hit(x - 5, y - 5, width + 10, 45, null, words, List.of());
    }

    private static Item token(Maker maker) {
        return switch (maker) {
            case SMITH -> Items.ANVIL;
            case COOK -> Items.SMOKER;
            case ARCHER -> Items.BOW;
            case ENCHANTER -> Items.ENCHANTING_TABLE;
        };
    }

    /** How this maker takes orders. */
    private List<Component> about(Maker maker) {
        List<Component> words = new ArrayList<>();
        if (maker == Maker.ENCHANTER && !menu.bookStatus().header().isEmpty()) words.add(StoreroomScreen.grey(Component.literal(menu.bookStatus().header())));
        words.addAll(greyed(switch (maker) {
            case SMITH -> Tr.lines("screen.dynamicvillages.orders.about.smith", "Orders come first for the blacksmith,\nand storage holds its materials.");
            case COOK -> Tr.lines("screen.dynamicvillages.orders.about.cook", "Orders come first for the cook,\nand storage holds its ingredients.");
            case ARCHER -> Tr.lines("screen.dynamicvillages.orders.about.archer", "Archers make orders in quiet time. Storage\nholds their flint, feathers and string.");
            case ENCHANTER -> Tr.lines("screen.dynamicvillages.orders.about.books", "Orders come first, within the books of a day.\nBooks for the villagers' tools need no order.");
        }));
        return words;
    }

    private static List<Component> greyed(List<Component> lines) {
        return lines.stream().map(line -> (Component) StoreroomScreen.grey(line.copy())).toList();
    }

    // =========================================================================
    // The strip above the page
    // =========================================================================

    int headHeight() { return page == NEW ? 56 : 38; }

    void renderHead(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Font font = screen.font();
        String[] labels = {Tr.s("screen.dynamicvillages.orders.page.open", "Open"), Tr.s("screen.dynamicvillages.orders.page.new", "New"), Tr.s("screen.dynamicvillages.orders.page.finished", "Finished")};
        List<List<Component>> words = List.of(List.of(Tr.c("screen.dynamicvillages.orders.page.open.desc", "What is being made or kept in storage")),
                List.of(Tr.c("screen.dynamicvillages.orders.page.new.desc", "Pick something to have made")),
                List.of(Tr.c("screen.dynamicvillages.orders.tab.completed.desc", "Finished, collected and cancelled orders"),
                        StoreroomScreen.grey(Tr.c("screen.dynamicvillages.orders.page.finished.desc", "An order for you is finished when you take it out of storage."))));
        int third = (width - 4) / 3;
        for (int i = 0; i < 3; i++) {
            int at = i, bx = x + i * (third + 2), bw = i == 2 ? x + width - bx : third;
            StorageUi.segment(graphics, font, bx, y, bw, BUTTON, screen.trim(labels[i], bw - 4), page == i, StorageUi.inside(mouseX, mouseY, bx, y, bw, BUTTON));
            screen.hit(bx, y, bw, BUTTON, () -> {
                page = at;
                screen.scrollTo(0);
            }, words.get(i), List.of());
        }
        y += BUTTON + 2;
        int fifth = (width - 8) / 5;
        for (int i = 0; i < 5; i++) {
            Maker who = i == 0 ? null : Maker.values()[i - 1];
            int bx = x + i * (fifth + 2), bw = i == 4 ? x + width - bx : fifth;
            StorageUi.row(graphics, bx, y, bw, 19, maker == who, StorageUi.inside(mouseX, mouseY, bx, y, bw, 19));
            List<Component> about = new ArrayList<>();
            if (who == null) {
                String all = Tr.s("screen.dynamicvillages.orders.filter.all", "All");
                graphics.drawString(font, screen.trim(all, bw - 4), bx + (bw - Math.min(bw - 4, font.width(all))) / 2, y + 5, maker == null ? StorageUi.TEXT : StorageUi.MUTED, false);
                about.add(Tr.c("screen.dynamicvillages.orders.filter.all.desc", "Everybody's orders"));
            } else {
                graphics.renderFakeItem(new ItemStack(token(who)), bx + (bw - 16) / 2, y + 1);
                about.add(Component.literal(makerName(who)));
                about.addAll(about(who));
            }
            screen.hit(bx, y, bw, 19, () -> {
                maker = who;
                screen.scrollTo(0);
            }, about, List.of());
        }
        if (page != NEW) return;
        search.setHint(maker == null ? Tr.c("screen.dynamicvillages.orders.search_all", "Search what to order...")
                : maker == Maker.SMITH ? Tr.c("screen.dynamicvillages.orders.search_smith", "Search tools and armour...")
                : maker == Maker.COOK ? Tr.c("screen.dynamicvillages.orders.search_dishes", "Search dishes...")
                : maker == Maker.ARCHER ? Tr.c("screen.dynamicvillages.orders.search_archer", "Search arrows and bows...")
                : Tr.c("screen.dynamicvillages.orders.search_enchanter", "Search enchantments..."));
        StoreroomScreen.place(search, x, y + 21, width);
    }

    // =========================================================================
    // The pages
    // =========================================================================

    int renderPage(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        if (saidFor > 0) y = screen.drawNote(graphics, said, x + 1, y, width - 2, StorageUi.GOLD) + 3;
        return page == NEW ? renderChoices(graphics, x, y, width, mouseX, mouseY) : page == FINISHED ? renderFinished(graphics, x, y, width) : renderOrders(graphics, x, y, width, mouseX, mouseY);
    }

    private int renderOrders(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        List<Order> shown = StorageOrderList.shown(orders(), maker);
        if (shown.isEmpty()) {
            return screen.drawNote(graphics, Tr.s("screen.dynamicvillages.orders.empty", "Nothing ordered yet. Click New to have something made."), x + 1, y + 2, width - 2, StorageUi.MUTED);
        }
        int top = y;
        for (Order order : shown) {
            boolean open = order.id().equals(opened);
            if (open && reveal) {
                reveal = false;
                screen.scrollTo(y - top);
            }
            y = open ? renderOpen(graphics, order, x, y, width, mouseX, mouseY) : renderShut(graphics, order, x, y, width, mouseX, mouseY);
        }
        return y;
    }

    /** Picture, name and "2/5" of an order, the same open or shut. */
    private void renderTop(GuiGraphics graphics, Order order, int x, int y, int width) {
        Font font = screen.font();
        ItemStack picture = picture(order.maker(), order.thing());
        graphics.renderFakeItem(picture, x + 3, y + 3);
        String far = order.done() + "/" + order.count();
        graphics.drawString(font, far, x + width - 4 - font.width(far), y + 3, order.ready() > 0 ? StorageUi.ACCENT : StorageUi.MUTED, false);
        graphics.drawString(font, screen.trim(name(order.maker(), order.thing(), order.level()), width - 32 - font.width(far)), x + 23, y + 3, StorageUi.TEXT, false);
    }

    private int renderShut(GuiGraphics graphics, Order order, int x, int y, int width, int mouseX, int mouseY) {
        if (screen.inSight(y, ROW_H)) {
            StorageUi.row(graphics, x, y, width, ROW_H, false, StorageUi.inside(mouseX, mouseY, x, y, width, ROW_H));
            renderTop(graphics, order, x, y, width);
            graphics.drawString(screen.font(), screen.trim(order.status(), width - 27), x + 23, y + 13, ink(order.tone()), false);
        }
        screen.hit(x, y, width, ROW_H, () -> opened = order.id(), words(order), List.of());
        return y + ROW_STEP;
    }

    private int renderOpen(GuiGraphics graphics, Order order, int x, int y, int width, int mouseX, int mouseY) {
        Font font = screen.font();
        UUID id = order.id();
        int lines = order.status().isEmpty() ? 0 : font.split(Component.literal(order.status()), width - 27).size();
        int height = 13 + Math.max(10, lines * WorkRoomScreen.LINE) + 2 * (BUTTON + 2) + 3;
        StorageUi.row(graphics, x, y, width, height, false, false);
        graphics.fill(x, y, x + 2, y + height, StorageUi.ACCENT);
        renderTop(graphics, order, x, y, width);
        screen.drawNote(graphics, order.status(), x + 23, y + 13, width - 27, ink(order.tone()));
        screen.hit(x, y, width, height - 2 * (BUTTON + 2) - 3, () -> opened = null, words(order), List.of());

        int by = y + height - 2 * (BUTTON + 2) - 2, left = x + 5, right = x + width - 4;
        List<Component> steps = List.of(Tr.c("screen.dynamicvillages.orders.step", "How many"), StoreroomScreen.grey(order.book() ? Tr.c("screen.dynamicvillages.orders.step.books", "Shift: 5 at a time") : Tr.c("screen.dynamicvillages.orders.step.things", "Shift: 10 at a time")));
        button(graphics, "-", left, by, BUTTON, order.count() > order.least(), () -> step(id, -1), steps, mouseX, mouseY);
        String many = order.count() + "";
        graphics.drawString(font, many, left + BUTTON + (26 - font.width(many)) / 2, by + 3, StorageUi.TEXT, false);
        screen.hit(left + BUTTON, by, 26, BUTTON, null, steps, List.of());
        button(graphics, "+", left + BUTTON + 26, by, BUTTON, order.count() < order.most(), () -> step(id, 1), steps, mouseX, mouseY);
        int from = left + 2 * BUTTON + 32, half = (right - from) / 2;
        choice(graphics, Tr.s("screen.dynamicvillages.orders.once", "Once"), from, by, half, order.once(), () -> once(id, true),
                order.book() ? Tr.c("screen.dynamicvillages.orders.once.books.desc", "Written one time, then moved to Completed") : Tr.c("screen.dynamicvillages.orders.once.desc", "Made one time, then moved to Completed"), mouseX, mouseY);
        choice(graphics, Tr.s("screen.dynamicvillages.orders.always", "Always"), from + half, by, right - from - half, !order.once(), () -> once(id, false),
                order.book() ? Tr.c("screen.dynamicvillages.orders.always.books.desc", "Kept waiting in storage; another is written when you take one")
                        : Tr.c("screen.dynamicvillages.orders.always.desc", "Kept topped up in storage; more is made when it runs short"), mouseX, mouseY);

        by += BUTTON + 2;
        String gone = Tr.s("screen.dynamicvillages.orders.remove", "Remove");
        int goneW = Math.min(60, font.width(gone) + 8), whoW = right - goneW - 4 - left, whoHalf = whoW * 9 / 20;
        if (order.book()) {
            graphics.drawString(font, screen.trim(Tr.s("screen.dynamicvillages.orders.for_you", "For you"), whoW), left + 1, by + 3, StorageUi.MUTED, false);
            screen.hit(left, by, whoW, BUTTON, null, List.of(Tr.c("screen.dynamicvillages.orders.for_you", "For you"),
                    StoreroomScreen.grey(Tr.c("screen.dynamicvillages.orders.for_you.books.desc", "Ordered books are always yours: no villager uses or sells them"))), List.of());
        } else {
            choice(graphics, Tr.s("screen.dynamicvillages.orders.for_me", "For me"), left, by, whoHalf, order.forPlayer(), () -> forPlayer(id, true),
                    Tr.c("screen.dynamicvillages.orders.for_me.desc", "Locked in storage until you take it: no villager uses, sells or eats it"), mouseX, mouseY);
            choice(graphics, Tr.s("screen.dynamicvillages.orders.villagers", "Villagers"), left + whoHalf, by, whoW - whoHalf, !order.forPlayer(), () -> forPlayer(id, false),
                    Tr.c("screen.dynamicvillages.orders.villagers.desc", "Free for villagers to use once it is in storage"), mouseX, mouseY);
        }
        button(graphics, screen.trim(gone, goneW - 4), right - goneW, by, goneW, true, () -> remove(id), List.of(Tr.c("screen.dynamicvillages.orders.remove.desc", "Remove this order"),
                StoreroomScreen.grey(Tr.c("screen.dynamicvillages.orders.remove.kept", "What is made already stays in storage."))), mouseX, mouseY);
        return y + height + 2;
    }

    private void button(GuiGraphics graphics, String label, int x, int y, int width, boolean live, Runnable action, List<Component> words, int mouseX, int mouseY) {
        StorageUi.button(graphics, screen.font(), x, y, width, BUTTON, label, StorageUi.inside(mouseX, mouseY, x, y, width, BUTTON), live);
        screen.hit(x, y, width, BUTTON, live ? action : null, words, List.of());
    }

    private void choice(GuiGraphics graphics, String label, int x, int y, int width, boolean on, Runnable action, net.minecraft.network.chat.MutableComponent about, int mouseX, int mouseY) {
        StorageUi.segment(graphics, screen.font(), x, y, width, BUTTON, screen.trim(label, width - 4), on, StorageUi.inside(mouseX, mouseY, x, y, width, BUTTON));
        screen.hit(x, y, width, BUTTON, action, List.of(Component.literal(label), StoreroomScreen.grey(about)), List.of());
    }

    /** What can be ordered, by the search: tools and armour, dishes, arrows and bows, books. */
    private List<Choice> choices() {
        List<Choice> all = new ArrayList<>();
        if (maker == null || maker == Maker.SMITH) for (Item item : StockReserves.forgeItems()) things(all, Maker.SMITH, item);
        if (maker == null || maker == Maker.COOK) for (StorageRoomMenu.Dish dish : menu.dishes()) things(all, Maker.COOK, dish.result());
        if (maker == null || maker == Maker.ARCHER) for (Item item : StockReserves.archerItems()) things(all, Maker.ARCHER, item);
        if (maker == null || maker == Maker.ENCHANTER) for (BookOrderPayloads.ChoiceView book : menu.bookStatus().choices()) all.add(new Choice(Maker.ENCHANTER, book.kind(), book.level(), book.blocked()));
        String sought = query.trim().toLowerCase(Locale.ROOT);
        return sought.isEmpty() ? all : all.stream().filter(choice -> name(choice.maker(), choice.thing(), choice.level()).toLowerCase(Locale.ROOT).contains(sought)
                || choice.maker() != Maker.ENCHANTER && choice.thing().contains(sought)).toList();
    }

    private void things(List<Choice> all, Maker who, Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        all.add(new Choice(who, id.toString(), 0, menu.stockStatus().blocked().getOrDefault(id, "")));
    }

    private int renderChoices(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        List<Order> orders = orders();
        if (maker != null) {
            Full full = StorageOrderList.full(orders, maker, true);
            if (full != Full.NO) y = screen.drawNote(graphics, fullWords(maker, full), x + 1, y, width - 2, StorageUi.GOLD) + 3;
        }
        List<Choice> choices = choices();
        if (choices.isEmpty()) {
            return screen.drawNote(graphics, maker == Maker.ENCHANTER && menu.bookStatus().choices().isEmpty() ? Tr.s("screen.dynamicvillages.orders.loading", "Loading...")
                    : Tr.s("screen.dynamicvillages.orders.nothing_matches", "Nothing matches"), x + 1, y + 2, width, StorageUi.MUTED);
        }
        Font font = screen.font();
        for (Choice choice : choices) {
            if (screen.inSight(y, CHOICE_H)) {
                Full full = StorageOrderList.full(orders, choice.maker(), true);
                boolean able = choice.reason().isEmpty() && full == Full.NO, hover = StorageUi.inside(mouseX, mouseY, x, y, width, CHOICE_H);
                boolean listed = orders.stream().anyMatch(order -> order.maker() == choice.maker() && order.thing().equals(choice.thing()) && order.level() == choice.level());
                StorageUi.row(graphics, x, y, width, CHOICE_H - 1, listed, able && hover);
                if (!able) graphics.fill(x + 1, y + 1, x + width - 1, y + CHOICE_H - 2, StorageUi.ROW_DISABLED);
                graphics.renderFakeItem(picture(choice.maker(), choice.thing()), x + 2, y + 1);
                String mark = able ? "+" : "!", name = name(choice.maker(), choice.thing(), choice.level());
                graphics.drawString(font, mark, x + width - 5 - font.width(mark), y + 6, able ? StorageUi.ACCENT : StorageUi.DENIED, false);
                graphics.drawString(font, screen.trim(name, width - 36), x + 22, y + 6, able ? StorageUi.TEXT : StorageUi.MUTED, false);
                List<Component> words = new ArrayList<>(List.of(choice.maker() == Maker.ENCHANTER ? Tr.c("screen.dynamicvillages.orders.book", "%s book", name) : Component.literal(name)));
                if (!choice.reason().isEmpty()) words.add(Component.literal(choice.reason()).withStyle(ChatFormatting.RED));
                else {
                    cost(choice.maker(), choice.thing(), choice.level(), words);
                    if (full != Full.NO) words.add(Component.literal(fullWords(choice.maker(), full)).withStyle(ChatFormatting.GOLD));
                    else words.add(Tr.c("screen.dynamicvillages.orders.click_to_order", "Click: order one for you").withStyle(ChatFormatting.DARK_GRAY));
                }
                screen.hit(x, y, width, CHOICE_H, able ? () -> add(choice) : null, words, List.of());
            }
            y += CHOICE_H;
        }
        return y;
    }

    private List<Done> finished() {
        List<Done> things = new ArrayList<>(), books = new ArrayList<>();
        for (StockDoneView done : menu.stockStatus().history()) {
            Maker who = makerOf(item(done.item().toString()));
            if (who == null || maker != null && maker != who) continue;
            boolean cancelled = done.outcome() == StockReserves.Outcome.CANCELLED.ordinal();
            String outcome = done.outcome() == StockReserves.Outcome.COLLECTED.ordinal() ? Tr.s("screen.dynamicvillages.orders.collected", "Collected")
                    : cancelled ? Tr.s("screen.dynamicvillages.orders.cancelled", "Cancelled") : Tr.s("screen.dynamicvillages.orders.delivered", "Delivered");
            things.add(new Done(who, done.item().toString(), 0, done.count(), outcome, cancelled,
                    cancelled ? Tr.s("screen.dynamicvillages.orders.cancelled_partly", "Cancelled, %1$s of %2$s stored", done.delivered(), done.count()) : outcome,
                    (done.forPlayer() ? Tr.s("screen.dynamicvillages.orders.done.for_you", "Day %s, for you", done.day())
                            : Tr.s("screen.dynamicvillages.orders.done.for_villagers", "Day %s, for the villagers", done.day())) + by(done.by()), done.day()));
        }
        if (maker == null || maker == Maker.ENCHANTER) for (BookOrderPayloads.DoneView done : menu.bookStatus().history()) {
            boolean cancelled = done.outcome() == BookOrders.CANCELLED;
            String outcome = cancelled ? Tr.s("screen.dynamicvillages.orders.cancelled", "Cancelled") : Tr.s("screen.dynamicvillages.orders.collected", "Collected");
            books.add(new Done(Maker.ENCHANTER, done.kind(), done.level(), done.count(), outcome, cancelled, outcome,
                    Tr.s("screen.dynamicvillages.orders.done.day", "Day %s", done.day()) + by(done.by()), done.day()));
        }
        return StorageOrderList.latest(things, books, Done::day);
    }

    private static String by(String name) {
        return name.isEmpty() ? "" : Tr.s("screen.dynamicvillages.orders.done.ordered_by", ", ordered by %s", name);
    }

    private int renderFinished(GuiGraphics graphics, int x, int y, int width) {
        List<Done> finished = finished();
        if (finished.isEmpty()) return screen.drawNote(graphics, Tr.s("screen.dynamicvillages.orders.no_finished", "No finished orders yet."), x + 1, y + 2, width - 2, StorageUi.MUTED);
        Font font = screen.font();
        for (Done done : finished) {
            if (screen.inSight(y, ROW_H)) {
                StorageUi.row(graphics, x, y, width, ROW_H, false, false);
                graphics.renderFakeItem(picture(done.maker(), done.thing()), x + 3, y + 3);
                String what = done.count() + " " + name(done.maker(), done.thing(), done.level());
                graphics.drawString(font, done.outcome(), x + width - 4 - font.width(done.outcome()), y + 3, done.cancelled() ? StorageUi.DENIED : StorageUi.ACCENT, false);
                graphics.drawString(font, screen.trim(what, width - 32 - font.width(done.outcome())), x + 23, y + 3, StorageUi.TEXT, false);
                graphics.drawString(font, screen.trim(done.when(), width - 27), x + 23, y + 13, StorageUi.MUTED, false);
                screen.hit(x, y, width, ROW_H, null, List.of(Component.literal(what), StoreroomScreen.grey(Component.literal(done.full())), StoreroomScreen.grey(Component.literal(done.when()))), List.of());
            }
            y += ROW_STEP;
        }
        return y;
    }
}
