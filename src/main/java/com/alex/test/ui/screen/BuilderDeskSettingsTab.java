package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.BuilderDeskPayloads;
import com.alex.test.network.GenericSettingsPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.ui.GenericSettingsMenu;
import com.alex.test.village.villagers.builder.settings.BuilderSettingsSchema;
import com.alex.test.village.villagers.settings.SettingsSchema;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.PANEL_DARK;
import static com.alex.test.ui.screen.StorageUi.ROW;
import static com.alex.test.ui.screen.StorageUi.ROW_HOVER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The desk's Settings tab: the Builder's work settings drawn right here, in place of the
 * separate settings window it used to open. One column per section of the Builder's
 * settings (Behaviour, Buildings); switches and steppers look like the old window's, in
 * the desk's colours. The values come with the desk's opening data; a click changes the
 * value here at once and sends the same {@link GenericSettingsPayloads.Update} the old
 * window sent, which the server now also takes from an open desk.
 */
final class BuilderDeskSettingsTab {
    private static final int ROW_H = 20, ROW_STEP = 22, PAD = 10, SECTION_GAP = 12;
    private static final int GRID_MIN_W = 130, SWITCH_W = 34, STEP_W = 18;
    private static final int ON = 0xFF3FA34D, OFF = 0xFF71312E, KNOB = 0xFFFFFFFF, OFF_TEXT = 0xFFD06A5E;

    /** One drawn line: where it sits and which settings line it shows ({@code line} -1: a caption, {@link #FREE}). */
    private record Cell(int section, int line, int x, int y, int width, @Nullable String caption) {}

    /** {@code Cell.line} of the Free Building switch: not a settings row, drawn for players in Creative only. */
    private static final int FREE = -2;
    private static String freeTip() {
        return Tr.s("screen.dynamicvillages.builder_desk.free_tip", "ON: builds without using any blocks.\nIt still places them one at a time.\nOnly for Creative: leaving Creative\nor logging off switches it off.");
    }

    private final BuilderDeskMenu menu;
    private final List<Cell> cells = new ArrayList<>();
    private int left, top, right, bottom;
    /** How far the rows are scrolled up, and the y each column's last one ends at: a column that fits stands still. */
    private int scroll;
    private int[] ends = {};
    private boolean creative;
    private Font font;

    BuilderDeskSettingsTab(BuilderDeskMenu menu) {
        this.menu = menu;
    }

    private List<List<GenericSettingsMenu.RowLine>> sections() {
        return menu.snapshot().settings();
    }

