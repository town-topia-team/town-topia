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

    private static final int MOST_W = 480;
    private static final int MOST_H = 290;
    /** Between the window and the screen's edge, and inside the window. */
    private static final int AIR = 4;
    private static final int EDGE = 8;
    static final int GAP = 4;
    static final int WISH_H = 12;
    static final int BUTTON_H = 16;
    static final int PATHS = 4;
    /** Between two paths. */
    private static final int PATH_GAP = 2;
    /** The line under the paths: colour key, or what the last click did. */
    static final int FOOT_H = 14;
    /** A path's coloured name ends in a point this wide. */
    static final int POINT = 6;
    /** The panel's bottom: the next size and its two bars. */
    static final int NEXT_H = 44;

    final Box window;
    /** Under the header. */
    final Box page;
    /** The smallest screens: smaller faces and boxes. */
    final boolean tight;

    BoardLayout(int screenW, int screenH) {
        int w = Math.min(MOST_W, screenW - 2 * AIR);
        int h = Math.min(MOST_H, screenH - 2 * AIR);
        window = new Box((screenW - w) / 2, (screenH - h) / 2, w, h);
        page = new Box(window.x() + EDGE, window.y() + 27, w - 2 * EDGE, h - 27 - EDGE);
        tight = w < 452;
    }

    /** One of {@code count} equal boxes beside each other; the last one takes the odd pixels. */
    static Box across(Box in, int count, int i, int gap) {
        int w = (in.w() - (count - 1) * gap) / count;
        int x = in.x() + i * (w + gap);
        return new Box(x, in.y(), i == count - 1 ? in.right() - x : w, in.h());
    }

    /** The tabs end at the page's right side; {@code widths} are what their words need. */
    Box tab(int i, int... widths) {
        int x = page.right();
        for (int k = widths.length - 1; k > i; k--) x -= widths[k] + GAP;
        return new Box(x - widths[i], window.y() + 3, widths[i], 20);
    }

    // --- both pages -------------------------------------------------------------------------------------------------

    /** The panel on the right: whoever is picked. */
    Box side() {
        int w = tight ? 122 : 138;
        return new Box(page.right() - w, page.y(), w, page.h());
    }

    /** Left of the panel. */
    Box left() { return new Box(page.x(), page.y(), side().x() - 6 - page.x(), page.h()); }

    Box foot() {
        Box left = left();
        return new Box(left.x(), left.bottom() - 9, left.w(), 9);
    }

    /** What stands in the panel, without its edge. */
    Box sideText() {
        Box side = side();
        return new Box(side.x() + EDGE, side.y() + 1, side.w() - 2 * EDGE, side.h() - 2);
    }

    // --- people -----------------------------------------------------------------------------------------------------

    Box path(int row) {
        Box left = left();
        int h = (left.h() - FOOT_H - (PATHS - 1) * PATH_GAP) / PATHS;
        return new Box(left.x(), left.y() + row * (h + PATH_GAP), left.w(), h);
    }

    /** The path's name, with the people who are there from the start under it. */
    Box ribbon(int row) {
        Box path = path(row);
        return new Box(path.x(), path.y(), tight ? 54 : 62, path.h());
    }

    /** Somebody who is there from the start, small, under the path's name. */
    Box starter(int row, int i, int count) {
        Box ribbon = ribbon(row);
        int size = tight ? 15 : 17;
        int x = ribbon.x() + (ribbon.w() - count * (size + 2) + 2) / 2;
        return new Box(x + i * (size + 2), ribbon.bottom() - size - (tight ? 5 : 7), size, size);
    }

    /** From the ribbon's point to the banner. */
    private Box walk(int row) {
        Box path = path(row);
        int x = ribbon(row).right() + POINT;
        return new Box(x, path.y(), path.right() - (tight ? 17 : 21) - x, path.h());
    }

    private int faceSize(int row) {
        return Math.min(path(row).h() - (tight ? 18 : 20), walk(row).w() / 4 - (tight ? 22 : 24));
    }

    /** The {@code i}th of {@code count} people on a path; two pixels round it belong to its frame. */
    Box person(int row, int i, int count) {
        Box walk = walk(row);
        int size = faceSize(row);
        int each = walk.w() / count;
        // Three have room to spare: half of it stands behind them, so the last is not glued to the banner.
        int back = 4 + (count < 4 ? (each - size - 24) / 2 - 2 : 0);
        return new Box(walk.x() + (i + 1) * each - size - back, walk.y() + (tight ? 4 : 5), size, size);
    }

    /** Under the face; as wide as it can be without meeting the next one's. */
    Box personName(int row, int i, int count) {
        Box one = person(row, i, count);
        int w = walk(row).w() / count - 2;
        return new Box(one.x() + one.w() / 2 - w / 2, one.bottom() + (tight ? 3 : 4), w, 8);
    }

    /** The line that leads to somebody, from the one before. */
    Box link(int row, int i, int count) {
        Box one = person(row, i, count);
        int x = i == 0 ? walk(row).x() : person(row, i - 1, count).right() + 2;
        return new Box(x, one.y() + one.h() / 2 - 1, one.x() - 2 - x, 3);
    }

    /** The building they ask for, in the middle of that line. */
    Box linkToken(int row, int i, int count) {
        Box link = link(row, i, count);
        int size = tight ? 14 : 16;
        return new Box(link.x() + (link.w() - size) / 2, link.y() + 1 - size / 2, size, size);
    }

    /** At the end of a path. */
    Box banner(int row) {
        Box path = path(row);
        Box one = person(row, 0, 1);
        return new Box(path.right() - (tight ? 16 : 19), one.y() + 2, 14, 22);
    }

    /** The line from the last one to the banner. */
    Box lastLink(int row, int count) {
        Box one = person(row, count - 1, count);
        int x = one.right() + 2;
        return new Box(x, one.y() + one.h() / 2 - 1, banner(row).x() - 1 - x, 3);
    }

    // --- the panel --------------------------------------------------------------------------------------------------

    /** The next size, at the panel's bottom. */
    Box next() {
        Box text = sideText();
        return new Box(text.x(), side().bottom() - NEXT_H, text.w(), NEXT_H);
    }

    Box sideButton(int i, int count) {
        Box text = sideText();
        return across(new Box(text.x(), next().y() - 6 - BUTTON_H, text.w(), BUTTON_H), count, i, GAP);
    }

    /** Paying steps back behind inviting: a small square at the right end of the button row. */
    Box payButton() {
        Box row = sideButton(0, 1);
        return new Box(row.right() - BUTTON_H, row.y(), BUTTON_H, BUTTON_H);
    }

    /** Invite: all of the row that {@link #payButton} leaves. */
    Box mainButton() {
        Box row = sideButton(0, 1);
        return new Box(row.x(), row.y(), row.w() - BUTTON_H - GAP, row.h());
    }

    /** Name, job, {@code lines} about the job, then the wishes. */
    static int wordsHeight(int lines, int wishes) { return 7 + 11 + 11 + lines * 10 + 4 + wishes * WISH_H; }

    /** The picture gives way to the words under it. */
    Box sidePicture(int lines, int wishes) {
        Box side = side();
        int room = sideButton(0, 1).y() - 2 - (side.y() + 1) - wordsHeight(lines, wishes);
        return new Box(side.x() + 1, side.y() + 1, side.w() - 2, Math.min(tight ? 48 : 64, room));
    }

    // --- hire -------------------------------------------------------------------------------------------------------

    static final int POSTERS = 3;
    static final int CARDS = 5;
    /** What a poster's coloured part ends in. */
    static final int POSTER_POINT = 5;
    /** Under a face: a coloured line, the name, the job and when they leave. */
    private static final int CARD_WORDS = 38;
    static final int ROW_H = 15;
    static final int JOB_COLUMNS = 3;
    static final int JOB_ROWS = 7;

    Box poster(int i) {
        Box left = left();
        return across(new Box(left.x(), left.y() + 12, left.w(), tight ? 30 : 36), POSTERS, i, GAP);
    }

    /** The poster's coloured part, without its point. */
    Box posterSign(int i) {
        Box poster = poster(i);
        return new Box(poster.x(), poster.y(), poster.h() - 6, poster.h());
    }

    /** Takes it down. */
    Box posterOff(int i) {
        Box poster = poster(i);
        return new Box(poster.right() - 11, poster.y(), 11, 11);
    }

    /** The line over the people. */
    Box peopleTitle() {
        Box left = left();
        return new Box(left.x(), poster(0).bottom() + 7, left.w(), 9);
    }

    /** 0 is back, 1 is on; the page's number stands between them. */
    Box pager(int i) {
        Box title = peopleTitle();
        return new Box(title.right() - (i == 0 ? 52 : 12), title.y() - 2, 12, 11);
    }

    /** Everybody's cards, or the words when nobody is there. */
    Box cards() {
        Box title = peopleTitle();
        int y = title.y() + 13;
        return new Box(title.x(), y, title.w(), foot().y() - 6 - y);
    }

    Box card(int i) { return across(cards(), CARDS, i, GAP); }

    Box cardFace(int i) {
        Box card = card(i);
        return new Box(card.x() + 1, card.y() + 1, card.w() - 2, card.h() - 2 - CARD_WORDS);
    }

    /** Which job: over posters and people, down to the last line. */
    Box jobs() {
        Box left = left();
        return new Box(left.x(), left.y(), left.w(), foot().y() - 5 - left.y());
    }

    Box jobsBack() {
        Box jobs = jobs();
        return new Box(jobs.right() - 50, jobs.y() + 3, 46, 13);
    }

    Box job(int i) {
        Box jobs = jobs();
        int y = jobs.y() + 19, h = (jobs.bottom() - 4 - y - (JOB_ROWS - 1) * 2) / JOB_ROWS;
        return across(new Box(jobs.x() + 4, y + i / JOB_COLUMNS * (h + 2), jobs.w() - 8, h), JOB_COLUMNS, i % JOB_COLUMNS, 2);
    }

    /** The panel: {@code rows} jobs they know, and whether another one can be picked. */
    Box hirePicture(int rows, boolean other) {
        Box side = side();
        int words = 7 + 36 + 12 + rows * ROW_H + (other ? 13 : 0) + 5 + (hireButton().h() + 7);
        return new Box(side.x() + 1, side.y() + 1, side.w() - 2, Math.min(tight ? 44 : 60, side.h() - 3 - words));
    }

    /** Name, when they leave, what they are like: 11 pixels each. */
    int hireWords(int rows, boolean other) { return hirePicture(rows, other).bottom() + 7; }

    Box jobRow(int i, int rows, boolean other) {
        Box text = sideText();
        return new Box(text.x() - 3, hireWords(rows, other) + 36 + 9 + i * ROW_H, text.w() + 6, ROW_H);
    }

    Box otherJob(int rows, boolean other) {
        Box row = jobRow(rows, rows, other);
        return new Box(row.x(), row.y() + 1, row.w(), 12);
    }

    Box hireButton() {
        Box text = sideText();
        int h = tight ? 16 : 19;
        return new Box(text.x(), side().bottom() - 7 - h, text.w(), h);
    }
}
