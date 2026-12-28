package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.StorageRoomPayloads;
import com.alex.test.network.StorageRoomPayloads.OverviewRow;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.village.building.StorageLimits;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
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

import static com.alex.test.ui.screen.StorageUi.*;

/**
 * The storage window's Overview tab (storage plan 12-21 rounds 1 and 2): every item in the village's
 * storage rooms with its count, how full the rooms are, and each item's keep-at-most limit. A switch shows
 * all storage rooms, this room, or the village's other chests; player-owned items (which the village does
 * not use) are marked blue and counted apart in the hover.
 *
 * <p>The counts come from the server ({@code StorageOverview}), asked when the tab opens and every
 * {@value #REFRESH_TICKS} ticks while it shows. A click on an item picks it for the limit box on
 * the right; Set and Remove send the change and show it at once.
 */
final class StorageOverviewPage {
    static final int SIDE_W = 164;
    private static final int REFRESH_TICKS = 40, SEARCH_H = 16;
    /** Item over its limit: the red of "kept out". */
    private static final int OVER = 0xFFC0504D;

    private final StorageRoomMenu menu;
    private final Font font;
    private final EditBox search;
    private final EditBox limitBox;
    private int left, top, right, bottom;
    private int scroll, refreshTimer;
    /** Which counts the grid shows: all storage rooms, this room, or the village's other chests. */
    private static final int VIEW_ALL = 0, VIEW_ROOM = 1, VIEW_OTHER = 2;
    private int view = VIEW_ALL;
    /** Counts the village may not use (a player's own items): drawn in this blue, and as a blue corner. */
    private static final int PLAYER_OWNED = 0xFF7FB2E5;
    @Nullable private Item picked;
    /** A short word under the limit box after Set or Remove; cleared on the next pick. */
    private String feedback = "";
    private final Map<Item, String> names = new HashMap<>();
    /** The rows drawn last frame, in grid order: clicks and tooltips read the same list. */
    private final List<OverviewRow> shown = new ArrayList<>();

    StorageOverviewPage(StorageRoomMenu menu, Font font, EditBox search, EditBox limitBox) {
        this.menu = menu;
        this.font = font;
        this.search = search;
        this.limitBox = limitBox;
        search.setHint(Tr.c("screen.dynamicvillages.storage.overview.search", "Search items..."));
        limitBox.setFilter(value -> value.matches("\\d{0,5}"));
        limitBox.setMaxLength(5);
    }

    void layout(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        // Same left and right edge as the item grid's frame under it (drawn from left - 1 to gridRight + 1).
        search.setX(left - 1);
        search.setY(top + 4);
        search.setWidth(Math.max(60, gridRight() - left + 2));
        limitBox.setX(sideX());
        limitBox.setY(limitRowY());
        limitBox.setWidth(52);
    }

    // =========================================================================
    // Geometry
    // =========================================================================

    private int sideLeft() { return right - SIDE_W; }
    private int sideX() { return sideLeft() + 6; }
    private int sideWidth() { return SIDE_W - 12; }
    private int gridRight() { return sideLeft() - 8; }
    private int gridTop() { return top + 4 + SEARCH_H + 6; }
    /**
     * The item squares stretch to fill the grid's width (12-21: no empty strip at the sides). At least
     * MIN_CELL apart, so a count like "5.8k" fits inside its square; the few pixels left over go one each to
     * the first columns. A thin PAD frames them; the scrollbar gets its own strip only when it shows.
     */
    private static final int MIN_CELL = 22, PAD = 4, BAR_ROOM = 6;
    private int columns = 1, pitch = MIN_CELL, rowsVisible = 1, cellsWidth = MIN_CELL;
    private boolean barShown;

    /** Works out columns and square size for this frame; called after the shown list is rebuilt. */
    private void layoutGrid() {
        for (int pass = 0; pass < 2; pass++) {
            barShown = pass == 1;
            cellsWidth = Math.max(MIN_CELL, gridRight() - left - 2 * PAD - (barShown ? BAR_ROOM : 0));
            columns = Math.max(1, (cellsWidth + 1) / MIN_CELL);
            pitch = (cellsWidth + 1) / columns;
            rowsVisible = Math.max(1, (bottom - cellsTop() - PAD + 1) / pitch);
            if ((shown.size() + columns - 1) / columns <= rowsVisible) break;
        }
    }

    private int columns() { return columns; }
    private int visibleRows() { return rowsVisible; }
    private int cellsLeft() { return left + PAD; }
    private int cellsTop() { return gridTop() + PAD; }
    /** Left edge of column c; column c is colX(c + 1) - colX(c) - 1 wide (1 px gap). */
    private int colX(int c) { return cellsLeft() + c * (cellsWidth + 1) / columns; }
    private int totalRows() { return (shown.size() + columns() - 1) / columns(); }
    private int maxScroll() { return Math.max(0, totalRows() - visibleRows()); }
    /** The All rooms / This room / Other switch, under the two fullness bars. */
    private int segmentY() { return top + 70; }

