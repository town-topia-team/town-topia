package com.alex.test.ui.screen.mayor;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.LettersPayloads.Act;
import com.alex.test.network.LettersPayloads.Applicant;
import com.alex.test.network.LettersPayloads.Deed;
import com.alex.test.network.LettersPayloads.Person;
import com.alex.test.network.LettersPayloads.Pin;
import com.alex.test.network.LettersPayloads.State;
import com.alex.test.network.LettersPayloads.WishLine;
import com.alex.test.town.FirstStep;
import com.alex.test.ui.screen.FirstStepsPage;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.brain.PersonalityTraits;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.MayorLook.ACCENT;
import static com.alex.test.ui.screen.mayor.MayorLook.DENIED;
import static com.alex.test.ui.screen.mayor.MayorLook.GOLD;
import static com.alex.test.ui.screen.mayor.MayorLook.MUTED;
import static com.alex.test.ui.screen.mayor.MayorLook.PANEL;
import static com.alex.test.ui.screen.mayor.MayorLook.PANEL_BORDER;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW_HOVER;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW_SELECTED;
import static com.alex.test.ui.screen.mayor.MayorLook.TEXT;
import static com.alex.test.ui.screen.mayor.MayorLook.inside;
import static com.alex.test.ui.screen.mayor.MayorLook.linesOf;

/**
 * The Village Board's window: the letters that hang there, one letter, the album of everybody, and hiring. The server
 * sends all it shows ({@code LettersPayloads.State}); a click only asks. Where things go: {@link BoardLayout}; the
 * words: {@link LetterTexts}. What can be clicked is listed anew while drawing, so drawing and clicking cannot differ.
 */
public final class VillageBoardScreen extends Screen {

    private enum Page { LETTERS, ALBUM, HIRE, LETTER, STEP }

    private static final int GREEN = 0xFF8FD096;
    private static final int CLOTH = 0xFF211810;
    private static final int CLOTH_EDGE = 0xFF5A3D22;
    private static final int FACE = 0xFF43372B;
    private static final int FACE_DARK = 0xFF524536;
    /** The block's own posts, beams and the ends of its beams. */
    private static final ResourceLocation POST = ResourceLocation.withDefaultNamespace("textures/block/dark_oak_log.png");
    private static final ResourceLocation BEAM = ResourceLocation.withDefaultNamespace("textures/block/stripped_spruce_log.png");
    private static final ResourceLocation BEAM_END = ResourceLocation.withDefaultNamespace("textures/block/stripped_spruce_log_top.png");
    /** The numbers in an open window are never older than this. */
    private static final int ASK_EVERY_TICKS = 40;
    /** "Are you sure?" waits this long for the second click. */
    private static final int SURE_TICKS = 100;
    private static final int NOTICE_TICKS = 100;
    /** Head and shoulders are this part of a whole villager, hat and all. */
    private static final float BUST = 0.46F;
    private static final double REACH_SQR = 81.0;

    /** The album's order: who is there from the start, then the thirteen, cheapest first. */
    private static final List<Profession> ALBUM = album();

    private static List<Profession> album() {
        List<Profession> out = new ArrayList<>(List.of(Profession.FARMER, Profession.LUMBERJACK, Profession.MINER,
                Profession.BUILDER, Profession.COOK, Profession.GUARD, Profession.TRADESMAN));
        for (Newcomer who : Newcomer.values()) out.add(Profession.valueOf(who.name()));
        return List.copyOf(out);
    }

    private record Click(Box box, Runnable does) {}

    private final VillagerPreview faces = new VillagerPreview();
    private final List<Click> clicks = new ArrayList<>();
    private State state;
    private Page page = Page.LETTERS;
    private Page backTo = Page.LETTERS;
    private Newcomer reading = Newcomer.BLACKSMITH;
    private Profession picked;
    private int pin;
    private boolean choosing;
    @Nullable private Newcomer sure;
    private int sureUntil;
    private String notice = "";
    private boolean noticeBad;
    private int noticeUntil;
    private int ticks;
    private BoardLayout at;
    /** Smaller than 1 on a screen too small for the least window. */
    private float shrink = 1F;
    @Nullable private List<Component> hover;

    private VillageBoardScreen(State state) {
        super(Tr.c("screen.dynamicvillages.board.title", "Village Board"));
        this.state = state;
        this.picked = firstToShow(state);
        if (state.people().stream().noneMatch(Person::letter)) page = Page.ALBUM;
    }

