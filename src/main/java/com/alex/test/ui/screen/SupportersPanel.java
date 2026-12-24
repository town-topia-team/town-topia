package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.SupportersList;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.PANEL_DARK;
import static com.alex.test.ui.screen.StorageUi.ROW;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;
import com.alex.test.client.gui.LegacyGui;

/**
 * The Mayor's Credits page (poppy button left of Wiki). Like {@link WikiPanel} it has the whole Mayor window
 * while open: a back link on the title line, then everything centred: "Thank you!", one line of thanks, the
 * names from {@link SupportersList} as cards (see {@link #layout}; the list scrolls when long), and at the bottom
 * one button per donation link set in the file, each through vanilla's "open this link?" screen.
 *
 * <p>Only shown when the player clicks: nothing here pops up or writes to chat.
 */
public final class SupportersPanel {

    private static final int HEADER_Y = 4;
    private static final int HEADER_H = 16;
    private static final int BODY_Y = 24;
    private static final int PAD = 8;
    private static final int HEADING_H = 13;
    private static final int GAP = 6;
    private static final String NAME_SEPARATOR = " · ";
    private static final int NAME_H = 11;
    /** Space before the first heading, so it does not sit on the intro line. */
    private static final int TOP_GAP = 4;
    /** A centred gold heading with a short line each side, and the space under it. */
    private static final int SECTION_HEAD_H = 14;
    private static final int SECTION_GAP = 8;
    /** Space between a heading's text and its lines. */
    private static final int HEADING_LINE_GAP = 8;
    /** Space between the last card and the link buttons when they sit right under the cards. */
    private static final int LINKS_TOP_GAP = 10;
    /** Cards as the Mayor's rule rows: grey border, row grey inside; icon and title centred on top, names under. */
    private static final int CARD_GAP = 4;
    private static final int CARD_PAD = 5;
    private static final int CARD_TEXT_PAD = 6;
    /** Most cards side by side; a role whose names need more than two lines in such a card gets a whole row. */
    private static final int MAX_PER_ROW = 3;
    private static final int SMALL_MAX_LINES = 2;
    private static final int LINK_H = 16;
    private static final int LINK_GAP = 6;
    private static final int BAR_W = 4;

    private final Font font;
    private final int contentX;
    private SupportersList.Names names = SupportersList.Names.EMPTY;
    private int scroll;
    /** From the last frame drawn, for the wheel. */
    private int maxScroll;
    /** Screen y of the link buttons, worked out each frame by {@link #render} (they move with the cards). */
    private int linksY;

    /** One thing drawn in the names band, in list order: text, an item icon, or (neither) a filled box. */
    private record Piece(int x, int y, int w, int h, String text, int color, ItemStack icon) {
        static Piece text(int x, int y, String text, int color) {
            return new Piece(x, y, 0, NAME_H, text, color, null);
        }

        static Piece fill(int x, int y, int w, int h, int color) {
            return new Piece(x, y, w, h, null, color, null);
        }

        static Piece icon(int x, int y, ItemStack icon) {
            return new Piece(x, y, 16, 16, null, 0, icon);
        }
    }

    /** One card: icon, title (role or supporter group) and names. */
    private record Card(ItemStack icon, String title, List<String> names) {}

    private record Link(String label, String url, int x, int y, int w) {}

    public SupportersPanel(Font font, int contentX) {
        this.font = font;
        this.contentX = contentX;
    }

    /** Reads the names file again and starts at the top. */
    public void open() {
        names = SupportersList.reload();
        scroll = 0;
    }

    public void render(GuiGraphicsExtractor graphics, int left, int top, int windowWidth, int frameHeight, int mouseX, int mouseY) {
        int x = left + contentX;
        boolean backHovered = inside(mouseX, mouseY, x, top + HEADER_Y, backW(), HEADER_H);
        LegacyGui.text(graphics, font, backLabel(), x + 2, top + 8, backHovered ? TEXT : MUTED, false);
        LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.mayor.credits", "Credits"),
                x + backW() + 8, top + 8, TEXT, false);
        graphics.fill(x, top + BODY_Y, left + windowWidth - contentX, top + frameHeight - contentX, PANEL_DARK);

