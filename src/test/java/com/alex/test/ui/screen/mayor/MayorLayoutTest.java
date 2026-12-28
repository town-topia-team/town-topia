package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.ui.screen.mayor.MayorLayout.Cover;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Mayor window's sums on every screen size: even on all sides, nothing past an edge, no list shorter than today. */
class MayorLayoutTest {

    /** The window where the screen has room, since 12-26. */
    private static final int WIDE = 480;
    private static final int HIGH = 314;
    /** The window inside the book's cover: at 1080p Auto, and at 1440p, 4K and 720p Auto. */
    private static final int[][] IN_THE_BOOK = {{448, 248}, {396, 218}};

    private static List<MayorLayout> everyWindow() {
        List<MayorLayout> out = new ArrayList<>();
        for (int w = MayorLayout.MIN_WIDTH; w <= WIDE; w += 2) {
            for (int h = MayorLayout.MIN_HEIGHT; h <= HIGH; h++) out.add(new MayorLayout(w, h));
        }
        for (int[] size : IN_THE_BOOK) out.add(new MayorLayout(size[0], size[1]));
        return out;
    }

    // ---- The window on a screen -------------------------------------------------------------------------------

    @Test
    void theBigWindowStaysOnTheScreen() {
        for (int w = 364; w <= 960; w++) {
            int window = MayorLayout.windowWidth(w, WIDE, Cover.NONE);
            assertTrue(window <= WIDE && window % 2 == 0 && w - window >= 8, w + " wide: " + window);
        }
        for (int h = 208; h <= 540; h++) {
            int window = MayorLayout.windowHeight(h, HIGH, Cover.NONE);
            assertTrue(window <= HIGH && h - window >= 8, h + " high: " + window);
        }
        assertEquals(480, MayorLayout.windowWidth(640, WIDE, Cover.NONE));
        assertEquals(314, MayorLayout.windowHeight(360, HIGH, Cover.NONE));
        assertEquals(472, MayorLayout.windowWidth(480, WIDE, Cover.NONE));
        assertEquals(262, MayorLayout.windowHeight(270, HIGH, Cover.NONE));
        assertEquals(418, MayorLayout.windowWidth(427, WIDE, Cover.NONE));
        assertEquals(232, MayorLayout.windowHeight(240, HIGH, Cover.NONE));
    }

    /** With the book's cover round it nothing of it leaves the screen, and it is never less than the picture promised. */
    @Test
    void theBookFitsRoundTheWindow() {
        for (int w = 392; w <= 960; w++) {
            for (int h = 222; h <= 540; h++) {
                Cover cover = Cover.forBook(w, h, WIDE, HIGH);
                int windowW = MayorLayout.windowWidth(w, WIDE, cover);
                int windowH = MayorLayout.windowHeight(h, HIGH, cover);
                assertTrue(w - windowW - cover.across() >= 2 * MayorLayout.COVER_MARGIN, w + " x " + h);
                assertTrue(h - windowH - 2 * cover.top() >= 2 * MayorLayout.SCREEN_MARGIN, w + " x " + h);
                if (cover == Cover.FULL) assertTrue(windowW == WIDE && windowH == HIGH);
            }
        }
        assertEquals(Cover.FULL, Cover.forBook(640, 360, WIDE, HIGH));
        assertEquals(IN_THE_BOOK[0][0], MayorLayout.windowWidth(480, WIDE, Cover.SMALL));
        assertEquals(IN_THE_BOOK[0][1], MayorLayout.windowHeight(270, HIGH, Cover.SMALL));
        assertEquals(IN_THE_BOOK[1][0], MayorLayout.windowWidth(427, WIDE, Cover.SMALL));
        assertEquals(IN_THE_BOOK[1][1], MayorLayout.windowHeight(240, HIGH, Cover.SMALL));
    }

    // ---- The Overview -----------------------------------------------------------------------------------------

