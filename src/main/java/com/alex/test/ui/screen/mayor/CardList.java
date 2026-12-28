package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import net.minecraft.client.gui.GuiGraphics;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * A list of cards that fills its place down to the bottom margin, with the bar beside it when there is more than fits
 * ({@link MayorLayout.Rows}). Its page draws the cards at {@link #card} and asks {@link #at} for the one clicked, so
 * the two cannot disagree.
 */
abstract class CardList implements ScrollList {

    private final int columns;
    /** A card and the gap under it, at the least. */
    private final int minStep;
    private int scroll;

    CardList(int columns, int minStep) {
        this.columns = columns;
        this.minStep = minStep;
    }

    /** Where the list may go, on the screen, its bar included. */
    abstract Box area();

    /** How many cards there are. */
    abstract int size();

    private MayorLayout.Rows rows() {
        return MayorLayout.rows(area(), columns, minStep, size());
    }

    Box frame() {
        return rows().frame();
    }

    @Override public int x() { return frame().x(); }
    @Override public int y() { return frame().y(); }
    @Override public int width() { return frame().w(); }
    @Override public int height() { return frame().h(); }
    @Override public boolean sideBar() { return true; }
    @Override public int scroll() { return scroll; }
    @Override public void setScroll(int value) { scroll = value; }
    @Override public int maxScroll() { return rows().maxScroll(); }

    @Override
    public int thumbHeight() {
        MayorLayout.Rows rows = rows();
        return MayorLayout.thumb(rows.frame().h(), rows.count(), rows.needed());
    }

    void toTop() {
        scroll = 0;
    }

    /** The first card on screen, and the first one past the end. */
    int first() {
        return Math.min(scroll, maxScroll()) * columns;
    }

    int end() {
        return Math.min(size(), first() + rows().count() * columns);
    }

    /** The place of card {@code index}, which must be on screen now ({@link #first} to {@link #end}). */
    Box card(int index) {
        int place = index - first();
        return rows().card(place / columns, place % columns);
    }

    /** The card under the mouse, or -1. */
    int at(double mouseX, double mouseY) {
        for (int i = first(); i < end(); i++) if (inside(mouseX, mouseY, card(i))) return i;
        return -1;
    }

    /** The list's frame; also lets go of a scroll past the end (fewer cards than before). Draw the cards after it. */
    void drawFrame(GuiGraphics graphics) {
        scroll = Math.min(scroll, maxScroll());
        Box frame = frame();
        drawListFrame(graphics, frame.x(), frame.y(), frame.w(), frame.h());
    }

    /** The bar beside it, when there is more than fits. */
    void drawBar(GuiGraphics graphics) {
        int max = maxScroll();
        if (max > 0) drawScrollbar(graphics, rows().scrollbar(), thumbHeight(), scroll, max);
    }
}