        int cx = textX(left);
        int cy = top + BODY_Y + PAD;
        int width = textW(windowWidth);
        Component thanks = Component.literal(Tr.s("screen.dynamicvillages.mayor.supporters.title", "Thank you!"))
                .withStyle(ChatFormatting.BOLD);
        LegacyGui.text(graphics, font, thanks, cx + (width - font.width(thanks)) / 2, cy, GOLD, false);
        String intro = StorageUi.trim(font, Tr.s("screen.dynamicvillages.mayor.supporters.intro",
                "TownTopia is made with help from these people."), width);
        LegacyGui.text(graphics, font, intro, cx + (width - font.width(intro)) / 2, cy + HEADING_H, MUTED, false);

        // When the cards and the link buttons fit, they sit together in the middle of the space under the intro, with
        // as much room above as below. Otherwise the buttons stay at the bottom and the cards scroll above them.
        int listTop = listTop(top);
        int spaceBottom = bodyBottom(top, frameHeight) - PAD;
        int linksH = hasLinks() ? LINKS_TOP_GAP + LINK_H : 0;
        List<Piece> pieces = new ArrayList<>();
        int contentH = layout(width, pieces);
        int listBottom;
        if (contentH + linksH <= spaceBottom - listTop) {
            listTop += (spaceBottom - listTop - contentH - linksH) / 2;
            listBottom = listTop + contentH;
            linksY = listBottom + LINKS_TOP_GAP;
            maxScroll = 0;
        } else {
            listBottom = listBottom(top, frameHeight);
            linksY = spaceBottom - LINK_H;
            maxScroll = Math.max(0, contentH - (listBottom - listTop));
            if (maxScroll > 0) {
                // Laid out again beside the scrollbar.
                pieces.clear();
                contentH = layout(width - BAR_W - 4, pieces);
                maxScroll = Math.max(0, contentH - (listBottom - listTop));
            }
        }
        int listH = Math.max(0, listBottom - listTop);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        graphics.enableScissor(cx, listTop, cx + width, listBottom);
        int baseY = listTop - scroll;
        for (Piece piece : pieces) {
            int py = baseY + piece.y();
            if (py + Math.max(piece.h(), NAME_H) < listTop || py > listBottom) continue;
            int px = cx + piece.x();
            if (piece.icon() != null) graphics.fakeItem(piece.icon(), px, py);
            else if (piece.text() == null) graphics.fill(px, py, px + piece.w(), py + piece.h(), piece.color());
            else LegacyGui.text(graphics, font, piece.text(), px, py, piece.color(), false);
        }
        graphics.disableScissor();
        if (maxScroll > 0) StorageUi.scrollbar(graphics, cx + width - BAR_W, listTop, listH, scroll, maxScroll, listH);

