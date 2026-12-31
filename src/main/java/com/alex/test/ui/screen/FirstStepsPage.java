package com.alex.test.ui.screen;

import com.alex.test.ClientConfig;
import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.client.JoinTips;
import com.alex.test.town.FirstStep;
import com.alex.test.ui.screen.GuidePages.Block;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.TEXT;

/**
 * The first page of the Mayor's Book's Guide tab: the village's first steps ({@link FirstStep}, ticked by the server
 * from the real village), the next three with why and how, "All steps" for the rest, and a tip under them. Drawn with
 * {@link GuidePages}' page pieces, so it scrolls and links as the guide's own pages do.
 */
public final class FirstStepsPage {

    private static final int SHOWN = 3;
    private static final int LINK = 0xFF9CCB9C;
    private static final int BUTTON_H = 14;

    private final GuidePages pages;
    private final Font font;
    private final int done;
    private final int fresh;
    /** The steps this list holds, as bits: all but the ones that cannot be done here and were not. */
    private final int listed;
    private final Runnable hide;
    private boolean all;

    /**
     * @param done  the steps done, as {@link FirstStep} bits
     * @param fresh the ones finished since the player last read the list: named on top
     * @param off   the ones that cannot be done as the village is set now (raids off): left out unless done before
     * @param hide  "Hide" was clicked
     */
    public FirstStepsPage(GuidePages pages, Font font, int done, int fresh, int off, boolean all, Runnable hide) {
        this.pages = pages;
        this.font = font;
        this.done = done;
        this.fresh = fresh;
        this.listed = FirstStep.ALL & ~(off & ~done);
        this.all = all;
        this.hide = hide;
    }

    public boolean showsAll() {
        return all;
    }

    public void render(GuiGraphics graphics, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        List<Block> blocks = new ArrayList<>();
        blocks.add(new Head());
        for (FirstStep step : FirstStep.values()) {
            if (!all && (fresh & step.bit()) != 0) blocks.add(new DoneRow(step));
        }
        int open = 0;
        for (FirstStep step : FirstStep.values()) {
            if ((listed & step.bit()) == 0) continue;
            boolean isDone = (done & step.bit()) != 0;
            if (isDone && all) blocks.add(new DoneRow(step));
            if (!isDone && (all || open < SHOWN)) blocks.add(new StepCard(step));
            if (!isDone) open++;
        }
        if (open == 0) {
            blocks.add(new Note(Tr.s("guide.dynamicvillages.steps.all_done",
                    "All done. Your village can look after itself now.")));
        }
        if (ClientConfig.showTips()) blocks.add(new Tip());
        pages.renderBlocks(graphics, blocks, left, top, right, bottom, mouseX, mouseY);
    }

    // ---------------------------------------------------------------------
    // The words
    // ---------------------------------------------------------------------

    public static ItemStack icon(FirstStep step) {
        return new ItemStack(switch (step) {
            case STORAGE -> ModItems.STORAGE_ROOM.get();
            case BEDS -> Items.RED_BED;
            case BOARD -> ModItems.VILLAGE_BOARD.get();
            case FARMER -> ModItems.FARMER_TOKEN.get();
            case COOK -> ModItems.COOK_TOKEN.get();
            case GUARD -> ModItems.GUARD_TOKEN.get();
            case TRADESMAN -> ModItems.TRADESMAN_TOKEN.get();
            case LEARNING -> ModItems.LIBRARY.get();
            case TAVERN -> ModItems.TAVERN.get();
            case RAID -> Items.CROSSBOW;
        });
    }

