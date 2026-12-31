package com.alex.test.ui.screen.mayor;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.LettersPayloads.Act;
import com.alex.test.network.LettersPayloads.Deed;
import com.alex.test.network.LettersPayloads.Person;
import com.alex.test.network.LettersPayloads.State;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.BoardPaint.GREEN;
import static com.alex.test.ui.screen.mayor.MayorLook.ACCENT;
import static com.alex.test.ui.screen.mayor.MayorLook.DENIED;
import static com.alex.test.ui.screen.mayor.MayorLook.MUTED;
import static com.alex.test.ui.screen.mayor.MayorLook.OUTER;
import static com.alex.test.ui.screen.mayor.MayorLook.PANEL;
import static com.alex.test.ui.screen.mayor.MayorLook.PANEL_BORDER;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW_HOVER;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW_SELECTED;
import static com.alex.test.ui.screen.mayor.MayorLook.TEXT;
import static com.alex.test.ui.screen.mayor.MayorLook.inside;

/**
 * The Village Board's window: its frame, the two tabs, the faces, the buttons and the clicks. The pages are
 * {@link BoardTree} (everybody the village can meet) and {@link BoardHire}. The server sends all it shows
 * ({@code LettersPayloads.State}); a click only asks. Where things go: {@link BoardLayout}; the words:
 * {@link LetterTexts}. What can be clicked is listed anew while drawing, so drawing and clicking cannot differ.
 */
public final class VillageBoardScreen extends Screen {

    private enum Page { PEOPLE, HIRE }

    /** The numbers in an open window are never older than this. */
    private static final int ASK_EVERY_TICKS = 40;
    private static final int NOTICE_TICKS = 100;
    /** No answer for this long: the village is gone or paused, and nothing here would work. */
    private static final int SILENT_TICKS = 120;
    /** A picture ends at the chest, this many of the villager's own pixels above the feet, and is never wider than the shoulders. */
    private static final float CHEST_PX = 19.5F;
    private static final float WIDE_PX = 14F;
    private static final float MOST_PX = 40.5F;
    private static final double REACH_SQR = 64.0;
    /** The second half of a double click would press what came in the button's place. */
    private static final long SETTLE_MS = 250L;
    /** Nothing more is asked while an answer is under way, but no longer than this. */
    private static final long ANSWER_MS = 1000L;

    private record Click(Box box, Runnable does) {}

    private final VillagerPreview faces = new VillagerPreview();
    private final List<Click> clicks = new ArrayList<>();
    private final BoardTree tree;
    private final BoardHire hire;
    private State state;
    private Page page = Page.PEOPLE;
    private String notice = "";
    private boolean noticeBad;
    private int noticeUntil;
    private int ticks;
    private long settled;
    private long answerBy;
    private int heardAt;
    private BoardLayout at;
    /** Smaller than 1 on a screen too small for the least window. */
    private float shrink = 1F;
    private int mouseX;
    private int mouseY;
    @Nullable private List<Component> hover;

    private VillageBoardScreen(State state) {
        super(Tr.c("screen.dynamicvillages.board.title", "Village Board"));
        this.state = state;
        this.tree = new BoardTree(this, state);
        this.hire = new BoardHire(this);
        see();
    }

