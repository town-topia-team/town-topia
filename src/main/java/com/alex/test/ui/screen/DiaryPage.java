package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.HaulRules;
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

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.alex.test.ui.screen.DiaryPaper.*;

/**
 * One day of the villager's diary, on the two pages of the open book ({@link DiaryBookView})
 * (docs/features/village-life/2026-12-04-diary-as-a-book.plan.md),
 * polished by docs/features/village-life/2026-12-04-diary-polish.plan.md: a page runs from waking to bedtime
 * (round 1), with fewer, cleaner lines (2), in the villager's own voice and choices (3, {@link DiaryVoice}), trouble
 * said its own way with a clear ask (4), feelings, friends and a bedtime thought (5), a right page that fits the
 * moment (6) and clear page corners (7). Left page: the day as paragraphs in the order things happened. Right
 * page: today's Right now and Tonight, or That day for an older page; the haul; its last thought.
 */
final class DiaryPage implements DiaryPaper.Spread {

    /** Room kept at the right of the left page for the small item pictures of trouble lines (round 4). */
    static final int ICON_ROOM = 10;
    /** A day's haul of one thing worth a line of its own (round 5). */
    private static final int GOOD_HAUL = 32;
    /** Diary characters round 5: someone proud of its work writes about a smaller haul too. */
    private static final int PROUD_HAUL = 16;
    /** Going to sleep from here on (18:00) is the night, not a nap: the day's meal line comes before it. */
    private static final long NIGHT_SLEEP = 12_000L;
    /** Meals, or people it talked with, listed on hover of one line; the rest as a number (diary polish round 1). */
    private static final int MOST_LISTED = 6;
    /** Different jobs of the day the page names at most (diary characters round 6). */
    private static final int MOST_JOBS_SAID = 2;
    /** Lines about its watch a page of a guard, an archer or a mage has at most. */
    private static final int MOST_WATCH_LINES = 3;
    /** Bigger book round 2: one row of the haul's item pictures; the bedtime thought's most lines. */
    private static final int HAUL_ROW = 18, MAX_THOUGHT_LINES = 5;
    /** Room between the last entry and the line above the day's end, and between that line and the end. */
    private static final int FOOT_GAP = 6, RULE_GAP = 5;
    /** What the story leaves free at the foot of a page (the folded corners), and what the end of the day does. */
    private static final int CORNER_ROOM = 18, END_ROOM = 9;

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
        /** For a trouble: when it began on this page, which one, and what it asks for in its text. */
        long ticks;
        @Nullable WorkReason why;
        @Nullable String ask;

        Said(String text, String at, @Nullable Item icon, List<Component> more) {
            this.text = text;
            this.at = at;
            this.icon = icon;
            this.more = more;
        }

        String words() {
            return tail.isEmpty() ? text : text + " " + tail;
        }