    /** Both boxes end at the page's bottom, no block touches another, and every line is in its box. */
    @Test
    void theOverviewIsLevelAndNothingMeets() {
        List<String> scrolls = new ArrayList<>();
        for (MayorLayout layout : everyWindow()) {
            Box page = layout.content();
            for (int gifts = 0; gifts <= 2; gifts++) {
                for (int parts = 0; parts <= 5; parts++) {
                    for (int extra = 0; extra <= 1; extra++) {
                        OverviewLayout at = new OverviewLayout(page, layout.gap(), parts, extra, gifts);
                        String where = page + " gifts " + gifts + " parts " + parts + " extra " + extra;
                        List<Box> blocks = new ArrayList<>(List.of(at.head, at.warning, at.people, at.lately));
                        blocks.addAll(List.of(at.gifts));
                        blocks.addAll(List.of(at.tiles));
                        blocks.addAll(List.of(at.parts));
                        assertEquals(4 + gifts + OverviewLayout.TILES + parts, blocks.size());
                        for (Box each : blocks) {
                            assertTrue(each.w() > 0 && each.h() > 0 && each.x() >= page.x() && each.right() <= page.right(), where);
                            for (Box other : blocks) assertTrue(each == other || !each.meets(other), where + ": " + each + other);
                        }
                        assertTrue(page.holds(at.head) && page.holds(at.rest), where);
                        checkShared(List.of(at.tiles), new Box(page.x(), at.tiles[0].y(), page.w(), at.tiles[0].h()), layout.gap());
                        assertTrue(at.tiles[0].h() >= OverviewLayout.TILE_MIN, where);
                        assertEquals(page.x(), at.people.x(), where);
                        assertEquals(page.right(), at.lately.right(), where);
                        assertEquals(at.people.bottom(), at.lately.bottom(), where);
                        assertTrue(at.people.bottom() >= page.bottom(), where);
                        for (int i = 0; i < 4; i++) {
                            assertTrue(at.people.holds(at.bar(i)) && at.bar(i).h() >= OverviewLayout.LINE_MIN, where + " bar " + i);
                        }
                        assertTrue(at.latelyRoom() >= 4, where);
                        for (int i = 0; i < at.latelyRoom(); i++) {
                            assertTrue(at.lately.holds(at.latelyLine(i)) && at.latelyLine(i).h() >= OverviewLayout.LINE_MIN, where + " line " + i);
                        }
                        if (at.bottom() > page.bottom() && page.h() >= (gifts > 0 ? 157 : 133) && parts == 0 && extra == 0) scrolls.add(where);
                    }
                }
            }
        }
        assertEquals(List.of(), scrolls.subList(0, Math.min(3, scrolls.size())), "the usual Overview must fit without scrolling");
    }

    /** At 1080p Auto, on a smaller screen and in a big window, with both gifts and without: all on one page. */
    @Test
    void theOverviewHasEverythingAtTheUsualSizes() {
        for (int[] size : new int[][] {{WIDE, HIGH}, {472, 262}, {418, 232}}) {
            for (int gifts = 0; gifts <= 2; gifts += 2) {
                MayorLayout layout = new MayorLayout(size[0], size[1]);
                OverviewLayout at = new OverviewLayout(layout.content(), layout.gap(), 0, 0, gifts);
                assertEquals(layout.content().bottom(), at.bottom(), size[0] + " x " + size[1] + " gifts " + gifts);
            }
        }
    }

    // ---- Even spacing -----------------------------------------------------------------------------------------

    @Test
    void theContentIsEvenOnAllFourSides() {
        for (MayorLayout layout : everyWindow()) {
            Box body = layout.body();
            Box content = layout.content();
            int left = content.x() - body.x();
            assertEquals(left, body.right() - content.right());
            assertEquals(left, content.y() - body.y());
            assertEquals(left, body.bottom() - content.bottom());
            assertTrue(content.w() > 300 && content.h() > 100);
        }
    }

