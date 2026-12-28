package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * The Mayor window's shared sizes, colours and drawing pieces, used by every tab. Sizes are GUI pixels
 * from the window's top-left; a page's own sizes stay in its own file.
 */
final class MayorLook {

    private MayorLook() {}

    // ---------------------------------------------------------------------
    // The window
    // ---------------------------------------------------------------------

    /**
     * The window is never narrower than this. Its width on a screen is {@code MayorPart.windowW()}; every width
     * inside comes from that, asked each time ({@code contentW()}, {@code innerW()}, {@code listW()}), never kept here.
     */
    static final int MIN_WIDTH = MayorLayout.MIN_WIDTH;
    /** The window on every tab, when the screen has room. */
    static final int NORMAL_WIDTH = 480;
    static final int HEIGHT = 314;
    static final int CONTENT_X = MayorLayout.EDGE;
    /** Top of the dark body under the tabs. */
    static final int BODY_Y = MayorLayout.BODY_Y;

    /** A row of controls under the buttons: search boxes, type buttons, Back and Locate. */
    static final int SUBNAV_H = 18;
    /** Two-column lists. */
    static final int COLUMNS = 2;

    /** A Settings row (icon, title, one line, button on the right) and its button. */
    static final int RULE_ROW_H = 28;
    static final int RULE_TOGGLE_W = 64;

    /** Widest line of most hover text. */
    static final int TIP_WRAP_W = 220;

    // ---------------------------------------------------------------------
    // Colours
    // ---------------------------------------------------------------------

    static final int OUTER = 0xFF080808;
    static final int PANEL_BORDER = 0xFF454545;
    static final int PANEL = 0xFF202020;
    static final int PANEL_DARK = 0xFF141414;
    static final int ROW = 0xFF292929;
    static final int ROW_HOVER = 0xFF383838;
    static final int ROW_SELECTED = 0xFF3C5641;
    static final int TEXT = 0xFFF3F3F3;
    static final int MUTED = 0xFFAAAAAA;
    /** Secondary detail, such as coordinates, that should stay in the background. */
    static final int DIM = 0xFF7A7A7A;
    static final int ACCENT = 0xFF6BAF72;
    static final int GOLD = 0xFFE6D49A;
    static final int DENIED = 0xFFE07A6E;

    /** The screen's own font ({@code Screen.font} is protected; it is this same one). */
    private static Font font() {
        return Minecraft.getInstance().font;
    }

    // ---------------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------------

    static boolean inside(double mouseX, double mouseY, Box box) {
        return inside(mouseX, mouseY, box.x(), box.y(), box.w(), box.h());
    }

    static boolean inside(double mouseX, double mouseY,
                          int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    static String trim(String value, int width) {
        if (width <= 6) return "";
        Font font = font();
        return font.width(value) <= width ? value : font.plainSubstrByWidth(value, width - 6) + "...";
    }

    static ItemStack icon(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        Item item = id == null ? null : BuiltInRegistries.ITEM.get(id);
        return new ItemStack(item == null ? Items.BARRIER : item);
    }

    /** Tooltip lines from one text ("\n" starts a line), all in one style. */
    static Component[] linesOf(String text, ChatFormatting... style) {
        String[] parts = text.split("\n", -1);
        Component[] out = new Component[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = style.length == 0 ? Component.literal(parts[i]) : Component.literal(parts[i]).withStyle(style);
        }
        return out;
    }

    static Component[] join(Component[]... groups) {
        List<Component> all = new ArrayList<>();
        for (Component[] group : groups) all.addAll(List.of(group));
        return all.toArray(Component[]::new);
    }

    /** Hover text as lines, each wrapped to {@link #TIP_WRAP_W}; an empty line stays as a gap. */
    static List<FormattedCharSequence> tooltipLines(Component... lines) {
        Font font = font();
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component line : lines) {
            List<FormattedCharSequence> parts = font.split(line, TIP_WRAP_W);
            if (parts.isEmpty()) out.add(FormattedCharSequence.EMPTY);
            else out.addAll(parts);
        }
        return out;
    }

    // Translation helpers: the rule words below come from enums whose English
    // labels are also used as ids, so only the drawn text is translated.

