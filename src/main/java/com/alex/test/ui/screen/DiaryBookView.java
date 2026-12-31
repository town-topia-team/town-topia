package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillagerDiary;
import com.alex.test.network.VillagerDiaryPayloads;
import com.alex.test.village.brain.DiaryRibbons;
import com.alex.test.village.brain.WorkJournal;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static com.alex.test.ui.screen.DiaryPaper.*;

/**
 * The villager screen's Diary tab: the open book itself (diary polish round 5). It knows which day is open
 * ({@link DiaryTurning}), asks the server for its page, and turns the leaf when the page is there; the writing is on a
 * {@link DiaryPage} (one day) or the {@link DiaryCover}. Around them: the folded corners, the ribbons of the special
 * days, the tab to the inside of the cover and the one back to today.
 */
final class DiaryBookView {

    /** How long a leaf takes to turn over, and how wide its shadow is. */
    private static final long SWEEP_MS = 150L;
    private static final int SHADOW = 7;
    /** A page that takes longer than this says so. */
    private static final long SLOW_MS = 400L;
    private static final int RIBBON_H = 7, RIBBON_STEP = 10, TAB_H = 15;
    private static final int COL_TAB = 0xFF8A6238, COL_DARK_EDGE = 0xFF9A94A2;

    private final Font font;
    private final List<WorkJournal.Line> oldLines;
    private final List<WorkJournal.Good> oldGood;
    private final Profession job;
    private final int villagerId;
    /** A page has a voice of its own: each is worded with the jobs of its own day. */
    private final Supplier<DiaryVoice> voice;

    private final DiaryTurning turning = new DiaryTurning();
    /** Pages read since the screen was opened. */
    private final Map<Long, DiaryPage> pages = new HashMap<>();
    @Nullable private DiaryCover inside;
    /** The book's own first page. */
    private long bookStart = -1;

    /** A leaf of a day, or the inside of the cover. */
    private record Open(Spread spread, int leaf) {
        boolean isAfter(Open other) {
            return spread.place() != other.spread.place() ? spread.place() > other.spread.place() : leaf > other.leaf;
        }

        boolean isAt(Open other) {
            return spread.place() == other.spread.place() && leaf == other.leaf;
        }
    }

    /** What lies open, and while a leaf turns what lay open before. */
    @Nullable private Open shown, before;
    private long sweptAt;
    /** The leaf of the wanted day the player wants, {@link #LAST} for its last one, whichever that is. */
    private int leaf;
    private static final int LAST = Integer.MAX_VALUE;
    /** How far the wheel turned since the last leaf: a touchpad sends many small steps. */
    private double wheel;
    /** When the player began to wait for a page; 0 when not waiting. */
    private long waitingSince;

    private record Spot(int[] box, long day) {}
    /** The ribbons' places; made anew every frame. */
    private final List<Spot> spots = new ArrayList<>();
    private int[] backBox = new int[0], nextBox = new int[0], coverBox = new int[0], todayBox = new int[0];

    DiaryBookView(Font font, List<WorkJournal.Line> diary, List<WorkJournal.Good> goodDays, Profession job, int villagerId,
                  float[] leanings, int diaryNumber) {
        this.font = font;
        this.oldLines = diary;
        this.oldGood = goodDays;
        this.job = job;
        this.villagerId = villagerId;
        this.voice = () -> new DiaryVoice(leanings, job, diaryNumber);
        ClientVillagerDiary.newBook();
        // Asked for as the screen opens, so the page is there when the tab is clicked.
        ask(Util.getMillis());
    }

    private void ask(long now) {
        long day = turning.toAsk(now);
        if (day != DiaryTurning.NOTHING) PacketDistributor.sendToServer(new VillagerDiaryPayloads.Request(villagerId, day));
    }

    /** Takes the pages that came, and asks for what is missing. */
    private void update(long now) {
        VillagerDiaryPayloads.Page page;
        while ((page = ClientVillagerDiary.next(villagerId)) != null) {
            bookStart = page.firstDay();
            long wanted = turning.wanted();
            if (turning.answered(page.day(), page.today(), firstDay(page), now)) {
                pages.clear();
                inside = null;
                // Along to the villager's new page, from its beginning.
                if (turning.wanted() != wanted) leaf = 0;
            }
            DiaryPage old = pages.get(page.day());
            if (old == null || !old.says(page.entries())) {
                pages.put(page.day(), new DiaryPage(font, oldLines, oldGood, job, villagerId, voice.get(), page.day(), page.today(), bookStart, page.entries()));
            }
        }
        VillagerDiaryPayloads.Cover cover = turning.isOpen() ? ClientVillagerDiary.coverOf(villagerId) : null;
        turning.hasCover(cover != null);
        if (cover != null && (inside == null || inside.cover != cover)) {
            // The cover is about who it is now.
            DiaryVoice own = voice.get();
            own.as(job);
            inside = new DiaryCover(font, own, cover, bookStart, turning.today());
        }
        ask(now);
    }