    public static String title(FirstStep step) {
        return switch (step) {
            case STORAGE -> Tr.s("guide.dynamicvillages.steps.storage", "Set up a storage room");
            case BEDS -> Tr.s("guide.dynamicvillages.steps.beds", "A bed for everyone");
            case BOARD -> Tr.s("guide.dynamicvillages.steps.board", "Put up the Village Board");
            case FARMER -> Tr.s("guide.dynamicvillages.steps.farmer", "Hire a Farmer");
            case COOK -> Tr.s("guide.dynamicvillages.steps.cook", "Hire a Cook");
            case GUARD -> Tr.s("guide.dynamicvillages.steps.guard", "Hire a Guard");
            case TRADESMAN -> Tr.s("guide.dynamicvillages.steps.tradesman", "Hire a Tradesman");
            case LEARNING -> Tr.s("guide.dynamicvillages.steps.learning", "Build a Library or a School");
            case TAVERN -> Tr.s("guide.dynamicvillages.steps.tavern", "Build a Tavern");
            case RAID -> Tr.s("guide.dynamicvillages.steps.raid", "Win your first raid");
        };
    }

    public static String why(FirstStep step) {
        return switch (step) {
            case STORAGE -> Tr.s("guide.dynamicvillages.steps.storage.why",
                    "Villagers keep what they make here and take what they need.");
            case BEDS -> Tr.s("guide.dynamicvillages.steps.beds.why",
                    "Everyone wants a home to sleep in at night.");
            case BOARD -> Tr.s("guide.dynamicvillages.steps.board.why",
                    "People who want to live here hang their letters on it, and the Mayor then sells the building they need.");
            case FARMER -> Tr.s("guide.dynamicvillages.steps.farmer.why",
                    "Plants and harvests the fields of your village.");
            case COOK -> Tr.s("guide.dynamicvillages.steps.cook.why",
                    "Turns the harvest into good meals.");
            case GUARD -> Tr.s("guide.dynamicvillages.steps.guard.why",
                    "Patrols the village and fights monsters.");
            case TRADESMAN -> Tr.s("guide.dynamicvillages.steps.tradesman.why",
                    "Sells spare goods to the visiting Merchant for emeralds.");
            case LEARNING -> Tr.s("guide.dynamicvillages.steps.learning.why",
                    "Villagers get cleverer from books: a Library for grown-ups, a School for children.");
            case TAVERN -> Tr.s("guide.dynamicvillages.steps.tavern.why",
                    "A place to spend the evening, for your villagers and for visitors.");
            case RAID -> Tr.s("guide.dynamicvillages.steps.raid.why",
                    "Every raid you win adds to the fame of your village.");
        };
    }

    public static String how(FirstStep step) {
        return switch (step) {
            case STORAGE -> Tr.s("guide.dynamicvillages.steps.storage.how",
                    "Buy a Storage token from the Mayor. Hang it in an item frame next to the door of a room with chests.");
            case BEDS -> Tr.s("guide.dynamicvillages.steps.beds.how",
                    "Buy a House token, put beds in a room and hang the token next to its door. Villagers pick a bed on their first night. A Builder can build the house for you: buy a Builder token, hold it and right click a villager.");
            case BOARD -> Tr.s("guide.dynamicvillages.steps.board.how",
                    "It lies in the gift chest of a new village, or the Mayor gives you one on the Overview. Place it inside your village and right click it.");
            case FARMER -> Tr.s("guide.dynamicvillages.steps.farmer.how",
                    "Buy a Farmer token, hold it and right click a villager.");
            case COOK -> Tr.s("guide.dynamicvillages.steps.cook.how",
                    "Build a Kitchen first: a room with a campfire and a crafting table, and its token next to the door. A campfire needs no fuel. Then give a villager a Cook token.");
            case GUARD -> Tr.s("guide.dynamicvillages.steps.guard.how",
                    "Buy a Guard token, hold it and right click a villager.");
            case TRADESMAN -> Tr.s("guide.dynamicvillages.steps.tradesman.how",
                    "Set up a Merchant Stall first, then give a villager a Tradesman token.");
            case LEARNING -> Tr.s("guide.dynamicvillages.steps.learning.how",
                    "A Library needs bookshelves and an enchanting table, a School a lectern and a Teacher. If the Mayor sells neither yet, invite Isolde (Library) or Edda (School) on the Village Board.");
            case TAVERN -> Tr.s("guide.dynamicvillages.steps.tavern.how",
                    "Build a room with a note block and some chairs, and hang a Tavern token next to its door.");
            case RAID -> Tr.s("guide.dynamicvillages.steps.raid.how",
                    "The Toller comes once your village has %s grown villagers. Listen for a bell at noon, have a few guards ready, and strike his bell while it hangs open.",
                    com.alex.test.village.raid.RaidManager.MIN_VILLAGERS);
        };
    }