    static String ruleWord(String english) {
        return switch (english) {
            case "On" -> Tr.s("screen.dynamicvillages.mayor.rule.on", "On");
            case "Off" -> Tr.s("screen.dynamicvillages.mayor.rule.off", "Off");
            case "Rare" -> Tr.s("screen.dynamicvillages.mayor.rule.rare", "Rare");
            case "Normal" -> Tr.s("screen.dynamicvillages.mayor.rule.normal", "Normal");
            case "Often" -> Tr.s("screen.dynamicvillages.mayor.rule.often", "Often");
            case "Never" -> Tr.s("screen.dynamicvillages.mayor.rule.never", "Never");
            case "Badly hurt" -> Tr.s("screen.dynamicvillages.mayor.rule.badly_hurt", "Badly hurt");
            case "Always" -> Tr.s("screen.dynamicvillages.mayor.rule.always", "Always");
            case "Few" -> Tr.s("screen.dynamicvillages.mayor.rule.few", "Few");
            case "Many" -> Tr.s("screen.dynamicvillages.mayor.rule.many", "Many");
            case "Everyone" -> Tr.s("screen.dynamicvillages.mayor.rule.everyone", "Everyone");
            case "When short" -> Tr.s("screen.dynamicvillages.mayor.rule.when_short", "When short");
            case "Every fight" -> Tr.s("screen.dynamicvillages.mayor.rule.every_fight", "Every fight");
            case "Bell only" -> Tr.s("screen.dynamicvillages.mayor.rule.bell_only", "Bell only");
            case "Closest" -> Tr.s("screen.dynamicvillages.mayor.rule.closest", "Closest");
            case "Nearby only" -> Tr.s("screen.dynamicvillages.mayor.rule.nearby_only", "Nearby only");
            case "No limit" -> Tr.s("screen.dynamicvillages.mayor.rule.no_limit", "No limit");
            case "All" -> Tr.s("screen.dynamicvillages.mayor.rule.all", "All");
            case "Deaths" -> Tr.s("screen.dynamicvillages.mayor.rule.deaths", "Deaths");
            case "Smooth" -> Tr.s("screen.dynamicvillages.mayor.rule.smooth", "Smooth");
            case "Blocky" -> Tr.s("screen.dynamicvillages.mayor.rule.blocky", "Blocky");
            default -> english;
        };
    }

    // ---------------------------------------------------------------------
    // Drawing pieces
    // ---------------------------------------------------------------------

