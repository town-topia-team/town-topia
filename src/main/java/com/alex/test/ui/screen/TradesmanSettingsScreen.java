package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.GenericSettingsPayloads;
import com.alex.test.ui.GenericSettingsMenu;
import com.alex.test.ui.GenericSettingsMenu.RowLine;
import com.alex.test.ui.GenericSettingsMenu.SaleItem;
import com.alex.test.village.economy.MarketMemory;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.tradesman.TradesmanLedger;
import com.alex.test.village.villagers.tradesman.settings.TradesmanSalePolicy;
import com.alex.test.village.villagers.tradesman.settings.TradesmanSettingsSchema;
import com.alex.test.village.visitors.MerchantPricing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Tradesman's settings (12-28), in the look of the Merchant Stall's window ({@link StallRoomScreen}): on the left a shelf
 * with every good the merchant could buy, a line under each saying whether any of it sells, on the right the picked good, the
 * settings for all goods, and the sales so far. What can be sold hangs under the awning, dearest first. The menu, its messages
 * and what is saved are those of every settings window ({@link GenericSettingsMenu}).
 *
 * <p>Whatever can be clicked or hovered is a {@link Hit} of the last frame, so drawing and clicking cannot disagree.
 */
public final class TradesmanSettingsScreen extends AbstractContainerScreen<GenericSettingsMenu> {
    private static final int MAX_W = 476, MAX_H = 290, PAD = 8, HEAD_H = 26, RAIL_H = 33, SIDE_W = 192, TAB_H = 22, SHUT_TAB_W = 32, TAB_GAP = 4;
    private static final int STATUS_H = 48, BAR_W = 4, KEY_H = 17, SEARCH_W = 150;
    /** One good on the shelf, and how far two are apart. */
    private static final int CELL = 25, CELL_STEP = 27;
    private static final int LINE_H = 14, PIECE_H = 19, SWITCH_H = 19, STEP_BUTTON = 15, VALUE_W = 25, AUTO_W = 28, TOGGLE_W = 30;
    private static final int TAB_GOOD = 0, TAB_RULES = 1, TAB_LOG = 2;
    private static final int WAITS = 0xFFE0B23C, NEVER = WorkRoomScreen.BAD;
    private static final int HINT = 0xFF777777;

    /**
     * A good as the tradesman deals with it by the settings now. {@code kept}: how many storage holds back; {@code free}: the rest,
     * in whole lots; {@code today}: what of that sells before the price falls under the floor.
     */
    private record Good(SaleItem row, Item item, String name, boolean food, int kept, int free, int today) {
        int waits() { return free - today; }
        /** The line under it on the shelf; 0 for none. */
        int line() { return !row.allowed() ? NEVER : today > 0 ? StorageUi.ACCENT : free > 0 ? WAITS : 0; }
    }

    /** A line of the sales log: a day with its totals, or one sale. */
    private record LogRow(long day, int sales, int emeralds, @Nullable TradesmanLedger.Entry sale) {}

    /** {@code other}: what a right click does. */
    private record Hit(int x, int y, int width, int height, @Nullable Runnable action, @Nullable Runnable other, List<Component> tooltip) {}

    /** Something that scrolls: where it is on screen, how high all of it is, and how far down it is. */
    private static final class Scroll {
        int x, y, width, height, content, at;
        boolean dragging;

        void place(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            at = Mth.clamp(at, 0, max());
        }
        int max() { return Math.max(0, content - height); }
        int barX() { return x + width - BAR_W; }
        boolean over(double mouseX, double mouseY) { return StorageUi.inside(mouseX, mouseY, x, y, width, height); }
        boolean grabbed(double mouseX, double mouseY) {
            dragging = max() > 0 && StorageUi.inside(mouseX, mouseY, barX() - 2, y, BAR_W + 4, height);
            if (dragging) toMouse(mouseY);
            return dragging;
        }
        /** Puts the middle of the thumb at the mouse. */
        void toMouse(double mouseY) {
            int thumb = Math.min(height, Math.max(18, height * height / Math.max(1, content)));
            at = Mth.clamp((int) Math.round((mouseY - y - thumb / 2.0) / Math.max(1, height - thumb) * max()), 0, max());
        }
        void draw(GuiGraphics graphics) {
            if (max() > 0) StorageUi.scrollbar(graphics, barX(), y, height, Math.min(at, max()), max(), height);
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final Scroll shelf = new Scroll(), page = new Scroll();
    private final List<LogRow> log;
    /** Every good, in the menu's order; made anew after each change. */
    private List<Good> goods = List.of();
    @Nullable private ResourceLocation picked;
    private EditBox search;
    private String query = "";
    private int tab, mouseX, mouseY;
    private int hitTop = Integer.MIN_VALUE, hitBottom = Integer.MAX_VALUE;

    public TradesmanSettingsScreen(GenericSettingsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        log = logRows(menu.ledger().entries());
        count();
        Good first = forSale().stream().findFirst().orElse(goods.stream().filter(good -> good.row().listed()).findFirst().orElse(null));
        picked = first == null ? null : first.row().id();
    }

    @Override protected void init() {
        imageWidth = Math.min(MAX_W, width - 16);
        imageHeight = Math.min(MAX_H, height - 16);
        super.init();
        search = new EditBox(font, searchX() + 6, topPos + 8, SEARCH_W - 12, 12, Tr.c("screen.dynamicvillages.trade.search", "Search sale items"));
        search.setBordered(false);
        search.setMaxLength(128);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            shelf.at = 0;
        });
        addRenderableWidget(search);
    }

    // =========================================================================
    // What sells, by the settings now
    // =========================================================================

