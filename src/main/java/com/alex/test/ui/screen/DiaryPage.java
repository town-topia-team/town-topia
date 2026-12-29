package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillagerDiary;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.VillagerDiaryPayloads;
import com.alex.test.village.brain.DiaryRibbons;
import com.alex.test.village.brain.WorkJournal;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The villager screen's Diary tab as an open book (docs/features/village-life/2026-12-04-diary-as-a-book.plan.md),
 * polished by docs/features/village-life/2026-12-04-diary-polish.plan.md: a page runs from waking to bedtime
 * (round 1), with fewer, cleaner lines (2), in the villager's own voice and choices (3, {@link DiaryVoice}), trouble
 * said its own way with a clear ask (4), feelings, friends and a bedtime thought (5), a right page that fits the
 * moment (6) and clear page corners (7). Left page: the day as paragraphs in the order things happened. Right
 * page: today's Right now and Tonight, or That day for an older page; the haul; its last thought.
 */
final class DiaryPage {

    // Parchment and ink, close to the vanilla book.
    private static final int COL_PAGE = 0xFFEFE2C4, COL_PAGE_EDGE = 0xFFD8C59C, COL_SPINE = 0xFF6B4A2B,
            COL_COVER = 0xFF4A3220, COL_INK = 0xFF3B2A1A, COL_INK_SOFT = 0xFF7A6248, COL_HEAD = 0xFF8A5A2B,
            COL_GOOD = 0xFF3F7A2E, COL_WAIT = 0xFF94600E, COL_STUCK = 0xFFA0301F;
    private static final int MARGIN = 7, LINE = 10;
    /** Room kept at the right of the left page for the small item pictures of trouble lines (round 4). */
    private static final int ICON_ROOM = 10;
    /** A day's haul of one thing worth a line of its own (round 5). */
    private static final int GOOD_HAUL = 32;
    /** Diary characters round 5: someone proud of its work writes about a smaller haul too. */
    private static final int PROUD_HAUL = 16;
    /** Going to sleep from here on (18:00) is the night, not a nap: the day's meal line comes before it. */
    private static final long NIGHT_SLEEP = 12_000L;
    /** Meals listed on hover of a day's meal line (diary characters round 5). */
    private static final int MOST_MEALS_SHOWN = 14;
    /** Different jobs of the day the page names at most (diary characters round 6). */
    private static final int MOST_JOBS_SAID = 2;
    /** Bigger book round 2: one row of the haul's item pictures; the bedtime thought's most lines. */
    private static final int HAUL_ROW = 18, MAX_THOUGHT_LINES = 5;
    /** Bigger book round 2: this frame's bottom for the right page's texts (above the haul and the thought). */
    private int textBottom;

    /**
     * One entry on the left page: its words, its time, an item picture and extra hover lines (trouble). Rounds 11-12:
     * repeats fold into it ({@code again}: their times), a meal lists its foods in {@code foods}.
     */
    private static final class Said {
        String text;
        final String at;
        @Nullable final Item icon;
        final List<Component> more;
        final List<String> again = new ArrayList<>();
        final List<Component> foods = new ArrayList<>();
        /** Round 13: what joins this entry after its own words (a meal's feeling, the haul after work). */
        String tail = "";
        /** For a trouble: when it began on this page. */
        long ticks;

        Said(String text, String at, @Nullable Item icon, List<Component> more) {
            this.text = text;
            this.at = at;
            this.icon = icon;
            this.more = more;
        }

        String words() {
            return tail.isEmpty() ? text : text + " " + tail;
        }

        void join(String more) {
            tail = tail.isEmpty() ? more : tail + " " + more;
        }
    }

    private final Font font;
    private final List<WorkJournal.Line> oldLines;
    private final List<WorkJournal.Good> oldGood;
    private final Profession job;
    private final int villagerId;
    private final DiaryVoice voice;

    private long day = -1;
    private long today = -1, firstDay = -1;
    private int shownVersion = -1;
    private boolean waiting;

    /** The day's paragraphs in the order things happened, each with its part of day (a part can come back). */
    private final List<List<Said>> parts = new ArrayList<>();
    private final List<Integer> partIds = new ArrayList<>();
    private final Map<Item, Integer> haul = new LinkedHashMap<>();

    // Right page facts, read from the day's lines (round 6).
    @Nullable private String[] plan;
    @Nullable private String chosePlan, choseReason;
    @Nullable private String feel;
    @Nullable private String thought;
    /** Round 15: the page's short title under the day ("A rainy day"); null for an ordinary day. */
    @Nullable private String pageTitle;
    private int thoughtColour = COL_INK_SOFT;
    private long workedTicks;
    private int meals;
    private final Set<String> chattedWith = new LinkedHashSet<>();

    /**
     * One row of the left page (polish round 8): a heading, a row of an entry, or a gap. {@code entry} numbers the
     * entry the row belongs to (-1 for headings and gaps), so the whole entry answers the mouse.
     */
    private record Row(@Nullable FormattedCharSequence text, int height, boolean head, boolean dot, int entry,
                       List<Component> hover, @Nullable Item icon) {
        static Row gap(int height) {
            return new Row(null, height, false, false, -1, List.of(), null);
        }
    }

    /** Room for the dot in front of an entry; gaps between entries and before a part-of-day heading. */
    private static final int DOT_ROOM = 6, ENTRY_GAP = 3, PART_GAP = 6;

    /** The left page's rows, rebuilt when the day or width changes. */
    private List<Row> story = List.of();
    private int builtWidth = -1, builtVersion = -2;
    private int scroll;
    private int[] backBox = new int[0], nextBox = new int[0];

    // Honest diary round 5: the inside of the cover, and a ribbon for every special day.
    private static final int RIBBON_H = 7, RIBBON_STEP = 10, COVER_TAB_H = 15, WIDE_PAGE = 170;
    /** The inside of the cover is open, not a day. */
    private boolean atCover;
    /** The book's own first page. */
    private long bookStart = -1;
    /** What answers a click with a day: ribbons, and the rows inside the cover; made anew every frame. */
    private record Spot(int[] box, long day) {}
    private final List<Spot> spots = new ArrayList<>();
    private int[] coverBox = new int[0];

    DiaryPage(Font font, List<WorkJournal.Line> diary, List<WorkJournal.Good> goodDays, Profession job, int villagerId,
              float[] leanings, int diaryNumber) {
        this.font = font;
        this.oldLines = diary;
        this.oldGood = goodDays;
        this.job = job;
        this.villagerId = villagerId;
        this.voice = new DiaryVoice(leanings, job, diaryNumber);
        ask(-1);
    }

    private void ask(long wanted) {
        waiting = true;
        PacketDistributor.sendToServer(new VillagerDiaryPayloads.Request(villagerId, wanted));
    }

