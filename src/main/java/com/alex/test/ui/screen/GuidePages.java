package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.DENIED;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.VIEW;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The guide's pages (Start, Builder, Wiki, Visitors, Mines) without a window round them: the TownTopia Guide
 * ({@link GuideBookScreen}) and the Mayor's Book (its Guide tab in ui/screen/mayor) both draw these, so the words live
 * once. The words are the {@code guide.dynamicvillages.*} lang lines.
 *
 * <p>Each page is a list of {@link Block}s stacked top to bottom; a page taller than the room it is given scrolls.
 * Links are {@link Hit}s recorded while drawing, so a click always matches what was drawn last frame. A link opens the
 * vanilla "open this link?" screen, which comes back to the window it was clicked in.
 */
public final class GuidePages {

    /** The pages, in the order of their buttons. */
    public enum Section { START, BUILDER, WIKI, VISITORS, MINES }

    /** Space between the room's edge and the cards. */
    private static final int PAD = 8;
    private static final int BLOCK_GAP = 6;
    private static final int LINE_H = 10;
    /** Width taken from the cards when the page scrolls: 2 px gap + the 4 px bar. */
    private static final int SCROLLBAR_SPACE = 6;
    private static final int WHEEL_STEP = 20;

    private static final int BUTTON = 0xFF3B4E3E;
    private static final int BUTTON_HOVER = 0xFF4E6F53;

    /** The recipe accepts any log, so the picture cycles through them once a second. */
    private static final Item[] LOGS = {Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.JUNGLE_LOG,
            Items.ACACIA_LOG, Items.DARK_OAK_LOG, Items.MANGROVE_LOG, Items.CHERRY_LOG};

    /** A clickable link or button drawn this frame, already cut to the visible part of the page. */
    private record Hit(int x, int y, int w, int h, @Nullable String url, @Nullable Runnable action) {}

    private final Font font;
    private final Map<Section, List<Block>> pages = new EnumMap<>(Section.class);
    private final List<Hit> hits = new ArrayList<>();
    /** A card above every page (why the Mayor's Book shows only the guide here); null for none. */
    @Nullable private final Block notice;
    /** The room the page has, as last drawn. */
    private int roomTop;
    private int roomBottom;
    private int scroll;
    private int maxScroll;
    /** Hover text found while drawing, for the window to draw last so nothing covers it. */
    @Nullable private List<FormattedCharSequence> tooltip;

