package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.BardTrackPreview;
import com.alex.test.ui.GenericSettingsMenu;
import com.alex.test.network.GenericSettingsPayloads;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.SettingsSchema;
import com.alex.test.village.villagers.settings.SettingsText;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Renders generic profession settings in the same style as the hand-written
 * settings screens, one tab per section. The Tradesman has its own window
 * ({@link TradesmanSettingsScreen}, 12-28), on the same menu.
 */
public final class GenericSettingsScreen extends AbstractContainerScreen<GenericSettingsMenu> {

    private static final int WIDTH = 302;
    private static final int HEIGHT = 205;
    private static final int CONTENT_X = 8;
    private static final int TAB_Y = 24;
    private static final int TAB_H = 23;
    private static final int TAB_GAP = 5;
    private static final int LIST_TOP = 57;
    private static final int LIST_BOTTOM = 195;
    private static final int ROW_HEIGHT = 23;
    private static final int SCROLLBAR_BOTTOM_PADDING = 3;
    private static final int BODY = 0xFF242424;
    private static final int INSET = 0xFF111111;
    private static final int BORDER = 0xFF121212;
    private static final int TAB_BORDER = 0xFF3B3B3B;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int GREEN = 0xFF30D158;
    private static final int RED = 0xFFFF453A;
    /** A value that is allowed but risky ({@link SettingsSchema.Row#warnsBelow}). */
    private static final int WARN = 0xFFFFD60A;
    private static final int ROW = 0xFF292929;
    private static final int ROW_HOVER = 0xFF383838;
    private static final int TAB_SELECTED = 0xFF3B4E3E;
    private static final int ACCENT = 0xFF6BAF72;
    private static final int BUTTON = 0xFF3B3B3B;

    private int activeTab;
    private int[] sectionScroll;
    private boolean draggingScrollbar;
    /** A tab drawn by hand: the Bard's Music, the Cook's Menu (null for other jobs); the other tabs stay plain lists. */
    @Nullable private final SettingsPage ownPage;

    /** The window for this villager's job: the Tradesman has one of its own. */
    public static AbstractContainerScreen<GenericSettingsMenu> windowFor(GenericSettingsMenu menu, Inventory inventory, Component title) {
        return menu.schema().profession() == Profession.TRADESMAN
                ? new TradesmanSettingsScreen(menu, inventory, title) : new GenericSettingsScreen(menu, inventory, title);
    }

    public GenericSettingsScreen(GenericSettingsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        ownPage = SettingsPage.of(menu);
        imageWidth = WIDTH;
        imageHeight = pageHeight();
        titleLabelX = 10;
        titleLabelY = 9;
        inventoryLabelY = -1000;
        sectionScroll = new int[menu.sectionCount()];
    }

    @Override
    protected void init() {
        imageHeight = pageHeight();
        super.init();
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        panel(graphics, leftPos, topPos, WIDTH, imageHeight);

        stepTabWidths();
        for (int i = 0; i < menu.sectionCount(); i++) {
            tab(graphics, tabX(i), topPos + TAB_Y, tabWidth(i),
                    menu.section(i).title(), i == activeTab, mouseX, mouseY);
        }
        if (onOwnPage()) {
            ownPage.render(graphics, font, leftPos, topPos, mouseX, mouseY);
            renderTabTooltip(graphics, mouseX, mouseY);
            return;
        }

        graphics.fill(
                leftPos + CONTENT_X, topPos + LIST_TOP - 2,
                leftPos + WIDTH - 8, topPos + LIST_BOTTOM,
                INSET);

        List<GenericSettingsMenu.RowLine> lines = menu.linesForSection(activeTab);
        int scroll = currentScroll();
        int visibleRows = visibleRows();
        int rowX = leftPos + 10;
        int rowWidth = rowWidth();
        for (int visible = 0; visible < visibleRows; visible++) {
            int index = scroll + visible;
            if (index >= lines.size()) break;
            int rowY = topPos + LIST_TOP + visible * ROW_HEIGHT;
            GenericSettingsMenu.RowLine line = lines.get(index);
            if (line.isHeader()) {
                SettingsHeading.draw(graphics, font, rowX, rowY, rowWidth, line.label());
            } else if (isStepper(line)) {
                stepperRow(graphics, rowX, rowY, rowWidth, line, mouseX, mouseY);
            } else {
                toggleRow(graphics, rowX, rowY, rowWidth, line, mouseX, mouseY);
            }
        }

        int maxScroll = maxScroll();
        if (maxScroll > 0) {
            int x = leftPos + WIDTH - 14;
            int height = LIST_BOTTOM - LIST_TOP - SCROLLBAR_BOTTOM_PADDING;
            graphics.fill(x, topPos + LIST_TOP, x + 4, topPos + LIST_TOP + height, 0xFF333333);
            int thumbHeight = Math.max(18, height * visibleRows / lines.size());
            int thumbY = topPos + LIST_TOP + (height - thumbHeight) * scroll / maxScroll;
            graphics.fill(x, thumbY, x + 4, thumbY + thumbHeight, 0xFF888888);
        }
        renderRowTooltip(graphics, mouseX, mouseY);
        renderTabTooltip(graphics, mouseX, mouseY);
    }

