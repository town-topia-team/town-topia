package com.alex.test.ui.screen.mayor;

import com.alex.test.ClientConfig;
import com.alex.test.Tr;
import com.alex.test.client.VillagerTheme;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.List;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * One skin set's own page, opened by clicking its card on the Theme tab. Like the Wiki view it has the whole Mayor
 * window with the tabs hidden ({@link #pageW}, {@link #pageLeft}). Top line: back to the Theme
 * tab, the set's name, how far it is painted, and Use. Left: every job and skin ({@link VillagerPreview#ENTRIES}) as a
 * grid of small villagers in this set, the ones it has not painted greyed (they keep the Classic look); the wheel
 * scrolls it a row at a time. Right: the clicked one big, turned by pressing on it and dragging, and the arrows.
 *
 * <p>The player's own changes ({@link ClientConfig#setSkinChange}, kept per set in use): under the big villager one
 * button leaves its skin out of the set in use or puts it back (on that set's page), or wears this set's picture in
 * the set in use or stops (on another set's page). Each tile's corner says what villagers in the world wear: a tick
 * for this very picture, a cross for one left out, an arrow for one brought in. The page of the set in use has
 * "Undo changes" in its top line, which asks once.
 *
 * <p>"Your look" ({@link #yourLook}) is the same page for the set in use, but every villager wears the picture seen
 * in the world (the set in use with the player's changes): no greying, no Use, a gold arrow on each skin changed, and
 * the top line says which set is in use and how many changes.
 *
 * <p>Two buttons over the grid switch it to the set's armor ({@link Section}, 12-22): the guards' and the captain's
 * side by side, a row of materials to see them in, and the same button, marks and changes as a skin's.
 *
 * <p>Drawing and clicks work out every spot from the same few methods and the same scroll, so they always agree.
 */
final class ThemePackView extends MayorPart {

    private static final int HEADER_Y = 3;
    private static final int BACK_Y = 4;
    private static final int BACK_H = 16;
    private static final int BODY_TOP = 24;
    private static final int STAGE_W = 160;
    private static final int SCROLLBAR_W = 3;
    /** Under the Skins and Armor buttons. */
    private static final int SECTION_GAP = 3;
    /** A small villager's tile: at least this wide (its name under it) and this high, the villager's box, then the name. */
    private static final int MIN_TILE_W = 52;
    private static final int MIN_TILE_H = 66;
    private static final int MAX_TILE_H = 96;
    private static final int TILE_NAME_H = 16;
    /** Between the two armors, and between them and the materials under them. */
    private static final int ARMOR_GAP = 4;
    private static final int MATERIAL_SIZE = 20;
    private static final int MATERIAL_STEP = 22;
    /** An armor's villager is at most this many times as tall as it is wide, so its arms stay inside. */
    private static final float ARMOR_ASPECT = 2.4F;
    /** Over a skin the set has not painted: the villager shows through, darker. */
    private static final int GREYED = 0xA0141414;
    private static final int BAR_W = 80;
    private static final int BAR_H = 4;
    /** The stage's villager: from its top to above the arrows, the skin line and the skin's button. */
    private static final int STAGE_BOX_TOP = 4;
    private static final int STAGE_BOX_BOTTOM_GAP = 55;
    /** The "<" and ">" buttons, this far above the stage's bottom; the skin line and the skin's button under them. */
    private static final int ARROWS_UP = 51;
    private static final int ARROW_W = 16;
    private static final int ARROW_H = 14;
    private static final int SKIN_LINE_UP = 33;
    private static final int SKIN_BUTTON_UP = 22;
    /** After a first click on Undo, a second one this soon undoes the changes. */
    private static final long UNDO_ASK_MS = 3000L;
    /** A tile's corner mark: a dark square with the sign in the middle, drawn pixel by pixel ('#' is lit). */
    private static final int MARK_W = 11;
    private static final int MARK_H = 10;
    private static final String[] TICK = {
            "......#",
            ".....##",
            "#...##.",
            "##.##..",
            ".###...",
            "..#...."};
    private static final String[] CROSS = {
            "#....#",
            "##..##",
            ".####.",
            ".####.",
            "##..##",
            "#....#"};
    private static final String[] ARROW = {
            "....#..",
            "....##.",
            "#######",
            "....##.",
            "....#.."};
    /** Degrees the big villager turns, or tips, for each pixel the mouse is dragged. */
    private static final float DEGREES_PER_PIXEL = 1.5F;
    /** How far it tips up or down: enough to see a hat's top or the soles, never upside down. */
    private static final float MAX_TILT = 30F;
    /** Two presses on the big villager this close together are a double click (vanilla's lists use the same). */
    private static final long DOUBLE_CLICK_MS = 250L;
    private static final long NO_PRESS = Long.MIN_VALUE;

    /** What a tile's corner says about the villagers in the world who have its skin. */
    private enum Mark {
        /** Nothing: they wear another set's picture. */
        NONE,
        /** They wear this very picture: a green tick. */
        WORN,
        /** On the set in use's page: the player gave this skin another set's picture. A red cross. */
        LEFT_OUT,
        /** On another set's page: the player brought this picture into the set in use. A gold arrow. */
        BROUGHT_IN
    }

    /** What the button under the big villager does to the skin shown. */
    private enum Action {
        LEAVE_OUT, PUT_BACK, WEAR, STOP_WEARING,
        /** An armor on the set in use's page while some guards wear another set's clothes, and so its armor: all wear this one. */
        GIVE_TO_ALL
    }

    /** What the left side lists. */
    private enum Section { SKINS, ARMOR }

    private final VillagerPreview preview = new VillagerPreview();
    /** Kept for the next set opened from its card, so the same armor can be compared from set to set. */
    private Section section = Section.SKINS;
    /** The set whose page is open (on "Your look": the set in use, kept up to date by {@link #follow}); null while closed. */
    @Nullable private VillagerTheme set;
    /** The "Your look" page: every skin as villagers in the world wear it. */
    private boolean yourLook;
    /** The job and skin on the stage, an index in {@link VillagerPreview#ENTRIES}; kept for the next set opened. */
    private int shown;
    /** The same for {@link Section#ARMOR}, an index in {@link VillagerPreview#ARMORS}. */
    private int shownArmor;
    /** The grid's first row in sight. */
    private int scrollRow;
    /** The big villager's turn and tip in degrees; kept while the window is open, also for another set or skin. */
    private float turn = VillagerPreview.SIDE_TURN;
    private float tilt;
    /** Pressed on the big villager and not let go yet: mouse moves turn it. */
    private boolean turning;
    /** Set at the first turn in this window: the hover on how to turn it stops showing. */
    private boolean turnedOnce;
    /** When the big villager was last pressed ({@link Util#getMillis}), for the double click. */
    private long lastPressMs = NO_PRESS;
    /** When Undo was first clicked; a second click before {@link #UNDO_ASK_MS} undoes. Any other click forgets it. */
    private long undoAskedMs = NO_PRESS;

    ThemePackView(MayorStatsScreen screen) {
        super(screen);
    }

    boolean isOpen() {
        return set != null;
    }

    /**
     * Opens {@code set}'s page (null: "Your look"), on the entry {@code entry} when it is one (a small villager clicked
     * on its card).
     */
    void open(@Nullable VillagerTheme set, int entry) {
        yourLook = set == null;
        this.set = set != null ? set : VillagerTheme.current();
        if (entry >= 0 && entry < VillagerPreview.ENTRIES.size()) {
            shown = entry;
            section = Section.SKINS;
        }
        turning = false;
        undoAskedMs = NO_PRESS;
        scrollRow = 0;
        scrollTo(shown);
    }

    void close() {
        set = null;
        yourLook = false;
        turning = false;
        undoAskedMs = NO_PRESS;
    }

    /** "Your look" shows the set in use, which the config file can change while the page is open. */
    private void follow() {
        if (yourLook && set != null) set = VillagerTheme.current();
    }

    /** Every client tick while the page is open: the villagers' idle clip moves on. */
    void tick() {
        preview.tick();
    }

    // ---------------------------------------------------------------------
    // Where things are
    // ---------------------------------------------------------------------

    /** The page is the Mayor window itself: as wide, in the same place. */
    int pageW() {
        return windowW();
    }

    int pageLeft() {
        return left();
    }

    /** Free space round the page inside its dark body, as on the tabs. */
    private int pad() {
        return layout().pad();
    }

    private int bodyBottom() {
        return top() + screen.frameHeight() - CONTENT_X;
    }

    private int stageX() {
        return pageLeft() + pageW() - CONTENT_X - pad() - STAGE_W;
    }

    private int gridX() {
        return pageLeft() + CONTENT_X + pad();
    }

    private int gridTop() {
        return top() + BODY_TOP + pad();
    }

    /** The small villagers, or the armors, start under the section buttons. */
    private int tilesTop() {
        return gridTop() + SUBNAV_H + SECTION_GAP;
    }

    private int tilesH() {
        return bodyBottom() - pad() - tilesTop();
    }

    /** The section buttons share the tiles' width. */
    private int sectionW() {
        return (columns() * tileW() - 2 - ARMOR_GAP) / 2;
    }

    private int sectionX(Section each) {
        return gridX() + each.ordinal() * (sectionW() + ARMOR_GAP);
    }

    @Nullable
    private Section sectionAt(double mouseX, double mouseY) {
        for (Section each : Section.values()) {
            if (inside(mouseX, mouseY, sectionX(each), gridTop(), sectionW(), SUBNAV_H)) return each;
        }
        return null;
    }

    /** The tiles' width all together: up to the scrollbar, which sits in the gap before the stage. */
    private int gridW() {
        return stageX() - pad() - SCROLLBAR_W - 2 - gridX();
    }

    private int columns() {
        return Math.max(1, gridW() / MIN_TILE_W);
    }

    private int tileW() {
        return gridW() / columns();
    }

    /** Whole rows only: three on the full window, two on the shortest. */
    private int visibleRows() {
        return Math.max(1, tilesH() / MIN_TILE_H);
    }

    /** The rows share the height there is: 73 on the full window, 67 on the shortest. */
    private int tileH() {
        return Math.min(MAX_TILE_H, tilesH() / visibleRows());
    }

    private int maxScroll() {
        int rows = (VillagerPreview.ENTRIES.size() + columns() - 1) / columns();
        return Math.max(0, rows - visibleRows());
    }

    private int tileX(int index) {
        return gridX() + (index % columns()) * tileW();
    }

    private int tileY(int index) {
        return tilesTop() + (index / columns() - scrollRow) * tileH();
    }

    /** The entries in sight: from the first row shown, as many whole rows as fit. */
    private int firstShown() {
        return scrollRow * columns();
    }

    private int endShown() {
        return Math.min(VillagerPreview.ENTRIES.size(), (scrollRow + visibleRows()) * columns());
    }

    /** The tile under the mouse, or -1. */
    private int tileAt(double mouseX, double mouseY) {
        for (int i = firstShown(); i < endShown(); i++) {
            if (inside(mouseX, mouseY, tileX(i), tileY(i), tileW() - 2, tileH() - 2)) return i;
        }
        return -1;
    }

    /** The materials' row under the two armors. */
    private int materialsY() {
        return bodyBottom() - pad() - MATERIAL_SIZE;
    }

    private int materialX(int index) {
        int rowW = VillagerPreview.Material.values().length * MATERIAL_STEP - (MATERIAL_STEP - MATERIAL_SIZE);
        return gridX() + (columns() * tileW() - 2 - rowW) / 2 + index * MATERIAL_STEP;
    }

    private int armorH() {
        return materialsY() - ARMOR_GAP - tilesTop();
    }

    /** The armor under the mouse, or -1. An armor is as wide as the section button over it. */
    private int armorAt(double mouseX, double mouseY) {
        for (int i = 0; i < VillagerPreview.ARMORS.size(); i++) {
            if (inside(mouseX, mouseY, armorX(i), tilesTop(), sectionW(), armorH())) return i;
        }
        return -1;
    }

    private int armorX(int index) {
        return gridX() + index * (sectionW() + ARMOR_GAP);
    }

    @Nullable
    private VillagerPreview.Material materialAt(double mouseX, double mouseY) {
        for (VillagerPreview.Material material : VillagerPreview.Material.values()) {
            if (inside(mouseX, mouseY, materialX(material.ordinal()), materialsY(), MATERIAL_SIZE, MATERIAL_SIZE)) return material;
        }
        return null;
    }

    /** What the arrows step through, and the one of them on the stage. */
    private List<VillagerPreview.Entry> entries() {
        return section == Section.ARMOR ? VillagerPreview.ARMORS : VillagerPreview.ENTRIES;
    }

    private VillagerPreview.Entry stageEntry() {
        return entries().get(section == Section.ARMOR ? shownArmor : shown);
    }

    /** The arrows: one on or back, round at the ends. */
    private void step(int by) {
        int count = entries().size();
        if (section == Section.ARMOR) {
            shownArmor = Math.floorMod(shownArmor + by, count);
        } else {
            shown = Math.floorMod(shown + by, count);
            scrollTo(shown);
        }
    }

    /** Scrolls the least needed to bring that entry's row into sight. */
    private void scrollTo(int index) {
        int row = index / columns();
        if (row < scrollRow) scrollRow = row;
        if (row >= scrollRow + visibleRows()) scrollRow = row - visibleRows() + 1;
        scrollRow = Mth.clamp(scrollRow, 0, maxScroll());
    }

    private String backLabel() {
        return Tr.s("screen.dynamicvillages.mayor.theme.back", "< Theme");
    }

    private int backW() {
        return font.width(backLabel()) + 4;
    }

    private int useW() {
        return ThemeSets.buttonW(set, 120);
    }

    private int pageRight() {
        return pageLeft() + pageW() - CONTENT_X;
    }

    private int useX() {
        return pageRight() - useW();
    }

    /** The bar's right end, 8 left of Use; "12 of 42 skins" ends there too. */
    private int barRight() {
        return useX() - 8;
    }

    /**
     * Where "12 of 42 skins" or its bar starts, whichever is further left (on "Your look": its two lines, which end
     * at the right edge instead of Use). Undo and the name stay left of it.
     */
    private int infoLeft() {
        if (yourLook) {
            return pageRight() - Math.max(font.width(ThemeSets.lookSetLine(set)), font.width(ThemeSets.lookChangesLine(set)));
        }
        return Math.min(barRight() - BAR_W, barRight() - font.width(ThemeSets.paintedLine(set)));
    }

    /** Undo shows on the page of the set in use while the player has changes to it. */
    private boolean undoShown() {
        return set == VillagerTheme.current() && VillagerTheme.changeCount(set) > 0;
    }

    private boolean undoAsking() {
        return undoAskedMs != NO_PRESS && Util.getMillis() - undoAskedMs < UNDO_ASK_MS;
    }

    private static String undoText() {
        return Tr.s("screen.dynamicvillages.mayor.theme.undo", "Undo changes");
    }

    private static String undoSureText() {
        return Tr.s("screen.dynamicvillages.mayor.theme.undo_sure", "Click again");
    }

    /** As wide as the longer of its two words, so it keeps its size when it asks. */
    private int undoW() {
        return Math.max(font.width(undoText()), font.width(undoSureText())) + 12;
    }

    private int undoX() {
        return infoLeft() - 8 - undoW();
    }

    /** The skin's button under the big villager: across the stage, above its bottom. */
    private int skinButtonY() {
        return bodyBottom() - pad() - SKIN_BUTTON_UP;
    }

    /** Whether the mouse is on the big villager's box: the stage above its arrows. */
    private boolean onVillager(double mouseX, double mouseY) {
        int boxTop = gridTop() + STAGE_BOX_TOP;
        int boxBottom = bodyBottom() - pad() - STAGE_BOX_BOTTOM_GAP;
        return inside(mouseX, mouseY, stageX() + 1, boxTop, STAGE_W - 2, boxBottom - boxTop);
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    /** The whole page, frame included; hover text goes through the screen, drawn after. */
    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        if (set == null) return;
        follow();
        int x = pageLeft();
        int y = top();
        int w = pageW();
        int h = screen.frameHeight();
        graphics.fill(x - 2, y - 2, x + w + 2, y + h + 2, OUTER);
        graphics.fill(x, y, x + w, y + h, PANEL);
        graphics.fill(x + CONTENT_X, y + BODY_TOP, x + w - CONTENT_X, bodyBottom(), PANEL_DARK);
        drawHeader(graphics, mouseX, mouseY);
        drawSections(graphics, mouseX, mouseY);
        if (section == Section.ARMOR) drawArmors(graphics, mouseX, mouseY);
        else drawGrid(graphics, mouseX, mouseY);
        drawStage(graphics, mouseX, mouseY);
        // No hover text pops up over the villager while it is being turned.
        if (turning) screen.setDeferredTooltip(null);
    }

    /**
     * Back, the set's icon and name, Undo (the set in use, with changes), "12 of 42 skins" over its bar, and
     * Use / In use at the right end. On "Your look": the set in use and how many changes at the right end instead.
     */
    private void drawHeader(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = pageLeft() + CONTENT_X;
        int y = top();
        boolean backHovered = inside(mouseX, mouseY, x, y + BACK_Y, backW(), BACK_H);
        graphics.drawString(font, backLabel(), x + 2, y + 8, backHovered ? TEXT : MUTED, false);

        int infoRight;
        if (yourLook) {
            infoRight = pageRight();
            String using = ThemeSets.lookSetLine(set);
            String changes = ThemeSets.lookChangesLine(set);
            graphics.drawString(font, using, infoRight - font.width(using), y + 4, MUTED, false);
            graphics.drawString(font, changes, infoRight - font.width(changes), y + 14,
                    VillagerTheme.changeCount(set) > 0 ? GOLD : DIM, false);
        } else {
            int useX = useX();
            ThemeSets.drawButton(graphics, set, useX, y + HEADER_Y, useW(), mouseX, mouseY);
            if (inside(mouseX, mouseY, useX, y + HEADER_Y, useW(), ThemeSets.BUTTON_H)) {
                screen.setDeferredTooltip(tooltipLines(ThemeSets.buttonTip(set)));
            }

            infoRight = barRight();
            int barX = infoRight - BAR_W;
            String painted = ThemeSets.paintedLine(set);
            graphics.drawString(font, painted, infoRight - font.width(painted), y + 4, MUTED, false);
            int count = set.paintedCount();
            int total = VillagerTheme.skinCount();
            graphics.fill(barX, y + 15, infoRight, y + 15 + BAR_H, 0xFF333333);
            if (total > 0) graphics.fill(barX, y + 15, barX + BAR_W * Math.min(count, total) / total, y + 15 + BAR_H, ACCENT);
        }

        // The name runs up to Undo when it shows, else up to the painted count.
        int nameEnd = infoLeft();
        if (undoShown()) {
            int undoX = undoX();
            boolean asking = undoAsking();
            ThemeSets.drawPlainButton(graphics, asking ? undoSureText() : undoText(), undoX, y + HEADER_Y, undoW(), true,
                    asking ? DENIED : PANEL_BORDER, mouseX, mouseY);
            if (inside(mouseX, mouseY, undoX, y + HEADER_Y, undoW(), ThemeSets.BUTTON_H)) {
                screen.setDeferredTooltip(tooltipLines(linesOf(asking
                        ? Tr.s("screen.dynamicvillages.mayor.theme.undo_sure_tip",
                                "Click again to undo\nyour changes to %s.", ThemeSets.name(set))
                        : Tr.s("screen.dynamicvillages.mayor.theme.undo_tip",
                                "Every %s skin and armor\nlooks as it was made.\nAsks once before it undoes.", ThemeSets.name(set)))));
            }
            nameEnd = undoX;
        }

        int iconX = x + backW() + 8;
        graphics.renderFakeItem(new ItemStack(yourLook ? ThemeSets.LOOK_ICON : ThemeSets.icon(set)), iconX, y + HEADER_Y);
        int nameX = iconX + 20;
        String name = yourLook ? ThemeSets.lookName() : ThemeSets.name(set, nameEnd - 8 - nameX);
        // A set with an artist: the name moves up and the credit goes under it, like the count over its bar.
        String credit = yourLook ? null : ThemeSets.creditLine(set, nameEnd - 8 - nameX);
        graphics.drawString(font, trim(name, nameEnd - 8 - nameX), nameX, y + (credit == null ? 8 : 4), TEXT, false);
        if (credit != null) graphics.drawString(font, trim(credit, nameEnd - 8 - nameX), nameX, y + 14, GOLD, false);
        boolean onName = inside(mouseX, mouseY, iconX, y + HEADER_Y, nameEnd - 4 - iconX, ThemeSets.BUTTON_H);
        boolean onCount = inside(mouseX, mouseY, infoLeft(), y + HEADER_Y, infoRight - infoLeft(), ThemeSets.BUTTON_H);
        if (onName || onCount) {
            screen.setDeferredTooltip(tooltipLines(yourLook ? ThemeSets.lookAbout(set) : ThemeSets.about(set)));
        }
    }

    private void drawSections(GuiGraphics graphics, int mouseX, int mouseY) {
        for (Section each : Section.values()) {
            drawSegment(graphics, sectionX(each), gridTop(), sectionW(), section == each, switch (each) {
                case SKINS -> Tr.s("screen.dynamicvillages.mayor.theme.section_skins", "Skins");
                case ARMOR -> Tr.s("screen.dynamicvillages.mayor.theme.section_armor", "Armor");
            }, mouseX, mouseY);
        }
        if (sectionAt(mouseX, mouseY) == Section.ARMOR) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.theme.section_armor_tip",
                    "What guards and captains\nlook like in armor."))));
        }
    }

    /** The guards' and the captain's armor side by side, in the material picked in the row under them. */
    private void drawArmors(GuiGraphics graphics, int mouseX, int mouseY) {
        int hovered = armorAt(mouseX, mouseY);
        int y = tilesTop();
        int w = sectionW();
        int h = armorH();
        for (int i = 0; i < VillagerPreview.ARMORS.size(); i++) {
            VillagerPreview.Entry entry = VillagerPreview.ARMORS.get(i);
            int x = armorX(i);
            boolean selected = i == shownArmor;
            drawTileFrame(graphics, x, y, w, h, selected, i == hovered);
            int boxBottom = y + h - TILE_NAME_H + 2;
            int boxH = Math.min(boxBottom - y - 1, (int) ((w - 2) * ARMOR_ASPECT));
            // In the middle of the room over its name.
            int boxTop = y + 1 + (boxBottom - y - 1 - boxH) / 2;
            drawVillager(graphics, entry, x + 1, boxTop, x + w - 1, boxTop + boxH, VillagerPreview.SIDE_TURN, 0F);
            drawMark(graphics, mark(entry), x + w - 2, y + 2);
            String label = trim(entry.label(), w - 4);
            graphics.drawString(font, label, x + (w - font.width(label)) / 2, boxBottom + 3, selected ? TEXT : MUTED, false);
        }
        VillagerPreview.Material onMaterial = materialAt(mouseX, mouseY);
        for (VillagerPreview.Material material : VillagerPreview.Material.values()) {
            int x = materialX(material.ordinal());
            drawTileFrame(graphics, x, materialsY(), MATERIAL_SIZE, MATERIAL_SIZE, material == preview.material(), material == onMaterial);
            graphics.renderFakeItem(new ItemStack(material.chestplate), x + 2, materialsY() + 2);
        }

        if (hovered >= 0) {
            VillagerPreview.Entry entry = VillagerPreview.ARMORS.get(hovered);
            Component[] lines = {Component.literal(entry.label())};
            String text = yourLook ? armorLookText(entry) : armorMarkText(entry, mark(entry));
            screen.setDeferredTooltip(tooltipLines(text == null ? lines : join(lines, linesOf(text))));
        } else if (onMaterial != null) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.theme.material_tip",
                    "Show the armor in %s.\nGuards still wear what\nyou give them.", onMaterial.label()))));
        }
    }

    /** A tile's border and ground, lit under the mouse, green when it is the one shown. */
    private static void drawTileFrame(GuiGraphics graphics, int x, int y, int w, int h, boolean selected, boolean hovered) {
        graphics.fill(x, y, x + w, y + h, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, selected ? ROW_SELECTED : hovered ? ROW_HOVER : ROW);
        if (selected) graphics.fill(x + 1, y + h - 2, x + w - 1, y + h, ACCENT);
    }

    /** The entry's villager in the page's set, or as worn in the world on "Your look"; an item where it can't be drawn. */
    private boolean drawVillager(GuiGraphics graphics, VillagerPreview.Entry entry, int x1, int y1, int x2, int y2,
                                 float turn, float tilt) {
        boolean drawn = yourLook ? preview.drawWorn(graphics, entry, x1, y1, x2, y2, turn, tilt)
                : preview.drawTurned(graphics, entry, set, x1, y1, x2, y2, turn, tilt);
        if (!drawn) graphics.renderFakeItem(new ItemStack(Items.VILLAGER_SPAWN_EGG), (x1 + x2) / 2 - 8, (y1 + y2) / 2 - 8);
        return drawn;
    }

    private void drawGrid(GuiGraphics graphics, int mouseX, int mouseY) {
        scrollRow = Mth.clamp(scrollRow, 0, maxScroll());
        int hovered = tileAt(mouseX, mouseY);
        for (int i = firstShown(); i < endShown(); i++) drawTile(graphics, i, i == hovered);

        int max = maxScroll();
        if (max > 0) {
            int trackX = gridX() + columns() * tileW();
            int trackY = tilesTop();
            int trackH = visibleRows() * tileH() - 2;
            int rows = max + visibleRows();
            int thumbH = Math.max(12, trackH * visibleRows() / rows);
            int thumbY = trackY + (trackH - thumbH) * scrollRow / max;
            graphics.fill(trackX, trackY, trackX + SCROLLBAR_W, trackY + trackH, 0xFF333333);
            graphics.fill(trackX, thumbY, trackX + SCROLLBAR_W, thumbY + thumbH, 0xFF888888);
        }

        if (hovered >= 0) {
            VillagerPreview.Entry entry = VillagerPreview.ENTRIES.get(hovered);
            Component[] lines = {Component.literal(entry.label())};
            if (yourLook) {
                lines = join(lines, linesOf(lookText(entry)));
            } else {
                if (set != VillagerTheme.CLASSIC) lines = join(lines, linesOf(paintedText(entry)));
                String mark = markText(entry, mark(entry));
                if (mark != null) lines = join(lines, linesOf(mark));
            }
            screen.setDeferredTooltip(tooltipLines(lines));
        }
    }

    /**
     * A small villager in this set (its Classic look, greyed, when the set has not painted it; on "Your look" as worn
     * in the world, never greyed), its corner mark and its name.
     */
    private void drawTile(GuiGraphics graphics, int index, boolean hovered) {
        VillagerPreview.Entry entry = VillagerPreview.ENTRIES.get(index);
        int x = tileX(index);
        int y = tileY(index);
        int w = tileW() - 2;
        int h = tileH() - 2;
        boolean selected = index == shown;
        boolean painted = yourLook || preview.paintedIn(entry, set);
        drawTileFrame(graphics, x, y, w, h, selected, hovered);
        int boxBottom = y + tileH() - TILE_NAME_H;
        drawVillager(graphics, entry, x + 1, y + 1, x + w - 1, boxBottom, VillagerPreview.SIDE_TURN, 0F);
        if (!painted) {
            // Over the villager, which is drawn nearer than the window (see VillagerPreview.renderTurned).
            graphics.pose().pushPose();
            graphics.pose().translate(0F, 0F, 300F);
            graphics.fill(x + 1, y + 1, x + w - 1, boxBottom, GREYED);
            graphics.pose().popPose();
        }
        drawMark(graphics, mark(entry), x + w - 2, y + 2);
        String label = tileLabel(entry, w - 4);
        graphics.drawString(font, label, x + (w - font.width(label)) / 2, boxBottom + 3,
                selected ? TEXT : painted ? MUTED : DIM, false);
    }

    /** "Guard 2"; a job name too long for the tile is cut ("Lumb... 2"), never its number. Full name on hover. */
    private String tileLabel(VillagerPreview.Entry entry, int width) {
        String label = entry.shortLabel();
        if (font.width(label) <= width || entry.variants() <= 1) return trim(label, width);
        String number = " " + (entry.variant() + 1);
        return trim(entry.job().shownName(), width - font.width(number)) + number;
    }

    /**
     * The big villager of the clicked tile (drag to turn), the arrows, its name, whether this set painted it, and the
     * button that leaves its skin out, brings it in, or undoes that.
     */
    private void drawStage(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = stageX();
        int y = gridTop();
        int bottom = bodyBottom() - pad();
        drawListFrame(graphics, x, y, STAGE_W, bottom - y);
        int mid = x + STAGE_W / 2;

        VillagerPreview.Entry entry = stageEntry();
        int boxTop = y + STAGE_BOX_TOP;
        int boxBottom = bottom - STAGE_BOX_BOTTOM_GAP;
        if (drawVillager(graphics, entry, x + 1, boxTop, x + STAGE_W - 1, boxBottom, turn, tilt)
                && !turnedOnce && onVillager(mouseX, mouseY)) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.theme.turn_tip",
                    "Press on it and drag to turn it round.\nDouble click to turn it back."))));
        }

        int rowY = bottom - ARROWS_UP;
        drawArrow(graphics, x + 6, rowY, "<", mouseX, mouseY);
        drawArrow(graphics, x + STAGE_W - 6 - ARROW_W, rowY, ">", mouseX, mouseY);
        int labelW = STAGE_W - 12 - 2 * (ARROW_W + 4);
        drawCentred(graphics, trim(entry.label(), labelW), mid, rowY + 3, TEXT);
        if (!entry.armor() && inside(mouseX, mouseY, mid - labelW / 2, rowY, labelW, ARROW_H)) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.theme.arrows_tip",
                    "The arrows show every job and skin.\nThe skin count also has the Mayor,\nmerchants, nomads and muddy farmers."))));
        }
        int lineY = bottom - SKIN_LINE_UP;
        if (yourLook) {
            VillagerTheme changed = VillagerPreview.changeOf(entry);
            VillagerTheme worn = preview.worn(entry);
            // "Your change: Victorian English" is wider than the stage: the short name keeps it whole.
            String line = changed != null
                    ? Tr.s("screen.dynamicvillages.mayor.theme.look_changed", "Your change: %s", ThemeSets.name(worn, 0))
                    : entry.armor() ? setArmorText(worn)
                    : Tr.s("screen.dynamicvillages.mayor.theme.look_picture", "%s picture", ThemeSets.name(worn));
            drawCentred(graphics, trim(line, STAGE_W - 12), mid, lineY, changed != null ? GOLD : worn == set ? ACCENT : DIM);
            if (inside(mouseX, mouseY, x + 6, lineY - 1, STAGE_W - 12, 10)) {
                screen.setDeferredTooltip(tooltipLines(linesOf(entry.armor() ? armorLookText(entry) : lookText(entry))));
            }
        } else if (entry.armor()) {
            drawCentred(graphics, trim(setArmorText(set), STAGE_W - 12), mid, lineY, ACCENT);
        } else if (set != VillagerTheme.CLASSIC) {
            boolean own = preview.paintedIn(entry, set);
            drawCentred(graphics, trim(paintedText(entry), STAGE_W - 12), mid, lineY, own ? ACCENT : DIM);
        }

        Action action = action(entry);
        int buttonY = skinButtonY();
        boolean changed = action == Action.PUT_BACK || action == Action.STOP_WEARING;
        ThemeSets.drawPlainButton(graphics, actionLabel(action), x + 6, buttonY, STAGE_W - 12, blocked(entry, action) == null,
                changed ? GOLD : PANEL_BORDER, mouseX, mouseY);
        if (inside(mouseX, mouseY, x + 6, buttonY, STAGE_W - 12, ThemeSets.BUTTON_H)) {
            screen.setDeferredTooltip(tooltipLines(actionTip(entry, action)));
        }
    }

    /** The tick, cross or arrow in a tile's top right corner, nearer than the villager and the grey over it. */
    private static void drawMark(GuiGraphics graphics, Mark mark, int right, int top) {
        String[] sign;
        int color;
        switch (mark) {
            case WORN -> {
                sign = TICK;
                color = ACCENT;
            }
            case LEFT_OUT -> {
                sign = CROSS;
                color = DENIED;
            }
            case BROUGHT_IN -> {
                sign = ARROW;
                color = GOLD;
            }
            default -> {
                return;
            }
        }
        int x = right - MARK_W;
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, 310F);
        graphics.fill(x, top, x + MARK_W, top + MARK_H, PANEL_BORDER);
        graphics.fill(x + 1, top + 1, x + MARK_W - 1, top + MARK_H - 1, PANEL_DARK);
        int signX = x + (MARK_W - sign[0].length()) / 2;
        int signY = top + (MARK_H - sign.length) / 2;
        for (int row = 0; row < sign.length; row++) {
            String line = sign[row];
            // One fill per run of lit pixels.
            int start = -1;
            for (int col = 0; col <= line.length(); col++) {
                boolean lit = col < line.length() && line.charAt(col) == '#';
                if (lit && start < 0) start = col;
                if (!lit && start >= 0) {
                    graphics.fill(signX + start, signY + row, signX + col, signY + row + 1, color);
                    start = -1;
                }
            }
        }
        graphics.pose().popPose();
    }

    /** "Painted for Rustic", or "Not painted yet: Classic look". */
    private String paintedText(VillagerPreview.Entry entry) {
        return preview.paintedIn(entry, set)
                ? Tr.s("screen.dynamicvillages.mayor.theme.skin_painted", "Painted for %s", ThemeSets.name(set))
                : Tr.s("screen.dynamicvillages.mayor.theme.skin_not_painted", "Not painted yet: %s look",
                        ThemeSets.name(VillagerTheme.CLASSIC));
    }

    private void drawArrow(GuiGraphics graphics, int x, int y, String label, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, ARROW_W, ARROW_H);
        graphics.fill(x, y, x + ARROW_W, y + ARROW_H, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + ARROW_W - 1, y + ARROW_H - 1, hovered ? ROW_HOVER : ROW);
        graphics.drawString(font, label, x + (ARROW_W - font.width(label)) / 2 + 1, y + 3, hovered ? TEXT : MUTED, false);
    }

    private void drawCentred(GuiGraphics graphics, String text, int midX, int y, int color) {
        graphics.drawString(font, text, midX - font.width(text) / 2, y, color, false);
    }

    // ---------------------------------------------------------------------
    // The player's changes (kept per set in use: VillagerTheme.changeOf)
    // ---------------------------------------------------------------------

    // The armor's own words: guards and captains, not "villagers with this skin".

    /** "Rustic armor". */
    private static String setArmorText(VillagerTheme set) {
        return Tr.s("screen.dynamicvillages.mayor.theme.set_armor", "%s armor", ThemeSets.name(set));
    }

    /** "Guards" or "Captains": who wears it. */
    private static String wearers(VillagerPreview.Entry armor) {
        return armor.job() == Profession.CAPTAIN ? Tr.s("screen.dynamicvillages.mayor.theme.captains", "Captains")
                : Tr.s("screen.dynamicvillages.mayor.theme.guards", "Guards");
    }

    /** "Your look"'s hover on an armor: whose it is, and why. */
    private String armorLookText(VillagerPreview.Entry armor) {
        String worn = ThemeSets.name(preview.worn(armor));
        if (VillagerPreview.changeOf(armor) != null) {
            return Tr.s("screen.dynamicvillages.mayor.theme.armor_look_changed_tip",
                    "Your change: %s wear\nthe %s armor.", wearers(armor), worn);
        }
        return VillagerPreview.clothesChanged(armor) ? clothesArmorText(armor)
                : Tr.s("screen.dynamicvillages.mayor.theme.armor_look_tip", "%s wear the %s armor.", wearers(armor), worn);
    }

    /** With some guards in another set's clothes and no armor picked, their armor differs too. */
    private static String clothesArmorText(VillagerPreview.Entry armor) {
        return Tr.s("screen.dynamicvillages.mayor.theme.armor_clothes_tip",
                "%s wear the armor of the set\ntheir clothes are from.\nPick one to dress all the same.", wearers(armor));
    }

    /** An armor's hover line for its mark; null for none. */
    @Nullable
    private String armorMarkText(VillagerPreview.Entry armor, Mark mark) {
        return switch (mark) {
            case WORN -> VillagerPreview.changeOf(armor) == null && VillagerPreview.clothesChanged(armor) ? clothesArmorText(armor)
                    : Tr.s("screen.dynamicvillages.mayor.theme.armor_mark_worn", "%s wear this armor now.", wearers(armor));
            case LEFT_OUT -> Tr.s("screen.dynamicvillages.mayor.theme.armor_mark_left_out",
                    "Left out: %s wear\nthe %s armor.", wearers(armor), ThemeSets.name(preview.worn(armor)));
            case BROUGHT_IN -> Tr.s("screen.dynamicvillages.mayor.theme.armor_mark_brought_in",
                    "Brought into %s:\n%s wear this armor.", ThemeSets.name(VillagerTheme.current()), wearers(armor));
            case NONE -> null;
        };
    }

    private Component[] armorActionTip(VillagerPreview.Entry armor, Action action) {
        String who = wearers(armor);
        String inUse = ThemeSets.name(VillagerTheme.current());
        return linesOf(switch (action) {
            case LEAVE_OUT -> Tr.s("screen.dynamicvillages.mayor.theme.armor_leave_out_tip",
                    "%s wear the %s\narmor instead, in every material.", who, ThemeSets.name(VillagerTheme.CLASSIC));
            case PUT_BACK -> Tr.s("screen.dynamicvillages.mayor.theme.armor_put_back_tip",
                    "%s wear the armor of\ntheir own set again.", who);
            case WEAR -> Tr.s("screen.dynamicvillages.mayor.theme.armor_wear_in_tip",
                    "%s wear this armor\nwhile %s is in use.\nIt counts for every material.", who, inUse);
            case STOP_WEARING -> Tr.s("screen.dynamicvillages.mayor.theme.armor_stop_wearing_tip",
                    "%s go back to the armor\nof their own set.", who);
            case GIVE_TO_ALL -> Tr.s("screen.dynamicvillages.mayor.theme.armor_give_to_all_tip",
                    "%s all wear this armor,\nalso those in the clothes\nof another set.", who);
        });
    }

    /** "Your look"'s hover on a skin: where its picture comes from. */
    private String lookText(VillagerPreview.Entry entry) {
        VillagerTheme worn = preview.worn(entry);
        if (VillagerPreview.changeOf(entry) != null) {
            return Tr.s("screen.dynamicvillages.mayor.theme.look_changed_tip",
                    "Your change: villagers wear\nthe %s picture.", ThemeSets.name(worn));
        }
        if (worn == set) {
            return Tr.s("screen.dynamicvillages.mayor.theme.look_own_tip", "Villagers wear the %s picture.", ThemeSets.name(worn));
        }
        return Tr.s("screen.dynamicvillages.mayor.theme.look_fallback_tip",
                "%s has no picture for it yet,\nso villagers wear the %s one.", ThemeSets.name(set), ThemeSets.name(worn));
    }

    private Mark mark(VillagerPreview.Entry entry) {
        VillagerTheme from = VillagerPreview.changeOf(entry);
        // "Your look" shows only what the player changed: every picture there is worn.
        if (yourLook) return from != null ? Mark.BROUGHT_IN : Mark.NONE;
        if (set == VillagerTheme.current()) return from != null && from != set ? Mark.LEFT_OUT : Mark.WORN;
        if (from == set) return Mark.BROUGHT_IN;
        return preview.looksLike(entry, set) == preview.worn(entry) ? Mark.WORN : Mark.NONE;
    }

    /** The tile's hover line for its mark; null for none. */
    @Nullable
    private String markText(VillagerPreview.Entry entry, Mark mark) {
        return switch (mark) {
            case WORN -> Tr.s("screen.dynamicvillages.mayor.theme.mark_worn", "Villagers wear this picture now.");
            case LEFT_OUT -> Tr.s("screen.dynamicvillages.mayor.theme.mark_left_out",
                    "Left out: villagers wear\nthe %s picture.", ThemeSets.name(preview.worn(entry)));
            case BROUGHT_IN -> Tr.s("screen.dynamicvillages.mayor.theme.mark_brought_in",
                    "Brought into %s:\nvillagers wear this picture.", ThemeSets.name(VillagerTheme.current()));
            case NONE -> null;
        };
    }

    /**
     * On the set in use's page: Leave out, or Put back for a skin changed. On another set's page: Wear in (the set in
     * use), or Stop wearing for this set's picture brought in. An armor of the set in use can be given to all guards
     * while some wear another set's clothes, and stopped again.
     */
    private Action action(VillagerPreview.Entry entry) {
        VillagerTheme from = VillagerPreview.changeOf(entry);
        if (from == set) return Action.STOP_WEARING;
        if (set != VillagerTheme.current()) return Action.WEAR;
        if (from != null) return Action.PUT_BACK;
        return entry.armor() && VillagerPreview.clothesChanged(entry) ? Action.GIVE_TO_ALL : Action.LEAVE_OUT;
    }

    private static String actionLabel(Action action) {
        return switch (action) {
            case LEAVE_OUT -> Tr.s("screen.dynamicvillages.mayor.theme.leave_out", "Leave out");
            case PUT_BACK -> Tr.s("screen.dynamicvillages.mayor.theme.put_back", "Put back");
            case WEAR -> Tr.s("screen.dynamicvillages.mayor.theme.wear_in", "Wear in %s",
                    ThemeSets.name(VillagerTheme.current()));
            case STOP_WEARING -> Tr.s("screen.dynamicvillages.mayor.theme.stop_wearing", "Stop wearing");
            case GIVE_TO_ALL -> Tr.s("screen.dynamicvillages.mayor.theme.give_to_all", "Give to all");
        };
    }

    /** Why the button would change nothing for this skin now, as its hover text; null when it can be clicked. */
    @Nullable
    private String blocked(VillagerPreview.Entry entry, Action action) {
        VillagerTheme inUse = VillagerTheme.current();
        String classic = ThemeSets.name(VillagerTheme.CLASSIC);
        if (entry.armor()) {
            return action != Action.LEAVE_OUT || inUse != VillagerTheme.CLASSIC ? null
                    : Tr.s("screen.dynamicvillages.mayor.theme.armor_leave_out_classic_tip",
                            "This is the armor worn when\nanother is left out. Open another\nset to wear its armor.");
        }
        if (action == Action.LEAVE_OUT && inUse == VillagerTheme.CLASSIC) {
            return Tr.s("screen.dynamicvillages.mayor.theme.leave_out_classic_tip",
                    "Every skin falls back on its\n%s picture, so it can't\nbe left out. Open another set\nto wear one of its skins.", classic);
        }
        if (action == Action.LEAVE_OUT && !preview.paintedIn(entry, inUse)) {
            return Tr.s("screen.dynamicvillages.mayor.theme.leave_out_unpainted_tip",
                    "%s has no picture for this\nskin yet, so these villagers\nalready look %s.", ThemeSets.name(inUse), classic);
        }
        if (action == Action.WEAR && !preview.paintedIn(entry, set)) {
            return Tr.s("screen.dynamicvillages.mayor.theme.wear_unpainted_tip",
                    "%s has no picture for this\nskin yet, so there is\nnothing to wear.", ThemeSets.name(set));
        }
        if (action == Action.WEAR && VillagerPreview.changeOf(entry) == null && preview.worn(entry) == set) {
            return Tr.s("screen.dynamicvillages.mayor.theme.wear_already_tip",
                    "%s has no picture for this\nskin yet, so these villagers\nalready wear this one.", ThemeSets.name(inUse));
        }
        return null;
    }

    private Component[] actionTip(VillagerPreview.Entry entry, Action action) {
        String blocked = blocked(entry, action);
        if (blocked != null) return linesOf(blocked);
        if (entry.armor()) return armorActionTip(entry, action);
        String inUse = ThemeSets.name(VillagerTheme.current());
        Component[] lines = linesOf(switch (action) {
            case LEAVE_OUT -> Tr.s("screen.dynamicvillages.mayor.theme.leave_out_tip",
                    "Villagers with this skin wear\nthe %s picture instead.", ThemeSets.name(VillagerTheme.CLASSIC));
            case PUT_BACK -> Tr.s("screen.dynamicvillages.mayor.theme.put_back_tip",
                    "Villagers with this skin wear\nthe %s picture again.", inUse);
            case WEAR, GIVE_TO_ALL -> Tr.s("screen.dynamicvillages.mayor.theme.wear_in_tip",
                    "Villagers with this skin wear\nthis %s picture while\n%s is in use.", ThemeSets.name(set), inUse);
            case STOP_WEARING -> Tr.s("screen.dynamicvillages.mayor.theme.stop_wearing_tip",
                    "Villagers with this skin go\nback to the %s picture.", inUse);
        });
        VillagerPreview.Entry shared = sharedWith(entry);
        return shared == null ? lines : join(lines, linesOf(Tr.s("screen.dynamicvillages.mayor.theme.shared_tip",
                "%s wears this skin too.", shared.label())));
    }

    /** Another job and skin with the same picture (the captain wears Guard 1's), or null. */
    @Nullable
    private static VillagerPreview.Entry sharedWith(VillagerPreview.Entry entry) {
        String key = entry.skinKey();
        for (VillagerPreview.Entry other : VillagerPreview.ENTRIES) {
            if (!other.equals(entry) && other.skinKey().equals(key)) return other;
        }
        return null;
    }

    /** The button under the big villager was clicked: saves the change, and every villager in the world follows. */
    private void applyAction(VillagerPreview.Entry entry) {
        Action action = action(entry);
        if (blocked(entry, action) != null) return;
        ClientConfig.setSkinChange(VillagerTheme.current(), entry.skinKey(), switch (action) {
            case LEAVE_OUT -> VillagerTheme.CLASSIC;
            case WEAR -> set;
            // "Your look" may show the armor of a guard in another set's clothes: the one shown is given.
            case GIVE_TO_ALL -> yourLook ? preview.worn(entry) : set;
            case PUT_BACK, STOP_WEARING -> null;
        });
    }

    // ---------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------

    /**
     * Left clicks: Back closes the page; Use switches every villager to this set; Undo asks, then undoes the changes;
     * Skins and Armor switch the left side; a tile or an armor puts it on the stage; a material shows the armor in it;
     * the button under the big villager changes its skin or armor; the arrows step through them; a press on the big
     * villager starts turning it, a double click turns it back. False when nothing was hit.
     */
    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (set == null || button != 0) return false;
        follow();
        // A release missed while the game was not in front can leave this set: any new press clears it.
        turning = false;
        // Undo asks once: only the very next click, on Undo itself, undoes.
        boolean undoWasAsking = undoAsking();
        undoAskedMs = NO_PRESS;
        int y = top();
        if (inside(mouseX, mouseY, pageLeft() + CONTENT_X, y + BACK_Y, backW(), BACK_H)) {
            close();
            return true;
        }
        if (!yourLook && inside(mouseX, mouseY, useX(), y + HEADER_Y, useW(), ThemeSets.BUTTON_H)) {
            if (ThemeSets.useClicked(set, mouseX, mouseY, useX(), y + HEADER_Y, useW())) ClientConfig.setVillagerTheme(set);
            return true;
        }
        if (undoShown() && inside(mouseX, mouseY, undoX(), y + HEADER_Y, undoW(), ThemeSets.BUTTON_H)) {
            if (undoWasAsking) {
                ClientConfig.clearSkinChanges(set);
            } else {
                undoAskedMs = Util.getMillis();
            }
            return true;
        }
        Section clicked = sectionAt(mouseX, mouseY);
        if (clicked != null) {
            section = clicked;
            return true;
        }
        if (section == Section.ARMOR) {
            int armor = armorAt(mouseX, mouseY);
            VillagerPreview.Material material = materialAt(mouseX, mouseY);
            if (armor >= 0) shownArmor = armor;
            if (material != null) preview.showIn(material);
            if (armor >= 0 || material != null) return true;
        } else {
            int tile = tileAt(mouseX, mouseY);
            if (tile >= 0) {
                shown = tile;
                return true;
            }
        }
        int stageX = stageX();
        if (inside(mouseX, mouseY, stageX + 6, skinButtonY(), STAGE_W - 12, ThemeSets.BUTTON_H)) {
            applyAction(stageEntry());
            return true;
        }
        int rowY = bodyBottom() - pad() - ARROWS_UP;
        if (inside(mouseX, mouseY, stageX + 6, rowY, ARROW_W, ARROW_H)) {
            step(-1);
            return true;
        }
        if (inside(mouseX, mouseY, stageX + STAGE_W - 6 - ARROW_W, rowY, ARROW_W, ARROW_H)) {
            step(1);
            return true;
        }
        if (preview.working() && onVillager(mouseX, mouseY)) {
            long now = Util.getMillis();
            if (lastPressMs != NO_PRESS && now - lastPressMs < DOUBLE_CLICK_MS) {
                turn = VillagerPreview.SIDE_TURN;
                tilt = 0F;
                lastPressMs = NO_PRESS;
            } else {
                lastPressMs = now;
            }
            turning = true;
            return true;
        }
        return false;
    }

    /**
     * The mouse moved with the left button held: after a press on the big villager, sideways turns it all the way
     * round and up and down tips it. False otherwise.
     */
    boolean mouseDragged(double dragX, double dragY) {
        if (!turning) return false;
        // Dragging right brings its face round to the right; dragging down shows it from above.
        turn = Mth.wrapDegrees(turn - (float) dragX * DEGREES_PER_PIXEL);
        tilt = Mth.clamp(tilt + (float) dragY * DEGREES_PER_PIXEL, -MAX_TILT, MAX_TILT);
        if (dragX != 0 || dragY != 0) turnedOnce = true;
        return true;
    }

    /** The left button let go, wherever the mouse is: the villager stays turned as it is. True if it was being turned. */
    boolean mouseReleased() {
        boolean was = turning;
        turning = false;
        return was;
    }

    /** The wheel over the grid (its scrollbar too) moves it a row. */
    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (set == null || section != Section.SKINS || scrollY == 0) return false;
        if (!inside(mouseX, mouseY, gridX(), tilesTop(), stageX() - pad() - gridX(), tilesH())) return false;
        scrollRow = Mth.clamp(scrollRow + (scrollY < 0 ? 1 : -1), 0, maxScroll());
        return true;
    }
}
