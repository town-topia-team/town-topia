package com.alex.test.ui.screen.mayor;

/**
 * Where things go in the Mayor window: its size on a screen, the even space inside the dark body, a row of buttons,
 * two columns, a list that ends exactly at the bottom. Only sums, no Minecraft in it, so
 * {@code MayorLayoutTest} can check them on every screen size.
 *
 * <p>Drawing and clicking must ask the same method here, never do the sum again themselves. All places are GUI
 * pixels from the window's top left corner.
 *
 * <p>Why: the window had to grow with every tab even in it (docs/features/mayor, 2026-12-26).
 */
final class MayorLayout {

    /** The window is never smaller than this, also when the screen is. */
    static final int MIN_WIDTH = 356;
    static final int MIN_HEIGHT = 200;
    /** Kept free between the window and the screen's edge, on each side. */
    static final int SCREEN_MARGIN = 4;
    /** From the window's edge to the dark body, left, right and below. */
    static final int EDGE = 8;
    /** Top of the dark body, under the tabs. */
    static final int BODY_Y = 53;
    /** A window at least this high has the roomier spacing. */
    static final int ROOMY_HEIGHT = 300;
    /** Beside a list: the scrollbar, and the space before it. */
    static final int SCROLLBAR_W = 4;
    static final int SCROLLBAR_GAP = 2;
    /** Between two cards, across and down. */
    static final int CARD_GAP = 2;
    /** The line round a list. */
    private static final int FRAME = 1;

    /** A place in the window: {@code right} and {@code bottom} are the first pixel past it. */
    record Box(int x, int y, int w, int h) {
        /** Moved, such as from the window's corner to the screen's. */
        Box moved(int dx, int dy) {
            return new Box(x + dx, y + dy, w, h);
        }

        int right() {
            return x + w;
        }

        int bottom() {
            return y + h;
        }

        boolean holds(Box other) {
            return other.x >= x && other.y >= y && other.right() <= right() && other.bottom() <= bottom();
        }

        boolean meets(Box other) {
            return other.x < right() && x < other.right() && other.y < bottom() && y < other.bottom();
        }
    }

    private final int windowW;
    private final int windowH;

    MayorLayout(int windowW, int windowH) {
        this.windowW = windowW;
        this.windowH = windowH;
    }

    // ---------------------------------------------------------------------
    // The window on a screen
    // ---------------------------------------------------------------------

    /** What stands round the window: nothing at the Mayor, a book cover when his book opened it. */
    enum Cover {
        NONE(0, 0, 0), SMALL(18, 9, 7), FULL(24, 14, 10);

        private final int left;
        private final int right;
        private final int top;

        Cover(int left, int right, int top) {
            this.left = left;
            this.right = right;
            this.top = top;
        }

        /** The spine. */
        int left() {
            return left;
        }

        int right() {
            return right;
        }

        /** Over the window, and the same under it. */
        int top() {
            return top;
        }

        int across() {
            return left + right;
        }

        /** The whole cover round a window of the wanted size where the screen has room for both, else the thin one. */
        static Cover forBook(int screenWidth, int screenHeight, int wantedW, int wantedH) {
            return screenWidth >= wantedW + FULL.across() + 2 * COVER_MARGIN
                    && screenHeight >= wantedH + 2 * FULL.top + 2 * SCREEN_MARGIN ? FULL : SMALL;
        }
    }

    /** Kept free at each side of a book cover: less than beside a bare window, the cover itself is an edge. */
    static final int COVER_MARGIN = 2;

    /** The wanted width where the screen has room. Even, so whatever is centred inside lands on whole pixels. */
    static int windowWidth(int screenWidth, int wanted, Cover cover) {
        int margin = cover == Cover.NONE ? SCREEN_MARGIN : COVER_MARGIN;
        int w = Math.max(MIN_WIDTH, Math.min(wanted, screenWidth - 2 * margin - cover.across()));
        return w - w % 2;
    }

    /** The wanted height where the screen has room. */
    static int windowHeight(int screenHeight, int wanted, Cover cover) {
        return Math.min(wanted, Math.max(MIN_HEIGHT, screenHeight - 2 * SCREEN_MARGIN - 2 * cover.top()));
    }

    // ---------------------------------------------------------------------
    // Even spacing
    // ---------------------------------------------------------------------

    private boolean roomy() {
        return windowH >= ROOMY_HEIGHT;
    }

    /** From the dark body's edge to what is in it, the same on all four sides. */
    int pad() {
        return roomy() ? 8 : 6;
    }

    /** Between two blocks, or two buttons in a row. */
    int gap() {
        return roomy() ? 6 : 4;
    }

    /** Height of the row of buttons right under the tabs. */
    int barH() {
        return roomy() ? 20 : 18;
    }