    private static String wiki(FirstStep step) {
        return TownTopiaWiki.HOME + switch (step) {
            case STORAGE, BEDS, LEARNING, TAVERN -> "buildings/";
            case BOARD, FARMER, COOK, TRADESMAN -> "jobs/";
            case GUARD, RAID -> "defending-your-village/";
        };
    }

    // ---------------------------------------------------------------------
    // Page pieces
    // ---------------------------------------------------------------------

    private static void click(Runnable action) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        action.run();
    }

    /** "First steps", how many are done, the two buttons, and a bar with a piece for each step. */
    private final class Head extends Block {
        @Override int height(int width) { return BUTTON_H + 8; }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            int hideW = button(graphics, Tr.s("guide.dynamicvillages.steps.hide", "Hide"), x + width, y,
                    mouseX, mouseY, Tr.s("guide.dynamicvillages.steps.hide.tip",
                            "Hides these first steps.\nThe + button above brings them back."), hide);
            int allW = button(graphics, all ? Tr.s("guide.dynamicvillages.steps.next", "Next steps")
                            : Tr.s("guide.dynamicvillages.steps.all", "All steps"), x + width - hideW - 4, y,
                    mouseX, mouseY, null, () -> {
                        all = !all;
                        pages.toTop();
                    });
            int room = width - hideW - allW - 12;
            String heading = Tr.s("guide.dynamicvillages.steps.title", "First steps");
            Component bold = Component.literal(heading).withStyle(ChatFormatting.BOLD);
            graphics.drawString(font, bold, x, y + 3, GOLD, false);
            int count = Integer.bitCount(done & listed);
            int total = Integer.bitCount(listed);
            int countX = font.width(bold) + 8;
            graphics.drawString(font, StorageUi.trim(font, Tr.s("guide.dynamicvillages.steps.count", "%1$s of %2$s done",
                    count, total), room - countX), x + countX, y + 3, MUTED, false);
            for (int i = 0; i < total; i++) {
                int from = x + width * i / total;
                int to = x + width * (i + 1) / total - (i + 1 < total ? 2 : 0);
                graphics.fill(from, y + h - 4, to, y + h - 1, i < count ? ACCENT : PANEL_BORDER);
            }
        }

        /** A small button ending at {@code right}; gives its width. */
        private int button(GuiGraphics graphics, String label, int right, int y, int mouseX, int mouseY,
                           String tip, Runnable action) {
            int w = font.width(label) + 12;
            int x = right - w;
            boolean hover = pages.hovered(mouseX, mouseY, x, y, w, BUTTON_H);
            StorageUi.button(graphics, font, x, y, w, BUTTON_H, label, hover, true);
            pages.addButton(x, y, w, BUTTON_H, () -> click(action));
            if (hover && tip != null) pages.hoverText(tip);
            return w;
        }
    }

    /** A step still to do: what, why (grey) and how, with its wiki page at the title's end. */
    private final class StepCard extends Block {
        private static final int IN = 6;
        private static final int TEXT_X = IN + 16 + 8;
        private final FirstStep step;

        StepCard(FirstStep step) { this.step = step; }

        private int textW(int width) { return width - TEXT_X - IN; }

        @Override
        int height(int width) {
            return IN + 8 + 3 + GuidePages.linesHeight(pages.wrap(why(step), textW(width)).size())
                    + 3 + GuidePages.linesHeight(pages.wrap(how(step), textW(width)).size()) + IN;
        }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            StorageUi.row(graphics, x, y, width, h, false, false);
            graphics.renderFakeItem(icon(step), x + IN, y + h / 2 - 8);
            int tx = x + TEXT_X;
            int ty = y + IN;
            String link = Tr.s("guide.dynamicvillages.steps.wiki", "Wiki >");
            int linkW = font.width(link);
            int linkX = x + width - IN - linkW;
            boolean onLink = pages.hovered(mouseX, mouseY, linkX - 3, ty - 3, linkW + 6, 13);
            graphics.drawString(font, StorageUi.trim(font, title(step), linkX - tx - 6), tx, ty, GOLD, false);
            graphics.drawString(font, link, linkX, ty, onLink ? TEXT : LINK, false);
            pages.addLink(linkX - 3, ty - 3, linkW + 6, 13, wiki(step));
            if (onLink) pages.linkTooltip(wiki(step));
            ty += 11;
            List<FormattedCharSequence> why = pages.wrap(why(step), textW(width));
            pages.drawLines(graphics, why, tx, ty, MUTED);
            pages.drawLines(graphics, pages.wrap(how(step), textW(width)), tx,
                    ty + GuidePages.linesHeight(why.size()) + 3, TEXT);
        }
    }

    /** A finished step: a green tick and its name. */
    private final class DoneRow extends Block {
        private final FirstStep step;

        DoneRow(FirstStep step) { this.step = step; }

        @Override int height(int width) { return 16; }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            StorageUi.row(graphics, x, y, width, h, false, false);
            // The tick: three pixels down, five up.
            for (int i = 0; i < 3; i++) graphics.fill(x + 9 + i, y + 7 + i, x + 10 + i, y + 9 + i, ACCENT);
            for (int i = 0; i < 5; i++) graphics.fill(x + 12 + i, y + 8 - i, x + 13 + i, y + 10 - i, ACCENT);
            graphics.drawString(font, StorageUi.trim(font, Tr.s("guide.dynamicvillages.steps.done", "Done: %s",
                    title(step)), width - 36), x + 30, y + 4, LINK, false);
        }
    }

    private final class Note extends Block {
        private final String text;

        Note(String text) { this.text = text; }

        @Override int height(int width) { return GuidePages.linesHeight(pages.wrap(text, width).size()) + 4; }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            pages.drawLines(graphics, pages.wrap(text, width), x, y + 2, TEXT);
        }
    }

    /** One tip about the mod, another with a click (they used to come in chat on joining). */
    private final class Tip extends Block {
        private static final int IN = 6;

        private int textW(int width) { return width - 2 * IN; }

        @Override
        int height(int width) {
            return IN + 11 + GuidePages.linesHeight(pages.wrap(JoinTips.tip(), textW(width)).size()) + IN;
        }

        @Override
        void draw(GuiGraphics graphics, int x, int y, int width, int h, int mouseX, int mouseY) {
            StorageUi.row(graphics, x, y, width, h, false, false);
            graphics.drawString(font, Tr.s("guide.dynamicvillages.steps.tip", "Tip"), x + IN, y + IN, GOLD, false);
            String next = Tr.s("guide.dynamicvillages.steps.next_tip", "Another tip >");
            int nextW = font.width(next);
            int nextX = x + width - IN - nextW;
            boolean hover = pages.hovered(mouseX, mouseY, nextX - 3, y + 3, nextW + 6, 13);
            graphics.drawString(font, next, nextX, y + IN, hover ? TEXT : LINK, false);
            pages.addButton(nextX - 3, y + 3, nextW + 6, 13, () -> click(JoinTips::nextTip));
            pages.drawLines(graphics, pages.wrap(JoinTips.tip(), textW(width)), x + IN, y + IN + 11, MUTED);
        }
    }
}