    /** The switch's labels, in view order (VIEW_ALL, VIEW_ROOM, VIEW_OTHER). */
    private static String[] segmentLabels() {
        return new String[] {
                Tr.s("screen.dynamicvillages.storage.overview.show_all", "All rooms"),
                Tr.s("screen.dynamicvillages.storage.overview.show_room", "This room"),
                Tr.s("screen.dynamicvillages.storage.overview.show_other", "Other")};
    }

    /**
     * x and width of each switch part, as {x0, w0, x1, w1, ...}: each as wide as its label, the space left
     * shared out, 2 px apart. Labels too long for that get equal parts (and are shortened when drawn).
     */
    private int[] segmentEdges(String[] labels) {
        int x = sideX(), width = sideWidth(), n = labels.length;
        int room = width - 2 * (n - 1), text = 0;
        for (String label : labels) text += font.width(label);
        int extra = room - text;
        int[] edges = new int[2 * n];
        int at = x;
        for (int i = 0; i < n; i++) {
            int w = extra >= 0 ? font.width(labels[i]) + extra / n : room / n;
            if (i == n - 1) w = x + width - at;
            edges[2 * i] = at;
            edges[2 * i + 1] = w;
            at += w + 2;
        }
        return edges;
    }

    /** The switch part under the mouse, or -1. */
    private int segmentAt(double mouseX, double mouseY) {
        int[] edges = segmentEdges(segmentLabels());
        for (int i = 0; i < edges.length / 2; i++) {
            if (inside(mouseX, mouseY, edges[2 * i], segmentY(), edges[2 * i + 1], 14)) return i;
        }
        return -1;
    }

    /** Under the two fullness bars and the All rooms / This room / Other switch. */
    private int pickTop() { return top + 92; }
    /** The limit box row, under the item card (40 high) and the "Keep at most" label. */
    private int limitRowY() { return pickTop() + 56; }

    // =========================================================================
    // Data
    // =========================================================================

    /** Asks the server for fresh counts. */
    void refresh() {
        refreshTimer = 0;
        PacketDistributor.sendToServer(new StorageRoomPayloads.OverviewRequest(menu.frameId()));
    }

    void tick() {
        if (++refreshTimer >= REFRESH_TICKS) refresh();
    }