    /** The dark body under the tabs. */
    Box body() {
        return new Box(EDGE, BODY_Y, windowW - 2 * EDGE, windowH - BODY_Y - EDGE);
    }

    /** What a page may fill: the body less {@link #pad} on every side. */
    Box content() {
        Box body = body();
        return new Box(body.x + pad(), body.y + pad(), body.w - 2 * pad(), body.h - 2 * pad());
    }

    /** The first {@code h} pixels of the content: the buttons under the tabs ({@link #barH}), on every tab. */
    Box bar() {
        Box content = content();
        return new Box(content.x, content.y, content.w, barH());
    }

    /** All the content left under {@code above}, one {@link #gap} lower. */
    Box below(Box above) {
        Box content = content();
        int y = above.bottom() + gap();
        return new Box(content.x, y, content.w, content.bottom() - y);
    }

    /** The next block of height {@code h} under {@code above}. */
    Box under(Box above, int h) {
        Box rest = below(above);
        return new Box(rest.x, rest.y, rest.w, h);
    }

    /**
     * Button {@code index} of {@code count} that fill {@code row} exactly: all as wide as each other, the pixels left
     * over one each to the first ones.
     */
    Box share(Box row, int index, int count) {
        return share(row, index, count, gap());
    }

    static Box share(Box row, int index, int count, int gap) {
        int room = row.w - gap * (count - 1);
        int each = room / count;
        int spare = room % count;
        int x = row.x + index * (each + gap) + Math.min(index, spare);
        return new Box(x, row.y, each + (index < spare ? 1 : 0), row.h);
    }

    /** The same from top to bottom: cards that end level with what stands beside them. */
    static Box shareDown(Box column, int index, int count, int gap) {
        int room = column.h - gap * (count - 1);
        int each = room / count;
        int spare = room % count;
        int y = column.y + index * (each + gap) + Math.min(index, spare);
        return new Box(column.x, y, column.w, each + (index < spare ? 1 : 0));
    }

    /** How many lines of text fit in a box this high, under its heading and above its bottom space. */
    static int lines(int boxH, int heading, int lineH, int bottomSpace) {
        return Math.max(0, (boxH - heading - bottomSpace) / lineH);
    }

    /**
     * The biggest box of {@code across} by {@code down} equal squares, plus {@code frame} on each side, that fits
     * {@code room}, at its top left. As high as the room unless that makes it too wide.
     */
    static Box fit(Box room, int across, int down, int frame) {
        int h = room.h - 2 * frame;
        int w = h * across / Math.max(1, down);
        if (w > room.w - 2 * frame) {
            w = room.w - 2 * frame;
            h = w * down / Math.max(1, across);
        }
        return new Box(room.x, room.y, w + 2 * frame, h + 2 * frame);
    }

    // ---------------------------------------------------------------------
    // Lists
    // ---------------------------------------------------------------------

    /** A list of {@code size} cards in {@code area}; see {@link Rows}. */
    static Rows rows(Box area, int columns, int minStep, int size) {
        return new Rows(area, columns, minStep, size);
    }

    /** The scrollbar's thumb: the part of the list that shows, but never too small to grab. */
    static int thumb(int height, int visible, int total) {
        return Math.min(height, Math.max(18, height * visible / Math.max(1, total)));
    }

    /**
     * As many rows as fit at {@code minStep} each (a card and the gap under it); the height left over is shared by
     * the rows, so the list ends exactly where {@code area} does. The scrollbar is beside it only when there are more
     * rows than fit; without one the list takes its place, so it always ends flush at the right.
     */
    record Rows(Box area, int columns, int minStep, int size) {

        /** Rows on screen, at least one. */
        int count() {
            return Math.max(1, (area.h - 2 * FRAME + CARD_GAP) / minStep);
        }

        /** Rows all the cards take. */
        int needed() {
            return (size + columns - 1) / columns;
        }

        int maxScroll() {
            return Math.max(0, needed() - count());
        }

        /** The list with the line round it, beside the scrollbar when it has one. */
        Box frame() {
            return maxScroll() == 0 ? area : new Box(area.x, area.y, area.w - SCROLLBAR_GAP - SCROLLBAR_W, area.h);
        }

        Box scrollbar() {
            return new Box(area.right() - SCROLLBAR_W, area.y, SCROLLBAR_W, area.h);
        }

        private Box inside() {
            Box frame = frame();
            return new Box(frame.x + FRAME, frame.y + FRAME, frame.w - 2 * FRAME, frame.h - 2 * FRAME);
        }

        /** The card at this row on screen (0 is the top one) and column. */
        Box card(int row, int column) {
            return share(shareDown(inside(), row, count(), CARD_GAP), column, columns, CARD_GAP);
        }
    }
}