    /** Made in a screen's init, so a language change shows up the next time it opens. */
    public GuidePages(Font font, @Nullable String notice) {
        this.font = font;
        this.notice = notice == null ? null
                : new Card("!", GOLD, new ItemStack(ModItems.MAYORS_BOOK.get()), notice, TEXT, null, false);
        pages.put(Section.START, List.of(
                new Heading(Tr.s("guide.dynamicvillages.title", "Two ways to start")),
                new Card("1", ACCENT, new ItemStack(Items.BELL),
                        Tr.s("guide.dynamicvillages.village", "Walk into a village. It becomes yours."),
                        TEXT, null, false),
                new Card("2", ACCENT, new ItemStack(ModItems.TOWN_HALL.get()),
                        Tr.s("guide.dynamicvillages.build",
                                "Build a house. Put an item frame next to the door with the Town Hall token "
                                        + "in it to found your village."),
                        TEXT, Tr.s("guide.dynamicvillages.recipe", "Recipe: 8 logs around a crafting table."), true),
                new Split(
                        new Card(null, 0, new ItemStack(Items.EMERALD),
                                Tr.s("guide.dynamicvillages.mayor", "Then visit the Mayor."), GOLD, null, false),
                        new LinkButton(new ItemStack(Items.BOOK),
                                Tr.s("guide.dynamicvillages.more", "More help on the wiki"), TownTopiaWiki.HOME)),
                // Letters 12-27: thirteen jobs wait, and the three ways to open one.
                new Heading(Tr.s("guide.dynamicvillages.letters.title", "New jobs and buildings")),
                new Card("1", ACCENT, new ItemStack(ModItems.VILLAGE_BOARD.get()),
                        Tr.s("guide.dynamicvillages.letters.board", "Put up the Village Board. People who know a job hang letters "
                                + "on it and say what they would like to find in your village. The Mayor then sells the building they ask for."),
                        TEXT, Tr.s("guide.dynamicvillages.letters.get", "It lies in the gift chest of a new village, or ask the Mayor."), false),
                new Card("2", ACCENT, new ItemStack(Items.PAPER),
                        Tr.s("guide.dynamicvillages.letters.invite", "Invite up to three of them, in any order. When everything they asked "
                                + "for is there, they walk in the next morning, show their work and open their job."),
                        TEXT, null, false),
                new Card("3", ACCENT, new ItemStack(Items.EMERALD),
                        Tr.s("guide.dynamicvillages.letters.pay", "No time for that? Pay once on the Village Board. The job is open "
                                + "right away and its building is for sale."),
                        TEXT, null, false),
                // Diary polish 12-28: nothing else tells that the villagers' window has a book in it.
                new Heading(Tr.s("guide.dynamicvillages.diary.title", "What your villagers write")),
                new Card(null, 0, new ItemStack(Items.WRITABLE_BOOK),
                        Tr.s("guide.dynamicvillages.diary.about", "Every villager keeps a diary. Right click one and open the tab with "
                                + "the book to read about its days, and what it needs from you."),
                        TEXT, null, false),
                // Storage plan 12-21 round 11: what to do once the storage rooms fill up.
                new Heading(Tr.s("guide.dynamicvillages.storage.title", "When storage fills up")),
                new Card(null, 0, new ItemStack(ModItems.DISCARD_BIN.get()),
                        Tr.s("guide.dynamicvillages.storage.bin", "Set a limit for an item on the Items tab of a storage room. "
                                + "Then place a Discard Bin in a storage room: at dawn the extras go in, and the next "
                                + "dawn they are thrown away."),
                        TEXT, Tr.s("guide.dynamicvillages.storage.recipe", "Recipe: a barrel and a lava bucket."), false),
                // Cleric 12-26: that the fallen can be saved, and what the stronger potions need, is told nowhere else at the start.
                new Heading(Tr.s("guide.dynamicvillages.hurt.title", "When somebody is hurt")),
                new Card("1", ACCENT, new ItemStack(ModItems.CLERIC_TOKEN.get()),
                        Tr.s("guide.dynamicvillages.hurt.cleric", "Hire a Cleric. In a fight it throws healing bottles and "
                                + "bandages your guards. It can even save someone who falls, if it reaches them in time."),
                        TEXT, Tr.s("guide.dynamicvillages.hurt.you", "You can do it too: right click them with a golden apple or a healing "
                                + "potion made in your village."), false),
                new Card("2", ACCENT, new ItemStack(ModItems.INFIRMARY.get()),
                        Tr.s("guide.dynamicvillages.hurt.infirmary", "Build an Infirmary: a room with a brewing stand, beds and "
                                + "a chest. Hurt villagers rest there, and you can order potions for yourself. If the Mayor sells no token yet, invite Brother Aldous on the Village Board."),
                        TEXT, null, false),
                new Card("3", ACCENT, new ItemStack(Items.NETHER_WART),
                        Tr.s("guide.dynamicvillages.hurt.wart", "Better potions need nether wart. Put down soul sand in the "
                                + "village and plant one wart on it. A Farmer fills the rest."),
                        TEXT, Tr.s("guide.dynamicvillages.hurt.peddler", "The Night Peddler sometimes sells both."), false),
                // Golems 12-30: four short cards. Who helps, the upgrades and the storage rules are told in their own windows.
                new Heading(Tr.s("guide.dynamicvillages.golems.title", "Golems of your own")),
                new Card("1", ACCENT, new ItemStack(ModItems.GOLEM_WORKSHOP.get()),
                        Tr.s("guide.dynamicvillages.golems.workshop", "Hang a Golem Workshop token on a wall or post. The 7 by 7 blocks "
                                + "in front of it are the yard. Put a stonecutter in it and keep a 3 by 3 floor free, with 4 blocks of air above."),
                        TEXT, Tr.s("guide.dynamicvillages.golems.invite", "The Mayor sells none yet? Invite Magda on the Village Board."), false),
                new Card("2", ACCENT, new ItemStack(ModItems.SCULPTOR_TOKEN.get()),
                        Tr.s("guide.dynamicvillages.golems.sculptor", "Hire a Golem Sculptor. It makes golems from the village's own goods "
                                + "and mends hurt ones. A Druid or a Mage wakes them."),
                        TEXT, Tr.s("guide.dynamicvillages.golems.yourself", "You can build one too, but only in the workshop."), false),
                new Card("3", ACCENT, new ItemStack(Items.IRON_BLOCK),
                        Tr.s("guide.dynamicvillages.golems.kinds", "Iron golems fight and carry the wounded to safety. Snow golems slow monsters and put out fires, but need a Mage. "
                                + "Copper golems carry goods and bring tools and lunch."),
                        TEXT, Tr.s("guide.dynamicvillages.golems.green", "Copper goes green and at last stands still. The Sculptor scrapes it "
                                + "clean, or you do with an axe."), false),
                new Card("4", ACCENT, new ItemStack(Items.ANVIL),
                        Tr.s("guide.dynamicvillages.golems.window", "Right click the workshop's token to pick who helps with the next golem, "
                                + "order upgrades and call a hurt golem to be mended."),
                        TEXT, null, false),
                new LinkButton(new ItemStack(Items.BOOK),
                        Tr.s("guide.dynamicvillages.golems.wiki", "All about golems on the wiki"), TownTopiaWiki.HOME + "golems/")));
        // Builder polish 12-28 (round 12): from the token to a placed order.
        pages.put(Section.BUILDER, List.of(
                new Heading(Tr.s("guide.dynamicvillages.builder.title", "Let the Builder build for you")),
                new Card("1", ACCENT, new ItemStack(ModItems.BUILDER_TOKEN.get()),
                        Tr.s("guide.dynamicvillages.builder.token", "Buy a Builder Token from the Mayor, hold it and right click "
                                + "a villager."),
                        TEXT, null, false),
                new Card("2", ACCENT, new ItemStack(Items.BOOKSHELF),
                        Tr.s("guide.dynamicvillages.builder.pick", "Right click the Builder and open the Builder's desk. The "
                                + "Themes tab has buildings ready to use. Blocks shows what one needs and what is missing, "
                                + "and lets you use another wood or color."),
                        TEXT, Tr.s("guide.dynamicvillages.builder.own", "The Build tab has your own files, and copies buildings you like."), false),
                new Card("3", ACCENT, new ItemStack(Items.FILLED_MAP),
                        Tr.s("guide.dynamicvillages.builder.place", "Press Show on map, click a free spot in your village and press "
                                + "Build. Or press Preview in world and see it where it will stand."),
                        TEXT, null, false),
                new Card("4", ACCENT, new ItemStack(Items.OAK_PLANKS),
                        Tr.s("guide.dynamicvillages.builder.blocks", "The Builder takes blocks from the village storage and makes many "
                                + "of the others: more of them with a stonecutter and a furnace in the storage room. Bring "
                                + "what is missing: right click the Builder with it in your hand, or give it at the desk. "
                                + "Logs do for everything made of wood."),
                        TEXT, Tr.s("guide.dynamicvillages.builder.projects", "The Projects tab says what an order waits for. Take "
                                + "the list gives you a book of the missing blocks. With Build without these the Builder leaves "
                                + "them out."), false),
                new Card("5", ACCENT, new ItemStack(Items.ITEM_FRAME),
                        Tr.s("guide.dynamicvillages.builder.token_slot", "A building counts once its token hangs in an item frame. Put "
                                + "the token in the order's slot on the Projects tab, and the Builder hangs it when done."),
                        TEXT, null, false)));
        pages.put(Section.WIKI, List.of(
                new Heading(Tr.s("guide.dynamicvillages.wiki.title", "The TownTopia Wiki")),
                new Text(Tr.s("guide.dynamicvillages.wiki.intro", "Click a page to open it in your browser."), MUTED),
                new LinkGrid(TownTopiaWiki.pages())));
        pages.put(Section.VISITORS, List.of(
                new Heading(Tr.s("guide.dynamicvillages.travelers.title", "Visitors")),
                new Card(null, 0, new ItemStack(Items.RED_BED),
                        Tr.s("guide.dynamicvillages.travelers.stay", "Merchants and nomads who come late may stay "
                                + "the night. They sleep in beds you put in the tavern, or camp by a small fire, "
                                + "and leave in the morning."), TEXT, null, false),
                new Card("!", DENIED, new ItemStack(Items.CAMPFIRE),
                        Tr.s("guide.dynamicvillages.travelers.fire", "Leave their fire alone. Break it and they "
                                + "leave upset, and nobody visits the next day."), TEXT, null, false)));
        pages.put(Section.MINES, List.of(
                new Heading(Tr.s("guide.dynamicvillages.ores.title", "Mines and ores")),
                new Text(Tr.s("guide.dynamicvillages.ores.intro", "A mine's ore follows its height, as in vanilla:"),
                        MUTED),
                new OreGrid(List.of(
                        new Ore(Items.COAL, Tr.s("guide.dynamicvillages.ores.coal", "Coal"),
                                Tr.s("guide.dynamicvillages.ores.coal.y", "Y 96 and up")),
                        new Ore(Items.RAW_COPPER, Tr.s("guide.dynamicvillages.ores.copper", "Copper"),
                                Tr.s("guide.dynamicvillages.ores.copper.y", "Y 48")),
                        new Ore(Items.RAW_IRON, Tr.s("guide.dynamicvillages.ores.iron", "Iron"),
                                Tr.s("guide.dynamicvillages.ores.iron.y", "Y 16")),
                        new Ore(Items.LAPIS_LAZULI, Tr.s("guide.dynamicvillages.ores.lapis", "Lapis"),
                                Tr.s("guide.dynamicvillages.ores.lapis.y", "Y 0")),
                        new Ore(Items.RAW_GOLD, Tr.s("guide.dynamicvillages.ores.gold", "Gold"),
                                Tr.s("guide.dynamicvillages.ores.gold.y", "Y -16")),
                        new Ore(Items.DIAMOND, Tr.s("guide.dynamicvillages.ores.diamond", "Diamond"),
                                Tr.s("guide.dynamicvillages.ores.diamond.y", "Y -58")))),
                new Card(null, 0, new ItemStack(Items.IRON_PICKAXE),
                        Tr.s("guide.dynamicvillages.ores.settings", "Dig shafts at the heights you need. Tell a "
                                + "miner which ores it wants in its settings."), TEXT, null, false)));
    }

