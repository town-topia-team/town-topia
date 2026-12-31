package com.alex.test.ui.screen.mayor;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.LettersPayloads.Deed;
import com.alex.test.network.LettersPayloads.Person;
import com.alex.test.network.LettersPayloads.State;
import com.alex.test.network.LettersPayloads.WishLine;
import com.alex.test.ui.screen.mayor.BoardPeople.Look;
import com.alex.test.ui.screen.mayor.BoardPeople.Standing;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.letters.BoardPath;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.letters.VillageSize;
import com.alex.test.village.letters.Wish;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.BoardPaint.GREEN;
import static com.alex.test.ui.screen.mayor.MayorLook.ACCENT;
import static com.alex.test.ui.screen.mayor.MayorLook.GOLD;
import static com.alex.test.ui.screen.mayor.MayorLook.MUTED;
import static com.alex.test.ui.screen.mayor.MayorLook.PANEL_BORDER;
import static com.alex.test.ui.screen.mayor.MayorLook.TEXT;
import static com.alex.test.ui.screen.mayor.MayorLook.linesOf;

/** The board's People page: the four paths with everybody on them, and the panel about whoever is picked. */
final class BoardTree {

    static final int CARD = 0xFF2A2A2A;
    private static final int DOTS = 0xFF5A5F64;
    /** "Are you sure?" waits this long for the second click. */
    private static final int SURE_TICKS = 100;
    /** The line to somebody while it fills. */
    private static final int BRIGHT = 0xFFB8FFC0;

    private final VillageBoardScreen board;
    private Profession picked;
    @Nullable private Newcomer sure;
    private final BoardMoment moment = new BoardMoment();
    /** The banner in the panel instead of somebody. */
    @Nullable private BoardPath pickedPath;
    private int sureUntil;

    BoardTree(VillageBoardScreen board, State state) {
        this.board = board;
        this.picked = job(BoardPeople.first(state.people().stream().map(BoardTree::standing).toList()));
    }

    static Profession job(Newcomer who) { return Profession.valueOf(who.name()); }

    static Standing standing(Person one) {
        return new Standing(one.who(), one.open(), one.met(), one.letter(), one.invited(), one.coming(), one.here(),
                (int) one.wishes().stream().filter(WishLine::met).count(), one.wishes().size());
    }

    private void pick(Profession job) {
        picked = job;
        pickedPath = null;
        sure = null;
    }

    /** From the server: jobs this player has not seen open yet. */
    void take(State state) {
        List<Newcomer> fresh = new ArrayList<>(), open = new ArrayList<>();
        for (Person one : state.people()) {
            if (one.open()) open.add(one.who());
            if (one.open() && (state.fresh() & 1 << one.who().ordinal()) != 0) fresh.add(one.who());
        }
        moment.tell(fresh, open);
    }

    /** Any click ends what is being shown; the click itself still counts. */
    void skip() {
        moment.skip();
        tellSeen();
    }

    private void tellSeen() { for (Newcomer who : moment.takeSeen()) board.ask(Deed.SEEN, who.name()); }

    private static long ms() { return net.minecraft.Util.getMillis(); }

    private boolean isPicked(Profession job) { return pickedPath == null && picked == job; }

    void draw(GuiGraphics graphics) {
        ring(moment.step(ms()));
        tellSeen();
        if (sure != null && board.ticks() > sureUntil) sure = null;
        for (BoardPath path : BoardPath.values()) drawPath(graphics, path);
        board.drawFoot(graphics, () -> drawKey(graphics));
        drawSide(graphics);
    }

    // --- the paths --------------------------------------------------------------------------------------------------

