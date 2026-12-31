package com.alex.test.ui.screen;

import com.alex.test.network.VillagerDiaryPayloads;
import com.alex.test.village.brain.DiaryRibbons;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.alex.test.ui.screen.DiaryPaper.*;

/**
 * The inside of the cover (honest diary round 5): left what the villager wrote in front and what is known about it,
 * right every special day in words. A click on one opens it ({@link #dayAt}).
 */
final class DiaryCover implements DiaryPaper.Spread {

    private static final int WIDE_PAGE = 170;

    /** One row of the left page; no text is a gap. */
    private record Row(@Nullable FormattedCharSequence text, int height, boolean head, @Nullable Item icon) {}
    /** What answers a click with a day; made anew every frame. */
    private record Spot(int[] box, long day) {}

    private final Font font;
    private final DiaryVoice voice;
    final VillagerDiaryPayloads.Cover cover;
    /** The book's own first page, and today's. */
    private final long bookStart, today;
    private final List<Spot> spots = new ArrayList<>();
    private List<Row> rows = List.of();
    private int builtWidth = -1, builtRoom = -1;
    /**
     * The left page is tried from roomy to tight, the first that fits is taken: smaller gaps, then the headings in the same
     * line, then without the best haul, which has its own row on the right.
     */
    private static final int IN_LINE = 2, NO_HAUL = 3;
    private int tight;

    /** {@code voice}: worded with the job it has now. */
    DiaryCover(Font font, DiaryVoice voice, VillagerDiaryPayloads.Cover cover, long bookStart, long today) {
        this.font = font;
        this.voice = voice;
        this.cover = cover;
        this.bookStart = bookStart;
        this.today = today;
    }

    @Override
    public long place() {
        return Long.MIN_VALUE;
    }

    @Override
    @Nullable
    public List<Component> draw(GuiGraphics graphics, Book book, int leaf, int mouseX, int mouseY) {
        int x = book.leftX(), width = book.leftWidth(), y = book.top();
        centred(graphics, font, DiaryCoverWords.belongsTo(), x, y, width, COL_HEAD);
        y += LINE + 4;
        if (!cover.name().isEmpty()) {
            centred(graphics, font, DiaryPaper.cut(font, cover.name(), width), x, y - 4, width, COL_INK_SOFT);
            y += LINE;
        }
        int bottom = book.bottom() - 18;
        if (width != builtWidth || bottom - y != builtRoom) {
            builtWidth = width;
            builtRoom = bottom - y;
            for (tight = 0; tight <= NO_HAUL; tight++) {
                wrap(width - DiaryPage.ICON_ROOM);
                if (rows.stream().mapToInt(Row::height).sum() <= builtRoom) break;
            }
        }
        for (Row row : rows) {
            if (y + row.height() > bottom) break;
            if (row.text() != null) {
                graphics.drawString(font, row.text(), row.head() ? x : x + DOT_ROOM, y, row.head() ? COL_HEAD : COL_INK, false);
            }
            if (row.icon() != null) DiaryPage.smallItem(graphics, row.icon(), x + width - 8, y);
            y += row.height();
        }
        return daysToRemember(graphics, book.rightX(), book.top(), book.rightWidth(), book.bottom() - 6, mouseX, mouseY);
    }

    /** The special day under the mouse, as it was drawn last; null for none. */
    @Nullable
    Long dayAt(double mouseX, double mouseY) {
        for (Spot spot : spots) if (hit(spot.box(), mouseX, mouseY)) return spot.day();
        return null;
    }

    /** The left page: what it wrote in front, then what is known about it. */
    private void wrap(int width) {
        rows = new ArrayList<>();
        DiaryRibbons.Found found = cover.found();
        add(null, voice.motto(), null, width);
        if (found.came() >= 0) {
            add(tight >= IN_LINE ? null : DiaryCoverWords.villageHead(), DiaryCoverWords.cameHere(found.born(), found.came() + 1, today - found.came()), null, width);
        } else if (bookStart >= 0 && found.came() != DiaryRibbons.PAGES_LOST) {
            add(DiaryCoverWords.firstPageHead(), DiaryCoverWords.firstPage(bookStart + 1, today - bookStart), null, width);
        }
        add(DiaryCoverWords.friendHead(), cover.friend().isEmpty() ? DiaryCoverWords.noFriend()
                : DiaryCoverWords.friend(cover.friend(), cover.talks()), null, width);
        Item food = DiaryPage.itemOf(cover.food());
        if (food != null) add(DiaryCoverWords.foodHead(), food.getDescription().getString(), food, width);
        Item best = DiaryPage.itemOf(found.bestItem());
        if (best != null && found.bestDay() >= 0 && tight < NO_HAUL) {
            add(DiaryCoverWords.haulHead(), DiaryCoverWords.haul(best, found.bestCount(), found.bestDay() + 1), best, width);
        }
    }