    /** The first letter's writer, else the first person not met. */
    private static Profession firstToShow(State state) {
        for (Person one : state.people()) if (one.letter()) return Profession.valueOf(one.who().name());
        for (Person one : state.people()) if (!one.met()) return Profession.valueOf(one.who().name());
        return Profession.FARMER;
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
        pin = Math.min(pin, Math.max(0, now.pins().size() - 1));
        if (!now.notice().isEmpty()) {
            notice = now.notice();
            noticeBad = now.bad();
            noticeUntil = ticks + NOTICE_TICKS;
        }
    }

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
        if (sure != null && ticks > sureUntil) sure = null;
        if (minecraft == null || minecraft.player == null || !minecraft.player.isAlive()
                || minecraft.player.distanceToSqr(state.board().getX() + 0.5, state.board().getY() + 0.5, state.board().getZ() + 0.5) > REACH_SQR) {
            onClose();
            return;
        }
        if (ticks % ASK_EVERY_TICKS == 0) ask(Deed.LOOK, "");
    }

    private void ask(Deed deed, String job) { PacketDistributor.sendToServer(new Act(state.board(), deed, job)); }

    private void ask(Deed deed, String job, UUID nomad) {
        PacketDistributor.sendToServer(new Act(state.board(), deed, job, nomad));
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        clicks.clear();
        hover = null;
        int mx = (int) (mouseX / shrink), my = (int) (mouseY / shrink);
        graphics.pose().pushPose();
        graphics.pose().scale(shrink, shrink, 1F);
        drawFrame(graphics);
        drawHeader(graphics);
        if (page == Page.LETTERS || page == Page.ALBUM || page == Page.HIRE) drawTabs(graphics, mx, my);
        switch (page) {
            case LETTERS -> drawLetters(graphics, mx, my);
            case ALBUM -> drawAlbum(graphics, mx, my);
            case HIRE -> drawHire(graphics, mx, my);
            case LETTER -> drawLetter(graphics, mx, my);
            case STEP -> drawStep(graphics, mx, my);
        }
        graphics.pose().popPose();
        if (hover == null) return;
        // Above the album's small letters, which lie higher than the faces under them.
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, 250F);
        graphics.renderComponentTooltip(font, hover, mouseX, mouseY);
        graphics.pose().popPose();
    }

    private void drawFrame(GuiGraphics graphics) {
        Box wood = at.frame();
        Box in = at.inner;
        int thick = BoardLayout.FRAME;
        // Two dark posts, a light beam over and under them, and the beams' sawn ends sticking out a little.
        graphics.blit(POST, wood.x(), wood.y(), 0, 0, thick, wood.h(), 16, 16);
        graphics.blit(POST, wood.right() - thick, wood.y(), 0, 0, thick, wood.h(), 16, 16);
        for (int y : new int[] {wood.y(), wood.bottom() - thick}) {
            graphics.pose().pushPose();
            graphics.pose().translate(wood.x(), y + thick, 0F);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(-90F));
            graphics.blit(BEAM, 0, 0, 0, 0, thick, wood.w(), 16, 16);
            graphics.pose().popPose();
            graphics.fill(wood.x(), y, wood.right(), y + 1, 0x40FFFFFF);
            graphics.fill(wood.x(), y + thick - 1, wood.right(), y + thick, 0x70000000);
            for (int x : new int[] {wood.x() - 2, wood.right() + 2 - thick - 2}) {
                graphics.fill(x, y - 1, x + thick + 2, y + thick + 1, 0xFF2A1A0C);
                graphics.blit(BEAM_END, x + 1, y, 3, 3, thick, thick, 16, 16);
            }
        }
        ring(graphics, in, 3, 0xFF1A0F06);
        ring(graphics, in, 2, CLOTH_EDGE);
        ring(graphics, in, 1, 0xFF080808);
        graphics.fill(in.x(), in.y(), in.right(), in.bottom(), PANEL);
        Box cloth = at.cloth();
        graphics.fill(cloth.x(), cloth.y(), cloth.right(), cloth.bottom(), CLOTH);
    }

    private static void ring(GuiGraphics graphics, Box in, int out, int color) {
        graphics.fill(in.x() - out, in.y() - out, in.right() + out, in.bottom() + out, color);
    }

    private void drawHeader(GuiGraphics graphics) {
        Box in = at.inner;
        int y = in.y() + 7;
        graphics.renderFakeItem(new ItemStack(ModItems.VILLAGE_BOARD.get()), in.x() + 9, y - 4);
        String size = LetterTexts.size(state.size());
        int sizeX = in.right() - 9 - font.width(size);
        graphics.drawString(font, size, sizeX, y, GOLD, false);
        graphics.renderFakeItem(new ItemStack(Items.BELL), sizeX - 19, y - 4);
        int x = in.x() + 29;
        // What the last click did stands where "Village Board" does.
        boolean fresh = !notice.isEmpty() && ticks < noticeUntil;
        String name = MayorLook.trim(state.village(), 110);
        graphics.drawString(font, name, x, y, TEXT, false);
        int room = sizeX - 24 - (x + font.width(name) + 8);
        String beside = fresh ? notice : title.getString();
        graphics.drawString(font, MayorLook.trim(beside, room), x + font.width(name) + 8, y,
                fresh ? noticeBad ? DENIED : GREEN : MUTED, false);
        if (fresh && font.width(beside) > room) hover = List.of(Component.literal(notice));
    }

    private void drawTabs(GuiGraphics graphics, int mx, int my) {
        Page[] pages = {Page.LETTERS, Page.ALBUM, Page.HIRE};
        Item[] icons = {Items.PAPER, Items.WRITABLE_BOOK, Items.NAME_TAG};
        String[] names = {Tr.s("screen.dynamicvillages.board.letters", "Letters"),
                Tr.s("screen.dynamicvillages.board.album", "Album"), Tr.s("screen.dynamicvillages.board.hire", "Hire")};
        for (int i = 0; i < 3; i++) {
            Box tab = at.tab(i);
            boolean on = page == pages[i];
            box(graphics, tab, on ? ROW_SELECTED : inside(mx, my, tab) ? ROW_HOVER : ROW, PANEL_BORDER);
            if (on) graphics.fill(tab.x() + 1, tab.bottom() - 3, tab.right() - 1, tab.bottom() - 1, ACCENT);
            int x = tab.x() + (tab.w() - font.width(names[i]) - 20) / 2;
            graphics.renderFakeItem(new ItemStack(icons[i]), x, tab.y() + 1);
            graphics.drawString(font, names[i], x + 20, tab.y() + 5, on ? TEXT : MUTED, false);
            Page target = pages[i];
            click(tab, () -> {
                page = target;
                choosing = false;
            });
        }
    }

    // --- letters ----------------------------------------------------------------------------------------------------

    private void drawLetters(GuiGraphics graphics, int mx, int my) {
        List<Person> writers = state.people().stream().filter(Person::letter).toList();
        // Who could still write: a place beyond them stays empty, so it promises nothing.
        long others = state.people().stream().filter(one -> !one.met() && !one.letter() && !one.invited() && !one.here()).count();
        for (int i = 0; i < 3; i++) {
            Box card = at.letterCard(i);
            if (i >= writers.size()) {
                dashed(graphics, card);
                String text = i - writers.size() >= others ? Tr.s("screen.dynamicvillages.board.nobody_left", "Nobody else is looking for a village now.")
                        : i > 0 ? Tr.s("screen.dynamicvillages.board.place_free", "The next letter comes in the morning.")
                        : Tr.s("screen.dynamicvillages.board.no_letters", "No letters now.");
                paragraph(graphics, text, card.x() + 8, card.y() + card.h() / 2 - 14, card.w() - 16, 4, MUTED, true);
                continue;
            }
            Person writer = writers.get(i);
            Newcomer who = writer.who();
            box(graphics, card, ROW, PANEL_BORDER);
            face(graphics, job(who), at.letterFace(i), false);
            seal(graphics, card.right() - 13, card.y() + 5, who.seal());
            int y = at.letterFace(i).bottom() + 6;
            middle(graphics, LetterTexts.firstName(who), card, y, TEXT);
            middle(graphics, writer.invited() ? stateLine(writer) : job(who).shownName(), card, y + 11, GOLD);
            paragraph(graphics, LetterTexts.line(who), card.x() + 7, y + 25, card.w() - 14, 3, MUTED, false);
            button(graphics, at.cardButton(card), Tr.s("screen.dynamicvillages.board.read", "Read"), true, true, mx, my, () -> read(who));
        }
        drawMayorStrip(graphics, mx, my);
    }

    private void drawMayorStrip(GuiGraphics graphics, int mx, int my) {
        Box strip = at.mayorStrip();
        box(graphics, strip, ROW, PANEL_BORDER);
        graphics.renderFakeItem(new ItemStack(ModItems.MAYORS_BOOK.get()), strip.x() + 8, strip.y() + (strip.h() - 16) / 2);
        int x = strip.x() + 32, y = strip.y() + (strip.h() - 20) / 2;
        FirstStep step = step();
        graphics.drawString(font, Tr.s("screen.dynamicvillages.board.next_step", "The Mayor's next step"), x, y, GOLD, false);
        String text = step == null ? Tr.s("screen.dynamicvillages.board.steps_done", "All done. Your village can look after itself.")
                : FirstStepsPage.title(step);
        Box show = new Box(strip.right() - 68, strip.y() + (strip.h() - 16) / 2, 62, 16);
        graphics.drawString(font, MayorLook.trim(text, (step == null ? strip.right() - 8 : show.x() - 6) - x), x, y + 12, TEXT, false);
        if (step != null) {
            button(graphics, show, Tr.s("screen.dynamicvillages.board.show_me", "Show me"), true, true, mx, my, () -> page = Page.STEP);
        }
    }

    @Nullable
    private FirstStep step() {
        return state.step() >= 0 && state.step() < FirstStep.values().length ? FirstStep.values()[state.step()] : null;
    }

    private void drawStep(GuiGraphics graphics, int mx, int my) {
        FirstStep step = step();
        if (step == null) {
            page = Page.LETTERS;
            return;
        }
        Box all = at.page;
        Box card = new Box(all.x(), all.y(), all.w(), all.h() - BoardLayout.BUTTON_H - BoardLayout.GAP);
        box(graphics, card, ROW, PANEL_BORDER);
        graphics.renderFakeItem(FirstStepsPage.icon(step), card.x() + 12, card.y() + 12);
        graphics.drawString(font, FirstStepsPage.title(step), card.x() + 36, card.y() + 16, GOLD, false);
        int y = paragraph(graphics, FirstStepsPage.why(step), card.x() + 12, card.y() + 40, card.w() - 24, 4, MUTED, false);
        paragraph(graphics, FirstStepsPage.how(step), card.x() + 12, y + 10, card.w() - 24, 7, TEXT, false);
        int w = (all.w() - BoardLayout.GAP) / 2;
        button(graphics, new Box(all.x(), all.bottom() - BoardLayout.BUTTON_H, w, BoardLayout.BUTTON_H), back(), false, true, mx, my,
                () -> page = Page.LETTERS);
    }

    // --- one letter -------------------------------------------------------------------------------------------------

    private void read(Newcomer who) {
        backTo = page;
        reading = who;
        sure = null;
        page = Page.LETTER;
    }

    private void drawLetter(GuiGraphics graphics, int mx, int my) {
        Person one = person(reading);
        Box portrait = at.portrait();
        int wishes = one.wishes().size();
        box(graphics, portrait, ROW, PANEL_BORDER);
        // Their picture is only known from a letter, or from having met them.
        boolean known = one.met() || one.letter() || one.invited() || one.here();
        face(graphics, job(reading), new Box(portrait.x() + 1, portrait.y() + 1, portrait.w() - 2, portrait.h() - 46), !known);
        middle(graphics, reading.fullName(), portrait, portrait.bottom() - 39, TEXT);
        middle(graphics, job(reading).shownName(), portrait, portrait.bottom() - 27, GOLD);
        middle(graphics, stateLine(one), portrait, portrait.bottom() - 15, MUTED);

        Box text = at.letterText(wishes);
        box(graphics, text, ROW, PANEL_BORDER);
        seal(graphics, text.right() - 14, text.y() + 6, reading.seal());
        paragraph(graphics, LetterTexts.letter(reading), text.x() + 9, text.y() + 7, text.w() - 27, (text.h() - 8) / 11, TEXT, false);

        Box needs = at.wishBox(wishes);
        box(graphics, needs, ROW, PANEL_BORDER);
        drawWishes(graphics, one, needs.x() + 9, needs.y() + 6, needs.w() - 18, true, mx, my);

        Box then = at.outcome();
        box(graphics, then, ROW, PANEL_BORDER);
        graphics.renderFakeItem(new ItemStack(VillagerJobManager.tokenItem(job(reading))), then.x() + 5, then.y() + 1);
        graphics.drawString(font, MayorLook.trim(one.open()
                        ? Tr.s("screen.dynamicvillages.board.open_now", "The Mayor sells this token.")
                        : Tr.s("screen.dynamicvillages.board.then_hire", "Then the Mayor sells this token"), then.w() - 34),
                then.x() + 26, then.y() + 5, TEXT, false);

        List<Action> actions = new ArrayList<>(List.of(new Action(back(), false, true, () -> page = backTo, null)));
        actions.addAll(actions(one));
        for (int i = 0; i < actions.size(); i++) drawAction(graphics, at.letterButton(i, actions.size()), actions.get(i), mx, my);
    }

    private static String back() { return Tr.s("screen.dynamicvillages.board.back", "Back"); }

    private String stateLine(Person one) {
        if (one.here()) return Tr.s("screen.dynamicvillages.board.state.here", "Here now");
        if (one.met()) return Tr.s("screen.dynamicvillages.board.state.met", "Met");
        if (one.coming()) return Tr.s("screen.dynamicvillages.board.state.coming", "Comes tomorrow");
        if (one.invited()) return Tr.s("screen.dynamicvillages.board.state.invited", "Invited");
        if (one.letter()) return Tr.s("screen.dynamicvillages.board.state.letter", "Has written");
        return Tr.s("screen.dynamicvillages.board.state.unknown", "Not met yet");
    }

    /** Title and one line per wish. */
    private void drawWishes(GuiGraphics graphics, Person one, int x, int y, int w, boolean byName, int mx, int my) {
        int met = (int) one.wishes().stream().filter(WishLine::met).count();
        String count = Tr.s("screen.dynamicvillages.board.of", "%s of %s", met, one.wishes().size());
        String title = byName ? Tr.s("screen.dynamicvillages.board.needs", "What %s needs", LetterTexts.firstName(one.who()))
                : Tr.s("screen.dynamicvillages.board.needs_job", "What they need");
        graphics.drawString(font, MayorLook.trim(title, w - font.width(count) - 6), x, y, GOLD, false);
        graphics.drawString(font, count, x + w - font.width(count), y, MUTED, false);
        for (int i = 0; i < one.wishes().size(); i++) {
            WishLine wish = one.wishes().get(i);
            int at = y + 13 + i * BoardLayout.WISH_H;
            graphics.fill(x, at, x + 10, at + 10, wish.met() ? ACCENT : 0xFF5A5A5A);
            graphics.fill(x + 1, at + 1, x + 9, at + 9, 0xFF161616);
            if (wish.met()) tick(graphics, x + 1, at + 1);
            String amount = wish.met() || wish.need() <= 1 ? "" : wish.have() + "/" + wish.need();
            graphics.drawString(font, MayorLook.trim(LetterTexts.wish(wish), w - 20 - font.width(amount)), x + 16, at + 1,
                    wish.met() ? GREEN : TEXT, false);
            if (!amount.isEmpty()) graphics.drawString(font, amount, x + w - font.width(amount), at + 1, MUTED, false);
            if (inside(mx, my, new Box(x, at, w, BoardLayout.WISH_H))) hover = List.of(linesOf(LetterTexts.howTo(wish)));
        }
    }

    // --- what can be done about somebody ----------------------------------------------------------------------------

    private record Action(String label, boolean strong, boolean can, Runnable does, @Nullable String hint) {}

    private List<Action> actions(Person one) {
        List<Action> out = new ArrayList<>();
        Newcomer who = one.who();
        if (!one.open()) {
            boolean asking = sure == who;
            boolean enough = state.emeralds() >= who.price();
            out.add(new Action(asking ? Tr.s("screen.dynamicvillages.board.sure", "Sure? %s", who.price())
                    : Tr.s("screen.dynamicvillages.board.pay", "Pay %s", who.price()), asking, state.mayPay() && enough, () -> {
                if (sure == who) {
                    sure = null;
                    ask(Deed.PAY, who.name());
                } else {
                    sure = who;
                    sureUntil = ticks + SURE_TICKS;
                }
            }, !state.mayPay() ? Tr.s("screen.dynamicvillages.board.pay.no_right", "Only people the owner trusts may buy here.")
                    : Tr.s("screen.dynamicvillages.board.pay.hint",
                    "Pay the Mayor %s of this village's emeralds, once.\nThe job opens right away, without a visit.\nYou carry %s.",
                    who.price(), state.emeralds())));
        }
        if (!one.met() && !one.here()) {
            boolean full = !one.invited() && state.people().stream().filter(Person::invited).count() >= 3;
            out.add(one.invited()
                    ? new Action(Tr.s("screen.dynamicvillages.board.take_back", "Take back"), false, state.mayUse(),
                            () -> ask(Deed.CANCEL, who.name()), Tr.s("screen.dynamicvillages.board.take_back.hint",
                            "Takes back your invitation. It costs nothing\nand you can invite them again."))
                    : new Action(Tr.s("screen.dynamicvillages.board.invite", "Invite"), true, state.mayUse() && !full,
                            () -> ask(Deed.INVITE, who.name()), full ? Tr.s("screen.dynamicvillages.board.three_invited",
                            "Three invitations are open. Take one back first.")
                            : Tr.s("screen.dynamicvillages.board.invite.hint",
                            "They come the morning after everything\nthey need is ticked.")));
        }
        return out;
    }

    private void drawAction(GuiGraphics graphics, Box box, Action action, int mx, int my) {
        button(graphics, box, action.label, action.strong, action.can, mx, my, action.does);
        if (action.hint != null && inside(mx, my, box)) hover = List.of(linesOf(action.hint));
    }

    // --- album ------------------------------------------------------------------------------------------------------

    private void drawAlbum(GuiGraphics graphics, int mx, int my) {
        Box title = at.albumTitle();
        int met = 0;
        for (Profession job : ALBUM) if (isMet(job)) met++;
        String count = Tr.s("screen.dynamicvillages.board.of", "%s of %s", met, ALBUM.size());
        graphics.drawString(font, MayorLook.trim(Tr.s("screen.dynamicvillages.board.people", "People you have met"),
                title.w() - font.width(count) - 6), title.x(), title.y() + 1, GOLD, false);
        graphics.drawString(font, count, title.right() - font.width(count), title.y() + 1, MUTED, false);
        for (int i = 0; i < ALBUM.size(); i++) {
            Profession job = ALBUM.get(i);
            Box tile = at.face(i);
            boolean hovered = inside(mx, my, tile);
            Person one = person(job);
            boolean known = isMet(job);
            boolean wrote = !known && one != null && (one.letter() || one.invited() || one.here());
            box(graphics, tile, FACE, picked == job || hovered ? ACCENT : PANEL_BORDER);
            face(graphics, job, new Box(tile.x() + 1, tile.y() + 1, tile.w() - 2, tile.h() - 2), !known && !wrote);
            graphics.pose().pushPose();
            graphics.pose().translate(0F, 0F, 250F);
            if (wrote) graphics.fill(tile.x() + 1, tile.y() + 1, tile.right() - 1, tile.bottom() - 1, 0x70101410);
            if (known) tick(graphics, tile.right() - 11, tile.y() + 3);
            if (wrote) smallItem(graphics, new ItemStack(Items.PAPER), tile.right() - 14, tile.y() + 2, 0.7F);
            graphics.pose().popPose();
            if (hovered) hover = List.of(Component.literal(job.shownName()));
            click(tile, () -> {
                picked = job;
                sure = null;
            });
        }
        drawAlbumSide(graphics, mx, my);
    }

    private void drawAlbumSide(GuiGraphics graphics, int mx, int my) {
        Box side = at.albumSide();
        Person one = person(picked);
        boolean known = isMet(picked);
        boolean wrote = !known && one != null && (one.letter() || one.invited() || one.here());
        boolean asks = one != null && !one.met();
        Box portrait = at.albumPortrait(asks ? one.wishes().size() : 1);
        box(graphics, side, ROW, PANEL_BORDER);
        face(graphics, picked, portrait, !known && !wrote);
        int x = side.x() + 8, w = side.w() - 16, y = portrait.bottom() + 6;
        String now = one != null ? stateLine(one) : known ? Tr.s("screen.dynamicvillages.board.state.lives_here", "Works here")
                : Tr.s("screen.dynamicvillages.board.state.start", "Nobody yet");
        String name = one != null && (known || wrote) ? LetterTexts.firstName(one.who()) + ", " + picked.shownName() : picked.shownName();
        graphics.drawString(font, MayorLook.trim(name, w - font.width(now) - 6), x, y, TEXT, false);
        graphics.drawString(font, now, x + w - font.width(now), y, MUTED, false);
        graphics.drawString(font, MayorLook.trim(LetterTexts.job(picked), w), x, y + 12, MUTED, false);
        graphics.fill(x, y + 23, x + w, y + 24, 0xFF383838);
        if (asks) {
            drawWishes(graphics, one, x, y + 27, w, false, mx, my);
            List<Action> actions = actions(one);
            for (int i = 0; i < actions.size(); i++) drawAction(graphics, at.albumButton(i, actions.size()), actions.get(i), mx, my);
            Newcomer who = one.who();
            if (inside(mx, my, portrait)) hover = List.of(Tr.c("screen.dynamicvillages.board.open_letter", "Click to read more"));
            click(portrait, () -> read(who));
        } else {
            paragraph(graphics, one != null ? Tr.s("screen.dynamicvillages.board.job_open", "The Mayor sells this token. Use it on a villager or a nomad.")
                    : Tr.s("screen.dynamicvillages.board.from_start", "Open from the start. The Mayor sells the token."), x, y + 28, w, 4, TEXT, false);
        }
    }

    /** Somebody does this job here, or the village knows its first villager. */
    private boolean isMet(Profession job) {
        Person one = person(job);
        return one != null ? one.met() : (state.working() & 1L << job.ordinal()) != 0;
    }

    // --- hire -------------------------------------------------------------------------------------------------------

    private void drawHire(GuiGraphics graphics, int mx, int my) {
        List<Pin> pins = state.pins();
        for (int i = 0; i < 3; i++) {
            Box slot = at.pin(i);
            int index = i;
            if (i >= pins.size()) {
                dashed(graphics, slot);
                if (i > pins.size()) continue;
                boolean hovered = inside(mx, my, slot);
                middle(graphics, Tr.s("screen.dynamicvillages.board.pin", "Pin a job token"), slot, slot.y() + (slot.h() - 8) / 2,
                        choosing || hovered ? TEXT : MUTED);
                if (state.mayUse()) click(slot, () -> choosing = !choosing);
                continue;
            }
            Pin one = pins.get(i);
            Profession job = Profession.valueOf(one.job());
            boolean on = !choosing && pin == i;
            box(graphics, slot, on ? ROW_SELECTED : inside(mx, my, slot) ? ROW_HOVER : ROW, on ? ACCENT : PANEL_BORDER);
            graphics.renderFakeItem(new ItemStack(VillagerJobManager.tokenItem(job)), slot.x() + 8, slot.y() + (slot.h() - 16) / 2);
            int x = slot.x() + 32, y = slot.y() + (slot.h() - 19) / 2;
            graphics.drawString(font, MayorLook.trim(job.shownName(), slot.right() - 16 - x), x, y, TEXT, false);
            int names = one.names().size();
            graphics.drawString(font, names == 0 ? Tr.s("screen.dynamicvillages.board.nobody", "Nobody yet")
                    : names == 1 ? Tr.s("screen.dynamicvillages.board.one_name", "1 person")
                    : Tr.s("screen.dynamicvillages.board.names", "%s people", names), x, y + 11, names == 0 ? MUTED : GREEN, false);
            Box off = new Box(slot.right() - 13, slot.y() + 3, 10, 10);
            boolean offHover = inside(mx, my, off);
            graphics.drawString(font, "x", off.x() + 3, off.y() + 1, offHover ? DENIED : MUTED, false);
            if (offHover) hover = List.of(Tr.c("screen.dynamicvillages.board.unpin", "Take it down. You get the token back."));
            if (state.mayUse()) click(off, () -> ask(Deed.UNPIN, one.job()));
            click(slot, () -> {
                pin = index;
                choosing = false;
            });
        }
        if (choosing) drawChoices(graphics, mx, my);
        else drawNames(graphics, pins.isEmpty() ? null : pins.get(pin), mx, my);
    }

    /** The job tokens this player carries; the server looks again whether they are this village's. */
    private void drawChoices(GuiGraphics graphics, int mx, int my) {
        Box all = at.choices();
        box(graphics, all, ROW, PANEL_BORDER);
        List<Profession> carried = new ArrayList<>();
        if (minecraft != null && minecraft.player != null) {
            for (Profession job : VillagerJobManager.eligibleProfessions()) {
                if (carried.size() < BoardLayout.MOST_CHOICES && state.pins().stream().noneMatch(one -> one.job().equals(job.name()))
                        && minecraft.player.getInventory().countItem(VillagerJobManager.tokenItem(job)) > 0) carried.add(job);
            }
        }
        if (carried.isEmpty()) {
            paragraph(graphics, Tr.s("screen.dynamicvillages.board.no_tokens", "You carry no job token. Buy one from the Mayor, then pin it here."),
                    all.x() + 12, all.y() + all.h() / 2 - 14, all.w() - 24, 4, MUTED, true);
            return;
        }
        graphics.drawString(font, Tr.s("screen.dynamicvillages.board.which", "Which token?"), all.x() + 7, all.y() + 5, GOLD, false);
        for (int i = 0; i < carried.size(); i++) {
            Profession job = carried.get(i);
            Box choice = at.choice(i);
            if (choice.bottom() > all.bottom() - 2) break;
            box(graphics, choice, inside(mx, my, choice) ? ROW_SELECTED : 0xFF242824, inside(mx, my, choice) ? ACCENT : PANEL_BORDER);
            graphics.renderFakeItem(new ItemStack(VillagerJobManager.tokenItem(job)), choice.x() + 1, choice.y());
            graphics.drawString(font, MayorLook.trim(job.shownName(), choice.w() - 24), choice.x() + 20, choice.y() + 5, TEXT, false);
            click(choice, () -> {
                ask(Deed.PIN, job.name());
                pin = state.pins().size();
                choosing = false;
            });
        }
    }

    private void drawNames(GuiGraphics graphics, @Nullable Pin shown, int mx, int my) {
        if (shown == null || shown.names().isEmpty()) {
            Box all = at.choices();
            box(graphics, all, ROW, PANEL_BORDER);
            paragraph(graphics, shown == null
                            ? Tr.s("screen.dynamicvillages.board.hire_how", "Pin a job token here. Nomads who visit the village read it and put their name under it, and you pick one of them.")
                            : Tr.s("screen.dynamicvillages.board.wait_names", "Nobody has put their name here yet. Nomads visit in the morning and stop at the board."),
                    all.x() + 14, all.y() + all.h() / 2 - 24, all.w() - 28, 6, MUTED, true);
            return;
        }
        for (int i = 0; i < 3; i++) {
            Box card = at.nameCard(i);
            if (i >= shown.names().size()) {
                dashed(graphics, card);
                continue;
            }
            Applicant one = shown.names().get(i);
            box(graphics, card, ROW, PANEL_BORDER);
            Box portrait = at.nameFace(i);
            Newcomer who = newcomerNamed(one.name());
            if (who != null) face(graphics, job(who), portrait, false);
            else bust(graphics, portrait, false, box -> faces.drawNomad(graphics, one.id(), box.x(), box.y(), box.right(), box.bottom(),
                    VillagerPreview.SIDE_TURN), new ItemStack(Items.NAME_TAG));
            int y = portrait.bottom() + 6;
            middle(graphics, one.name(), card, y, TEXT);
            middle(graphics, Tr.s("screen.dynamicvillages.board.level", "Level %s", one.level()), card, y + 11, GOLD);
            PersonalityTraits.Trait trait = PersonalityTraits.Trait.fromNetworkId(one.trait());
            if (trait != null) middle(graphics, trait.title, card, y + 22, MUTED);
            button(graphics, new Box(card.x() + 5, card.bottom() - 21, card.w() - 10, 16), Tr.s("screen.dynamicvillages.board.hire", "Hire"),
                    true, state.mayUse(), mx, my, () -> ask(Deed.HIRE, shown.job(), one.id()));
        }
    }

    @Nullable
    private static Newcomer newcomerNamed(String name) {
        for (Newcomer who : Newcomer.values()) if (who.fullName().equals(name)) return who;
        return null;
    }

    // ---------------------------------------------------------------------
    // Pieces
    // ---------------------------------------------------------------------

    private static Profession job(Newcomer who) { return Profession.valueOf(who.name()); }

    private Person person(Newcomer who) { return state.people().get(who.ordinal()); }

    @Nullable
    private Person person(Profession job) {
        Newcomer who = Newcomer.forJob(job.name());
        return who == null ? null : person(who);
    }

    private interface Portrait { boolean draw(Box whole); }

    /** Head and shoulders of the job's villager; a dark shape of them while nobody knows them. */
    private void face(GuiGraphics graphics, Profession job, Box box, boolean shape) {
        VillagerPreview.Entry entry = null;
        for (VillagerPreview.Entry each : VillagerPreview.ENTRIES) {
            if (each.job() == job && !each.armor()) {
                entry = each;
                break;
            }
        }
        VillagerPreview.Entry shown = entry;
        bust(graphics, box, shape, whole -> shown != null && faces.drawWorn(graphics, shown, whole.x(), whole.y(), whole.right(), whole.bottom(),
                VillagerPreview.SIDE_TURN, 0F), new ItemStack(VillagerJobManager.tokenItem(job)));
    }

    private void bust(GuiGraphics graphics, Box box, boolean shape, Portrait portrait, ItemStack instead) {
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), shape ? FACE_DARK : FACE);
        if (!shape) graphics.fillGradient(box.x(), box.y(), box.right(), box.bottom(), 0, 0x60000000);
        // The villager's own clip box is not shrunk with the window, so a shrunk window shows the token instead.
        boolean drawn = false;
        if (shrink == 1F && box.h() > 8) {
            int tall = Math.round((box.h() - 2) / BUST);
            int wide = Math.max(box.w(), tall);
            int x = box.x() + (box.w() - wide) / 2;
            graphics.enableScissor(box.x(), box.y(), box.right(), box.bottom());
            if (shape) RenderSystem.setShaderColor(0.10F, 0.11F, 0.10F, 1F);
            drawn = portrait.draw(new Box(x, box.y() + 2, wide, tall));
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            graphics.disableScissor();
        }
        if (!drawn) graphics.renderFakeItem(instead, box.x() + (box.w() - 16) / 2, box.y() + (box.h() - 16) / 2);
    }

    private void click(Box box, Runnable does) { clicks.add(new Click(box, does)); }

    private static void box(GuiGraphics graphics, Box box, int inside, int line) {
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), line);
        graphics.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1, inside);
    }

    private static void dashed(GuiGraphics graphics, Box box) {
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), 0x30000000);
        for (int i = 0; i < box.w(); i += 6) {
            int end = Math.min(box.x() + i + 3, box.right());
            graphics.fill(box.x() + i, box.y(), end, box.y() + 1, 0xFF6A6A6A);
            graphics.fill(box.x() + i, box.bottom() - 1, end, box.bottom(), 0xFF6A6A6A);
        }
        for (int i = 0; i < box.h(); i += 6) {
            int end = Math.min(box.y() + i + 3, box.bottom());
            graphics.fill(box.x(), box.y() + i, box.x() + 1, end, 0xFF6A6A6A);
            graphics.fill(box.right() - 1, box.y() + i, box.right(), end, 0xFF6A6A6A);
        }
    }

    private void button(GuiGraphics graphics, Box box, String label, boolean strong, boolean can, int mx, int my, Runnable does) {
        boolean hovered = can && inside(mx, my, box);
        box(graphics, box, !can ? 0xFF242824 : strong ? hovered ? 0xFF4E6F53 : ROW_SELECTED : hovered ? ROW_HOVER : 0xFF242824,
                can && (strong || hovered) ? ACCENT : PANEL_BORDER);
        middle(graphics, label, box, box.y() + (box.h() - 8) / 2, !can ? 0xFF7A7A7A : strong || hovered ? TEXT : MUTED);
        if (can) click(box, does);
    }

    private void middle(GuiGraphics graphics, String text, Box in, int y, int color) {
        String shown = MayorLook.trim(text, in.w() - 6);
        graphics.drawString(font, shown, in.x() + (in.w() - font.width(shown)) / 2, y, color, false);
    }

    /** Wrapped text of at most {@code most} lines; returns the y under it. */
    private int paragraph(GuiGraphics graphics, String text, int x, int y, int w, int most, int color, boolean middle) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), w);
        int step = color == TEXT ? 11 : 10;
        int count = Math.min(most, lines.size());
        for (int i = 0; i < count; i++) {
            FormattedCharSequence line = lines.get(i);
            graphics.drawString(font, line, middle ? x + (w - font.width(line)) / 2 : x, y + i * step, color, false);
        }
        return y + count * step;
    }

    private static void tick(GuiGraphics graphics, int x, int y) {
        int[] heights = {4, 5, 6, 5, 4, 3, 2, 1};
        for (int i = 0; i < 8; i++) graphics.fill(x + i, y + heights[i], x + i + 1, y + heights[i] + 2, ACCENT);
    }

    private static void seal(GuiGraphics graphics, int x, int y, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, 250F);
        graphics.fill(x + 1, y, x + 7, y + 8, color);
        graphics.fill(x, y + 1, x + 8, y + 7, color);
        graphics.fill(x + 2, y + 2, x + 4, y + 4, 0x60FFFFFF);
        graphics.pose().popPose();
    }

    private static void smallItem(GuiGraphics graphics, ItemStack stack, int x, int y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0F);
        graphics.pose().scale(scale, scale, 1F);
        graphics.renderFakeItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    // ---------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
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
        // Esc on a letter goes back to where it was opened from; the inventory key closes, as in any window.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (page == Page.LETTER || page == Page.STEP)) {
            page = page == Page.STEP ? Page.LETTERS : backTo;
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