    private void count() {
        List<Good> all = new ArrayList<>();
        for (SaleItem row : menu.saleItems()) {
            Item item = BuiltInRegistries.ITEM.getOptional(row.id()).orElse(Items.AIR);
            boolean food = VillageItemOwnership.isVillagerFood(new ItemStack(item));
            int kept = TradesmanSalePolicy.keptBack(food, row.keep(), value(TradesmanSettingsSchema.RESERVE_KEEP),
                    value(TradesmanSettingsSchema.FOOD_KEEP_PER_VILLAGER), menu.villagers(), row.stockHeld());
            int lot = lot(item);
            int free = !row.allowed() || !working() || food && !foodSold() ? 0 : Math.max(0, row.count() - kept) / lot * lot;
            // The same way the tradesman does it: half stack by half stack until the price is under the floor.
            int half = Math.max(1, new ItemStack(item).getMaxStackSize() / 2);
            int floorLots = MarketMemory.lotsUntilFloor(row.soldLots(), row.otherPaid(), row.basePrice(),
                    value(TradesmanSettingsSchema.PRICE_FLOOR), menu.tuning());
            int today = Math.min(free, floorLots * half) / lot * lot;
            all.add(new Good(row, item, item.getDescription().getString(), food, kept, free, today));
        }
        goods = all;
    }

    private static int lot(Item item) { return Math.max(1, MerchantPricing.lotSize(item)); }
    private int value(String setting) { return menu.lineFor(setting).intValue(); }
    private boolean working() { return menu.lineFor(TradesmanSettingsSchema.WORK_ENABLED).boolValue(); }
    private boolean foodSold() { return menu.lineFor(TradesmanSettingsSchema.SELL_FOOD_SURPLUS).boolValue(); }

    /** What can be sold today, dearest first, as the tradesman goes about it. */
    private List<Good> forSale() {
        return goods.stream().filter(good -> good.today() > 0).sorted(Comparator.comparingInt((Good good) -> -good.row().livePrice())).toList();
    }

    @Nullable private Good pickedGood() {
        return goods.stream().filter(good -> good.row().id().equals(picked)).findFirst().orElse(null);
    }