    /** What the player wants to see, when it is here; null while its page is on the way. */
    @Nullable
    private Spread wanted() {
        return turning.atCover() ? inside : turning.isOpen() ? pages.get(turning.wanted()) : null;
    }

    /** Turns to the wanted leaf when it is there. The same one with new words on it just changes. */
    private void turnTo(Book book, DiaryPage.Now rightNow, long now) {
        Spread wanted = wanted();
        waitingSince = wanted != null || shown == null ? 0L : waitingSince == 0L ? now : waitingSince;
        if (wanted != null) {
            int at = 0;
            if (wanted instanceof DiaryPage page) {
                page.now(rightNow);
                at = leaf = Math.clamp(leaf, 0, page.leaves(book) - 1);
            }
            Open open = new Open(wanted, at);
            if (shown != null && !open.isAt(shown)) {
                before = shown;
                sweptAt = now;
            }
            shown = open;
        }
        if (now - sweptAt >= SWEEP_MS) before = null;
    }

    /** The open day has a leaf that many further on; never while another day's page is on its way. */
    private boolean hasLeaf(int step) {
        if (shown == null || shown.spread() != wanted() || !(shown.spread() instanceof DiaryPage page)) return false;
        return leaf + step >= 0 && leaf + step < page.leaves();
    }

    /**
     * The first day there is to read: the book's own first page. Only a villager from before the book may have something
     * for yesterday all the same, in its two-day notes (diary polish round 1: a newcomer's book had an empty page from
     * before it came).
     */
    private long firstDay(VillagerDiaryPayloads.Page page) {
        if (page.firstDay() < page.today()) return page.firstDay();
        VillagerDiaryPayloads.Cover cover = ClientVillagerDiary.coverOf(villagerId);
        boolean cameSince = cover != null && cover.found().came() >= 0;
        boolean notes = oldLines.stream().anyMatch(line -> line.daysAgo() == 1) || oldGood.stream().anyMatch(good -> good.daysAgo() == 1);
        return notes && !cameSince ? page.today() - 1 : page.firstDay();
    }

    /** The Diary tab is clicked: today's page is read again. */
    void opened() {
        long now = Util.getMillis();
        // What came while the Profile was shown can be old already.
        update(now);
        turning.freshen(now);
    }

    void render(GuiGraphics graphics, int x, int y, int width, int height, WorkReason why, @Nullable Item item,
                String note, int mouseX, int mouseY) {
        long now = Util.getMillis();
        update(now);
        Book book = new Book(x + 4, y + 4, width - 8, height - 8);
        DiaryPage.Now rightNow = new DiaryPage.Now(why, item, note, turning.today());
        turnTo(book, rightNow, now);
        drawBook(graphics, book);
        spots.clear();
        coverBox = todayBox = backBox = nextBox = new int[0];
        if (shown == null) {
            // Just opened: two empty pages and one line until the first page is there (diary polish round 1).
            centred(graphics, font, Tr.s("screen.dynamicvillages.diary.turning", "Turning the page..."),
                    book.leftX(), book.y() + (book.height() - LINE) / 2, book.leftWidth(), COL_INK_SOFT);
            return;
        }
        List<Component> hover = null;
        if (before == null) {
            hover = drawOpen(graphics, shown, book, rightNow, mouseX, mouseY);
        } else {
            sweep(graphics, book, rightNow, (now - sweptAt) / (float) SWEEP_MS);
        }
        if (waitingSince > 0L && now - waitingSince >= SLOW_MS) {
            // The page that is open stays; only its first line says that another one is on its way.
            graphics.fill(book.leftX(), book.top() - 1, book.leftX() + book.leftWidth(), book.top() + LINE - 1, COL_PAGE);
            centred(graphics, font, DiaryPaper.cut(font, Tr.s("screen.dynamicvillages.diary.turning_to", "Turning to %s...",
                    dayName(turning.wanted(), turning.today())), book.leftWidth()), book.leftX(), book.top(), book.leftWidth(), COL_INK_SOFT);
        }

        boolean earlier = hasLeaf(-1), later = hasLeaf(1);
        backBox = corner(graphics, book.x() + 3, book.bottom() - 3, false, earlier || turning.canGoBack(), mouseX, mouseY);
        nextBox = corner(graphics, book.right() - 3, book.bottom() - 3, true, later || turning.canGoOn(), mouseX, mouseY);
        if (hit(backBox, mouseX, mouseY)) {
            hover = List.of(Component.literal(earlier ? Tr.s("screen.dynamicvillages.diary.leaf_before", "Earlier the same day")
                    : turning.coverIsNext() ? DiaryCoverWords.inside() : Tr.s("screen.dynamicvillages.diary.day_before", "Day before")));
        }
        if (hit(nextBox, mouseX, mouseY)) {
            hover = List.of(Component.literal(later ? Tr.s("screen.dynamicvillages.diary.leaf_after", "Later the same day")
                    : turning.atCover() ? Tr.s("screen.dynamicvillages.diary.cover.to_first", "To the first page")
                    : Tr.s("screen.dynamicvillages.diary.day_after", "Day after")));
        }
        List<Component> marked = edges(graphics, book, mouseX, mouseY);
        if (marked != null) hover = marked;
        if (hover != null) graphics.renderComponentTooltip(font, hover, mouseX, mouseY);
    }