    public static ItemStack icon(Section target) {
        return new ItemStack(switch (target) {
            case START -> ModItems.TOWN_HALL.get();
            case BUILDER -> Items.BRICKS;
            case WIKI -> Items.COMPASS;
            case VISITORS -> Items.CAMPFIRE;
            case MINES -> Items.IRON_PICKAXE;
        });
    }

    public static String label(Section target) {
        return switch (target) {
            case START -> Tr.s("guide.dynamicvillages.tab.start", "Start");
            case BUILDER -> Tr.s("guide.dynamicvillages.tab.builder", "Builder");
            case WIKI -> Tr.s("guide.dynamicvillages.tab.wiki", "Wiki");
            case VISITORS -> Tr.s("guide.dynamicvillages.tab.visitors", "Visitors");
            case MINES -> Tr.s("guide.dynamicvillages.tab.mines", "Mines");
        };
    }

    /** Draws a page inside this room and records its links; {@link #tooltip} is then what the mouse is on. */
    public void render(GuiGraphics graphics, Section section, int left, int top, int right, int bottom,
                       int mouseX, int mouseY) {
        List<Block> blocks = new ArrayList<>();
        if (notice != null) blocks.add(notice);
        blocks.addAll(pages.getOrDefault(section, List.of()));
        renderBlocks(graphics, blocks, left, top, right, bottom, mouseX, mouseY);
    }