    private void add(@Nullable String head, String words, @Nullable Item icon, int width) {
        if (words.isEmpty()) return;
        if (!rows.isEmpty()) rows.add(new Row(null, tight == 0 ? PART_GAP : 2, false, null));
        if (head != null && tight >= IN_LINE) words = head + ": " + words;
        else if (head != null) rows.add(new Row(Component.literal(head).getVisualOrderText(), LINE, true, null));
        for (FormattedCharSequence line : font.split(Component.literal(words), width - DOT_ROOM)) {
            rows.add(new Row(line, LINE, false, icon));
            icon = null;
        }
    }

    /** The right page: every special day in words, a click opens it. Two rows a day where there is room. */
    @Nullable
    private List<Component> daysToRemember(GuiGraphics graphics, int x, int y, int width, int bottom, int mouseX, int mouseY) {
        spots.clear();
        y = heading(graphics, font, DiaryCoverWords.daysHead(), x, y, width);
        List<DiaryRibbons.Ribbon> ribbons = cover.found().ribbons();
        if (ribbons.isEmpty()) {
            text(graphics, font, DiaryCoverWords.noDays(), x, y, width, COL_INK_SOFT, Math.max(1, (bottom - y) / LINE));
            return null;
        }
        List<Component> hover = null;
        boolean roomy = ribbons.size() * (LINE * 2 + 1) <= bottom - y;
        int step = roomy ? LINE * 2 + 1 : LINE;
        for (DiaryRibbons.Ribbon ribbon : ribbons) {
            String what = ribbon.what().isEmpty() ? null : ribbon.what().get(0);
            if (what == null || DiaryCoverWords.what(what) == null) continue;
            // The page's folded corner is at the bottom.
            int right = x + width - (y + step > bottom - 16 ? 14 : 0);
            boolean over = inside(mouseX, mouseY, x - 2, y - 1, right, y + step - 1);
            graphics.fill(x, y + 1, x + 3, y + step - 3, DiaryCoverWords.colour(ribbon.kind()));
            if (roomy) {
                graphics.drawString(font, DiaryPaper.cut(font, dayName(ribbon.day(), today), right - x - 6), x + 6, y, COL_HEAD, false);
                graphics.drawString(font, dayWords(what, right - x - 6), x + 6, y + LINE, over ? COL_HEAD : COL_INK, false);
            } else {
                // One row: the day at its end, where the page is wide enough for both.
                String when = dayName(ribbon.day(), today);
                int wordsRight = width < WIDE_PAGE ? right : right - font.width(when) - 8;
                if (wordsRight < right) graphics.drawString(font, when, right - font.width(when), y, COL_INK_SOFT, false);
                graphics.drawString(font, dayWords(what, wordsRight - x - 6), x + 6, y, over ? COL_HEAD : COL_INK, false);
            }
            spots.add(new Spot(new int[] {x - 2, y - 1, right, y + step - 1}, ribbon.day()));
            if (over) hover = tip(ribbon, today, false);
            y += step;
        }
        return hover;
    }

    /** A special day in one row. Where there is no room for a long name the name is made shorter, never what happened. */
    private String dayWords(String what, int width) {
        String words = DiaryCoverWords.what(what);
        for (int longest : DiaryCoverWords.NAME_LENGTHS) {
            if (font.width(words) <= width) return words;
            words = DiaryCoverWords.what(what, longest);
        }
        return DiaryPaper.cut(font, words, width);
    }

    /** The hover of a special day, here and on its ribbon. */
    static List<Component> tip(DiaryRibbons.Ribbon ribbon, long today, boolean open) {
        List<Component> tip = new ArrayList<>();
        tip.add(Component.literal(dayName(ribbon.day(), today)).withColor(VillagerScreen.COL_MUTED));
        for (String what : ribbon.what()) {
            String words = DiaryCoverWords.what(what);
            if (words != null) tip.add(Component.literal(words).withColor(VillagerScreen.COL_TEXT));
        }
        if (!open) tip.add(Component.literal(DiaryCoverWords.clickTip()).withColor(VillagerScreen.COL_MUTED));
        return tip;
    }
}
