package com.alex.test.ui.screen;

import com.alex.test.network.GenericSettingsPayloads;
import com.alex.test.ui.GenericSettingsMenu;
import com.alex.test.village.villagers.cook.KitchenMenu;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.cook.settings.CookSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Cook's Menu tab: every dish in a slot, with how many are ready in its corner. A click opens
 * a dish on the right: its switch, its recipe in slots and how it stands with it. Under that the
 * one thing that would help this kitchen most. What is missing is red, as in Minecraft's recipe
 * book; a dish that is switched off is dark. The numbers come with the window
 * ({@link KitchenMenu}) and are as old as it is.
 */
final class CookMenuPage extends SettingsPage {

    private static final int INSET = 0xFF111111;
    private static final int RULE = 0xFF3B3B3B;

    private static final int WIDTH = 302;
    /** As tall as the plain tabs, so the window does not jump. */
    private static final int HEIGHT = 205;
    private static final int LEFT_X = 10;
    private static final int TOP_Y = 57;
    private static final int BOTTOM_Y = 195;
    private static final int SLOT = DishView.SLOT;
    private static final int SLOT_STEP = DishView.SLOT_STEP;
    private static final int ROWS = 7;
    private static final int GAP = 6;
    private static final int DISH_H = DishView.DISH_H;
    private static final int RECIPE_Y = TOP_Y + DISH_H + 4;
    private static final int WORDS_Y = RECIPE_Y + SLOT + 6;
    private static final int LINE = 10;
    private static final int TIP_LINES = 4;

    private final GenericSettingsMenu menu;
    private final int section;
    /** The dish open on the right, as its line in this tab. */
    private int open;
    /** What the recipe slot under the mouse says, this frame. */
    @Nullable private String slotWords;

    private CookMenuPage(GenericSettingsMenu menu, int section) {
        this.menu = menu;
        this.section = section;
    }

    /** The page for a Cook's settings window (on the tab with the dishes), or null. */
    @Nullable
    static CookMenuPage of(GenericSettingsMenu menu) {
        if (menu.schema().profession() != Profession.COOK || menu.kitchen().lines().isEmpty()) return null;
        for (int s = 0; s < menu.sectionCount(); s++) {
            for (GenericSettingsMenu.RowLine line : menu.linesForSection(s)) {
                if (CookSettingsSchema.ALLOWED_RECIPES.equals(line.row().settingId())) return new CookMenuPage(menu, s);
            }
        }
        return null;
    }

    @Override
    int section() {
        return section;
    }

    @Override
    int height() {
        return HEIGHT;
    }

    private List<GenericSettingsMenu.RowLine> lines() {
        return menu.linesForSection(section);
    }

    /** Seven dishes to a column. */
    private int columns() {
        return Math.max(1, (lines().size() + ROWS - 1) / ROWS);
    }

    private int slotX(int at) {
        return LEFT_X + at % columns() * SLOT_STEP;
    }

    private int slotY(int at) {
        return TOP_Y + at / columns() * SLOT_STEP;
    }

    private int pageX() {
        return LEFT_X + columns() * SLOT_STEP - (SLOT_STEP - SLOT) + GAP;
    }

    private int pageWidth() {
        return WIDTH - LEFT_X - pageX();
    }

    // ------------------------------------------------------------- drawing

    @Override
    void render(GuiGraphics graphics, Font font, int left, int top, int mouseX, int mouseY) {
        graphics.fill(left + 8, top + TOP_Y - 2, left + WIDTH - 8, top + BOTTOM_Y + 2, INSET);
        String hover = null;
        for (int at = 0; at < lines().size(); at++) {
            GenericSettingsMenu.RowLine line = lines().get(at);
            KitchenMenu.Line dish = dish(line);
            if (dish == null) continue;
            int x = left + slotX(at);
            int y = top + slotY(at);
            boolean hovered = StorageUi.inside(mouseX, mouseY, x, y, SLOT, SLOT);
            DishView.slot(graphics, x, y, at == open ? StorageUi.ACCENT : hovered ? StorageUi.BUTTON_HOVER_BORDER
                    : StorageUi.PANEL_BORDER);
            DishView.item(graphics, font, dish.dish(), dish.ready() > 0 ? DishView.count(dish.ready()) : null, x, y,
                    line.boolValue() && DishView.cannotMake(dish));
            if (!line.boolValue()) DishView.veil(graphics, x, y);
            if (hovered) hover = line.label() + "\n" + DishView.state(dish, line.boolValue());
        }
        if (open < lines().size()) {
            String onPage = page(graphics, font, left + pageX(), top, pageWidth(), lines().get(open), mouseX, mouseY);
            if (onPage != null) hover = onPage;
        }
        SettingsTooltip.render(graphics, font, hover, mouseX, mouseY);
    }

