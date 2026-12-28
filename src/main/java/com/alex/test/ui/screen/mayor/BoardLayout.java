package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;

/**
 * Where things go in the Village Board's window. Only sums, so {@code BoardLayoutTest} checks every page on every screen
 * size: at the largest GUI scale the game offers by itself a screen is 426 x 240 or 480 x 270, and each page has to fit
 * there without scrolling. All places are on the screen, not from the window's corner.
 */
final class BoardLayout {

    /** Smaller than this the window is drawn smaller instead of losing something. */
    static final int LEAST_W = 426;
    static final int LEAST_H = 240;

    private static final int MOST_W = 456;
    private static final int MOST_H = 280;
    /** The wooden frame, and the air round it. */
    static final int FRAME = 9;
    private static final int AIR = 4;
    static final int GAP = 4;
    static final int TAB_H = 18;
    static final int BUTTON_H = 17;
    static final int WISH_H = 12;
    static final int COLUMNS = 5;
    static final int ROWS = 4;

    final Box inner;
    /** What the pages use: under the header, inside the cloth. */
    final Box page;
    /** The smallest screens: smaller faces and boxes. */
    private final boolean tight;
    private final boolean low;

    BoardLayout(int screenW, int screenH) {
        int w = Math.min(MOST_W, screenW - 2 * (AIR + FRAME));
        int h = Math.min(MOST_H, screenH - 2 * (AIR + FRAME));
        inner = new Box((screenW - w) / 2, (screenH - h) / 2, w, h);
        page = new Box(inner.x() + 12, inner.y() + 29, w - 24, h - 41);
        tight = screenW < 460;
        low = screenH < 270;
    }

    Box frame() { return new Box(inner.x() - FRAME, inner.y() - FRAME, inner.w() + 2 * FRAME, inner.h() + 2 * FRAME); }

    Box cloth() { return new Box(inner.x() + 6, inner.y() + 23, inner.w() - 12, inner.h() - 29); }

    /** One of {@code count} equal boxes beside each other; the last one takes the odd pixels. */
    private static Box across(Box in, int count, int i, int y, int h) {
        int w = (in.w() - (count - 1) * GAP) / count;
        int x = in.x() + i * (w + GAP);
        return new Box(x, y, i == count - 1 ? in.right() - x : w, h);
    }

    Box tab(int i) { return across(page, 3, i, page.y(), TAB_H); }

    /** Under the tabs. */
    Box under() {
        int y = page.y() + TAB_H + GAP;
        return new Box(page.x(), y, page.w(), page.bottom() - y);
    }

    // --- letters ----------------------------------------------------------------------------------------------------

    Box mayorStrip() {
        int h = tight || low ? 28 : 32;
        return new Box(page.x(), page.bottom() - h, page.w(), h);
    }

    Box letterCard(int i) {
        Box under = under();
        return across(under, 3, i, under.y(), mayorStrip().y() - GAP - under.y());
    }

    /** Room for name, job, up to three lines and the button under the face. */
    Box letterFace(int i) {
        Box card = letterCard(i);
        return new Box(card.x() + 1, card.y() + 1, card.w() - 2, card.h() - 84);
    }

    Box cardButton(Box card) { return new Box(card.x() + 5, card.bottom() - 20, card.w() - 10, 15); }

    // --- one letter -------------------------------------------------------------------------------------------------

    Box portrait() { return new Box(page.x(), page.y(), tight ? 132 : 146, page.h()); }

    private Box beside() {
        int x = portrait().right() + GAP;
        return new Box(x, page.y(), page.right() - x, page.h());
    }

    /** Takes what the wishes leave: four lines at the least. */
    Box letterText(int wishes) {
        Box side = beside();
        return new Box(side.x(), side.y(), side.w(), wishBox(wishes).y() - GAP - side.y());
    }

    Box wishBox(int wishes) {
        Box side = beside();
        int h = 22 + wishes * WISH_H;
        return new Box(side.x(), outcome().y() - GAP - h, side.w(), h);
    }

    Box outcome() {
        Box side = beside();
        return new Box(side.x(), letterButton(0, 1).y() - GAP - 18, side.w(), 18);
    }

    Box letterButton(int i, int count) {
        Box side = beside();
        return across(side, count, i, side.bottom() - BUTTON_H, BUTTON_H);
    }

    // --- album ------------------------------------------------------------------------------------------------------

    Box albumSide() {
        Box under = under();
        int w = tight ? 150 : 168;
        return new Box(under.right() - w, under.y(), w, under.h());
    }

    Box albumTitle() {
        Box under = under();
        return new Box(under.x(), under.y(), albumSide().x() - GAP - under.x(), 11);
    }

    Box face(int i) {
        Box title = albumTitle();
        int top = title.y() + 13;
        int w = (title.w() - (COLUMNS - 1) * GAP) / COLUMNS;
        int h = (under().bottom() - top - (ROWS - 1) * GAP) / ROWS;
        return new Box(title.x() + i % COLUMNS * (w + GAP), top + i / COLUMNS * (h + GAP), w, h);
    }

    /** The face in the panel gives way to the wishes. */
    Box albumPortrait(int wishes) {
        Box side = albumSide();
        int text = 6 + 13 + 13 + 12 + wishes * WISH_H + 4;
        return new Box(side.x() + 1, side.y() + 1, side.w() - 2, Math.min(74, albumButton(0, 1).y() - 1 - text - side.y()));
    }

    Box albumButton(int i, int count) {
        Box side = albumSide();
        Box in = new Box(side.x() + 5, side.y(), side.w() - 10, side.h());
        return across(in, count, i, side.bottom() - 5 - BUTTON_H, BUTTON_H);
    }

    // --- hire -------------------------------------------------------------------------------------------------------

    Box pin(int i) {
        Box under = under();
        int h = (under.h() - 2 * GAP) / 3;
        int y = under.y() + i * (h + GAP);
        return new Box(under.x(), y, tight ? 112 : 124, i == 2 ? under.bottom() - y : h);
    }

    private Box right() {
        Box under = under();
        int x = pin(0).right() + GAP;
        return new Box(x, under.y(), under.right() - x, under.h());
    }

    Box choices() { return right(); }

    Box nameCard(int i) {
        Box right = right();
        return across(right, 3, i, right.y(), right.h());
    }

    Box nameFace(int i) {
        Box card = nameCard(i);
        return new Box(card.x() + 1, card.y() + 1, card.w() - 2, card.h() - 68);
    }

    /** Job tokens the player carries, to pin one: two columns under a line of text. */
    static final int MOST_CHOICES = 14;

    Box choice(int i) {
        Box right = right();
        int w = (right.w() - 12 - GAP) / 2;
        return new Box(right.x() + 6 + i % 2 * (w + GAP), right.y() + 17 + i / 2 * 18, w, 17);
    }
}