    /** Without a search: what is in storage or was set by the player; a search also finds the other goods a merchant could want. */
    private List<Good> shown() {
        String wanted = query.trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) return goods.stream().filter(good -> good.row().listed()).toList();
        return goods.stream().filter(good -> good.name().toLowerCase(Locale.ROOT).contains(wanted)
                || good.row().id().toString().contains(wanted)).toList();
    }

    /** What Auto means for this good: the number on the Behaviour tab. */
    private int autoKeep(Good good) {
        return value(good.food() ? TradesmanSettingsSchema.FOOD_KEEP_PER_VILLAGER : TradesmanSettingsSchema.RESERVE_KEEP);
    }

    private int keep(Good good) {
        return good.row().keep() != TradesmanSalePolicy.AUTO ? TradesmanSalePolicy.clampKeep(good.item(), good.row().keep()) : autoKeep(good);
    }

    // =========================================================================
    // What a click changes
    // =========================================================================

    private void pick(Good good) {
        if (tab != TAB_GOOD || !good.row().id().equals(picked)) page.at = 0;
        picked = good.row().id();
        tab = TAB_GOOD;
    }

    /** The same good as it is now: a second click can come before the next frame, on areas that still know the old one. */
    private Good now(Good good) {
        return goods.stream().filter(each -> each.row().id().equals(good.row().id())).findFirst().orElse(good);
    }

    private void sell(Good good, boolean allowed) {
        if (now(good).row().allowed() == allowed) return;
        menu.setSaleItemClient(good.row().id(), allowed);
        PacketDistributor.sendToServer(new GenericSettingsPayloads.SaleItemUpdate(menu.villagerId(), good.row().id(), allowed));
        count();
    }

    private void keep(Good good, int amount) {
        if (now(good).row().keep() == amount) return;
        menu.setSaleKeepClient(good.row().id(), amount);
        PacketDistributor.sendToServer(new GenericSettingsPayloads.SaleKeepUpdate(menu.villagerId(), good.row().id(), amount));
        count();
    }

    /** One step up or down; from Auto it starts at the Behaviour tab's number. */
    private void stepKeep(Good old, int direction) {
        Good good = now(old);
        int step = hasShiftDown() ? 1 : good.food() ? 4 : 8;
        int next = TradesmanSalePolicy.clampKeep(good.item(), keep(good) + direction * step);
        if (next != keep(good)) keep(good, next);
    }

    private void change(String setting, int direction) {
        for (int section = 0; section < menu.sectionCount(); section++) {
            List<RowLine> lines = menu.linesForSection(section);
            for (int i = 0; i < lines.size(); i++) {
                RowLine line = lines.get(i);
                if (line.isHeader() || !line.row().settingId().equals(setting)) continue;
                if (direction == 0) menu.setBoolClient(section, i, !line.boolValue());
                else menu.setIntClient(section, i, line.intValue() + direction * line.row().stepInt());
                RowLine now = menu.line(section, i);
                if (now.encodeValue().equals(line.encodeValue())) return;
                PacketDistributor.sendToServer(new GenericSettingsPayloads.Update(menu.villagerId(), setting, now.encodeValue()));
                count();
                return;
            }
        }
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    private int sideLeft() { return leftPos + imageWidth - PAD - SIDE_W; }
    private int shelfLeft() { return leftPos + PAD + 2; }
    private int shelfRight() { return sideLeft() - 10; }
    private int top() { return topPos + HEAD_H + RAIL_H; }
    private int shelfBottom() { return topPos + imageHeight - PAD - 2; }
    private int searchX() { return leftPos + imageWidth - PAD - SEARCH_W; }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean dragging = shelf.dragging || page.dragging;
        this.mouseX = dragging ? Integer.MIN_VALUE / 2 : mouseX;
        this.mouseY = dragging ? Integer.MIN_VALUE / 2 : mouseY;
        hits.clear();
        super.render(graphics, mouseX, mouseY, partialTick);
        Hit hit = dragging ? null : hitAt(mouseX, mouseY);
        if (hit != null) SettingsTooltip.render(graphics, font, hit.tooltip(), mouseX, mouseY);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        WorkRoomLook.stallWall(graphics, leftPos, topPos, imageWidth, imageHeight, HEAD_H, true);
        graphics.renderFakeItem(new ItemStack(ModItems.TRADESMAN_TOKEN.get()), leftPos + PAD, topPos + 4);
        String name = Tr.s("screen.dynamicvillages.trade.title", "Tradesman Settings");
        graphics.drawString(font, trim(name, searchX() - leftPos - PAD - 27), leftPos + PAD + 21, topPos + 8, StorageUi.TEXT, false);
        renderSearch(graphics);
        renderSlips(graphics);
        renderShelf(graphics);
        renderPanel(graphics);
    }

    private void renderSearch(GuiGraphics graphics) {
        int x = searchX(), y = topPos + 3;
        graphics.fill(x, y, x + SEARCH_W, y + 18, search.isFocused() ? StorageUi.ACCENT : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + SEARCH_W - 1, y + 17, StorageUi.PANEL_DARK);
        if (query.isEmpty() && !search.isFocused()) {
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.trade.search.short", "Search all goods..."), SEARCH_W - 12), x + 6, y + 5, HINT, false);
        }
        hit(x, y, SEARCH_W, 18, () -> setFocused(search), null,
                query.isEmpty() ? Tr.lines("screen.dynamicvillages.trade.search.desc", "Also finds goods the village has\nnone of yet, to set them up early.") : List.of());
    }

    private void renderSlips(GuiGraphics graphics) {
        List<Good> best = forSale();
        int x = shelfLeft() + 1, y = topPos + HEAD_H + 1;
        for (Good good : best) {
            if (x + WorkRoomLook.SLIP_W > shelfRight()) return;
            List<Component> words = new ArrayList<>();
            words.add(Component.literal(good.name()));
            words.add(Tr.c("screen.dynamicvillages.trade.tip.sells", "Up to %s can be sold today", good.today()).withStyle(ChatFormatting.GREEN));
            words.add(Component.literal(priceNote(good)).withStyle(ChatFormatting.GRAY));
            WorkRoomLook.slip(graphics, font, x, y, new WorkRoomScreen.Slip(new ItemStack(good.item()), shortCount(good.today()), 0, 1, false, List.of(), List.of()),
                    over(x, y, WorkRoomLook.SLIP_W, WorkRoomLook.SLIP_H));
            hit(x, y, WorkRoomLook.SLIP_W, WorkRoomLook.SLIP_H, () -> pick(good), null, words);
            x += WorkRoomLook.SLIP_STEP;
        }
        if (best.isEmpty()) {
            graphics.drawString(font, trim(working() ? Tr.s("screen.dynamicvillages.trade.slips.none", "Nothing to sell now")
                    : Tr.s("screen.dynamicvillages.trade.slips.off", "Nothing is sold while Working is off"), shelfRight() - x), x + 2, y + 11, StorageUi.TEXT, true);
        }
    }

    // ------------------------------------------------------------- the shelf

    private void renderShelf(GuiGraphics graphics) {
        int left = shelfLeft(), right = shelfRight(), top = top(), bottom = shelfBottom();
        graphics.fill(left, top, right, bottom, StorageUi.VIEW);
        WorkRoomLook.frame(graphics, left, top, right, bottom);

        shelf.place(left, top + 2, right - left - 3, bottom - KEY_H - top - 2);
        List<Good> shown = shown();
        if (shown.isEmpty()) {
            boolean searching = !query.isBlank();
            int y = top + (bottom - top) / 2 - 16;
            for (String words : new String[] {
                    searching ? Tr.s("screen.dynamicvillages.trade.no_match", "No matching items") : Tr.s("screen.dynamicvillages.trade.no_items", "No sale items in storage yet"),
                    searching ? Tr.s("screen.dynamicvillages.trade.no_match.desc", "The merchant only buys what villagers make.")
                            : Tr.s("screen.dynamicvillages.trade.no_items.desc", "Search above to set an item up ahead of time.")}) {
                for (FormattedCharSequence line : font.split(Component.literal(words), right - left - 16)) {
                    graphics.drawCenteredString(font, line, (left + right) / 2, y, StorageUi.MUTED);
                    y += 10;
                }
                y += 3;
            }
            shelf.content = 0;
        } else {
            clip(graphics, shelf);
            int start = shelf.y + 4 - shelf.at;
            int end = shelfPart(graphics, Tr.s("screen.dynamicvillages.trade.shelf.goods", "Goods"), "", shown.stream().filter(good -> !good.food()).toList(), start);
            end = shelfPart(graphics, Tr.s("screen.dynamicvillages.trade.shelf.food", "Food"),
                    foodSold() ? "" : Tr.s("screen.dynamicvillages.trade.shelf.food_off", "Selling Spare Food is off"), shown.stream().filter(Good::food).toList(), end);
            unclip(graphics);
            shelf.content = end - start + 4;
            shelf.draw(graphics);
        }
        renderKey(graphics, left + 6, bottom - 13, right - 4);
    }

    /** A heading and the goods under it; returns where the next one starts. */
    private int shelfPart(GuiGraphics graphics, String title, String note, List<Good> part, int y) {
        if (part.isEmpty()) return y;
        int x = shelfLeft() + 7;
        graphics.drawString(font, title, x, y, StorageUi.GOLD, false);
        if (!note.isEmpty()) {
            int noteX = x + font.width(title) + 6;
            graphics.drawString(font, trim(note, shelf.barX() - noteX - 2), noteX, y, StorageUi.MUTED, false);
        }
        y += 12;
        int columns = Math.max(1, (shelf.barX() + 1 - x) / CELL_STEP);
        for (int i = 0; i < part.size(); i++) {
            int cellY = y + i / columns * CELL_STEP;
            if (inSight(cellY, CELL)) cell(graphics, x + i % columns * CELL_STEP, cellY, part.get(i));
        }
        return y + (part.size() + columns - 1) / columns * CELL_STEP + 5;
    }

    private void cell(GuiGraphics graphics, int x, int y, Good good) {
        boolean open = good.row().id().equals(picked), hover = over(x, y, CELL, CELL);
        int right = x + CELL, bottom = y + CELL;
        graphics.fill(x, y, right, bottom, open ? StorageUi.TEXT : hover ? StorageUi.BUTTON_HOVER_BORDER : StorageUi.PANEL_BORDER);
        graphics.fill(x + 1, y + 1, right - 1, bottom - 1, open ? StorageUi.ROW_SELECTED : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        ItemStack stack = new ItemStack(good.item());
        graphics.renderFakeItem(stack, x + 4, y + 3);
        if (good.row().count() > 0) graphics.renderItemDecorations(font, stack, x + 6, y + 4, shortCount(good.row().count()));
        if (!good.row().allowed() || good.row().count() <= 0) WorkRoomLook.fade(graphics, x + 1, y + 1, CELL - 2, CELL - 4, hover);
        if (good.line() != 0) graphics.fill(x + 1, bottom - 3, right - 1, bottom - 1, good.line());
        hit(x, y, CELL, CELL, () -> pick(good), () -> {
            pick(good);
            sell(good, !now(good).row().allowed());
        }, cellWords(good));
    }

    private List<Component> cellWords(Good good) {
        List<Component> words = new ArrayList<>();
        words.add(Component.literal(good.name()));
        words.add(stored(good).withStyle(ChatFormatting.GRAY));
        if (!good.row().allowed()) words.add(Tr.c("screen.dynamicvillages.trade.tip.never", "Never sold").withStyle(ChatFormatting.RED));
        else if (good.today() > 0) words.add(Tr.c("screen.dynamicvillages.trade.tip.sells", "Up to %s can be sold today", good.today()).withStyle(ChatFormatting.GREEN));
        else if (good.free() > 0) words.add(Tr.c("screen.dynamicvillages.trade.row.waiting", "%s wait for a better price.", good.waits()).withStyle(ChatFormatting.YELLOW));
        else if (good.row().count() > 0) words.add(Tr.c("screen.dynamicvillages.trade.tip.kept", "None of it can be sold now").withStyle(ChatFormatting.GRAY));
        words.add((good.row().allowed() ? Tr.c("screen.dynamicvillages.trade.tip.keep_all", "Right click: keep all of it")
                : Tr.c("screen.dynamicvillages.trade.tip.sell", "Right click: sell it again")).withStyle(ChatFormatting.DARK_GRAY));
        return words;
    }

    private static net.minecraft.network.chat.MutableComponent stored(Good good) {
        return good.row().count() > 0 ? Tr.c("screen.dynamicvillages.trade.stored", "%s stored", good.row().count())
                : Tr.c("screen.dynamicvillages.trade.none_stored", "None stored yet");
    }

    private void renderKey(GuiGraphics graphics, int x, int y, int right) {
        x = key(graphics, x, y, right, StorageUi.ACCENT, Tr.s("screen.dynamicvillages.trade.key.sells", "Sells"),
                Tr.lines("screen.dynamicvillages.trade.key.sells.desc", "Some of it can be sold today, if\nthe merchant wants it.\nNo line: nothing is left to sell."));
        x = key(graphics, x, y, right, WAITS, Tr.s("screen.dynamicvillages.trade.key.waits", "Waits"), floorWords());
        key(graphics, x, y, right, NEVER, Tr.s("screen.dynamicvillages.trade.key.never", "Never sold"),
                Tr.lines("screen.dynamicvillages.trade.key.never.desc", "Set to Keep all.\nRight click it to change that."));
    }

    private int key(GuiGraphics graphics, int x, int y, int right, int color, String label, List<Component> words) {
        int width = 12 + font.width(label);
        if (x + width > right) return x;
        graphics.fill(x, y, x + 8, y + 8, color);
        graphics.drawString(font, label, x + 12, y, StorageUi.MUTED, false);
        hit(x, y - 1, width, 10, null, null, words);
        return x + width + 10;
    }

    // ------------------------------------------------------------- the panel

    private void renderPanel(GuiGraphics graphics) {
        int left = sideLeft(), panelTop = top() - 1, bottom = topPos + imageHeight - PAD;
        VillagerScreen.drawPanel(graphics, left, panelTop, SIDE_W, bottom - panelTop, StorageUi.PANEL);
        Item[] icons = {Items.CHEST, Items.COMPASS, Items.EMERALD};
        String[] names = {Tr.s("screen.dynamicvillages.trade.tab.sale_items", "Sale items"), Tr.s("screen.dynamicvillages.settings.tab.behaviour", "Behaviour"),
                Tr.s("screen.dynamicvillages.trade.tab.sales_log", "Sales log")};
        for (int i = 0, x = left, y = topPos + HEAD_H + 5; i < icons.length; i++) {
            int which = i, wide = i == tab ? SIDE_W - (icons.length - 1) * (SHUT_TAB_W + TAB_GAP) : SHUT_TAB_W;
            WorkRoomLook.tab(graphics, font, x, y, wide, TAB_H, new ItemStack(icons[i]), trim(names[i], wide - 30), null, i == tab, over(x, y, wide, TAB_H));
            hit(x, y, wide, TAB_H, () -> open(which), null, i == tab ? List.of() : List.of(Component.literal(names[i])));
            x += wide + TAB_GAP;
        }
        int x = left + 5, width = SIDE_W - 10;
        renderStatus(graphics, x, panelTop + 5, width);

        page.place(x, panelTop + 5 + STATUS_H, width, bottom - 3 - panelTop - 5 - STATUS_H);
        int wide = width - (page.max() > 0 ? BAR_W + 4 : 0), start = page.y - page.at;
        clip(graphics, page);
        int end = switch (tab) {
            case TAB_RULES -> renderRules(graphics, x, start, wide);
            case TAB_LOG -> renderLog(graphics, x, start, wide);
            default -> renderGood(graphics, x, start, wide);
        };
        unclip(graphics);
        page.content = end - start;
        page.draw(graphics);
    }

    private void open(int which) {
        if (tab != which) page.at = 0;
        tab = which;
    }

    /** The same on every tab: whether anything is sold, what came in so far, and how many goods sell. */
    private void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        WorkRoomLook.card(graphics, x, y, width, STATUS_H - 5);
        boolean on = working();
        graphics.drawString(font, trim(on ? Tr.s("screen.dynamicvillages.trade.status.on", "Selling to the merchant")
                : Tr.s("screen.dynamicvillages.trade.status.off", "Not selling: Working is off"), width - 10), x + 5, y + 5, on ? StorageUi.ACCENT : StorageUi.DENIED, false);
        int earned = menu.ledger().totalEmeralds();
        graphics.drawString(font, trim(earned == 1 ? Tr.s("screen.dynamicvillages.trade.status.earned.one", "Earned so far: 1 emerald")
                : Tr.s("screen.dynamicvillages.trade.status.earned", "Earned so far: %s emeralds", earned), width - 10), x + 5, y + 16, StorageUi.MUTED, false);
        int all = (int) goods.stream().filter(good -> good.row().listed()).count(), selling = (int) goods.stream().filter(good -> good.row().listed() && good.today() > 0).count();
        String share = Tr.s("screen.dynamicvillages.trade.status.share", "%1$s of %2$s sell", selling, all);
        graphics.renderFakeItem(new ItemStack(Items.CHEST), x + 4, y + 25);
        graphics.drawString(font, share, x + width - 5 - font.width(share), y + 29, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 25, y + 30, width - 36 - font.width(share), all == 0 ? 0 : selling / (double) all, StorageUi.ACCENT);
        hit(x, y, width, STATUS_H - 5, null, null, Tr.lines("screen.dynamicvillages.trade.status.desc",
                "When the merchant visits, the tradesman\nsells what the village has too much of,\nbest price first. Village goods in the\nstall's barrels are sold too."));
    }

    /** The picked good: sell it or not, how many to keep, and what comes of that. */
    private int renderGood(GuiGraphics graphics, int x, int y, int width) {
        Good good = pickedGood();
        if (good == null) {
            return words(graphics, x + 1, y + 2, width - 2, Tr.s("screen.dynamicvillages.trade.pick", "Click a good on the shelf to set how much of it is sold."), StorageUi.MUTED);
        }
        boolean allowed = good.row().allowed();
        WorkRoomLook.card(graphics, x, y, width, 48);
        WorkRoomLook.slot(graphics, x + 5, y + 5, false, 0);
        graphics.renderFakeItem(new ItemStack(good.item()), x + 6, y + 6);
        graphics.drawString(font, trim(good.name(), width - 34), x + 28, y + 5, StorageUi.TEXT, false);
        graphics.drawString(font, trim(stored(good).getString(), width - 34), x + 28, y + 16, StorageUi.MUTED, false);
        int half = (width - 10) / 2, rest = width - 10 - half;
        choice(graphics, x + 5, y + 28, half, Tr.s("screen.dynamicvillages.trade.choice.sell", "Sell"), allowed, () -> sell(good, true),
                Tr.lines("screen.dynamicvillages.trade.choice.sell.desc", "What is over may be sold\nto the merchant."));
        choice(graphics, x + 5 + half, y + 28, rest, Tr.s("screen.dynamicvillages.trade.choice.keep", "Keep all"), !allowed, () -> sell(good, false),
                Tr.lines("screen.dynamicvillages.trade.choice.keep.desc", "None of it is taken from\nstorage to be sold."));
        y += 51;

        boolean own = good.row().keep() != TradesmanSalePolicy.AUTO;
        int buttons = stepper(graphics, x, y, width - AUTO_W - 3, good.food() ? Tr.s("screen.dynamicvillages.trade.rules.per", "Per villager")
                        : Tr.s("screen.dynamicvillages.trade.bar.keep_at_least", "Keep at least"), keep(good), "", allowed,
                allowed && own ? good.food() && keep(good) < TradesmanSettingsSchema.SAFE_FOOD_PER_VILLAGER ? WAITS : StorageUi.TEXT : StorageUi.MUTED,
                0, TradesmanSalePolicy.clampKeep(good.item(), Integer.MAX_VALUE), direction -> stepKeep(good, direction),
                good.food() ? Tr.lines("screen.dynamicvillages.trade.keep_food.desc", "Keeps this many of it for every villager.\nBelow 16 the village can run short of food.\nShift click: steps of 1.")
                        : Tr.lines("screen.dynamicvillages.trade.keep_items.desc", "Keeps this many in storage,\nonly the rest is sold.\nShift click: steps of 1."));
        int autoX = x + width - AUTO_W - 3;
        WorkRoomLook.band(graphics, buttons, y, x + width - buttons, SWITCH_H, false);
        StorageUi.button(graphics, font, autoX, y + 2, AUTO_W, STEP_BUTTON, trim(Tr.s("screen.dynamicvillages.trade.bar.auto", "Auto"), AUTO_W - 2),
                over(autoX, y + 2, AUTO_W, STEP_BUTTON), allowed && own);
        hit(autoX, y + 2, AUTO_W, STEP_BUTTON, allowed && own ? () -> keep(good, TradesmanSalePolicy.AUTO) : null, null,
                Tr.lines("screen.dynamicvillages.trade.auto.desc", "Auto: %s, the number from the\nBehaviour tab.", autoKeep(good)));
        y += SWITCH_H + 2;

        String why = why(good);
        if (why != null) {
            int from = y;
            y = words(graphics, x + 1, y, width - 2, why, working() ? StorageUi.MUTED : StorageUi.DENIED) + 3;
            if (!working() || good.row().allowed() && good.food() && !foodSold()) {
                hit(x, from, width, y - from, () -> open(TAB_RULES), null,
                        Tr.lines("screen.dynamicvillages.trade.why.off.desc", "None of it is sold until that is\nswitched on, in the Behaviour tab.\nClick to go there."));
            } else if (stockHolds(good)) {
                hit(x, from, width, y - from, null, null, Tr.lines("screen.dynamicvillages.trade.stock.desc",
                        "Held back for your orders, buildings\nthe Builder is to build, the cook and\nthe blacksmith. To see it: a storage\nchest, Manage Chest, Stock."));
            }
        }
        y = line(graphics, x, y, width, StorageUi.ACCENT, Tr.s("screen.dynamicvillages.trade.line.today", "Sells today"), good.today(),
                Tr.lines("screen.dynamicvillages.trade.bar.lots", "Sold in half stacks, here %s\nat a time, and only if the merchant\nwants it that day.", lot(good.item())));
        y = line(graphics, x, y, width, WAITS, Tr.s("screen.dynamicvillages.trade.line.waits", "Waits for a better price"), good.waits(), floorWords());

        int percent = percent(good);
        String price = MerchantPricing.format(good.row().livePrice());
        WorkRoomLook.band(graphics, x, y, width, PIECE_H - 1, over(x, y, width, PIECE_H - 1));
        graphics.renderFakeItem(new ItemStack(Items.EMERALD), x + 2, y + 1);
        graphics.drawString(font, trim(new ItemStack(good.item()).getMaxStackSize() == 1 ? Tr.s("screen.dynamicvillages.trade.line.price.one", "Price for one")
                : Tr.s("screen.dynamicvillages.trade.line.price", "Price for a stack"), width - 34 - font.width(price)), x + 23, y + 5, StorageUi.TEXT, false);
        graphics.drawString(font, price, x + width - 5 - font.width(price), y + 5, percent < 100 ? StorageUi.DENIED : percent > 100 ? StorageUi.ACCENT : StorageUi.TEXT, false);
        hit(x, y, width, PIECE_H - 1, null, null, List.of(Component.literal(priceNote(good))));
        return y + PIECE_H - 1;
    }

    private void choice(GuiGraphics graphics, int x, int y, int width, String label, boolean on, Runnable action, List<Component> words) {
        StorageUi.segment(graphics, font, x, y, width, STEP_BUTTON, trim(label, width - 4), on, over(x, y, width, STEP_BUTTON));
        hit(x, y, width, STEP_BUTTON, action, null, words);
    }

    /** Why nothing of the picked good is sold, or what its number comes to; null when the lines below say it all. */
    @Nullable private String why(Good good) {
        SaleItem row = good.row();
        if (!working()) return Tr.s("screen.dynamicvillages.trade.why.off", "Working is off.");
        if (!row.allowed()) return Tr.s("screen.dynamicvillages.trade.why.keep_all", "All of it stays in storage.");
        if (good.food() && !foodSold()) return Tr.s("screen.dynamicvillages.trade.why.food_off", "Selling Spare Food is off.");
        if (row.count() <= 0) return Tr.s("screen.dynamicvillages.trade.bar.none", "None stored yet. This number applies once some comes in.");
        if (stockHolds(good)) return Tr.s("screen.dynamicvillages.trade.why.stock", "Storage and building orders hold %s of it back.", good.kept());
        if (row.count() > good.kept() && good.free() <= 0) {
            return Tr.s("screen.dynamicvillages.trade.why.lot", "Only %1$s over. It is sold %2$s at a time.", row.count() - good.kept(), lot(good.item()));
        }
        if (good.food()) return Tr.s("screen.dynamicvillages.trade.why.food", "That is %1$s for %2$s villagers.", good.kept(), menu.villagers());
        return good.free() > 0 ? null : Tr.s("screen.dynamicvillages.trade.why.none_over", "The village has no more than it keeps.");
    }

    private static boolean stockHolds(Good good) {
        return good.row().allowed() && good.row().stockHeld() > 0 && good.row().stockHeld() >= good.kept();
    }

    // ------------------------------------------------------------- the settings for all goods

    private int renderRules(GuiGraphics graphics, int x, int y, int width) {
        y = toggle(graphics, x, y, width, TradesmanSettingsSchema.WORK_ENABLED,
                Tr.lines("screen.dynamicvillages.trade.desc.working", "ON: sells village surplus to the\nvisiting merchant.\nOFF: sells nothing."));
        y = toggle(graphics, x, y, width, TradesmanSettingsSchema.SELL_FOOD_SURPLUS,
                Tr.lines("screen.dynamicvillages.trade.desc.food", "ON: food the merchant wants is sold\ntoo, once the village has enough.\nOFF: never sells food."));
        y = heading(graphics, x, y, Tr.s("screen.dynamicvillages.trade.rules.keep", "Always keep"));
        y = number(graphics, x, y, width, TradesmanSettingsSchema.RESERVE_KEEP, Tr.s("screen.dynamicvillages.trade.rules.each", "Of each item"),
                Tr.lines("screen.dynamicvillages.trade.desc.keep_items", "Of each item (not food), storage\nkeeps this many, and only the rest\nis sold. Sale items can set its\nown number for any item."));
        y = number(graphics, x, y, width, TradesmanSettingsSchema.FOOD_KEEP_PER_VILLAGER, Tr.s("screen.dynamicvillages.trade.rules.food", "Food per villager"),
                Tr.lines("screen.dynamicvillages.trade.desc.keep_food", "Of each food, keeps this many for\nevery villager. Only the rest is sold.\nBelow 16 the village can run\nshort of food.\nSale items can set it per food."));
        y = heading(graphics, x, y, Tr.s("screen.dynamicvillages.trade.rules.price", "Price"));
        return number(graphics, x, y, width, TradesmanSettingsSchema.PRICE_FLOOR, Tr.s("screen.dynamicvillages.trade.rules.floor", "Stop selling below"),
                Tr.lines("screen.dynamicvillages.trade.desc.floor", "Every lot sold lowers that good's\nprice. Once it falls below this share\nof normal, the tradesman keeps the\nrest for a later visit. Sell box\ngoods sell at any price."));
    }

    private int heading(GuiGraphics graphics, int x, int y, String label) {
        graphics.drawString(font, label, x + 1, y + 3, StorageUi.GOLD, false);
        return y + 13;
    }

    private int toggle(GuiGraphics graphics, int x, int y, int width, String setting, List<Component> words) {
        RowLine line = menu.lineFor(setting);
        boolean hover = over(x, y, width, SWITCH_H);
        WorkRoomLook.band(graphics, x, y, width, SWITCH_H, hover);
        graphics.drawString(font, trim(line.label(), width - TOGGLE_W - 14), x + 5, y + 6, StorageUi.TEXT, false);
        StorageUi.toggle(graphics, font, x + width - TOGGLE_W - 3, y + 2, TOGGLE_W, STEP_BUTTON, line.boolValue() ? Tr.s("screen.dynamicvillages.kitchen.dish.on", "On")
                : Tr.s("screen.dynamicvillages.kitchen.dish.off", "Off"), line.boolValue(), hover);
        hit(x, y, width, SWITCH_H, () -> change(setting, 0), null, words);
        return y + SWITCH_H + 1;
    }

    private int number(GuiGraphics graphics, int x, int y, int width, String setting, String label, List<Component> words) {
        RowLine line = menu.lineFor(setting);
        stepper(graphics, x, y, width, label, line.intValue(), setting.equals(TradesmanSettingsSchema.PRICE_FLOOR) ? "%" : "", true, line.row().warns(line.intValue()) ? WAITS : StorageUi.TEXT, line.row().minInt(), line.row().maxInt(),
                direction -> change(setting, direction), words);
        return y + SWITCH_H + 1;
    }

    /** A number with a button on either side; a yellow one is allowed but risky. Returns where its buttons end. */
    private int stepper(GuiGraphics graphics, int x, int y, int width, String label, int value, String unit, boolean on, int ink, int least, int most,
                        java.util.function.IntConsumer step, List<Component> words) {
        WorkRoomLook.band(graphics, x, y, width, SWITCH_H, over(x, y, width, SWITCH_H));
        int plusX = x + width - 3 - STEP_BUTTON, valueX = plusX - 1 - VALUE_W, minusX = valueX - 1 - STEP_BUTTON;
        graphics.drawString(font, trim(label, minusX - x - 8), x + 5, y + 6, on ? StorageUi.TEXT : StorageUi.MUTED, false);
        hit(x, y, width, SWITCH_H, null, null, words);
        boolean down = on && value > least, up = on && value < most;
        StorageUi.button(graphics, font, minusX, y + 2, STEP_BUTTON, STEP_BUTTON, "-", over(minusX, y + 2, STEP_BUTTON, STEP_BUTTON), down);
        StorageUi.button(graphics, font, plusX, y + 2, STEP_BUTTON, STEP_BUTTON, "+", over(plusX, y + 2, STEP_BUTTON, STEP_BUTTON), up);
        graphics.fill(valueX, y + 2, valueX + VALUE_W, y + 2 + STEP_BUTTON, StorageUi.PANEL_DARK);
        String text = value + unit;
        graphics.drawString(font, text, valueX + (VALUE_W - font.width(text) + 1) / 2, y + 6, ink, false);
        if (down) hit(minusX, y + 2, STEP_BUTTON, STEP_BUTTON, () -> step.accept(-1), null, words);
        if (up) hit(plusX, y + 2, STEP_BUTTON, STEP_BUTTON, () -> step.accept(1), null, words);
        return x + width;
    }

    // ------------------------------------------------------------- the sales so far

    /** Newest first, each day opened by a line with that day's totals. */
    private static List<LogRow> logRows(List<TradesmanLedger.Entry> sales) {
        Map<Long, int[]> days = new HashMap<>();
        for (TradesmanLedger.Entry sale : sales) {
            int[] totals = days.computeIfAbsent(sale.day(), day -> new int[2]);
            totals[0]++;
            totals[1] += sale.emeralds();
        }
        List<LogRow> rows = new ArrayList<>();
        long last = Long.MIN_VALUE;
        for (TradesmanLedger.Entry sale : sales) {
            if (sale.day() != last) {
                last = sale.day();
                rows.add(new LogRow(last, days.get(last)[0], days.get(last)[1], null));
            }
            rows.add(new LogRow(last, 0, 0, sale));
        }
        return rows;
    }

    private int renderLog(GuiGraphics graphics, int x, int y, int width) {
        if (log.isEmpty()) {
            y = words(graphics, x + 1, y + 2, width - 2, Tr.s("screen.dynamicvillages.trade.log.none", "No sales yet"), StorageUi.TEXT);
            return words(graphics, x + 1, y + 2, width - 2, Tr.s("screen.dynamicvillages.trade.log.none.desc", "The tradesman sells when the merchant visits."), StorageUi.MUTED);
        }
        for (LogRow row : log) {
            if (row.sale() == null) {
                if (inSight(y, 15)) {
                    String day = Tr.s("screen.dynamicvillages.trade.log.day", "Day %s", row.day());
                    String totals = trim(row.sales() == 1 ? Tr.s("screen.dynamicvillages.trade.log.day_one", "1 sale, %s emeralds", row.emeralds())
                            : Tr.s("screen.dynamicvillages.trade.log.day_many", "%1$s sales, %2$s emeralds", row.sales(), row.emeralds()), width - 12 - font.width(day));
                    graphics.drawString(font, day, x + 1, y + 4, StorageUi.GOLD, false);
                    graphics.drawString(font, totals, x + width - 5 - font.width(totals), y + 4, StorageUi.MUTED, false);
                }
                y += 15;
                continue;
            }
            if (inSight(y, PIECE_H)) sale(graphics, x, y, width, row.sale());
            y += PIECE_H;
        }
        return words(graphics, x + 1, y + 3, width - 2, Tr.s("screen.dynamicvillages.trade.log.sold", "Items sold: %s", menu.ledger().totalItems()), StorageUi.MUTED);
    }

    private void sale(GuiGraphics graphics, int x, int y, int width, TradesmanLedger.Entry sale) {
        Item item = BuiltInRegistries.ITEM.getOptional(sale.item()).orElse(Items.AIR);
        String name = item.getDescription().getString(), earned = "+" + sale.emeralds();
        boolean odd = sale.percent() != 100;
        // For a price away from normal, and for what lay in the stall's barrels ("Box 70%").
        String tag = odd ? sale.sellBox() ? Tr.s("screen.dynamicvillages.trade.log.box_percent", "Box %s%%", sale.percent()) : sale.percent() + "%"
                : sale.sellBox() ? Tr.s("screen.dynamicvillages.trade.log.box", "Box") : "";
        WorkRoomLook.band(graphics, x, y, width, PIECE_H - 1, over(x, y, width, PIECE_H - 1));
        graphics.renderFakeItem(new ItemStack(item), x + 2, y + 1);
        graphics.renderFakeItem(new ItemStack(Items.EMERALD), x + width - 19, y + 1);
        int right = x + width - 22 - font.width(earned);
        graphics.drawString(font, earned, right, y + 5, StorageUi.ACCENT, false);
        if (!tag.isEmpty()) {
            right -= font.width(tag) + 7;
            graphics.drawString(font, tag, right, y + 5, sale.percent() < 100 ? StorageUi.DENIED : odd ? StorageUi.ACCENT : StorageUi.GOLD, false);
        }
        graphics.drawString(font, trim(sale.count() + " " + name, right - 5 - x - 23), x + 23, y + 5, StorageUi.TEXT, false);

        List<Component> words = new ArrayList<>();
        words.add(Component.literal(sale.count() + " " + name));
        words.add(Tr.c("screen.dynamicvillages.trade.log.when", "Day %1$s, %2$s", sale.day(), clock(sale.dayTime())).withStyle(ChatFormatting.GRAY));
        if (odd) words.add(Tr.c("screen.dynamicvillages.trade.log.percent", "Sold at %s%% of the normal price", sale.percent()).withStyle(ChatFormatting.GRAY));
        if (sale.sellBox()) words.add(Tr.c("screen.dynamicvillages.trade.log.from_box", "From the stall's barrels").withStyle(ChatFormatting.GRAY));
        hit(x, y, width, PIECE_H - 1, null, null, words);
    }

    // =========================================================================
    // Small parts
    // =========================================================================

    private int line(GuiGraphics graphics, int x, int y, int width, int color, String label, int amount, List<Component> words) {
        WorkRoomLook.band(graphics, x, y, width, LINE_H - 1, over(x, y, width, LINE_H - 1));
        WorkRoomLook.swatch(graphics, x + 5, y + 2, color);
        String value = Integer.toString(amount);
        int ink = amount > 0 ? StorageUi.TEXT : StorageUi.MUTED;
        graphics.drawString(font, trim(label, width - 34 - font.width(value)), x + 23, y + 3, ink, false);
        graphics.drawString(font, value, x + width - 5 - font.width(value), y + 3, ink, false);
        hit(x, y, width, LINE_H - 1, null, null, words);
        return y + LINE_H;
    }

    /** Wrapped text; returns where it ends. */
    private int words(GuiGraphics graphics, int x, int y, int width, String text, int ink) {
        for (FormattedCharSequence line : font.split(Component.literal(text), width)) {
            graphics.drawString(font, line, x, y, ink, false);
            y += 10;
        }
        return y;
    }

    private static List<Component> floorWords() {
        return Tr.lines("screen.dynamicvillages.trade.bar.lots.floor", "Each lot sold lowers the price.\nUnder the Stop selling floor on\nthe Behaviour tab, the rest waits.");
    }

    private static int percent(Good good) {
        return good.row().basePrice() <= 0 ? 100 : Math.round(good.row().livePrice() / (float) good.row().basePrice());
    }

    /** Today's price and its share of normal; {@code livePrice} is in cents. */
    private static String priceNote(Good good) {
        String price = MerchantPricing.format(good.row().livePrice());
        int percent = percent(good);
        return percent == 100 ? Tr.s("screen.dynamicvillages.trade.price", "Today %s a stack.", price)
                : Tr.s("screen.dynamicvillages.trade.price_changed", "Today %1$s a stack (%2$s%% of normal).", price, percent);
    }

    /** Fits the corner of an item: 940, 3.8k, 12k. */
    private static String shortCount(int count) {
        if (count < 1000) return Integer.toString(count);
        int hundreds = count / 100;
        return hundreds < 100 && hundreds % 10 != 0 ? hundreds / 10 + "." + hundreds % 10 + "k" : count / 1000 + "k";
    }

    /** The world clock as hours and minutes; day time 0 is 06:00. */
    private static String clock(long dayTime) {
        long ticks = Math.floorMod(dayTime, 24_000L);
        return String.format(Locale.ROOT, "%02d:%02d", (ticks / 1000 + 6) % 24, (ticks % 1000) * 60 / 1000);
    }

    private String trim(String text, int width) { return StorageUi.trim(font, text, width); }

    /** From here on only what lies inside {@code part} is drawn, clicked and hovered. */
    private void clip(GuiGraphics graphics, Scroll part) {
        graphics.enableScissor(part.x, part.y, part.x + part.width, part.y + part.height);
        hitTop = part.y;
        hitBottom = part.y + part.height;
    }

    private void unclip(GuiGraphics graphics) {
        graphics.disableScissor();
        hitTop = Integer.MIN_VALUE;
        hitBottom = Integer.MAX_VALUE;
    }

    private boolean inSight(int y, int height) { return y < hitBottom && y + height > hitTop; }

    private boolean over(int x, int y, int width, int height) {
        return mouseY >= hitTop && mouseY < hitBottom && StorageUi.inside(mouseX, mouseY, x, y, width, height);
    }

    private void hit(int x, int y, int width, int height, @Nullable Runnable action, @Nullable Runnable other, List<Component> tooltip) {
        int top = Math.max(y, hitTop), bottom = Math.min(y + height, hitBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, other, tooltip));
    }

    // =========================================================================
    // Mouse and keys
    // =========================================================================

    /** The topmost area under the mouse. */
    @Nullable private Hit hitAt(double mouseX, double mouseY) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (StorageUi.inside(mouseX, mouseY, hit.x(), hit.y(), hit.width(), hit.height())) return hit;
        }
        return null;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // The box itself first, so that a click puts its cursor where it belongs.
        if (search.isMouseOver(mouseX, mouseY)) return super.mouseClicked(mouseX, mouseY, button);
        setFocused(null);
        if (button == 0 && (shelf.grabbed(mouseX, mouseY) || page.grabbed(mouseX, mouseY))) return true;
        Hit hit = button == 0 || button == 1 ? hitAt(mouseX, mouseY) : null;
        Runnable action = hit == null ? null : button == 0 ? hit.action() : hit.other();
        if (action != null) {
            action.run();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        for (Scroll part : List.of(shelf, page)) {
            if (!part.dragging) continue;
            part.toMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) shelf.dragging = page.dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        for (Scroll part : List.of(shelf, page)) {
            if (part.max() <= 0 || !part.over(mouseX, mouseY)) continue;
            int step = part == shelf ? CELL_STEP : PIECE_H;
            part.at = Mth.clamp(part.at + (scrollY < 0 ? step : -step), 0, part.max());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** While the search is typed in, E and the number keys are letters. */
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            search.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