    @Nullable
    private static List<Component> drawOpen(GuiGraphics graphics, Open open, Book book, DiaryPage.Now now, int mouseX, int mouseY) {
        if (open.spread() instanceof DiaryPage page) page.now(now);
        return open.spread().draw(graphics, book, open.leaf(), mouseX, mouseY);
    }

    /** A dark cover peeking out, two parchment pages, the spine. */
    private static void drawBook(GuiGraphics graphics, Book book) {
        int x = book.x(), y = book.y(), right = book.right(), bottom = book.bottom(), mid = book.middle();
        graphics.fill(x, y, right, bottom, COL_COVER);
        graphics.fill(x + 3, y + 3, mid - 1, bottom - 3, COL_PAGE);
        graphics.fill(mid + 1, y + 3, right - 3, bottom - 3, COL_PAGE);
        graphics.fill(x + 3, bottom - 5, right - 3, bottom - 3, COL_PAGE_EDGE);
        graphics.fill(mid - 4, y + 3, mid - 1, bottom - 3, COL_PAGE_EDGE);
        graphics.fill(mid + 1, y + 3, mid + 4, bottom - 3, COL_PAGE_EDGE);
        graphics.fill(mid - 1, y + 1, mid + 1, bottom - 1, COL_SPINE);
    }

    /**
     * The leaf on its way over: what lay open is still there on the side the edge has not reached, what comes is there
     * behind it, and the edge throws a little shadow. A later day turns from right to left, an earlier one back.
     */
    private void sweep(GuiGraphics graphics, Book book, DiaryPage.Now now, float time) {
        boolean later = shown.isAfter(before);
        float gone = Math.clamp(time, 0f, 1f);
        gone = gone * gone * (3f - 2f * gone);
        int left = book.x() + 3, right = book.right() - 3, top = book.y() + 3, bottom = book.bottom() - 3;
        int edge = Math.round(later ? right - gone * (right - left) : left + gone * (right - left));
        clipped(graphics, left, top, edge, bottom, later ? before : shown, book, now);
        clipped(graphics, edge, top, right, bottom, later ? shown : before, book, now);
        for (int i = 0; i < SHADOW; i++) {
            int shade = (0x38 - i * 8) << 24, at = later ? edge + i : edge - 1 - i;
            if (at >= left && at < right) graphics.fill(at, top, at + 1, bottom, shade);
        }
        int lit = later ? edge - 1 : edge;
        if (lit >= left && lit < right) graphics.fill(lit, top, lit + 1, bottom, COL_PAGE_EDGE);
    }

    private static void clipped(GuiGraphics graphics, int left, int top, int right, int bottom, Open open, Book book, DiaryPage.Now now) {
        if (right <= left) return;
        graphics.enableScissor(left, top, right, bottom);
        drawOpen(graphics, open, book, now, -1, -1);
        graphics.disableScissor();
    }

