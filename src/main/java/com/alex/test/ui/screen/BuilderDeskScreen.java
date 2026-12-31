package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.BUTTON_HOVER_BORDER;
import static com.alex.test.ui.screen.StorageUi.OUTER;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.ROW;
import static com.alex.test.ui.screen.StorageUi.ROW_HOVER;
import static com.alex.test.ui.screen.StorageUi.ROW_SELECTED;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The Builder's desk: the Builder's own screen, opened from its villager screen.
 * Same frame, palette and header tabs as the storage room screen.
 *
 * <p>Build picks a blueprint and orders it ({@link BuilderDeskBuildTab}), Themes lists the theme
 * packs ({@link BuilderDeskThemesTab}), Projects shows the orders and the blocks each still needs
 * ({@link BuilderDeskProjectsTab}, 10-25), Settings shows the Builder's work settings in place
 * ({@link BuilderDeskSettingsTab}; the separate settings window no longer opens for a Builder).
 * This class draws the frame and header and hands each tab its body.
 */
public final class BuilderDeskScreen extends AbstractContainerScreen<BuilderDeskMenu> {
    static final int PAD = 8, HEADER_H = 28;
    private static final int TAB_GAP = 8, TAB_W = 84, MIN_TAB_W = 64;
    private static String deskTitle() { return Tr.s("screen.dynamicvillages.builder_desk.title", "Builder's desk"); }
    /** Gap around the Build tab in its full window view. */
    private static final int FULL_MARGIN = 4;

    private enum Tab {
        BUILD(() -> Tr.s("screen.dynamicvillages.builder_desk.build", "Build"), Items.SCAFFOLDING),
        THEMES(() -> Tr.s("screen.dynamicvillages.builder_desk.themes", "Themes"), Items.BOOKSHELF),
        PROJECTS(() -> Tr.s("screen.dynamicvillages.builder_desk.projects", "Projects"), Items.WRITABLE_BOOK),
        SETTINGS(() -> Tr.s("screen.dynamicvillages.builder_desk.settings", "Settings"), Items.COMPARATOR);

        final Supplier<String> label;
        final Item icon;