    private static Item item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
    }

    private String name(Item item) {
        return names.computeIfAbsent(item, key -> key.getDescription().getString());
    }

    @Nullable
    private OverviewRow row(@Nullable Item item) {
        if (item == null) return null;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        for (OverviewRow row : menu.overview().rows()) if (row.item().equals(id)) return row;
        return null;
    }

    /** The count this view shows of what the village may use: all storage, this room, or the other chests. */
    private int count(OverviewRow row) {
        return view == VIEW_ROOM ? row.room() : view == VIEW_OTHER ? row.other() : row.village();
    }

    /** The same place's items the village may not use (a player's own). Shown only, never used. */
    private int playerCount(OverviewRow row) {
        return view == VIEW_ROOM ? row.playerRoom() : view == VIEW_OTHER ? row.otherPlayer() : row.player();
    }

    private static boolean over(OverviewRow row) {
        return row.limit() >= 0 && row.village() > row.limit();
    }

    private void rebuildShown() {
        shown.clear();
        String query = search.getValue().trim().toLowerCase(Locale.ROOT);
        for (OverviewRow row : menu.overview().rows()) {
            Item item = item(row.item());
            if (item == Items.AIR) continue;
            // Only what is in the place shown. In storage a limited item stays, so its limit can be reached;
            // limits are for storage rooms only, so the other chests show only what they hold.
            boolean here = count(row) > 0 || playerCount(row) > 0;
            if (!here && (view == VIEW_OTHER || row.limit() < 0)) continue;
            if (!query.isEmpty() && !name(item).toLowerCase(Locale.ROOT).contains(query)
                    && !row.item().toString().contains(query)) continue;
            shown.add(row);
        }
        shown.sort(Comparator.comparingInt((OverviewRow row) -> -count(row))
                .thenComparingInt(row -> -playerCount(row))
                .thenComparing(row -> name(item(row.item()))));
    }

    /** Exact number with thousands marks: "12,345". */
    static String exact(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** Short count drawn on an icon: 999, 1.2k, 12k, 1.2M. */
    static String shortCount(int value) {
        if (value < 1000) return Integer.toString(value);
        if (value < 10_000) return (value / 100) / 10 + "." + (value / 100) % 10 + "k";
        if (value < 1_000_000) return value / 1000 + "k";
        return (value / 100_000) / 10 + "." + (value / 100_000) % 10 + "M";
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    void render(GuiGraphics graphics, int mouseX, int mouseY, boolean mayChange, String lookOnly) {
        cuts.clear();
        meters.clear();
        recipeSlots.clear();
        rebuildShown();
        layoutGrid();
        scroll = Mth.clamp(scroll, 0, maxScroll());
        renderGrid(graphics, mouseX, mouseY);
        renderSide(graphics, mouseX, mouseY, mayChange, lookOnly);
    }

    private void renderGrid(GuiGraphics graphics, int mouseX, int mouseY) {
        int gridLeft = left, gridTop = gridTop();
        graphics.fill(gridLeft - 1, gridTop - 1, gridRight() + 1, bottom + 1, PANEL_BORDER);
        graphics.fill(gridLeft, gridTop, gridRight(), bottom, VIEW);
        if (!menu.hasOverview()) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.storage.overview.counting", "Counting..."),
                    gridLeft + 6, gridTop + 6, MUTED, false);
            return;
        }
        if (shown.isEmpty()) {
            String empty = !search.getValue().isBlank()
                    ? Tr.s("screen.dynamicvillages.storage.no_item_matches", "No item matches")
                    : view == VIEW_ROOM ? Tr.s("screen.dynamicvillages.storage.overview.room_empty", "This room is empty")
                    : view == VIEW_OTHER ? Tr.s("screen.dynamicvillages.storage.overview.other_empty", "Nothing in the other chests")
                    : Tr.s("screen.dynamicvillages.storage.empty", "Storage is empty");
            graphics.drawString(font, empty, gridLeft + 6, gridTop + 6, MUTED, false);
            return;
        }
        int columns = columns(), rows = visibleRows();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                int index = (scroll + r) * columns + c;
                if (index >= shown.size()) break;
                OverviewRow row = shown.get(index);
                Item item = item(row.item());
                int x = colX(c), y = cellsTop() + r * pitch;
                int w = colX(c + 1) - x - 1, h = pitch - 1;
                boolean hover = inside(mouseX, mouseY, x, y, w, h);
                boolean selected = item == picked;
                // Limits are for the storage rooms: the other chests show none of their marks.
                boolean limits = view != VIEW_OTHER;
                int border = limits && over(row) ? OVER : selected ? ACCENT : hover ? BUTTON_HOVER_BORDER : PANEL_BORDER;
                graphics.fill(x, y, x + w, y + h, border);
                graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, selected ? ROW_SELECTED : hover ? ROW_HOVER : ROW);
                // A small gold corner: this item has a limit (and is within it).
                if (limits && row.limit() >= 0 && !over(row)) graphics.fill(x + 1, y + 1, x + 4, y + 4, GOLD);
                // A small blue corner: some of this item here is player-owned (its count is in the hover).
                int usable = count(row), owned = playerCount(row);
                if (owned > 0) graphics.fill(x + w - 4, y + 1, x + w - 1, y + 4, PLAYER_OWNED);
                // The icon a little up and left of the middle, so the count has its corner.
                graphics.renderFakeItem(new ItemStack(item), x + (w - 16) / 2 - 1, y + (h - 16) / 2 - 1);
                // The count inside the square's bottom right, above the icon (vanilla draws counts at z 200).
                // Only player-owned here: that count, in blue, rather than a 0.
                boolean onlyOwned = usable == 0 && owned > 0;
                String count = shortCount(onlyOwned ? owned : usable);
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 200);
                graphics.drawString(font, count, x + w - 1 - font.width(count), y + h - 9,
                        onlyOwned ? PLAYER_OWNED : 0xFFFFFFFF, true);
                graphics.pose().popPose();
            }
        }
        if (maxScroll() > 0) {
            // In the right-hand gap, level with the cells.
            int barX = cellsLeft() + cellsWidth + (BAR_ROOM - 4) / 2;
            StorageUi.scrollbar(graphics, barX, cellsTop(), rows * pitch - 1, scroll, maxScroll(), rows);
        }
    }

    private void renderSide(GuiGraphics graphics, int mouseX, int mouseY, boolean mayChange, String lookOnly) {
        StorageRoomPayloads.OverviewStatus status = menu.overview();
        int x = sideX(), width = sideWidth();
        graphics.fill(sideLeft(), top, right, bottom, PANEL_DARK);

        int y = top + 6;
        graphics.drawString(font, Tr.s("screen.dynamicvillages.storage.overview.space", "Storage space"), x, y, TEXT, false);
        if (hasMainButton()) {
            String label = mainLabel();
            button(graphics, font, mainX(), top + 3, mainWidth(), 13, label, mayChange && mainHit(mouseX, mouseY), mayChange);
        }
        y += 13;
        y = fullness(graphics, x, y, width, Tr.s("screen.dynamicvillages.storage.overview.this_room", "This room"),
                status.roomUsed(), status.roomSlots());
        y = fullness(graphics, x, y, width, status.rooms() == 1
                        ? Tr.s("screen.dynamicvillages.storage.overview.all_one", "All storage (1 room)")
                        : Tr.s("screen.dynamicvillages.storage.overview.all_rooms", "All storage (%s rooms)", status.rooms()),
                status.villageUsed(), status.villageSlots());

        int segY = segmentY();
        String[] labels = segmentLabels();
        int[] edges = segmentEdges(labels);
        for (int i = 0; i < labels.length; i++) {
            int segX = edges[2 * i], segW = edges[2 * i + 1];
            segment(graphics, font, segX, segY, segW, 14, trim(font, labels[i], segW - 4),
                    view == i, inside(mouseX, mouseY, segX, segY, segW, 14));
        }

        int pickY = pickTop();
        // The bins footer sits at the bottom only when it clears everything above it; on a short window
        // it is left out (the (?) hover by "Keep at most" says the same), and the notes may use the space.
        int footerTop = bottom - (status.bins() > 0 ? 28 : 16);
        int lowestUsed = picked == null ? pickY + 30 : limitRowY() + 16;
        // With no bin, the footer grows into the "No Discard Bin yet" section (title, sentence, recipe) when it fits;
        // otherwise the one-line footer, as before.
        int sectionH = mayChange && status.bins() == 0 ? binSectionHeight(width) : 0;
        boolean sectionShown = sectionH > 0 && bottom - sectionH >= lowestUsed + 6;
        boolean footerShown = !sectionShown && footerTop >= lowestUsed + 6;
        int notesEnd = sectionShown ? bottom - sectionH - 4 : footerShown ? footerTop - 4 : bottom - 2;
        OverviewRow row = row(picked);
        if (picked == null) {
            limitBox.visible = false;
            drawWrapped(graphics, mayChange
                    ? Tr.s("screen.dynamicvillages.storage.overview.pick_hint", "Click an item to give it a limit. The village keeps at most that many in all its storage rooms; the rest goes to a Discard bin at dawn, and is thrown away the dawn after.")
                    : lookOnly, x, pickY, width, notesEnd, MUTED);
        } else {
            graphics.fill(x, pickY, x + width, pickY + 40, PANEL_BORDER);
            graphics.fill(x + 1, pickY + 1, x + width - 1, pickY + 39, ROW);
            graphics.renderFakeItem(new ItemStack(picked), x + 6, pickY + 12);
            graphics.drawString(font, trimAt(name(picked), width - 30, x + 28, pickY + 6), x + 28, pickY + 6, TEXT, false);
            int stored = row == null ? 0 : row.village();
            graphics.drawString(font, trim(font, Tr.s("screen.dynamicvillages.storage.overview.stored", "%s stored", exact(stored)), width - 30),
                    x + 28, pickY + 17, MUTED, false);
            String limitLine = row == null || row.limit() < 0
                    ? Tr.s("screen.dynamicvillages.storage.overview.no_limit", "No limit")
                    : over(row) ? Tr.s("screen.dynamicvillages.storage.overview.over_by", "Limit %1$s, %2$s over", exact(row.limit()), exact(row.village() - row.limit()))
                    : Tr.s("screen.dynamicvillages.storage.overview.limit_is", "Limit %s", exact(row.limit()));
            graphics.drawString(font, trimAt(limitLine, width - 30, x + 28, pickY + 28), x + 28, pickY + 28,
                    row != null && over(row) ? OVER : row != null && row.limit() >= 0 ? GOLD : MUTED, false);

            int boxY = limitRowY();
            String keepLabel = Tr.s("screen.dynamicvillages.storage.overview.keep_at_most", "Keep at most");
            graphics.drawString(font, keepLabel, x, boxY - 11, TEXT, false);
            // "(?)": hovering it (or the label, the box or Set) explains what the limit does.
            boolean helpHover = keepHelpHit(mouseX, mouseY);
            graphics.drawString(font, "(?)", x + font.width(keepLabel) + 4, boxY - 11, helpHover ? TEXT : ACCENT, false);
            limitBox.visible = mayChange;
            if (!mayChange) {
                graphics.drawString(font, row == null || row.limit() < 0 ? "-" : exact(row.limit()), x + 2, boxY + 4, MUTED, false);
            }
            int setX = x + 56, removeX = setX + 40;
            button(graphics, font, setX, boxY + 1, 36, 14, Tr.s("screen.dynamicvillages.storage.overview.set", "Set"),
                    inside(mouseX, mouseY, setX, boxY + 1, 36, 14), mayChange && !limitBox.getValue().isEmpty());
            button(graphics, font, removeX, boxY + 1, width - (removeX - x), 14,
                    Tr.s("screen.dynamicvillages.storage.overview.remove", "Remove"),
                    inside(mouseX, mouseY, removeX, boxY + 1, width - (removeX - x), 14),
                    mayChange && row != null && row.limit() >= 0);
            int noteY = boxY + 20;
            if (!feedback.isEmpty() && noteY + 9 <= notesEnd) {
                graphics.drawString(font, trim(font, feedback, width), x, noteY, ACCENT, false);
                noteY += 12;
            }
            drawWrapped(graphics, !mayChange ? lookOnly
                    : Tr.s("screen.dynamicvillages.storage.overview.limit_note", "At dawn, what is over the limit goes to a Discard bin; the next dawn it is thrown away. Orders on the Stock tab are always kept."),
                    x, noteY, width, notesEnd, MUTED);
        }

        if (sectionShown) {
            binSection(graphics, x, bottom - sectionH, width);
            return;
        }
        // Footer: the bins, under a thin line.
        if (!footerShown) return;
        graphics.fill(x, footerTop, x + width, footerTop + 1, PANEL_BORDER);
        String bins = status.bins() == 0
                ? Tr.s("screen.dynamicvillages.storage.overview.no_bins", "No Discard bin yet")
                : Tr.s("screen.dynamicvillages.storage.overview.bins", "Discard bins: %s items", exact(status.binItems()));
        graphics.drawString(font, trimAt(bins, width, x, footerTop + 5), x, footerTop + 5, status.bins() == 0 ? MUTED : TEXT, false);
        if (status.bins() > 0) {
            graphics.drawString(font, trim(font, Tr.s("screen.dynamicvillages.storage.overview.bins_when", "Thrown away at dawn"), width),
                    x, footerTop + 17, MUTED, false);
        }
    }

    /** A label, "used / slots", and a bar under them. Returns the next free y. */
    /**
     * A space meter (12-21 restyle): the label with a coloured "27%" on the right, then a bevelled bar
     * (light top edge, dark bottom edge) with faint marks at each quarter. Green, amber from 70%, red
     * from 90%. The exact slot numbers are in its hover. Returns the next free y.
     */
    private int fullness(GuiGraphics graphics, int x, int y, int width, String label, int used, int slots) {
        double part = slots > 0 ? Math.min(1.0, used / (double) slots) : 0;
        int share = (int) Math.round(part * 100);
        int color = share >= 90 ? OVER : share >= 70 ? AMBER : ACCENT;
        String percent = slots > 0 ? share + "%" : "-";
        graphics.drawString(font, trimAt(label, width - font.width(percent) - 6, x, y), x, y, TEXT, false);
        graphics.drawString(font, percent, x + width - font.width(percent), y, slots > 0 ? color : MUTED, false);

        int barY = y + 11, barH = 8;
        graphics.fill(x, barY, x + width, barY + barH, PANEL_BORDER);
        graphics.fill(x + 1, barY + 1, x + width - 1, barY + barH - 1, TRACK);
        graphics.fill(x + 1, barY + barH - 2, x + width - 1, barY + barH - 1, TRACK_SHADE);
        int fill = (int) Math.round((width - 2) * part);
        if (fill > 0) {
            graphics.fill(x + 1, barY + 1, x + 1 + fill, barY + barH - 1, color);
            graphics.fill(x + 1, barY + 1, x + 1 + fill, barY + 2, shade(color, 1.25));
            graphics.fill(x + 1, barY + barH - 2, x + 1 + fill, barY + barH - 1, shade(color, 0.7));
        }
        for (int quarter = 1; quarter <= 3; quarter++) {
            int tickX = x + 1 + (width - 2) * quarter / 4;
            graphics.fill(tickX, barY + 2, tickX + 1, barY + barH - 2, 0x40000000);
        }
        meters.add(new Meter(x, y, width, barY + barH - y, label, used, slots));
        return barY + barH + 6;
    }

    private static final int AMBER = 0xFFD9A441, TRACK = 0xFF1B1B1B, TRACK_SHADE = 0xFF141414;

    /** A meter drawn this frame, for its hover. */
    private record Meter(int x, int y, int width, int height, String label, int used, int slots) {}
    private final List<Meter> meters = new ArrayList<>();

    private static int shade(int color, double factor) {
        int r = Math.min(255, (int) (((color >> 16) & 255) * factor));
        int g = Math.min(255, (int) (((color >> 8) & 255) * factor));
        int b = Math.min(255, (int) ((color & 255) * factor));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    @Nullable private List<Component> meterTooltip(int mouseX, int mouseY) {
        for (Meter meter : meters) {
            if (!inside(mouseX, mouseY, meter.x(), meter.y(), meter.width(), meter.height())) continue;
            return List.of(Component.literal(meter.label()),
                    Tr.c("screen.dynamicvillages.storage.overview.meter.used", "%1$s of %2$s slots used",
                            exact(meter.used()), exact(meter.slots())).withStyle(ChatFormatting.GRAY),
                    Tr.c("screen.dynamicvillages.storage.overview.meter.free", "%s slots free",
                            exact(Math.max(0, meter.slots() - meter.used()))).withStyle(ChatFormatting.GRAY));
        }
        return null;
    }

    /** A recipe slot drawn this frame (the bin card), for its hover. */
    private record RecipeSlot(int x, int y, Item item) {}
    private final List<RecipeSlot> recipeSlots = new ArrayList<>();
    private static final int SLOT = 18;

    /**
     * Storage plan 12-21 round 8 (reworked after a look in game: a box under the hint felt abrupt): with no Discard Bin
     * in the village, the bottom of the panel, where the bins footer sits, says how to get one: a thin line, the title,
     * one quiet sentence and the recipe as slots (barrel + lava bucket = Discard Bin). Same place and look as the footer.
     */
    private List<FormattedCharSequence> binHelpLines(int width) {
        return font.split(Component.literal(Tr.s("screen.dynamicvillages.storage.overview.bin_help",
                "Nothing is thrown away until one is placed in a storage room. Craft it from:")), width);
    }

    /** Height of {@link #binSection}: line, title, the sentence, the recipe row and a small bottom margin. */
    private int binSectionHeight(int width) {
        return 6 + 13 + binHelpLines(width).size() * 10 + 4 + SLOT + 6;
    }

    private void binSection(GuiGraphics graphics, int x, int y, int width) {
        graphics.fill(x, y, x + width, y + 1, PANEL_BORDER);
        y += 6;
        String title = Tr.s("screen.dynamicvillages.storage.overview.no_bin_title", "No Discard Bin yet");
        graphics.drawString(font, trimAt(title, width, x, y), x, y, TEXT, false);
        y += 13;
        for (FormattedCharSequence line : binHelpLines(width)) {
            graphics.drawString(font, line, x, y, MUTED, false);
            y += 10;
        }
        recipeRow(graphics, x, y + 4, width);
    }

    /** The bin's recipe as a row from the left edge, under the text: [barrel] + [lava bucket] = [bin]. */
    private void recipeRow(GuiGraphics graphics, int x, int y, int width) {
        int plus = font.width("+"), equals = font.width("=");
        int slotX = x;
        slotX = recipeSlot(graphics, slotX, y, Items.BARREL) + 4;
        graphics.drawString(font, "+", slotX, y + 5, MUTED, false);
        slotX = recipeSlot(graphics, slotX + plus + 4, y, Items.LAVA_BUCKET) + 4;
        graphics.drawString(font, "=", slotX, y + 5, MUTED, false);
        recipeSlot(graphics, slotX + equals + 4, y, com.alex.test.ModItems.DISCARD_BIN.get());
    }

    /** One slot of the bin card's recipe. Returns the x just past it. */
    private int recipeSlot(GuiGraphics graphics, int x, int y, Item item) {
        graphics.fill(x, y, x + SLOT, y + SLOT, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, PANEL_DARK);
        graphics.renderFakeItem(new ItemStack(item), x + 1, y + 1);
        recipeSlots.add(new RecipeSlot(x, y, item));
        return x + SLOT;
    }

    /** Labels drawn shortened ("Enchanted Go..."), rebuilt every frame: hovering one shows the whole text. */
    private record Cut(int x, int y, int width, String full) {}
    private final List<Cut> cuts = new ArrayList<>();

    private String trimAt(String value, int width, int x, int y) {
        String shown = trim(font, value, width);
        if (!shown.equals(value) && !value.isBlank()) cuts.add(new Cut(x, y - 1, Math.max(width, 8), value));
        return shown;
    }

    /** The mouse is on "Keep at most (?)", the number box or Set (only with an item picked). */
    private boolean keepHelpHit(double mouseX, double mouseY) {
        if (picked == null) return false;
        int x = sideX(), boxY = limitRowY();
        String keepLabel = Tr.s("screen.dynamicvillages.storage.overview.keep_at_most", "Keep at most");
        int labelWidth = font.width(keepLabel) + 4 + font.width("(?)");
        return inside(mouseX, mouseY, x, boxY - 12, labelWidth, 11)
                || inside(mouseX, mouseY, x, boxY, 52, 16)
                || inside(mouseX, mouseY, x + 56, boxY + 1, 36, 14);
    }

    /** What "Keep at most" does, said for the picked item, in plain lines. */
    private List<Component> keepHelp() {
        String item = picked == null ? "" : name(picked);
        List<Component> lines = new ArrayList<>();
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.help.title", "Keep at most"));
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.help.1",
                "The village keeps at most this many %s in all its storage rooms.", item).withStyle(ChatFormatting.GRAY));
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.help.2",
                "Each dawn, the extra goes into a Discard bin.").withStyle(ChatFormatting.GRAY));
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.help.3",
                "The next dawn the bin is emptied, so you have a day to take it back.").withStyle(ChatFormatting.GRAY));
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.help.4",
                "Orders on the Stock tab and your own items are never touched.").withStyle(ChatFormatting.GRAY));
        if (menu.overview().bins() == 0) {
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.help.no_bin2",
                    "No Discard Bin yet, so nothing is thrown away. Craft one and place it in a storage room.").withStyle(ChatFormatting.GOLD));
        }
        return lines;
    }

    /** What each part of the All rooms / This room / Other switch shows. */
    private List<Component> segmentHelp(int segment) {
        List<Component> lines = new ArrayList<>();
        if (segment == VIEW_OTHER) {
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.other.title", "Other chests"));
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.other.where",
                    "Market stall barrels and the tavern's guest chest.").withStyle(ChatFormatting.GRAY));
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.other.limits", "Limits do not count here.")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.literal(segmentLabels()[segment]));
        }
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.player_note", "Blue: a player's own items. The village leaves them.")
                .withStyle(ChatFormatting.BLUE));
        return lines;
    }

    /** Returns the y under the last line drawn. */
    private int drawWrapped(GuiGraphics graphics, String text, int x, int y, int width, int maxY, int color) {
        for (FormattedCharSequence line : font.split(Component.literal(text), width)) {
            if (y + 9 > maxY) break;
            graphics.drawString(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    @Nullable
    List<Component> tooltip(int mouseX, int mouseY, boolean mayChange) {
        if (mainHit(mouseX, mouseY)) return mainHelp(mayChange);
        if (keepHelpHit(mouseX, mouseY)) return keepHelp();
        for (RecipeSlot slot : recipeSlots) {
            if (inside(mouseX, mouseY, slot.x(), slot.y(), SLOT, SLOT)) return List.of(slot.item().getDescription());
        }
        List<Component> meterLines = meterTooltip(mouseX, mouseY);
        if (meterLines != null) return meterLines;
        for (Cut cut : cuts) {
            if (inside(mouseX, mouseY, cut.x(), cut.y(), cut.width(), 10)) return List.of(Component.literal(cut.full()));
        }
        int segment = segmentAt(mouseX, mouseY);
        if (segment >= 0) return segmentHelp(segment);
        OverviewRow row = rowAt(mouseX, mouseY);
        if (row == null) return null;
        Item item = item(row.item());
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(name(item)));
        // The place the switch shows, and all storage: short, as before the switch had a third part.
        if (view == VIEW_OTHER) {
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.other", "In other chests: %s", exact(row.other()))
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.village", "In all storage: %s", exact(row.village()))
                .withStyle(ChatFormatting.GRAY));
        if (view != VIEW_OTHER) {
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.room", "In this room: %s", exact(row.room()))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (playerCount(row) > 0) {
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.player", "A player's own: %s", exact(playerCount(row)))
                    .withStyle(ChatFormatting.BLUE));
        }
        if (view == VIEW_OTHER) return lines;
        if (row.limit() >= 0) {
            if (over(row)) {
                lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.over", "Keep at most %1$s: %2$s over",
                        exact(row.limit()), exact(row.village() - row.limit())).withStyle(ChatFormatting.RED));
                lines.add((menu.overview().bins() > 0
                        ? Tr.c("screen.dynamicvillages.storage.overview.tip.goes", "The extra goes to a Discard bin at dawn")
                        : Tr.c("screen.dynamicvillages.storage.overview.tip.no_bin2", "Place a Discard Bin in a storage room to clear out the extra"))
                        .withStyle(ChatFormatting.GRAY));
            } else {
                lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.limit", "Keep at most %s", exact(row.limit()))
                        .withStyle(ChatFormatting.GOLD));
            }
        }
        if (mayChange && row.limit() < 0) {
            lines.add(Tr.c("screen.dynamicvillages.storage.overview.tip.click", "Click to set a limit").withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    // =========================================================================
    // Input
    // =========================================================================

    @Nullable
    private OverviewRow rowAt(double mouseX, double mouseY) {
        if (!menu.hasOverview() || mouseX < cellsLeft() || mouseY < cellsTop() || mouseY >= bottom) return null;
        int column = -1;
        for (int c = 0; c < columns(); c++) {
            if (mouseX >= colX(c) && mouseX < colX(c + 1)) column = c;
        }
        int r = (int) Math.floor((mouseY - cellsTop()) / pitch);
        if (column < 0 || column >= columns() || r < 0 || r >= visibleRows()) return null;
        int index = (scroll + r) * columns() + column;
        return index < shown.size() ? shown.get(index) : null;
    }

    // The room copper golems carry to: a small button beside "Storage space", only where there is a choice.
    private boolean hasMainButton() { return menu.hasOverview() && menu.overview().rooms() > 1; }
    private String mainLabel() {
        return !menu.overview().isMain()
                ? Tr.s("screen.dynamicvillages.storage.overview.main.make", "Make main")
                : Tr.s("screen.dynamicvillages.storage.overview.main.is", "Main room");
    }
    private int mainWidth() { return font.width(mainLabel()) + 8; }
    private int mainX() { return sideX() + sideWidth() - mainWidth(); }
    private boolean mainHit(double mouseX, double mouseY) {
        return hasMainButton() && inside(mouseX, mouseY, mainX(), top + 3, mainWidth(), 13);
    }

    private List<Component> mainHelp(boolean mayChange) {
        int main = menu.overview().main();
        List<Component> lines = new ArrayList<>();
        boolean here = menu.overview().isMain();
        lines.add(!here
                ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.not", "Not the main storage room")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.is", "The main storage room"));
        lines.add((here ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.what", "Copper golems carry goods here from storage rooms that are over half full.")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.what_not", "When this room is over half full, copper golems carry goods from here to the main room."))
                .withStyle(ChatFormatting.GRAY));
        lines.add((main == StorageRoomPayloads.OverviewStatus.CHOSEN
                ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.chosen", "You chose this room.")
                : main == StorageRoomPayloads.OverviewStatus.OTHER_CHOSEN
                ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.other", "Another room was chosen.")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.biggest", "Until you choose one, it is the room with the most chest space."))
                .withStyle(ChatFormatting.GRAY));
        if (mayChange) lines.add((main == StorageRoomPayloads.OverviewStatus.CHOSEN
                ? Tr.c("screen.dynamicvillages.storage.overview.main.tip.undo", "Click to let the village decide again")
                : Tr.c("screen.dynamicvillages.storage.overview.main.tip.choose", "Click to choose this room"))
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    boolean mouseClicked(double mouseX, double mouseY, boolean mayChange) {
        int x = sideX(), width = sideWidth();
        if (mayChange && mainHit(mouseX, mouseY)) {
            PacketDistributor.sendToServer(new StorageRoomPayloads.SetMainRoom(menu.frameId(),
                    menu.overview().main() != StorageRoomPayloads.OverviewStatus.CHOSEN));
            refreshTimer = REFRESH_TICKS - 20;
            return true;
        }
        int segment = segmentAt(mouseX, mouseY);
        if (segment >= 0) {
            view = segment;
            scroll = 0;
            return true;
        }
        OverviewRow hit = rowAt(mouseX, mouseY);
        if (hit != null) {
            // Picking is for setting a limit, and limits are for the storage rooms.
            if (view != VIEW_OTHER) pick(item(hit.item()), hit);
            return true;
        }
        if (picked == null || !mayChange) return false;
        int boxY = limitRowY(), setX = x + 56, removeX = setX + 40;
        if (inside(mouseX, mouseY, setX, boxY + 1, 36, 14)) {
            applyLimit();
            return true;
        }
        if (inside(mouseX, mouseY, removeX, boxY + 1, width - (removeX - x), 14)) {
            OverviewRow row = row(picked);
            if (row != null && row.limit() >= 0) send(-1);
            return true;
        }
        return false;
    }

    private void pick(Item item, OverviewRow row) {
        picked = item;
        feedback = "";
        // Start from the current limit, or from what is stored now, rounded down to whole stacks.
        int start = row.limit() >= 0 ? row.limit()
                : Math.min(StorageLimits.MAX_LIMIT, row.village() / 64 * 64);
        // Less than a stack stored: empty, not 0. A limit of 0 means keep none, and would throw it all away.
        limitBox.setValue(row.limit() < 0 && start == 0 ? "" : Integer.toString(start));
    }

    /** The limit box's number, sent as the picked item's limit. */
    void applyLimit() {
        if (picked == null || limitBox.getValue().isEmpty()) return;
        int value;
        try {
            value = Integer.parseInt(limitBox.getValue());
        } catch (NumberFormatException e) {
            return;
        }
        send(Mth.clamp(value, 0, StorageLimits.MAX_LIMIT));
    }

    private void send(int limit) {
        if (picked == null) return;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(picked);
        menu.setLimitLocally(id, limit);
        PacketDistributor.sendToServer(new StorageRoomPayloads.SetLimit(menu.frameId(), id, limit));
        // Counts asked for before this may still be on their way with the old limit: ask again in a second, past the
        // gap the server keeps between asks (OverviewAsks) even when it runs slow.
        refreshTimer = REFRESH_TICKS - 20;
        feedback = limit < 0 ? Tr.s("screen.dynamicvillages.storage.overview.removed", "Limit removed")
                : Tr.s("screen.dynamicvillages.storage.overview.saved", "Limit saved");
    }

    boolean isLimitBox(EditBox box) {
        return box == limitBox;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!inside(mouseX, mouseY, left, gridTop(), gridRight() - left, bottom - gridTop())) return false;
        scroll = Mth.clamp(scroll + (scrollY > 0 ? -1 : 1), 0, maxScroll());
        return true;
    }

    /** A new search starts at the top. */
    void resetScroll() {
        scroll = 0;
    }
}