    /**
     * What sticks out of the book: at its left edge the tab to the inside of the cover, at its right edge the ribbons,
     * oldest on top, the open day's pulled out further, and under them the tab back to today while another day is open.
     * Returns the hover words of the one under the mouse.
     */
    @Nullable
    private List<Component> edges(GuiGraphics graphics, Book book, int mouseX, int mouseY) {
        List<Component> hover = null;
        boolean flyleaf = turning.atCover();
        int x = book.x(), page = book.right() - 3;
        if (turning.isOpen() && inside != null) {
            int tabY = book.y() + 6;
            coverBox = new int[] {x - 4, tabY - 1, x + 8, tabY + TAB_H + 1};
            boolean over = hit(coverBox, mouseX, mouseY);
            int tabRight = x + (flyleaf ? 9 : over ? 7 : 5);
            graphics.fill(x - 3, tabY, tabRight, tabY + TAB_H, COL_TAB);
            graphics.fill(x - 3, tabY + TAB_H - 1, tabRight, tabY + TAB_H, COL_SPINE);
            // Two lines, like a title pressed into the leather.
            graphics.fill(x - 1, tabY + 4, tabRight - 2, tabY + 5, over ? COL_PAGE : COL_PAGE_EDGE);
            graphics.fill(x - 1, tabY + 8, tabRight - 2, tabY + 9, over ? COL_PAGE : COL_PAGE_EDGE);
            if (over) {
                hover = List.of(Component.literal(DiaryCoverWords.inside()).withColor(VillagerScreen.COL_TEXT),
                        Component.literal(DiaryCoverWords.insideTip()).withColor(VillagerScreen.COL_MUTED));
            }
        }
        int todayY = book.bottom() - 3 - 20 - TAB_H;
        if (turning.isOpen() && (flyleaf || turning.wanted() != turning.today())) {
            todayBox = new int[] {page - 6, todayY - 1, page + 7, todayY + TAB_H + 1};
            boolean over = hit(todayBox, mouseX, mouseY);
            int tabLeft = page - (over ? 5 : 3), tabRight = page + 6, middle = todayY + TAB_H / 2;
            graphics.fill(tabLeft, todayY, tabRight, todayY + TAB_H, COL_TAB);
            graphics.fill(tabLeft, todayY + TAB_H - 1, tabRight, todayY + TAB_H, COL_SPINE);
            // An arrow up to a line: on to the last page there is.
            int ink = over ? COL_PAGE : COL_PAGE_EDGE;
            for (int i = 0; i < 4; i++) graphics.fill(page - 1 + i, middle - 3 + i, page + i, middle + 4 - i, ink);
            graphics.fill(page + 3, middle - 3, page + 4, middle + 4, ink);
            if (over) {
                hover = List.of(Component.literal(Tr.s("screen.dynamicvillages.diary.today", "Today")).withColor(VillagerScreen.COL_TEXT),
                        Component.literal(Tr.s("screen.dynamicvillages.diary.to_today", "Click to open today's page.")).withColor(VillagerScreen.COL_MUTED));
            }
        }
        if (inside == null) return hover;
        int y = book.y() + 6;
        for (DiaryRibbons.Ribbon ribbon : inside.cover.found().ribbons()) {
            if (y + RIBBON_H > todayY - 1) break;
            int[] box = {page - 6, y - 1, page + 6, y + RIBBON_STEP - 1};
            boolean open = !flyleaf && ribbon.day() == turning.wanted(), over = hit(box, mouseX, mouseY);
            int left = page - (open ? 6 : over ? 4 : 1), end = page + 5, colour = DiaryCoverWords.colour(ribbon.kind());
            // The cloth's end is cut in to a point, like a real ribbon's.
            for (int row = 0; row < RIBBON_H; row++) {
                graphics.fill(left, y + row, end - Math.min(row, RIBBON_H - 1 - row), y + row + 1, colour);
            }
            graphics.fill(left, y + RIBBON_H - 1, end, y + RIBBON_H, 0x40000000);
            // Dark cloth on dark leather: its upper edge catches the light.
            if (ribbon.kind() == DiaryRibbons.Kind.LOSS) graphics.fill(left, y, end, y + 1, COL_DARK_EDGE);
            spots.add(new Spot(box, ribbon.day()));
            if (over) hover = DiaryCover.tip(ribbon, turning.today(), open);
            y += RIBBON_STEP;
        }
        return hover;
    }

    /** True when the click was for the book. */
    boolean mouseClicked(double mouseX, double mouseY) {
        if (hit(coverBox, mouseX, mouseY)) {
            pageSound(turning.cover(!turning.atCover()));
        } else if (hit(todayBox, mouseX, mouseY)) {
            toToday();
        } else if (hit(backBox, mouseX, mouseY)) {
            back();
        } else if (hit(nextBox, mouseX, mouseY)) {
            on();
        } else {
            Long day = dayAt(mouseX, mouseY);
            if (day == null) return false;
            toDay(day);
        }
        return true;
    }

    /** One leaf on, as the folded corner does: the rest of the day first, then the next day. */
    private void on() {
        if (hasLeaf(1)) {
            toLeaf(leaf + 1);
        } else if (turning.turn(1)) {
            leaf = 0;
            pageSound(true);
        }
    }