        for (Link link : links(left, top, windowWidth, frameHeight)) {
            boolean hover = inside(mouseX, mouseY, link.x(), link.y(), link.w(), LINK_H);
            StorageUi.button(graphics, font, link.x(), link.y(), link.w(), LINK_H, link.label(), hover, true);
        }
    }

    /** The hovered link button's address, drawn by the Mayor after everything else. */
    public void renderTooltip(GuiGraphicsExtractor graphics, int left, int top, int windowWidth, int frameHeight, int mouseX, int mouseY) {
        for (Link link : links(left, top, windowWidth, frameHeight)) {
            if (inside(mouseX, mouseY, link.x(), link.y(), link.w(), LINK_H)) {
                graphics.setTooltipForNextFrame(font, linkTooltip(link.url()), mouseX, mouseY);
                return;
            }
        }
    }

    public WikiPanel.Click mouseClicked(Screen screen, double mouseX, double mouseY, int button, int left, int top,
                                        int windowWidth, int frameHeight) {
        if (button != 0) return WikiPanel.Click.NONE;
        if (inside(mouseX, mouseY, left + contentX, top + HEADER_Y, backW(), HEADER_H)) return WikiPanel.Click.LEAVE;
        for (Link link : links(left, top, windowWidth, frameHeight)) {
            if (inside(mouseX, mouseY, link.x(), link.y(), link.w(), LINK_H)) {
                TownTopiaWiki.open(screen, link.url());
                return WikiPanel.Click.HANDLED;
            }
        }
        return WikiPanel.Click.NONE;
    }

    /** One wheel notch moves one row of names. */
    public boolean mouseScrolled(double scrollY) {
        if (maxScroll <= 0 || scrollY == 0) return false;
        scroll = Math.max(0, Math.min(maxScroll, scroll + (scrollY < 0 ? NAME_H : -NAME_H)));
        return true;
    }

    /**
     * Places everything in the names band, y from the band's top, into {@code out}; returns the height used.
     * Everything is centred. "Made by": a centred gold heading with a short line each side, then the roles as
     * cards. Roles whose names fit in two lines of a third-wide card come first, sharing rows of up to three equal
     * cards (split evenly); a role with more names (the artists) then gets a card across the whole row. "Supporters": Patreon and Ko-fi as two equal
     * cards side by side (one alone fills the row). Cards in a row are the same height, their contents centred
     * both ways. Drawing and the scroll height both come from this, so they always agree.
     */
    private int layout(int width, List<Piece> out) {
        int y = TOP_GAP;
        if (!names.team().isEmpty()) {
            y = heading(out, y, width, Tr.s("screen.dynamicvillages.mayor.supporters.team", "Made by"));
            int thirdText = cardTextW((width - CARD_GAP * (MAX_PER_ROW - 1)) / MAX_PER_ROW);
            List<Card> small = new ArrayList<>();
            List<Card> big = new ArrayList<>();
            for (SupportersList.Role role : names.team()) {
                Card card = new Card(roleIcon(role.icon()), role.role(), role.names());
                (wrap(card.names(), thirdText).size() <= SMALL_MAX_LINES ? small : big).add(card);
            }
            // Small roles first, in rows as even as can be (4 = 2 + 2, 5 = 3 + 2), then each big role on its own row.
            int rows = (small.size() + MAX_PER_ROW - 1) / MAX_PER_ROW;
            int from = 0;
            for (int r = 0; r < rows; r++) {
                int take = (small.size() - from + (rows - r) - 1) / (rows - r);
                y = cardRow(out, y, width, small.subList(from, from + take));
                from += take;
            }
            for (Card card : big) y = cardRow(out, y, width, List.of(card));
            y += SECTION_GAP - CARD_GAP;
        }
        List<Card> supporters = new ArrayList<>();
        if (!names.patreon().isEmpty()) {
            supporters.add(new Card(new ItemStack(Items.EMERALD),
                    Tr.s("screen.dynamicvillages.mayor.supporters.patreon_members", "Patreon members"), names.patreon()));
        }
        if (!names.kofi().isEmpty()) {
            supporters.add(new Card(new ItemStack(Items.CAKE),
                    Tr.s("screen.dynamicvillages.mayor.supporters.kofi", "Ko-fi supporters"), names.kofi()));
        }
        if (!supporters.isEmpty()) {
            y = heading(out, y, width, Tr.s("screen.dynamicvillages.mayor.supporters.supporters", "Supporters"));
            y = cardRow(out, y, width, supporters);
            y += SECTION_GAP - CARD_GAP;
        }
        return Math.max(0, y - SECTION_GAP);
    }

    /** Gold title in the middle, a grey line each side out to the cards' edges, both the same length. */
    private int heading(List<Piece> out, int y, int width, String title) {
        int textW = font.width(title);
        int textX = (width - textW) / 2;
        int lineW = textX - HEADING_LINE_GAP;
        if (lineW > 0) {
            out.add(Piece.fill(0, y + 4, lineW, 1, PANEL_BORDER));
            out.add(Piece.fill(width - lineW, y + 4, lineW, 1, PANEL_BORDER));
        }
        out.add(Piece.text(textX, y, title, GOLD));
        return y + SECTION_HEAD_H;
    }

    /** Equal cards across the row, all as tall as the tallest; returns y under the row and its gap. */
    private int cardRow(List<Piece> out, int y, int width, List<Card> cards) {
        int count = cards.size();
        int cardW = (width - CARD_GAP * (count - 1)) / count;
        // The last card takes any pixel left over, so the row ends exactly at the right edge.
        int lastW = width - (cardW + CARD_GAP) * (count - 1);
        List<List<String>> lines = new ArrayList<>();
        int rowH = 0;
        for (int i = 0; i < count; i++) {
            List<String> wrapped = wrap(cards.get(i).names(), cardTextW(i == count - 1 ? lastW : cardW));
            lines.add(wrapped);
            rowH = Math.max(rowH, cardH(wrapped.size()));
        }
        for (int i = 0; i < count; i++) {
            int w = i == count - 1 ? lastW : cardW;
            card(out, i * (cardW + CARD_GAP), y, w, rowH, cards.get(i), lines.get(i));
        }
        return y + rowH + CARD_GAP;
    }

    private static int cardTextW(int cardW) {
        return Math.max(20, cardW - 2 * CARD_TEXT_PAD);
    }

    /** Padding, the icon line, a small gap, the name lines, padding. */
    private static int cardH(int nameLines) {
        return CARD_PAD + 16 + 3 + nameLines * NAME_H + CARD_PAD - 2;
    }

    /**
     * Border, row grey; icon and title side by side in the middle at the same height in every card of a row, so
     * the titles line up; the names centred across and, in a card with fewer lines than its row, down the space
     * under the title.
     */
    private void card(List<Piece> out, int x, int y, int w, int h, Card card, List<String> lines) {
        out.add(Piece.fill(x, y, w, h, PANEL_BORDER));
        out.add(Piece.fill(x + 1, y + 1, w - 2, h - 2, ROW));
        int titleTop = y + CARD_PAD;
        String title = StorageUi.trim(font, card.title(), cardTextW(w) - 20);
        int headW = 16 + 4 + font.width(title);
        int headX = x + (w - headW) / 2;
        out.add(Piece.icon(headX, titleTop, card.icon()));
        out.add(Piece.text(headX + 20, titleTop + 4, title, MUTED));
        int areaTop = titleTop + 16 + 3;
        int areaH = y + h - (CARD_PAD - 2) - areaTop;
        int nameY = areaTop + Math.max(0, (areaH - lines.size() * NAME_H) / 2);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            out.add(Piece.text(x + (w - font.width(line)) / 2, nameY + i * NAME_H, line, TEXT));
        }
    }

    /** The file's item id; a missing or unknown one shows a book and quill. */
    private static ItemStack roleIcon(String itemId) {
        Identifier id = itemId.isEmpty() ? null : Identifier.tryParse(itemId);
        Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(id);
        return item == Items.AIR ? new ItemStack(Items.WRITABLE_BOOK) : new ItemStack(item);
    }

    /** Names joined with a dot, as many to a line as fit; a single name too long is cut. */
    private List<String> wrap(List<String> list, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String name : list) {
            String joined = line.isEmpty() ? name : line + NAME_SEPARATOR + name;
            if (line.isEmpty() || font.width(joined) <= width) {
                line = joined;
            } else {
                lines.add(StorageUi.trim(font, line, width));
                line = name;
            }
        }
        if (!line.isEmpty()) lines.add(StorageUi.trim(font, line, width));
        return lines;
    }

    /** The link buttons, centred in a row at the bottom of the body; none when the file sets no links. */
    private List<Link> links(int left, int top, int windowWidth, int frameHeight) {
        List<String[]> wanted = new ArrayList<>();
        if (!names.patreonLink().isEmpty())
            wanted.add(new String[]{Tr.s("screen.dynamicvillages.mayor.supporters.patreon", "Support on Patreon"), names.patreonLink()});
        if (!names.kofiLink().isEmpty())
            wanted.add(new String[]{Tr.s("screen.dynamicvillages.mayor.supporters.kofi_link", "Support on Ko-fi"), names.kofiLink()});
        if (wanted.isEmpty()) return List.of();
        // Equal widths, so the pair sits symmetrically under the cards.
        int w = 0;
        for (String[] each : wanted) w = Math.max(w, font.width(each[0]) + 16);
        int total = wanted.size() * w + (wanted.size() - 1) * LINK_GAP;
        int x = textX(left) + Math.max(0, (textW(windowWidth) - total) / 2);
        int y = linksY;
        List<Link> out = new ArrayList<>();
        for (String[] each : wanted) {
            out.add(new Link(each[0], each[1], x, y, w));
            x += w + LINK_GAP;
        }
        return out;
    }

    private static List<FormattedCharSequence> linkTooltip(String url) {
        return List.of(
                Component.literal(Tr.s("screen.dynamicvillages.mayor.supporters.link_hover", "Opens this page in your browser."))
                        .getVisualOrderText(),
                Component.literal(url).withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
    }

    private String backLabel() {
        return Tr.s("screen.dynamicvillages.mayor.wiki_back", "< Village");
    }

    private int backW() {
        return font.width(backLabel()) + 4;
    }

    private int textX(int left) { return left + contentX + PAD; }
    private int textW(int windowWidth) { return windowWidth - 2 * contentX - 2 * PAD; }
    private int bodyBottom(int top, int frameHeight) { return top + frameHeight - contentX; }
    private int listTop(int top) { return top + BODY_Y + PAD + HEADING_H + 8 + GAP; }

    private boolean hasLinks() {
        return !names.patreonLink().isEmpty() || !names.kofiLink().isEmpty();
    }

    private int listBottom(int top, int frameHeight) {
        return bodyBottom(top, frameHeight) - PAD - (hasLinks() ? LINK_H + GAP : 0);
    }
}