        /** Its words, without the request when that stands on the right page already ({@code now} is what it says there). */
        String words(WorkReason now) {
            String words = words();
            return why == null || why != now || ask == null ? words : words.replace(" " + ask, "");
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

    /** The page's number, and today's when it was read. */
    private final long day, today;
    /** The book was less than a week old. */
    private final boolean firstWeek;
    /** The book's lines it was written from. */
    private final List<String> entries;
    /** What the villager is about now, for the right page of today; new every frame. */
    record Now(WorkReason why, @Nullable Item item, String note, long today) {}
    private Now now = new Now(WorkReason.NONE, null, "", -1);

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
    /** Chats of the day, and whom with (an old line may not say). */
    private int chats;
    private final Set<String> chattedWith = new LinkedHashSet<>();

    /**
     * One entry as it stands on a page (polish round 8), with the heading above it when it is the first of its part of the
     * day. The whole entry answers the mouse.
     */
    private record Entry(String part, boolean head, List<FormattedCharSequence> rows, List<Component> hover, @Nullable Item icon) {
        DiaryLeaves.Chunk chunk() {
            return new DiaryLeaves.Chunk((rows.size() + (head ? 1 : 0)) * LINE, head);
        }
    }

    /** Room between two entries. */
    private static final int ENTRY_GAP = 3;

    /** The day's entries as wrapped rows, and where they stand; made anew when {@link #laidOut} is no longer right. */
    private List<Entry> story = List.of();
    private List<DiaryLeaves.Chunk> chunks = List.of();
    private List<DiaryLeaves.Leaf> leaves = List.of();
    private static final DiaryLeaves LEAVES = new DiaryLeaves(LINE, PART_GAP, ENTRY_GAP);
    /** What the leaves were made for: the pages' size, the height of today's card, the trouble it asks about, and whether its last thought shows. */
    private record Made(int width, int height, int card, WorkReason why, boolean thought) {}
    @Nullable private Made laidOut;

    DiaryPage(Font font, List<WorkJournal.Line> diary, List<WorkJournal.Good> goodDays, Profession job, int villagerId,
              DiaryVoice voice, long day, long today, long bookStart, List<String> entries) {
        this.font = font;
        this.oldLines = diary;
        this.oldGood = goodDays;
        this.job = job;
        this.villagerId = villagerId;
        this.voice = voice;
        this.day = day;
        this.today = today;
        this.firstWeek = bookStart >= 0 && day - bookStart < FIRST_DAYS;
        this.entries = List.copyOf(entries);
        build(this.entries);
    }

    @Override
    public long place() {
        return day;
    }

    /** Whether it was written from exactly these lines. */
    boolean says(List<String> lines) {
        return entries.equals(lines);
    }

    void now(Now now) {
        this.now = now;
    }

    private boolean isToday() {
        return day == now.today();
    }

    /** How many leaves the day has on pages of this size. */
    int leaves(Book book) {
        layOut(book);
        return leaves.size();
    }

    /** The same, as it was drawn last. */
    int leaves() {
        return leaves.size();
    }

    /** Today's card anew (what it is about changes any moment), the leaves only when something they were made for did. */
    private void layOut(Book book) {
        card = isToday() ? card(book) : null;
        Made made = new Made(book.width(), book.height(), card == null ? 0 : card.height(), card == null ? WorkReason.NONE : now.why(), !isUp());
        if (made.equals(laidOut)) return;
        laidOut = made;
        wrapStory(Math.min(book.leftWidth(), book.rightWidth()) - ICON_ROOM, made.why());
        chunks = story.stream().map(Entry::chunk).toList();
        int height = book.bottom() - CORNER_ROOM - book.top(), left = height - LINE - 4, foot = footHeight(book);
        leaves = LEAVES.of(chunks, new DiaryLeaves.Room(left - (hasTitle() ? LINE : 0), left,
                height - (card == null ? 0 : card.height() + PART_GAP), height, card != null, foot == 0 ? 0 : foot + FOOT_GAP - (CORNER_ROOM - END_ROOM)));
    }

    private boolean hasTitle() {
        return pageTitle != null && !pageTitle.isEmpty();
    }

    @Override
    @Nullable
    public List<Component> draw(GuiGraphics graphics, Book book, int leafAt, int mouseX, int mouseY) {
        layOut(book);
        int index = Math.clamp(leafAt, 0, leaves.size() - 1);
        DiaryLeaves.Leaf leaf = leaves.get(index);

        // Left page: which day, its title, the story.
        int lx = book.leftX(), lw = book.leftWidth(), y = book.top();
        String label = dayName(day, now.today());
        if (leaves.size() > 1) label = Tr.s("screen.dynamicvillages.diary.leaf", "%s, %s of %s", label, index + 1, leaves.size());
        centred(graphics, font, label, lx, y, lw, COL_HEAD);
        if (index == 0 && hasTitle()) {
            y += LINE;
            centred(graphics, font, cut(font, pageTitle, lw), lx, y, lw, COL_INK_SOFT);
        }
        y += LINE + 4;
        if (story.isEmpty()) {
            // Round 7: an empty page says so in a friendly way.
            text(graphics, font, isToday() ? Tr.s("screen.dynamicvillages.diary.empty_today", "Nothing written yet today.")
                    : Tr.s("screen.dynamicvillages.diary.empty_day", "The pen stayed dry this day."), lx, y, lw, COL_INK_SOFT, 3);
        }
        if (index > 0) y = headingAgain(graphics, leaf.from(), lx, y);
        List<Component> hover = entries(graphics, leaf.from(), leaf.middle(), lx, y, lw, mouseX, mouseY);

        // Right page: today's card on the first leaf, the story goes on under it, the end of the day last.
        int rx = book.rightX(), rw = book.rightWidth(), ry = book.top();
        if (index == 0 && card != null) {
            draw(graphics, card, rx, ry);
            if (!card.hover().isEmpty() && inside(mouseX, mouseY, rx, ry, rx + rw, ry + card.nowHeight())) hover = card.hover();
            ry += card.height() + PART_GAP;
        }
        boolean runsOn = leaf.to() > leaf.middle();
        if (runsOn && index == 0 && card != null) ry = headingAgain(graphics, leaf.middle(), rx, ry);
        List<Component> over = entries(graphics, leaf.middle(), leaf.to(), rx, ry, rw, mouseX, mouseY);
        if (over != null) hover = over;
        if (!leaf.last()) return hover;
        over = runsOn ? foot(graphics, book, mouseX, mouseY) : end(graphics, book, ry, mouseX, mouseY);
        return over != null ? over : hover;
    }

    /** The part of the day these entries are of, when they begin in the middle of it. Returns the next y. */
    private int headingAgain(GuiGraphics graphics, int from, int x, int y) {
        if (!DiaryLeaves.repeatsHeading(chunks, from)) return y;
        graphics.drawString(font, story.get(from).part(), x, y, COL_HEAD, false);
        return y + LINE;
    }

    /** These entries down a page. Returns the hover words of the one under the mouse, or null. */
    @Nullable
    private List<Component> entries(GuiGraphics graphics, int from, int to, int x, int y, int width, int mouseX, int mouseY) {
        List<Component> hover = null;
        for (int i = from; i < to; i++) {
            Entry entry = story.get(i);
            if (i > from) y += LEAVES.gap(chunks.get(i));
            if (entry.head()) {
                graphics.drawString(font, entry.part(), x, y, COL_HEAD, false);
                y += LINE;
            }
            // Round 8: any row of an entry shows that entry's time and more on hover.
            if (inside(mouseX, mouseY, x, y - 1, x + width, y + entry.rows().size() * LINE - 1)) hover = entry.hover();
            graphics.fill(x + 1, y + 3, x + 3, y + 5, COL_INK_SOFT);
            if (entry.icon() != null) smallItem(graphics, entry.icon(), x + width - 8, y);
            for (FormattedCharSequence row : entry.rows()) {
                graphics.drawString(font, row, x + DOT_ROOM, y, COL_INK, false);
                y += LINE;
            }
        }
        return hover;
    }

    // ---------------------------------------------------------------------
    // The end of the day: what it did, the haul, its last thought
    // ---------------------------------------------------------------------

    /** On a right page without entries, from {@code y} down: under headings, the thought at the bottom. */
    @Nullable
    private List<Component> end(GuiGraphics graphics, Book book, int y, int mouseX, int mouseY) {
        int x = book.rightX(), width = book.rightWidth();
        int bottom = book.bottom() - END_ROOM - thoughtLines(book).size() * LINE;
        String did = isToday() ? "" : String.join(" ", thatDay());
        int forHaul = haul.isEmpty() ? 0 : HEADING + HAUL_ROW;
        // A small book, and a long card: as short as it stands under a story.
        if (y + forHaul + (did.isEmpty() ? 0 : HEADING + LINE + 4) > bottom) return foot(graphics, book, mouseX, mouseY);
        List<Component> hover = null;
        if (!did.isEmpty()) {
            y = heading(graphics, font, Tr.s("screen.dynamicvillages.diary.that_day_head", "That day"), x, y, width);
            y = text(graphics, font, did, x, y, width, COL_INK, Math.max(1, (bottom - forHaul - y) / LINE)) + 4;
        }
        if (!haul.isEmpty()) {
            y = heading(graphics, font, Tr.s("screen.dynamicvillages.diary.haul_head", "The day's haul"), x, y, width);
            // Bigger book round 2: every item that fits, in as many rows as the page has above the thought (was 4).
            hover = haulItems(graphics, x, y, width, Math.max(1, (bottom - y) / HAUL_ROW), mouseX, mouseY);
        }
        thought(graphics, book);
        return hover;
    }

    /** Under the day's last entry: a thin line, what it did in one row, the haul in one row, the thought. */
    @Nullable
    private List<Component> foot(GuiGraphics graphics, Book book, int mouseX, int mouseY) {
        int height = footHeight(book);
        if (height == 0) return null;
        int x = book.rightX(), width = book.rightWidth(), y = book.bottom() - END_ROOM - height;
        List<Component> hover = null;
        graphics.fill(x, y, x + width, y + 1, COL_PAGE_EDGE);
        y += RULE_GAP;
        String did = isToday() ? "" : inOneRow(width);
        if (!did.isEmpty()) {
            graphics.drawString(font, did, x, y, COL_INK_SOFT, false);
            if (inside(mouseX, mouseY, x, y - 1, x + width, y + LINE)) {
                hover = thatDay().stream().map(words -> (Component) Component.literal(words)).toList();
            }
            y += LINE + 2;
        }
        if (!haul.isEmpty()) {
            List<Component> over = haulItems(graphics, x, y, width, 1, mouseX, mouseY);
            if (over != null) hover = over;
        }
        thought(graphics, book);
        return hover;
    }

    /** What {@link #foot} takes, 0 when there is nothing to stand there. */
    private int footHeight(Book book) {
        int height = (isToday() || inOneRow(book.rightWidth()).isEmpty() ? 0 : LINE + 2) + (haul.isEmpty() ? 0 : HAUL_ROW)
                + thoughtLines(book).size() * LINE;
        return height == 0 ? 0 : height + RULE_GAP;
    }

    /** Its last thought, narrow enough to stay clear of the page's folded corner. */
    private List<FormattedCharSequence> thoughtLines(Book book) {
        return thought == null || isUp() ? List.of() : lines(font, thought, book.rightWidth() - 10, MAX_THOUGHT_LINES);
    }

    /**
     * Up again on the page it went to bed on: a guard that slept by day stands its watch now, and has not said goodnight yet
     * (diary polish round 7). A villager that is too far away to be seen may well be asleep.
     */
    private boolean isUp() {
        return isToday() && Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getEntity(villagerId) instanceof NpcEntity npc
                && !npc.workStatus().isBlank() && !npc.workStatus().startsWith("sleep");
    }

    private void thought(GuiGraphics graphics, Book book) {
        List<FormattedCharSequence> lines = thoughtLines(book);
        int y = book.bottom() - END_ROOM - lines.size() * LINE;
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, book.rightX(), y, thoughtColour, false);
            y += LINE;
        }
    }


    /**
     * The day's haul, what there was most of first. What has no room any more is a number in the last place ("+8"), its
     * names on hover (diary polish round 1: it used to be left out without a word). Returns the hover words under the mouse.
     */
    @Nullable
    private List<Component> haulItems(GuiGraphics graphics, int x, int y, int width, int rows, int mouseX, int mouseY) {
        List<Map.Entry<Item, Integer>> items = new ArrayList<>(haul.entrySet());
        items.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
        List<Integer> widths = new ArrayList<>();
        for (Map.Entry<Item, Integer> e : items) widths.add(17 + font.width("x" + e.getValue()) + 4);
        int shown = items.size();
        List<int[]> places = haulPlaces(widths, rows, width);
        while (places == null) {
            shown--;
            List<Integer> fewer = new ArrayList<>(widths.subList(0, shown));
            fewer.add(font.width("+" + (items.size() - shown)) + 4);
            places = haulPlaces(fewer, rows, width);
        }
        List<Component> hover = null;
        for (int i = 0; i < places.size(); i++) {
            int ix = x + places.get(i)[0], iy = y + places.get(i)[1] * HAUL_ROW;
            boolean rest = i == shown;
            int cell = rest ? font.width("+" + (items.size() - shown)) + 4 : widths.get(i);
            boolean over = inside(mouseX, mouseY, ix, iy - 2, ix + cell, iy + 14);
            if (rest) {
                graphics.drawString(font, "+" + (items.size() - shown), ix, iy + 3, COL_INK_SOFT, false);
                if (over) hover = haulNames(items.subList(shown, items.size()));
            } else {
                graphics.renderFakeItem(new ItemStack(items.get(i).getKey()), ix, iy - 2);
                graphics.drawString(font, "x" + items.get(i).getValue(), ix + 17, iy + 3, COL_GOOD, false);
                if (over) hover = haulNames(items.subList(i, i + 1));
            }
        }
        return hover;
    }

    private static List<Component> haulNames(List<Map.Entry<Item, Integer>> items) {
        return listed(items.stream().map(e -> (Component) Component.literal(e.getKey().getDescription().getString() + " x" + e.getValue())).toList());
    }

    /**
     * Where pieces this wide stand, one after the other in rows: {@code {x, row}} for each, or null when they need more
     * than {@code rows}. A single piece always has a place, however narrow the page.
     */
    @Nullable
    static List<int[]> haulPlaces(List<Integer> widths, int rows, int width) {
        List<int[]> places = new ArrayList<>();
        int x = 0, row = 0;
        for (int piece : widths) {
            if (x > 0 && x + piece > width) {
                x = 0;
                row++;
            }
            if (row >= Math.max(1, rows)) return null;
            places.add(new int[] {x, row});
            x += piece;
        }
        return places;
    }

    /** At most {@link #MOST_LISTED} of the hover's lines, then how many more there are. */
    private static List<Component> listed(List<Component> lines) {
        if (lines.size() <= MOST_LISTED) return lines;
        List<Component> out = new ArrayList<>(lines.subList(0, MOST_LISTED));
        out.add(Component.literal(Tr.s("screen.dynamicvillages.diary.and_more", "and %s more", lines.size() - MOST_LISTED))
                .withColor(VillagerScreen.COL_MUTED));
        return out;
    }

    // ---------------------------------------------------------------------
    // Today's card: what it is about now, and its plan for the evening
    // ---------------------------------------------------------------------

    private record Words(FormattedCharSequence line, int x, int y, int colour) {}
    /** Written out before it is drawn: the story under it needs to know how tall it is. Places count from its corner. */
    private record Card(List<Words> words, List<int[]> rules, @Nullable Item item, int itemY, int nowHeight, int height, List<Component> hover) {}
    @Nullable private Card card;

    private void draw(GuiGraphics graphics, Card card, int x, int y) {
        for (int[] rule : card.rules()) graphics.fill(x, y + rule[1], x + rule[0], y + rule[1] + 1, COL_PAGE_EDGE);
        if (card.item() != null) graphics.renderFakeItem(new ItemStack(card.item()), x, y + card.itemY());
        for (Words words : card.words()) graphics.drawString(font, words.line(), x + words.x(), y + words.y(), words.colour(), false);
    }

    /**
     * Round 6: what it is about right now. Trouble: its title, its own words, then the plain step (round 4).
     * A reason with its own news (crops growing, no trees): the title. Otherwise what it is doing. Under it tonight's
     * plan, as long as the page has room for it beside the haul.
     */
    private Card card(Book book) {
        int width = book.rightWidth();
        WorkReason why = now.why();
        List<Words> words = new ArrayList<>();
        List<int[]> rules = new ArrayList<>();
        List<Component> hover = new ArrayList<>();
        int y = head(words, rules, Tr.s("screen.dynamicvillages.diary.right_now_head", "Right now"), 0, width), itemY = y - 1;
        boolean trouble = why != WorkReason.NONE && DiaryVoice.isTrouble(why);
        boolean ownNews = why != WorkReason.NONE && !trouble && !quietReason(why);
        Item item = trouble || ownNews ? now.item() : null;
        if (trouble || ownNews) {
            String title = WorkReasonText.title(why, job);
            int colour = switch (why.tone()) {
                case DOING -> COL_INK;
                case WAITING -> COL_WAIT;
                case STUCK -> COL_STUCK;
            };
            int textX = 0, below = y;
            if (item != null) {
                textX = 18;
                // The step starts under the picture (diary polish round 1: it ran through it); a title of one row stands
                // beside its middle.
                below = y + 17;
                if (font.width(title) <= width - textX) y += 3;
            }
            // Round 13: the title and the plain step only; its own words are on the left page already.
            y = Math.max(below, write(words, title, textX, y, width - textX, colour, 3));
            if (trouble) y = write(words, DiaryVoice.askFor(why, job), 0, y, width, COL_INK_SOFT, 6);
            hover.add(Component.literal(title));
            hover.addAll(WorkReasonText.fix(why, job));
            if (item != null) hover.add(WorkReasonText.needed(item));
        } else {
            String doing = doingNow(), note = now.note();
            if (doing == null && why != WorkReason.NONE) {
                doing = WorkReasonText.title(why, job) + ".";
            } else if (doing == null) {
                int lineEnd = note.indexOf('\n');
                doing = note.isEmpty() ? Tr.s("screen.dynamicvillages.villager.all_well", "All is well")
                        : lineEnd >= 0 ? note.substring(0, lineEnd) : note;
            }
            y = write(words, doing, 0, y, width, COL_INK, 3);
        }
        int nowHeight = y;
        String tonight = feel == null ? tonightWords() : null;
        if (tonight != null) {
            int room = book.height() - (book.top() - book.y()) - END_ROOM - footHeight(book);
            int lines = (room - y - PART_GAP - HEADING - FOOT_GAP) / LINE;
            if (lines > 0) {
                y = head(words, rules, Tr.s("screen.dynamicvillages.diary.tonight_head", "Tonight"), y + PART_GAP, width);
                y = write(words, tonight, 0, y, width, COL_INK, lines);
            }
        }
        return new Card(words, rules, item, itemY, nowHeight, y, hover);
    }

    private int head(List<Words> words, List<int[]> rules, String text, int y, int width) {
        words.add(new Words(Component.literal(text).getVisualOrderText(), 0, y, COL_HEAD));
        rules.add(new int[] {Math.min(width, font.width(text) + 6), y + 9});
        return y + HEADING;
    }

    private int write(List<Words> words, String text, int x, int y, int width, int colour, int maxLines) {
        for (FormattedCharSequence line : lines(font, text, width, maxLines)) {
            words.add(new Words(line, x, y, colour));
            y += LINE;
        }
        return y;
    }

    /** What the villager is doing, from the activity its body shows the client; null when unknown. */
    @Nullable
    private String doingNow() {
        if (Minecraft.getInstance().level == null) return null;
        Entity entity = Minecraft.getInstance().level.getEntity(villagerId);
        if (!(entity instanceof NpcEntity npc)) return null;
        String status = npc.workStatus();
        // Steps with a golem name themselves in words, not by the activity's name.
        if (status.startsWith("wake golem")) return Tr.s("screen.dynamicvillages.diary.now.golem_waking", "Waking a golem.");
        if (status.startsWith("conjure snow")) return Tr.s("screen.dynamicvillages.diary.now.conjuring_snow", "Conjuring snow for a golem.");
        if (status.startsWith("help with golem")) return Tr.s("screen.dynamicvillages.diary.now.golem_helping", "Helping to make a golem.");
        if (status.startsWith("work on golem")) return Tr.s("screen.dynamicvillages.diary.now.golem_work", "Working on a golem.");
        if (status.startsWith("sit with golem")) return Tr.s("screen.dynamicvillages.diary.now.sit_with_golem", "Keeping a hurt golem company.");
        if (status.startsWith("golem game")) return Tr.s("screen.dynamicvillages.diary.now.golem_game", "Playing a game with a golem.");
        if (status.startsWith("watch golem game")) return Tr.s("screen.dynamicvillages.diary.now.golem_game_watch", "Watching the golem game.");
        if (status.startsWith("music for golem game")) return Tr.s("screen.dynamicvillages.diary.now.golem_game_music", "Making music for the golem game.");
        int space = status.indexOf(' ');
        String name = space >= 0 ? status.substring(0, space) : status;
        if (name.startsWith("leisure") || name.equals("wander") || name.equals("admire")) {
            return Tr.s("screen.dynamicvillages.diary.now.free", "Taking it easy.");
        }
        if (name.startsWith("library")) return Tr.s("screen.dynamicvillages.diary.now.library", "At the library.");
        return switch (name) {
            case "sleep" -> Tr.s("screen.dynamicvillages.diary.now.sleep", "Asleep.");
            // An archer's way up a golem and its ride on it are part of the watch.
            case "guard", "archer", "mage", "climb", "ride" -> Tr.s("screen.dynamicvillages.diary.now.on_duty", "On duty.");
            case "drill", "drill_lead", "range_practice", "mage_practice" -> Tr.s("screen.dynamicvillages.diary.now.practising", "Practising.");
            case "mage_study" -> Tr.s("screen.dynamicvillages.diary.now.studying", "Studying magic.");
            case "play" -> Tr.s("screen.dynamicvillages.diary.now.playing", "Playing.");
            case "evening_homework" -> Tr.s("screen.dynamicvillages.diary.now.homework", "Doing homework.");
            case "bard_evening" -> Tr.s("screen.dynamicvillages.diary.now.music", "Making music.");
            case "eat", "fetch_food", "pre_task_hunger" -> Tr.s("screen.dynamicvillages.diary.now.eat", "Having a meal.");
            case "go_home" -> Tr.s("screen.dynamicvillages.diary.now.home", "On the way home.");
            case "evening_home" -> Tr.s("screen.dynamicvillages.diary.now.evening_home", "Relaxing at home.");
            case "evening_tavern" -> Tr.s("screen.dynamicvillages.diary.now.tavern", "At the tavern.");
            case "evening_visit" -> Tr.s("screen.dynamicvillages.diary.now.visit", "Visiting a neighbour.");
            case "campfire" -> Tr.s("screen.dynamicvillages.diary.now.campfire", "By the campfire.");
            case "socialize", "converse" -> Tr.s("screen.dynamicvillages.diary.now.talk", "Having a chat.");
            case "pair_dance" -> Tr.s("screen.dynamicvillages.diary.now.dance", "Dancing.");
            case "shelter" -> Tr.s("screen.dynamicvillages.diary.now.shelter", "Sheltering indoors.");
            case "sick_bed" -> Tr.s("screen.dynamicvillages.diary.now.sick_bed", "In a sick bed.");
            case "flee" -> Tr.s("screen.dynamicvillages.diary.now.flee", "Running for safety!");
            // Nothing to do with its job: a wash, a visit to the Enchanter, reading between two books, in a raider's hands.
            case "", "none", "move", "wash", "morning_wash", "fit", "fit_book", "mend", "mending", "book", "read", "taken!", "rescued", "free" -> null;
            // Any step of its job.
            default -> switch (job) {
                case NONE -> null;
                case CHILD -> name.equals("work") ? Tr.s("screen.dynamicvillages.diary.now.school", "At school.") : null;
                // The top of the screen says at this moment that it is no work: "Gone to eat" (diary polish round 6).
                default -> now.why() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.diary.now.work", "Working.") : null;
            };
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
            case "NIGHT_SHIFT":
                return Tr.s("screen.dynamicvillages.diary.tonight.night_shift", "At work from about %s till dawn.", quarter(shift));
            default:
                break;
        }
        // Without a job there is no work to end.
        boolean free = role.equals("FREE");
        if (early && free) return Tr.s("screen.dynamicvillages.diary.tonight.free_early", "Free all day, then an early night around %s.", bed);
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
            if (free) return Tr.s("screen.dynamicvillages.diary.tonight.free_out", "Free till the evening, then %s. Bed around %s.", place, bed);
            return Tr.s("screen.dynamicvillages.diary.tonight.out", "Work till about %s, then %s. Bed around %s.",
                    quarter(endWork), place, bed);
        }
        if (free) return Tr.s("screen.dynamicvillages.diary.tonight.free", "Free all day, bed around %s.", bed);
        return Tr.s("screen.dynamicvillages.diary.tonight.plain", "Work till about %s, bed around %s.", quarter(endWork), bed);
    }

    /**
     * The job it had when the page began: its first {@code TRADE} line says it ({@link com.alex.test.village.brain.DiaryBook}
     * gives a page without one the earliest it knows). In a book from before those lines: the one it has now.
     */
    private Profession jobAtFirst(List<String> sorted) {
        for (String entry : sorted) {
            String[] part = entry.split("\t");
            if (part.length > 2 && part[1].equals("TRADE")) return Profession.byName(part[2]);
        }
        return job;
    }

    /** Round 6: an older page's day in short: hours worked, meals, who it chatted with. */
    private List<String> thatDay() {
        List<String> out = new ArrayList<>();
        long hours = Math.round(workedTicks / 1000.0);
        if (hours == 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.worked_one", "Worked about an hour."));
        else if (hours > 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.worked", "Worked about %s hours.", DiaryNames.number((int) hours)));
        if (meals == 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.ate_once", "Ate once."));
        else if (meals > 1) out.add(Tr.s("screen.dynamicvillages.diary.that_day.ate", "Ate %s.", DiaryNames.times(meals)));
        List<String> names = new ArrayList<>(chattedWith);
        if (names.size() == 1) {
            out.add(Tr.s("screen.dynamicvillages.diary.that_day.chat1", "Chatted with %s.", names.get(0)));
        } else if (names.size() == 2) {
            out.add(Tr.s("screen.dynamicvillages.diary.that_day.chat2", "Chatted with %s and %s.", names.get(0), names.get(1)));
        } else if (names.size() > 2) {
            out.add(Tr.s("screen.dynamicvillages.diary.that_day.chat3", "Chatted with %s, %s and others.", names.get(0), names.get(1)));
        }
        return out;
    }

    /** The same in one row (diary polish round 6), as much of it as there is room for: the whole is on hover. */
    private String inOneRow(int width) {
        List<String> facts = new ArrayList<>();
        long hours = Math.round(workedTicks / 1000.0);
        if (hours == 1) facts.add(Tr.s("screen.dynamicvillages.diary.row.work_one", "1 hour of work"));
        else if (hours > 1) facts.add(Tr.s("screen.dynamicvillages.diary.row.work", "%s hours of work", hours));
        if (meals == 1) facts.add(Tr.s("screen.dynamicvillages.diary.row.meal", "1 meal"));
        else if (meals > 1) facts.add(Tr.s("screen.dynamicvillages.diary.row.meals", "%s meals", meals));
        if (chats == 1) facts.add(Tr.s("screen.dynamicvillages.diary.row.chat", "1 chat"));
        else if (chats > 1) facts.add(Tr.s("screen.dynamicvillages.diary.row.chats", "%s chats", chats));
        String row = "";
        for (String fact : facts) {
            String longer = row.isEmpty() ? fact : Tr.s("screen.dynamicvillages.diary.row.and", "%s, %s", row, fact);
            if (font.width(longer) > width) break;
            row = longer;
        }
        return row;
    }

    /** An item picture at half size (8x8), for trouble lines on the left page. */
    static void smallItem(GuiGraphics graphics, Item item, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(0.5f, 0.5f, 1f);
        graphics.renderFakeItem(new ItemStack(item), 0, 0);
        graphics.pose().popPose();
    }

    /**
     * Polish round 8: every entry wrapped on its own, its other rows under its text. {@code asked}: the trouble whose
     * request stands on the right page; its entry leaves it out (diary polish round 6).
     */
    private void wrapStory(int width, WorkReason asked) {
        List<Entry> out = new ArrayList<>();
        for (int p = 0; p < parts.size(); p++) {
            List<Said> sentences = parts.get(p);
            for (int s = 0; s < sentences.size(); s++) {
                Said said = sentences.get(s);
                // Only what the page does not say: when, what it ate, the way out (diary polish round 1).
                List<Component> hover = new ArrayList<>();
                if (said.foods.isEmpty()) hover.add(Component.literal(said.at).withColor(VillagerScreen.COL_MUTED));
                else hover.addAll(listed(said.foods));
                if (!said.again.isEmpty()) {
                    // Rounds 11-12: the times it came back, folded into this entry.
                    List<String> times = said.again.size() > 8 ? said.again.subList(0, 8) : said.again;
                    String list = String.join(", ", times) + (said.again.size() > 8 ? ", ..." : "");
                    hover.add(Component.literal(Tr.s("screen.dynamicvillages.diary.again_at", "Again at %s", list))
                            .withColor(VillagerScreen.COL_MUTED));
                }
                hover.addAll(said.more);
                out.add(new Entry(partName(partIds.get(p)), s == 0, font.split(Component.literal(said.words(asked)), width - DOT_ROOM),
                        hover, said.icon));
            }
        }
        story = out;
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
        chats = 0;
        chattedWith.clear();
        voice.newPage(day);
        openMeal = null;
        mealLast = Long.MIN_VALUE / 2;
        mealFoods.clear();
        forEvening.clear();
        // Round 12: entries a repeat folds into (its time goes on the entry's hover).
        Map<String, Said> folded = new java.util.HashMap<>();
        String lastKey = null;
        String lastDo = null;
        long workSince = Long.MIN_VALUE;
        DiaryVoice.Moment moment = DiaryVoice.Moment.NONE;
        String lostName = "";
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
        boolean storm = false, rain = false, lonely = false, metSomeone = false, troubleSeen = false, secondSaid = false;
        int rainPart = Integer.MIN_VALUE;
        String friend = null;
        // Round 13: a day played twice (closed without saving) writes the same lines twice: show them once. Not the
        // haul: two equal stacks put away in one go are two equal lines, and both count.
        List<String> sorted = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (String entry : entries) if (entry.contains("\tBANK\t") || seen.add(entry)) sorted.add(entry);
        sorted.sort(java.util.Comparator.comparingLong(DiaryPage::ticksOf));
        withoutRestBeforeWatch(sorted);
        withoutWakingBeforeRest(sorted);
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
        // Without what was only handed back (HaulRules), and up to which of them: the one line about it stands at the last.
        Map<Item, Integer> dayHaul = new LinkedHashMap<>();
        Map<Item, Integer> lastBank = new java.util.HashMap<>();
        // In which of its jobs it finished some work on this page (diary polish round 4).
        Set<Profession> workDone = java.util.EnumSet.noneOf(Profession.class);
        Profession jobThen = jobAtFirst(sorted);
        boolean misery = false;
        String dayFeel = null, notThere = null, instead = null;
        long lastChoice = Long.MAX_VALUE;
        int lastChoiceIndex = -1;
        // When each trouble was last written (honest diary round 2).
        Map<String, Long> lastWhy = new java.util.HashMap<>();
        List<Long> badAt = new ArrayList<>(), tastedAt = new ArrayList<>(), lowAt = new ArrayList<>();
        // Something that is no day like any other (after the review): no jokes at bedtime.
        boolean bigDay = false;
        for (int index = 0; index < sorted.size(); index++) {
            String entry = sorted.get(index);
            String[] part = entry.split("\t");
            if (part.length < 3) continue;
            long ticks = ticksOf(entry);
            switch (part[1]) {
                case "WHY" -> {
                    lastWhy.put(part[2], ticks);
                    if (part[2].equals("UNHAPPY")) lowAt.add(ticks);
                }
                case "EVENT" -> bigDay |= part[2].startsWith("RAID") || part[2].equals("FREED") || part[2].equals("CAUGHT");
                case "MOMENT" -> bigDay |= part[2].equals("SAVED");
                case "PLAYER" -> bigDay |= part[2].equals("FREED");
                case "DO" -> bigDay |= part[2].equals("SICK_BED");
                case "TRADE" -> jobThen = Profession.byName(part[2]);
                case "JOB" -> workDone.add(jobThen);
                case "BANK" -> {
                    Item item = itemOf(part[2]);
                    int count = part.length > 3 ? parseInt(part[3]) : 0;
                    if (item == null || count <= 0 || !HaulRules.counts(jobThen.name(), part[2])) continue;
                    if (dayHaul.merge(item, count, Integer::sum) >= GOOD_HAUL) workDone.add(jobThen);
                    lastBank.put(item, index);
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
                    if (part[2].equals("WORK_DONE")) workDone.add(jobThen);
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
            if (entry.contains("\tPAST\t")) past = entry.split("\t");
            if (entry.contains("\tJOB\t")) jobAt = ticksOf(entry);
        }
        // From the page as it is in the book: a waking that is left out still says where it lay.
        for (String entry : entries) if (entry.contains("\tDO\tWAKE\tOUTSIDE")) homeless = bedlessBefore = true;
        // It lay down in a bed after all: no bed until then.
        int bedFrom = DiaryEnd.bedFrom(sorted);
        // Honest diary round 4: whom the kidnappers still have at the end of the page; when it sat with a golem; stories told.
        List<String> held = DiaryEnd.held(sorted, DiaryPage::nameOf);
        if (!held.isEmpty()) sadDay = true;
        List<Long> golemAt = new ArrayList<>();
        Set<String> storyFor = new java.util.HashSet<>();
        for (String entry : sorted) {
            if ((entry + "\t").contains("\tMOMENT\tGOLEM\t")) golemAt.add(ticksOf(entry));
            if (entry.contains("\tMOMENT\tSTORY\t") && entry.split("\t").length > 3) storyFor.add(entry.split("\t")[3]);
        }
        // Somebody close died, or was carried off, a week ago: no joke on that page.
        boolean grief = isPast(past, "GRIEF") || isPast(past, "GONE"), griefSaid = false;
        String lostEntry = "", caughtName = "", backName = "";
        int lostRank = Integer.MAX_VALUE, caughtRank = Integer.MAX_VALUE, backRank = Integer.MAX_VALUE;
        // Diary polish round 3: the days after somebody close was lost, and while the kidnappers still have one ("PAST LOST /
        // AWAY / HELD name days who"). Who is held is with them until the page says otherwise.
        boolean heldBefore = isPast(past, "HELD") && past.length > 5, missing = heldBefore || (isPast(past, "LOST") || isPast(past, "AWAY")) && past.length > 5;
        // "HELD .. LOST": somebody else close is gone as well, so the mourning goes on when this one comes home.
        boolean mourning = missing && (!heldBefore || past.length > 6 && past[6].equals("LOST")), missingSaid = !missing;
        // Somebody close whom the kidnappers have at the line being written.
        Set<String> heldNow = new java.util.HashSet<>();
        if (missing) sadDay = true;
        if (heldBefore) {
            String name = nameOf(past[3]);
            heldNow.add(name);
            if (!DiaryEnd.isOver(sorted, name, DiaryPage::nameOf)) {
                moment = DiaryVoice.Moment.CAUGHT;
                caughtName = called(name, past[5]);
                caughtRank = DiaryVoice.closeRank(past[5]);
            } else if (held.isEmpty() && !mourning && !lossToday(sorted)) {
                // It ended today, and well: the rest of the page may be glad about it.
                sadDay = false;
            }
        }
        Said lostSaid = null;
        int lostPart = -1;
        // Honest diary round 3: what players did, at most two of it; and when one of them hurt it.
        Set<Integer> byPlayer = DiaryPlayerLines.shown(sorted, DiaryPage::mends);
        List<Long> hurtAt = new ArrayList<>();
        for (int index : byPlayer) if (sorted.get(index).contains("\tPLAYER\tHIT\t")) hurtAt.add(ticksOf(sorted.get(index)));
        // Every line is told by the job it had at that moment (diary polish round 2).
        Profession jobNow = jobAtFirst(sorted);
        voice.as(jobNow);
        // Its token taken out and put back is no new job; and its first one ever is no change.
        Profession jobAtEnd = jobThen;
        boolean jobIsNew = jobAtEnd != jobNow;
        voice.firstJob(jobNow == Profession.NONE || jobNow == Profession.CHILD);
        if (jobNow == Profession.NONE && workedAtFirst(sorted)) voice.hadWork();
        // In which of its jobs it has done something by the line being written.
        Set<Profession> begun = java.util.EnumSet.noneOf(Profession.class);
        int watchLines = 0;
        Said lastWatch = null;
        voice.setDay(sadDay, hungryDay, homeless, !bedlessBefore, misery, dayFeel);
        voice.quiet(missing);
        voice.bigDay(bigDay);
        // When a Cleric got it back on its feet: that it was looked after then needs no line of its own.
        List<Long> savedAt = new ArrayList<>();
        // The line that names them stands after its waking; without one, first on the page.
        boolean wakes = false;
        for (String entry : sorted) {
            if (entry.contains("\tMOMENT\tSAVED\t")) savedAt.add(ticksOf(entry));
            if (entry.contains("\tDO\tWAKE")) wakes = true;
        }
        // It means to spend the evening at the library, and is not known to be there (yet).
        boolean notAtLibrary = lastChoiceIndex >= 0 && sorted.get(lastChoiceIndex).contains("\tCHOSE\tLIBRARY")
                && DiaryEvening.of(sorted, lastChoiceIndex) != DiaryEvening.State.THERE;
        DiaryCharacter character = voice.character();
        DayMeals dayMeals = DayMeals.of(sorted);
        // Everyone writes about its meals once a day; the Foodie about its favourite as well, where it had it (diary polish round 7).
        boolean mealsOnce = dayMeals.sittings >= 2;
        int favouriteLine = mealsOnce && character == DiaryCharacter.FOODIE ? dayMeals.favouriteLine() : -1;
        int goodHaul = character == DiaryCharacter.PROUD ? PROUD_HAUL : GOOD_HAUL;
        // What it put away a good amount of, the most first, and the last time it did: there the day's haul gets its one line.
        List<Item> goodItems = new ArrayList<>(dayHaul.keySet());
        goodItems.removeIf(item -> dayHaul.get(item) < goodHaul);
        goodItems.sort(java.util.Comparator.comparingInt((Item item) -> -dayHaul.get(item)));
        Item bestEver = isPast(past, "BEST") && past.length > 3 ? itemOf(past[3]) : null;
        // The best of its life is always one of those named.
        if (bestEver != null && goodItems.remove(bestEver)) goodItems.add(0, bestEver);
        int haulLine = goodItems.stream().mapToInt(lastBank::get).max().orElse(-1);
        Said jobEntry = null;
        int jobsSaid = 0;
        // Who works late tells it on the way to bed.
        boolean jobAtBedtime = sorted.contains(jobAt + "\tDO\tSLEEP");
        // The page says what was done: that one job was finished along the way needs no line (diary polish round 7).
        boolean workTold = haulLine >= 0, dishTold = false;
        Item dish = null;
        int dishes = 0;
        for (String entry : sorted) {
            String[] part = entry.split("\t");
            workTold |= part.length > 3 && part[1].equals("JOB") && ticksOf(entry) == jobAt
                    && DiaryVoice.tells(part[2], parseInt(part[3]), part.length > 4 ? itemOf(part[4]) : null);
            // "64 loaves of bread today" and "68 loaves in storage" are the same loaves, and some brought back.
            if (part.length > 4 && part[1].equals("JOB") && part[2].equals("DISH") && ticksOf(entry) == jobAt
                    && DiaryVoice.tells(part[2], parseInt(part[3]), itemOf(part[4]))) {
                dishTold = true;
                dish = itemOf(part[4]);
                dishes = parseInt(part[3]);
            }
        }
        // The dish then stands for the whole haul, on the page and in the title.
        boolean dishForHaul = dishTold && (bestEver == null || bestEver == dish);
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
            // Its plan for the evening stands under Evening, however early it made it: so does what comes after it.
            boolean planned = choseEntry != null && partOf(choseAt) == WorkJournal.AFTERNOON;
            int partHere = planned && partOf(ticks) == WorkJournal.AFTERNOON ? WorkJournal.EVENING : partOf(ticks);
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
            voice.facts(ticks, meals, most == null ? null : DiaryNames.counted(most), mostCount,
                    meals > 0 && ticks > mealLast && ticks - mealLast <= AFTER_MEAL_WINDOW);
            // Once it has chosen its evening there is no work to go back to.
            voice.atWork(workSince != Long.MIN_VALUE && choseEntry == null);
            if (!missingSaid && !wakes && !kind.equals("PAST") && !kind.equals("TRADE")) {
                missingSaid = true;
                say(partHere, at, voice.missing(past[2], called(nameOf(past[3]), past[5]), past[5]));
            }
            if (kind.equals("BANK") || kind.equals("JOB") || kind.equals("FELT") && arg.equals("WORK_DONE")) begun.add(jobNow);
            switch (kind) {
                case "TRADE" -> {
                    Profession next = Profession.byName(arg);
                    if (next == jobNow) continue;
                    jobNow = next;
                    voice.as(next);
                    if (jobIsNew && next == jobAtEnd && next != Profession.NONE && next != Profession.CHILD) moment = stronger(moment, DiaryVoice.Moment.NEW_JOB);
                    // Its work now is other work, and so is what holds it up there: lines of their own.
                    if ("WORK".equals(lastDo)) lastDo = null;
                    lastKey = null;
                    folded.keySet().removeIf(key -> key.startsWith("DO") && key.endsWith("WORK") || key.startsWith("WHY") && isAboutJob(key.substring(3)));
                }
                case "BANK" -> {
                    Item item = itemOf(arg);
                    int count = part.length > 3 ? parseInt(part[3]) : 0;
                    if (item == null || count <= 0 || !HaulRules.counts(jobNow.name(), arg)) continue;
                    haul.merge(item, count, Integer::sum);
                    // Round 5: a good haul gets a line, once: when the last of the day's is put away, so that it names all of
                    // it. Diary polish round 4: one line for all of them, not one for each thing.
                    if (index == haulLine && dishForHaul) {
                        if (goodItems.stream().anyMatch(good -> dayHaul.get(good) >= GOOD_HAUL)) moment = stronger(moment, DiaryVoice.Moment.BIG_HAUL);
                        voice.setMood(DiaryVoice.Mood.BRIGHT);
                    } else if (index == haulLine) {
                        Item first = goodItems.get(0), second = goodItems.size() > 1 ? goodItems.get(1) : null;
                        String line = second == null ? voice.haul(DiaryNames.counted(first), dayHaul.get(first))
                                : voice.haul(DiaryNames.counted(first), dayHaul.get(first), DiaryNames.counted(second), dayHaul.get(second), dayHaul.size() > 2);
                        if (first == bestEver) line += " " + voice.past("BEST", DiaryNames.some(first), "");
                        if (workEndNear) {
                            workEnd.join(line);
                        } else {
                            workEnd = say(partHere, at, line);
                            workEndSaidDone = false;
                        }
                        workEndAt = ticks;
                        if (goodItems.stream().anyMatch(good -> dayHaul.get(good) >= GOOD_HAUL)) moment = stronger(moment, DiaryVoice.Moment.BIG_HAUL);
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
                            // Never "all day" on a day with finished work.
                            before.text += " " + voice.keptTrying(!workDone.contains(jobNow) && lastWhy.getOrDefault(arg, ticks) - before.ticks >= HALF_A_WORKDAY);
                        }
                        continue;
                    }
                    // Before 12-28 any moment of a trouble made it one more day: those lines say nothing about days in a row.
                    int streak = part.length > 4 ? Math.max(1, parseInt(part[3])) : 1;
                    // Dug out, and growing back on the same page: a bigger mine is not what it needs.
                    boolean growingBack = reason == WorkReason.MINE_DUG_OUT && lastWhy.containsKey("MINE_REGROWING")
                            || reason == WorkReason.DIG_SITE_DUG_OUT && lastWhy.containsKey("DIG_SITE_REFILLING");
                    int askDay = part.length > 3 ? Math.max(1, parseInt(part[3])) : 1;
                    String trouble = voice.trouble(reason, streak, askDay, workDone.contains(jobNow), growingBack);
                    boolean over = DiaryEnd.of(sorted, arg) >= 0;
                    if (trouble != null) {
                        // Round 4: its own words and a clear ask; the picture and the whole fix on hover.
                        List<Component> more = new ArrayList<>(WorkReasonText.fix(reason, jobNow));
                        Said said = say(partHere, at, trouble, reason.icon(), more);
                        said.ticks = ticks;
                        said.why = reason;
                        said.ask = DiaryVoice.askFor(reason, jobNow);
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
                        String wait = voice.waiting(reason, workDone.contains(jobNow) && begun.contains(jobNow));
                        Said said = say(partHere, at, wait != null ? wait
                                : WorkReasonText.diary(reason, jobNow, voice.turn(0, 9_240L)));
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
                    if (reason == WorkReason.NO_BED) moment = stronger(moment, DiaryVoice.Moment.GOOD_THING);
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
                    if (arg.equals("SICK_BED")) moment = stronger(moment, DiaryVoice.Moment.HURT);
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
                    // A watch goes on by day and by night, with meals and drill in between: a few lines say it.
                    boolean watch = arg.equals("WORK") && jobNow.isDefender();
                    if (watch && lastWatch != null && watchLines >= MOST_WATCH_LINES) {
                        lastWatch.again.add(at);
                        continue;
                    }
                    Said line = say(partHere, at, voice.life(arg, detail));
                    folded.put(foldKey, line);
                    if (watch) {
                        watchLines++;
                        lastWatch = line;
                    }
                    if (arg.equals("WAKE") && wakeEntry == null) {
                        wakeEntry = line;
                        noSleep = detail.equals("NONE");
                        // Diary characters round 7: a week since the raid, or a round number of pages.
                        if (!missingSaid) say(partHere, at, voice.missing(past[2], called(nameOf(past[3]), past[5]), past[5]));
                        missingSaid = true;
                        if (isPast(past, "RAID")) say(partHere, at, voice.past("RAID", "", ""));
                        if (isPast(past, "PAGE")) say(partHere, at, voice.past("PAGE", past[3], ""));
                        String week = isPast(past, "WEEK") && !sadDay ? voice.week(past) : null;
                        if (week != null) say(partHere, at, week);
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
                        choseEntry = sayOfEvening(partHere, at, chosen);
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
                    // Its best day of just this dish: said here, for the line about storage makes way for this one.
                    if (arg.equals("DISH") && dish != null && dish == bestEver) did += " " + voice.past("BEST", DiaryNames.some(dish), "");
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
                        // On a day of mourning it only notes that it ate, and what had gone off.
                        if (index == favouriteLine && !voice.isQuiet()) {
                            say(partHere, at, voice.ate(DiaryNames.some(food), true, false) + " " + voice.felt("FAVOURITE_MEAL")).foods.add(mealLine(at, food));
                            continue;
                        }
                        if (index != dayMeals.lineIndex) continue;
                        List<String> names = new ArrayList<>();
                        for (Item item : dayMeals.foods) names.add(DiaryNames.some(item));
                        List<String> feelings = new ArrayList<>();
                        if (dayMeals.spoiled != null) feelings.add(voice.mealSpoiled(DiaryNames.some(dayMeals.spoiled)));
                        if (voice.isQuiet()) {
                            // Nothing more about the taste.
                        } else if (dayMeals.favourite != null && favouriteLine < 0) feelings.add(dayMeals.foods.size() == 1 ? voice.mealFavouriteOnly()
                                : voice.mealFavourite(DiaryNames.some(dayMeals.favourite)));
                        if (foodAgain && !voice.isQuiet()) feelings.add(voice.past("FOOD", names.get(0), DiaryNames.number(parseInt(past[4]))));
                        else if (feelings.isEmpty() && dayMeals.boring && !voice.isQuiet()) {
                            // "Cookies, steaks and bread. The same food again" would not fit: which of them.
                            feelings.add(dayMeals.foods.size() > 1 && dayMeals.bored != null ? voice.mealBoring(DiaryNames.some(dayMeals.bored)) : voice.felt("BORING_FOOD"));
                            if (dayMeals.wish != null && !dayMeals.foods.contains(dayMeals.wish)) feelings.add(voice.wish(DiaryNames.some(dayMeals.wish)));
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
                    chats++;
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
                    } else if (flag.equals("SECOND") && !secondSaid) {
                        // The second talk ever with somebody (diary polish round 7): one a page.
                        secondSaid = true;
                        folded.put(key, say(partHere, at, voice.talked(arg, flag)));
                    } else if (character == DiaryCharacter.GOSSIP) {
                        // Diary characters round 5: someone who loves news writes about every chat.
                        folded.put(key, say(partHere, at, voice.talked(arg, "-")));
                    } else {
                        // Round 13: other chats in one part of the day are one entry too.
                        if (chatEntry != null && chatPart == partHere) {
                            chatNames.add(arg);
                            chatEntry.text = voice.chatted(chatNames);
                        } else {
                            chatNames.clear();
                            chatNames.add(arg);
                            chatEntry = say(partHere, at, voice.talked(arg, "-"));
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
                    if (arg.equals("CARED_FOR") && hurtBefore(savedAt, ticks)) continue;
                    if (arg.equals("WORK_DONE") && workTold) continue;
                    // Its low mood is told in the same breath, with what would help.
                    if (arg.equals("MISERY") && closeTo(lowAt, ticks)) {
                        voice.setMood(DiaryVoice.Mood.GLUM);
                        continue;
                    }
                    if (arg.equals("INJURY")) moment = stronger(moment, DiaryVoice.Moment.HURT);
                    boolean aboutMeal = mealFeeling(arg);
                    // The same meal can be a good one and the same old one: then it is the same old one.
                    if (arg.equals("GOOD_MEAL") && closeTo(badAt, ticks)) continue;
                    // Diary characters round 5: the day's meal line tells it; the same feeling twice is one entry.
                    Said feltBefore = folded.get("FELT" + arg);
                    boolean tasteless = aboutMeal && voice.isQuiet() && !arg.equals("SPOILED_FOOD");
                    String said = aboutMeal && mealsOnce || tasteless || feltBefore != null ? ""
                            : arg.equals("CROWDED") ? voice.crowded(part.length > 3 ? part[3] : null) : voice.felt(arg);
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
                    switch (arg) {
                        case "FREED" -> moment = stronger(moment, DiaryVoice.Moment.FREE);
                        case "HIT" -> moment = stronger(moment, DiaryVoice.Moment.HURT);
                        case "HIRED" -> {
                            // Not for one who has no job any more at the page's end.
                            if (jobIsNew && jobAtEnd != Profession.NONE && jobAtEnd != Profession.CHILD) moment = stronger(moment, DiaryVoice.Moment.NEW_JOB);
                        }
                        case "BED", "GIFT", "BLOCKS" -> moment = stronger(moment, DiaryVoice.Moment.GOOD_THING);
                        default -> { }
                    }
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
                    if (arg.equals("MOURN") && name == null) voice.costlyWin();
                    if (arg.equals("SAVED")) {
                        voice.setMood(DiaryVoice.Mood.BRIGHT);
                        moment = stronger(moment, DiaryVoice.Moment.SAVED);
                    }
                    String said = voice.moment(arg, name, part.length > 4 ? parseInt(part[4]) : 0);
                    // "That was close." stands there already, from the fright before it.
                    for (int card = 1; card < 3 && arg.equals("SAVED") && said != null && repeats(said); card++) said = voice.moment(arg, name, 0);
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
                    if (moved) moment = stronger(moment, DiaryVoice.Moment.MOVED);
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
                    // In a title and at night nobody is "Miner Quinn Appleby".
                    String shortName = part.length > 4 ? called(nameWithoutJob(part[4]), who) : "?";
                    Said news = folded.get(key);
                    if (news != null) {
                        news.again.add(at);
                        continue;
                    }
                    String said = voice.news(arg, who, called(name, who), part.length > 5 ? nameOf(part[5]) : "?", part.length > 6 ? nameOf(part[6]) : null);
                    Said newsSaid = said == null ? null : say(partHere, at, said);
                    if (newsSaid != null) folded.put(key, newsSaid);
                    int rank = DiaryVoice.closeRank(who);
                    boolean close = rank < DiaryVoice.NOBODY_CLOSE;
                    switch (arg) {
                        case "RAID_WON" -> {
                            moment = stronger(moment, DiaryVoice.Moment.RAID_WON);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        case "RAID_LOST" -> {
                            moment = stronger(moment, DiaryVoice.Moment.RAID_LOST);
                            voice.setMood(DiaryVoice.Mood.GLUM);
                        }
                        case "RAID", "RAID_LEFT" -> moment = stronger(moment, DiaryVoice.Moment.RAID);
                        case "JOINED" -> {
                            if (who.equals("SELF")) moment = stronger(moment, DiaryVoice.Moment.CAME);
                        }
                        case "GREW_UP" -> {
                            if (who.equals("SELF")) moment = stronger(moment, DiaryVoice.Moment.GREW);
                            else if (who.equals("CHILD")) moment = stronger(moment, DiaryVoice.Moment.CHILD_GREW);
                        }
                        case "BIRTH" -> {
                            moment = stronger(moment, who.equals("BABY") ? DiaryVoice.Moment.BORN
                                    : who.equals("SELF") ? DiaryVoice.Moment.PARENT : DiaryVoice.Moment.BIRTH);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        case "DEATH", "TAKEN" -> {
                            voice.setMood(DiaryVoice.Mood.GLUM);
                            if (who.equals("SELF")) continue;
                            moment = stronger(moment, DiaryVoice.Moment.LOSS);
                            // Somebody close is whom it thinks of at night: the closest, and the last of equals.
                            if (rank <= lostRank && (close || lostName.isEmpty())) {
                                lostName = shortName;
                                lostRank = rank;
                            }
                            if (close) {
                                mourning = true;
                                voice.quiet(true);
                            }
                            lostEntry = name;
                            lostSaid = newsSaid;
                            lostPart = partHere;
                        }
                        case "CAUGHT" -> {
                            voice.setMood(DiaryVoice.Mood.GLUM);
                            if (close) {
                                heldNow.add(name);
                                voice.quiet(true);
                            }
                            if (!held.contains(name)) continue;
                            moment = stronger(moment, DiaryVoice.Moment.CAUGHT);
                            if (rank <= caughtRank) {
                                caughtName = shortName;
                                caughtRank = rank;
                            }
                        }
                        case "FREED" -> {
                            if (who.equals("SELF")) moment = stronger(moment, DiaryVoice.Moment.FREE);
                            if (close) moment = stronger(moment, DiaryVoice.Moment.BACK);
                            if (close && rank < backRank) {
                                backName = shortName;
                                backRank = rank;
                            }
                            heldNow.removeIf(other -> DiaryEnd.same(other, name));
                            if (!mourning && heldNow.isEmpty()) voice.quiet(false);
                            voice.setMood(DiaryVoice.Mood.BRIGHT);
                        }
                        default -> { }
                    }
                }
                default -> { }
            }
        }
        evening();
        // Days before the book: the two days kept on the villager. Not when the book knows the day: that list has
        // every trouble at once, however short it was.
        long daysAgo = today - day;
        // Which job it has is no line of its day.
        boolean unknownDay = entries.stream().allMatch(entry -> entry.contains("\tTRADE\t"));
        if (parts.isEmpty() && unknownDay && daysAgo <= 1) {
            for (WorkJournal.Line line : oldLines) {
                if (line.daysAgo() != daysAgo) continue;
                String said = WorkReasonText.diary(line.reason(), job, voice.turn(line.part(), 9_240L));
                if (line.count() > 1) said += " " + Tr.s("screen.dynamicvillages.diary.times", "(x%s)", line.count());
                say(Math.clamp(line.part(), 0, 3), partName(line.part()), said);
            }
        }
        // Nor its haul: those notes count by the clock, so before 6:00 they are still about the page before.
        if (haul.isEmpty() && unknownDay && daysAgo <= 1) {
            for (WorkJournal.Good good : oldGood) {
                if (good.daysAgo() == daysAgo && HaulRules.counts(job.name(), BuiltInRegistries.ITEM.getKey(good.item()).toString())) {
                    haul.merge(good.item(), good.count(), Integer::sum);
                }
            }
        }
        // Round 5: its last thought at bedtime, from the day's strongest moment.
        // Round 15: a short title for the page from the day's strongest moment.
        if (!parts.isEmpty()) {
            // A Cook's page names what it cooked most of; the title is not about another food then, nor about two loaves.
            Item mostOf = dishForHaul ? dishes >= GOOD_HAUL ? dish : null
                    : haul.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            // It felt lonely for a while; a page that tells of a chat is no lonely one.
            // Hours at work without anything to show for it may have been hours of waiting. A watch and a school day show nothing.
            boolean worked = !workDone.isEmpty() || !dayHaul.isEmpty() || jobNow.isDefender() || jobNow == Profession.CHILD;
            DiaryVoice.About about = new DiaryVoice.About(lostName.isEmpty() ? null : lostName, caughtName, backName, firstMet.size() == 1 ? firstMet.iterator().next() : null,
                            mostOf == null ? null : DiaryNames.some(mostOf),
                            lastChoiceIndex >= 0 && DiaryEvening.of(sorted, lastChoiceIndex) == DiaryEvening.State.THERE ? sorted.get(lastChoiceIndex).split("\t")[2] : null,
                            firstWeek, feel != null || day < today, parts.stream().mapToInt(List::size).sum() <= BRIEF);
            // A second and a third card when the page says just that already: "A busy day" over "A busy day. A good one."
            for (int card = 0; card < 3 && (card == 0 || pageTitle != null && isSaid(pageTitle)); card++) {
                pageTitle = voice.title(moment, storm, rain, lonely && chattedWith.isEmpty() && !folded.containsKey("TALKED"), metSomeone, troubleSeen,
                        worked ? Math.round(workedTicks / 1000.0) : 0L, about);
            }
        }
        if (feel != null) {
            // Like the title: not what the page or its title says already.
            for (int card = 0; card < 3 && (card == 0 || repeats(thought)); card++) {
                thought = voice.bedtime(moment, feel, moment == DiaryVoice.Moment.CAUGHT ? caughtName : moment == DiaryVoice.Moment.BACK ? backName : lostName,
                        friend, troubleSeen);
            }
            // Diary characters round 8: now and then a longer entry, only on a finished page without trouble.
            // Nor on one that ends low; who grumbles anyway may go on.
            if (!troubleSeen && !griefSaid && !parts.isEmpty() && moment.isEveryday()
                    && (character == DiaryCharacter.GRUMBLER || !DiaryVoice.isLow(feel))) special(character, noSleep ? null : wakeEntry, sleepEntry);
            if (moment == DiaryVoice.Moment.BIG_HAUL && DiaryVoice.isLow(feel)) moment = DiaryVoice.Moment.NONE;
            thoughtColour = voice.isQuiet() && !moment.onQuietDay() && !feel.equals("HUNGRY") ? COL_INK_SOFT : switch (moment) {
                case RAID_WON, BIRTH, BIG_HAUL, FREE, BACK, SAVED -> COL_GOOD;
                case RAID_LOST, LOSS, CAUGHT, STARVING, NO_BED, RAID, HURT -> COL_WAIT;
                case GOOD_THING, NONE, PARENT, BORN, CAME, GREW, CHILD_GREW, MOVED, NEW_JOB -> feel.equals("GOOD") ? COL_GOOD : feel.equals("OK") ? COL_INK_SOFT : COL_WAIT;
            };
        }
    }

    /** The stronger of two moments for the bedtime thought: the one listed first in {@link DiaryVoice.Moment}. */
    private static DiaryVoice.Moment stronger(DiaryVoice.Moment now, DiaryVoice.Moment next) {
        if (now == DiaryVoice.Moment.NONE) return next;
        if (next == DiaryVoice.Moment.NONE) return now;
        return next.ordinal() < now.ordinal() ? next : now;
    }

    /** Whether a sentence of this stands on the page already, or is its title. */
    private boolean repeats(String text) {
        for (String sentence : text.split("(?<=[.!?]) ")) {
            String bare = sentence.replaceAll("[.!?]+$", "");
            if (bare.length() >= SENTENCE_LENGTH && (isSaid(bare) || bare.equalsIgnoreCase(pageTitle))) return true;
        }
        return false;
    }

    /** Shorter ones ("Ouch.") may come twice. */
    private static final int SENTENCE_LENGTH = 8;

    /** Whether one of the page's sentences is this one. */
    private boolean isSaid(String title) {
        for (List<Said> entries : parts) {
            for (Said entry : entries) {
                int at = entry.text.indexOf(title);
                int end = at + title.length();
                if (at >= 0 && (end >= entry.text.length() || ".!?".indexOf(entry.text.charAt(end)) >= 0)) return true;
            }
        }
        return false;
    }

    /** Whether somebody died, was carried off, or the raiders won on this page. */
    private static boolean lossToday(List<String> sorted) {
        for (String entry : sorted) {
            if (entry.contains("\tEVENT\tDEATH\t") || entry.contains("\tEVENT\tTAKEN\t") || entry.contains("\tEVENT\tRAID_LOST")) return true;
        }
        return false;
    }

    /** Whether it worked in the job the page begins with. */
    private static boolean workedAtFirst(List<String> sorted) {
        int jobs = 0;
        for (String entry : sorted) {
            if (entry.contains("\tTRADE\t") && ++jobs > 1) return false;
            if (entry.endsWith("\tDO\tWORK")) return true;
        }
        return false;
    }

    private static boolean isAboutJob(String reasonName) {
        WorkReason reason = reasonOf(reasonName);
        return reason != null && WorkJournal.isAboutJob(reason);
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
        List<Said> end = parts.get(parts.size() - 1);
        String text = voice.special(!dream && (writtenByDay(end.get(end.size() - 1).at) || sleepEntry != null && writtenByDay(sleepEntry.at)));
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

    /** Whether that clock ("05:21") is between four in the morning and six in the evening. */
    private static boolean writtenByDay(String at) {
        if (!at.matches("\\d\\d:\\d\\d")) return false;
        int hour = Integer.parseInt(at.substring(0, 2));
        return hour >= 4 && hour < 18;
    }

    /** Diary characters round 5: every meal of the page, read before the page is written. */
    private static final class DayMeals {
        /** Times it sat down to eat (foods within {@link #MEAL_WINDOW} are one meal). */
        int sittings;
        /** Which entry the day's meal line takes the place of: its last meal, or the last one before going to bed. */
        int lineIndex = -1;
        boolean boring;
        /** The food it has had too often lately. */
        @Nullable Item bored;
        @Nullable Item favourite, spoiled;
        /** The favourite it missed on a day of the same old food. */
        @Nullable Item wish;
        final Set<Item> foods = new LinkedHashSet<>();
        final List<Component> hover = new ArrayList<>();
        private final List<Long> times = new ArrayList<>();
        /** Where each food stands on the page, and at which of its meals it was eaten. */
        private final List<Integer> lines = new ArrayList<>(), meal = new ArrayList<>();
        private int favouriteAt = -1;

        /** The entry with its favourite food, when it had that at another meal than the one the day's line stands at; else -1. */
        int favouriteLine() {
            return favouriteAt < 0 || meal.get(favouriteAt).equals(meal.get(lines.indexOf(lineIndex))) ? -1 : lines.get(favouriteAt);
        }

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
                day.lines.add(i);
                day.meal.add(day.sittings);
                eaten.add(food);
                day.foods.add(food);
                last = i;
                day.hover.add(mealLine(clock(ticks), food));
            }
            if (eaten.isEmpty()) return day;
            if (day.lineIndex < 0) day.lineIndex = last;
            for (String entry : sorted) {
                String[] part = entry.split("\t");
                if (part.length < 3 || !part[1].equals("FELT")) continue;
                switch (part[2]) {
                    case "FAVOURITE_MEAL" -> {
                        day.favouriteAt = nearest(times, ticksOf(entry));
                        day.favourite = eaten.get(day.favouriteAt);
                    }
                    case "SPOILED_FOOD" -> day.spoiled = eaten.get(nearest(times, ticksOf(entry)));
                    case "BORING_FOOD" -> {
                        day.boring = true;
                        day.bored = eaten.get(nearest(times, ticksOf(entry)));
                        if (part.length > 3) day.wish = itemOf(part[3]);
                    }
                    default -> { }
                }
            }
            return day;
        }

        /** Which food it was eating at {@code ticks}: the one closest to that time. */
        private static int nearest(List<Long> times, long ticks) {
            int best = 0;
            for (int i = 1; i < times.size(); i++) {
                if (Math.abs(times.get(i) - ticks) <= Math.abs(times.get(best) - ticks)) best = i;
            }
            return best;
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
            // Only one made in the village counts, and only such a one can stand on the page as a gift it took.
            case "NEEDS_BRUSH" -> stack.is(Items.BRUSH);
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
        if (part >= WorkJournal.EVENING) evening();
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

    /** Plans for the evening made while the sun is still up: they stand under Evening, before the first thing there. */
    private final List<Said> forEvening = new ArrayList<>();

    /** An entry about the evening, which may be written before it begins (diary polish round 1: it stood under Afternoon). */
    private Said sayOfEvening(int part, String at, String sentence) {
        if (part >= WorkJournal.EVENING) return say(part, at, sentence);
        Said said = new Said(sentence, at, null, List.of());
        forEvening.add(said);
        // Written after the meal, like any other entry: what it feels about its supper is not about its lunch.
        openMeal = null;
        return said;
    }

    /** The evening begins, or the page ends. */
    private void evening() {
        if (forEvening.isEmpty()) return;
        partIds.add(WorkJournal.EVENING);
        parts.add(new ArrayList<>(forEvening));
        forEvening.clear();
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
    /** So long a book is a new one, and a page of at most so many lines a short one (diary polish round 7). */
    private static final int FIRST_DAYS = 7, BRIEF = 5;
    /** Two choices for the evening this close together are one entry, with the last one's words. */
    private static final long CHOICE_WINDOW = 1_000L;
    /** A feeling about food written this soon before the meal itself belongs to that meal. */
    private static final long FELT_BEFORE_MEAL = 100L;
    /** Round 19: a line this soon after a meal may say so ("Fed and ready."). */
    private static final long AFTER_MEAL_WINDOW = 1_500L;

    /** Up for less than this (ten seconds) and back in bed: not worth a line. */
    private static final long UP_FOR_A_MOMENT = 200L;
    /**
     * Lay down for less than half a minute before its watch began (an archer between the target practice and the watch):
     * no bedtime, and how it felt then is not how its day went.
     */
    private void withoutRestBeforeWatch(List<String> sorted) {
        boolean defender = jobAtFirst(sorted).isDefender();
        int rest = -1;
        for (int i = 0; i < sorted.size(); i++) {
            String[] part = sorted.get(i).split("\t");
            if (part.length < 3) continue;
            if (part[1].equals("TRADE")) defender = Profession.byName(part[2]).isDefender();
            if (!part[1].equals("DO")) continue;
            if (part[2].equals("SLEEP")) {
                rest = i;
                continue;
            }
            if (rest >= 0 && defender && part[2].equals("WORK") && ticksOf(sorted.get(i)) - ticksOf(sorted.get(rest)) < 600L) {
                long lay = ticksOf(sorted.get(rest));
                List<String> gone = sorted.subList(rest, i);
                int before = gone.size();
                gone.removeIf(entry -> entry.startsWith(lay + "\tDO\tSLEEP") || entry.contains("\tFEEL\t"));
                i -= before - gone.size();
            }
            rest = -1;
        }
    }

    /**
     * Up for a moment before it goes to bed by day, as those do who work at night: "Awake. The day's waiting." and twenty
     * minutes later "Time to rest" reads like a mistake, so the page begins with going to bed (after the review).
     */
    private static void withoutWakingBeforeRest(List<String> sorted) {
        // It got up to something: these are told at its waking.
        for (String entry : sorted) if (entry.contains("\tPAST\tWEEK") || entry.contains("\tPAST\tRAID") || entry.contains("\tPAST\tPAGE")) return;
        int wake = -1;
        for (int i = 0; i < sorted.size(); i++) {
            String[] part = sorted.get(i).split("\t");
            if (part.length < 3) continue;
            if (part[1].equals("DO") && part[2].equals("WAKE")) {
                wake = i;
                continue;
            }
            long ticks = ticksOf(sorted.get(i));
            boolean toBed = part[1].equals("DO") && part[2].equals("SLEEP");
            if (toBed && wake >= 0 && ticks >= 0L && ticks < 12_000L && ticks - ticksOf(sorted.get(wake)) <= UP_BEFORE_REST) {
                sorted.remove(wake);
                i--;
            }
            // Only a bite, a feeling and what the game adds may come between: anything else is a day begun.
            boolean between = switch (part[1]) {
                case "ATE", "FELT", "FEEL", "PAST", "TRADE", "PLAN", "WHY", "SORTED" -> true;
                case "DO" -> part[2].equals("EAT");
                default -> false;
            };
            if (!between) wake = -1;
        }
    }

    private static final long UP_BEFORE_REST = 600L;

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

    /** The same without the job in front of it ("Miner Quinn Appleby"), as the village's news names those it is not close to. */
    static String nameWithoutJob(String json) {
        try {
            if (com.google.gson.JsonParser.parseString(json) instanceof com.google.gson.JsonObject said && said.has("translate") && said.has("with")
                    && said.get("translate").getAsString().endsWith(".job_and_name") && said.getAsJsonArray("with").size() == 2) {
                return nameOf(said.getAsJsonArray("with").get(1).toString());
            }
        } catch (RuntimeException unreadable) {
            // Then as it stands there.
        }
        return nameOf(json);
    }

    /** What it calls somebody: its own child by the first name alone. */
    static String called(String name, String who) {
        int space = name.indexOf(' ');
        return who.equals("CHILD") && space > 0 ? name.substring(0, space) : name;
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