    /** The open dish, and the kitchen's tip under it; returns what to say about the slot under the mouse. */
    @Nullable
    private String page(GuiGraphics graphics, Font font, int x, int top, int width,
                        GenericSettingsMenu.RowLine line, int mouseX, int mouseY) {
        KitchenMenu.Line dish = dish(line);
        if (dish == null) return null;
        DishView.switchRow(graphics, font, x, top + TOP_Y, width, dish.dish(), line.boolValue(),
                StorageUi.inside(mouseX, mouseY, x, top + TOP_Y, width, DISH_H));

        slotWords = null;
        CookActivity.Recipe recipe = DishView.recipe(dish);
        if (recipe != null) {
            DishView.recipeRow(graphics, font, x, top + RECIPE_Y, width, menu.kitchen(), dish, recipe, (slotX, y, words) -> {
                if (StorageUi.inside(mouseX, mouseY, slotX, y, SLOT, SLOT)) slotWords = words;
            });
        }
        String hover = slotWords;

        // The tip stands on the bottom edge; the dish gets the room above it.
        KitchenMenu.Tip tip = menu.kitchen().tip();
        List<FormattedCharSequence> tipLines = font.split(Component.literal(DishView.tipText(tip)), width - SLOT - 6);
        int shown = Math.min(TIP_LINES, tipLines.size());
        int tipH = Math.max(SLOT, shown * LINE - 2);
        int tipY = top + BOTTOM_Y - 2 - tipH;
        graphics.fill(x, tipY - 6, x + width, tipY - 5, RULE);
        graphics.renderFakeItem(new ItemStack(DishView.tipItem(tip)), x + 4, tipY + (tipH - 16) / 2);
        int textY = tipY + (tipH - (shown * LINE - 2)) / 2;
        for (int i = 0; i < shown; i++) {
            graphics.drawString(font, tipLines.get(i), x + SLOT + 6, textY + i * LINE, StorageUi.MUTED, false);
        }

        int y = top + WORDS_Y;
        for (String words : DishView.about(dish, recipe, line.boolValue())) {
            for (FormattedCharSequence part : font.split(Component.literal(words), width - 2)) {
                if (y + LINE > tipY - 6) return hover;
                graphics.drawString(font, part, x + 1, y, DishView.TEXT, false);
                y += LINE;
            }
        }
        return hover;
    }

    // ------------------------------------------------------------- words

    @Nullable
    private KitchenMenu.Line dish(GenericSettingsMenu.RowLine line) {
        return line.entryId() == null ? null : menu.kitchen().line(line.entryId());
    }

    // ------------------------------------------------------------- mouse

    @Override
    boolean mouseClicked(int left, int top, double mouseX, double mouseY) {
        for (int at = 0; at < lines().size(); at++) {
            if (!StorageUi.inside(mouseX, mouseY, left + slotX(at), top + slotY(at), SLOT, SLOT)) continue;
            open = at;
            return true;
        }
        if (open >= lines().size()
                || !StorageUi.inside(mouseX, mouseY, left + pageX(), top + TOP_Y, pageWidth(), DISH_H)) return false;
        menu.setBoolClient(section, open, !lines().get(open).boolValue());
        GenericSettingsMenu.RowLine line = menu.line(section, open);
        PacketDistributor.sendToServer(new GenericSettingsPayloads.Update(
                menu.villagerId(), line.row().settingId(), line.encodeValue()));
        return true;
    }

    @Override
    boolean mouseDragged(int top, double mouseY) {
        return false;
    }

    @Override
    boolean mouseReleased() {
        return false;
    }

    @Override
    boolean mouseScrolled(int left, int top, double mouseX, double mouseY, double scrollY) {
        return false;
    }
}