    private void drawPath(GuiGraphics graphics, BoardPath path) {
        BoardLayout at = board.at();
        int row = path.ordinal(), count = path.people().size();
        boolean complete = isComplete(path) && !moment.isClosed(path, ms());
        BoardPaint.stone(graphics, at.path(row), path.color() & 0xFFFFFF | (complete ? 0x60000000 : 0x30000000));
        Box ribbon = at.ribbon(row);
        BoardPaint.ribbon(graphics, ribbon, path.color(), BoardLayout.POINT);
        BoardPaint.middle(graphics, LetterTexts.path(path), ribbon, ribbon.y() + (at.tight ? 4 : 5), 0xFFFFFFFF);
        for (int i = 0; i < path.starts().size(); i++) {
            drawStarter(graphics, Profession.valueOf(path.starts().get(i)), at.starter(row, i, path.starts().size()));
        }
        for (int i = 0; i < count; i++) {
            Person one = shown(path.people().get(i));
            Look look = standing(one).look();
            drawLine(graphics, at.link(row, i, count), look);
            float filled = moment.line(one.who(), ms());
            if (filled >= 0F) {
                Box link = at.link(row, i, count);
                graphics.fill(link.x(), link.y(), link.x() + Math.round(link.w() * filled), link.bottom(), BRIGHT);
            }
            drawLinkToken(graphics, one, at.linkToken(row, i, count));
        }
        drawLine(graphics, at.lastLink(row, count), complete ? Look.OPEN : Look.UNKNOWN);
        drawBanner(graphics, path, at.banner(row), complete);
        for (int i = 0; i < count; i++) drawPerson(graphics, shown(path.people().get(i)), at.person(row, i, count), at.personName(row, i, count));
    }

    private boolean isComplete(BoardPath path) { return path.people().stream().allMatch(who -> board.person(who).open()); }

    /** As the server says; whoever is waiting for their moment is still as they were. */
    private Person shown(Newcomer who) {
        Person one = board.person(who);
        return !moment.isClosed(who, ms()) ? one
                : new Person(who, false, false, one.letter(), one.invited(), one.coming(), one.here(), one.brings(), one.wishes());
    }