    private static boolean viewerInCreative() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.isCreative();
    }

    private void layout(Font font, int left, int top, int right, int bottom) {
        boolean creative = viewerInCreative();
        if (this.font == font && left == this.left && top == this.top && right == this.right
                && bottom == this.bottom && creative == this.creative && !cells.isEmpty()) {
            return;
        }
        this.font = font;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.creative = creative;
        cells.clear();
        List<List<GenericSettingsMenu.RowLine>> sections = sections();
        int count = Math.max(1, sections.size());
        int columnW = (right - left - PAD * (count + 1)) / count;
        for (int s = 0; s < sections.size(); s++) {
            int x = left + PAD + s * (columnW + PAD);
            int y = top + PAD + 14; // under the section title
            List<GenericSettingsMenu.RowLine> lines = sections.get(s);
            // Never narrower than a name needs: what doesn't fit under each other is scrolled to.
            int perRow = Math.max(1, (columnW + 4) / (GRID_MIN_W + 4));
            int cellW = (columnW - (perRow - 1) * 4) / perRow;
            int slot = 0;
            SettingsSchema.Row gridRow = null;
            for (int i = 0; i < lines.size(); i++) {
                GenericSettingsMenu.RowLine line = lines.get(i);
                boolean entry = line.entryId() != null;
                if (entry) {
                    if (line.row() != gridRow) {
                        // A list's own name above its switches.
                        if (slot > 0) y += ROW_STEP;
                        gridRow = line.row();
                        slot = 0;
                        cells.add(new Cell(s, -1, x, y, columnW, line.row().label()));
                        y += 12;
                    }
                    int col = slot % perRow;
                    cells.add(new Cell(s, i, x + col * (cellW + 4), y, cellW, null));
                    slot++;
                    if (slot % perRow == 0) y += ROW_STEP;
                } else {
                    if (slot % perRow != 0) y += ROW_STEP;
                    slot = 0;
                    gridRow = null;
                    if (line.isHeader()) {
                        cells.add(new Cell(s, -1, x, y + 2, columnW, line.label()));
                        y += 14;
                    } else {
                        cells.add(new Cell(s, i, x, y, columnW, null));
                        y += ROW_STEP;
                    }
                }
            }
            if (s == 0 && creative) {
                // Under the Behaviour rows.
                if (slot % perRow != 0) y += ROW_STEP;
                cells.add(new Cell(s, FREE, x, y, columnW, null));
            }
        }
        ends = new int[count];
        for (Cell cell : cells) {
            ends[cell.section()] = Math.max(ends[cell.section()], cell.y() + (cell.line() == -1 ? 10 : ROW_H));
        }
    }

    // The section titles stand still; the rows under them scroll.
    private int listTop() { return top + PAD + 12; }
    private int listBottom() { return bottom - 4; }
    private int maxScroll(int section) { return Math.max(0, ends[section] - listBottom()); }

    private int maxScroll() {
        int most = 0;
        for (int s = 0; s < ends.length; s++) most = Math.max(most, maxScroll(s));
        return most;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (font == null || maxScroll() == 0 || !inside(mouseX, mouseY, left, top, right - left, bottom - top)) return false;
        scroll = Math.clamp(scroll - Math.round(scrollY * ROW_STEP), 0, maxScroll());
        return true;
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    void render(GuiGraphics graphics, Font font, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        layout(font, left, top, right, bottom);
        scroll = Math.clamp(scroll, 0, maxScroll());
        graphics.fill(left, top, right, bottom, PANEL_DARK);
        List<List<GenericSettingsMenu.RowLine>> sections = sections();
        if (sections.isEmpty()) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.no_settings", "This Builder has no settings."), (left + right) / 2,
                    (top + bottom) / 2 - 4, MUTED);
            return;
        }
        int count = sections.size();
        int columnW = (right - left - PAD * (count + 1)) / count;
        for (int s = 0; s < count; s++) {
            int x = left + PAD + s * (columnW + PAD);
            graphics.drawString(font, BuilderSettingsSchema.SCHEMA.sections().get(s).title(), x, top + PAD, TEXT, false);
            if (s > 0) graphics.fill(x - PAD / 2 - 1, top + PAD, x - PAD / 2, bottom - PAD, PANEL_BORDER);
        }
        if (maxScroll() > 0) {
            StorageUi.scrollbar(graphics, right - 7, listTop(), listBottom() - listTop(), scroll, maxScroll(),
                    listBottom() - listTop());
        }
        graphics.enableScissor(left, listTop(), right, listBottom());
        for (Cell laid : cells) {
            Cell cell = scrolled(laid);
            if (cell.y() + ROW_H <= listTop() || cell.y() >= listBottom()) continue;
            if (cell.line() == FREE) {
                boolean hover = inside(mouseX, mouseY, cell.x(), cell.y(), cell.width(), ROW_H);
                graphics.fill(cell.x(), cell.y(), cell.x() + cell.width(), cell.y() + ROW_H, hover ? ROW_HOVER : ROW);
                drawSwitch(graphics, font, cell, Tr.s("screen.dynamicvillages.builder_desk.free_building", "Free Building"), !menu.freeBy().isEmpty(), true);
                continue;
            }
            if (cell.line() < 0) {
                graphics.drawString(font, StorageUi.trim(font, cell.caption(), cell.width()), cell.x(), cell.y(),
                        MUTED, false);
                continue;
            }
            GenericSettingsMenu.RowLine line = sections.get(cell.section()).get(cell.line());
            boolean hover = inside(mouseX, mouseY, cell.x(), cell.y(), cell.width(), ROW_H);
            graphics.fill(cell.x(), cell.y(), cell.x() + cell.width(), cell.y() + ROW_H, hover ? ROW_HOVER : ROW);
            if (isStepper(line)) {
                stepper(graphics, font, cell, line);
            } else {
                toggle(graphics, font, cell, line);
            }
        }
        graphics.disableScissor();
    }

    /** The line where it is drawn now. */
    private Cell scrolled(Cell cell) {
        int up = Math.min(scroll, maxScroll(cell.section()));
        return up == 0 ? cell
                : new Cell(cell.section(), cell.line(), cell.x(), cell.y() - up, cell.width(), cell.caption());
    }

    /** The room for a switch's name; {@code words}: ON or OFF stands beside the switch. */
    private static int labelRoom(Cell cell, boolean words) {
        return cell.width() - SWITCH_W - 6 - 12 - (words ? 8 + wordsW() : 0);
    }

    /** ON and OFF take the same room, so a name is not cut anew when the switch flips. */
    private static int wordsW() {
        Font font = Minecraft.getInstance().font;
        return Math.max(18, Math.max(font.width(Tr.s("screen.dynamicvillages.builder_desk.on", "ON")), font.width(Tr.s("screen.dynamicvillages.builder_desk.off", "OFF"))));
    }

    private void toggle(GuiGraphics graphics, Font font, Cell cell, GenericSettingsMenu.RowLine line) {
        // The whole-row switches say ON/OFF; list entries have only the switch (narrow cells).
        drawSwitch(graphics, font, cell, line.label(), line.boolValue(), line.entryId() == null);
    }

    private static void drawSwitch(GuiGraphics graphics, Font font, Cell cell, String label, boolean on, boolean words) {
        int switchX = cell.x() + cell.width() - SWITCH_W - 6;
        graphics.drawString(font, StorageUi.trim(font, label, labelRoom(cell, words)), cell.x() + 6, cell.y() + 6, TEXT,
                false);
        if (words) {
            String word = on ? Tr.s("screen.dynamicvillages.builder_desk.on", "ON") : Tr.s("screen.dynamicvillages.builder_desk.off", "OFF");
            graphics.drawString(font, word, switchX - 6 - wordsW(), cell.y() + 6, on ? ON : OFF_TEXT, false);
        }
        graphics.fill(switchX, cell.y() + 4, switchX + SWITCH_W, cell.y() + 16, on ? ON : OFF);
        int knobX = on ? switchX + SWITCH_W - 12 : switchX + 2;
        graphics.fill(knobX, cell.y() + 5, knobX + 10, cell.y() + 15, KNOB);
    }

    private void stepper(GuiGraphics graphics, Font font, Cell cell, GenericSettingsMenu.RowLine line) {
        int[] layout = stepperLayout(font, line, cell);
        int minusX = layout[0], valueX = layout[1], valueW = layout[2], plusX = layout[3];
        graphics.drawString(font, StorageUi.trim(font, line.label(), minusX - cell.x() - 10), cell.x() + 6,
                cell.y() + 6, TEXT, false);
        int y = cell.y();
        graphics.fill(minusX, y + 3, minusX + STEP_W, y + 17, PANEL_BORDER);
        graphics.fill(plusX, y + 3, plusX + STEP_W, y + 17, PANEL_BORDER);
        graphics.drawString(font, "-", minusX + 7, y + 6, TEXT, false);
        graphics.drawString(font, "+", plusX + 6, y + 6, TEXT, false);
        String value = valueText(line);
        graphics.drawString(font, value, valueX + (valueW - font.width(value)) / 2, y + 6, TEXT, false);
    }

    private static String valueText(GenericSettingsMenu.RowLine line) {
        if (line.row().kind() == SettingsSchema.RowKind.CHOICE) {
            List<String> options = line.row().tierNames();
            return options.get(Math.clamp(line.intValue(), 0, options.size() - 1));
        }
        if (line.row().ticksAsSeconds()) {
            // Ticks as seconds with at most one decimal: 60 is "3s", 50 is "2.5s".
            int tenths = Math.round(line.intValue() / 2f);
            return tenths % 10 == 0 ? tenths / 10 + "s" : tenths / 10 + "." + tenths % 10 + "s";
        }
        return Integer.toString(line.intValue());
    }

    /** {minusX, valueX, valueWidth, plusX}; a choice's value area fits its longest option. */
    private static int[] stepperLayout(Font font, GenericSettingsMenu.RowLine line, Cell cell) {
        int valueW = 30;
        if (line.row().kind() == SettingsSchema.RowKind.CHOICE) {
            for (String option : line.row().tierNames()) valueW = Math.max(valueW, font.width(option) + 8);
        }
        int plusX = cell.x() + cell.width() - STEP_W - 4;
        int valueX = plusX - 3 - valueW;
        int minusX = valueX - 3 - STEP_W;
        return new int[] {minusX, valueX, valueW, plusX};
    }

    private static boolean isStepper(GenericSettingsMenu.RowLine line) {
        return line.row().kind() == SettingsSchema.RowKind.NUMERIC_STEPPER
                || line.row().kind() == SettingsSchema.RowKind.CHOICE;
    }

    // =========================================================================
    // Input and hover text
    // =========================================================================

    @Nullable
    private Cell cellAt(double mouseX, double mouseY) {
        if (mouseY < listTop() || mouseY >= listBottom()) return null;
        for (Cell laid : cells) {
            Cell cell = scrolled(laid);
            if ((cell.line() >= 0 || cell.line() == FREE)
                    && inside(mouseX, mouseY, cell.x(), cell.y(), cell.width(), ROW_H)) {
                return cell;
            }
        }
        return null;
    }

    /** A switch flips on a click anywhere on its row; a stepper moves on its - and + buttons. */
    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || font == null) return false;
        Cell cell = cellAt(mouseX, mouseY);
        if (cell == null) return false;
        if (cell.line() == FREE) {
            // Flipped here at once; the server's Projects message brings the truth back.
            LocalPlayer player = Minecraft.getInstance().player;
            boolean on = menu.freeBy().isEmpty();
            menu.setFreeBy(on && player != null ? player.getGameProfile().getName() : "");
            PacketDistributor.sendToServer(new BuilderDeskPayloads.FreeBuilding(menu.villagerId(), on));
            return true;
        }
        List<GenericSettingsMenu.RowLine> lines = sections().get(cell.section());
        GenericSettingsMenu.RowLine line = lines.get(cell.line());
        GenericSettingsMenu.RowLine changed;
        if (isStepper(line)) {
            int[] layout = stepperLayout(font, line, cell);
            int next = line.intValue();
            if (mouseX >= layout[0] && mouseX < layout[0] + STEP_W) next -= line.row().stepInt();
            else if (mouseX >= layout[3] && mouseX < layout[3] + STEP_W) next += line.row().stepInt();
            next = Math.max(line.row().minInt(), Math.min(line.row().maxInt(), next));
            if (next == line.intValue()) return true;
            changed = new GenericSettingsMenu.RowLine(line.row(), line.entryId(), line.label(), line.boolValue(), next);
        } else {
            changed = new GenericSettingsMenu.RowLine(line.row(), line.entryId(), line.label(), !line.boolValue(),
                    line.intValue());
        }
        lines.set(cell.line(), changed);
        PacketDistributor.sendToServer(new GenericSettingsPayloads.Update(menu.villagerId(),
                changed.row().settingId(), changed.encodeValue()));
        return true;
    }

    /** The hover text of the row under the mouse (the schema's own words, under its name if that is cut), or null. */
    @Nullable
    String tooltip(double mouseX, double mouseY) {
        Cell cell = cellAt(mouseX, mouseY);
        if (cell == null) return null;
        if (cell.line() == FREE) return freeTip();
        GenericSettingsMenu.RowLine line = sections().get(cell.section()).get(cell.line());
        String description = line.row().description();
        if (line.entryId() != null) {
            for (SettingsSchema.AllowListEntry entry : line.row().allowListEntries()) {
                if (entry.id().equals(line.entryId()) && !entry.description().isEmpty()) {
                    description = entry.description();
                    break;
                }
            }
        }
        boolean cut = font.width(line.label()) > (isStepper(line) ? stepperLayout(font, line, cell)[0] - cell.x() - 10
                : labelRoom(cell, line.entryId() == null));
        if (description == null || description.isEmpty()) return cut ? line.label() : null;
        return cut ? line.label() + "\n" + description : description;
    }
}