    /** The same for a page made elsewhere ({@link FirstStepsPage}). */
    void renderBlocks(GuiGraphics graphics, List<Block> blocks, int left, int top, int right, int bottom,
                      int mouseX, int mouseY) {
        hits.clear();
        tooltip = null;
        roomTop = top;
        roomBottom = bottom;
        int viewTop = top + PAD;
        int visible = bottom - PAD - viewTop;
        int width = right - left - 2 * PAD;
        int total = totalHeight(blocks, width);
        boolean scrolls = total > visible;
        if (scrolls) {
            width -= SCROLLBAR_SPACE;
            total = totalHeight(blocks, width);
        }
        maxScroll = Math.max(0, total - visible);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        int x = left + PAD;
        int y = viewTop - scroll;
        graphics.enableScissor(left, top, right, bottom);
        for (Block block : blocks) {
            int blockH = block.height(width);
            if (y + blockH > top && y < bottom) block.draw(graphics, x, y, width, blockH, mouseX, mouseY);
            y += blockH + BLOCK_GAP;
        }
        graphics.disableScissor();
        if (scrolls) StorageUi.scrollbar(graphics, x + width + 2, viewTop, visible, scroll, maxScroll, visible);
    }

    @Nullable
    public List<FormattedCharSequence> tooltip() {
        return tooltip;
    }