    void render(GuiGraphics graphics, int x, int y, int width, int height, WorkReason why, @Nullable Item item,
                String note, int mouseX, int mouseY) {
        VillagerDiaryPayloads.Page page = ClientVillagerDiary.page();
        if (page != null && page.villagerId() == villagerId && ClientVillagerDiary.version() != shownVersion) {
            shownVersion = ClientVillagerDiary.version();
            waiting = false;
            day = page.day();
            today = page.today();
            firstDay = Math.min(page.firstDay(), today - 1);
            bookStart = page.firstDay();
            build(page.entries());
            scroll = 0;
        }
        VillagerDiaryPayloads.Cover inCover = today < 0 ? null : ClientVillagerDiary.coverOf(villagerId);
        boolean flyleaf = atCover && inCover != null;
        List<Component> hover = null;

        // The book: a dark cover peeking out, two parchment pages, the spine.
        int bx = x + 4, by = y + 4, bw = width - 8, bh = height - 8;
        graphics.fill(bx, by, bx + bw, by + bh, COL_COVER);
        int mid = bx + bw / 2;
        graphics.fill(bx + 3, by + 3, mid - 1, by + bh - 3, COL_PAGE);
        graphics.fill(mid + 1, by + 3, bx + bw - 3, by + bh - 3, COL_PAGE);
        graphics.fill(bx + 3, by + bh - 5, bx + bw - 3, by + bh - 3, COL_PAGE_EDGE);
        graphics.fill(mid - 4, by + 3, mid - 1, by + bh - 3, COL_PAGE_EDGE);
        graphics.fill(mid + 1, by + 3, mid + 4, by + bh - 3, COL_PAGE_EDGE);
        graphics.fill(mid - 1, by + 1, mid + 1, by + bh - 1, COL_SPINE);

        // Left page: the day as paragraphs.
        int lx = bx + 3 + MARGIN, lw = mid - 4 - lx - 2;
        int top = by + 3 + 5;
        String dayLabel = waiting && today < 0 ? Tr.s("screen.dynamicvillages.diary.turning", "Turning the page...")
                : flyleaf ? DiaryCoverWords.belongsTo() : dayName();
        graphics.drawString(font, dayLabel, lx + (lw - font.width(dayLabel)) / 2, top, COL_HEAD, false);
        int textWidth = lw - ICON_ROOM;
        if (textWidth != builtWidth || builtVersion != shownVersion) {
            if (flyleaf) wrapCover(inCover, textWidth);
            else wrapStory(textWidth);
            builtWidth = textWidth;
            builtVersion = shownVersion;
        }
        int storyTop = top + LINE + 4, storyBottom = by + bh - 18;
        String subtitle = flyleaf ? inCover.name() : waiting ? null : pageTitle;
        if (subtitle != null && !subtitle.isEmpty()) {
            String shown = cut(subtitle, lw);
            graphics.drawString(font, shown, lx + (lw - font.width(shown)) / 2, top + LINE, COL_INK_SOFT, false);
            storyTop += LINE;
        }
        // The furthest it can scroll: the last rows just fill the page.
        int maxScroll = story.size(), room = storyBottom - storyTop;
        while (maxScroll > 0 && room - story.get(maxScroll - 1).height() >= 0) {
            room -= story.get(maxScroll - 1).height();
            maxScroll--;
        }
        scroll = Math.clamp(scroll, 0, maxScroll);
        // Never start the page on a gap.
        while (scroll > 0 && scroll < story.size() && story.get(scroll).text() == null) scroll++;
        if (story.isEmpty()) {
            // Round 7: an empty page says so in a friendly way.
            String empty = waiting ? Tr.s("screen.dynamicvillages.diary.turning", "Turning the page...")
                    : day == today ? Tr.s("screen.dynamicvillages.diary.empty_today", "Nothing written yet today.")
                    : Tr.s("screen.dynamicvillages.diary.empty_day", "Nothing written on this day.");
            for (FormattedCharSequence line : font.split(Component.literal(empty), lw)) {
                graphics.drawString(font, line, lx, storyTop, COL_INK_SOFT, false);
                storyTop += LINE;
            }
        }
        // Round 8: any row of an entry shows that entry's time and words on hover; rows that fit, counted first.
        int rowY = storyTop, last = scroll;
        for (int i = scroll; i < story.size() && rowY + story.get(i).height() <= storyBottom; i++) {
            Row row = story.get(i);
            if (row.entry() >= 0 && inside(mouseX, mouseY, lx, rowY - 1, lx + lw, rowY + row.height() - 1)) {
                hover = row.hover();
            }
            rowY += row.height();
            last = i + 1;
        }
        rowY = storyTop;
        for (int i = scroll; i < last; i++) {
            Row row = story.get(i);
            if (row.text() != null) {
                if (row.head()) {
                    graphics.drawString(font, row.text(), lx, rowY, COL_HEAD, false);
                } else {
                    if (row.dot()) graphics.fill(lx + 1, rowY + 3, lx + 3, rowY + 5, COL_INK_SOFT);
                    graphics.drawString(font, row.text(), lx + DOT_ROOM, rowY, COL_INK, false);
                }
                if (row.icon() != null) smallItem(graphics, row.icon(), lx + lw - 8, rowY);
            }
            rowY += row.height();
        }
        if (scroll > 0 || last < story.size()) {
            String more = ((last < story.size() ? "v " : "") + (scroll > 0 ? "^" : "")).trim();
            graphics.drawString(font, more, mid - 4 - font.width(more) - 3, storyBottom, COL_INK_SOFT, false);
        }

        // Round 7: folded page corners with an arrow turn the days.
        // Before the first page there is the inside of the cover (honest diary round 5).
        boolean toCover = !flyleaf && inCover != null && day <= firstDay;
        boolean canBack = !waiting && today >= 0 && !flyleaf && (day > firstDay || toCover);
        boolean canNext = !waiting && today >= 0 && (day < today || flyleaf);
        backBox = corner(graphics, bx + 3, by + bh - 3, false, canBack, mouseX, mouseY);
        nextBox = corner(graphics, bx + bw - 3, by + bh - 3, true, canNext, mouseX, mouseY);
        if (hit(backBox, mouseX, mouseY)) hover = List.of(Component.literal(toCover ? DiaryCoverWords.inside()
                : Tr.s("screen.dynamicvillages.diary.day_before", "Day before")));
        if (hit(nextBox, mouseX, mouseY)) hover = List.of(Component.literal(flyleaf
                ? Tr.s("screen.dynamicvillages.diary.cover.to_first", "To the first page")
                : Tr.s("screen.dynamicvillages.diary.day_after", "Day after")));
        spots.clear();
        List<Component> marked = ribbons(graphics, inCover, flyleaf, bx, by, bw, bh, mouseX, mouseY);
        if (marked != null) hover = marked;

        // Right page.
        int rx = mid + 4 + MARGIN, rw = bx + bw - 3 - MARGIN - rx;
        int ry = top;
        if (flyleaf) {
            List<Component> read = daysToRemember(graphics, inCover, rx, ry, rw, by + bh - 6, mouseX, mouseY);
            if (read != null) hover = read;
            if (hover != null) graphics.renderComponentTooltip(font, hover, mouseX, mouseY);
            return;
        }
        // Bigger book round 2: the texts get the lines the page has room for (never fewer than before), above the
        // haul's first row and the bedtime thought, which keep their place at the bottom.
        int pageBottom = by + bh - 9;
        int thoughtLines = thought == null ? 0 : Math.min(MAX_THOUGHT_LINES, font.split(Component.literal(thought), rw).size());
        textBottom = pageBottom - thoughtLines * LINE - (haul.isEmpty() ? 0 : 13 + HAUL_ROW);
        if (day == today) {
            List<Component> nowHover = new ArrayList<>();
            int cardTop = ry;
            ry = rightNow(graphics, rx, ry, rw, why, item, note, nowHover);
            if (!nowHover.isEmpty() && inside(mouseX, mouseY, rx, cardTop, rx + rw, ry)) hover = nowHover;
            ry += 4;
            String tonightLine = feel == null ? tonightWords() : null;
            if (tonightLine != null) {
                ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.tonight_head", "Tonight"), rx, ry, rw);
                ry = text(graphics, tonightLine, rx, ry, rw, COL_INK, fit(ry, 3)) + 4;
            }
        } else {
            String summary = thatDay();
            if (!summary.isEmpty()) {
                ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.that_day_head", "That day"), rx, ry, rw);
                ry = text(graphics, summary, rx, ry, rw, COL_INK, fit(ry, 4)) + 4;
            }
        }
        if (!haul.isEmpty()) {
            ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.haul_head", "The day's haul"), rx, ry, rw);
            // Bigger book round 2: every item that fits, in as many rows as the page has above the thought (was 4).
            int rowsLeft = Math.max(1, (pageBottom - thoughtLines * LINE - ry) / HAUL_ROW);
            int ix = rx;
            for (Map.Entry<Item, Integer> e : haul.entrySet()) {
                String count = "x" + e.getValue();
                int cellWidth = 17 + font.width(count) + 4;
                if (ix > rx && ix + cellWidth > rx + rw) {
                    if (--rowsLeft <= 0) break;
                    ix = rx;
                    ry += HAUL_ROW;
                }
                graphics.renderFakeItem(new ItemStack(e.getKey()), ix, ry - 2);
                graphics.drawString(font, count, ix + 17, ry + 3, COL_GOOD, false);
                if (inside(mouseX, mouseY, ix, ry - 2, ix + cellWidth, ry + 14)) {
                    hover = List.of(Component.literal(e.getKey().getDescription().getString() + " x" + e.getValue()));
                }
                ix += cellWidth;
            }
            ry += HAUL_ROW;
        }
        if (thought != null) {
            // Round 20: room for its sign-off after the thought. Bigger book round 2: up to 5 lines (was 3).
            int thoughtY = Math.max(ry, pageBottom - thoughtLines * LINE);
            text(graphics, thought, rx, thoughtY, rw, thoughtColour, thoughtLines);
        }

        if (hover != null) graphics.renderComponentTooltip(font, hover, mouseX, mouseY);
    }

    // ---------------------------------------------------------------------
    // The inside of the cover, and the ribbons (honest diary round 5)
    // ---------------------------------------------------------------------

    /** The left page: what it wrote in front, then what is known about it. */
    private void wrapCover(VillagerDiaryPayloads.Cover cover, int width) {
        List<Row> out = new ArrayList<>();
        DiaryRibbons.Found found = cover.found();
        cover(out, null, voice.motto(), null, width);
        if (found.came() >= 0) {
            cover(out, DiaryCoverWords.villageHead(), DiaryCoverWords.cameHere(found.born(), found.came() + 1, today - found.came()), null, width);
        } else if (bookStart >= 0 && found.came() != DiaryRibbons.PAGES_LOST) {
            cover(out, DiaryCoverWords.firstPageHead(), DiaryCoverWords.firstPage(bookStart + 1, today - bookStart), null, width);
        }
        cover(out, DiaryCoverWords.friendHead(), cover.friend().isEmpty() ? DiaryCoverWords.noFriend()
                : DiaryCoverWords.friend(cover.friend(), cover.talks()), null, width);
        Item food = itemOf(cover.food());
        if (food != null) cover(out, DiaryCoverWords.foodHead(), food.getDescription().getString(), food, width);
        Item best = itemOf(found.bestItem());
        if (best != null && found.bestDay() >= 0) {
            cover(out, DiaryCoverWords.haulHead(), DiaryCoverWords.haul(best, found.bestCount(), found.bestDay() + 1), best, width);
        }
        story = out;
    }

    private void cover(List<Row> out, @Nullable String head, String words, @Nullable Item icon, int width) {
        if (words.isEmpty()) return;
        if (!out.isEmpty()) out.add(Row.gap(PART_GAP));
        if (head != null) out.add(new Row(Component.literal(head).getVisualOrderText(), LINE, true, false, -1, List.of(), null));
        for (FormattedCharSequence line : font.split(Component.literal(words), width - DOT_ROOM)) {
            out.add(new Row(line, LINE, false, false, -1, List.of(), icon));
            icon = null;
        }
    }

    /** The right page: every special day in words, a click opens it. Two rows a day where there is room. */
    @Nullable
    private List<Component> daysToRemember(GuiGraphics graphics, VillagerDiaryPayloads.Cover cover, int x, int y, int width, int bottom,
                                           int mouseX, int mouseY) {
        y = heading(graphics, DiaryCoverWords.daysHead(), x, y, width);
        List<DiaryRibbons.Ribbon> ribbons = cover.found().ribbons();
        if (ribbons.isEmpty()) {
            text(graphics, DiaryCoverWords.noDays(), x, y, width, COL_INK_SOFT, Math.max(1, (bottom - y) / LINE));
            return null;
        }
        List<Component> hover = null;
        boolean roomy = ribbons.size() * (LINE * 2 + 1) <= bottom - y;
        int step = roomy ? LINE * 2 + 1 : LINE;
        for (DiaryRibbons.Ribbon ribbon : ribbons) {
            String words = ribbon.what().isEmpty() ? null : DiaryCoverWords.what(ribbon.what().get(0));
            if (words == null) continue;
            // The page's folded corner is at the bottom.
            int right = x + width - (y + step > bottom - 16 ? 14 : 0);
            boolean over = inside(mouseX, mouseY, x - 2, y - 1, right, y + step - 1);
            graphics.fill(x, y + 1, x + 3, y + step - 3, DiaryCoverWords.colour(ribbon.kind()));
            if (roomy) {
                graphics.drawString(font, cut(dayName(ribbon.day()), right - x - 6), x + 6, y, COL_HEAD, false);
                graphics.drawString(font, cut(words, right - x - 6), x + 6, y + LINE, over ? COL_HEAD : COL_INK, false);
            } else {
                // One row: the day at its end, where the page is wide enough for both.
                String when = dayName(ribbon.day());
                int wordsRight = width < WIDE_PAGE ? right : right - font.width(when) - 8;
                if (wordsRight < right) graphics.drawString(font, when, right - font.width(when), y, COL_INK_SOFT, false);
                graphics.drawString(font, cut(words, wordsRight - x - 6), x + 6, y, over ? COL_HEAD : COL_INK, false);
            }
            spots.add(new Spot(new int[] {x - 2, y - 1, right, y + step - 1}, ribbon.day()));
            if (over) hover = ribbonTip(ribbon, false);
            y += step;
        }
        return hover;
    }