        Tab(Supplier<String> label, Item icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private Tab tab = Tab.BUILD;
    /**
     * Ticks left to decide which tab the desk opens on: Themes for a player with nothing of their own to build, else
     * Build. Nothing shows under the tabs meanwhile; the look through the folders is a matter of a tick or two.
     */
    private int deciding = 10;
    private final BuilderDeskBuildTab build;
    private final BuilderDeskSettingsTab settings;
    private final BuilderDeskThemesTab themes;
    private final BuilderDeskProjectsTab projects;
    private final DeskMemory.Swaps swaps;

    public BuilderDeskScreen(BuilderDeskMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 600;
        imageHeight = 350;
        titleLabelY = -1000;
        inventoryLabelY = -1000;
        // As this Builder's desk was left, except what a plan brings back.
        DeskMemory.Desk before = DeskMemory.of(menu.villagerUuid());
        swaps = before == null ? new DeskMemory.Swaps() : before.swaps();
        build = new BuilderDeskBuildTab(menu, before == null ? null : before.build(), swaps);
        settings = new BuilderDeskSettingsTab(menu);
        projects = new BuilderDeskProjectsTab(menu, new BuilderDeskProjectsTab.Desk() {
            @Override public void showOnMap(VillageModelView.Look place) {
                build.lookAt(place);
                open(Tab.BUILD);
            }
            @Override public boolean mayLeaveCopy() {
                return BuilderDeskScreen.this.mayLeaveCopy();
            }
            @Override public void buildAgain(String name, byte[] file) {
                build.buildAgain(name, file);
                open(Tab.BUILD);
            }
        });
        if (before != null) {
            projects.select(before.order());
            if (!build.broughtAlong()) {
                tab = Tab.values()[before.tab()];
                deciding = 0;
            }
        }
        // The new order, picked, with what the server said about it.
        build.onOrdered((order, message) -> {
            build.setFullView(false);
            build.releaseGpu();
            tab = Tab.PROJECTS;
            projects.select(order);
            projects.notice(true, message);
        });
        // Show on map: the Build tab takes the theme building, with the village map showing.
        themes = new BuilderDeskThemesTab(menu, before == null ? null : before.themes(), swaps, (entry, blueprint, materials, guess, prepared, swap) -> {
            build.showTheme(entry, blueprint, materials, guess, prepared, swap);
            tab = Tab.BUILD;
        }, this::mayLeaveCopy);
    }

    /** False when the Build tab has a copy that is not saved: the open tab says so, and its next click goes on. */
    private boolean mayLeaveCopy() {
        if (!build.keepsCopy()) return true;
        notice(false, BuilderDeskBuildTab.unsavedElsewhere());
        return false;
    }

    /** Esc or E. A copy that is not saved yet asks once, on its own tab; the second time closes the desk. */
    @Override public void onClose() {
        if (build.keepsCopy()) {
            open(Tab.BUILD);
            return;
        }
        super.onClose();
    }

    @Override protected void init() {
        imageWidth = Math.min(600, width - 16);
        imageHeight = Math.min(350, height - 16);
        super.init();
        // After another screen (a recipe viewer) lay over the desk: that closed it, see removed().
        build.reopen();
        themes.reopen();
        EditBox search = addRenderableWidget(new EditBox(font, 0, 0, BuilderDeskBuildTab.LIST_W - 12, 16,
                Component.literal(Tr.s("screen.dynamicvillages.builder_desk.search_blueprints", "Search blueprints"))));
        search.setHint(Component.literal(Tr.s("screen.dynamicvillages.builder_desk.search", "Search...")));
        search.setMaxLength(64);
        build.attach(font, search);
        // The name a copied building is saved under; the Build tab places and shows it.
        EditBox name = addRenderableWidget(new EditBox(font, 0, 0, 160, 16, Component.literal(Tr.s("screen.dynamicvillages.builder_desk.name_box", "Name of the copy"))));
        name.setMaxLength(48);
        name.visible = false;
        build.attachName(name);
        // The new name of a copy that is renamed.
        EditBox newName = addRenderableWidget(new EditBox(font, 0, 0, 100, 16, Component.literal(Tr.s("screen.dynamicvillages.builder_desk.rename_box", "New name of the copy"))));
        newName.setMaxLength(48);
        newName.visible = false;
        build.attachRename(newName, this::setFocused);
        themes.attach(searchBox(Tr.s("screen.dynamicvillages.builder_desk.search_themes", "Search theme buildings")));
        projects.attach(searchBox(Tr.s("screen.dynamicvillages.builder_desk.search_orders", "Search orders")));
    }

    /** A search box its tab places, and shows while the tab does. */
    private EditBox searchBox(String name) {
        EditBox box = addRenderableWidget(new EditBox(font, 0, 0, 100, 16, Component.literal(name)));
        box.setHint(Component.literal(Tr.s("screen.dynamicvillages.builder_desk.search", "Search...")));
        box.setMaxLength(64);
        box.visible = false;
        return box;
    }

    /** The desk opens on Themes while the player has no file and no copy, and brought nothing along. */
    private void decide() {
        if (deciding == 0) return;
        deciding--;
        Boolean empty = build.empty();
        if (empty == null) return;
        deciding = 0;
        if (empty) tab = Tab.THEMES;
    }

    private void open(Tab target) {
        deciding = 0;
        // The village model's GPU buffers go when the Build tab is left.
        if (tab == Tab.BUILD && target != Tab.BUILD) build.releaseGpu();
        tab = target;
    }

    @Override protected void containerTick() {
        super.containerTick();
        build.tick();
        decide();
        themes.tick();
        if (tab == Tab.PROJECTS) projects.tick();
    }

    @Override public void removed() {
        super.removed();
        // Stops file reading and drops the preview's recorded blocks.
        build.close();
        themes.close();
        // Closed before it chose a tab: there is nothing to remember yet.
        if (deciding > 0) return;
        DeskMemory.keep(menu.villagerUuid(), new DeskMemory.Desk(tab.ordinal(), build.memory(), themes.memory(), projects.pickedOrder(), swaps));
    }

    // =========================================================================
    // Layout
    // =========================================================================

    /** The Build tab covers the whole window: a recipe viewer that puts its list beside the desk finds no room then. */
    private boolean wholeWindow() { return tab == Tab.BUILD && build.fullView(); }
    @Override public int getGuiLeft() { return wholeWindow() ? 0 : super.getGuiLeft(); }
    @Override public int getGuiTop() { return wholeWindow() ? 0 : super.getGuiTop(); }
    @Override public int getXSize() { return wholeWindow() ? width : super.getXSize(); }
    @Override public int getYSize() { return wholeWindow() ? height : super.getYSize(); }

    private int tabsRight() {
        return leftPos + imageWidth - PAD;
    }

    /** Closer together in a narrow window, so "Projects" still fits on its tab. */
    private int tabGap() {
        return imageWidth < 440 ? TAB_GAP / 2 : TAB_GAP;
    }

    private int tabWidth() {
        int room = tabsRight() - (leftPos + PAD + 20 + font.width(deskTitle()) + tabGap());
        int count = Tab.values().length;
        return Math.max(MIN_TAB_W, Math.min(TAB_W, (room - (count - 1) * tabGap()) / count));
    }

    private int tabX(Tab target) {
        int count = Tab.values().length;
        int start = tabsRight() - count * tabWidth() - (count - 1) * tabGap();
        return start + target.ordinal() * (tabWidth() + tabGap());
    }

    private int bodyLeft() { return leftPos + PAD; }
    private int bodyTop() { return topPos + HEADER_H; }
    private int bodyRight() { return leftPos + imageWidth - PAD; }
    private int bodyBottom() { return topPos + imageHeight - PAD; }

    // =========================================================================
    // Rendering
    // =========================================================================

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        themes.setVisible(tab == Tab.THEMES);
        projects.setVisible(tab == Tab.PROJECTS);
        if (tab == Tab.BUILD && build.fullView()) {
            // The Build tab over the whole window: no frame, header or list. Nothing of the
            // header is drawn first: item icons stay on top of a fill drawn over them.
            graphics.fill(0, 0, width, height, OUTER);
            build.setVisible(true);
            build.render(graphics, FULL_MARGIN, FULL_MARGIN, width - FULL_MARGIN, height - FULL_MARGIN, mouseX, mouseY);
            return;
        }
        int x = leftPos, y = topPos;
        graphics.fill(x - 2, y - 2, x + imageWidth + 2, y + imageHeight + 2, OUTER);
        graphics.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        graphics.renderFakeItem(new ItemStack(Items.BRICKS), x + PAD, y + 6);
        int titleWidth = tabX(Tab.BUILD) - tabGap() - (x + PAD + 20);
        // Just "Builder's desk": the villager's name and level were clutter.
        graphics.drawString(font, StorageUi.trim(font, deskTitle(), titleWidth), x + PAD + 20, y + 10,
                TEXT, false);
        for (Tab target : Tab.values()) {
            int tx = tabX(target), width = tabWidth();
            headerButton(graphics, font, tx, y + 4, width, target.icon, target.label.get(), deciding == 0 && tab == target,
                    inside(mouseX, mouseY, tx, y + 4, width, 20));
        }

        build.setVisible(deciding == 0 && tab == Tab.BUILD);
        if (deciding > 0) return;
        switch (tab) {
            case BUILD -> build.render(graphics, bodyLeft(), bodyTop(), bodyRight(), bodyBottom(), mouseX, mouseY);
            case THEMES -> themes.render(graphics, font, bodyLeft(), bodyTop(), bodyRight(), bodyBottom(), mouseX, mouseY);
            case PROJECTS -> projects.render(graphics, font, bodyLeft(), bodyTop(), bodyRight(), bodyBottom(),
                    mouseX, mouseY);
            case SETTINGS -> settings.render(graphics, font, bodyLeft(), bodyTop(), bodyRight(), bodyBottom(),
                    mouseX, mouseY);
        }
    }

