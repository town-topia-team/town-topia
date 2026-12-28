package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;

/**
 * Where the Overview's blocks go: the name, the warning bar and the Mayor's gifts over the whole width, a row of big
 * numbers, a thin row for each four numbers other mods add, and under them two equal boxes down to the page's bottom:
 * how the villagers are, and Lately. Nothing is ever left out; with too little room the page scrolls. Only sums, no
 * Minecraft, checked by {@code MayorLayoutTest}.
 */
final class OverviewLayout {

    static final int HEAD_H = 20;
    /** A line another mod adds under the name. */
    static final int LINE_H = 11;
    static final int WARNING_H = 16;
    static final int GIFT_H = 20;
    /** Inside a box: its edge to what is in it. */
    static final int PAD = 7;
    static final int TITLE_H = 13;
    /** The big numbers in their row. */
    static final int TILES = 5;
    static final int TILE_MIN = 28;
    static final int TILE_H = 34;
    static final int TILE_MAX = 40;
    /** A row of other mods' numbers, and how many stand in one. */
    static final int PART_H = 16;
    static final int PARTS = 4;
    /** One line of the two boxes, at the least; both have room for four. */
    static final int LINE_MIN = 9;
    static final int BOX_MIN = PAD + TITLE_H - 1 + 4 * LINE_MIN + 2;

    final Box head;
    final Box warning;
    /** The Mayor's gifts, one or two beside each other; empty when there are none. */
    final Box[] gifts;
    final Box[] tiles = new Box[TILES];
    /** Other mods' numbers, usually none. */
    final Box[] parts;
    final Box people;
    final Box lately;
    /** From under the warning bar to the bottom: where all the warnings are listed. */
    final Box rest;

    /**
     * @param parts      numbers other mods add
     * @param extraLines lines other mods add under the name
     * @param gifts      what the Mayor has to give, 0 to 2
     */
    OverviewLayout(Box page, int gap, int parts, int extraLines, int gifts) {
        head = new Box(page.x(), page.y(), page.w(), HEAD_H + extraLines * LINE_H);
        warning = new Box(page.x(), head.bottom() + gap, page.w(), WARNING_H);
        int y = warning.bottom() + gap;
        rest = new Box(page.x(), y, page.w(), page.bottom() - y);
        this.gifts = new Box[gifts];
        for (int i = 0; i < gifts; i++) {
            this.gifts[i] = MayorLayout.share(new Box(page.x(), y, page.w(), GIFT_H), i, gifts, gap);
        }
        if (gifts > 0) y += GIFT_H + gap;

        int rows = (parts + PARTS - 1) / PARTS;
        int room = page.bottom() - y - rows * (PART_H + gap) - gap;
        // The two boxes need their lines first; with a lot of room the tiles grow a little too.
        int tileH = Math.max(TILE_MIN, Math.min(room >= 170 ? TILE_MAX : TILE_H, room - BOX_MIN));
        for (int i = 0; i < TILES; i++) tiles[i] = MayorLayout.share(new Box(page.x(), y, page.w(), tileH), i, TILES, gap);
        y += tileH + gap;

        this.parts = new Box[parts];
        for (int i = 0; i < parts; i++) {
            Box row = new Box(page.x(), y + i / PARTS * (PART_H + gap), page.w(), PART_H);
            this.parts[i] = MayorLayout.share(row, i % PARTS, Math.min(PARTS, parts - i / PARTS * PARTS), gap);
        }
        y += rows * (PART_H + gap);

        Box boxes = new Box(page.x(), y, page.w(), Math.max(BOX_MIN, page.bottom() - y));
        people = MayorLayout.share(boxes, 0, 2, gap);
        lately = MayorLayout.share(boxes, 1, 2, gap);
    }

    /** The bottom of the lowest block: past the page's only when it has to scroll. */
    int bottom() {
        return Math.max(people.bottom(), rest.bottom());
    }

    /** Under a box's title: what is left for its lines. */
    private static Box inside(Box box) {
        int top = PAD + TITLE_H - 1;
        return new Box(box.x() + PAD, box.y() + top, box.w() - 2 * PAD, box.h() - top - 2);
    }

    /** Bar {@code index} of the villagers' four, sharing the box's height. */
    Box bar(int index) {
        return MayorLayout.shareDown(inside(people), index, 4, 0);
    }

    /** How many lines Lately has room for. */
    int latelyRoom() {
        return Math.max(4, inside(lately).h() / LINE_H);
    }

    /** Line {@code index} of Lately's, as far apart as when it is full: few lines stay together at the top. */
    Box latelyLine(int index) {
        return MayorLayout.shareDown(inside(lately), index, latelyRoom(), 0);
    }
}