    /**
     * The ribbons at the book's right edge, oldest on top, the open day's pulled out further; and at its left edge the
     * tab to the inside of the cover. Returns the hover words of the one under the mouse.
     */
    @Nullable
    private List<Component> ribbons(GuiGraphics graphics, @Nullable VillagerDiaryPayloads.Cover cover, boolean flyleaf,
                                    int bx, int by, int bw, int bh, int mouseX, int mouseY) {
        coverBox = new int[0];
        if (cover == null) return null;
        List<Component> hover = null;
        int tabY = by + 6;
        coverBox = new int[] {bx - 4, tabY - 1, bx + 8, tabY + COVER_TAB_H + 1};
        boolean overTab = hit(coverBox, mouseX, mouseY);
        int tabRight = bx + (flyleaf ? 9 : overTab ? 7 : 5);
        graphics.fill(bx - 3, tabY, tabRight, tabY + COVER_TAB_H, COL_SPINE);
        graphics.fill(bx - 3, tabY + COVER_TAB_H - 1, tabRight, tabY + COVER_TAB_H, COL_COVER);
        // Two lines, like a title pressed into the leather.
        graphics.fill(bx - 1, tabY + 4, tabRight - 2, tabY + 5, overTab ? COL_PAGE : COL_PAGE_EDGE);
        graphics.fill(bx - 1, tabY + 8, tabRight - 2, tabY + 9, overTab ? COL_PAGE : COL_PAGE_EDGE);
        if (overTab) {
            hover = List.of(Component.literal(DiaryCoverWords.inside()).withColor(VillagerScreen.COL_TEXT),
                    Component.literal(DiaryCoverWords.insideTip()).withColor(VillagerScreen.COL_MUTED));
        }
        int page = bx + bw - 3, y = by + 6, most = by + bh - 3 - 20;
        for (DiaryRibbons.Ribbon ribbon : cover.found().ribbons()) {
            if (y + RIBBON_H > most) break;
            int[] box = {page - 6, y - 1, page + 6, y + RIBBON_STEP - 1};
            boolean open = !flyleaf && ribbon.day() == day, over = hit(box, mouseX, mouseY);
            int left = page - (open ? 6 : over ? 4 : 1), end = page + 5, colour = DiaryCoverWords.colour(ribbon.kind());
            // The cloth's end is cut in to a point, like a real ribbon's.
            for (int row = 0; row < RIBBON_H; row++) {
                graphics.fill(left, y + row, end - Math.min(row, RIBBON_H - 1 - row), y + row + 1, colour);
            }
            graphics.fill(left, y + RIBBON_H - 1, end, y + RIBBON_H, 0x40000000);
            spots.add(new Spot(box, ribbon.day()));
            if (over) hover = ribbonTip(ribbon, open);
            y += RIBBON_STEP;
        }
        return hover;
    }

    private List<Component> ribbonTip(DiaryRibbons.Ribbon ribbon, boolean open) {
        List<Component> tip = new ArrayList<>();
        tip.add(Component.literal(dayName(ribbon.day())).withColor(VillagerScreen.COL_MUTED));
        for (String what : ribbon.what()) {
            String words = DiaryCoverWords.what(what);
            if (words != null) tip.add(Component.literal(words).withColor(VillagerScreen.COL_TEXT));
        }
        if (!open) tip.add(Component.literal(DiaryCoverWords.clickTip()).withColor(VillagerScreen.COL_MUTED));
        return tip;
    }

    /** To the inside of the cover, or from it back to the day that was open. */
    private void turnCover(boolean open) {
        pageSound();
        atCover = open;
        scroll = 0;
        builtVersion = -2;
    }

    /**
     * Round 6: what it is about right now. Trouble: its title, its own words, then the plain step (round 4).
     * A reason with its own news (crops growing, no trees): the title. Otherwise what it is doing.
     */
    private int rightNow(GuiGraphics graphics, int rx, int ry, int rw, WorkReason why, @Nullable Item item, String note,
                         List<Component> hover) {
        ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.right_now_head", "Right now"), rx, ry, rw);
        boolean trouble = why != WorkReason.NONE && DiaryVoice.isTrouble(why);
        boolean ownNews = why != WorkReason.NONE && !trouble && !quietReason(why);
        if (trouble || ownNews) {
            String title = WorkReasonText.title(why, job);
            int colour = switch (why.tone()) {
                case DOING -> COL_INK;
                case WAITING -> COL_WAIT;
                case STUCK -> COL_STUCK;
            };
            int textX = rx;
            if (item != null) {
                graphics.renderFakeItem(new ItemStack(item), rx, ry - 1);
                textX += 18;
            }
            // Round 13: the title and the plain step only; its own words are on the left page already.
            ry = text(graphics, title, textX, ry, rx + rw - textX, colour, fit(ry, 3));
            if (trouble) ry = text(graphics, DiaryVoice.askFor(why), rx, ry, rw, COL_INK_SOFT, fit(ry, 4));
            hover.add(Component.literal(title));
            hover.addAll(WorkReasonText.fix(why, job));
            if (item != null) hover.add(WorkReasonText.needed(item));
            return ry;
        }
        String doing = doingNow();
        if (doing == null) {
            int lineEnd = note.indexOf('\n');
            doing = note.isEmpty() ? Tr.s("screen.dynamicvillages.villager.all_well", "All is well")
                    : lineEnd >= 0 ? note.substring(0, lineEnd) : note;
        }
        return text(graphics, doing, rx, ry, rw, COL_INK, fit(ry, 2));
    }

    /**
     * Bigger book round 2: lines a right-page text may use from {@code y}: what is left above {@link #textBottom},
     * never fewer than {@code atLeast} (the old limits, so a small book reads as before).
     */
    private int fit(int y, int atLeast) {
        return Math.max(atLeast, (textBottom - y) / LINE);
    }

    /** What the villager is doing, from the activity its body shows the client; null when unknown. */
    @Nullable
    private String doingNow() {
        if (Minecraft.getInstance().level == null) return null;
        Entity entity = Minecraft.getInstance().level.getEntity(villagerId);
        if (!(entity instanceof NpcEntity npc)) return null;
        String status = npc.workStatus();
        int space = status.indexOf(' ');
        String name = space >= 0 ? status.substring(0, space) : status;
        if (name.startsWith("leisure") || name.equals("wander") || name.equals("admire")) {
            return Tr.s("screen.dynamicvillages.diary.now.free", "Taking it easy.");
        }
        if (name.startsWith("library")) return Tr.s("screen.dynamicvillages.diary.now.library", "At the library.");
        return switch (name) {
            case "sleep" -> Tr.s("screen.dynamicvillages.diary.now.sleep", "Asleep.");
            case "work", "bake_bread" -> Tr.s("screen.dynamicvillages.diary.now.work", "Working.");
            case "eat", "fetch_food", "pre_task_hunger" -> Tr.s("screen.dynamicvillages.diary.now.eat", "Having a meal.");
            case "go_home" -> Tr.s("screen.dynamicvillages.diary.now.home", "On the way home.");
            case "evening_home" -> Tr.s("screen.dynamicvillages.diary.now.evening_home", "Relaxing at home.");
            case "evening_tavern" -> Tr.s("screen.dynamicvillages.diary.now.tavern", "At the tavern.");
            case "evening_visit" -> Tr.s("screen.dynamicvillages.diary.now.visit", "Visiting a neighbour.");
            case "campfire" -> Tr.s("screen.dynamicvillages.diary.now.campfire", "By the campfire.");
            case "socialize", "converse" -> Tr.s("screen.dynamicvillages.diary.now.talk", "Having a chat.");
            case "pair_dance" -> Tr.s("screen.dynamicvillages.diary.now.dance", "Dancing.");
            case "golem_waking" -> Tr.s("screen.dynamicvillages.diary.now.golem_waking", "Waking a golem.");
            case "conjuring_snow" -> Tr.s("screen.dynamicvillages.diary.now.conjuring_snow", "Conjuring snow for a golem.");
            case "golem_helping" -> Tr.s("screen.dynamicvillages.diary.now.golem_helping", "Helping to make a golem.");
            case "sit_with_golem" -> Tr.s("screen.dynamicvillages.diary.now.sit_with_golem", "Keeping a hurt golem company.");
            case "shelter" -> Tr.s("screen.dynamicvillages.diary.now.shelter", "Sheltering indoors.");
            case "sick_bed" -> Tr.s("screen.dynamicvillages.diary.now.sick_bed", "In a sick bed.");
            case "flee" -> Tr.s("screen.dynamicvillages.diary.now.flee", "Running for safety!");
            default -> null;
        };
    }

    /** Round 6: tonight's plan in its words, times to the quarter hour; null without a plan line. */
    @Nullable
    private String tonightWords() {
        if (plan == null || plan.length < 2) return null;
        int endWork = parseInt(plan[0]), leave = parseInt(plan[1]);
        String role = plan.length > 2 ? plan[2] : "WORK";
        int shift = plan.length > 3 ? parseInt(plan[3]) : 0;
        int earlyBed = plan.length > 4 ? parseInt(plan[4]) : 0;
        boolean early = "EARLY".equals(choseReason) && earlyBed > 0;
        String bed = quarter(early ? earlyBed : leave);
        switch (role) {
            case "NIGHT_GUARD":
                return Tr.s("screen.dynamicvillages.diary.tonight.night_guard", "On guard from about %s till dawn.", quarter(shift));
            case "DAY_GUARD":
                return Tr.s("screen.dynamicvillages.diary.tonight.day_guard", "On guard till about %s, bed around %s.", quarter(shift), bed);
            case "CHILD":
                return Tr.s("screen.dynamicvillages.diary.tonight.child", "Home for the evening, bed around %s.", bed);
            default:
                break;
        }
        if (early) return Tr.s("screen.dynamicvillages.diary.tonight.early", "Work till about %s, then an early night around %s.",
                quarter(endWork), bed);
        if (chosePlan != null && !chosePlan.equals("HOME")) {
            String place = switch (chosePlan) {
                case "TAVERN" -> "FAVOURITE".equals(choseReason)
                        ? Tr.s("screen.dynamicvillages.diary.tonight.tavern_usual", "the tavern, my usual")
                        : Tr.s("screen.dynamicvillages.diary.place.the_tavern", "the tavern");
                case "LIBRARY" -> Tr.s("screen.dynamicvillages.diary.place.the_library", "the library");
                case "VISIT" -> Tr.s("screen.dynamicvillages.diary.place.a_neighbour", "a neighbour's");
                default -> Tr.s("screen.dynamicvillages.diary.place.the_tavern", "the tavern");
            };
            return Tr.s("screen.dynamicvillages.diary.tonight.out", "Work till about %s, then %s. Bed around %s.",
                    quarter(endWork), place, bed);
        }
        return Tr.s("screen.dynamicvillages.diary.tonight.plain", "Work till about %s, bed around %s.", quarter(endWork), bed);
    }

