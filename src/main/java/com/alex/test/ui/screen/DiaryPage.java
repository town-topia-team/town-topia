package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillagerDiary;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.VillagerDiaryPayloads;
import com.alex.test.village.brain.WorkJournal;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.alex.test.network.compat.PacketDistributor;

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
            build(page.entries());
            scroll = 0;
        }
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
        String dayLabel = waiting && today < 0 ? Tr.s("screen.dynamicvillages.diary.turning", "Turning the page...") : dayName();
        graphics.drawString(font, dayLabel, lx + (lw - font.width(dayLabel)) / 2, top, COL_HEAD, false);
        int textWidth = lw - ICON_ROOM;
        if (textWidth != builtWidth || builtVersion != shownVersion) {
            wrapStory(textWidth);
            builtWidth = textWidth;
            builtVersion = shownVersion;
        }
        int storyTop = top + LINE + 4, storyBottom = by + bh - 18;
        if (pageTitle != null && !waiting) {
            String shown = cut(pageTitle, lw);
            graphics.drawString(font, shown, lx + (lw - font.width(shown)) / 2, top + LINE, COL_INK_SOFT, false);
            storyTop += LINE;
        }
        // The furthest it can scroll: the last rows just fill the page.
        int maxScroll = story.size(), room = storyBottom - storyTop;
        while (maxScroll > 0 && room - story.get(maxScroll - 1).height() >= 0) {
            room -= story.get(maxScroll - 1).height();
            maxScroll--;
        }
        scroll = com.alex.test.compat.J21.clamp(scroll, 0, maxScroll);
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
        boolean canBack = !waiting && today >= 0 && day > firstDay;
        boolean canNext = !waiting && today >= 0 && day < today;
        backBox = corner(graphics, bx + 3, by + bh - 3, false, canBack, mouseX, mouseY);
        nextBox = corner(graphics, bx + bw - 3, by + bh - 3, true, canNext, mouseX, mouseY);
        if (hit(backBox, mouseX, mouseY)) hover = List.of(Component.literal(Tr.s("screen.dynamicvillages.diary.day_before", "Day before")));
        if (hit(nextBox, mouseX, mouseY)) hover = List.of(Component.literal(Tr.s("screen.dynamicvillages.diary.day_after", "Day after")));

        // Right page.
        int rx = mid + 4 + MARGIN, rw = bx + bw - 3 - MARGIN - rx;
        int ry = top;
        if (day == today) {
            List<Component> nowHover = new ArrayList<>();
            int cardTop = ry;
            ry = rightNow(graphics, rx, ry, rw, why, item, note, nowHover);
            if (!nowHover.isEmpty() && inside(mouseX, mouseY, rx, cardTop, rx + rw, ry)) hover = nowHover;
            ry += 4;
            String tonightLine = feel == null ? tonightWords() : null;
            if (tonightLine != null) {
                ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.tonight_head", "Tonight"), rx, ry, rw);
                ry = text(graphics, tonightLine, rx, ry, rw, COL_INK, 3) + 4;
            }
        } else {
            String summary = thatDay();
            if (!summary.isEmpty()) {
                ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.that_day_head", "That day"), rx, ry, rw);
                ry = text(graphics, summary, rx, ry, rw, COL_INK, 4) + 4;
            }
        }
        if (!haul.isEmpty()) {
            ry = heading(graphics, Tr.s("screen.dynamicvillages.diary.haul_head", "The day's haul"), rx, ry, rw);
            int ix = rx, shown = 0;
            for (Map.Entry<Item, Integer> e : haul.entrySet()) {
                String count = "x" + e.getValue();
                int cellWidth = 17 + font.width(count) + 4;
                if (ix + cellWidth > rx + rw || shown >= 4) break;
                graphics.renderFakeItem(new ItemStack(e.getKey()), ix, ry - 2);
                graphics.drawString(font, count, ix + 17, ry + 3, COL_GOOD, false);
                if (inside(mouseX, mouseY, ix, ry - 2, ix + cellWidth, ry + 14)) {
                    hover = List.of(Component.literal(e.getKey().getDescription().getString() + " x" + e.getValue()));
                }
                ix += cellWidth;
                shown++;
            }
            ry += 18;
        }
        if (thought != null) {
            // Round 20: room for its sign-off after the thought.
            int lines = Math.min(3, font.split(Component.literal(thought), rw).size());
            int thoughtY = Math.max(ry, by + bh - 9 - lines * LINE);
            text(graphics, thought, rx, thoughtY, rw, thoughtColour, 3);
        }

        if (hover != null) graphics.renderComponentTooltip(font, hover, mouseX, mouseY);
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
            ry = text(graphics, title, textX, ry, rx + rw - textX, colour, 3);
            if (trouble) ry = text(graphics, DiaryVoice.askFor(why), rx, ry, rw, COL_INK_SOFT, 4);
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
        return text(graphics, doing, rx, ry, rw, COL_INK, 2);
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
            case "shelter" -> Tr.s("screen.dynamicvillages.diary.now.shelter", "Sheltering indoors.");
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
        if (hit(backBox, mouseX, mouseY)) {
            pageSound();
            ask(day - 1);
            return true;
        }
        if (hit(nextBox, mouseX, mouseY)) {
            pageSound();
            ask(day + 1);
            return true;
        }
        return false;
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
                    hover.add(Component.literal(said.at + "  ").withStyle(st -> st.withColor(VillagerScreen.COL_MUTED))
                            .append(Component.literal(said.words()).withStyle(st -> st.withColor(VillagerScreen.COL_TEXT))));
                } else {
                    hover.addAll(said.foods);
                }
                if (!said.again.isEmpty()) {
                    // Rounds 11-12: the times it came back, folded into this entry.
                    List<String> times = said.again.size() > 8 ? said.again.subList(0, 8) : said.again;
                    String list = String.join(", ", times) + (said.again.size() > 8 ? ", ..." : "");
                    hover.add(Component.literal(Tr.s("screen.dynamicvillages.diary.again_at", "Again at %s", list))
                            .withStyle(st -> st.withColor(VillagerScreen.COL_MUTED)));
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
        voice.newPage(day, villagerId);
        openMeal = null;
        mealLast = Long.MIN_VALUE / 2;
        mealFoods.clear();
        // Round 12: entries a repeat folds into (its time goes on the entry's hover).
        Map<String, Said> folded = new java.util.HashMap<>();
        String lastKey = null;
        String lastDo = null;
        long workSince = Long.MIN_VALUE;
        boolean sleptBefore = false;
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
        // Round 15: what the page title and the bedtime thought need.
        boolean storm = false, rain = false, lonely = false, metSomeone = false, troubleSeen = false;
        int rainPart = Integer.MIN_VALUE;
        String friend = null;
        // Round 13: a day played twice (closed without saving) writes the same lines twice: show them once.
        List<String> sorted = new ArrayList<>(new LinkedHashSet<>(entries));
        sorted.sort(java.util.Comparator.comparingLong(DiaryPage::ticksOf));
        // Round 2: when the food or the chat partner is known, the plain "ate" / "chat" line goes.
        // Round 3: when it wrote down its evening choice, the plain evening line goes.
        List<Long> ateAt = new ArrayList<>(), talkedAt = new ArrayList<>();
        boolean chose = false;
        for (String entry : sorted) {
            if (entry.contains("\tATE\t")) ateAt.add(ticksOf(entry));
            if (entry.contains("\tTALKED\t")) talkedAt.add(ticksOf(entry));
            if (entry.contains("\tCHOSE\t")) chose = true;
        }
        for (String entry : sorted) {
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
            voice.facts(ticks, meals, most == null ? null : DiaryVoice.foodName(most), mostCount,
                    meals > 0 && ticks > mealLast && ticks - mealLast <= AFTER_MEAL_WINDOW);
            switch (kind) {
                case "BANK" -> {
                    Item item = itemOf(arg);
                    int count = part.length > 3 ? parseInt(part[3]) : 0;
                    if (item == null || count <= 0) continue;
                    int total = haul.merge(item, count, Integer::sum);
                    // Round 5: a good haul of one thing gets a line, once.
                    if (total >= GOOD_HAUL && hauledLine.add(item)) {
                        String line = voice.haul(DiaryVoice.foodName(item), total);
                        if (workEndNear) {
                            workEnd.join(line);
                        } else {
                            workEnd = say(partHere, at, line);
                            workEndSaidDone = false;
                        }
                        workEndAt = ticks;
                        moment = stronger(moment, DiaryVoice.Moment.BIG_HAUL);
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
                        if (before.again.size() == 2 && DiaryVoice.isTrouble(reason)) before.text += " " + voice.keptTrying();
                        continue;
                    }
                    int streak = part.length > 3 ? Math.max(1, parseInt(part[3])) : 1;
                    String trouble = voice.trouble(reason, streak);
                    if (trouble != null) {
                        // Round 4: its own words and a clear ask; the picture and the whole fix on hover.
                        List<Component> more = new ArrayList<>(WorkReasonText.fix(reason, job));
                        folded.put(key, say(partHere, at, trouble, reason.icon(), more));
                        // Round 15: after trouble the next lines turn glum.
                        voice.setMood(DiaryVoice.Mood.GLUM);
                        troubleSeen = true;
                        if (reason == WorkReason.STARVING || reason == WorkReason.NO_FOOD) {
                            moment = stronger(moment, DiaryVoice.Moment.STARVING);
                        }
                        if (reason == WorkReason.NO_BED) moment = stronger(moment, DiaryVoice.Moment.NO_BED);
                    } else {
                        folded.put(key, say(partHere, at, WorkReasonText.diary(reason, job, (int) (day * 31 + villagerId * 7L + ticks))));
                    }
                }
                case "DO" -> {
                    // Hours worked for That day (round 6): from a WORK line to the next line of another kind.
                    if (workSince != Long.MIN_VALUE && !arg.equals("WORK")) {
                        workedTicks += Math.max(0, ticks - workSince);
                        workSince = Long.MIN_VALUE;
                    }
                    if (arg.equals("WORK") && workSince == Long.MIN_VALUE) workSince = ticks;
                    if (arg.equals(lastDo)) continue;
                    if (arg.equals("EAT") && soonAfter(ateAt, ticks, 2_400L)) continue;
                    if (arg.equals("TALK") && soonAfter(talkedAt, ticks, 1_200L)) continue;
                    if (chose && (arg.equals("EVENING_HOME") || arg.equals("EVENING_TAVERN") || arg.equals("EVENING_VISIT"))) continue;
                    lastDo = arg;
                    lastKey = "DO" + arg;
                    if (arg.equals("EAT")) meals++;
                    String detail = part.length > 3 ? part[3] : "";
                    // Round 12: a kind of thing already written in this part of the day folds into that entry.
                    String foldKey = "DO" + partHere + arg;
                    Said done = folded.get(foldKey);
                    if (done != null && !arg.equals("SLEEP") && !arg.equals("WAKE")) {
                        done.again.add(at);
                        continue;
                    }
                    if (arg.equals("SLEEP")) {
                        say(partHere, at, voice.life(sleptBefore ? "SLEEP_AGAIN" : "SLEEP", detail));
                        sleptBefore = true;
                        continue;
                    }
                    // Round 13: heading home right after work joins the end-of-work entry ("Got a lot done" says it).
                    if (arg.equals("HOME") && workEndNear) {
                        if (!workEndSaidDone) workEnd.join(voice.life(arg, detail));
                        workEnd = null;
                        continue;
                    }
                    folded.put(foldKey, say(partHere, at, voice.life(arg, detail)));
                }
                case "FEEL" -> feel = arg;
                case "PLAN" -> plan = java.util.Arrays.copyOfRange(part, 2, part.length);
                case "CHOSE" -> {
                    chosePlan = arg;
                    choseReason = part.length > 3 ? part[3] : "MOOD";
                    say(partHere, at, voice.chose(arg, choseReason, part.length > 4 ? part[4] : "-"));
                }
                case "ATE" -> {
                    Item food = itemOf(arg);
                    if (food == null) continue;
                    ate(partHere, at, ticks, food);
                    lastKey = "ATE";
                }
                case "TALKED" -> {
                    String key = "TALKED" + arg;
                    if (key.equals(lastKey)) continue;
                    lastKey = key;
                    if (arg.isEmpty()) {
                        say(partHere, at, voice.life("TALK", ""));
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
                    Component who = Component.literal(at + "  ").withStyle(s -> s.withColor(VillagerScreen.COL_MUTED))
                            .append(Component.literal(arg).withStyle(s -> s.withColor(VillagerScreen.COL_TEXT)));
                    if (flag.equals("FRIEND")) {
                        friend = arg;
                        folded.put(key, say(partHere, at, voice.talked(arg, flag)));
                    } else if (flag.equals("NEW")) {
                        // Round 13: everyone met for the first time in one part of the day is one entry.
                        metSomeone = true;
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
                    String said = voice.felt(arg);
                    if (said == null) continue;
                    boolean aboutMeal = arg.equals("GOOD_MEAL") || arg.equals("FAVOURITE_MEAL")
                            || arg.equals("BORING_FOOD") || arg.equals("SPOILED_FOOD");
                    if (aboutMeal && openMeal != null) {
                        // Round 13: the meal's feeling joins the meal ("Had some cookie. That hit the spot.").
                        openMeal.join(said);
                    } else if (arg.equals("WORK_DONE") && workEndNear) {
                        workEnd.join(said);
                        workEndSaidDone = true;
                        workEndAt = ticks;
                    } else if (arg.equals("WORK_DONE")) {
                        workEnd = say(partHere, at, said);
                        workEndSaidDone = true;
                        workEndAt = ticks;
                    } else {
                        say(partHere, at, said);
                    }
                    if (arg.equals("RAIN") || arg.equals("STORM")) {
                        voice.setRaining(true);
                        rainPart = partHere;
                    }
                    // Round 15: the day's mood colours the lines after it.
                    switch (arg) {
                        case "LONELY", "MISERY", "INJURY", "SPOILED_FOOD" -> voice.setMood(DiaryVoice.Mood.GLUM);
                        case "SKILL_UP", "FAVOURITE_MEAL", "CARED_FOR" -> voice.setMood(DiaryVoice.Mood.BRIGHT);
                        default -> { }
                    }
                    if (arg.equals("FAVOURITE_MEAL") || arg.equals("SKILL_UP")) moment = stronger(moment, DiaryVoice.Moment.GOOD_THING);
                }
                case "EVENT" -> {
                    // Village happenings (daily-life plan round 5): "EVENT kind who names...".
                    String key = "EVENT" + entry.substring(entry.indexOf("\tEVENT\t") + 1);
                    if (key.equals(lastKey)) continue;
                    lastKey = key;
                    String who = part.length > 3 ? part[3] : "-";
                    String name = part.length > 4 ? nameOf(part[4]) : "?";
                    String said = newsWords(arg, who, name, part.length > 5 ? nameOf(part[5]) : "?");
                    if (said != null) {
                        Said news = folded.get(key);
                        if (news != null) {
                            news.again.add(at);
                            continue;
                        }
                        folded.put(key, say(partHere, at, said));
                    }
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
                            moment = stronger(moment, DiaryVoice.Moment.BIRTH);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        case "DEATH" -> {
                            moment = stronger(moment, DiaryVoice.Moment.LOSS);
                            lostName = name;
                            voice.setMood(DiaryVoice.Mood.GLUM);
                        }
                        default -> { }
                    }
                }
                default -> { }
            }
        }
        // Days before the book: the two days kept on the villager.
        long daysAgo = today - day;
        if (parts.isEmpty() && daysAgo <= 1) {
            for (WorkJournal.Line line : oldLines) {
                if (line.daysAgo() != daysAgo) continue;
                String said = WorkReasonText.diary(line.reason(), job, (int) (day * 31 + villagerId * 7L + line.part()));
                if (line.count() > 1) said += " " + Tr.s("screen.dynamicvillages.diary.times", "(x%s)", line.count());
                say(com.alex.test.compat.J21.clamp(line.part(), 0, 3), partName(line.part()), said);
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
            pageTitle = voice.title(moment, storm, rain, lonely, metSomeone, troubleSeen, Math.round(workedTicks / 1000.0));
        }
        if (feel != null) {
            thought = voice.bedtime(moment, feel, lostName, friend);
            thoughtColour = switch (moment) {
                case RAID_WON, BIRTH, BIG_HAUL, GOOD_THING -> COL_GOOD;
                case RAID_LOST, LOSS, STARVING, NO_BED -> COL_WAIT;
                case NONE -> feel.equals("GOOD") ? COL_GOOD : feel.equals("OK") ? COL_INK_SOFT : COL_WAIT;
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
    /** Foods eaten this close together (about an in-game hour), with nothing else written between, are one meal. */
    private static final long MEAL_WINDOW = 1_000L;
    /** Round 13: work done, the haul and heading home this close together (about an in-game hour) are one entry. */
    private static final long WORK_END_WINDOW = 1_000L;
    /** Round 19: a line this soon after a meal may say so ("Fed and ready."). */
    private static final long AFTER_MEAL_WINDOW = 1_500L;

    /** Round 11: one food eaten; it joins the open meal, or starts a new one. */
    private void ate(int part, String at, long ticks, Item food) {
        String name = DiaryVoice.foodName(food);
        Component line = Component.literal(at + "  ").withStyle(s -> s.withColor(VillagerScreen.COL_MUTED))
                .append(Component.literal(food.getDescription().getString()).withStyle(s -> s.withColor(VillagerScreen.COL_TEXT)));
        if (openMeal != null && ticks - mealLast <= MEAL_WINDOW) {
            mealFoods.merge(food, 1, Integer::sum);
            List<String> names = new ArrayList<>();
            for (Item item : mealFoods.keySet()) names.add(DiaryVoice.foodName(item));
            openMeal.text = voice.meal(names, mealFoods.values().iterator().next());
            openMeal.foods.add(line);
            mealLast = ticks;
            return;
        }
        meals++;
        Said meal = say(part, at, voice.ate(name));
        meal.foods.add(line);
        mealFoods.clear();
        mealFoods.put(food, 1);
        mealLast = ticks;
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

    /** A village happening in the villager's words (daily-life round 5), or null for one this version does not know. */
    @Nullable
    private static String newsWords(String code, String who, String name, String name2) {
        boolean self = who.equals("SELF"), fight = who.equals("FIGHT");
        return switch (code) {
            case "DEATH" -> Tr.s("screen.dynamicvillages.diary.news.death", "Sad news: %s died.", name);
            case "BIRTH" -> self ? Tr.s("screen.dynamicvillages.diary.news.birth_self", "We had a baby! Welcome, little one.")
                    : Tr.s("screen.dynamicvillages.diary.news.birth", "%s and %s had a baby!", name, name2);
            case "GREW_UP" -> self ? Tr.s("screen.dynamicvillages.diary.news.grew_up_self", "I grew up today. No more school!")
                    : Tr.s("screen.dynamicvillages.diary.news.grew_up", "%s grew up today.", name);
            case "JOINED" -> self ? Tr.s("screen.dynamicvillages.diary.news.joined_self", "Arrived in the village. A new home!")
                    : Tr.s("screen.dynamicvillages.diary.news.joined", "Met a newcomer: %s.", name);
            case "TAKEN" -> self ? Tr.s("screen.dynamicvillages.diary.news.taken_self", "Kidnappers carried me off!")
                    : Tr.s("screen.dynamicvillages.diary.news.taken", "Kidnappers took %s! I hope they come home.", name);
            case "RAID" -> fight ? Tr.s("screen.dynamicvillages.diary.news.raid_fight", "The raid horn! Grabbed my weapon.")
                    : Tr.s("screen.dynamicvillages.diary.news.raid_hide", "The raid horn! Ran to hide.");
            case "RAID_WON" -> fight ? Tr.s("screen.dynamicvillages.diary.news.won_fight", "We fought off the raiders!")
                    : Tr.s("screen.dynamicvillages.diary.news.won_hide", "The raiders are beaten. Safe again.");
            case "RAID_LOST" -> Tr.s("screen.dynamicvillages.diary.news.lost", "The raiders won. A dark day for the village.");
            case "RAID_LEFT" -> Tr.s("screen.dynamicvillages.diary.news.left", "The raiders left at last.");
            case "BUILDING" -> Tr.s("screen.dynamicvillages.diary.news.building", "%s is ready now.", name);
            case "MERCHANT" -> Tr.s("screen.dynamicvillages.diary.news.merchant", "A merchant came to town.");
            default -> null;
        };
    }

    /** A name saved as component JSON (job words in the reader's language); the raw text if it does not read. */
    private static String nameOf(String json) {
        try {
            // 1.20.1: the Serializer reads the JSON DiaryNews wrote.
            Component name = Component.Serializer.fromJson(json);
            return name == null ? json : name.getString();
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
    private static Item itemOf(String id) {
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

    private static int parseInt(String text) {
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
