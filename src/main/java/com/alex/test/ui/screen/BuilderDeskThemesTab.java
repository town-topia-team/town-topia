package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.BlueprintFiles;
import com.alex.test.client.BlueprintThemes;
import com.alex.test.network.BuilderPlanPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.builder.blueprint.BlockSwap;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import com.alex.test.village.villagers.builder.blueprint.BlueprintRoomGuess;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.DENIED;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL_DARK;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The desk's Themes tab: ready-made buildings from theme packs ({@link BlueprintThemes}).
 * Left: the packs and their credits. Middle: the picked pack's buildings, or what a search finds in
 * all of them. Right: the picked building in 3D or as the list of blocks it takes, what it is, who
 * made it, and two buttons: Show on map (the Build tab, with it on the village map) and Preview in
 * world (a Builder's plan with it, like the Build tab's).
 */
final class BuilderDeskThemesTab {
    private static final int ROW_H = 24, PACK_H = 30, GAP = 8, DETAILS_H = 56, BUTTON_H = 20;
    /** The Picture / Blocks switch over the view. */
    private static final int SWITCH_W = 48, SWITCH_H = 16;
    private static String mapLabel() { return Tr.s("screen.dynamicvillages.builder_desk.show_on_map", "Show on map"); }
    private static String worldLabel() { return Tr.s("screen.dynamicvillages.builder_desk.preview_world", "Preview in world"); }
    private static String folderLabel() { return Tr.s("screen.dynamicvillages.builder_desk.open_themes", "Open themes folder"); }
    private static String madeBy(String author) { return Tr.s("screen.dynamicvillages.builder_desk.made_by", "Made by %s", author); }

    /** Hands a read building to the Build tab, with the village map showing. */
    interface MapHandoff {
        void show(BlueprintFiles.Entry entry, Blueprint blueprint, @Nullable BlueprintMaterials.Result materials,
                  @Nullable TokenType guess, @Nullable BlueprintPreviewView.Prepared prepared, @Nullable BlockSwap swap);
    }

    /** A building read in full, or why it could not be; {@code swap}: the woods and colors it is built in. */
    private record Picked(BlueprintFiles.Entry entry, @Nullable Blueprint blueprint,
                          @Nullable BlueprintMaterials.Result materials, @Nullable TokenType guess,
                          @Nullable BlueprintPreviewView.Prepared preview, int beds, @Nullable BlockSwap swap, @Nullable String error) {}

    /** A line of the middle list. */
    private record Row(BlueprintThemes.Theme theme, BlueprintThemes.Building building) {}

    private final BuilderDeskMenu menu;
    private final BlueprintThemes themes;
    private final BlueprintPreviewView preview = new BlueprintPreviewView();
    private final MapHandoff handoff;
    private final BooleanSupplier mayLeave;
    private final BuildingStock stock;
    private final DeskMemory.Swaps swaps;
    private final BlueprintBlockList blockList = new BlueprintBlockList(this::useAnother);
    private Font font;
    @Nullable private EditBox search;
    private String query = "";
    /** The view shows the list of blocks instead of the picture. */
    private boolean blocks;
    /** Something in the details is cut short: hovering them tells it whole. */
    private boolean detailsCut;

    @Nullable private String themeId;
    @Nullable private BlueprintThemes.Building selected;
    @Nullable private CompletableFuture<Picked> loading;
    @Nullable private Picked picked;
    private int packScroll, buildingScroll;
    /** List lines (type and size) of the shown pack's buildings, read one at a time. */
    private final Map<Path, BlueprintFiles.Summary> summaries = new HashMap<>();
    @Nullable private CompletableFuture<BlueprintFiles.Summary> summarising;
    @Nullable private Path summarisingKey;

    private int left, top, right, bottom;
    /** The screen was closed, or another one lies over it; see {@link #reopen}. */
    private boolean closed;
    /** The server's answer (no room for a plan), in place of the building's name for a few seconds. */
    @Nullable private String notice;
    private boolean noticeOk;
    private long noticeUntil;

