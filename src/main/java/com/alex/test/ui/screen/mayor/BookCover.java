package com.alex.test.ui.screen.mayor;

import net.minecraft.client.gui.GuiGraphics;

/**
 * The green book round the Mayor window when it was opened by the Mayor's Book: spine with gold bands at the left, page
 * edges and gold corners at the right, a red ribbon under it. Only drawn, nothing in it can be clicked. How much room
 * it takes is {@link MayorLayout.Cover}.
 */
final class BookCover {

    private static final int EDGE = 0xFF0E2415;
    private static final int LEATHER = 0xFF235E37;
    private static final int LEATHER_LIGHT = 0xFF2C6E41;
    private static final int BAND = 0xFF1A4A2A;
    private static final int GOLD_LIGHT = 0xFFF2D27A;
    private static final int GOLD = 0xFFD0A03C;
    private static final int GOLD_DARK = 0xFF8E6420;
    private static final int PAGE = 0xFFE9DAB2;
    private static final int PAGE_LINE = 0xFFC4AE7C;
    private static final int RIBBON = 0xFFB03A32;
    /** Grain in the leather, the same every frame. */
    private static final int[] GRAIN = new int[240];

    static {
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < GRAIN.length; i++) GRAIN[i] = random.nextInt(1 << 24);
    }

    private BookCover() {}

    /** Round the window at (x, y); drawn before it. */
    static void draw(GuiGraphics graphics, MayorLayout.Cover cover, int x, int y, int w, int h) {
        int left = x - cover.left();
        int top = y - cover.top();
        int right = x + w + cover.right();
        int bottom = y + h + cover.top();
        boolean small = cover == MayorLayout.Cover.SMALL;

        // A soft shadow, then the ribbon hanging out under the book.
        for (int i = 4; i > 0; i--) graphics.fill(left - i, top - i + 2, right + i, bottom + i, 0x18000000);
        if (!small) {
            int rx = x + w - 52;
            graphics.fill(rx, bottom - 2, rx + 12, bottom + 8, RIBBON);
            for (int i = 0; i < 4; i++) graphics.fill(rx + 2 + i, bottom + 7 - i, rx + 10 - i, bottom + 8 - i, 0xFF6E211C);
            graphics.fill(rx + 1, bottom, rx + 2, bottom + 8, 0x70F2D27A);
            graphics.fill(rx + 10, bottom, rx + 11, bottom + 8, 0x70F2D27A);
        }

        // The leather.
        graphics.fill(left, top, right, bottom, EDGE);
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, LEATHER_LIGHT);
        graphics.fill(left + 2, top + 2, right - 2, bottom - 2, LEATHER);
        int across = right - left - 6;
        for (int i = 0; i < GRAIN.length; i++) {
            int gx = left + 2 + (GRAIN[i] & 0xFFF) % across;
            // Only the strips over and under the window show.
            int gy = (i & 1) == 0 ? top + 2 + (GRAIN[i] >> 12) % Math.max(1, cover.top() - 3)
                    : bottom - 3 - (GRAIN[i] >> 12) % Math.max(1, cover.top() - 4);
            graphics.fill(gx, gy, gx + 1 + (GRAIN[i] >> 23 & 1), gy + 1, (i & 2) == 0 ? 0x20000000 : 0x18FFFFFF);
        }

        // The pages: lines at the right and under the window.
        int pages = small ? 5 : 8;
        for (int i = 0; i < pages; i++) graphics.fill(x + w + i, y - 1, x + w + i + 1, y + h + 1, i % 2 == 0 ? PAGE : PAGE_LINE);
        for (int i = 0; i < 3; i++) graphics.fill(x, y + h + i, x + w + pages, y + h + i + 1, i % 2 == 0 ? PAGE : PAGE_LINE);

        // The spine: round, so dark at both sides and light in the middle, with four bands.
        int spine = cover.left() - 4;
        for (int i = 0; i < spine - 1; i++) {
            double round = Math.sin(Math.PI * (i + 1) / spine);
            int shade = round > 0.7 ? (int) ((round - 0.7) * 150) << 24 | 0xFFFFFF : (int) ((0.7 - round) * 170) << 24;
            graphics.fill(left + 1 + i, top + 1, left + 2 + i, bottom - 1, shade);
        }
        // The crease beside it.
        graphics.fill(left + spine, top + 1, left + spine + 1, bottom - 1, 0x70000000);
        graphics.fill(left + spine + 1, top + 1, left + spine + 2, bottom - 1, 0x38000000);
        for (int i = 0; i < 4; i++) {
            int by = top + (bottom - top) * (14 + 24 * i) / 100;
            graphics.fill(left, by, left + spine, by + 7, BAND);
            graphics.fill(left, by, left + spine, by + 1, GOLD);
            graphics.fill(left, by + 1, left + spine, by + 2, 0x40FFFFFF);
            graphics.fill(left, by + 6, left + spine, by + 7, GOLD_DARK);
        }

        // Gold corners at the right.
        int corner = small ? 14 : 20;
        for (int i = 0; i < corner; i += 2) {
            int colour = i < 2 ? GOLD_LIGHT : i > corner - 5 ? GOLD_DARK : GOLD;
            graphics.fill(right - corner + i, top + i, right, top + i + 2, colour);
            graphics.fill(right - corner + i, bottom - i - 2, right, bottom - i, colour);
        }
    }
}