    private boolean onOwnPage() {
        return ownPage != null && activeTab == ownPage.section();
    }

    /** The window's height for the open tab: a hand-drawn one is taller than the plain lists. */
    private int pageHeight() {
        return onOwnPage() ? ownPage.height() : HEIGHT;
    }

    /** Opens a tab; a tab of another height re-centres the window, as the hand-drawn pages are taller. */
    @Override
    protected void containerTick() {
        super.containerTick();
        if (ownPage == null) return;
        // The Music tab's track preview plays only while its row is on screen (round 7, 10-24).
        if (onOwnPage()) ownPage.tick();
        else BardTrackPreview.stop();
    }

    @Override
    public void removed() {
        // Every way the window goes (Esc, E, walking away, another screen) ends up here.
        BardTrackPreview.stop();
        super.removed();
    }

    private void showTab(int tab) {
        if (tab != activeTab) BardTrackPreview.stop();
        activeTab = tab;
        int wanted = pageHeight();
        if (wanted == imageHeight) return;
        imageHeight = wanted;
        topPos = (height - imageHeight) / 2;
    }

    private void tab(
            GuiGraphics graphics, int x, int y, int width, String label,
            boolean selected, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width
                && mouseY >= y && mouseY < y + TAB_H;
        int color = selected ? TAB_SELECTED : hovered ? ROW_HOVER : ROW;
        graphics.fill(x, y, x + width, y + TAB_H, TAB_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + TAB_H, color);
        if (selected) graphics.fill(x + 1, y + TAB_H - 2, x + width - 1, y + TAB_H, ACCENT);
        // An item icon like the guard's tabs, then the name.
        int textRoom = width - TAB_TEXT_X - TAB_TEXT_PAD;
        if (textRoom < font.width("...") + 4) {
            // Folded down to its icon (see tabTargets): the icon centred, the name on hover.
            graphics.renderFakeItem(new ItemStack(SettingsTabIcons.iconFor(menu.schema().profession(), label)),
                    x + (width - 16) / 2, y + (TAB_H - 16) / 2);
            return;
        }
        graphics.renderFakeItem(new ItemStack(SettingsTabIcons.iconFor(menu.schema().profession(), label)),
                x + 4, y + (TAB_H - 16) / 2);
        // Scissored, so a name is uncovered as its tab glides open rather than jumping in.
        graphics.enableScissor(x + TAB_TEXT_X, y, x + width - TAB_TEXT_PAD, y + TAB_H);
        String shown = SettingsText.sectionTitle(menu.schema(), label);
        graphics.drawString(font, fit(shown, Math.max(textRoom, font.width(shown))), x + TAB_TEXT_X, y + 8,
                TEXT, false);
        graphics.disableScissor();
    }