    @Test
    void aRowOfButtonsEndsFlush() {
        for (MayorLayout layout : everyWindow()) {
            Box bar = layout.bar();
            assertEquals(layout.content().y(), bar.y());
            for (int count = 1; count <= 7; count++) {
                List<Box> buttons = new ArrayList<>();
                for (int i = 0; i < count; i++) buttons.add(layout.share(bar, i, count));
                checkShared(buttons, bar, layout.gap());
            }
        }
    }

    private static void checkShared(List<Box> boxes, Box row, int gap) {
        assertEquals(row.x(), boxes.get(0).x());
        assertEquals(row.right(), boxes.get(boxes.size() - 1).right());
        for (int i = 0; i < boxes.size(); i++) {
            assertTrue(row.holds(boxes.get(i)));
            assertTrue(Math.abs(boxes.get(i).w() - boxes.get(0).w()) <= 1);
            if (i > 0) assertEquals(gap, boxes.get(i).x() - boxes.get(i - 1).right());
        }
    }

    @Test
    void cardsBesideTheMapEndLevelWithIt() {
        for (MayorLayout layout : everyWindow()) {
            Box rest = layout.below(layout.bar());
            for (int count = 1; count <= 5; count++) {
                Box last = MayorLayout.shareDown(rest, count - 1, count, layout.gap());
                assertEquals(rest.y(), MayorLayout.shareDown(rest, 0, count, layout.gap()).y());
                assertEquals(layout.content().bottom(), last.bottom());
            }
        }
    }

    /** The land map keeps its shape, stays in its room and is as big as it can be. */
    @Test
    void theMapFitsItsRoom() {
        for (int across = 1; across <= 40; across++) {
            for (int down = 1; down <= 40; down++) {
                for (MayorLayout layout : List.of(new MayorLayout(WIDE, HIGH), new MayorLayout(396, 218))) {
                    Box room = layout.below(layout.bar());
                    Box map = MayorLayout.fit(room, across, down, 1);
                    assertTrue(room.holds(map) && map.w() > 0 && map.h() > 0, across + " x " + down + ": " + map);
                }
            }
        }
    }

    /** "Lately" once drew a line past its box: a box now asks how many lines it holds. */
    @Test
    void linesNeverLeaveTheirBox() {
        for (int h = 0; h <= 200; h++) {
            int lines = MayorLayout.lines(h, 20, 12, 4);
            assertTrue(lines == 0 || 20 + lines * 12 + 4 <= h, h + " high: " + lines);
            assertTrue(20 + (lines + 1) * 12 + 4 > h, h + " high could hold more than " + lines);
        }
    }

    // ---- Lists ------------------------------------------------------------------------------------------------

    /** A list as its tab will lay it out: the blocks above it, and today's numbers to compare with. */
    private enum TabList {
        BUILDINGS(23, 6, 2, 2, 18, 18),
        VILLAGERS(26, 6, 2, 2, 18),
        SHOP(30, 6, 2, 2),
        LOG(30, 6, 2, 1),
        /** Its two lines of text stand above the list. */
        PROFESSIONS(30, 5, 1, 1, 21);

        final int step;
        final int fullRows;
        final int minRows;
        final int columns;
        final int[] above;

        TabList(int step, int fullRows, int minRows, int columns, int... above) {
            this.step = step;
            this.fullRows = fullRows;
            this.minRows = minRows;
            this.columns = columns;
            this.above = above;
        }

        Box area(MayorLayout layout) {
            Box block = layout.bar();
            for (int h : above) block = layout.under(block, h);
            return layout.below(block);
        }

        MayorLayout.Rows rows(MayorLayout layout, int size) {
            return MayorLayout.rows(area(layout), columns, step, size);
        }

        /** Rows on a screen this high before the window grew ({@code MayorStatsScreen.rowsLost}). */
        int rowsToday(int screenHeight) {
            int need = 284 - Math.min(284, Math.max(200, screenHeight - 8));
            return need <= 0 ? fullRows : fullRows - Math.min(fullRows - minRows, (need + step - 1) / step);
        }
    }

