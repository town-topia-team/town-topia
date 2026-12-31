package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.screen.GuidePages.Section;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.OUTER;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.PANEL_DARK;
import static com.alex.test.ui.screen.StorageUi.ROW;
import static com.alex.test.ui.screen.StorageUi.ROW_HOVER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The TownTopia Guide book, drawn like the Mayor's window instead of the vanilla
 * book: a dark frame, a tab for each page and a body of
 * cards. The pages themselves are {@link GuidePages}.
 *
 * <p>Also what the Mayor's Book shows where it cannot show a village (12-21): the
 * same pages under its own name, with a card on top saying why.
 */
public final class GuideBookScreen extends Screen {
    /** The Mayor's width, so the two windows look like one family. */
    private static final int MAX_W = 356;
    private static final int MAX_H = 240;
    private static final int MARGIN = 4;
    private static final int CONTENT_X = 8;
    private static final int TAB_Y = 24;
    private static final int TAB_H = 23;
    private static final int TAB_GAP = 4;
    private static final int BODY_Y = 53;
    private static final int TAB_ON = 0xFF3B4E3E;

    /** The tab shown last, so the book opens again where the player left it. */
    private static Section lastTab = Section.START;

    private final ItemStack icon;
    /** Why the Mayor's Book shows only the guide here; null for the TownTopia Guide. */
    @Nullable private final String notice;
    private GuidePages pages;
    private Section tab;

    public GuideBookScreen() {
        super(Tr.c("item.towntopia.guide_book", "TownTopia Guide"));
        icon = new ItemStack(ModItems.GUIDE_BOOK.get());
        notice = null;
        tab = lastTab;
    }

    /** The Mayor's Book away from the village, or with the Mayor too far off. */
    public GuideBookScreen(String notice) {
        super(Tr.c("item.towntopia.mayors_book", "Mayor's Book"));
        icon = new ItemStack(ModItems.MAYORS_BOOK.get());
        this.notice = notice;
        tab = Section.START;
    }

    /** With a reason on top the game runs on: "still waking up" would never end in a paused single player world. */
    @Override
    public boolean isPauseScreen() {
        return notice == null;
    }

    @Override
    protected void init() {
        // Built here so a language change shows up the next time the book opens.
        GuidePages before = pages;
        pages = new GuidePages(font, notice);
        pages.scrollLike(before);
    }

    // ---------------------------------------------------------------------
    // Window
    // ---------------------------------------------------------------------

    private int w() { return Math.min(MAX_W, width - 2 * MARGIN); }
    private int h() { return Math.min(MAX_H, height - 2 * MARGIN); }
    private int left() { return (width - w()) / 2; }
    private int top() { return (height - h()) / 2; }
    private int bodyTop() { return top() + BODY_Y; }
    private int bodyBottom() { return top() + h() - CONTENT_X; }
    private int tabW() {
        int count = Section.values().length;
        return (w() - 2 * CONTENT_X - (count - 1) * TAB_GAP) / count;
    }
    private int tabX(Section target) { return left() + CONTENT_X + target.ordinal() * (tabW() + TAB_GAP); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int x = left();
        int y = top();
        graphics.fill(x - 2, y - 2, x + w() + 2, y + h() + 2, OUTER);
        graphics.fill(x, y, x + w(), y + h(), PANEL);

        graphics.renderFakeItem(icon, x + CONTENT_X, y + 4);
        graphics.drawString(font, Component.literal(title.getString()).withStyle(ChatFormatting.BOLD),
                x + CONTENT_X + 21, y + 8, GOLD, false);

        for (Section target : Section.values()) drawTab(graphics, target, mouseX, mouseY);

        graphics.fill(x + CONTENT_X, bodyTop(), x + w() - CONTENT_X, bodyBottom(), PANEL_DARK);
        pages.render(graphics, tab, x + CONTENT_X, bodyTop(), x + w() - CONTENT_X, bodyBottom(), mouseX, mouseY);
        if (pages.tooltip() != null) graphics.renderTooltip(font, pages.tooltip(), mouseX, mouseY);
    }

    /** Every name fits beside its icon; if not, the tabs show names only. */
    private boolean iconsFit() {
        for (Section target : Section.values()) if (font.width(GuidePages.label(target)) > tabW() - 25) return false;
        return true;
    }

    /** The Mayor's tab: item icon and label, green fill and bar while selected. */
    private void drawTab(GuiGraphics graphics, Section target, int mouseX, int mouseY) {
        int x = tabX(target);
        int y = top() + TAB_Y;
        int w = tabW();
        boolean selected = tab == target;
        boolean hovered = inside(mouseX, mouseY, x, y, w, TAB_H);
        graphics.fill(x, y, x + w, y + TAB_H, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + TAB_H, selected ? TAB_ON : hovered ? ROW_HOVER : ROW);
        if (selected) graphics.fill(x + 1, y + TAB_H - 2, x + w - 1, y + TAB_H, ACCENT);
        String label = GuidePages.label(target);
        if (iconsFit()) {
            graphics.renderFakeItem(GuidePages.icon(target), x + 4, y + 3);
            graphics.drawString(font, label, x + 23, y + 8, TEXT, false);
        } else {
            String shown = StorageUi.trim(font, label, w - 6);
            graphics.drawString(font, shown, x + (w - font.width(shown)) / 2, y + 8, TEXT, false);
        }
    }

    // ---------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Section target : Section.values()) {
                if (inside(mouseX, mouseY, tabX(target), top() + TAB_Y, tabW(), TAB_H)) {
                    select(target);
                    return true;
                }
            }
            if (pages.mouseClicked(this, mouseX, mouseY)) return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return pages.mouseScrolled(scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Page Up / Page Down turn pages as in the vanilla book; the arrows do too.
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_PAGE_UP) {
            select(Section.values()[Math.max(0, tab.ordinal() - 1)]);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            select(Section.values()[Math.min(Section.values().length - 1, tab.ordinal() + 1)]);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void select(Section target) {
        if (target == tab) return;
        tab = target;
        if (notice == null) lastTab = target; // the TownTopia Guide's own memory
        pages.toTop();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
    }
}
