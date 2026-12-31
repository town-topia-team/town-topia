package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.StorageRoomPayloads;
import com.alex.test.network.StorageRoomPayloads.OverviewRow;
import com.alex.test.network.StorageRoomPayloads.OverviewStatus;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.village.building.StorageLimits;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The storage window's Items tab: what lies in this room, in all storage rooms or in the village's other chests, and
 * how many of an item the village keeps at most. The item picked here lights up the chests that hold it.
 */
final class StoreroomItems {
    /** Which counts the shelf shows. */
    static final int ROOM = 0, ALL = 1, OTHER = 2;
    private static final int REFRESH_TICKS = 40, SAID_TICKS = 60, HEAD_H = 20, VIEW_W = 70, CHOICE_H = 14, COLUMNS = 9, STEP = 20;
    private static final int OVER = 0xFFC0504D, OWNED = 0xFF7FB2E5;

    private final StoreroomScreen screen;
    private final StorageRoomMenu menu;
    private int view = ROOM;
    private boolean choosing;
    @Nullable private Item picked;
    private EditBox search, limit;
    private String query = "", number = "";
    /** Ticks since the last ask for counts. */
    private int asked;
    /** "Limit saved" after Set and the like, and for how long still. */
    private String said = "";
    private int saidFor;
    private final Map<Item, String> names = new HashMap<>();

    StoreroomItems(StoreroomScreen screen, StorageRoomMenu menu) {
        this.screen = screen;
        this.menu = menu;
    }