    @Test
    void everyListEndsAtTheBottomWithEqualColumns() {
        for (MayorLayout layout : everyWindow()) {
            for (TabList list : TabList.values()) {
                for (int size : new int[] {0, 1, 5, 500}) {
                MayorLayout.Rows rows = list.rows(layout, size);
                Box frame = rows.frame();
                assertEquals(layout.content().x(), frame.x());
                assertEquals(layout.content().bottom(), frame.bottom());
                // A bar only when it can move; without one the list itself ends at the right margin.
                boolean scrolls = rows.maxScroll() > 0;
                assertEquals(size > rows.count() * list.columns, scrolls);
                assertEquals(layout.content().right(), scrolls ? rows.scrollbar().right() : frame.right());
                if (scrolls) assertTrue(!frame.meets(rows.scrollbar()));
                int width = rows.card(0, 0).w();
                int height = rows.card(0, 0).h();
                for (int row = 0; row < rows.count(); row++) {
                    for (int column = 0; column < list.columns; column++) {
                        Box card = rows.card(row, column);
                        assertTrue(frame.holds(card), list + " card outside its list");
                        assertEquals(width, card.w(), list + " columns not equal");
                        assertTrue(Math.abs(card.h() - height) <= 1, list + " rows not equal");
                        if (column > 0) assertTrue(!card.meets(rows.card(row, column - 1)));
                        if (row > 0) assertEquals(MayorLayout.CARD_GAP, card.y() - rows.card(row - 1, column).bottom());
                    }
                }
                // The last card is as far from the list's edge as the first.
                assertEquals(rows.card(0, 0).y() - frame.y(), frame.bottom() - rows.card(rows.count() - 1, 0).bottom());
                assertEquals(rows.card(0, 0).x() - frame.x(), frame.right() - rows.card(0, list.columns - 1).right());
                }
            }
        }
    }

    @Test
    void noListShowsFewerRowsThanToday() {
        List<String> fewer = new ArrayList<>();
        for (int screen = 208; screen <= 540; screen++) {
            MayorLayout layout = new MayorLayout(420, MayorLayout.windowHeight(screen, HIGH, Cover.NONE));
            for (TabList list : TabList.values()) {
                int rows = list.rows(layout, 99).count();
                if (rows < list.rowsToday(screen)) fewer.add(list + " on " + screen + ": " + rows + ", today " + list.rowsToday(screen));
            }
        }
        assertEquals(List.of(), fewer);
    }

    /** Scrolled to the end, the last card is on screen and the thumb stays inside its track. */
    @Test
    void everyCardCanBeReached() {
        for (int size = 0; size <= 120; size++) {
            for (MayorLayout layout : List.of(new MayorLayout(380, 200), new MayorLayout(WIDE, HIGH))) {
                for (TabList list : TabList.values()) {
                    MayorLayout.Rows rows = list.rows(layout, size);
                    int shown = (rows.maxScroll() + rows.count()) * list.columns;
                    assertTrue(shown >= size && (rows.maxScroll() == 0 || shown - size < list.columns), list + " with " + size);
                    int thumb = MayorLayout.thumb(rows.frame().h(), rows.count(), rows.needed());
                    assertTrue(thumb >= 18 && thumb <= rows.frame().h());
                }
            }
        }
    }

    /** What the pictures of 12-26 promise. */
    @Test
    void theBigWindowShowsOneRowMore() {
        MayorLayout big = new MayorLayout(WIDE, HIGH);
        assertEquals(7, TabList.BUILDINGS.rows(big, 99).count());
        assertEquals(7, TabList.VILLAGERS.rows(big, 99).count());
        assertEquals(7, TabList.SHOP.rows(big, 99).count());
        assertEquals(7, TabList.LOG.rows(big, 99).count());
        assertEquals(6, TabList.PROFESSIONS.rows(big, 99).count());
    }
}