    /** The server's answer to the Blocks list (see {@link BuildOrderClient#orderBlocks}). */
    void orderBlocks(BuildOrderPayloads.OrderBlocksReply reply) {
        projects.answer(reply);
    }

    /** The server's answer to a button (see {@link BuildOrderClient#notice}), on the tab that is open. */
    void notice(boolean ok, String message) {
        switch (tab) {
            case PROJECTS -> projects.notice(ok, message);
            case THEMES -> themes.notice(ok, message);
            // The Settings tab has no line for it: it waits on the Build tab.
            case BUILD, SETTINGS -> build.notice(ok, message);
        }
    }

    /** Every header control looks the same: bordered, icon and label centred, green when selected. */
    static void headerButton(GuiGraphics graphics, Font font, int x, int y, int width, Item icon, String label,
                             boolean selected, boolean hover) {
        graphics.fill(x, y, x + width, y + 20, hover && !selected ? BUTTON_HOVER_BORDER : PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 19, selected ? ROW_SELECTED : hover ? ROW_HOVER : ROW);
        if (selected) graphics.fill(x + 1, y + 17, x + width - 1, y + 19, ACCENT);
        String shown = StorageUi.trim(font, label, width - 24);
        int content = x + (width - 20 - font.width(shown)) / 2;
        graphics.renderFakeItem(new ItemStack(icon), content, y + 2);
        graphics.drawString(font, shown, content + 20, y + 6, TEXT, false);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (deciding > 0) return;
        if (tab == Tab.BUILD) {
            List<Component> lines = build.tooltip(mouseX, mouseY);
            if (lines != null) graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (tab == Tab.THEMES) {
            List<Component> lines = themes.tooltip(mouseX, mouseY);
            if (lines != null) graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (tab == Tab.PROJECTS) {
            List<Component> lines = projects.tooltip(mouseX, mouseY);
            if (lines != null) graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (tab == Tab.SETTINGS) {
            String text = settings.tooltip(mouseX, mouseY);
            if (text != null) SettingsTooltip.render(graphics, font, text, mouseX, mouseY);
        }
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Everything is drawn in screen coordinates by renderBg.
    }

    // =========================================================================
    // Input
    // =========================================================================

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Clicking anywhere else takes the focus off the search box.
        if (getFocused() instanceof EditBox box && !box.isMouseOver(mouseX, mouseY)) setFocused(null);
        // The header is hidden in the full view; the view lies where the tabs would be.
        if (button == 0 && !(tab == Tab.BUILD && build.fullView())) {
            for (Tab target : Tab.values()) {
                if (inside(mouseX, mouseY, tabX(target), topPos + 4, tabWidth(), 20)) {
                    open(target);
                    return true;
                }
            }
            if (deciding > 0) return true;
            if (tab == Tab.SETTINGS && settings.mouseClicked(mouseX, mouseY, button)) return true;
            if (tab == Tab.PROJECTS && projects.mouseClicked(mouseX, mouseY, button)) return true;
        }
        if (tab == Tab.BUILD && build.mouseClicked(mouseX, mouseY, button)) return true;
        if (tab == Tab.THEMES && themes.mouseClicked(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (tab == Tab.BUILD && build.mouseDragged(mouseY, button, dragX, dragY)) return true;
        if (tab == Tab.THEMES && themes.mouseDragged(mouseY, button, dragX, dragY)) return true;
        if (tab == Tab.PROJECTS && projects.mouseDragged(mouseY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (build.mouseReleased(button, mouseX, mouseY)) return true;
        if (themes.mouseReleased(button)) return true;
        if (projects.mouseReleased()) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /**
     * Files dragged from the computer onto the game window go to the Build tab's drop map.
     * The window reports the drop with the mouse moved to where it was let go (Windows does);
     * from another tab that spot means nothing, so the first file just shows on the map.
     */
    @Override public void onFilesDrop(List<Path> paths) {
        boolean spotKnown = tab == Tab.BUILD;
        open(Tab.BUILD);
        double mouseX = minecraft.mouseHandler.xpos() * width / Math.max(1, minecraft.getWindow().getScreenWidth());
        double mouseY = minecraft.mouseHandler.ypos() * height / Math.max(1, minecraft.getWindow().getScreenHeight());
        build.filesDropped(paths, spotKnown, mouseX, mouseY);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab == Tab.BUILD && build.mouseScrolled(mouseX, mouseY, scrollY)) return true;
        if (tab == Tab.THEMES && themes.mouseScrolled(mouseX, mouseY, scrollY)) return true;
        if (tab == Tab.PROJECTS && projects.mouseScrolled(mouseX, mouseY, scrollY)) return true;
        if (tab == Tab.SETTINGS && settings.mouseScrolled(mouseX, mouseY, scrollY)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (tab == Tab.BUILD && build.renameKey(keyCode)) return true;
        // Typing in the search box must not close the screen (E) or trigger other keys.
        if (getFocused() instanceof EditBox box && box.isVisible()
                && keyCode != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            box.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        // Esc goes back from the other woods or colors to the list first.
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (tab == Tab.BUILD ? build.leaveChoices() : tab == Tab.THEMES && themes.leaveChoices())) {
            return true;
        }
        if (tab == Tab.BUILD && deciding == 0) {
            // Esc leaves the full view before it closes the desk; F opens and closes it.
            if (build.fullView() && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                build.setFullView(false);
                return true;
            }
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F) {
                build.setFullView(!build.fullView());
                return true;
            }
            if (build.keyPressed(keyCode)) return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