    /** A link of the page drawn last; {@code from} is the window the browser question comes back to. */
    public boolean mouseClicked(Screen from, double mouseX, double mouseY) {
        for (Hit hit : hits) {
            if (inside(mouseX, mouseY, hit.x(), hit.y(), hit.w(), hit.h())) {
                if (hit.action() != null) hit.action().run();
                else TownTopiaWiki.open(from, hit.url());
                return true;
            }
        }
        return false;
    }

    public boolean mouseScrolled(double scrollY) {
        if (maxScroll <= 0) return false;
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.round(scrollY * WHEEL_STEP)));
        return true;
    }

    /** Keeps the place of the pages this one replaces (a resized window, or back from the browser question). */
    public void scrollLike(@Nullable GuidePages before) {
        if (before != null) scroll = before.scroll;
    }

    /** Another page was opened: it starts at its top. */
    public void toTop() {
        scroll = 0;
    }

    private static int totalHeight(List<Block> blocks, int width) {
        int total = 0;
        for (Block block : blocks) total += block.height(width);
        return total + Math.max(0, blocks.size() - 1) * BLOCK_GAP;
    }

    /** Under the mouse and inside the page's room, so a card scrolled out of sight is not hovered. */
    boolean hovered(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseY >= roomTop && mouseY < roomBottom && inside(mouseX, mouseY, x, y, w, h);
    }

    void addLink(int x, int y, int w, int h, String url) {
        addHit(x, y, w, h, url, null);
    }

    /** A button on the page: it does this instead of opening the wiki. */
    void addButton(int x, int y, int w, int h, Runnable action) {
        addHit(x, y, w, h, null, action);
    }

    private void addHit(int x, int y, int w, int h, @Nullable String url, @Nullable Runnable action) {
        int top = Math.max(y, roomTop);
        int bottom = Math.min(y + h, roomBottom);
        if (bottom > top) hits.add(new Hit(x, top, w, bottom - top, url, action));
    }

    void linkTooltip(String url) {
        tooltip = TownTopiaWiki.tooltip(url);
    }

    /** Hover text of a page piece, one line for each {@code \n}. */
    void hoverText(String text) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (String line : text.split("\n")) lines.add(Component.literal(line).getVisualOrderText());
        tooltip = lines;
    }

    List<FormattedCharSequence> wrap(String text, int width) {
        return font.split(FormattedText.of(text), Math.max(20, width));
    }

    static int linesHeight(int lines) {
        return lines <= 0 ? 0 : lines * LINE_H - 2;
    }

    void drawLines(GuiGraphics graphics, List<FormattedCharSequence> lines, int x, int y, int color) {
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), x, y + i * LINE_H, color, false);
        }
    }

    // ---------------------------------------------------------------------
    // Page pieces
    // ---------------------------------------------------------------------

    /** One piece of a page. {@code h} in draw is the height it was given, at least {@link #height}. */
    abstract static class Block {
        abstract int height(int width);

        abstract void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY);
    }

    /** Bold gold title with a thin line under it. */
    private final class Heading extends Block {
        private final String text;

        Heading(String text) { this.text = text; }

        @Override int height(int width) { return 13; }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            graphics.drawString(font, Component.literal(text).withStyle(ChatFormatting.BOLD), x, y, GOLD, false);
            graphics.fill(x, y + 12, x + width, y + 13, PANEL_BORDER);
        }
    }

    /** Plain wrapped text. */
    private final class Text extends Block {
        private final String text;
        private final int color;

        Text(String text, int color) {
            this.text = text;
            this.color = color;
        }

        @Override int height(int width) { return linesHeight(wrap(text, width).size()); }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            drawLines(graphics, wrap(text, width), x, y, color);
        }
    }

    /**
     * A bordered card: an optional badge (step number, or "!" in red), an item icon
     * and wrapped text, with an optional muted note under it and, for the Town Hall
     * step, the crafting recipe drawn on the right.
     */
    private final class Card extends Block {
        private static final int IN = 6;
        private static final int BADGE = 14;
        private static final int RECIPE_W = 98;
        private static final int RECIPE_H = 54;

        @Nullable private final String badge;
        private final int badgeColor;
        private final ItemStack icon;
        private final String text;
        private final int textColor;
        @Nullable private final String note;
        private final boolean recipe;

        Card(@Nullable String badge, int badgeColor, ItemStack icon, String text, int textColor,
             @Nullable String note, boolean recipe) {
            this.badge = badge;
            this.badgeColor = badgeColor;
            this.icon = icon;
            this.text = text;
            this.textColor = textColor;
            this.note = note;
            this.recipe = recipe;
        }

        private int textOffset() { return IN + (badge != null ? BADGE + 6 : 0) + 16 + 8; }
        private int textW(int width) { return width - textOffset() - IN - (recipe ? RECIPE_W + 8 : 0); }

        private int textBlockH(int width) {
            int textH = linesHeight(wrap(text, textW(width)).size());
            if (note == null) return textH;
            return textH + 4 + linesHeight(wrap(note, textW(width)).size());
        }

        @Override
        int height(int width) {
            return IN + Math.max(Math.max(16, textBlockH(width)), recipe ? RECIPE_H : 0) + IN;
        }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            StorageUi.row(graphics, x, y, width, h, false, false);
            int mid = y + h / 2;
            int cx = x + IN;
            if (badge != null) {
                int by = mid - BADGE / 2;
                graphics.fill(cx, by, cx + BADGE, by + BADGE, badgeColor);
                graphics.fill(cx + 1, by + 1, cx + BADGE - 1, by + BADGE - 1, darker(badgeColor));
                graphics.drawString(font, badge, cx + (BADGE + 1 - font.width(badge)) / 2, by + 3, TEXT, false);
                cx += BADGE + 6;
            }
            graphics.renderFakeItem(icon, cx, mid - 8);

            int tw = textW(width);
            List<FormattedCharSequence> lines = wrap(text, tw);
            int ty = mid - textBlockH(width) / 2;
            drawLines(graphics, lines, x + textOffset(), ty, textColor);
            if (note != null) {
                drawLines(graphics, wrap(note, tw), x + textOffset(), ty + linesHeight(lines.size()) + 4, MUTED);
            }
            if (recipe) drawRecipe(graphics, x + width - IN - RECIPE_W, mid - RECIPE_H / 2, mouseX, mouseY);
        }

        /** 8 logs around a crafting table, an arrow, and the Town Hall in a gold slot. */
        private void drawRecipe(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
            ItemStack log = new ItemStack(LOGS[(int) (Util.getMillis() / 1000L % LOGS.length)]);
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    boolean table = row == 1 && col == 1;
                    ItemStack stack = table ? new ItemStack(Items.CRAFTING_TABLE) : log;
                    int sx = x + col * 18;
                    int sy = y + row * 18;
                    slot(graphics, sx, sy, 18, PANEL_BORDER);
                    graphics.renderFakeItem(stack, sx + 1, sy + 1);
                    if (hovered(mouseX, mouseY, sx, sy, 18, 18)) {
                        tooltip = table ? List.of(stack.getHoverName().getVisualOrderText()) : List.of(
                                stack.getHoverName().getVisualOrderText(),
                                Component.literal(Tr.s("guide.dynamicvillages.recipe.any_log", "Any kind of log works."))
                                        .withStyle(ChatFormatting.GRAY).getVisualOrderText());
                    }
                }
            }
            int ax = x + 54 + 5;
            int ay = y + RECIPE_H / 2;
            graphics.fill(ax, ay - 1, ax + 7, ay + 1, MUTED);
            for (int i = 0; i < 5; i++) graphics.fill(ax + 7 + i, ay - 5 + i, ax + 8 + i, ay + 5 - i, MUTED);
            int ox = x + RECIPE_W - 22;
            int oy = ay - 11;
            ItemStack result = new ItemStack(ModItems.TOWN_HALL.get());
            slot(graphics, ox, oy, 22, GOLD);
            graphics.renderFakeItem(result, ox + 3, oy + 3);
            if (hovered(mouseX, mouseY, ox, oy, 22, 22)) tooltip = List.of(result.getHoverName().getVisualOrderText());
        }
    }

    private static void slot(GuiGraphics graphics, int x, int y, int size, int border) {
        graphics.fill(x, y, x + size, y + size, border);
        graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, VIEW);
    }

    /** Half as bright: the inside of a badge under its coloured rim. */
    private static int darker(int color) {
        return 0xFF000000 | ((color >> 1) & 0x7F7F7F);
    }

    /** Two pieces side by side; the right one is as wide as it asks to be. */
    private final class Split extends Block {
        private final Block left;
        private final LinkButton right;

        Split(Block left, LinkButton right) {
            this.left = left;
            this.right = right;
        }

        private int leftW(int width) { return width - right.preferredWidth() - BLOCK_GAP; }

        @Override
        int height(int width) {
            return Math.max(left.height(leftW(width)), right.height(right.preferredWidth()));
        }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            int leftW = leftW(width);
            left.draw(graphics, x, y, leftW, h, mouseX, mouseY);
            right.draw(graphics, x + leftW + BLOCK_GAP, y, width - leftW - BLOCK_GAP, h, mouseX, mouseY);
        }
    }

    /** A green button with an icon that opens a wiki page. */
    private final class LinkButton extends Block {
        private final ItemStack icon;
        private final String label;
        private final String url;

        LinkButton(ItemStack icon, String label, String url) {
            this.icon = icon;
            this.label = label;
            this.url = url;
        }

        int preferredWidth() { return 6 + 16 + 6 + font.width(label) + 10; }

        @Override int height(int width) { return 24; }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            boolean hover = hovered(mouseX, mouseY, x, y, width, h);
            graphics.fill(x, y, x + width, y + h, ACCENT);
            graphics.fill(x + 1, y + 1, x + width - 1, y + h - 1, hover ? BUTTON_HOVER : BUTTON);
            graphics.renderFakeItem(icon, x + 6, y + h / 2 - 8);
            graphics.drawString(font, StorageUi.trim(font, label, width - 38), x + 28, y + h / 2 - 4, TEXT, false);
            addLink(x, y, width, h, url);
            if (hover) linkTooltip(url);
        }
    }

    /** The wiki's pages as two columns of clickable cards, the same as the Mayor's Wiki view. */
    private final class LinkGrid extends Block {
        private final List<TownTopiaWiki.Page> links;

        LinkGrid(List<TownTopiaWiki.Page> links) { this.links = links; }

        @Override int height(int width) { return TownTopiaWiki.gridHeight(links.size()); }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            int cellW = (width - TownTopiaWiki.CARD_GAP) / 2;
            for (int i = 0; i < links.size(); i++) {
                TownTopiaWiki.Page link = links.get(i);
                int cx = x + (i % 2) * (cellW + TownTopiaWiki.CARD_GAP);
                int cy = y + (i / 2) * (TownTopiaWiki.CARD_H + TownTopiaWiki.CARD_GAP);
                boolean hover = hovered(mouseX, mouseY, cx, cy, cellW, TownTopiaWiki.CARD_H);
                TownTopiaWiki.drawCard(graphics, font, link, cx, cy, cellW, hover);
                addLink(cx, cy, cellW, TownTopiaWiki.CARD_H, link.url());
                if (hover) linkTooltip(link.url());
            }
        }
    }

    private record Ore(Item icon, String name, String height) {}

    /** Ores in three columns: icon, name, and the height in gold. */
    private final class OreGrid extends Block {
        private static final int COLUMNS = 3;
        private static final int CELL_H = 24;
        private static final int GAP = 4;
        private final List<Ore> ores;

        OreGrid(List<Ore> ores) { this.ores = ores; }

        @Override
        int height(int width) {
            int rows = (ores.size() + COLUMNS - 1) / COLUMNS;
            return rows * (CELL_H + GAP) - GAP;
        }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            int cellW = (width - (COLUMNS - 1) * GAP) / COLUMNS;
            for (int i = 0; i < ores.size(); i++) {
                Ore ore = ores.get(i);
                int cx = x + (i % COLUMNS) * (cellW + GAP);
                int cy = y + (i / COLUMNS) * (CELL_H + GAP);
                StorageUi.row(graphics, cx, cy, cellW, CELL_H, false, false);
                graphics.renderFakeItem(new ItemStack(ore.icon()), cx + 4, cy + 4);
                graphics.drawString(font, StorageUi.trim(font, ore.name(), cellW - 28), cx + 24, cy + 3, TEXT, false);
                graphics.drawString(font, StorageUi.trim(font, ore.height(), cellW - 28), cx + 24, cy + 13, GOLD, false);
            }
        }
    }
}