    /** From the server. */
    public static void show(State state) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof VillageBoardScreen open && open.state.board().equals(state.board())) {
            open.take(state);
        } else if (state.open()) {
            minecraft.setScreen(new VillageBoardScreen(state));
        }
    }

    private void take(State now) {
        state = now;
        heardAt = ticks;
        see();
        // The numbers that come by themselves say nothing; the answer to a click does.
        if (now.notice().isEmpty()) return;
        answerBy = 0L;
        notice = now.notice();
        noticeBad = now.bad();
        noticeUntil = ticks + NOTICE_TICKS;
    }

    /** Newly opened jobs are shown once they are looked at, and the server is told as each one begins. */
    private void see() { if (page == Page.PEOPLE) tree.take(state); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        shrink = Math.min(1F, Math.min(width / (float) BoardLayout.LEAST_W, height / (float) BoardLayout.LEAST_H));
        at = new BoardLayout(Math.round(width / shrink), Math.round(height / shrink));
    }

    @Override
    public void tick() {
        ticks++;
        faces.tick();
        if (minecraft == null || minecraft.player == null || !minecraft.player.isAlive()
                || minecraft.player.distanceToSqr(state.board().getX() + 0.5, state.board().getY() + 0.5, state.board().getZ() + 0.5) > REACH_SQR) {
            onClose();
            return;
        }
        if (ticks - heardAt > SILENT_TICKS || minecraft.level != null && minecraft.level.isLoaded(state.board()) && !com.alex.test.block.VillageBoardBlock.isMain(minecraft.level.getBlockState(state.board()))) {
            onClose();
            return;
        }
        if (ticks % ASK_EVERY_TICKS == 0) ask(Deed.LOOK, "");
    }

    // ---------------------------------------------------------------------
    // For the pages
    // ---------------------------------------------------------------------

    State state() { return state; }

    BoardLayout at() { return at; }

    Font font() { return font; }

    int ticks() { return ticks; }

    Person person(Newcomer who) { return state.people().get(who.ordinal()); }

    void ask(Deed deed, String job) {
        Act act = new Act(state.board(), deed, job);
        if (deed == Deed.LOOK || deed == Deed.SEEN) PacketDistributor.sendToServer(act);
        else send(act);
    }

    private void send(Act act) {
        long now = net.minecraft.Util.getMillis();
        if (now < answerBy) return;
        answerBy = now + ANSWER_MS;
        notice = "";
        settle();
        PacketDistributor.sendToServer(act);
    }

    /** What lies under the mouse is about to change: no click for a moment. */
    void settle() { settled = net.minecraft.Util.getMillis() + SETTLE_MS; }

    /** {@code price}: what the button showed; the server never takes more. */
    void hire(UUID who, String job, int price) { send(new Act(state.board(), Deed.HIRE, job, who, price)); }

    boolean isOver(Box box) { return inside(mouseX, mouseY, box); }

    void click(Box box, Runnable does) { clicks.add(new Click(box, does)); }

    void hover(Component... lines) { hover = List.of(lines); }

    void hover(List<Component> lines) { hover = lines; }

    void button(GuiGraphics graphics, Box box, String label, boolean strong, boolean can, Runnable does) {
        boolean hovered = can && isOver(box);
        BoardPaint.box(graphics, box, !can ? 0xFF242824 : strong ? hovered ? 0xFF4E6F53 : ROW_SELECTED : hovered ? ROW_HOVER : 0xFF242824,
                can && (strong || hovered) ? ACCENT : PANEL_BORDER);
        BoardPaint.middle(graphics, label, box, box.y() + (box.h() - 8) / 2, !can ? 0xFF6E6E6E : strong || hovered ? TEXT : 0xFFD0D0D0);
        if (can) click(box, does);
    }

    /** The page's bottom line; what the last click did stands there first, all of it. */
    void drawFoot(GuiGraphics graphics, Runnable usual) {
        if (notice.isEmpty() || ticks >= noticeUntil) {
            usual.run();
            return;
        }
        Box foot = at.foot();
        int color = noticeBad ? DENIED : GREEN;
        if (font.width(notice) * BoardPaint.LEAST_TEXT <= foot.w()) {
            BoardPaint.text(graphics, notice, foot.x(), foot.y(), foot.w(), color);
        } else {
            BoardPaint.smallLines(graphics, notice, foot.x(), foot.bottom() - 11, foot.w(), 2, color);
        }
        if (isOver(foot)) hover(font.getSplitter().splitLines(notice, MayorLook.TIP_WRAP_W, net.minecraft.network.chat.Style.EMPTY)
                .stream().<Component>map(line -> Component.literal(line.getString())).toList());
    }

    interface Portrait { boolean draw(Box whole); }

    /** The villager who stands for a job: a newcomer in their own look, everybody else in the job's first. */
    @Nullable
    private static VillagerPreview.Entry entry(Profession job) {
        Newcomer who = Newcomer.forJob(job.name());
        if (who != null && who.look() > 0) return new VillagerPreview.Entry(job, who.look(), 2, false);
        for (VillagerPreview.Entry each : VillagerPreview.ENTRIES) if (each.job() == job && !each.armor()) return each;
        return null;
    }

    /** Head and shoulders of the job's villager; only a grey shape of them while nobody knows them. */
    void face(GuiGraphics graphics, Profession job, Box box, boolean shape, int back) {
        VillagerPreview.Entry shown = entry(job);
        bust(graphics, box, shape, back, whole -> shown != null && faces.drawStill(graphics, shown, whole.x(), whole.y(), whole.right(), whole.bottom(),
                VillagerPreview.SIDE_TURN), shown == null ? VillagerPreview.PERSON_PX : VillagerPreview.drawnHeightPx(shown),
                new ItemStack(VillagerJobManager.tokenItem(job)));
    }

    /** Somebody by their own UUID: a nomad, or a villager of this village without a job. */
    void person(GuiGraphics graphics, UUID id, boolean nomad, Box box, int back) {
        bust(graphics, box, false, back, whole -> faces.drawPerson(graphics, id, nomad, whole.x(), whole.y(), whole.right(), whole.bottom(),
                VillagerPreview.SIDE_TURN), VillagerPreview.PERSON_PX, new ItemStack(Items.NAME_TAG));
    }

    /** Where the whole villager goes so that head, hat and shoulders fill the box; {@link VillagerPreview} leaves some air round them. */
    private static Box whole(Box box, float heightPx) {
        // The room kept for a cone hat would leave a tiny face under one that is low: its tip may stick out.
        float shownPx = Math.min(heightPx, MOST_PX);
        float px = Math.min(box.h() / (shownPx + 0.5F - CHEST_PX), box.w() / WIDE_PX);
        int tall = Math.round(px * (heightPx + 1F) / 0.92F);
        int wide = Math.max(box.w(), tall);
        return new Box(box.x() + (box.w() - wide) / 2, Math.round(box.y() - 0.04F * tall - (0.5F + heightPx - shownPx) * px), wide, tall);
    }

    private void bust(GuiGraphics graphics, Box box, boolean shape, int back, Portrait portrait, float heightPx, ItemStack instead) {
        BoardPaint.fill(graphics, box, back);
        if (!shape) graphics.fillGradient(box.x(), box.y(), box.right(), box.bottom(), 0, 0x60000000);
        // The villager's own clip box is not shrunk with the window, so a shrunk window shows the token instead.
        boolean drawn = false;
        if (shrink == 1F && box.h() > 8) {
            graphics.enableScissor(box.x(), box.y(), box.right(), box.bottom());
            drawn = portrait.draw(whole(box, heightPx));
            graphics.disableScissor();
        }
        if (!drawn) BoardPaint.item(graphics, instead, box.x() + (box.w() - Math.min(16, box.w())) / 2F,
                box.y() + (box.h() - Math.min(16, box.h())) / 2F, Math.min(16, Math.min(box.w(), box.h())));
        // Grey over it, so clothes and hair keep no colour of their own.
        if (shape) BoardPaint.above(graphics, () -> BoardPaint.fill(graphics, box, 0xB8565B61));
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        clicks.clear();
        hover = null;
        this.mouseX = (int) (mouseX / shrink);
        this.mouseY = (int) (mouseY / shrink);
        graphics.pose().pushPose();
        graphics.pose().scale(shrink, shrink, 1F);
        Box window = at.window;
        BoardPaint.fill(graphics, new Box(window.x() - 2, window.y() - 2, window.w() + 4, window.h() + 4), OUTER);
        BoardPaint.fill(graphics, window, PANEL);
        drawHeader(graphics);
        if (page == Page.PEOPLE) tree.draw(graphics);
        else hire.draw(graphics);
        graphics.pose().popPose();
        if (hover == null) return;
        // Above the small marks, which lie higher than the faces under them.
        BoardPaint.above(graphics, () -> graphics.renderComponentTooltip(font, hover, mouseX, mouseY));
    }

    private void drawHeader(GuiGraphics graphics) {
        Page[] pages = Page.values();
        Item[] icons = {Items.WRITABLE_BOOK, Items.NAME_TAG};
        String[] names = {Tr.s("screen.dynamicvillages.board.people", "People"), Tr.s("screen.dynamicvillages.board.hire", "Hire")};
        int[] widths = new int[pages.length];
        for (int i = 0; i < pages.length; i++) widths[i] = Math.min(110, font.width(names[i]) + 30);
        for (int i = 0; i < pages.length; i++) {
            Box tab = at.tab(i, widths);
            boolean on = page == pages[i];
            BoardPaint.box(graphics, tab, on ? ROW_SELECTED : isOver(tab) ? ROW_HOVER : BoardTree.CARD, PANEL_BORDER);
            if (on) graphics.fill(tab.x() + 1, tab.bottom() - 3, tab.right() - 1, tab.bottom() - 1, ACCENT);
            BoardPaint.item(graphics, new ItemStack(icons[i]), tab.x() + 6, tab.y() + 3, 14);
            BoardPaint.text(graphics, names[i], tab.x() + 23, tab.y() + 6, tab.w() - 26, on ? TEXT : MUTED);
            Page target = pages[i];
            click(tab, () -> {
                page = target;
                see();
            });
        }
        int x = at.page.x(), y = at.window.y() + 9;
        graphics.renderFakeItem(new ItemStack(ModItems.VILLAGE_BOARD.get()), x, y - 5);
        String size = LetterTexts.size(state.size());
        int room = at.tab(0, widths).x() - 8 - (x + 21);
        int sizeW = Math.min(70, font.width(size));
        int nameW = BoardPaint.text(graphics, state.village(), x + 21, y, room - sizeW - 8, TEXT);
        BoardPaint.text(graphics, size, x + 21 + nameW + 8, y, sizeW, MUTED);
    }

    // ---------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (net.minecraft.Util.getMillis() < settled) return true;
        tree.skip();
        if (button == 0) {
            for (Click each : List.copyOf(clicks)) {
                if (!inside(mouseX / shrink, mouseY / shrink, each.box)) continue;
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1F));
                each.does.run();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && page == Page.HIRE && hire.closeList()) return true;
        // The inventory key closes, as in any window.
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