    EditBox makeSearch(Font font) {
        search = new EditBox(font, 0, 0, 100, 16, Tr.c("screen.dynamicvillages.storage.search_items", "Search items"));
        search.setHint(Tr.c("screen.dynamicvillages.storage.search_items.hint", "Search items..."));
        search.setMaxLength(64);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            screen.scrollTo(0);
        });
        search.visible = false;
        return search;
    }

    EditBox makeLimit(Font font) {
        limit = new EditBox(font, 0, 0, 38, 14, Tr.c("screen.dynamicvillages.storage.overview.keep_at_most", "Keep at most"));
        limit.setFilter(value -> value.matches("\\d{0,5}"));
        limit.setMaxLength(5);
        limit.setValue(number);
        limit.setResponder(value -> number = value);
        limit.visible = false;
        return limit;
    }

    boolean isLimit(@Nullable Object box) { return box != null && box == limit; }
    @Nullable Item picked() { return picked; }

    // =========================================================================
    // Counts
    // =========================================================================

    /** Asks the server for fresh counts. */
    void refresh() {
        asked = 0;
        PacketDistributor.sendToServer(new StorageRoomPayloads.OverviewRequest(menu.frameId()));
    }

    void tick(boolean shown) {
        if (saidFor > 0) saidFor--;
        if (++asked >= REFRESH_TICKS && shown) refresh();
    }

    private boolean mayChange() { return menu.rights().mayChange(); }
    private static Item item(ResourceLocation id) { return BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR); }
    private String name(Item item) { return names.computeIfAbsent(item, key -> key.getDescription().getString()); }

    @Nullable private OverviewRow row(@Nullable Item item) {
        if (item == null) return null;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        for (OverviewRow row : menu.overview().rows()) if (row.item().equals(id)) return row;
        return null;
    }

    /** What the village may use of it in the place shown, and what is a player's own there. */
    private int count(OverviewRow row) { return view == ROOM ? row.room() : view == OTHER ? row.other() : row.village(); }
    private int owned(OverviewRow row) { return view == ROOM ? row.playerRoom() : view == OTHER ? row.otherPlayer() : row.player(); }
    private static boolean over(@Nullable OverviewRow row) { return row != null && row.limit() >= 0 && row.village() > row.limit(); }

    /** The most first, then a player's own, then by name. A limited item stays on the shelf when it has run out. */
    private List<OverviewRow> shown() {
        String sought = query.trim().toLowerCase(Locale.ROOT);
        List<OverviewRow> rows = new ArrayList<>();
        for (OverviewRow row : menu.overview().rows()) {
            Item item = item(row.item());
            if (item == Items.AIR) continue;
            // Limits are for the storage rooms: the other chests show only what they hold.
            if (count(row) <= 0 && owned(row) <= 0 && (view == OTHER || row.limit() < 0)) continue;
            if (!sought.isEmpty() && !name(item).toLowerCase(Locale.ROOT).contains(sought) && !row.item().toString().contains(sought)) continue;
            rows.add(row);
        }
        rows.sort(Comparator.comparingInt((OverviewRow row) -> -count(row)).thenComparingInt(row -> -owned(row))
                .thenComparing(row -> name(item(row.item()))));
        return rows;
    }

    /** "12,345". */
    static String exact(int value) { return String.format(Locale.ROOT, "%,d", value); }

    /** As drawn on an item: 999, 1.2k, 12k, 1.2M. */
    static String brief(int value) {
        if (value < 1000) return Integer.toString(value);
        if (value < 10_000) return value / 1000 + "." + value / 100 % 10 + "k";
        if (value < 1_000_000) return value / 1000 + "k";
        return value / 1_000_000 + "." + value / 100_000 % 10 + "M";
    }

    // =========================================================================
    // Changes: the same messages as ever
    // =========================================================================

    private void pick(Item item) {
        // Clicked again: nothing is picked, and the room looks as always.
        if (item == picked) {
            picked = null;
            return;
        }
        picked = item;
        saidFor = 0;
        OverviewRow row = row(item);
        int village = row == null ? 0 : row.village(), now = row == null ? -1 : row.limit();
        // Start from the limit, or from what is stored now in whole stacks. Less than a stack stored: empty, not 0,
        // for a limit of 0 means keep none.
        int start = now >= 0 ? now : Math.min(StorageLimits.MAX_LIMIT, village / 64 * 64);
        limit.setValue(now < 0 && start == 0 ? "" : Integer.toString(start));
        screen.askSoon();
    }

    /** Only changes the number; it counts after Set. */
    private void step(int stacks) {
        int stack = picked == null ? 64 : Math.max(1, picked.getDefaultMaxStackSize());
        limit.setValue(Integer.toString(Mth.clamp(typed() + stacks * stack * (Screen.hasShiftDown() ? 10 : 1), 0, StorageLimits.MAX_LIMIT)));
    }

    private int typed() { return number.isEmpty() ? 0 : Integer.parseInt(number); }

    void applyLimit() {
        if (picked == null || number.isEmpty() || !mayChange()) return;
        send(Mth.clamp(typed(), 0, StorageLimits.MAX_LIMIT));
    }

    private void send(int value) {
        if (picked == null) return;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(picked);
        menu.setLimitLocally(id, value);
        PacketDistributor.sendToServer(new StorageRoomPayloads.SetLimit(menu.frameId(), id, value));
        // Counts asked for before this may still come with the old limit: ask again in a second, past the server's gap.
        asked = REFRESH_TICKS - 20;
        said = value < 0 ? Tr.s("screen.dynamicvillages.storage.overview.removed", "Limit removed") : Tr.s("screen.dynamicvillages.storage.overview.saved", "Limit saved");
        saidFor = SAID_TICKS;
    }

    // =========================================================================
    // The card: how full
    // =========================================================================

    void renderStatus(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Font font = screen.font();
        OverviewStatus status = menu.overview();
        graphics.renderFakeItem(new ItemStack(ModItems.STORAGE_ROOM.get()), x - 1, y + 1);
        String title = Tr.s("screen.dynamicvillages.storage.overview.this_room", "This room");
        if (!menu.hasOverview()) {
            graphics.drawString(font, title, x + 21, y, StorageUi.TEXT, false);
            graphics.drawString(font, Tr.s("screen.dynamicvillages.storage.overview.counting", "Counting..."), x + 21, y + 11, StorageUi.MUTED, false);
            return;
        }
        boolean choice = status.rooms() > 1;
        String main = status.isMain() ? Tr.s("screen.dynamicvillages.storage.overview.main.is", "Main room") : Tr.s("screen.dynamicvillages.storage.overview.main.make", "Make main");
        int mainW = choice ? Math.min(80, font.width(main) + 8) : 0, mainX = x + width - mainW;
        graphics.drawString(font, screen.trim(title, width - 25 - mainW), x + 21, y, StorageUi.TEXT, false);
        graphics.drawString(font, screen.trim(Tr.s("screen.dynamicvillages.storage.slots_free", "%s slots free", exact(Math.max(0, status.roomSlots() - status.roomUsed()))), width - 25 - mainW),
                x + 21, y + 11, StorageUi.MUTED, false);
        screen.renderFull(graphics, status.roomUsed(), status.roomSlots(), x, y + 27, width);
        List<Component> words = new ArrayList<>();
        meter(words, Tr.c("screen.dynamicvillages.storage.overview.this_room", "This room"), status.roomUsed(), status.roomSlots());
        meter(words, status.rooms() == 1 ? Tr.c("screen.dynamicvillages.storage.overview.all_one", "All storage (1 room)")
                : Tr.c("screen.dynamicvillages.storage.overview.all_rooms", "All storage (%s rooms)", status.rooms()), status.villageUsed(), status.villageSlots());
        screen.hit(x - 5, y - 5, width + 10, 45, null, words, List.of());
        if (!choice) return;
        StorageUi.button(graphics, font, mainX, y - 1, mainW, 14, screen.trim(main, mainW - 4), StorageUi.inside(mouseX, mouseY, mainX, y - 1, mainW, 14), mayChange());
        screen.hit(mainX, y - 1, mainW, 14, mayChange() ? this::chooseMain : null, mainWords(), List.of());
    }

    private static void meter(List<Component> words, Component place, int used, int slots) {
        words.add(place);
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.meter.used", "%1$s of %2$s slots used", exact(used), exact(slots))));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.meter.free", "%s slots free", exact(Math.max(0, slots - used)))));
    }

    private void chooseMain() {
        PacketDistributor.sendToServer(new StorageRoomPayloads.SetMainRoom(menu.frameId(), menu.overview().main() != OverviewStatus.CHOSEN));
        asked = REFRESH_TICKS - 20;
    }

    private List<Component> mainWords() {
        int main = menu.overview().main();
        boolean here = menu.overview().isMain();
        List<Component> words = new ArrayList<>();
        words.add(here ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.is", "The main storage room")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.not", "Not the main storage room"));
        words.add(StoreroomScreen.grey(here ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.what", "Copper golems carry goods here from storage rooms that are over half full.")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.what_not", "When this room is over half full, copper golems carry goods from here to the main room.")));
        words.add(StoreroomScreen.grey(main == OverviewStatus.CHOSEN ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.chosen", "You chose this room.")
                : main == OverviewStatus.OTHER_CHOSEN ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.other", "Another room was chosen.")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.biggest", "Until you choose one, it is the room with the most chest space.")));
        if (mayChange()) words.add((main == OverviewStatus.CHOSEN ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.undo", "Click to let the village decide again")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.choose", "Click to choose this room")).withStyle(ChatFormatting.DARK_GRAY));
        return words;
    }

    // =========================================================================
    // Search, and which place
    // =========================================================================

    int headHeight() { return HEAD_H; }

    private static String viewName(int view) {
        return view == ROOM ? Tr.s("screen.dynamicvillages.storage.overview.show_room", "This room")
                : view == ALL ? Tr.s("screen.dynamicvillages.storage.overview.show_all", "All rooms")
                : Tr.s("screen.dynamicvillages.storage.overview.show_other", "Other");
    }

    private static List<Component> viewWords(int view) {
        List<Component> words = new ArrayList<>();
        if (view == OTHER) {
            words.add(Tr.c("screen.dynamicvillages.storage.overview.other.title", "Other chests"));
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.other.where", "Market stall barrels and the tavern's guest chest.")));
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.other.limits", "Limits do not count here.")));
        } else {
            words.add(Component.literal(viewName(view)));
        }
        words.add(Tr.c("screen.dynamicvillages.storage.overview.player_note", "Blue: a player's own items. The village leaves them.").withStyle(ChatFormatting.BLUE));
        return words;
    }

    void renderHead(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        StoreroomScreen.place(search, x, y + 1, width - VIEW_W - 3);
        int bx = x + width - VIEW_W;
        StorageUi.button(graphics, screen.font(), bx, y + 1, VIEW_W, 16, "", choosing || StorageUi.inside(mouseX, mouseY, bx, y + 1, VIEW_W, 16), true);
        graphics.drawString(screen.font(), screen.trim(viewName(view), VIEW_W - 17), bx + 5, y + 5, StorageUi.TEXT, false);
        for (int i = 0; i < 3; i++) graphics.fill(bx + VIEW_W - 11 + i, y + 7 + i, bx + VIEW_W - 6 - i, y + 8 + i, StorageUi.MUTED);
        screen.hit(bx, y + 1, VIEW_W, 16, () -> choosing = true, choosing ? List.of() : viewWords(view), List.of());
    }

    boolean isChoosing() { return choosing; }
    void shutChoice() { choosing = false; }

    /** The places to choose from, hanging over the shelf. */
    private void renderChoice(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        // Items are drawn at 150 and up, their counts at 200.
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 260);
        graphics.fill(x, y, x + width, y + 3 * CHOICE_H + 2, StorageUi.BUTTON_HOVER_BORDER);
        for (int i = 0; i < 3; i++) {
            int at = i, cy = y + 1 + i * CHOICE_H;
            boolean hover = StorageUi.inside(mouseX, mouseY, x, cy, width, CHOICE_H);
            graphics.fill(x + 1, cy, x + width - 1, cy + CHOICE_H, view == i ? StorageUi.ROW_SELECTED : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
            graphics.drawString(screen.font(), screen.trim(viewName(i), width - 8), x + 5, cy + 3, StorageUi.TEXT, false);
            screen.hit(x, cy, width, CHOICE_H, () -> {
                view = at;
                // A limit is for the storage rooms.
                if (at == OTHER) picked = null;
                screen.scrollTo(0);
            }, viewWords(i), List.of());
        }
        graphics.pose().popPose();
    }

    // =========================================================================
    // The shelf
    // =========================================================================

    int renderPage(GuiGraphics graphics, int x, int y, int width, int bandTop, int right, int mouseX, int mouseY) {
        int end = renderShelf(graphics, x, y, width, mouseX, mouseY);
        if (choosing) renderChoice(graphics, right - VIEW_W, bandTop, VIEW_W, mouseX, mouseY);
        return end;
    }

    private int renderShelf(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        if (!menu.hasOverview()) return screen.drawNote(graphics, Tr.s("screen.dynamicvillages.storage.overview.counting", "Counting..."), x + 1, y + 3, width, StorageUi.MUTED);
        List<OverviewRow> rows = shown();
        if (rows.isEmpty()) {
            return screen.drawNote(graphics, !query.isBlank() ? Tr.s("screen.dynamicvillages.storage.no_item_matches", "No item matches")
                    : view == ROOM ? Tr.s("screen.dynamicvillages.storage.overview.room_empty", "This room is empty")
                    : view == OTHER ? Tr.s("screen.dynamicvillages.storage.overview.other_empty", "Nothing in the other chests")
                    : Tr.s("screen.dynamicvillages.storage.empty", "Storage is empty"), x + 1, y + 3, width, StorageUi.MUTED);
        }
        int columns = Math.min(COLUMNS, (width + STEP - WorkRoomLook.SLOT) / STEP);
        for (int i = 0; i < rows.size(); i++) {
            int cx = x + i % columns * STEP + 1, cy = y + i / columns * STEP + 1;
            if (!screen.inSight(cy - 1, STEP)) continue;
            OverviewRow row = rows.get(i);
            Item item = item(row.item());
            boolean limits = view != OTHER, hover = !choosing && StorageUi.inside(mouseX, mouseY, cx, cy, WorkRoomLook.SLOT, WorkRoomLook.SLOT);
            WorkRoomLook.slot(graphics, cx, cy, hover, item == picked ? StorageUi.ACCENT : limits && over(row) ? OVER : 0);
            if (item == picked) graphics.fill(cx + 1, cy + 1, cx + WorkRoomLook.SLOT - 1, cy + WorkRoomLook.SLOT - 1, StorageUi.ROW_SELECTED);
            graphics.renderFakeItem(new ItemStack(item), cx + 1, cy + 1);
            int usable = count(row), owned = owned(row);
            boolean onlyOwned = usable == 0 && owned > 0;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            // Gold corner: a limit that holds. Blue corner: some here are a player's own.
            if (limits && row.limit() >= 0 && !over(row)) graphics.fill(cx + 1, cy + 1, cx + 4, cy + 4, StorageUi.GOLD);
            if (owned > 0) graphics.fill(cx + 14, cy + 1, cx + 17, cy + 4, OWNED);
            String many = brief(onlyOwned ? owned : usable);
            // Six digits' worth is wider than a slot: smaller, or it runs into the next item.
            float scale = Math.min(1.0F, 19.0F / screen.font().width(many));
            graphics.pose().translate(cx + 19, cy + 18, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.drawString(screen.font(), many, -screen.font().width(many), -8, onlyOwned ? OWNED : limits && over(row) ? 0xFFFF8A80 : 0xFFFFFFFF, true);
            graphics.pose().popPose();
            screen.hit(cx, cy, STEP, STEP, limits ? () -> pick(item) : null, words(item, row), List.of());
        }
        return y + (rows.size() + columns - 1) / columns * STEP + 1;
    }

    private List<Component> words(Item item, OverviewRow row) {
        List<Component> words = new ArrayList<>(List.of(Component.literal(name(item))));
        if (view == OTHER) words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.tip.other", "In other chests: %s", exact(row.other()))));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.tip.village", "In all storage: %s", exact(row.village()))));
        if (view != OTHER) words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.tip.room", "In this room: %s", exact(row.room()))));
        if (owned(row) > 0) words.add(Tr.c("screen.dynamicvillages.storage.overview.tip.player", "A player's own: %s", exact(owned(row))).withStyle(ChatFormatting.BLUE));
        if (view == OTHER) return words;
        if (over(row)) {
            words.add(Tr.c("screen.dynamicvillages.storage.overview.tip.over", "Keep at most %1$s: %2$s over", exact(row.limit()), exact(row.village() - row.limit())).withStyle(ChatFormatting.RED));
            words.add(StoreroomScreen.grey(menu.overview().bins() > 0 ? Tr.c("screen.dynamicvillages.storage.overview.tip.goes", "The extra goes to a Discard bin at dawn")
                    : Tr.c("screen.dynamicvillages.storage.overview.tip.no_bin2", "Place a Discard Bin in a storage room to clear out the extra")));
        } else if (row.limit() >= 0) {
            words.add(Tr.c("screen.dynamicvillages.storage.overview.tip.limit", "Keep at most %s", exact(row.limit())).withStyle(ChatFormatting.GOLD));
        }
        if (item != picked) words.add((mayChange() && row.limit() < 0 ? Tr.c("screen.dynamicvillages.storage.items.click.limit", "Click to see its chests or set a limit")
                : Tr.c("screen.dynamicvillages.storage.items.click", "Click to see its chests")).withStyle(ChatFormatting.DARK_GRAY));
        return words;
    }

    // =========================================================================
    // The bar below: the picked item's limit, or the bins
    // =========================================================================

    int footHeight() { return menu.hasOverview() ? 35 : 0; }

    void renderFoot(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        graphics.fill(x, y + 1, x + width, y + 2, StorageUi.PANEL_BORDER);
        y += 5;
        if (picked == null) renderBins(graphics, x, y, width);
        else renderPicked(graphics, picked, x, y, width, mouseX, mouseY);
    }

    private void renderPicked(GuiGraphics graphics, Item item, int x, int y, int width, int mouseX, int mouseY) {
        Font font = screen.font();
        OverviewRow row = row(item);
        Map<BlockPos, Integer> holders = menu.holders(item);
        int chests = holders == null ? 0 : (int) holders.keySet().stream().filter(pos -> !screen.isBin(pos)).count();
        int many = row == null ? 0 : view == ALL ? row.village() : row.room();
        String where = saidFor > 0 ? said : holders == null ? Tr.s("screen.dynamicvillages.storage.items.many", "%s stored", exact(many))
                : chests == 1 ? Tr.s("screen.dynamicvillages.storage.items.in_one", "%s, 1 chest here", exact(many))
                : Tr.s("screen.dynamicvillages.storage.items.in_chests", "%1$s, %2$s chests here", exact(many), chests);
        int whereW = Math.min(font.width(where), width - 50);
        graphics.drawString(font, screen.trim(where, whereW), x + width - whereW - 1, y, saidFor > 0 ? StorageUi.ACCENT : StorageUi.MUTED, false);
        graphics.drawString(font, screen.trim(name(item), width - whereW - 8), x + 1, y, StorageUi.TEXT, false);
        screen.hit(x, y - 2, width, 12, null, row == null ? List.of(Component.literal(name(item))) : words(item, row), List.of());

        y += 12;
        boolean set = row != null && row.limit() >= 0, change = mayChange();
        int color = over(row) ? OVER : set ? StorageUi.GOLD : StorageUi.MUTED;
        if (!change) {
            String line = !set ? Tr.s("screen.dynamicvillages.storage.overview.no_limit", "No limit")
                    : over(row) ? Tr.s("screen.dynamicvillages.storage.overview.over_by", "Limit %1$s, %2$s over", exact(row.limit()), exact(row.village() - row.limit()))
                    : Tr.s("screen.dynamicvillages.storage.overview.limit_is", "Limit %s", exact(row.limit()));
            graphics.drawString(font, screen.trim(line, width - 2), x + 1, y + 4, color, false);
            List<Component> words = new ArrayList<>(limitWords(item, row));
            words.add(Tr.c("screen.dynamicvillages.storage.claim_look_only", "Look only: %s has not let you change these chests.", menu.rights().ownerName()).withStyle(ChatFormatting.GOLD));
            screen.hit(x, y, width, 15, null, words, List.of());
            return;
        }
        // From the right: x, Set, +, number, -; the words get what is left.
        int at = x + width - 14;
        button(graphics, "x", at, y, 14, set, () -> send(-1), set ? List.of(Tr.c("screen.dynamicvillages.storage.items.no_limit", "Remove the limit")) : List.of(), mouseX, mouseY);
        String word = Tr.s("screen.dynamicvillages.storage.overview.set", "Set");
        int setW = Mth.clamp(font.width(word) + 8, 24, 44);
        at -= setW + 2;
        button(graphics, screen.trim(word, setW - 4), at, y, setW, !number.isEmpty(), this::applyLimit, limitWords(item, row), mouseX, mouseY);
        at -= 14 + 2;
        button(graphics, "+", at, y, 14, true, () -> step(1), stepWords(true), mouseX, mouseY);
        at -= 38 + 1;
        StoreroomScreen.place(limit, at, y, 38);
        screen.hit(at, y, 38, 14, null, limitWords(item, row), List.of());
        at -= 14 + 1;
        button(graphics, "-", at, y, 14, typed() > 0, () -> step(-1), stepWords(false), mouseX, mouseY);
        graphics.drawString(font, screen.trim(Tr.s("screen.dynamicvillages.storage.overview.keep_at_most", "Keep at most"), at - x - 4), x + 1, y + 3, color, false);
        screen.hit(x, y, at - x - 2, 14, null, limitWords(item, row), List.of());
    }

    private void button(GuiGraphics graphics, String label, int x, int y, int width, boolean live, Runnable action, List<Component> words, int mouseX, int mouseY) {
        StorageUi.button(graphics, screen.font(), x, y, width, 14, label, StorageUi.inside(mouseX, mouseY, x, y, width, 14), live);
        screen.hit(x, y, width, 14, live ? action : null, words, List.of());
    }

    private static List<Component> stepWords(boolean more) {
        List<Component> lines = more ? Tr.lines("screen.dynamicvillages.storage.items.more", "One stack more\nShift: ten stacks\nIt counts after Set.")
                : Tr.lines("screen.dynamicvillages.storage.items.less", "One stack less\nShift: ten stacks\nIt counts after Set.");
        List<Component> words = new ArrayList<>();
        for (Component line : lines) words.add(words.isEmpty() ? line : StoreroomScreen.grey(line.copy()));
        return words;
    }

    /** What a limit does, said for this item. */
    private List<Component> limitWords(Item item, @Nullable OverviewRow row) {
        List<Component> words = new ArrayList<>();
        words.add(row == null || row.limit() < 0 ? Tr.c("screen.dynamicvillages.storage.overview.no_limit", "No limit")
                : over(row) ? Tr.c("screen.dynamicvillages.storage.overview.over_by", "Limit %1$s, %2$s over", exact(row.limit()), exact(row.village() - row.limit()))
                : Tr.c("screen.dynamicvillages.storage.overview.limit_is", "Limit %s", exact(row.limit())));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.help.1", "The village keeps at most this many %s in all its storage rooms.", name(item))));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.help.2", "Each dawn, the extra goes into a Discard bin.")));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.help.3", "The next dawn the bin is emptied, so you have a day to take it back.")));
        words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.items.kept", "Orders and your own items are never touched.")));
        if (mayChange() && !number.isEmpty() && typed() == 0) words.add(Tr.c("screen.dynamicvillages.storage.items.zero", "0 keeps none of it.").withStyle(ChatFormatting.RED));
        if (menu.overview().bins() == 0) words.add(Tr.c("screen.dynamicvillages.storage.overview.help.no_bin2",
                "No Discard Bin yet, so nothing is thrown away. Craft one and place it in a storage room.").withStyle(ChatFormatting.GOLD));
        return words;
    }

    /** What waits in the bins, or how to get one. */
    private void renderBins(GuiGraphics graphics, int x, int y, int width) {
        Font font = screen.font();
        OverviewStatus status = menu.overview();
        List<Component> words = new ArrayList<>();
        if (status.bins() > 0) {
            graphics.renderFakeItem(new ItemStack(ModItems.DISCARD_BIN.get()), x + 1, y + 4);
            String bins = Tr.s("screen.dynamicvillages.storage.overview.bins", "Discard bins: %s items", exact(status.binItems()));
            String when = Tr.s("screen.dynamicvillages.storage.overview.bins_when", "Thrown away at dawn");
            graphics.drawString(font, screen.trim(bins, width - 24), x + 23, y + 3, StorageUi.TEXT, false);
            graphics.drawString(font, screen.trim(when, width - 24), x + 23, y + 14, StorageUi.MUTED, false);
            words.add(Component.literal(bins));
            words.add(StoreroomScreen.grey(Component.literal(when)));
        } else {
            words.add(Tr.c("screen.dynamicvillages.storage.overview.no_bin_title", "No Discard Bin yet"));
            words.add(StoreroomScreen.grey(Tr.c("screen.dynamicvillages.storage.overview.bin_help", "Nothing is thrown away until one is placed in a storage room. Craft it from a barrel and a lava bucket.")));
            int slots = mayChange() ? x + width - 3 * WorkRoomLook.SLOT - 2 * 14 : x + width;
            screen.drawNote(graphics, Tr.s("screen.dynamicvillages.storage.overview.no_bin_title", "No Discard Bin yet"), x + 1, y + 3, slots - x - 6, StorageUi.MUTED);
            if (mayChange()) {
                screen.hit(x, y, slots - x, 28, null, words, List.of());
                recipe(graphics, slots, y + 4);
                return;
            }
            words.remove(1);
        }
        if (view != OTHER) words.add((mayChange() ? Tr.c("screen.dynamicvillages.storage.items.hint", "Click an item to see its chests and give it a limit.")
                : Tr.c("screen.dynamicvillages.storage.items.hint_look", "Click an item to see its chests.")).withStyle(ChatFormatting.DARK_GRAY));
        screen.hit(x, y, width, 28, null, words, List.of());
    }

    /** Barrel + lava bucket = Discard Bin. */
    private void recipe(GuiGraphics graphics, int x, int y) {
        Item[] items = {Items.BARREL, Items.LAVA_BUCKET, ModItems.DISCARD_BIN.get()};
        for (int i = 0; i < items.length; i++, x += WorkRoomLook.SLOT + 14) {
            WorkRoomLook.slot(graphics, x, y, false, 0);
            graphics.renderFakeItem(new ItemStack(items[i]), x + 1, y + 1);
            screen.hit(x, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, List.of(items[i].getDescription()), List.of());
            if (i < 2) graphics.drawString(screen.font(), i == 0 ? "+" : "=", x + WorkRoomLook.SLOT + 5, y + 5, StorageUi.MUTED, false);
        }
    }
}
