package com.alex.test.ui.screen;

import com.alex.test.Tr;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** What every page of the diary is drawn with: parchment and ink, the book's place on the screen, a heading, wrapped text. */
final class DiaryPaper {

    // Parchment and ink, close to the vanilla book.
    static final int COL_PAGE = 0xFFEFE2C4, COL_PAGE_EDGE = 0xFFD8C59C, COL_SPINE = 0xFF6B4A2B, COL_COVER = 0xFF4A3220,
            COL_INK = 0xFF3B2A1A, COL_INK_SOFT = 0xFF7A6248, COL_HEAD = 0xFF8A5A2B, COL_GOOD = 0xFF3F7A2E,
            COL_WAIT = 0xFF94600E, COL_STUCK = 0xFFA0301F;
    static final int MARGIN = 7, LINE = 10, HEADING = 13;
    /** Room for the dot in front of an entry, and the gap before a new part of a page. */
    static final int DOT_ROOM = 6, PART_GAP = 6;

    private DiaryPaper() {}

    /** The open book on the screen: its leather, and where the writing of its two pages goes. */
    record Book(int x, int y, int width, int height) {
        int middle() { return x + width / 2; }
        int right() { return x + width; }
        int bottom() { return y + height; }
        /** First line of both pages. */
        int top() { return y + 8; }
        int leftX() { return x + 3 + MARGIN; }
        int leftWidth() { return middle() - 4 - leftX() - 2; }
        int rightX() { return middle() + 4 + MARGIN; }
        int rightWidth() { return right() - 3 - MARGIN - rightX(); }
    }

    /** Two facing pages of the book: a day, or the inside of the cover. */
    interface Spread {
        /** Where it stands in the book, to know which way the page turns. */
        long place();

        /**
         * Draws the writing on both pages, from 0 the {@code leaf}-th two of them where it has more; returns the hover words
         * of what is under the mouse, or null.
         */
        @Nullable
        List<Component> draw(GuiGraphics graphics, Book book, int leaf, int mouseX, int mouseY);
    }

    static String dayName(long day, long today) {
        if (day == today) return Tr.s("screen.dynamicvillages.diary.today", "Today");
        if (day == today - 1) return Tr.s("screen.dynamicvillages.diary.yesterday", "Yesterday");
        return Tr.s("screen.dynamicvillages.diary.day_short", "Day %s", day + 1);
    }

    static void centred(GuiGraphics graphics, Font font, String text, int x, int y, int width, int colour) {
        graphics.drawString(font, text, x + (width - font.width(text)) / 2, y, colour, false);
    }

    static int heading(GuiGraphics graphics, Font font, String text, int x, int y, int width) {
        graphics.drawString(font, text, x, y, COL_HEAD, false);
        graphics.fill(x, y + 9, x + Math.min(width, font.width(text) + 6), y + 10, COL_PAGE_EDGE);
        return y + HEADING;
    }

    /** Draws wrapped text, at most {@code maxLines} lines (the last cut with "..."); returns the next y. */
    static int text(GuiGraphics graphics, Font font, String text, int x, int y, int width, int colour, int maxLines) {
        for (FormattedCharSequence line : lines(font, text, width, maxLines)) {
            graphics.drawString(font, line, x, y, colour, false);
            y += LINE;
        }
        return y;
    }

    /** Text wrapped to at most {@code maxLines} lines, the last one cut with "..." when there would be more. */
    static List<FormattedCharSequence> lines(Font font, String text, int width, int maxLines) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), width);
        if (lines.size() <= maxLines) return lines;
        List<FormattedCharSequence> out = new ArrayList<>(lines.subList(0, maxLines - 1));
        String rest = text.substring(Math.min(text.length(), approxStart(lines, maxLines - 1)));
        out.add(Component.literal(cut(font, rest, width)).getVisualOrderText());
        return out;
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

    static String cut(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }

    static boolean hit(int[] box, double mx, double my) {
        return box.length == 4 && inside(mx, my, box[0], box[1], box[2], box[3]);
    }
}