    /**
     * {@code before}: how this tab was left; {@code swaps}: other woods and colors, shared with the Build tab;
     * {@code mayLeave}: false when the Build tab has a copy that is not saved and the player was just told so.
     */
    BuilderDeskThemesTab(BuilderDeskMenu menu, @Nullable DeskMemory.Themes before, DeskMemory.Swaps swaps, MapHandoff handoff,
                         BooleanSupplier mayLeave) {
        this.menu = menu;
        this.swaps = swaps;
        this.handoff = handoff;
        this.mayLeave = mayLeave;
        this.stock = new BuildingStock(menu);
        this.font = Minecraft.getInstance().font;
        this.themes = new BlueprintThemes(Minecraft.getInstance().gameDirectory.toPath());
        themes.refresh();
        if (before != null) {
            themeId = before.pack();
            blocks = before.blocks();
            if (before.building() != null && DeskMemory.there(before.building().entry())) {
                selected = before.building();
                startReading(selected.entry());
            }
        }
    }

    /** How the tab is left, for the next desk of this Builder. */
    DeskMemory.Themes memory() {
        return new DeskMemory.Themes(themeId, selected, blocks);
    }

    /** The search box, made anew by the screen at every size; what was typed stays. */
    void attach(EditBox box) {
        search = box;
        box.setValue(query);
        box.setResponder(value -> {
            query = value;
            buildingScroll = 0;
        });
    }

    void setVisible(boolean visible) {
        if (search != null) search.visible = visible;
    }

    void tick() {
        themes.poll();
        // The first one, also when the pack that was open last time is gone.
        if (theme() == null && !themes.themes().isEmpty()) themeId = themes.themes().get(0).id();
        if (loading != null && loading.isDone()) {
            Picked result = loading.isCompletedExceptionally() || loading.isCancelled() ? null : loading.join();
            loading = null;
            if (result == null && selected != null) result = unreadable(selected.entry());
            if (result != null && selected != null && result.entry().equals(selected.entry())) {
                // Only in another wood or color: it is looked at from the same side.
                if (picked != null) preview.change(result.preview());
                else preview.show(result.preview());
                picked = result;
            }
        }
        if (!closed && loading == null && outdated()) startReading(selected.entry());
        tickSummaries();
    }

    /** From the list of blocks. The building is read again in the background and shows as it was until then. */
    private void useAnother(BlockSwap swap) {
        if (selected != null) swaps.pick(selected.entry().path(), swap);
    }

    /** Another wood or color was picked, here or on the Build tab, than what shows is built in. */
    private boolean outdated() {
        return selected != null && picked != null && swaps.outdated(selected.entry().path(), picked.swap());
    }

    /** Esc: back from the other woods or colors to the list. */
    boolean leaveChoices() {
        return listShown() && blockList.leaveChoices();
    }

    void notice(boolean ok, String message) {
        notice = message;
        noticeOk = ok;
        noticeUntil = System.currentTimeMillis() + 6000;
    }

    /** The desk shows again after another screen lay over it: goes on where {@link #close} stopped. */
    void reopen() {
        if (!closed) return;
        closed = false;
        themes.reopen();
        if (picked != null) {
            preview.show(picked.preview());
        } else if (selected != null) {
            startReading(selected.entry());
        }
    }

    void close() {
        closed = true;
        themes.close();
        if (loading != null) loading.cancel(false);
        if (summarising != null) summarising.cancel(false);
        loading = null;
        summarising = null;
        preview.close();
    }

    @Nullable
    private BlueprintThemes.Theme theme() {
        for (BlueprintThemes.Theme theme : themes.themes()) {
            if (theme.id().equals(themeId)) return theme;
        }
        return null;
    }

    /** The search in lower case; empty while nothing is searched. */
    private String searched() {
        return query.strip().toLowerCase(Locale.ROOT);
    }