    // -------------------------------------------------------------------------
    // Tab layout. Four tabs split evenly left about 40 pixels for each name, so
    // "Behaviour" showed as "Beha...". Now the tabs share the row three ways,
    // whichever is the first that shows every name in full:
    //   1. evenly, when every name fits that way (most screens, as before);
    //   2. each as wide as its own name, the spare room shared out;
    //   3. folded: the open tab as wide as it likes, the others down to their
    //      icons, their names on hover.
    // Widths glide to their new size when another tab is opened.
    // -------------------------------------------------------------------------

    /** Where a tab's name starts, and the room kept after it. */
    private static final int TAB_TEXT_X = 22;
    private static final int TAB_TEXT_PAD = 4;
    /** A tab folded down to its icon. */
    private static final int TAB_FOLDED = 24;
    /** Share of the way to its target width a tab moves each frame (about 150 ms to settle at 60 fps). */
    private static final float TAB_GLIDE = 0.3f;

    /** The widths on screen now; null until the first frame. */
    @Nullable private float[] tabShown;

    /** Where every tab wants to be, for the tab open now. */
    private int[] tabTargets() {
        int count = menu.sectionCount();
        int room = WIDTH - CONTENT_X * 2 - TAB_GAP * (count - 1);
        int[] out = new int[count];
        int[] natural = new int[count];
        int naturalSum = 0;
        int even = room / count;
        boolean evenFits = true;
        for (int i = 0; i < count; i++) {
            natural[i] = font.width(SettingsText.section(menu.schema(), menu.section(i))) + TAB_TEXT_X + TAB_TEXT_PAD;
            naturalSum += natural[i];
            if (natural[i] > even) evenFits = false;
        }
        if (evenFits) {
            java.util.Arrays.fill(out, even);
        } else if (naturalSum <= room) {
            int spare = room - naturalSum;
            for (int i = 0; i < count; i++) out[i] = natural[i] + spare / count + (i < spare % count ? 1 : 0);
        } else {
            int open = room - TAB_FOLDED * (count - 1);
            for (int i = 0; i < count; i++) out[i] = i == activeTab ? open : TAB_FOLDED;
        }
        return out;
    }

    /** One frame of the glide; snaps once a tab is within a pixel of its target. */
    private void stepTabWidths() {
        int[] target = tabTargets();
        if (tabShown == null || tabShown.length != target.length) {
            tabShown = new float[target.length];
            for (int i = 0; i < target.length; i++) tabShown[i] = target[i];
            return;
        }
        for (int i = 0; i < target.length; i++) {
            float gap = target[i] - tabShown[i];
            tabShown[i] = Math.abs(gap) < 1f ? target[i] : tabShown[i] + gap * TAB_GLIDE;
        }
    }

    private int tabWidth(int index) {
        return tabShown == null ? tabTargets()[index] : Math.round(tabShown[index]);
    }

    private int tabX(int index) {
        int x = leftPos + CONTENT_X;
        for (int i = 0; i < index; i++) x += tabWidth(i) + TAB_GAP;
        return x;
    }

    /** The tab under the mouse, or -1. */
    private int tabAt(double mouseX, double mouseY) {
        if (mouseY < topPos + TAB_Y || mouseY >= topPos + TAB_Y + TAB_H) return -1;
        for (int i = 0; i < menu.sectionCount(); i++) {
            int x = tabX(i);
            if (mouseX >= x && mouseX < x + tabWidth(i)) return i;
        }
        return -1;
    }