    static void drawListFrame(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF111111);
    }

    static void drawEmpty(GuiGraphics graphics, int x, int y, int width, int height, String label) {
        Font font = font();
        graphics.drawString(font, label, x + (width - font.width(label)) / 2, y + height / 2 - 4,
                MUTED, false);
    }

    /** The bar beside a list: a track and the part of the list that shows. */
    static void drawScrollbar(GuiGraphics graphics, Box track, int thumbH, int scroll, int maxScroll) {
        int thumbY = track.y() + (track.h() - thumbH) * scroll / Math.max(1, maxScroll);
        graphics.fill(track.x(), track.y(), track.right(), track.bottom(), 0xFF333333);
        graphics.fill(track.x(), thumbY, track.right(), thumbY + thumbH, 0xFF888888);
    }

    /**
     * A button in a row that picks a page or a filter: its icon (null: none) and name centred, underlined while
     * chosen. A name too long is cut.
     */
    static void drawBarButton(GuiGraphics graphics, Box box, @Nullable Item icon, String label,
                              boolean selected, int mouseX, int mouseY) {
        drawBarButton(graphics, box, icon, label, selected, true, mouseX, mouseY);
    }

    /** {@code enabled} false: greyed, there is nothing behind it. */
    static void drawBarButton(GuiGraphics graphics, Box box, @Nullable Item icon, String label,
                              boolean selected, boolean enabled, int mouseX, int mouseY) {
        Font font = font();
        boolean hovered = enabled && inside(mouseX, mouseY, box);
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), PANEL_BORDER);
        graphics.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1,
                selected ? ROW_SELECTED : hovered ? ROW_HOVER : ROW);
        if (selected) graphics.fill(box.x() + 1, box.bottom() - 2, box.right() - 1, box.bottom(), ACCENT);
        int iconW = icon == null ? 0 : 16 + 4;
        String shown = trim(label, box.w() - 6 - iconW);
        int x = box.x() + (box.w() - iconW - font.width(shown)) / 2;
        if (icon != null) graphics.renderFakeItem(new ItemStack(icon), x, box.y() + (box.h() - 16) / 2);
        graphics.drawString(font, shown, x + iconW, box.y() + (box.h() - 8) / 2,
                selected ? TEXT : enabled ? MUTED : 0xFF5A5A5A, false);
    }

    /** Whether every name of a row fits beside its icon; if not, the row shows names only. */
    static boolean iconsFit(int buttonW, String... labels) {
        for (String label : labels) if (16 + 4 + font().width(label) + 6 > buttonW) return false;
        return true;
    }

    /** A plain button with its text centred: Back, Locate, Manage. {@code green}: the one that does something. */
    static void drawTextButton(GuiGraphics graphics, Box box, String label, boolean green, boolean enabled,
                               int mouseX, int mouseY) {
        Font font = font();
        boolean hovered = enabled && inside(mouseX, mouseY, box);
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), PANEL_BORDER);
        graphics.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1,
                hovered ? ROW_HOVER : green && enabled ? ROW_SELECTED : ROW);
        graphics.drawString(font, label, box.x() + (box.w() - font.width(label)) / 2, box.y() + (box.h() - 8) / 2,
                enabled ? TEXT : MUTED, false);
    }

    /** The first of two lines of text in the middle of a card this high; the second is {@code step} lower. */
    static int twoLinesY(Box card, int step) {
        return card.y() + (card.h() - step - 8 + 1) / 2;
    }

    /** A segment button (Village rules | Professions), or a small - / + button. */
    static void drawSegment(GuiGraphics graphics, int x, int y, int width,
                            boolean selected, String label, int mouseX, int mouseY) {
        Font font = font();
        boolean hovered = inside(mouseX, mouseY, x, y, width, SUBNAV_H);
        graphics.fill(x, y, x + width, y + SUBNAV_H, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + SUBNAV_H - 1,
                selected ? ROW_SELECTED : hovered ? ROW_HOVER : ROW);
        if (selected) graphics.fill(x + 1, y + SUBNAV_H - 2, x + width - 1, y + SUBNAV_H, ACCENT);
        graphics.drawString(font, label, x + (width - font.width(label)) / 2, y + 5,
                selected ? TEXT : MUTED, false);
    }

    /** A village rule: icon, title, one line of what it does now, and its button on the right. */
    static void drawRuleRow(GuiGraphics graphics, int x, int y, int width, Item icon, String title,
                            String description, String buttonLabel, boolean on, int mouseX, int mouseY) {
        drawRuleRow(graphics, x, y, width, icon, title, description, buttonLabel, on, true, mouseX, mouseY);
    }

    /** {@code enabled} false: the button is greyed (darker, no hover colour) but still shows on or off. */
    static void drawRuleRow(GuiGraphics graphics, int x, int y, int width, Item icon, String title,
                            String description, String buttonLabel, boolean on, boolean enabled, int mouseX, int mouseY) {
        Font font = font();
        graphics.fill(x, y, x + width, y + RULE_ROW_H, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + RULE_ROW_H - 1, ROW);
        graphics.renderFakeItem(new ItemStack(icon), x + 6, y + 6);
        graphics.drawString(font, title, x + 28, y + 5, TEXT, false);
        graphics.drawString(font, trim(description, width - 28 - RULE_TOGGLE_W - 14), x + 28, y + 16, MUTED, false);
        int buttonX = x + width - RULE_TOGGLE_W - 6;
        int buttonY = y + 5;
        boolean hovered = enabled && inside(mouseX, mouseY, buttonX, buttonY, RULE_TOGGLE_W, 18);
        drawToggleButton(graphics, buttonX, buttonY, RULE_TOGGLE_W, 18, buttonLabel, on, enabled, hovered);
    }

    /**
     * A Settings row's button (also the Land tab's Rights and Protection switches): green with white text when on,
     * dark with grey text when off. {@code enabled} false greys it (darker, no hover) but still shows on or off.
     */
    static void drawToggleButton(GuiGraphics graphics, int x, int y, int width, int height, String label,
                                 boolean on, boolean enabled, boolean hovered) {
        Font font = font();
        graphics.fill(x, y, x + width, y + height, PANEL_BORDER);
        int fill = !enabled ? on ? 0xFF2C3A2E : 0xFF1A1A1A
                : on ? hovered ? 0xFF4E6F53 : 0xFF3B4E3E : hovered ? ROW_HOVER : 0xFF222222;
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
        graphics.drawString(font, label, x + (width - font.width(label)) / 2, y + (height - 8) / 2,
                !enabled ? on ? MUTED : DIM : on ? TEXT : MUTED, false);
    }
}