    private static void ring(BoardMoment.Sound sound) {
        if (sound == BoardMoment.Sound.NONE) return;
        net.minecraft.client.Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                sound == BoardMoment.Sound.JOB ? net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value() : net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,
                sound == BoardMoment.Sound.JOB ? 1.2F : 1F, 0.6F));
    }

    private static void whiten(GuiGraphics graphics, Box box, float white) {
        if (white > 0F) BoardPaint.above(graphics, () -> BoardPaint.fill(graphics, box, Math.round(white * 0xD0) << 24 | 0xFFFFFF));
    }

    private void drawStarter(GuiGraphics graphics, Profession job, Box box) {
        boolean on = isPicked(job) || board.isOver(box);
        BoardPaint.fill(graphics, box, on ? 0xFFFFFFFF : 0xFF101010);
        board.face(graphics, job, inner(box, 1), false, Look.OPEN.back);
        if (board.isOver(box)) board.hover(Component.literal(job.shownName()));
        board.click(box, () -> pick(job));
    }

    private static Box inner(Box box, int by) { return new Box(box.x() + by, box.y() + by, box.w() - 2 * by, box.h() - 2 * by); }

    /** Solid to an open job, dashes to somebody invited, dots to the others. */
    private static void drawLine(GuiGraphics graphics, Box line, Look look) {
        if (line.w() <= 0) return;
        if (look == Look.OPEN) {
            BoardPaint.fill(graphics, line, look.line);
            return;
        }
        boolean invited = look == Look.INVITED;
        int step = invited ? 6 : 5, dash = invited ? 4 : 3;
        for (int x = line.x(); x < line.right(); x += step) {
            graphics.fill(x, line.y(), Math.min(x + dash, line.right()), line.y() + (invited ? 3 : 2), invited ? look.line : DOTS);
        }
    }

    /** The building they ask for; dark until it stands. */
    private void drawLinkToken(GuiGraphics graphics, Person one, Box box) {
        WishLine asked = null;
        for (WishLine wish : one.wishes()) {
            if (wish.kind() == Wish.Kind.BUILDING || wish.kind() == Wish.Kind.FLOWERS) {
                asked = wish;
                break;
            }
        }
        boolean there = one.met() || asked == null || asked.met();
        BoardPaint.fill(graphics, box, there ? Look.OPEN.back : 0xFF1A1C1E);
        Box in = inner(box, 1);
        BoardPaint.item(graphics, new ItemStack(token(one.who())), in.x(), in.y(), in.w());
        if (!there) BoardPaint.above(graphics, () -> BoardPaint.fill(graphics, in, 0xA01A1C1E));
        if (asked == null || !board.isOver(box)) return;
        List<Component> lines = new ArrayList<>(List.of(Component.literal(LetterTexts.wish(asked))));
        if (!there) for (Component line : linesOf(LetterTexts.howTo(asked, one.brings()), ChatFormatting.GRAY)) lines.add(line);
        board.hover(lines);
    }

    private static Item token(Newcomer who) {
        return switch (who) {
            case RANCHER -> ModItems.RANCH.get();
            case BUTCHER -> ModItems.BUTCHERY.get();
            case ARCHER -> ModItems.ARCHERY_RANGE.get();
            case BARD -> ModItems.TAVERN.get();
            case BLACKSMITH -> ModItems.FORGE.get();
            case CLERIC -> ModItems.INFIRMARY.get();
            case TEACHER -> ModItems.SCHOOL.get();
            case RELIC_HUNTER -> ModItems.DIG_SITE.get();
            case CAPTAIN -> ModItems.BARRACKS.get();
            case DRUID -> Items.POPPY;
            case ENCHANTER -> ModItems.LIBRARY.get();
            case MAGE -> ModItems.MAGE_TOWER.get();
            case SCULPTOR -> ModItems.GOLEM_WORKSHOP.get();
        };
    }

    private void drawPerson(GuiGraphics graphics, Person one, Box box, Box name) {
        Profession job = job(one.who());
        Standing now = standing(one);
        Look look = now.look();
        boolean over = board.isOver(box);
        if (isPicked(job) || over) BoardPaint.fill(graphics, inner(box, -3), isPicked(job) ? 0xFFFFFFFF : 0xFFB0B0B0);
        BoardPaint.fill(graphics, inner(box, -2), 0xFF101010);
        BoardPaint.fill(graphics, inner(box, -1), look.line);
        board.face(graphics, job, inner(box, 1), now.isShape(), look.back);
        whiten(graphics, inner(box, -2), moment.white(one.who(), ms()));
        BoardPaint.above(graphics, () -> drawMarks(graphics, now, box));
        BoardPaint.middle(graphics, job.shownName(), name, name.y(), look == Look.UNKNOWN ? 0xFF9A9FA4 : 0xFFFFFFFF);
        if (over) board.hover(Component.literal(job.shownName()), Component.literal(stateLine(one)).withStyle(ChatFormatting.GRAY));
        board.click(inner(box, -2), () -> pick(job));
    }

    private static void drawMarks(GuiGraphics graphics, Standing now, Box box) {
        boolean ready = now.here() || now.coming() || now.invited() && now.done() >= now.wishes();
        ItemStack mark = now.met() ? ItemStack.EMPTY : ready ? new ItemStack(Items.CLOCK)
                : now.letter() ? new ItemStack(Items.PAPER) : ItemStack.EMPTY;
        if (now.open()) {
            graphics.fill(box.right() - 9, box.y() - 3, box.right() + 3, box.y() + 8, 0xFF101010);
            graphics.fill(box.right() - 8, box.y() - 2, box.right() + 2, box.y() + 7, Look.OPEN.back);
            BoardPaint.tick(graphics, box.right() - 7, box.y() - 2, ACCENT);
        }
        // Paid for, and still on their way: the mark goes to the other corner.
        if (!mark.isEmpty()) BoardPaint.item(graphics, mark, now.open() ? box.x() - 5 : box.right() - 9, box.y() - 5, 14);
        if (!now.isWaiting() || ready) return;
        int room = box.w() - 4, line = now.invited() ? Look.INVITED.line : Look.WROTE.line;
        for (int k = 0; k < now.wishes(); k++) {
            int from = box.x() + 2 + room * k / now.wishes(), to = box.x() + 2 + room * (k + 1) / now.wishes() - 1;
            graphics.fill(from, box.bottom() - 5, to, box.bottom() - 2, k < now.done() ? line : 0xFF201C14);
        }
    }

    private void drawBanner(GuiGraphics graphics, BoardPath path, Box box, boolean complete) {
        if (pickedPath == path || board.isOver(box)) {
            BoardPaint.outline(graphics, inner(box, -1), pickedPath == path ? 0xFFFFFFFF : 0xFFB0B0B0);
        }
        banner(graphics, box.x() + 1, box.y() + 1, path.color(), complete);
        whiten(graphics, box, moment.white(path, ms()));
        board.click(inner(box, -1), () -> {
            pickedPath = path;
            sure = null;
        });
        if (!board.isOver(box)) return;
        int open = (int) path.people().stream().filter(who -> board.person(who).open()).count();
        board.hover(Component.literal(LetterTexts.path(path)), Component.literal(Tr.s("screen.dynamicvillages.board.path.open",
                "%s of %s jobs open", open, path.people().size())).withStyle(ChatFormatting.GRAY));
    }

    /** 12 wide and 20 high, on a pole that sticks out a pixel on both sides. */
    static void banner(GuiGraphics graphics, int x, int y, int color, boolean won) {
        int cloth = won ? color : 0xFF4A4E52, edge = won ? 0xFF101010 : 0xFF26282A, sign = won ? 0xFFFFE08A : 0xFF6A6E72;
        graphics.fill(x - 1, y - 1, x + 13, y + 1, 0xFF3A2A18);
        graphics.fill(x, y + 1, x + 12, y + 17, edge);
        graphics.fill(x, y + 17, x + 5, y + 21, edge);
        graphics.fill(x + 7, y + 17, x + 12, y + 21, edge);
        graphics.fill(x + 1, y + 1, x + 11, y + 16, cloth);
        graphics.fill(x + 1, y + 16, x + 4, y + 20, cloth);
        graphics.fill(x + 8, y + 16, x + 11, y + 20, cloth);
        graphics.fill(x + 4, y + 6, x + 8, y + 10, sign);
        graphics.fill(x + 5, y + 5, x + 7, y + 11, sign);
    }

    /** What the four colours mean, and how many of each; a colour nobody has is left out. */
    private void drawKey(GuiGraphics graphics) {
        Box foot = board.at().foot();
        Look[] looks = {Look.OPEN, Look.INVITED, Look.WROTE, Look.UNKNOWN};
        List<Look> shown = new ArrayList<>();
        List<String> words = new ArrayList<>();
        int width = 0;
        for (Look look : looks) {
            int count = (int) board.state().people().stream().filter(one -> standing(one).look() == look).count();
            if (count == 0) continue;
            shown.add(look);
            words.add(LetterTexts.look(look) + " " + count);
            width += 12 + board.font().width(words.get(words.size() - 1));
        }
        int gap = shown.size() < 2 ? 0 : Math.clamp((foot.w() - width) / (shown.size() - 1), 4, 14);
        // Longer words in another language: every one gives way a little.
        int over = Math.max(0, width + gap * (shown.size() - 1) - foot.w());
        int x = foot.x();
        for (int i = 0; i < shown.size(); i++) {
            graphics.fill(x, foot.y(), x + 8, foot.y() + 8, shown.get(i).line);
            int room = board.font().width(words.get(i)) - Math.ceilDiv(over, shown.size());
            x += 12 + BoardPaint.text(graphics, words.get(i), x + 12, foot.y(), room, 0xFFD8D8D8) + gap;
        }
    }

    // --- the panel --------------------------------------------------------------------------------------------------

    static String stateLine(Person one) {
        if (one.here()) return Tr.s("screen.dynamicvillages.board.state.here", "Here now");
        if (one.met()) return Tr.s("screen.dynamicvillages.board.state.met", "Met");
        if (one.coming()) return Tr.s("screen.dynamicvillages.board.state.coming", "Comes tomorrow");
        if (one.invited()) return Tr.s("screen.dynamicvillages.board.state.invited", "Invited");
        if (one.letter()) return Tr.s("screen.dynamicvillages.board.state.letter", "Has written");
        return Tr.s("screen.dynamicvillages.board.state.unknown", "Not met yet");
    }

    private void drawSide(GuiGraphics graphics) {
        BoardLayout at = board.at();
        BoardPaint.box(graphics, at.side(), CARD, PANEL_BORDER);
        drawNext(graphics);
        if (pickedPath != null) {
            drawPathSide(graphics, pickedPath);
            return;
        }
        Newcomer who = Newcomer.forJob(picked.name());
        Person one = who == null ? null : board.person(who);
        boolean works = (board.state().working() & 1L << picked.ordinal()) != 0;
        boolean asks = one != null && !one.met();
        Box text = at.sideText();
        String about = one == null || !asks ? LetterTexts.job(picked)
                : one.here() ? Tr.s("screen.dynamicvillages.board.about.here", "They are in the village now.")
                : one.coming() ? Tr.s("screen.dynamicvillages.board.about.coming", "All is ready. They come tomorrow.")
                : LetterTexts.job(picked);
        int lines = Math.min(2, BoardPaint.lines(about, text.w()));
        Box picture = at.sidePicture(lines, asks ? one.wishes().size() : 3);
        Look look = one == null ? Look.OPEN : standing(one).look();
        boolean shape = one != null && standing(one).isShape();
        board.face(graphics, picked, picture, shape, look.back);
        graphics.fill(picture.x(), picture.bottom(), picture.right(), picture.bottom() + 2, look.line);
        int y = picture.bottom() + 7;
        BoardPaint.text(graphics, shape || one == null ? picked.shownName() : who.fullName(), text.x(), y, text.w(), 0xFFFFFFFF);
        String second = one == null ? works ? Tr.s("screen.dynamicvillages.board.state.lives_here", "Works here")
                : Tr.s("screen.dynamicvillages.board.state.start", "Nobody yet") : !shape ? picked.shownName()
                : one.brings() ? Tr.s("screen.dynamicvillages.board.brings", "Brings: %s", com.alex.test.village.letters.BuildingSale.buildingName(who).getString())
                : stateLine(one);
        BoardPaint.text(graphics, second, text.x(), y + 11, text.w(), one == null || shape && !one.brings() ? MUTED : GOLD);
        if (shape && one.brings() && board.isOver(new Box(text.x(), y + 10, text.w(), 11))) {
            board.hover(List.of(linesOf(Tr.s("screen.dynamicvillages.board.brings.hint",
                    "The Mayor sells this building once\nyou invite them or they write to you."))));
        }
        BoardPaint.paragraph(graphics, about, text.x(), y + 22, text.w(), 2, MUTED, false);
        y += 22 + lines * 10 + 4;
        if (one != null && one.letter() && board.isOver(picture)) board.hover(board.font().getSplitter()
                .splitLines(LetterTexts.letter(who), MayorLook.TIP_WRAP_W, net.minecraft.network.chat.Style.EMPTY).stream()
                .<Component>map(line -> Component.literal(line.getString())).toList());
        if (!asks) {
            BoardPaint.paragraph(graphics, one != null
                            ? Tr.s("screen.dynamicvillages.board.job_open", "The Mayor sells this token. Use it on a villager or a nomad.")
                            : Tr.s("screen.dynamicvillages.board.from_start", "Open from the start. The Mayor sells the token."),
                    text.x(), y, text.w(), (at.next().y() - 4 - y) / 11, TEXT, false);
            return;
        }
        drawWishes(graphics, one, text.x(), y, text.w());
        // The second click of paying lands where the first one did: "Sure?" grows out of the small button to the left.
        // Nothing to pay while they are here: they open the job themselves.
        boolean mayPay = !one.open() && !one.here(), asking = mayPay && sure == one.who();
        Action main = invitation(one);
        if (main != null) drawAction(graphics, !mayPay ? at.sideButton(0, 1) : asking ? at.sideButton(0, 2) : at.mainButton(), main);
        if (!mayPay) return;
        Action pay = payment(one);
        drawAction(graphics, asking ? at.sideButton(1, 2) : at.payButton(), pay);
        if (asking) return;
        Box small = at.payButton();
        BoardPaint.item(graphics, new ItemStack(Items.EMERALD), small.x() + 3, small.y() + 3, 10);
        if (!pay.can) BoardPaint.above(graphics, () -> graphics.fill(small.x() + 1, small.y() + 1, small.right() - 1, small.bottom() - 1, 0xA0242824));
    }

    /** A path and its banner, as it will hang in the village. */
    private void drawPathSide(GuiGraphics graphics, BoardPath path) {
        BoardLayout at = board.at();
        Box text = at.sideText();
        boolean complete = isComplete(path), taken = (board.state().banners() & 1 << path.ordinal()) != 0;
        int open = (int) path.people().stream().filter(who -> board.person(who).open()).count();
        Box picture = at.sidePicture(5, 0);
        BoardPaint.fill(graphics, picture, complete ? Look.OPEN.back : Look.UNKNOWN.back);
        graphics.fillGradient(picture.x(), picture.y(), picture.right(), picture.bottom(), 0, 0x60000000);
        graphics.fill(picture.x(), picture.bottom(), picture.right(), picture.bottom() + 2, complete ? path.color() : Look.UNKNOWN.line);
        ItemStack banner = banner(path);
        int size = Math.min(48, picture.h() - 4);
        BoardPaint.item(graphics, banner, picture.x() + (picture.w() - size) / 2F, picture.y() + (picture.h() - size) / 2F, size);
        if (!complete) BoardPaint.above(graphics, () -> BoardPaint.fill(graphics, picture, 0x90262A2E));
        int y = picture.bottom() + 7;
        BoardPaint.text(graphics, LetterTexts.path(path), text.x(), y, text.w(), 0xFFFFFFFF);
        BoardPaint.text(graphics, complete ? Tr.s("screen.dynamicvillages.board.path.complete", "Path complete")
                : Tr.s("screen.dynamicvillages.board.path.open", "%s of %s jobs open", open, path.people().size()), text.x(), y + 11, text.w(), complete ? GOLD : MUTED);
        BoardPaint.paragraph(graphics, taken ? Tr.s("screen.dynamicvillages.board.banner.has", "The village has this banner already.")
                : complete ? Tr.s("screen.dynamicvillages.board.banner.ready", "Every job of this path is open. Here is a banner to hang up.")
                : Tr.s("screen.dynamicvillages.board.banner.how", "Open every job of this path and the village gets this banner."),
                text.x(), y + 24, text.w(), 5, MUTED, false);
        if (!complete || taken) return;
        drawAction(graphics, at.sideButton(0, 1), new Action(Tr.s("screen.dynamicvillages.board.banner.take", "Take the banner"), true, board.state().mayUse(),
                () -> board.ask(Deed.BANNER, path.name()), board.state().mayUse()
                ? Tr.s("screen.dynamicvillages.board.banner.take.hint", "One for the whole village.\nIt is only for show.")
                : noRight()));
    }

    private ItemStack banner(BoardPath path) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level == null ? ItemStack.EMPTY : com.alex.test.village.letters.PathBanner.of(path, board.state().village(), level.registryAccess());
    }

    private void drawWishes(GuiGraphics graphics, Person one, int x, int y, int w) {
        for (int i = 0; i < one.wishes().size(); i++) {
            WishLine wish = one.wishes().get(i);
            int top = y + i * BoardLayout.WISH_H;
            graphics.fill(x, top, x + 10, top + 10, wish.met() ? ACCENT : 0xFF6A6A6A);
            graphics.fill(x + 1, top + 1, x + 9, top + 9, 0xFF161616);
            if (wish.met()) BoardPaint.tick(graphics, x + 1, top + 1, ACCENT);
            String amount = wish.met() || wish.need() <= 1 ? "" : wish.have() + "/" + wish.need();
            int amountW = board.font().width(amount);
            BoardPaint.text(graphics, LetterTexts.wish(wish), x + 15, top + 1, w - 15 - (amountW == 0 ? 0 : amountW + 4), wish.met() ? GREEN : 0xFFFFFFFF);
            if (amountW > 0) graphics.drawString(board.font(), amount, x + w - amountW, top + 1, MUTED, false);
            if (board.isOver(new Box(x, top, w, BoardLayout.WISH_H))) board.hover(List.of(linesOf(LetterTexts.howTo(wish, one.brings()))));
        }
    }

    /** What the village grows into, and how far it is; a City still has people to meet. */
    private void drawNext(GuiGraphics graphics) {
        Box in = board.at().next();
        State state = board.state();
        graphics.fill(in.x(), in.y(), in.right(), in.y() + 1, 0xFF444444);
        int met = (int) state.people().stream().filter(Person::met).count();
        int next = state.size() + 1;
        if (next >= VillageSize.values().length) {
            BoardPaint.text(graphics, LetterTexts.size(state.size()), in.x(), in.y() + 6, in.w(), GOLD);
            drawBar(graphics, Tr.s("screen.dynamicvillages.board.next.met", "Met"), met, state.people().size(), in.y() + 18);
            return;
        }
        VillageSize size = VillageSize.values()[next];
        BoardPaint.text(graphics, Tr.s("screen.dynamicvillages.board.next", "Next: %s", LetterTexts.size(next)), in.x(), in.y() + 6, in.w(), GOLD);
        drawBar(graphics, Tr.s("screen.dynamicvillages.board.next.villagers", "Villagers"), state.villagers(), size.villagers(), in.y() + 18);
        drawBar(graphics, Tr.s("screen.dynamicvillages.board.next.met", "Met"), met, size.met(), in.y() + 29);
    }

    private void drawBar(GuiGraphics graphics, String label, int have, int need, int y) {
        Box in = board.at().next();
        String count = Math.min(have, need) + "/" + need;
        int labelW = 46, countW = board.font().width("20/20");
        BoardPaint.text(graphics, label, in.x(), y, labelW, MUTED);
        BoardPaint.right(graphics, count, in.right(), y, countW, 0xFFFFFFFF);
        BoardPaint.bar(graphics, in.x() + labelW + 4, y + 1, in.w() - labelW - countW - 8, 6, have / (float) need, ACCENT);
    }

    // --- what can be done about somebody ----------------------------------------------------------------------------

    private record Action(String label, boolean strong, boolean can, Runnable does, String hint) {}

    static String noRight() { return Tr.s("screen.dynamicvillages.board.hire.no_right", "Only people the owner trusts may do that here."); }

    /** Opening the job without meeting anybody. Only for whoever looks for it: no word and no price until the mouse is there. */
    private Action payment(Person one) {
        State state = board.state();
        Newcomer who = one.who();
        boolean asking = sure == who;
        boolean enough = state.emeralds() >= who.price();
        return new Action(asking ? Tr.s("screen.dynamicvillages.board.sure", "Sure? %s", who.price()) : "", asking, state.mayPay() && enough, () -> {
            if (sure == who) {
                sure = null;
                board.ask(Deed.PAY, who.name());
            } else {
                sure = who;
                sureUntil = board.ticks() + SURE_TICKS;
            }
        }, asking ? "" : !state.mayPay() ? Tr.s("screen.dynamicvillages.board.pay.no_right", "Only people the owner trusts may buy here.")
                : Tr.s("screen.dynamicvillages.board.pay.hint",
                "Can't wait? Open this job without a visit.\nIt costs %s of this village's emeralds. You carry %s.",
                who.price(), state.emeralds()) + (one.brings() ? "\n" + Tr.s("screen.dynamicvillages.board.pay.brings",
                "The Mayor sells the building they need too.") : "") + (state.allSeen() ? "" : "\n" + Tr.s("screen.dynamicvillages.board.pay.far",
                "Somebody far away may already do this job.")));
    }

    /** Invite, or take the invitation back. Null for somebody who was met or is here. */
    @Nullable
    private Action invitation(Person one) {
        if (one.met() || one.here()) return null;
        State state = board.state();
        Newcomer who = one.who();
        boolean full = !one.invited() && state.people().stream().filter(Person::invited).count() >= 3;
        return one.invited()
                ? new Action(Tr.s("screen.dynamicvillages.board.take_back", "Take back"), false, state.mayUse(),
                        () -> board.ask(Deed.CANCEL, who.name()), !state.mayUse() ? noRight() : Tr.s("screen.dynamicvillages.board.take_back.hint",
                        "Takes back your invitation. It costs nothing\nand you can invite them again."))
                : new Action(Tr.s("screen.dynamicvillages.board.invite", "Invite"), true, state.mayUse() && !full,
                        () -> board.ask(Deed.INVITE, who.name()), !state.mayUse() ? noRight() : full ? Tr.s("screen.dynamicvillages.board.three_invited",
                        "Three invitations are open. Take one back first.")
                        : LetterTexts.invite(who) + "\n" + Tr.s("screen.dynamicvillages.board.invite.hint",
                        "They come the morning after all is ticked.") + (one.brings() ? "\n" + Tr.s(
                        "screen.dynamicvillages.board.invite.brings", "The Mayor sells the building they need right away.") : ""));
    }

    private void drawAction(GuiGraphics graphics, Box box, Action action) {
        board.button(graphics, box, action.label, action.strong, action.can, action.does);
        // No hint while "Sure?" is asked: it would cover the question.
        if (board.isOver(box) && !action.hint.isEmpty()) board.hover(List.of(linesOf(action.hint)));
    }
}