    /** One leaf back: the day before opens at its end, like any book. While a page is on its way every click is a day. */
    private void back() {
        if (hasLeaf(-1)) {
            toLeaf(leaf - 1);
        } else if (turning.turn(-1)) {
            // Behind the first day is the cover; the way back from it is to where the day was open.
            if (!turning.atCover()) leaf = LAST;
            pageSound(true);
        }
    }

    private void toLeaf(int to) {
        leaf = to;
        pageSound(true);
    }

    /** Opens a day at its beginning. */
    private void toDay(long day) {
        boolean another = turning.open(day) || leaf > 0;
        leaf = 0;
        pageSound(another);
    }

    /** The day of the ribbon, or of the row inside the cover, under the mouse; null for none. */
    @Nullable
    private Long dayAt(double mouseX, double mouseY) {
        for (Spot spot : spots) if (hit(spot.box(), mouseX, mouseY)) return spot.day();
        return inside != null && shown != null && shown.spread() == inside && turning.atCover() ? inside.dayAt(mouseX, mouseY) : null;
    }

    /**
     * Left and right turn a leaf like the folded corners, up and down only the leaves of the open day, Page Up and Page
     * Down whole days; Home opens the inside of the cover, End today.
     */
    boolean keyPressed(int key) {
        switch (key) {
            case InputConstants.KEY_LEFT -> back();
            case InputConstants.KEY_RIGHT -> on();
            case InputConstants.KEY_UP -> {
                if (hasLeaf(-1)) toLeaf(leaf - 1);
            }
            case InputConstants.KEY_DOWN -> {
                if (hasLeaf(1)) toLeaf(leaf + 1);
            }
            case InputConstants.KEY_PAGEUP -> wholeDays(-1);
            case InputConstants.KEY_PAGEDOWN -> wholeDays(1);
            case InputConstants.KEY_HOME -> {
                if (turning.cover(true)) pageSound(true);
                else if (!turning.atCover()) toDay(turning.first());
            }
            case InputConstants.KEY_END -> toToday();
            default -> {
                return false;
            }
        }
        return true;
    }

    private void wholeDays(int days) {
        if (!turning.turn(days)) return;
        leaf = 0;
        pageSound(true);
    }

    private void toToday() {
        toDay(turning.today());
        turning.freshen(Util.getMillis());
    }

    /** The sound of a page, when the book went to another one. */
    private static void pageSound(boolean toAnother) {
        if (toAnother) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
    }

    /** The wheel turns the leaves of the open day, one at a time; it never leaves the day. */
    void mouseScrolled(double scrollY) {
        if (scrollY == 0 || before != null) return;
        if (wheel * scrollY < 0) wheel = 0;
        wheel += scrollY;
        if (Math.abs(wheel) < 1) return;
        int step = wheel < 0 ? 1 : -1;
        wheel = 0;
        if (hasLeaf(step)) toLeaf(leaf + step);
    }

    /**
     * Round 7: a folded page corner in the page's bottom corner at ({@code cx}, {@code cy}): the turned-up paper,
     * its darker underside and a small arrow; bigger and darker under the mouse. Returns its click box, empty when off.
     */
    private static int[] corner(GuiGraphics graphics, int cx, int cy, boolean right, boolean on, int mouseX, int mouseY) {
        if (!on) return new int[0];
        int size = 16;
        int x0 = right ? cx - size : cx, x1 = right ? cx : cx + size;
        boolean over = inside(mouseX, mouseY, x0 - 2, cy - size - 2, x1 + 2, cy);
        int fold = over ? size : size - 3;
        for (int i = 0; i < fold; i++) {
            // Row i from the bottom: the fold's width shrinks by one each row up.
            int w = fold - i;
            int rowY = cy - 1 - i;
            int a = right ? cx - w : cx, b = right ? cx : cx + w;
            graphics.fill(a, rowY, b, rowY + 1, over ? COL_HEAD : COL_PAGE_EDGE);
        }
        // The fold's edge line, so it reads as paper turned up.
        for (int i = 0; i < fold; i++) {
            int px = right ? cx - fold + i : cx + fold - 1 - i;
            graphics.fill(px, cy - 1 - i, px + 1, cy - i, COL_INK_SOFT);
        }
        // The arrow, inside the fold near the corner.
        int ax = right ? cx - 5 : cx + 2, ay = cy - 6;
        int ink = over ? COL_PAGE : COL_HEAD;
        for (int i = 0; i < 3; i++) {
            int px = right ? ax + 2 - i : ax + i;
            graphics.fill(px, ay - i, px + 1, ay + i + 1, ink);
        }
        return new int[] {x0 - 2, cy - size - 2, x1 + 2, cy};
    }
}
