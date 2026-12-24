package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.client.MayorBookClient;
import com.alex.test.network.MayorBookPayloads;
import com.alex.test.ui.screen.FirstStepsPage;
import com.alex.test.ui.screen.GuidePages;
import com.alex.test.ui.screen.GuidePages.Section;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.MayorLook.*;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The Guide tab, only in a window opened by the Mayor's Book: the village's first steps ({@link FirstStepsPage}), then
 * the TownTopia Guide's own pages ({@link GuidePages}, the same words) under a row of buttons, so the book needs no
 * second item to explain things. A long page scrolls by itself with the wheel; the window keeps its size.
 */
final class GuideTab extends MayorPart {

    private static final int BUTTONS_Y = 61;
    private static final int PAGE_Y = BUTTONS_Y + SUBNAV_H + 2;
    private static final int BUTTON_GAP = 6;
    /** The little "+" that brings hidden first steps back. */
    private static final int BACK_W = 18;

    /** The guide page shown; null for the first steps. */
    @Nullable private Section section;
    private GuidePages pages;
    private FirstStepsPage steps;
    /** The done steps the page was made with; the server may tell of another while the window is open. */
    private int shownDone;
    /** The server knows this player read the finished steps. */
    private boolean seenSent;
    /** Not before this time is it told again (a step finished while the page is in front). */
    private long nextSeen;

    GuideTab(MayorStatsScreen screen) {
        super(screen);
        section = menu.stepsHidden() ? Section.START : null;
    }

    /** From the screen's init, so a new language or window size is used at once. */
    void makePages() {
        GuidePages before = pages;
        pages = new GuidePages(font, null);
        pages.scrollLike(before);
        shownDone = menu.stepsDone();
        steps = new FirstStepsPage(pages, font, shownDone, menu.stepsNew(), menu.stepsOff(),
                steps != null && steps.showsAll(), () -> hide(true));
    }

    /** Puts the first steps away for this player in every village, or brings them back. */
    private void hide(boolean hidden) {
        menu.setStepsHiddenLocally(hidden);
        ClientPacketDistributor.sendToServer(new MayorBookPayloads.HideSteps(hidden));
        show(hidden ? Section.START : null);
    }

    private void show(@Nullable Section target) {
        if (section != target) pages.toTop();
        section = target;
    }

    // ---------------------------------------------------------------------
    // The row of buttons: Steps (or the "+" at the end while hidden), then the guide's pages
    // ---------------------------------------------------------------------

    private int buttonW() {
        int count = Section.values().length;
        return menu.stepsHidden() ? (innerW() - BACK_W - BUTTON_GAP * count) / count
                : (innerW() - BUTTON_GAP * count) / (count + 1);
    }

    /** The {@code index}th button from the left. */
    private int buttonX(int index) {
        return left() + CONTENT_X + 6 + index * (buttonW() + BUTTON_GAP);
    }

    private int buttonX(Section each) {
        return buttonX(menu.stepsHidden() ? each.ordinal() : each.ordinal() + 1);
    }

    private int stepsX() {
        return menu.stepsHidden() ? left() + CONTENT_X + 6 + innerW() - BACK_W : buttonX(0);
    }

    private int stepsW() {
        return menu.stepsHidden() ? BACK_W : buttonW();
    }

    void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int y = top() + BUTTONS_Y;
        boolean hidden = menu.stepsHidden();
        drawSegment(graphics, stepsX(), y, stepsW(), section == null, hidden ? "+"
                : trim(Tr.s("guide.dynamicvillages.tab.steps", "Steps"), buttonW() - 6), mouseX, mouseY);
        for (Section each : Section.values()) {
            drawSegment(graphics, buttonX(each), y, buttonW(), section == each,
                    trim(GuidePages.label(each), buttonW() - 6), mouseX, mouseY);
        }
        // The page's own edge space (8) starts a little outside the buttons, so its cards line up with them.
        int x = left() + CONTENT_X - 2;
        int right = left() + CONTENT_X + contentW() + 2;
        if (section == null) {
            if (shownDone != menu.stepsDone()) makePages();
            steps.render(graphics, x, top() + PAGE_Y, right, screen.bodyEnd(), mouseX, mouseY);
            long now = net.minecraft.util.Util.getMillis();
            if (!seenSent || MayorBookClient.hasStep() && now >= nextSeen) {
                seenSent = true;
                nextSeen = now + 2000L;
                ClientPacketDistributor.sendToServer(new MayorBookPayloads.SawSteps(menu.mayorId()));
            }
        } else {
            pages.render(graphics, section, x, top() + PAGE_Y, right, screen.bodyEnd(), mouseX, mouseY);
        }
        if (pages.tooltip() != null) screen.setDeferredTooltip(pages.tooltip());
        if (hidden && inside(mouseX, mouseY, stepsX(), y, stepsW(), SUBNAV_H)) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("guide.dynamicvillages.steps.back.tip",
                    "Shows the first steps\nof your village again."))));
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int y = top() + BUTTONS_Y;
        if (inside(mouseX, mouseY, stepsX(), y, stepsW(), SUBNAV_H)) {
            if (menu.stepsHidden()) hide(false);
            else show(null);
            return true;
        }
        for (Section each : Section.values()) {
            if (inside(mouseX, mouseY, buttonX(each), y, buttonW(), SUBNAV_H)) {
                show(each);
                return true;
            }
        }
        return pages.mouseClicked(screen, mouseX, mouseY);
    }

    boolean mouseScrolled(double scrollY) {
        return pages.mouseScrolled(scrollY);
    }
}