    /** Round 6: an older page's day in short: hours worked, meals, who it chatted with. */
    private String thatDay() {
        List<String> out = new ArrayList<>();
        long hours = Math.round(workedTicks / 1000.0);
        if (hours >= 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.worked", "Worked about %s hours.", hours));
        if (meals == 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.ate_once", "Ate once."));
        else if (meals > 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.ate", "Ate %s times.", meals));
        List<String> names = new ArrayList<>(chattedWith);
        if (names.size() == 1) {
            out.add(Tr.s("screen.dynamicvillages.diary.that_day.chat1", "Chatted with %s.", names.get(0)));
        } else if (names.size() == 2) {
            out.add(Tr.s("screen.dynamicvillages.diary.that_day.chat2", "Chatted with %s and %s.", names.get(0), names.get(1)));
        } else if (names.size() > 2) {
            out.add(Tr.s("screen.dynamicvillages.diary.that_day.chat3", "Chatted with %s, %s and others.", names.get(0), names.get(1)));
        }
        return String.join(" ", out);
    }

    boolean mouseClicked(double mouseX, double mouseY) {
        if (hit(coverBox, mouseX, mouseY)) {
            turnCover(!atCover);
            return true;
        }
        if (hit(backBox, mouseX, mouseY)) {
            if (day <= firstDay) {
                turnCover(true);
                return true;
            }
            pageSound();
            ask(day - 1);
            return true;
        }
        if (hit(nextBox, mouseX, mouseY)) {
            if (atCover) {
                // On its first day "yesterday" is before the book.
                open(Math.max(firstDay, bookStart));
                return true;
            }
            pageSound();
            ask(day + 1);
            return true;
        }
        for (Spot spot : spots) {
            if (!hit(spot.box(), mouseX, mouseY)) continue;
            open(spot.day());
            return true;
        }
        return false;
    }

    /** Opens the book at {@code wanted}, from wherever it is open now. */
    private void open(long wanted) {
        boolean there = wanted == day && !waiting;
        if (there && !atCover) return;
        if (atCover) turnCover(false);
        else pageSound();
        if (!there) ask(wanted);
    }

    void mouseScrolled(double scrollY, int height) {
        scroll = Math.max(0, scroll - (int) Math.signum(scrollY) * 2);
    }

    private int heading(GuiGraphics graphics, String text, int x, int y, int width) {
        graphics.drawString(font, text, x, y, COL_HEAD, false);
        graphics.fill(x, y + 9, x + Math.min(width, font.width(text) + 6), y + 10, COL_PAGE_EDGE);
        return y + 13;
    }

    /** Draws wrapped text, at most {@code maxLines} lines (the last cut with "..."); returns the next y. */
    private int text(GuiGraphics graphics, String text, int x, int y, int width, int colour, int maxLines) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), width);
        for (int i = 0; i < lines.size() && i < maxLines; i++) {
            if (i == maxLines - 1 && lines.size() > maxLines) {
                String rest = text.substring(Math.min(text.length(), approxStart(lines, i)));
                graphics.drawString(font, cut(rest, width), x, y, colour, false);
            } else {
                graphics.drawString(font, lines.get(i), x, y, colour, false);
            }
            y += LINE;
        }
        return y;
    }

    /** An item picture at half size (8x8), for trouble lines on the left page. */
    private static void smallItem(GuiGraphics graphics, Item item, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(0.5f, 0.5f, 1f);
        graphics.renderFakeItem(new ItemStack(item), 0, 0);
        graphics.pose().popPose();
    }

    /** Character index where wrapped line {@code index} starts (counts the characters of the lines before). */
    private static int approxStart(List<FormattedCharSequence> lines, int index) {
        int[] count = {0};
        for (int i = 0; i < index; i++) {
            lines.get(i).accept((pos, style, cp) -> {
                count[0] += Character.charCount(cp);
                return true;
            });
        }
        return count[0];
    }

    /**
     * Round 7: a folded page corner in the page's bottom corner at ({@code cx}, {@code cy}): the turned-up paper,
     * its darker underside and a small arrow; bigger and darker under the mouse. Returns its click box, empty when off.
     */
    private int[] corner(GuiGraphics graphics, int cx, int cy, boolean right, boolean on, int mouseX, int mouseY) {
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
        int ax = right ? cx - 6 : cx + 3, ay = cy - 7;
        int ink = over ? COL_PAGE : COL_HEAD;
        for (int i = 0; i < 3; i++) {
            int px = right ? ax + i : ax + 2 - i;
            graphics.fill(px, ay - i, px + 1, ay + i + 1, ink);
        }
        return new int[] {x0 - 2, cy - size - 2, x1 + 2, cy};
    }

