package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.client.MayorBookClient;
import com.alex.test.network.MayorBookPayloads;
import com.alex.test.ui.screen.FirstStepsPage;
import com.alex.test.ui.screen.GuidePages;
import com.alex.test.ui.screen.GuidePages.Section;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Guide tab, only in a window opened by the Mayor's Book: the village's first steps ({@link FirstStepsPage}), then
 * the TownTopia Guide's own pages ({@link GuidePages}, the same words) under a row of buttons, so the book needs no
 * second item to explain things. A long page scrolls by itself with the wheel; the window keeps its size.
 */
final class GuideTab extends MayorPart {

    /** The free edge {@link GuidePages} keeps round what it draws. */
    private static final int PAGE_EDGE = 8;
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
        PacketDistributor.sendToServer(new MayorBookPayloads.HideSteps(hidden));
        show(hidden ? Section.START : null);
    }

    private void show(@Nullable Section target) {
        if (section != target) pages.toTop();
        section = target;
    }

    // ---------------------------------------------------------------------
    // The row of buttons: Steps (or the "+" at the end while hidden), then the guide's pages
    // ---------------------------------------------------------------------

    private Box button(Section each) {
        if (!menu.stepsHidden()) return barButton(each.ordinal() + 1, Section.values().length + 1);
        Box bar = barBox();
        Box rest = new Box(bar.x(), bar.y(), bar.w() - BACK_W - blockGap(), bar.h());
        return layout().share(rest, each.ordinal(), Section.values().length);
    }

    private Box stepsButton() {
        if (!menu.stepsHidden()) return barButton(0, Section.values().length + 1);
        Box bar = barBox();
        return new Box(bar.right() - BACK_W, bar.y(), BACK_W, bar.h());
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean hidden = menu.stepsHidden();
        drawBarButton(graphics, stepsButton(), null, hidden ? "+" : Tr.s("guide.dynamicvillages.tab.steps", "Steps"),
                section == null, mouseX, mouseY);
        for (Section each : Section.values()) {
            drawBarButton(graphics, button(each), null, GuidePages.label(each), section == each, mouseX, mouseY);
        }
        // The page keeps its own space (8) at its edges, so it is given that much more: its cards line up with the buttons.
        int x = innerX() - PAGE_EDGE;
        int right = innerX() + innerW() + PAGE_EDGE;
        int pageY = belowBox(barBox()).y() - PAGE_EDGE;
        if (section == null) {
            if (shownDone != menu.stepsDone()) makePages();
            steps.render(graphics, x, pageY, right, screen.bodyEnd(), mouseX, mouseY);
            long now = net.minecraft.Util.getMillis();
            if (!seenSent || MayorBookClient.hasStep() && now >= nextSeen) {
                seenSent = true;
                nextSeen = now + 2000L;
                PacketDistributor.sendToServer(new MayorBookPayloads.SawSteps(menu.mayorId()));
            }
        } else {
            pages.render(graphics, section, x, pageY, right, screen.bodyEnd(), mouseX, mouseY);
        }
        if (pages.tooltip() != null) screen.setDeferredTooltip(pages.tooltip());
        if (hidden && inside(mouseX, mouseY, stepsButton())) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("guide.dynamicvillages.steps.back.tip",
                    "Shows the first steps\nof your village again."))));
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (inside(mouseX, mouseY, stepsButton())) {
            if (menu.stepsHidden()) hide(false);
            else show(null);
            return true;
        }
        for (Section each : Section.values()) {
            if (inside(mouseX, mouseY, button(each))) {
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