    /** What the middle list shows: the picked pack's buildings, or what the search finds in every pack. */
    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        String wanted = searched();
        for (BlueprintThemes.Theme theme : themes.themes()) {
            if (wanted.isEmpty() && !theme.id().equals(themeId)) continue;
            for (BlueprintThemes.Building building : theme.buildings()) {
                if (wanted.isEmpty() || found(theme, building, wanted)) out.add(new Row(theme, building));
            }
        }
        return out;
    }

    /** Every word stands in its name or its pack's name: "oak house". */
    private static boolean found(BlueprintThemes.Theme theme, BlueprintThemes.Building building, String wanted) {
        String all = (building.name() + " " + theme.name()).toLowerCase(Locale.ROOT);
        for (String word : wanted.split("\\s+")) {
            if (!all.contains(word)) return false;
        }
        return true;
    }

    private void pickTheme(BlueprintThemes.Theme theme) {
        if (search != null && !query.isEmpty()) search.setValue("");
        if (theme.id().equals(themeId)) return;
        themeId = theme.id();
        buildingScroll = 0;
    }

    private void pickBuilding(BlueprintThemes.Building building) {
        if (selected != null && selected.entry().equals(building.entry())) return;
        selected = building;
        picked = null;
        notice = null;
        preview.show(null);
        startReading(building.entry());
    }

    private void startReading(BlueprintFiles.Entry entry) {
        if (loading != null) loading.cancel(false);
        BlockSwap wanted = swaps.of(entry.path());
        loading = CompletableFuture.supplyAsync(() -> read(entry, wanted), Util.backgroundExecutor());
    }

    /** Background thread: read, count and prepare the 3D view. */
    private static Picked read(BlueprintFiles.Entry entry, @Nullable BlockSwap wanted) {
        try {
            Blueprint plain = BlueprintFiles.read(entry);
            BlockSwap swap = BlockSwap.of(plain).keeping(wanted);
            Blueprint blueprint = swap.on(plain);
            return new Picked(entry, blueprint, BlueprintMaterials.count(blueprint), BlueprintRoomGuess.type(blueprint),
                    BlueprintPreviewView.prepare(blueprint), BlueprintRoomGuess.beds(blueprint), swap, null);
        } catch (BlueprintException e) {
            return new Picked(entry, null, null, null, null, 0, null, e.getMessage());
        } catch (RuntimeException e) {
            return unreadable(entry);
        }
    }

    private static Picked unreadable(BlueprintFiles.Entry entry) {
        return new Picked(entry, null, null, null, null, 0, null, Tr.s("screen.dynamicvillages.builder_desk.building_unreadable", "This building can't be read."));
    }

    private void tickSummaries() {
        if (summarising != null) {
            if (!summarising.isDone()) return;
            if (!summarising.isCompletedExceptionally() && !summarising.isCancelled() && summarisingKey != null) {
                summaries.put(summarisingKey, summarising.join());
            }
            summarising = null;
            summarisingKey = null;
        }
        BlueprintThemes.Theme theme = theme();
        if (theme == null) return;
        for (BlueprintThemes.Building building : theme.buildings()) {
            BlueprintFiles.Entry entry = building.entry();
            if (summaries.containsKey(entry.path())) continue;
            summarisingKey = entry.path();
            summarising = CompletableFuture.supplyAsync(() -> BlueprintFiles.summarise(entry), Util.backgroundExecutor());
            return;
        }
    }

    private boolean ready() {
        return picked != null && picked.blueprint() != null;
    }

    /** The list of blocks is what the view shows now. */
    private boolean listShown() {
        return blocks && ready();
    }

    private boolean canUseMap() {
        return ready() && !outdated() && menu.snapshot().border() != null;
    }

    /** Why the two buttons do nothing now, under their tooltips. */
    private void whyNot(List<Component> out) {
        if (!ready()) {
            out.add(red(Tr.s("screen.dynamicvillages.builder_desk.pick_first", "Pick a building first.")));
        } else {
            out.addAll(BuilderDeskBuildTab.noMapTooltip(menu));
        }
    }

    private void showOnMap() {
        if (!canUseMap() || !mayLeave.getAsBoolean()) return;
        handoff.show(picked.entry(), picked.blueprint(), picked.materials(), picked.guess(), picked.preview(), picked.swap());
    }

    /** A Builder's plan with this building, like the Build tab's Preview in world; the server closes the desk. */
    private void previewInWorld() {
        if (!canUseMap() || !mayLeave.getAsBoolean()) return;
        BuilderPlanClient.start(new BuilderPlanClient.Carried(menu.villagerId(), menu.villagerUuid(), picked.entry(),
                picked.blueprint(), picked.materials(), picked.guess(), picked.preview(), menu.snapshot().border(),
                menu.snapshot().buildings(), Rotation.NONE, Mirror.NONE, null, picked.swap()));
        PacketDistributor.sendToServer(new BuilderPlanPayloads.TakePlan(menu.villagerId(), picked.blueprint().name(),
                false));
    }

    private void openFolder() {
        Path folder = BlueprintThemes.testFolder(Minecraft.getInstance().gameDirectory.toPath());
        try {
            Files.createDirectories(folder);
        } catch (Exception e) {
            return;
        }
        Util.getPlatform().openFile(folder.toFile());
    }

    // =========================================================================
    // Layout
    // =========================================================================

    private int packW() { return Mth.clamp((right - left) / 4, 110, 150); }
    private int packRight() { return left + packW(); }
    private int listLeft() { return packRight() + GAP; }
    private int listRight() { return listLeft() + Mth.clamp((right - left) / 4, 120, 165); }
    private int viewLeft() { return listRight() + GAP; }
    private int viewBottom() { return detailsTop() - GAP; }
    private int detailsTop() { return bottom - DETAILS_H; }
    private int switchX(boolean list) { return viewLeft() + 5 + (list ? switchW() + 2 : 0); }
    private int switchW() {
        return Math.max(SWITCH_W, Math.max(font.width(switchLabel(false)), font.width(switchLabel(true))) + 6);
    }
    private static String switchLabel(boolean list) {
        return list ? Tr.s("screen.dynamicvillages.builder_desk.blocks", "Blocks") : Tr.s("screen.dynamicvillages.builder_desk.picture", "Picture");
    }
    private int switchY() { return top + 5; }
    private int folderY() { return bottom - 6 - BUTTON_H; }
    private int packTop() { return top + 20; }
    private int packBottom() { return folderY() - 6; }
    // The two buttons: one even row along the bottom of the details, 8 px in from each side.
    private int buttonW() { return (right - viewLeft() - 16 - 4) / 2; }
    private int buttonY() { return bottom - 6 - BUTTON_H; }
    private int worldX() { return viewLeft() + 8; }
    private int mapX() { return right - 8 - buttonW(); }

    /** The search box, then the pack's name and note above its buildings. */
    private int listTop() {
        BlueprintThemes.Theme theme = theme();
        boolean note = searched().isEmpty() && theme != null && theme.problem() != null;
        return top + 26 + (note ? 20 : 10) + 4;
    }

    // =========================================================================
    // Rendering
    // =========================================================================

    void render(GuiGraphics graphics, Font font, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        this.font = font;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        renderPacks(graphics, mouseX, mouseY);
        renderBuildings(graphics, mouseX, mouseY);
        renderView(graphics, mouseX, mouseY);
        renderDetails(graphics, mouseX, mouseY);
    }

    private void renderPacks(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(left, top, packRight(), bottom, PANEL_DARK);
        graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.theme_packs", "Theme packs"), packW() - 16), left + 8, top + 6, ACCENT, false);
        List<BlueprintThemes.Theme> all = themes.themes();
        int x = left + 6, width = packW() - 12;
        if (all.isEmpty()) {
            String text = themes.loaded() ? Tr.s("screen.dynamicvillages.builder_desk.no_themes", "No theme packs yet.") : Tr.s("screen.dynamicvillages.builder_desk.looking_themes", "Looking for themes...");
            graphics.drawString(font, StorageUi.trim(font, text, width), x + 2, packTop() + 4, MUTED, false);
        }
        int maxScroll = packMaxScroll();
        packScroll = Mth.clamp(packScroll, 0, maxScroll);
        int rowWidth = maxScroll > 0 ? width - 6 : width;
        graphics.enableScissor(left, packTop(), packRight(), packBottom());
        int y = packTop() - packScroll;
        for (BlueprintThemes.Theme theme : all) {
            if (y + PACK_H >= packTop() && y < packBottom()) {
                boolean hover = inside(mouseX, mouseY, x, y, rowWidth, PACK_H) && mouseY >= packTop() && mouseY < packBottom();
                StorageUi.row(graphics, x, y, rowWidth, PACK_H, theme.id().equals(themeId), hover);
                graphics.renderFakeItem(new ItemStack(theme.icon()), x + 4, y + (PACK_H - 16) / 2);
                graphics.drawString(font, StorageUi.trim(font, theme.name(), rowWidth - 28), x + 24, y + 5, TEXT, false);
                int count = theme.buildings().size();
                String detail = count == 1 ? Tr.s("screen.dynamicvillages.builder_desk.pack_building", "1 building") : Tr.s("screen.dynamicvillages.builder_desk.pack_buildings", "%s buildings", count);
                if (!theme.author().isEmpty()) detail = Tr.s("screen.dynamicvillages.builder_desk.pack_by", "by %s · %s", theme.author(), detail);
                graphics.drawString(font, StorageUi.trim(font, detail, rowWidth - 28), x + 24, y + 16, MUTED, false);
            }
            y += PACK_H + 2;
        }
        graphics.disableScissor();
        if (maxScroll > 0) {
            StorageUi.scrollbar(graphics, packRight() - 8, packTop(), packBottom() - packTop(), packScroll, maxScroll,
                    packBottom() - packTop());
        }
        StorageUi.button(graphics, font, x, folderY(), width, BUTTON_H, StorageUi.trim(font, folderLabel(), width - 6),
                inside(mouseX, mouseY, x, folderY(), width, BUTTON_H), true);
    }

    private void renderBuildings(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(listLeft(), top, listRight(), bottom, PANEL_DARK);
        BlueprintThemes.Theme theme = theme();
        int x = listLeft() + 6, width = listRight() - listLeft() - 12;
        if (search != null) {
            search.setX(x);
            search.setY(top + 6);
            search.setWidth(width);
        }
        List<Row> rows = rows();
        boolean searching = !searched().isEmpty();
        int y = top + 26;
        if (searching) {
            graphics.drawString(font, StorageUi.trim(font, rows.isEmpty() ? BuilderWords.nothingFound() : Tr.s("screen.dynamicvillages.builder_desk.found_all", "%s found in all packs", rows.size()),
                    width), x + 2, y, rows.isEmpty() ? MUTED : ACCENT, false);
        } else if (theme != null) {
            graphics.drawString(font, StorageUi.trim(font, theme.name(), width), x + 2, y, ACCENT, false);
            if (theme.problem() != null) {
                graphics.drawString(font, StorageUi.trim(font, theme.problem(), width), x + 2, y + 10, GOLD, false);
            }
        }
        int listTop = listTop(), listBottom = bottom - 6;
        int maxScroll = buildingMaxScroll(rows.size());
        buildingScroll = Mth.clamp(buildingScroll, 0, maxScroll);
        int rowWidth = maxScroll > 0 ? width - 6 : width;
        graphics.enableScissor(listLeft(), listTop, listRight(), listBottom);
        y = listTop - buildingScroll;
        for (Row row : rows) {
            BlueprintThemes.Building building = row.building();
            if (y + ROW_H >= listTop && y < listBottom) {
                boolean hover = inside(mouseX, mouseY, x, y, rowWidth, ROW_H) && mouseY >= listTop && mouseY < listBottom;
                boolean isSelected = selected != null && selected.entry().equals(building.entry());
                StorageUi.row(graphics, x, y, rowWidth, ROW_H, isSelected, hover);
                graphics.drawString(font, StorageUi.trim(font, building.name(), rowWidth - 8), x + 4, y + 3, TEXT, false);
                BlueprintFiles.Summary summary = summaries.get(building.entry().path());
                String detail;
                int color = MUTED;
                if (searching) {
                    detail = row.theme().name();
                } else if (summary == null) {
                    detail = Tr.s("screen.dynamicvillages.builder_desk.reading", "Reading...");
                } else if (summary.error() != null) {
                    detail = Tr.s("screen.dynamicvillages.builder_desk.cant_read", "Can't read");
                    color = DENIED;
                } else {
                    // Its name says it already, most of the time: then the size alone, so the line is never cut.
                    String type = summary.guess() == null ? building.name() : BlueprintRoomGuess.displayName(summary.guess());
                    detail = (type.equals(building.name()) ? "" : type + " · ") + summary.sizeX() + "×" + summary.sizeZ();
                }
                graphics.drawString(font, StorageUi.trim(font, detail, rowWidth - 8), x + 4, y + 13, color, false);
            }
            y += ROW_H + 2;
        }
        graphics.disableScissor();
        if (maxScroll > 0) {
            StorageUi.scrollbar(graphics, listRight() - 8, listTop, listBottom - listTop, buildingScroll, maxScroll,
                    listBottom - listTop);
        }
    }

    /** How far the pack list scrolls; 0 when every pack fits. */
    private int packMaxScroll() {
        return Math.max(0, themes.themes().size() * (PACK_H + 2) - (packBottom() - packTop()));
    }

    /** How far the building list scrolls; 0 when all of them fit. */
    private int buildingMaxScroll(int rows) {
        return Math.max(0, rows * (ROW_H + 2) - (bottom - 6 - listTop()));
    }

    private void renderView(GuiGraphics graphics, int mouseX, int mouseY) {
        int vl = viewLeft() + 1, vt = top + 1, vr = right - 1, vb = viewBottom() - 1;
        boolean list = listShown();
        // Asked for with the picture showing too: the list is then there at once.
        BuildOrderClient.Stock inStorage = ready() ? stock.of(picked, picked.materials(), 0) : null;
        if (list) {
            graphics.fill(vl - 1, vt - 1, vr + 1, vb + 1, StorageUi.PANEL_BORDER);
            graphics.fill(vl, vt, vr, vb, StorageUi.VIEW);
            blockList.render(graphics, font, picked.entry(), picked, picked.swap(), outdated(), picked.materials(), inStorage, menu.freeBy(),
                    stock.ordersBefore(), vl + 4, switchY() + SWITCH_H + 3, vr - 4, vb - 3, mouseX, mouseY);
        } else {
            preview.setViewport(vl, vt, vr, vb);
            preview.render(graphics);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        int cx = (vl + vr) / 2, cy = (vt + vb) / 2;
        if (themes.loaded() && themes.themes().isEmpty()) {
            String[] lines = {Tr.s("screen.dynamicvillages.builder_desk.no_themes", "No theme packs yet."), Tr.s("screen.dynamicvillages.builder_desk.no_themes_1", "Make a folder in the themes folder,"),
                    Tr.s("screen.dynamicvillages.builder_desk.no_themes_2", "put building files in it, then open the desk again.")};
            for (int i = 0; i < lines.length; i++) {
                graphics.drawCenteredString(font, StorageUi.trim(font, lines[i], vr - vl - 8), cx, cy - 14 + i * 12,
                        i == 0 ? TEXT : MUTED);
            }
        } else if (selected == null) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.pick_to_see", "Pick a building to see it here."), cx, cy - 4, MUTED);
        } else if (picked == null) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.reading_building", "Reading the building..."), cx, cy - 4, MUTED);
        } else if (picked.error() != null) {
            // Why, under it: the details strip has no line for it.
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.no_preview", "No preview"), cx, cy - 10, MUTED);
            graphics.drawCenteredString(font, StorageUi.trim(font, picked.error(), vr - vl - 8), cx, cy + 2, DENIED);
        }
        if (!list && preview.shown() != null) {
            graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.spin", "Drag to spin it · scroll to zoom"), vr - vl - 8), vl + 4, vb - 12,
                    MUTED, false);
            preview.renderLayers(graphics, font, mouseX, mouseY);
            String note = preview.layerNote();
            if (note != null) graphics.drawString(font, note, vl + 4, switchY() + SWITCH_H + 4, MUTED, false);
        }
        if (ready()) {
            for (boolean side : new boolean[] {false, true}) {
                StorageUi.segment(graphics, font, switchX(side), switchY(), switchW(), SWITCH_H, switchLabel(side),
                        blocks == side, inside(mouseX, mouseY, switchX(side), switchY(), switchW(), SWITCH_H));
            }
        }
        graphics.pose().popPose();
    }

    /** The side of the Picture / Blocks switch under the mouse: FALSE the picture, TRUE the blocks, null neither. */
    @Nullable
    private Boolean switchAt(double mouseX, double mouseY) {
        if (!ready()) return null;
        if (inside(mouseX, mouseY, switchX(false), switchY(), switchW(), SWITCH_H)) return false;
        return inside(mouseX, mouseY, switchX(true), switchY(), switchW(), SWITCH_H) ? true : null;
    }

    /**
     * The picked building under the view: name and size, who made it and its beds, what it is, then the
     * two buttons as one even row along the bottom. Every line gets the whole width; what still
     * doesn't fit is told on hovering it.
     */
    private void renderDetails(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = viewLeft();
        graphics.fill(x, detailsTop(), right, bottom, PANEL_DARK);
        boolean usable = canUseMap();
        int buttonW = buttonW();
        StorageUi.button(graphics, font, worldX(), buttonY(), buttonW, BUTTON_H,
                StorageUi.trim(font, worldLabel(), buttonW - 6),
                inside(mouseX, mouseY, worldX(), buttonY(), buttonW, BUTTON_H), usable);
        StorageUi.button(graphics, font, mapX(), buttonY(), buttonW, BUTTON_H,
                StorageUi.trim(font, mapLabel(), buttonW - 6),
                inside(mouseX, mouseY, mapX(), buttonY(), buttonW, BUTTON_H), usable);
        int textX = x + 8, textW = right - 8 - textX, y = detailsTop() + 6;
        detailsCut = false;
        if (notice != null && System.currentTimeMillis() < noticeUntil) {
            // Two lines have room; a longer one ends in "..." and is told whole on hovering it.
            List<FormattedCharSequence> rows = font.split(Component.literal(notice), textW);
            boolean cut = rows.size() > 2;
            for (int i = 0; i < Math.min(2, rows.size()); i++) {
                int end = graphics.drawString(font, rows.get(i), textX, y + i * 12, noticeOk ? ACCENT : DENIED, false);
                if (cut && i == 1) graphics.drawString(font, "...", end, y + 12, noticeOk ? ACCENT : DENIED, false);
            }
            return;
        }
        if (selected == null) {
            graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.pick_middle", "Pick a building in the middle list."), textW), textX, y,
                    MUTED, false);
            return;
        }
        // Name on the left, size on the right of the same line.
        String size = picked != null && picked.blueprint() != null ? String.format(Locale.ROOT, "%d×%d×%d",
                picked.blueprint().sizeX(), picked.blueprint().sizeY(), picked.blueprint().sizeZ()) : "";
        int sizeW = font.width(size);
        graphics.drawString(font, StorageUi.trim(font, shownName(), textW - sizeW - 6), textX, y, TEXT, false);
        graphics.drawString(font, size, textX + textW - sizeW, y, MUTED, false);
        // Who made it on the left, its beds on the right.
        String beds = !ready() || picked.beds() <= 0 ? "" : picked.beds() == 1 ? Tr.s("screen.dynamicvillages.builder_desk.bed", "1 bed") : Tr.s("screen.dynamicvillages.builder_desk.beds", "%s beds", picked.beds());
        int bedsW = font.width(beds);
        graphics.drawString(font, StorageUi.trim(font, credit(), textW - bedsW - 6), textX, y + 12,
                selected.author().isEmpty() ? MUTED : ACCENT, false);
        graphics.drawString(font, beds, textX + textW - bedsW, y + 12, MUTED, false);
        detailsCut = font.width(shownName()) > textW - sizeW - 6 || font.width(credit()) > textW - bedsW - 6;
    }

    /** "Tavern", or "Tavern (Birch)" in another wood. */
    private String shownName() {
        return ready() && picked.swap() != null && !picked.swap().plain() ? picked.blueprint().name() : selected.name();
    }

    private String credit() {
        return selected.author().isEmpty() ? Tr.s("screen.dynamicvillages.builder_desk.no_maker", "Maker not given") : madeBy(selected.author());
    }

    /** {@code text} in lines of a readable width, for a hover. */
    private List<Component> wrapped(String text, ChatFormatting color) {
        List<Component> out = new ArrayList<>();
        font.getSplitter().splitLines(text, 200, net.minecraft.network.chat.Style.EMPTY)
                .forEach(line -> out.add(Component.literal(line.getString()).withStyle(color)));
        return out;
    }

    // =========================================================================
    // Tooltips and input
    // =========================================================================

    @Nullable
    List<Component> tooltip(int mouseX, int mouseY) {
        if (!listShown() && preview.overLayers(mouseX, mouseY)) return preview.layersTooltip();
        Boolean side = switchAt(mouseX, mouseY);
        if (side != null) {
            return side ? BuilderWords.tip(switchLabel(true), Tr.s("screen.dynamicvillages.builder_desk.blocks_side_tip", "Every block this building takes,\nand which of them the village has."))
                    : BuilderWords.tip(switchLabel(false), Tr.s("screen.dynamicvillages.builder_desk.picture_tip", "The building from all sides."));
        }
        if (listShown()) {
            List<Component> block = blockList.tooltip(mouseX, mouseY);
            if (block != null) return block;
        }
        if (inside(mouseX, mouseY, viewLeft(), detailsTop(), right - viewLeft(), buttonY() - detailsTop())) {
            if (notice != null && System.currentTimeMillis() < noticeUntil) return wrapped(notice, ChatFormatting.WHITE);
            if (selected != null && detailsCut) {
                List<Component> out = wrapped(shownName(), ChatFormatting.WHITE);
                out.addAll(wrapped(credit(), ChatFormatting.GRAY));
                return out;
            }
        }
        int width = packW() - 12;
        if (inside(mouseX, mouseY, left + 6, folderY(), width, BUTTON_H)) {
            return BuilderWords.tip(folderLabel(),
                    Tr.s("screen.dynamicvillages.builder_desk.open_themes_tip", "Make a folder in it for your theme and\nput building files inside. Open the desk\nagain and your theme shows up here."));
        }
        if (inside(mouseX, mouseY, mapX(), buttonY(), buttonW(), BUTTON_H)) {
            List<Component> out = BuilderWords.tip(mapLabel(),
                    Tr.s("screen.dynamicvillages.builder_desk.show_on_map_tip", "Opens the Build tab with this building\non your village map, ready to place."));
            whyNot(out);
            return out;
        }
        if (inside(mouseX, mouseY, worldX(), buttonY(), buttonW(), BUTTON_H)) {
            List<Component> out = BuilderWords.tip(worldLabel(),
                    Tr.s("screen.dynamicvillages.builder_desk.themes_world_tip", "Gives you a plan to hold in your hand.\nLook at the ground to see the building there."));
            whyNot(out);
            return out;
        }
        BlueprintThemes.Theme theme = packAt(mouseX, mouseY);
        if (theme != null) {
            List<Component> out = new ArrayList<>();
            out.add(Component.literal(theme.name()));
            if (!theme.author().isEmpty()) out.add(gray(madeBy(theme.author())));
            out.add(gray(theme.where().equals("Test folder") ? Tr.s("screen.dynamicvillages.builder_desk.from_folder", "From your themes folder") : Tr.s("screen.dynamicvillages.builder_desk.from_game", "Comes with the game")));
            return out;
        }
        return null;
    }

    private static Component gray(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    private static Component red(String text) {
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    @Nullable
    private BlueprintThemes.Theme packAt(double mouseX, double mouseY) {
        int x = left + 6, width = packW() - 12 - (packMaxScroll() > 0 ? 6 : 0);
        if (mouseY < packTop() || mouseY >= packBottom()) return null;
        int y = packTop() - packScroll;
        for (BlueprintThemes.Theme theme : themes.themes()) {
            if (inside(mouseX, mouseY, x, y, width, PACK_H)) return theme;
            y += PACK_H + 2;
        }
        return null;
    }

    @Nullable
    private BlueprintThemes.Building buildingAt(double mouseX, double mouseY) {
        List<Row> rows = rows();
        int x = listLeft() + 6, width = listRight() - listLeft() - 12 - (buildingMaxScroll(rows.size()) > 0 ? 6 : 0);
        if (mouseY < listTop() || mouseY >= bottom - 6) return null;
        int y = listTop() - buildingScroll;
        for (Row row : rows) {
            if (inside(mouseX, mouseY, x, y, width, ROW_H)) return row.building();
            y += ROW_H + 2;
        }
        return null;
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            Boolean side = switchAt(mouseX, mouseY);
            if (side != null) {
                blocks = side;
                return true;
            }
            if (listShown() ? blockList.mouseClicked(mouseX, mouseY) : preview.clickLayers(mouseX, mouseY)) return true;
            if (inside(mouseX, mouseY, left + 6, folderY(), packW() - 12, BUTTON_H)) {
                openFolder();
                return true;
            }
            if (inside(mouseX, mouseY, mapX(), buttonY(), buttonW(), BUTTON_H)) {
                showOnMap();
                return true;
            }
            if (inside(mouseX, mouseY, worldX(), buttonY(), buttonW(), BUTTON_H)) {
                previewInWorld();
                return true;
            }
            BlueprintThemes.Theme theme = packAt(mouseX, mouseY);
            if (theme != null) {
                pickTheme(theme);
                return true;
            }
            BlueprintThemes.Building building = buildingAt(mouseX, mouseY);
            if (building != null) {
                pickBuilding(building);
                return true;
            }
        }
        return !listShown() && preview.beginDrag(mouseX, mouseY, button);
    }

    boolean mouseDragged(double mouseY, int button, double dragX, double dragY) {
        return blockList.mouseDragged(mouseY) || preview.drag(button, dragX, dragY);
    }

    boolean mouseReleased(int button) {
        return blockList.mouseReleased() | preview.endDrag(button);
    }

    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        int step = (int) Math.round(scrollY * 14);
        if (mouseX >= left && mouseX < packRight()) {
            packScroll = Math.max(0, packScroll - step);
            return true;
        }
        if (mouseX >= listLeft() && mouseX < listRight()) {
            buildingScroll = Math.max(0, buildingScroll - step);
            return true;
        }
        if (listShown()) return blockList.mouseScrolled(mouseX, mouseY, scrollY);
        // Shift + scroll moves the Layers one layer; plain scroll zooms (as on the village map).
        if (Screen.hasShiftDown() && preview.shown() != null && preview.contains(mouseX, mouseY)) {
            preview.layerStep(scrollY > 0 ? 1 : -1);
            return true;
        }
        return preview.zoomAt(mouseX, mouseY, scrollY);
    }
}