    private static void pageSound() {
        Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, 1.0F));
    }

    /**
     * Polish round 8: every entry wrapped on its own, a dot in front of its first row, its other rows under its text,
     * a small gap between entries and a bigger one before each part-of-day heading.
     */
    private void wrapStory(int width) {
        List<Row> out = new ArrayList<>();
        int entry = 0;
        for (int p = 0; p < parts.size(); p++) {
            List<Said> sentences = parts.get(p);
            if (sentences.isEmpty()) continue;
            if (!out.isEmpty()) out.add(Row.gap(PART_GAP));
            out.add(new Row(Component.literal(partName(partIds.get(p))).getVisualOrderText(), LINE, true, false,
                    -1, List.of(), null));
            for (int s = 0; s < sentences.size(); s++) {
                Said said = sentences.get(s);
                if (s > 0) out.add(Row.gap(ENTRY_GAP));
                List<Component> hover = new ArrayList<>();
                if (said.foods.isEmpty()) {
                    hover.add(Component.literal(said.at + "  ").withColor(VillagerScreen.COL_MUTED)
                            .append(Component.literal(said.words()).withColor(VillagerScreen.COL_TEXT)));
                } else {
                    hover.addAll(said.foods);
                }
                if (!said.again.isEmpty()) {
                    // Rounds 11-12: the times it came back, folded into this entry.
                    List<String> times = said.again.size() > 8 ? said.again.subList(0, 8) : said.again;
                    String list = String.join(", ", times) + (said.again.size() > 8 ? ", ..." : "");
                    hover.add(Component.literal(Tr.s("screen.dynamicvillages.diary.again_at", "Again at %s", list))
                            .withColor(VillagerScreen.COL_MUTED));
                }
                hover.addAll(said.more);
                List<FormattedCharSequence> lines = font.split(Component.literal(said.words()), width - DOT_ROOM);
                for (int l = 0; l < lines.size(); l++) {
                    out.add(new Row(lines.get(l), LINE, false, l == 0, entry, hover, l == 0 ? said.icon : null));
                }
                entry++;
            }
        }
        story = out;
    }

    private String dayName() {
        return dayName(day);
    }

    private String dayName(long day) {
        if (day == today) return Tr.s("screen.dynamicvillages.diary.today", "Today");
        if (day == today - 1) return Tr.s("screen.dynamicvillages.diary.yesterday", "Yesterday");
        return Tr.s("screen.dynamicvillages.diary.day_short", "Day %s", day + 1);
    }

    /** Turns the book's codes into the day's paragraphs and the right page's facts. */
    private void build(List<String> entries) {
        parts.clear();
        partIds.clear();
        haul.clear();
        plan = null;
        chosePlan = null;
        choseReason = null;
        feel = null;
        thought = null;
        pageTitle = null;
        workedTicks = 0;
        meals = 0;
        chattedWith.clear();
        voice.newPage(day);
        openMeal = null;
        mealLast = Long.MIN_VALUE / 2;
        mealFoods.clear();
        // Round 12: entries a repeat folds into (its time goes on the entry's hover).
        Map<String, Said> folded = new java.util.HashMap<>();
        String lastKey = null;
        String lastDo = null;
        long workSince = Long.MIN_VALUE;
        DiaryVoice.Moment moment = DiaryVoice.Moment.NONE;
        String lostName = "";
        Set<Item> hauledLine = new java.util.HashSet<>();
        // Round 13: end of work (work done, the haul, heading home) as one entry; meetings and chats grouped per part.
        Said workEnd = null;
        long workEndAt = Long.MIN_VALUE;
        boolean workEndSaidDone = false;
        Said metEntry = null, chatEntry = null;
        int metPart = -1, chatPart = -1;
        List<String> metNames = new ArrayList<>(), chatNames = new ArrayList<>();
        // Everybody it first talked with today: a single one may stand in the title.
        java.util.Set<String> firstMet = new java.util.HashSet<>();
        // Round 15: what the page title and the bedtime thought need.
        boolean storm = false, rain = false, lonely = false, metSomeone = false, troubleSeen = false;
        int rainPart = Integer.MIN_VALUE;
        String friend = null;
        // Round 13: a day played twice (closed without saving) writes the same lines twice: show them once. Not the
        // haul: two equal stacks put away in one go are two equal lines, and both count.
        List<String> sorted = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (String entry : entries) if (entry.contains("\tBANK\t") || seen.add(entry)) sorted.add(entry);
        sorted.sort(java.util.Comparator.comparingLong(DiaryPage::ticksOf));
        // Round 2: when the food or the chat partner is known, the plain "ate" / "chat" line goes.
        // Round 3: when it wrote down its evening choice, the plain evening line goes.
        List<Long> talkedAt = new ArrayList<>();
        boolean chose = false;
        // Diary characters rounds 4, 5 and 7: what the whole day holds, read before the first line is written.
        boolean sadDay = false, hungryDay = false, homeless = false, bedlessBefore = false;
        String[] past = null;
        // The day's work can be told twice (more was done after the first time): the last one counts.
        long jobAt = Long.MIN_VALUE;
        // What the whole day brought of each thing, how it felt at bedtime, and an evening that never happened.
        Map<Item, Integer> dayHaul = new java.util.HashMap<>();
        boolean misery = false;
        String dayFeel = null, notThere = null, instead = null;
        long lastChoice = Long.MAX_VALUE;
        int lastChoiceIndex = -1;
        // When each trouble was last written (honest diary round 2).
        Map<String, Long> lastWhy = new java.util.HashMap<>();
        List<Long> badAt = new ArrayList<>(), tastedAt = new ArrayList<>();
        for (int index = 0; index < sorted.size(); index++) {
            String entry = sorted.get(index);
            String[] part = entry.split("\t");
            if (part.length < 3) continue;
            long ticks = ticksOf(entry);
            switch (part[1]) {
                case "WHY" -> lastWhy.put(part[2], ticks);
                case "BANK" -> {
                    Item item = itemOf(part[2]);
                    int count = part.length > 3 ? parseInt(part[3]) : 0;
                    if (item != null && count > 0) dayHaul.merge(item, count, Integer::sum);
                }
                // Before 6:00 it went back to bed after a waking in the night: not how this day felt.
                case "FEEL" -> {
                    if (ticks >= 0L) dayFeel = part[2];
                }
                case "NOT_THERE" -> {
                    notThere = part[2];
                    instead = part.length > 3 ? part[3] : null;
                }
                case "CHOSE" -> {
                    lastChoice = ticks;
                    lastChoiceIndex = index;
                }
                case "FELT" -> {
                    if (part[2].equals("MISERY")) misery = true;
                    if (part[2].equals("BORING_FOOD") || part[2].equals("SPOILED_FOOD")) badAt.add(ticks);
                    if (mealFeeling(part[2])) tastedAt.add(ticks);
                }
                default -> { }
            }
        }
        for (String entry : sorted) {
            if (entry.contains("\tTALKED\t")) talkedAt.add(ticksOf(entry));
            if (entry.contains("\tCHOSE\t")) chose = true;
            if (entry.contains("\tEVENT\tDEATH\t") || entry.contains("\tEVENT\tTAKEN\t") || entry.contains("\tEVENT\tRAID_LOST")) sadDay = true;
            if (entry.contains("\tWHY\tNO_FOOD") || entry.contains("\tWHY\tSTARVING")) hungryDay = true;
            if (entry.contains("\tWHY\tNO_BED")) {
                homeless = true;
                String[] part = entry.split("\t");
                if (part.length > 4 && parseInt(part[3]) > 1) bedlessBefore = true;
            }
            if (entry.contains("\tDO\tWAKE\tOUTSIDE")) homeless = bedlessBefore = true;
            if (entry.contains("\tPAST\t")) past = entry.split("\t");
            if (entry.contains("\tJOB\t")) jobAt = ticksOf(entry);
        }
        // It lay down in a bed after all: no bed until then.
        int bedFrom = DiaryEnd.bedFrom(sorted);
        // Honest diary round 4: whom the kidnappers still have at the end of the page; when it sat with a golem; stories told.
        List<String> held = DiaryEnd.held(sorted, DiaryPage::nameOf);
        if (!held.isEmpty()) sadDay = true;
        List<Long> golemAt = new ArrayList<>();
        Set<String> storyFor = new java.util.HashSet<>();
        for (String entry : sorted) {
            if (entry.contains("\tMOMENT\tGOLEM")) golemAt.add(ticksOf(entry));
            if (entry.contains("\tMOMENT\tSTORY\t") && entry.split("\t").length > 3) storyFor.add(entry.split("\t")[3]);
        }
        // Somebody close died, or was carried off, a week ago: no joke on that page.
        boolean grief = isPast(past, "GRIEF") || isPast(past, "GONE"), griefSaid = false;
        String lostEntry = "", caughtName = "";
        Said lostSaid = null;
        int lostPart = -1;
        // Honest diary round 3: what players did, at most two of it; and when one of them hurt it.
        Set<Integer> byPlayer = DiaryPlayerLines.shown(sorted, DiaryPage::mends);
        List<Long> hurtAt = new ArrayList<>();
        for (int index : byPlayer) if (sorted.get(index).contains("\tPLAYER\tHIT\t")) hurtAt.add(ticksOf(sorted.get(index)));
        voice.setDay(sadDay, hungryDay, homeless, !bedlessBefore, misery, dayFeel);
        // It means to spend the evening at the library, and is not known to be there (yet).
        boolean notAtLibrary = lastChoiceIndex >= 0 && sorted.get(lastChoiceIndex).contains("\tCHOSE\tLIBRARY")
                && DiaryEvening.of(sorted, lastChoiceIndex) != DiaryEvening.State.THERE;
        DiaryCharacter character = voice.character();
        DayMeals dayMeals = DayMeals.of(sorted);
        // Everyone but the Foodie writes about its meals once a day.
        boolean mealsOnce = character != DiaryCharacter.FOODIE && dayMeals.sittings >= 2;
        int goodHaul = character == DiaryCharacter.PROUD ? PROUD_HAUL : GOOD_HAUL;
        Said jobEntry = null;
        int jobsSaid = 0;
        // Who works late tells it on the way to bed.
        boolean jobAtBedtime = sorted.contains(jobAt + "\tDO\tSLEEP");
        Said wakeEntry = null, sleepEntry = null, sleepAgain = null, choseEntry = null;
        long sleepAt = 0L;
        boolean noSleep = false;
        long choseAt = 0L;
        String choseKey = "", feltBeforeMeal = null;
        // Diary characters round 7: nothing but the same food, days in a row.
        boolean foodAgain = isPast(past, "FOOD") && past.length > 4 && dayMeals.foods.size() == 1;
        for (int index = 0; index < sorted.size(); index++) {
            String entry = sorted.get(index);
            if (index == bedFrom) {
                homeless = false;
                voice.foundBed();
            }
            String[] part = entry.split("\t");
            if (part.length < 2) continue;
            long ticks = ticksOf(entry);
            String kind = part[1];
            String arg = part.length > 2 ? part[2] : "";
            int partHere = partOf(ticks);
            String at = clock(ticks);
            // Round 14: rain colours the words for the part it started in and the next one.
            if (rainPart != Integer.MIN_VALUE && partHere > rainPart + 1) {
                voice.setRaining(false);
                rainPart = Integer.MIN_VALUE;
            }
            boolean workEndNear = workEnd != null && ticks - workEndAt <= WORK_END_WINDOW;
            // Round 19: the day's facts so far, for lines that mention them.
            Item most = null;
            int mostCount = 0;
            for (Map.Entry<Item, Integer> e : haul.entrySet()) {
                if (e.getValue() > mostCount) {
                    most = e.getKey();
                    mostCount = e.getValue();
                }
            }
            voice.facts(ticks, meals, most == null ? null : DiaryNames.some(most), mostCount,
                    meals > 0 && ticks > mealLast && ticks - mealLast <= AFTER_MEAL_WINDOW);
            switch (kind) {
                case "BANK" -> {
                    Item item = itemOf(arg);
                    int count = part.length > 3 ? parseInt(part[3]) : 0;
                    if (item == null || count <= 0) continue;
                    int total = haul.merge(item, count, Integer::sum);
                    // Round 5: a good haul of one thing gets a line, once: when the last of the day's is put away, so
                    // that it names all of it.
                    if (total >= goodHaul && total >= dayHaul.getOrDefault(item, 0) && hauledLine.add(item)) {
                        String line = voice.haul(DiaryNames.some(item), total);
                        if (isPast(past, "BEST") && item == itemOf(past[3])) line += " " + voice.past("BEST", DiaryNames.some(item), "");
                        if (workEndNear) {
                            workEnd.join(line);
                        } else {
                            workEnd = say(partHere, at, line);
                            workEndSaidDone = false;
                        }
                        workEndAt = ticks;
                        if (total >= GOOD_HAUL) moment = stronger(moment, DiaryVoice.Moment.BIG_HAUL);
                        voice.setMood(DiaryVoice.Mood.BRIGHT);
                    }
                }
                case "WHY" -> {
                    WorkReason reason = reasonOf(arg);
                    if (reason == null || reason == WorkReason.NONE) continue;
                    // Round 2: plain reasons that only repeat the timeline stay in the file, off the page.
                    if (quietReason(reason)) continue;
                    String key = "WHY" + arg;
                    if (key.equals(lastKey)) continue;
                    lastKey = key;
                    // Round 12: the same reason again on this page folds into its first entry.
                    Said before = folded.get(key);
                    if (before != null) {
                        before.again.add(at);
                        if (before.again.size() == 2 && DiaryVoice.keepsTrying(reason)) {
                            before.text += " " + voice.keptTrying(lastWhy.getOrDefault(arg, ticks) - before.ticks >= HALF_A_WORKDAY);
                        }
                        continue;
                    }
                    // Before 12-28 any moment of a trouble made it one more day: those lines say nothing about days in a row.
                    int streak = part.length > 4 ? Math.max(1, parseInt(part[3])) : 1;
                    String trouble = voice.trouble(reason, streak);
                    boolean over = DiaryEnd.of(sorted, arg) >= 0;
                    if (trouble != null) {
                        // Round 4: its own words and a clear ask; the picture and the whole fix on hover.
                        List<Component> more = new ArrayList<>(WorkReasonText.fix(reason, job));
                        Said said = say(partHere, at, trouble, reason.icon(), more);
                        said.ticks = ticks;
                        folded.put(key, said);
                        // Round 15: after trouble the next lines turn glum.
                        voice.setMood(DiaryVoice.Mood.GLUM);
                        // What was over before bedtime gives the day neither its title nor its last thought.
                        if (!over) troubleSeen = true;
                        // A day it ate after all is no day without food.
                        if (!over && (reason == WorkReason.STARVING || reason == WorkReason.NO_FOOD)
                                && (dayMeals.sittings == 0 || "HUNGRY".equals(dayFeel))) {
                            moment = stronger(moment, DiaryVoice.Moment.STARVING);
                        }
                        if (!over && reason == WorkReason.NO_BED) moment = stronger(moment, DiaryVoice.Moment.NO_BED);
                    } else {
                        // Diary characters rounds 2-3: the common waits in its own words; the rest take turns by the day.
                        String wait = voice.waiting(reason);
                        Said said = say(partHere, at, wait != null ? wait
                                : WorkReasonText.diary(reason, job, voice.turn(0, 9_240L)));
                        said.ticks = ticks;
                        folded.put(key, said);
                    }
                }
                case "SORTED" -> {
                    // Honest diary round 2: the trouble's own entry ends with it, once it did not come back any more.
                    WorkReason reason = reasonOf(arg);
                    Said trouble = folded.get("WHY" + arg);
                    if (reason == null || trouble == null || index != DiaryEnd.of(sorted, arg)) continue;
                    trouble.text += " " + voice.sorted(reason, partHere == partOf(trouble.ticks) ? -1 : partHere);
                    voice.setMood(DiaryVoice.Mood.PLAIN);
                }
                case "DO" -> {
                    // Hours worked for That day (round 6): from a WORK line to the next line of another kind.
                    if (workSince != Long.MIN_VALUE && !arg.equals("WORK")) {
                        workedTicks += Math.max(0, ticks - workSince);
                        workSince = Long.MIN_VALUE;
                    }
                    if (arg.equals("WORK") && workSince == Long.MIN_VALUE) workSince = ticks;
                    // Going to bed twice, or two games with different villagers, are two things that happened.
                    boolean game = arg.equals("WRESTLE") || arg.equals("DICE");
                    if (arg.equals(lastDo) && !game && !arg.equals("SLEEP")) continue;
                    // It set out for the library in the evening, but never got there.
                    if (arg.equals("LIBRARY") && (arg.equals(notThere) || notAtLibrary) && ticks >= lastChoice) continue;
                    if (arg.equals("HOME") && homeless) continue;
                    // It only went to look for food here: the meals say what it ate, trouble says that it found none.
                    if (arg.equals("EAT") && (dayMeals.sittings > 0 || hungryDay)) continue;
                    if (arg.equals("TALK") && soonAfter(talkedAt, ticks, 1_200L)) continue;
                    // What it did with its free time has a line of its own.
                    if (arg.equals("FREE") && soonAfter(golemAt, ticks, 1_200L)) continue;
                    if (chose && (arg.equals("EVENING_HOME") || arg.equals("EVENING_TAVERN") || arg.equals("EVENING_VISIT"))) continue;
                    lastDo = arg;
                    lastKey = "DO" + arg;
                    if (arg.equals("EAT")) meals++;
                    String detail = part.length > 3 ? part[3] : "";
                    // Round 12: a kind of thing already written in this part of the day folds into that entry.
                    // Diary characters round 5: small things only once a day, except for who cares about them.
                    boolean wholeDay = switch (arg) {
                        case "FREE" -> character != DiaryCharacter.NATURE;
                        case "SHELTER" -> character != DiaryCharacter.WORRIER;
                        case "SICK_BED" -> true;
                        case "TALK" -> character != DiaryCharacter.GOSSIP;
                        default -> false;
                    };
                    String foldKey = "DO" + (wholeDay ? "" : partHere) + arg
                            + (game ? detail + (part.length > 4 ? part[4] : "") : "");
                    Said done = folded.get(foldKey);
                    if (done != null && !arg.equals("SLEEP") && !arg.equals("WAKE")) {
                        done.again.add(at);
                        continue;
                    }
                    if (arg.equals("SLEEP")) {
                        long since = ticks - sleepAt;
                        // Up in the night and back again, against a new bedtime (who works at night has two on a page).
                        boolean sameNight = sleepEntry != null
                                && (since <= SAME_SLEEP || sleepAt >= NIGHT_SLEEP && ticks < 24_000L);
                        // Before 6:00 on a page that began with waking: still the night before.
                        boolean nightBefore = sleepEntry == null && ticks < 0L;
                        sleepAt = ticks;
                        if (sameNight || nightBefore) {
                            if (since < UP_FOR_A_MOMENT && (sameNight || sleepAgain != null)) continue;
                            if (sleepAgain != null) sleepAgain.again.add(at);
                            else sleepAgain = say(partHere, at, voice.life("SLEEP_AGAIN", detail));
                            continue;
                        }
                        // Diary characters round 7: a friend it misses comes to mind before it sleeps.
                        if (sleepEntry == null && isPast(past, "MISSED") && past.length > 4) {
                            say(partHere, at, voice.past("MISSED", past[3], DiaryNames.number(parseInt(past[4]))));
                        }
                        if (grief && !griefSaid) {
                            griefSaid = true;
                            voice.setMood(DiaryVoice.Mood.GLUM);
                            say(partHere, at, voice.past(past[2], nameOf(past[3]), ""));
                        }
                        sleepEntry = say(partHere, at, voice.life("SLEEP", detail));
                        sleepAgain = null;
                        continue;
                    }
                    // Round 13: heading home right after work joins the end-of-work entry ("Got a lot done" says it).
                    if (arg.equals("HOME") && workEndNear) {
                        if (!workEndSaidDone) workEnd.join(voice.life(arg, detail));
                        workEnd = null;
                        continue;
                    }
                    if (arg.equals("WRESTLE")) {   // R7: won or lost, and against whom (the name as JSON text)
                        folded.put(foldKey, say(partHere, at, voice.wrestle(detail.equals("WON"), part.length > 4 ? nameOf(part[4]) : "?")));
                        continue;
                    }
                    if (arg.equals("DICE")) {   // R8: the same for a dice game (the winner, or one of those it beat)
                        folded.put(foldKey, say(partHere, at, voice.dice(detail.equals("WON"), part.length > 4 ? nameOf(part[4]) : "?")));
                        continue;
                    }
                    Said line = say(partHere, at, voice.life(arg, detail));
                    folded.put(foldKey, line);
                    if (arg.equals("WAKE") && wakeEntry == null) {
                        wakeEntry = line;
                        noSleep = detail.equals("NONE");
                        // Diary characters round 7: a week since the raid, or a round number of pages.
                        if (isPast(past, "RAID")) say(partHere, at, voice.past("RAID", "", ""));
                        if (isPast(past, "PAGE")) say(partHere, at, voice.past("PAGE", past[3], ""));
                    }
                }
                case "FEEL" -> {
                    if (ticks >= 0L) feel = arg;
                }
                case "PLAN" -> plan = java.util.Arrays.copyOfRange(part, 2, part.length);
                case "CHOSE" -> {
                    chosePlan = arg;
                    choseReason = part.length > 3 ? part[3] : "MOOD";
                    String key = "CHOSE" + arg + choseReason;
                    boolean changedItsMind = choseEntry != null && ticks - choseAt <= CHOICE_WINDOW;
                    if (key.equals(choseKey) && changedItsMind) continue;
                    if (!changedItsMind && folded.get(key) != null) {
                        folded.get(key).again.add(at);
                        continue;
                    }
                    String wanted = part.length > 4 ? part[4] : "-";
                    // Until it is there this is only what it means to do (honest diary round 2).
                    String chosen = switch (DiaryEvening.of(sorted, index)) {
                        case MISSED -> voice.choseMissed(arg, instead);
                        case GOING -> voice.going(arg, choseReason, wanted);
                        case THERE -> voice.chose(arg, choseReason, wanted);
                    };
                    // It changed its mind right away (or the evening was played twice): only the last choice counts.
                    if (changedItsMind) {
                        choseEntry.text = chosen;
                        folded.remove(choseKey);
                    } else {
                        choseEntry = say(partHere, at, chosen);
                        choseAt = ticks;
                    }
                    choseKey = key;
                    folded.put(key, choseEntry);
                }
                case "READ" -> {
                    // The book at the library, one a day.
                    if (folded.containsKey("READ")) continue;
                    String book = voice.read(arg);
                    if (book != null) folded.put("READ", say(partHere, at, book));
                }
                case "JOB" -> {
                    // Diary characters round 6: what it got done at work, once a page, with the end of its workday.
                    int count = part.length > 3 ? parseInt(part[3]) : 0;
                    if (ticks != jobAt || jobsSaid >= MOST_JOBS_SAID) continue;
                    String did = voice.did(arg, count, part.length > 4 ? itemOf(part[4]) : null, !jobAtBedtime);
                    if (did == null) continue;
                    jobsSaid++;
                    if (jobEntry != null) {
                        jobEntry.join(did);
                    } else if (workEndNear) {
                        workEnd.join(did);
                        jobEntry = workEnd;
                    } else {
                        workEnd = jobEntry = say(partHere, at, did);
                    }
                    workEndAt = ticks;
                    workEndSaidDone = true;
                }
                case "ATE" -> {
                    Item food = itemOf(arg);
                    if (food == null) continue;
                    lastKey = "ATE";
                    if (mealsOnce) {
                        if (ticks - mealLast > MEAL_WINDOW) meals++;
                        mealLast = ticks;
                        if (index != dayMeals.lineIndex) continue;
                        List<String> names = new ArrayList<>();
                        for (Item item : dayMeals.foods) names.add(DiaryNames.some(item));
                        List<String> feelings = new ArrayList<>();
                        if (dayMeals.spoiled != null) feelings.add(voice.mealSpoiled(DiaryNames.some(dayMeals.spoiled)));
                        if (dayMeals.favourite != null) feelings.add(dayMeals.foods.size() == 1 ? voice.mealFavouriteOnly()
                                : voice.mealFavourite(DiaryNames.some(dayMeals.favourite)));
                        if (foodAgain) feelings.add(voice.past("FOOD", names.get(0), DiaryNames.number(parseInt(past[4]))));
                        else if (feelings.isEmpty() && dayMeals.boring) {
                            feelings.add(voice.felt("BORING_FOOD"));
                            if (dayMeals.wish != null) feelings.add(voice.wish(DiaryNames.some(dayMeals.wish)));
                        }
                        boolean badly = dayMeals.spoiled != null || dayMeals.favourite == null && (foodAgain || dayMeals.boring);
                        say(partHere, at, voice.mealsOfDay(dayMeals.sittings, names, String.join(" ", feelings), badly))
                                .foods.addAll(dayMeals.hover);
                        continue;
                    }
                    ate(partHere, at, ticks, food, closeTo(tastedAt, ticks),
                            closeTo(badAt, ticks) || foodAgain && dayMeals.favourite == null);
                    if (foodAgain && index == dayMeals.lineIndex && openMeal != null) {
                        openMeal.join(voice.past("FOOD", DiaryNames.some(food), DiaryNames.number(parseInt(past[4]))));
                    }
                    if (feltBeforeMeal != null && openMeal != null) openMeal.join(feltBeforeMeal);
                    feltBeforeMeal = null;
                }
                case "TALKED" -> {
                    String key = "TALKED" + arg;
                    if (key.equals(lastKey)) continue;
                    lastKey = key;
                    if (arg.isEmpty()) {
                        Said plain = character == DiaryCharacter.GOSSIP ? null : folded.get("TALKED");
                        if (plain != null) plain.again.add(at);
                        else folded.put("TALKED", say(partHere, at, voice.life("TALKED", "")));
                        continue;
                    }
                    chattedWith.add(arg);
                    // Round 12: a second chat with the same villager folds into the first.
                    Said chat = folded.get(key);
                    if (chat != null) {
                        chat.again.add(at);
                        continue;
                    }
                    String flag = part.length > 3 ? part[3] : "-";
                    Component who = Component.literal(at + "  ").withColor(VillagerScreen.COL_MUTED)
                            .append(Component.literal(arg).withColor(VillagerScreen.COL_TEXT));
                    if (flag.equals("FRIEND")) {
                        friend = arg;
                        folded.put(key, say(partHere, at, voice.talked(arg, flag)));
                    } else if (flag.equals("NEW")) {
                        // Round 13: everyone met for the first time in one part of the day is one entry.
                        metSomeone = true;
                        firstMet.add(arg);
                        if (metEntry != null && metPart == partHere) {
                            metNames.add(arg);
                            metEntry.text = voice.met(metNames);
                        } else {
                            metNames.clear();
                            metNames.add(arg);
                            metEntry = say(partHere, at, voice.met(metNames));
                            metPart = partHere;
                        }
                        metEntry.foods.add(who);
                        folded.put(key, metEntry);
                    } else if (character == DiaryCharacter.GOSSIP) {
                        // Diary characters round 5: someone who loves news writes about every chat.
                        folded.put(key, say(partHere, at, voice.talked(arg, flag)));
                    } else {
                        // Round 13: other chats in one part of the day are one entry too.
                        if (chatEntry != null && chatPart == partHere) {
                            chatNames.add(arg);
                            chatEntry.text = voice.chatted(chatNames);
                        } else {
                            chatNames.clear();
                            chatNames.add(arg);
                            chatEntry = say(partHere, at, voice.talked(arg, flag));
                            chatPart = partHere;
                        }
                        chatEntry.foods.add(who);
                        folded.put(key, chatEntry);
                    }
                }
                case "FELT" -> {
                    switch (arg) {
                        case "RAIN" -> rain = true;
                        case "STORM" -> storm = true;
                        case "LONELY" -> lonely = true;
                        default -> { }
                    }
                    // Who hurt it stands on the page: the fright and the pain of that moment need no lines of their own.
                    if ((arg.equals("DANGER") || arg.equals("INJURY")) && hurtBefore(hurtAt, ticks)) continue;
                    boolean aboutMeal = mealFeeling(arg);
                    // The same meal can be a good one and the same old one: then it is the same old one.
                    if (arg.equals("GOOD_MEAL") && closeTo(badAt, ticks)) continue;
                    // Diary characters round 5: the day's meal line tells it; the same feeling twice is one entry.
                    Said feltBefore = folded.get("FELT" + arg);
                    String said = aboutMeal && mealsOnce || feltBefore != null ? "" : voice.felt(arg);
                    if (said == null) continue;
                    Item wish = arg.equals("BORING_FOOD") && part.length > 3 && !said.isEmpty() ? itemOf(part[3]) : null;
                    if (wish != null) said += " " + voice.wish(DiaryNames.some(wish));
                    if (said.isEmpty()) {
                        if (feltBefore != null && !feltBefore.again.contains(at)) feltBefore.again.add(at);
                    } else if (aboutMeal && openMeal != null) {
                        // Round 13: the meal's feeling joins the meal ("Had some cookie. That hit the spot.").
                        openMeal.join(said);
                    } else if (aboutMeal && dayMeals.eatsSoon(ticks)) {
                        feltBeforeMeal = feltBeforeMeal == null ? said : feltBeforeMeal + " " + said;
                    } else if (arg.equals("WORK_DONE") && workEndNear) {
                        // One job done is not yet the end of the day's work: going home is still worth a word.
                        workEnd.join(said);
                        workEndSaidDone = false;
                        workEndAt = ticks;
                    } else if (arg.equals("WORK_DONE")) {
                        workEnd = say(partHere, at, said);
                        workEndSaidDone = false;
                        workEndAt = ticks;
                        folded.put("FELT" + arg, workEnd);
                    } else {
                        // Diary characters round 7: the first rain in a while (a storm earlier today was rain, too).
                        if (arg.equals("RAIN") && !storm && isPast(past, "RAIN")) said += " " + voice.past("RAIN", DiaryNames.number(parseInt(past[3])), "");
                        folded.put("FELT" + arg, say(partHere, at, said));
                    }
                    if (arg.equals("RAIN") || arg.equals("STORM")) {
                        voice.setRaining(true);
                        rainPart = partHere;
                    }
                    // Round 15: the day's mood colours the lines after it.
                    switch (arg) {
                        case "LONELY", "MISERY", "INJURY", "SPOILED_FOOD" -> voice.setMood(DiaryVoice.Mood.GLUM);
                        case "SKILL_UP", "FAVOURITE_MEAL", "CARED_FOR", "BELL" -> voice.setMood(DiaryVoice.Mood.BRIGHT);
                        default -> { }
                    }
                    if (arg.equals("FAVOURITE_MEAL") || arg.equals("SKILL_UP")) moment = stronger(moment, DiaryVoice.Moment.GOOD_THING);
                }
                case "PLAYER" -> {
                    // What a player did for it or to it: "PLAYER kind name args...".
                    if (!byPlayer.contains(index)) continue;
                    Item thing = (arg.equals("GIFT") || arg.equals("BLOCKS")) && part.length > 4 ? itemOf(part[4]) : null;
                    boolean needed = DiaryPlayerLines.needed(sorted, index, DiaryPage::mends);
                    String said = voice.byPlayer(part, thing, needed);
                    if (said == null) continue;
                    lastKey = "PLAYER" + index;
                    say(partHere, at, said, thing, List.of());
                    if (arg.equals("HIT")) voice.setMood(DiaryVoice.Mood.GLUM);
                    else if (arg.equals("FREED") || arg.equals("KNOWN") || needed) voice.setMood(DiaryVoice.Mood.BRIGHT);
                    if (arg.equals("FREED")) moment = stronger(moment, DiaryVoice.Moment.FREE);
                }
                case "MOMENT" -> {
                    // A small thing it did (honest diary round 4): "MOMENT what [name [number]]".
                    String name = part.length > 3 ? part[3] : null;
                    // The bedtime of the child it told a story to: one line about that evening is enough.
                    if (arg.equals("TUCKED") && storyFor.contains(name)) continue;
                    String key = "MOMENT" + arg + (name == null ? "" : name);
                    Said before = folded.get(key);
                    if (before != null) {
                        if (!before.again.contains(at)) before.again.add(at);
                        continue;
                    }
                    if (arg.equals("MOURN") || arg.equals("ALONE")) voice.setMood(DiaryVoice.Mood.GLUM);
                    String said = voice.moment(arg, name, part.length > 4 ? parseInt(part[4]) : 0);
                    if (said == null) continue;
                    lastKey = key;
                    // Its head bowed right after the news belongs to the news.
                    if (arg.equals("MOURN") && name != null && lostSaid != null && lostPart == partHere && DiaryEnd.same(lostEntry, name)) {
                        lostSaid.join(said);
                        folded.put(key, lostSaid);
                    } else {
                        folded.put(key, say(partHere, at, said));
                    }
                }
                case "HOUSE" -> {
                    // Who it lives with, noticed as it lies down (honest diary round 4): "HOUSE SHARE|JOINED count name [name]";
                    // just before it "HOUSE MOVED", when its bed is in another house now (round 5).
                    boolean moved = arg.equals("MOVED");
                    String key = moved ? "HOUSE MOVED" : "HOUSE";
                    if (!moved && part.length < 5 || folded.containsKey(key)) continue;
                    String said = moved ? voice.movedHouse() : voice.house(arg, parseInt(part[3]), part[4], part.length > 5 ? part[5] : null);
                    if (said == null) continue;
                    lastKey = key;
                    List<Said> now = parts.isEmpty() ? List.of() : parts.get(parts.size() - 1);
                    int bed = sleepEntry == null ? -1 : now.indexOf(sleepEntry);
                    // Before the line about going to sleep: nobody writes in its sleep.
                    if (bed >= 0) {
                        Said house = new Said(said, sleepEntry.at, null, List.of());
                        now.add(bed, house);
                        folded.put(key, house);
                    } else {
                        folded.put(key, say(partHere, at, said));
                    }
                }
                case "EVENT" -> {
                    // Village happenings (daily-life plan round 5): "EVENT kind who names...".
                    String key = "EVENT" + entry.substring(entry.indexOf("\tEVENT\t") + 1);
                    if (key.equals(lastKey)) continue;
                    lastKey = key;
                    String who = part.length > 3 ? part[3] : "-";
                    String name = part.length > 4 ? nameOf(part[4]) : "?";
                    Said news = folded.get(key);
                    if (news != null) {
                        news.again.add(at);
                        continue;
                    }
                    String said = voice.news(arg, who, name, part.length > 5 ? nameOf(part[5]) : "?", part.length > 6 ? nameOf(part[6]) : null);
                    Said newsSaid = said == null ? null : say(partHere, at, said);
                    if (newsSaid != null) folded.put(key, newsSaid);
                    switch (arg) {
                        case "RAID_WON" -> {
                            moment = stronger(moment, DiaryVoice.Moment.RAID_WON);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        case "RAID_LOST" -> {
                            moment = stronger(moment, DiaryVoice.Moment.RAID_LOST);
                            voice.setMood(DiaryVoice.Mood.GLUM);
                        }
                        case "BIRTH" -> {
                            // The newborn's own first line is no news to itself.
                            if (!who.equals("BABY")) moment = stronger(moment, DiaryVoice.Moment.BIRTH);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        case "DEATH", "TAKEN" -> {
                            voice.setMood(DiaryVoice.Mood.GLUM);
                            if (who.equals("SELF")) continue;
                            moment = stronger(moment, DiaryVoice.Moment.LOSS);
                            // Somebody close is whom it thinks of at night.
                            if (lostName.isEmpty() || !who.equals("-")) lostName = name;
                            lostEntry = name;
                            lostSaid = newsSaid;
                            lostPart = partHere;
                        }
                        case "CAUGHT" -> {
                            voice.setMood(DiaryVoice.Mood.GLUM);
                            if (!held.contains(name)) continue;
                            moment = stronger(moment, DiaryVoice.Moment.CAUGHT);
                            caughtName = name;
                        }
                        case "FREED" -> {
                            if (who.equals("SELF")) moment = stronger(moment, DiaryVoice.Moment.FREE);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        default -> { }
                    }
                }
                default -> { }
            }
        }
        // Days before the book: the two days kept on the villager. Not when the book knows the day: that list has
        // every trouble at once, however short it was.
        long daysAgo = today - day;
        if (parts.isEmpty() && entries.isEmpty() && daysAgo <= 1) {
            for (WorkJournal.Line line : oldLines) {
                if (line.daysAgo() != daysAgo) continue;
                String said = WorkReasonText.diary(line.reason(), job, voice.turn(line.part(), 9_240L));
                if (line.count() > 1) said += " " + Tr.s("screen.dynamicvillages.diary.times", "(x%s)", line.count());
                say(Math.clamp(line.part(), 0, 3), partName(line.part()), said);
            }
        }
        if (haul.isEmpty() && daysAgo <= 1) {
            for (WorkJournal.Good good : oldGood) {
                if (good.daysAgo() == daysAgo) haul.merge(good.item(), good.count(), Integer::sum);
            }
        }
        // Round 5: its last thought at bedtime, from the day's strongest moment.
        // Round 15: a short title for the page from the day's strongest moment.
        if (!parts.isEmpty()) {
            Item mostOf = haul.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            // It felt lonely for a while; a page that tells of a chat is no lonely one.
            pageTitle = voice.title(moment, storm, rain, lonely && chattedWith.isEmpty() && !folded.containsKey("TALKED"), metSomeone, troubleSeen, Math.round(workedTicks / 1000.0),
                    new DiaryVoice.About(lostName.isEmpty() ? null : lostName, caughtName, firstMet.size() == 1 ? firstMet.iterator().next() : null,
                            mostOf == null ? null : DiaryNames.some(mostOf)));
        }
        if (feel != null) {
            thought = voice.bedtime(moment, feel, moment == DiaryVoice.Moment.CAUGHT ? caughtName : lostName, friend, troubleSeen);
            // Diary characters round 8: now and then a longer entry, only on a finished page without trouble.
            if (!troubleSeen && !griefSaid && !parts.isEmpty()) special(character, noSleep ? null : wakeEntry, sleepEntry);
            if (moment == DiaryVoice.Moment.BIG_HAUL && DiaryVoice.isLow(feel)) moment = DiaryVoice.Moment.NONE;
            thoughtColour = switch (moment) {
                case RAID_WON, BIRTH, BIG_HAUL, FREE -> COL_GOOD;
                case RAID_LOST, LOSS, CAUGHT, STARVING, NO_BED -> COL_WAIT;
                case GOOD_THING, NONE -> feel.equals("GOOD") ? COL_GOOD : feel.equals("OK") ? COL_INK_SOFT : COL_WAIT;
            };
        }
    }

    /** The stronger of two moments for the bedtime thought: the one listed first in {@link DiaryVoice.Moment}. */
    private static DiaryVoice.Moment stronger(DiaryVoice.Moment now, DiaryVoice.Moment next) {
        if (now == DiaryVoice.Moment.NONE) return next;
        if (next == DiaryVoice.Moment.NONE) return now;
        return next.ordinal() < now.ordinal() ? next : now;
    }

    /** Plain reasons that only say what the timeline already says (polish round 2): kept off the page. */
    static boolean quietReason(WorkReason reason) {
        return switch (reason) {
            case TIRED, OFF_DUTY, HUNGRY, DONE_FOR_TODAY, ALL_WELL -> true;
            default -> false;
        };
    }

    /** Whether the page's memory of earlier days ({@code ticks PAST kind args...}) is of this kind. */
    private static boolean isPast(@Nullable String[] past, String kind) {
        return past != null && past.length > 3 && past[2].equals(kind);
    }

    /**
     * Diary characters round 8: its dream goes right after waking (none without a waking line), a "P.S." at the very
     * end of the page, anything else before the line about going to sleep.
     */
    private void special(@Nullable DiaryCharacter character, @Nullable Said wakeEntry, @Nullable Said sleepEntry) {
        boolean dream = character == DiaryCharacter.DREAMER;
        if (character == null || dream && wakeEntry == null) return;
        String text = voice.special();
        if (text == null) return;
        Said beside = dream ? wakeEntry : text.startsWith("P.S.") ? null : sleepEntry;
        for (List<Said> entries : parts) {
            int at = beside == null ? -1 : entries.indexOf(beside);
            if (at < 0) continue;
            // A night worker's page starts with going to bed: then it goes at the end.
            if (!dream && entries != parts.get(parts.size() - 1)) break;
            entries.add(dream ? at + 1 : at, new Said(text, beside.at, null, List.of()));
            return;
        }
        List<Said> last = parts.get(parts.size() - 1);
        last.add(new Said(text, last.get(last.size() - 1).at, null, List.of()));
    }

    /** Diary characters round 5: every meal of the page, read before the page is written. */
    private static final class DayMeals {
        /** Times it sat down to eat (foods within {@link #MEAL_WINDOW} are one meal). */
        int sittings;
        /** Which entry the day's meal line takes the place of: its last meal, or the last one before going to bed. */
        int lineIndex = -1;
        boolean boring;
        @Nullable Item favourite, spoiled;
        /** The favourite it missed on a day of the same old food. */
        @Nullable Item wish;
        final Set<Item> foods = new LinkedHashSet<>();
        final List<Component> hover = new ArrayList<>();
        private final List<Long> times = new ArrayList<>();

        /** Whether it eats right after {@code ticks} (its feeling can stand in the book before the meal). */
        boolean eatsSoon(long ticks) {
            for (long time : times) if (time >= ticks && time - ticks <= FELT_BEFORE_MEAL) return true;
            return false;
        }

        static DayMeals of(List<String> sorted) {
            DayMeals day = new DayMeals();
            List<Long> times = day.times;
            List<Item> eaten = new ArrayList<>();
            int last = -1;
            for (int i = 0; i < sorted.size(); i++) {
                String[] part = sorted.get(i).split("\t");
                if (part.length < 3) continue;
                if (part[1].equals("DO") && part[2].equals("SLEEP") && ticksOf(sorted.get(i)) >= NIGHT_SLEEP) day.lineIndex = last;
                if (!part[1].equals("ATE")) continue;
                Item food = itemOf(part[2]);
                if (food == null) continue;
                long ticks = ticksOf(sorted.get(i));
                if (times.isEmpty() || ticks - times.get(times.size() - 1) > MEAL_WINDOW) day.sittings++;
                times.add(ticks);
                eaten.add(food);
                day.foods.add(food);
                last = i;
                if (day.hover.size() < MOST_MEALS_SHOWN) day.hover.add(mealLine(clock(ticks), food));
                else if (day.hover.size() == MOST_MEALS_SHOWN) day.hover.add(Component.literal("...").withColor(VillagerScreen.COL_MUTED));
            }
            if (eaten.isEmpty()) return day;
            if (day.lineIndex < 0) day.lineIndex = last;
            for (String entry : sorted) {
                String[] part = entry.split("\t");
                if (part.length < 3 || !part[1].equals("FELT")) continue;
                switch (part[2]) {
                    case "FAVOURITE_MEAL" -> day.favourite = nearest(times, eaten, ticksOf(entry));
                    case "SPOILED_FOOD" -> day.spoiled = nearest(times, eaten, ticksOf(entry));
                    case "BORING_FOOD" -> {
                        day.boring = true;
                        if (part.length > 3) day.wish = itemOf(part[3]);
                    }
                    default -> { }
                }
            }
            return day;
        }

        /** What it was eating at {@code ticks}: the meal closest to that time. */
        private static Item nearest(List<Long> times, List<Item> eaten, long ticks) {
            int best = 0;
            for (int i = 1; i < times.size(); i++) {
                if (Math.abs(times.get(i) - ticks) <= Math.abs(times.get(best) - ticks)) best = i;
            }
            return eaten.get(best);
        }
    }

    /** One food on a meal's hover: its time and its name. */
    private static Component mealLine(String at, Item food) {
        return Component.literal(at + "  ").withColor(VillagerScreen.COL_MUTED)
                .append(Component.literal(food.getDescription().getString()).withColor(VillagerScreen.COL_TEXT));
    }

    /** Whether a thing (its id) is what a trouble (its reason) asked for. */
    private static boolean mends(String reason, String id) {
        Item item = itemOf(id);
        if (item == null) return false;
        ItemStack stack = new ItemStack(item);
        return switch (reason) {
            case "NEEDS_AXE" -> stack.is(ItemTags.AXES);
            case "NEEDS_PICKAXE" -> stack.is(ItemTags.PICKAXES);
            case "NEEDS_HOE" -> stack.is(ItemTags.HOES);
            case "NEEDS_SHOVEL" -> stack.is(ItemTags.SHOVELS);
            case "NEEDS_SWORD" -> stack.is(ItemTags.SWORDS);
            case "NEEDS_SHEARS" -> stack.is(Items.SHEARS);
            case "NO_FOOD", "STARVING" -> com.alex.test.village.tokens.VillageItemOwnership.isVillagerFood(stack);
            default -> false;
        };
    }

    /** Whether a player hurt it within the ten seconds before {@code ticks}. */
    private static boolean hurtBefore(List<Long> hurtAt, long ticks) {
        for (long hurt : hurtAt) if (ticks >= hurt && ticks - hurt <= 200L) return true;
        return false;
    }

    /** A feeling ({@code FELT}) about what it ate. */
    private static boolean mealFeeling(String topic) {
        return switch (topic) {
            case "GOOD_MEAL", "FAVOURITE_MEAL", "BORING_FOOD", "SPOILED_FOOD" -> true;
            default -> false;
        };
    }

    /** Whether one of {@code times} is about the same meal as {@code ticks}. */
    private static boolean closeTo(List<Long> times, long ticks) {
        for (long t : times) if (Math.abs(t - ticks) <= FELT_BEFORE_MEAL) return true;
        return false;
    }

    /** Whether one of {@code times} falls within {@code window} ticks after {@code from}. */
    private static boolean soonAfter(List<Long> times, long from, long window) {
        for (long t : times) if (t >= from && t - from <= window) return true;
        return false;
    }

    private Said say(int part, String at, String sentence) {
        return say(part, at, sentence, null, List.of());
    }

    /**
     * Adds an entry to the paragraph of {@code part}: the last one if it is that part, else a new one after it.
     * A new entry closes the open meal (round 11: foods fold only when nothing else was written between).
     */
    private Said say(int part, String at, String sentence, @Nullable Item icon, List<Component> more) {
        int last = partIds.size() - 1;
        if (last < 0 || partIds.get(last) != part) {
            partIds.add(part);
            parts.add(new ArrayList<>());
            last++;
        }
        Said said = new Said(sentence, at, icon, more);
        parts.get(last).add(said);
        openMeal = null;
        return said;
    }

    /** Round 11: the meal still open (its foods), its last food's time; null when none. */
    @Nullable private Said openMeal;
    private final Map<Item, Integer> mealFoods = new LinkedHashMap<>();
    private long mealLast;
    /** The open meal was nothing good: no praise when a second helping rewrites its line. */
    private boolean mealBadly;
    /** Foods eaten this close together (about an in-game hour), with nothing else written between, are one meal. */
    private static final long MEAL_WINDOW = 1_000L;
    /** Round 13: work done, the haul and heading home this close together (about an in-game hour) are one entry. */
    private static final long WORK_END_WINDOW = 1_000L;
    /** A trouble seen this far apart on one page went on "all day". */
    private static final long HALF_A_WORKDAY = 6_000L;
    /** Two choices for the evening this close together are one entry, with the last one's words. */
    private static final long CHOICE_WINDOW = 1_000L;
    /** A feeling about food written this soon before the meal itself belongs to that meal. */
    private static final long FELT_BEFORE_MEAL = 100L;
    /** Round 19: a line this soon after a meal may say so ("Fed and ready."). */
    private static final long AFTER_MEAL_WINDOW = 1_500L;

    /** Up for less than this (ten seconds) and back in bed: not worth a line. */
    private static final long UP_FOR_A_MOMENT = 200L;
    /** Back to sleep within this (six in-game hours), or in the same night: no bedtime of its own. */
    private static final long SAME_SLEEP = 6_000L;

    /** Round 11: one food eaten; it joins the open meal, or starts a new one. {@code felt}, {@code badly}: see the voice. */
    private void ate(int part, String at, long ticks, Item food, boolean felt, boolean badly) {
        String name = DiaryNames.some(food);
        Component line = mealLine(at, food);
        if (openMeal != null && ticks - mealLast <= MEAL_WINDOW) {
            mealFoods.merge(food, 1, Integer::sum);
            List<String> names = new ArrayList<>();
            for (Item item : mealFoods.keySet()) names.add(DiaryNames.some(item));
            mealBadly |= badly;
            openMeal.text = voice.meal(names, mealFoods.values().iterator().next(), mealBadly);
            openMeal.foods.add(line);
            mealLast = ticks;
            return;
        }
        meals++;
        Said meal = say(part, at, voice.ate(name, felt, badly));
        meal.foods.add(line);
        mealFoods.clear();
        mealFoods.put(food, 1);
        mealLast = ticks;
        mealBadly = badly;
        openMeal = meal;
    }

    /** Polish round 1: past the page's own day (a night guard's morning after). */
    private static final int NEXT_MORNING = 4;

    /**
     * Morning 6:00-12:00 (and the 4:00-6:00 before a page's day, below 0), afternoon to 18:00, evening to 20:00,
     * night after; a time past the page's own day is the next morning (polish round 1).
     */
    private static int partOf(long ticks) {
        if (ticks < 0L) return WorkJournal.MORNING;
        if (ticks >= 24_000L) return NEXT_MORNING;
        if (ticks < 6_000L) return WorkJournal.MORNING;
        if (ticks < 12_000L) return WorkJournal.AFTERNOON;
        if (ticks < 14_000L) return WorkJournal.EVENING;
        return WorkJournal.NIGHT;
    }

    /** A name saved as component JSON (job words in the reader's language); the raw text if it does not read. */
    static String nameOf(String json) {
        try {
            return net.minecraft.network.chat.ComponentSerialization.CODEC
                    .parse(com.mojang.serialization.JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(json))
                    .result().map(Component::getString).orElse(json);
        } catch (RuntimeException unreadable) {
            return json;
        }
    }

    /** Minecraft time of day as a clock: tick 0 is 6:00. */
    private static String clock(long ticks) {
        long t = Math.floorMod(ticks, 24_000L);
        long hours = (t / 1000L + 6L) % 24L;
        long minutes = (t % 1000L) * 60L / 1000L;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
    }

    /** Round 6: a time of day to the nearest quarter hour ("18:15"), for plans. */
    private static String quarter(long ticks) {
        long t = Math.floorMod(ticks, 24_000L);
        long minutes = Math.round((t * 60.0 / 1000.0) / 15.0) * 15L;
        long hours = (minutes / 60L + 6L) % 24L;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes % 60L);
    }

    private String cut(String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    @Nullable
    static Item itemOf(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) return null;
        Item item = BuiltInRegistries.ITEM.get(key);
        return item == Items.AIR ? null : item;
    }

    @Nullable
    private static WorkReason reasonOf(String name) {
        try {
            return WorkReason.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static long ticksOf(String entry) {
        int tab = entry.indexOf('\t');
        try {
            return Long.parseLong(tab < 0 ? entry : entry.substring(0, tab));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    static int parseInt(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }

    private static boolean hit(int[] box, double mx, double my) {
        return box.length == 4 && inside(mx, my, box[0], box[1], box[2], box[3]);
    }

    private static String partName(int part) {
        return switch (part) {
            case WorkJournal.MORNING -> Tr.s("screen.dynamicvillages.diary.morning", "Morning");
            case WorkJournal.AFTERNOON -> Tr.s("screen.dynamicvillages.diary.afternoon", "Afternoon");
            case WorkJournal.EVENING -> Tr.s("screen.dynamicvillages.diary.evening", "Evening");
            case NEXT_MORNING -> Tr.s("screen.dynamicvillages.diary.next_morning", "Next morning");
            default -> Tr.s("screen.dynamicvillages.diary.night", "Night");
        };
    }
}