    /** A tab's name on hover when the tab cannot show all of it. */
    private void renderTabTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int hovered = tabAt(mouseX, mouseY);
        if (hovered < 0) return;
        String label = SettingsText.section(menu.schema(), menu.section(hovered));
        if (font.width(label) <= tabWidth(hovered) - TAB_TEXT_X - TAB_TEXT_PAD) return;
        SettingsTooltip.render(graphics, font, label, mouseX, mouseY);
    }

    private void toggleRow(
            GuiGraphics graphics, int x, int y, int width,
            GenericSettingsMenu.RowLine line, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width
                && mouseY >= y && mouseY < y + 20;
        graphics.fill(x, y, x + width, y + 20, hovered ? 0xFF303030 : 0xFF282828);
        Item icon = entryItem(line);
        int labelX = x + 7;
        if (icon != null) {
            graphics.renderItem(new ItemStack(icon), x + 4, y + 2);
            labelX = x + 24;
        }
        graphics.drawString(font, fit(line.label(), width - 78 - (labelX - x - 7)), labelX, y + 6, TEXT, false);

        boolean enabled = line.boolValue();
        // The last entry on in a keep-one list is greyed: it cannot be switched off.
        boolean locked = lockedOn(line);
        int switchX = x + width - 43;
        int switchColor = locked ? LOCKED : enabled ? GREEN : 0xFF71312E;
        graphics.fill(switchX, y + 4, switchX + 34, y + 16, switchColor);
        int knobX = enabled ? switchX + 22 : switchX + 2;
        graphics.fill(knobX, y + 5, knobX + 10, y + 15, locked ? 0xFFB0B0B0 : 0xFFFFFFFF);
        graphics.drawString(font, enabled ? Tr.s("screen.dynamicvillages.settings.on", "ON")
                : Tr.s("screen.dynamicvillages.settings.off", "OFF"), switchX - 24, y + 6,
                locked ? 0xFF8A8A8A : enabled ? GREEN : RED, false);
    }

    private static final int LOCKED = 0xFF4B5E4B;

    /** The last entry still on in a {@code keepingOne} list (the server refuses switching it off too). */
    private boolean lockedOn(GenericSettingsMenu.RowLine line) {
        if (!line.row().keepsOne() || line.entryId() == null || !line.boolValue()) return false;
        for (GenericSettingsMenu.RowLine other : menu.linesForSection(activeTab)) {
            if (other.boolValue() && other.row().settingId().equals(line.row().settingId())
                    && !line.entryId().equals(other.entryId())) return false;
        }
        return true;
    }

    private void stepperRow(
            GuiGraphics graphics, int x, int y, int width,
            GenericSettingsMenu.RowLine line, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width
                && mouseY >= y && mouseY < y + 20;
        graphics.fill(x, y, x + width, y + 20, hovered ? 0xFF303030 : 0xFF282828);
        int[] layout = stepperLayout(line, x, width);
        int minusX = layout[0];
        int valueX = layout[1];
        int valueWidth = layout[2];
        int plusX = layout[3];
        boolean warns = line.row().kind() == SettingsSchema.RowKind.NUMERIC_STEPPER && line.row().warns(line.intValue());
        graphics.drawString(font, fit(line.label(), minusX - x - 12 - (warns ? 8 : 0)), x + 7, y + 6, TEXT, false);

        graphics.fill(minusX, y + 3, minusX + 18, y + 17, BUTTON);
        graphics.fill(plusX, y + 3, plusX + 18, y + 17, BUTTON);
        graphics.drawString(font, "-", minusX + 7, y + 6, TEXT, false);
        graphics.drawString(font, "+", plusX + 6, y + 6, TEXT, false);

        String value = line.row().kind() == SettingsSchema.RowKind.CHOICE
                ? SettingsText.option(menu.schema(), line.row(), line.row().tierNames().get(Math.clamp(line.intValue(),
                        0, line.row().tierNames().size() - 1)))
                : line.row().ticksAsSeconds() ? seconds(line.intValue())
                : Integer.toString(line.intValue());
        graphics.drawString(font, value, valueX + (valueWidth - font.width(value)) / 2, y + 6, warns ? WARN : TEXT, false);
        // allowed, but risky: a yellow mark by the buttons
        if (warns) graphics.drawString(font, "!", minusX - 7, y + 6, WARN, false);
    }

    /** Ticks as seconds with at most one decimal: 60 is "3s", 50 is "2.5s". */
    private static String seconds(int ticks) {
        int tenths = Math.round(ticks / 2f);
        return tenths % 10 == 0 ? tenths / 10 + "s" : tenths / 10 + "." + tenths % 10 + "s";
    }

    /**
     * {minusX, valueX, valueWidth, plusX} for a stepper row. A choice row's value
     * area is as wide as its longest option, so words never run under the buttons.
     */
    private int[] stepperLayout(GenericSettingsMenu.RowLine line, int x, int width) {
        int valueWidth = 30;
        if (line.row().kind() == SettingsSchema.RowKind.CHOICE) {
            for (String option : line.row().tierNames()) {
                valueWidth = Math.max(valueWidth,
                        font.width(SettingsText.option(menu.schema(), line.row(), option)) + 8);
            }
        }
        int plusX = x + width - 23;
        int valueX = plusX - 3 - valueWidth;
        int minusX = valueX - 3 - 18;
        return new int[]{minusX, valueX, valueWidth, plusX};
    }

    /**
     * The item a "products" or miner's "wanted ores" allow-list entry names
     * (their ids are vanilla item paths), or null. Other allow-lists hold mob
     * and block ids, some of which share a name with an item, so only item
     * lists get icons.
     */
    @Nullable
    private static Item entryItem(GenericSettingsMenu.RowLine line) {
        if (line.row().kind() != SettingsSchema.RowKind.ALLOW_LIST || line.entryId() == null) return null;
        String setting = line.row().settingId();
        if (!"products".equals(setting)
                && !com.alex.test.village.villagers.miner.settings.MinerSettingsSchema.WANTED_ORES.equals(setting)) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(line.entryId());
        if (id == null) return null;
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
        return item == Items.AIR ? null : item;
    }

    /** Wrapped hover text for the row under the mouse, from the schema row's description. */
    private void renderRowTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int rowX = leftPos + 10;
        int rowWidth = rowWidth();
        if (mouseX < rowX || mouseX >= rowX + rowWidth
                || mouseY < topPos + LIST_TOP || mouseY >= topPos + LIST_BOTTOM) return;
        int offset = (mouseY - topPos - LIST_TOP) / ROW_HEIGHT;
        if ((mouseY - topPos - LIST_TOP) % ROW_HEIGHT >= 20) return;
        List<GenericSettingsMenu.RowLine> lines = menu.linesForSection(activeTab);
        int index = currentScroll() + offset;
        if (index >= lines.size()) return;
        GenericSettingsMenu.RowLine line = lines.get(index);
        if (line.isHeader()) return;
        String description = SettingsText.description(menu.schema(), line.row());
        if (line.entryId() != null) {
            for (SettingsSchema.AllowListEntry entry : line.row().allowListEntries()) {
                if (entry.id().equals(line.entryId()) && !entry.description().isEmpty()) {
                    description = SettingsText.entryDescription(menu.schema(), line.row(), entry);
                    break;
                }
            }
        }
        if (lockedOn(line)) {
            description += (description.isEmpty() ? "" : "\n")
                    + Tr.s("screen.dynamicvillages.settings.keep_one", "Keep at least one on:\nthis is the last one.");
        }
        SettingsTooltip.render(graphics, font, description, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int clicked = tabAt(mouseX, mouseY);
            if (clicked >= 0) {
                showTab(clicked);
                return true;
            }
        }
        // Before the scrollbar: a hand-drawn tab's lines are many, but this screen draws no list or scrollbar for it.
        if (onOwnPage()) {
            if (button == 0 && ownPage.mouseClicked(leftPos, topPos, mouseX, mouseY)) return true;
            return super.mouseClicked(mouseX, mouseY, button);
        }

        if (button == 0 && maxScroll() > 0 && insideScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            updateScrollFromMouse(mouseY);
            return true;
        }

        int rowX = leftPos + 10;
        int rowWidth = rowWidth();
        if (button == 0 && mouseX >= rowX && mouseX < rowX + rowWidth
                && mouseY >= topPos + LIST_TOP && mouseY < topPos + LIST_BOTTOM) {
            List<GenericSettingsMenu.RowLine> lines = menu.linesForSection(activeTab);
            int index = currentScroll() + ((int) mouseY - topPos - LIST_TOP) / ROW_HEIGHT;
            if (index < lines.size()) {
                GenericSettingsMenu.RowLine line = lines.get(index);
                if (line.isHeader()) return true;
                if (isStepper(line)) {
                    int[] layout = stepperLayout(line, rowX, rowWidth);
                    int minusX = layout[0];
                    int plusX = layout[3];
                    int step = line.row().stepInt();
                    int next = line.intValue();
                    if (mouseX >= minusX && mouseX < minusX + 18) {
                        next -= step;
                    } else if (mouseX >= plusX && mouseX < plusX + 18) {
                        next += step;
                    }
                    if (next != line.intValue()) {
                        menu.setIntClient(activeTab, index, next);
                        sendUpdate(activeTab, index);
                        return true;
                    }
                } else {
                    if (lockedOn(line)) return true;
                    menu.setBoolClient(activeTab, index, !line.boolValue());
                    sendUpdate(activeTab, index);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void sendUpdate(int sectionIndex, int lineIndex) {
        GenericSettingsMenu.RowLine line = menu.line(sectionIndex, lineIndex);
        PacketDistributor.sendToServer(new GenericSettingsPayloads.Update(
                menu.villagerId(), line.row().settingId(), line.encodeValue()));
    }

    private static boolean isStepper(GenericSettingsMenu.RowLine line) {
        return line.row().kind() == SettingsSchema.RowKind.NUMERIC_STEPPER
                || line.row().kind() == SettingsSchema.RowKind.CHOICE;
    }

    @Override
    public boolean mouseDragged(
            double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingScrollbar) {
            updateScrollFromMouse(mouseY);
            return true;
        }
        if (button == 0 && onOwnPage() && ownPage.mouseDragged(topPos, mouseY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        if (button == 0 && ownPage != null && ownPage.mouseReleased()) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(
            double mouseX, double mouseY, double scrollX, double scrollY) {
        if (onOwnPage()) {
            if (ownPage.mouseScrolled(leftPos, topPos, mouseX, mouseY, scrollY)) return true;
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        if (mouseX >= leftPos + CONTENT_X
                && mouseX < leftPos + WIDTH - 8
                && mouseY >= topPos + LIST_TOP && mouseY < topPos + LIST_BOTTOM) {
            setCurrentScroll(Math.max(0, Math.min(maxScroll(), currentScroll() + (scrollY < 0 ? 1 : -1))));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
    }

    private int visibleRows() {
        return (LIST_BOTTOM - LIST_TOP) / ROW_HEIGHT;
    }

    private int maxScroll() {
        return Math.max(0, menu.linesForSection(activeTab).size() - visibleRows());
    }

    private int rowWidth() {
        return maxScroll() > 0 ? WIDTH - 26 : WIDTH - 20;
    }

    private int currentScroll() {
        return sectionScroll[activeTab];
    }

    private void setCurrentScroll(int value) {
        sectionScroll[activeTab] = value;
    }

    private boolean insideScrollbar(double mouseX, double mouseY) {
        return mouseX >= leftPos + WIDTH - 16 && mouseX < leftPos + WIDTH - 8
                && mouseY >= topPos + LIST_TOP && mouseY < topPos + LIST_BOTTOM;
    }

    private void updateScrollFromMouse(double mouseY) {
        int maxScroll = maxScroll();
        if (maxScroll <= 0) return;
        int rowCount = menu.linesForSection(activeTab).size();
        int trackY = topPos + LIST_TOP;
        int trackHeight = LIST_BOTTOM - LIST_TOP - SCROLLBAR_BOTTOM_PADDING;
        int thumbHeight = Math.max(18, trackHeight * visibleRows() / rowCount);
        double t = (mouseY - trackY - thumbHeight / 2.0) / Math.max(1, trackHeight - thumbHeight);
        setCurrentScroll(Math.max(0, Math.min(maxScroll, (int) Math.round(t * maxScroll))));
    }

    private String fit(String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    private void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, BORDER);
        graphics.fill(x, y, x + width, y + height, BODY);
    }
}
