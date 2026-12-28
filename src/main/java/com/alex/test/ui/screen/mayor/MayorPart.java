package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

/**
 * A piece of the Mayor window, a tab or one of its pages: the screen it draws in, the Mayor's data,
 * and the font. Positions are read from the screen each time, never kept: while a long page is
 * drawn or clicked on a small screen, the screen's top is moved up by the page's scroll.
 */
abstract class MayorPart {

    final MayorStatsScreen screen;
    final MayorStatsMenu menu;
    /** The screen's own font ({@code Screen.font} is protected; it is this same one). */
    final Font font = Minecraft.getInstance().font;

    MayorPart(MayorStatsScreen screen) {
        this.screen = screen;
        this.menu = screen.getMenu();
    }

    /** The window's left edge. */
    int left() {
        return screen.left();
    }

    /** The window's top edge, as the page is drawn or clicked right now (see the class note). */
    int top() {
        return screen.top();
    }

    /** The window's width on this screen; never keep it, nor any size worked out from it. */
    int windowW() {
        return screen.windowW();
    }

    // ---------------------------------------------------------------------
    // Where things go: ask these for drawing and for clicking (all places on the screen)
    // ---------------------------------------------------------------------

    /** The even sums of the window as it is now; its places count from the window's corner. */
    MayorLayout layout() {
        return screen.layout();
    }

    /** All a page may fill, as far from the dark body's edge on every side. */
    Box contentBox() {
        return layout().content().moved(left(), top());
    }

    /** The row of buttons right under the tabs, at the same height on every tab. */
    Box barBox() {
        return layout().bar().moved(left(), top());
    }

    /** Button {@code index} of {@code count} in that row. */
    Box barButton(int index, int count) {
        return layout().share(barBox(), index, count);
    }

    /** All that is left under {@code above}, down to the bottom margin. */
    Box belowBox(Box above) {
        return layout().below(above.moved(-left(), -top())).moved(left(), top());
    }

    /** The next block of height {@code h} under {@code above}. */
    Box underBox(Box above, int h) {
        return layout().under(above.moved(-left(), -top()), h).moved(left(), top());
    }

    /** The left edge of what a page draws. */
    int innerX() {
        return left() + layout().content().x();
    }

    /** How wide a page draws. */
    int innerW() {
        return layout().content().w();
    }

    /** Two buttons side by side across the page: each this wide, one gap apart. */
    int sectionButtonW() {
        return (innerW() - blockGap()) / 2;
    }

    /** The second one's left edge, from the first one's. */
    int secondSectionX(int x) {
        return x + sectionButtonW() + blockGap();
    }

    /** The space between two blocks. */
    int blockGap() {
        return layout().gap();
    }
}
