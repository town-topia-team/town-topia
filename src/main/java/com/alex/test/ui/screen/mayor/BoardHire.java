package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.network.LettersPayloads.Deed;
import com.alex.test.network.LettersPayloads.Guest;
import com.alex.test.network.LettersPayloads.JobLine;
import com.alex.test.network.LettersPayloads.Space;
import com.alex.test.network.LettersPayloads.State;
import com.alex.test.ui.screen.mayor.BoardGuests.Knows;
import com.alex.test.ui.screen.mayor.BoardGuests.Who;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.brain.PersonalityTraits;
import com.alex.test.village.letters.BoardPath;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

import static com.alex.test.ui.screen.mayor.BoardPaint.GREEN;
import static com.alex.test.ui.screen.mayor.MayorLook.ACCENT;
import static com.alex.test.ui.screen.mayor.MayorLook.DENIED;
import static com.alex.test.ui.screen.mayor.MayorLook.DIM;
import static com.alex.test.ui.screen.mayor.MayorLook.GOLD;
import static com.alex.test.ui.screen.mayor.MayorLook.MUTED;
import static com.alex.test.ui.screen.mayor.MayorLook.PANEL_BORDER;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW_HOVER;
import static com.alex.test.ui.screen.mayor.MayorLook.ROW_SELECTED;
import static com.alex.test.ui.screen.mayor.MayorLook.TEXT;
import static com.alex.test.ui.screen.mayor.MayorLook.linesOf;

/** The board's Hire page: the posters, everybody who can be hired today, and the panel about whoever is picked. */
final class BoardHire {

    private static final int PAPER = 0xFFE9DDBE;
    private static final int INK = 0xFF3A2C1C;
    private static final int INK_SOFT = 0xFF8A7B5C;
    private static final int NO_PATH = 0xFF5A5F64;
    private static final int OWN = 0xFF4C7A52;
    private static final int OWN_TEXT = 0xFF8FD096;
    private static final int LATER = 0xFF9CC8EE;
    private static final int GREY_BACK = 0xFF343A40;
    /** A bar is full at the best a visitor can be. */
    private static final float FULL_BAR = 34F;
    /** Nobody learns a fifth job. */
    private static final int MOST_JOBS = 4;
    private static final int SURE_TICKS = 100;
    private static final int HELD_TICKS = 15;

    /** Which job the list that covers the page is for. */
    private enum Listing { NONE, POSTER, OTHER }

    private final VillageBoardScreen board;
    private Listing listing = Listing.NONE;
    @Nullable private UUID picked;
    /** The job picked for them; null for their first. */
    @Nullable private String job;
    private int page;
    /** What the second click has to be about: who, as what, for how much. */
    @Nullable private String sure;
    private int sureUntil;
    /** Somebody else stands in the panel all of a sudden: a click that was meant for the one before must not hire them. */
    private int heldUntil;
    @Nullable private UUID offeredTo;
    @Nullable private String offered;

    BoardHire(VillageBoardScreen board) { this.board = board; }

    /** Opens or closes the list; what lies under the mouse changes with it. */
    private void list(Listing now) {
        listing = now;
        board.settle();
    }

    /** Esc closes the list of jobs before it closes the window. */
    boolean closeList() {
        if (listing == Listing.NONE) return false;
        listing = Listing.NONE;
        return true;
    }

    private static List<Who> people(State state) {
        List<Who> out = new ArrayList<>();
        for (int i = 0; i < state.guests().size(); i++) {
            Guest one = state.guests().get(i);
            out.add(new Who(i, one.own(), knows(one)));
        }
        return out;
    }

    private static List<Knows> knows(Guest one) { return one.skills().stream().map(skill -> new Knows(skill.job(), skill.level())).toList(); }

    private static int pathColor(String job) {
        BoardPath path = BoardPath.ofJob(job);
        return path == null ? NO_PATH : path.color();
    }

    private static ItemStack token(String job) { return new ItemStack(VillagerJobManager.tokenItem(Profession.byName(job))); }

    private static String name(String job) { return Profession.byName(job).shownName(); }

    private void pick(@Nullable UUID who, @Nullable String as) {
        picked = who;
        job = as;
        sure = null;
    }

    void draw(GuiGraphics graphics) {
        State state = board.state();
        List<Who> people = people(state);
        List<Integer> order = BoardGuests.order(people, state.wanted());
        if (sure != null && board.ticks() > sureUntil) sure = null;
        Guest shown = null;
        for (Guest one : state.guests()) if (one.id().equals(picked)) shown = one;
        // Whoever was picked is hired or gone: the first one takes their place.
        if (shown == null && !order.isEmpty()) {
            shown = state.guests().get(order.get(0));
            if (picked != null) {
                heldUntil = board.ticks() + HELD_TICKS;
                if (listing == Listing.OTHER) list(Listing.NONE);
            }
            pick(shown.id(), null);
            page = 0;
        }
        if (shown == null) listing = listing == Listing.OTHER ? Listing.NONE : listing;
        if (listing == Listing.NONE) {
            drawPosters(graphics, people, order);
            drawPeople(graphics, order, shown);
        } else {
            drawJobs(graphics, shown);
        }
        board.drawFoot(graphics, () -> drawSpace(graphics));
        drawSide(graphics, shown);
    }

    // --- posters ----------------------------------------------------------------------------------------------------

    private void drawPosters(GuiGraphics graphics, List<Who> people, List<Integer> order) {
        State state = board.state();
        Box left = board.at().left();
        BoardPaint.text(graphics, Tr.s("screen.dynamicvillages.board.wanted", "Wanted"), left.x(), left.y(), left.w(), GOLD);
        for (int i = 0; i < BoardLayout.POSTERS; i++) {
            Box box = board.at().poster(i);
            if (i < state.wanted().size()) {
                drawPoster(graphics, state.wanted().get(i), i, people, order);
                continue;
            }
            BoardPaint.dashed(graphics, box, i == state.wanted().size() ? 0xFF7A7A7A : 0xFF4A4A4A);
            if (i > state.wanted().size()) continue;
            boolean can = state.mayUse(), over = board.isOver(box);
            BoardPaint.middle(graphics, Tr.s("screen.dynamicvillages.board.new_poster", "+ New poster"), box, box.y() + (box.h() - 8) / 2,
                    !can ? DIM : over ? TEXT : 0xFFD0D0D0);
            if (over) board.hover(List.of(linesOf(!can ? BoardTree.noRight() : Tr.s("screen.dynamicvillages.board.new_poster.hint",
                    "Say which job you need. It is free.\nSome nomads come because of a poster."))));
            if (can) board.click(box, () -> list(Listing.POSTER));
        }
    }

    private void drawPoster(GuiGraphics graphics, String wanted, int i, List<Who> people, List<Integer> order) {
        Box box = board.at().poster(i), sign = board.at().posterSign(i), off = board.at().posterOff(i);
        boolean mine = board.state().mayUse(), over = board.isOver(box) && !(mine && board.isOver(off));
        graphics.fill(box.x() + 1, box.y() + 1, box.right() + 1, box.bottom() + 1, 0x60000000);
        BoardPaint.fill(graphics, box, over ? 0xFFF7EED2 : PAPER);
        graphics.fill(box.x(), box.bottom() - 1, box.right(), box.bottom(), 0xFFB8A983);
        BoardPaint.ribbon(graphics, sign, pathColor(wanted), BoardLayout.POSTER_POINT);
        BoardPaint.item(graphics, token(wanted), sign.x() + sign.w() / 2F - 8, sign.y() + sign.h() / 2F - 8, 16);
        int x = sign.right() + BoardLayout.POSTER_POINT + 5, y = box.y() + box.h() / 2;
        BoardPaint.text(graphics, name(wanted), x, y - 9, off.x() - x, INK);
        int count = BoardGuests.count(people, wanted);
        BoardPaint.text(graphics, count == 0 ? Tr.s("screen.dynamicvillages.board.nobody", "Nobody yet")
                : count == 1 ? Tr.s("screen.dynamicvillages.board.one_name", "1 person")
                : Tr.s("screen.dynamicvillages.board.names", "%s people", count), x, y + 2, box.right() - 3 - x, count == 0 ? INK_SOFT : 0xFF2F6A35);
        boolean offOver = mine && board.isOver(off);
        if (mine) BoardPaint.text(graphics, "x", off.x() + 3, off.y() + 1, 8, offOver ? 0xFFB03020 : INK_SOFT);
        if (offOver) board.hover(Component.literal(isPaid(wanted)
                ? Tr.s("screen.dynamicvillages.board.unpin", "Take it down. You get the token back.")
                : Tr.s("screen.dynamicvillages.board.take_down", "Take the poster down.")));
        if (mine) board.click(off, () -> board.ask(Deed.TAKE_DOWN, wanted));
        if (over) board.hover(List.of(linesOf(count == 0
                ? Tr.s("screen.dynamicvillages.board.poster.none", "Nobody here knows this job.\nNomads visit in the morning.")
                : Tr.s("screen.dynamicvillages.board.poster.best", "Shows who does this job best."))));
        int best = BoardGuests.best(people, wanted);
        board.click(box, () -> {
            if (best < 0) return;
            pick(board.state().guests().size() > best ? board.state().guests().get(best).id() : null, wanted);
            page = Math.max(0, order.indexOf(best)) / BoardLayout.CARDS;
        });
    }

    private boolean isPaid(String wanted) { return board.state().wanted().indexOf(wanted) < board.state().paid(); }

    @Nullable
    private JobLine line(String of) {
        for (JobLine one : board.state().jobs()) if (one.job().equals(of)) return one;
        return null;
    }

    // --- people -----------------------------------------------------------------------------------------------------

    private void drawPeople(GuiGraphics graphics, List<Integer> order, @Nullable Guest shown) {
        Box title = board.at().peopleTitle(), cards = board.at().cards();
        int pages = BoardGuests.pages(order.size());
        page = Math.clamp(page, 0, pages - 1);
        BoardPaint.text(graphics, Tr.s("screen.dynamicvillages.board.today", "In the village today"), title.x(), title.y(),
                title.w() - (pages > 1 ? 58 : 0), GOLD);
        if (pages > 1) {
            Box back = board.at().pager(0), on = board.at().pager(1);
            drawArrow(graphics, back, "<", page > 0, () -> page--);
            drawArrow(graphics, on, ">", page < pages - 1, () -> page++);
            BoardPaint.middle(graphics, page + 1 + "/" + pages, new Box(back.right(), title.y(), on.x() - back.right(), 9), title.y(), MUTED);
        }
        if (order.isEmpty()) {
            BoardPaint.box(graphics, cards, BoardTree.CARD, PANEL_BORDER);
            String words = Tr.s("screen.dynamicvillages.board.nobody_today", "Nobody can be hired today. Nomads visit in the morning. A poster brings more of the ones you need.");
            int w = cards.w() - 40, lines = Math.min(5, BoardPaint.lines(words, w));
            BoardPaint.paragraph(graphics, words, cards.x() + 20, cards.y() + (cards.h() - lines * 10) / 2, w, 5, MUTED, true);
            return;
        }
        for (int i = 0; i < BoardLayout.CARDS && page * BoardLayout.CARDS + i < order.size(); i++) {
            Guest one = board.state().guests().get(order.get(page * BoardLayout.CARDS + i));
            drawCard(graphics, one, board.at().card(i), board.at().cardFace(i), shown != null && one.id().equals(shown.id()));
        }
    }

    private void drawArrow(GuiGraphics graphics, Box box, String sign, boolean can, Runnable does) {
        boolean over = can && board.isOver(box);
        BoardPaint.box(graphics, box, over ? ROW_HOVER : BoardTree.CARD, PANEL_BORDER);
        BoardPaint.middle(graphics, sign, box, box.y() + 2, can ? TEXT : DIM);
        if (can) board.click(box, does);
    }

    private void drawFace(GuiGraphics graphics, Guest one, Box box, int back) {
        if (one.newcomer() >= 0 && one.newcomer() < Newcomer.values().length) {
            board.face(graphics, BoardTree.job(Newcomer.values()[one.newcomer()]), box, false, back);
        } else {
            board.person(graphics, one.id(), !one.own(), box, back);
        }
    }

    private static String firstName(Guest one) {
        return one.newcomer() >= 0 && one.newcomer() < Newcomer.values().length ? Newcomer.values()[one.newcomer()].callName()
                : one.name().split(" ")[0];
    }

    /** Behind a face: their first job's path, darker. */
    private static int back(int color) { return 0xFF000000 | (color >> 1 & 0x7F7F7F); }

    private void drawCard(GuiGraphics graphics, Guest one, Box box, Box face, boolean on) {
        List<Knows> jobs = BoardGuests.jobs(knows(one), board.state().wanted());
        int color = one.own() ? OWN : jobs.isEmpty() ? NO_PATH : pathColor(jobs.get(0).job());
        boolean wanted = !jobs.isEmpty() && board.state().wanted().contains(jobs.get(0).job());
        boolean over = board.isOver(box);
        if (on || over) graphics.fill(box.x() - 2, box.y() - 2, box.right() + 2, box.bottom() + 2, on ? 0xFFFFFFFF : 0xFF8A8A8A);
        BoardPaint.box(graphics, box, BoardTree.CARD, 0xFF101010);
        drawFace(graphics, one, face, wanted || one.own() ? back(color) : GREY_BACK);
        graphics.fill(face.x(), face.bottom(), face.right(), face.bottom() + 2, color);
        if (one.signed()) BoardPaint.above(graphics, () -> BoardPaint.item(graphics, new ItemStack(Items.PAPER), box.right() - 14, box.y() - 1, 14));
        int y = face.bottom() + 5;
        BoardPaint.middle(graphics, firstName(one), box, y, 0xFFFFFFFF);
        if (jobs.isEmpty()) {
            BoardPaint.middle(graphics, Tr.s("screen.dynamicvillages.board.no_job", "No job"), box, y + 12, MUTED);
        } else {
            String level = "" + jobs.get(0).level(), more = jobs.size() > 1 ? "+" + (jobs.size() - 1) : "";
            int levelW = board.font().width(level), moreW = more.isEmpty() ? 0 : board.font().width(more) + 4;
            int x = box.x() + (box.w() - 16 - levelW - moreW) / 2;
            BoardPaint.item(graphics, token(jobs.get(0).job()), x, y + 9, 13);
            graphics.drawString(board.font(), level, x + 16, y + 12, 0xFFFFFFFF, false);
            if (!more.isEmpty()) graphics.drawString(board.font(), more, x + 16 + levelW + 4, y + 12, MUTED, false);
        }
        BoardPaint.middle(graphics, one.own() ? Tr.s("screen.dynamicvillages.board.yours", "Yours") : leaves(one), box, y + 23,
                one.own() ? OWN_TEXT : one.leaves() == 0 ? GOLD : LATER);
        if (over) {
            List<Component> lines = new ArrayList<>(List.of(Component.literal(one.name())));
            for (Knows each : jobs) lines.add(Component.literal(name(each.job()) + " " + each.level()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal(stay(one)).withStyle(ChatFormatting.GRAY));
            if (one.signed()) lines.add(Component.literal(Tr.s("screen.dynamicvillages.board.signed", "Signed your poster")).withStyle(ChatFormatting.GREEN));
            board.hover(lines);
        }
        board.click(box, () -> pick(one.id(), null));
    }

    private static String leaves(Guest one) {
        return one.leaves() == 0 ? Tr.s("screen.dynamicvillages.board.leaves.tonight", "Tonight")
                : one.leaves() == 1 ? Tr.s("screen.dynamicvillages.board.leaves.tomorrow", "Tomorrow")
                : Tr.s("screen.dynamicvillages.board.leaves.days", "%s days", one.leaves());
    }

    private static String stay(Guest one) {
        return one.own() ? Tr.s("screen.dynamicvillages.board.stay.own", "Lives in your village")
                : one.leaves() == 0 ? Tr.s("screen.dynamicvillages.board.stay.tonight", "Leaves tonight")
                : one.leaves() == 1 ? Tr.s("screen.dynamicvillages.board.stay.tomorrow", "Leaves tomorrow")
                : Tr.s("screen.dynamicvillages.board.stay.days", "Leaves in %s days", one.leaves());
    }

    /** Beds, food and room for more nomads. */
    private void drawSpace(GuiGraphics graphics) {
        Box foot = board.at().foot();
        Space space = board.state().space();
        String[] words = {Tr.s("screen.dynamicvillages.board.space.beds", "Free beds %s", space.beds()),
                space.food() ? Tr.s("screen.dynamicvillages.board.space.food", "Food") : Tr.s("screen.dynamicvillages.board.space.no_food", "No food"),
                Tr.s("screen.dynamicvillages.board.space.more", "Room for %s more", space.more())};
        ItemStack[] icons = {new ItemStack(Items.RED_BED), new ItemStack(Items.BREAD), new ItemStack(Items.NAME_TAG)};
        boolean[] bad = {space.beds() == 0, !space.food(), space.more() == 0};
        String[] hints = {Tr.s("screen.dynamicvillages.board.space.beds.hint", "Beds in your houses that nobody has.\nA few villagers may live here without one."),
                Tr.s("screen.dynamicvillages.board.space.food.hint", "Nomads only stay when there is food\nin the village's storage."),
                Tr.s("screen.dynamicvillages.board.space.more.hint", "So many nomads can still move in.\nMore beds make more room.")};
        int all = 0;
        for (String word : words) all += 14 + board.font().width(word);
        int gap = Math.clamp((foot.w() - all) / 2, 4, 16), over = Math.max(0, all + 2 * gap - foot.w());
        int x = foot.x();
        for (int i = 0; i < words.length; i++) {
            BoardPaint.item(graphics, icons[i], x, foot.y() - 2, 11);
            int width = 14 + BoardPaint.text(graphics, words[i], x + 14, foot.y(), board.font().width(words[i]) - Math.ceilDiv(over, 3), bad[i] ? DENIED : 0xFFD8D8D8);
            if (board.isOver(new Box(x, foot.y() - 2, width, 12))) board.hover(List.of(linesOf(hints[i])));
            x += width + gap;
        }
    }

    // --- which job --------------------------------------------------------------------------------------------------

    private void drawJobs(GuiGraphics graphics, @Nullable Guest shown) {
        Box all = board.at().jobs();
        boolean poster = listing == Listing.POSTER;
        BoardPaint.box(graphics, all, BoardTree.CARD, PANEL_BORDER);
        BoardPaint.text(graphics, poster ? Tr.s("screen.dynamicvillages.board.which_poster", "Which job do you need?")
                : Tr.s("screen.dynamicvillages.board.which_job", "Which job for %s?", shown == null ? "" : firstName(shown)),
                all.x() + 6, all.y() + 6, board.at().jobsBack().x() - all.x() - 12, GOLD);
        board.button(graphics, board.at().jobsBack(), Tr.s("screen.dynamicvillages.board.back", "Back"), false, true, () -> list(Listing.NONE));
        List<JobLine> jobs = board.state().jobs();
        for (int i = 0; i < Math.min(jobs.size(), BoardLayout.JOB_COLUMNS * BoardLayout.JOB_ROWS); i++) {
            JobLine one = jobs.get(i);
            Box box = board.at().job(i);
            boolean hangs = poster && board.state().wanted().contains(one.job());
            String no = hangs ? Tr.s("screen.dynamicvillages.board.hangs", "This poster hangs already.")
                    : !one.open() && (poster || !one.free()) ? Tr.s("screen.dynamicvillages.board.not_open", "Nobody here knows that job yet. The People page says who does.")
                    : !poster && !one.place() ? LetterTexts.noPlace(one.job())
                    : one.price() < 0 && (poster || !one.free()) ? Tr.s("screen.dynamicvillages.board.not_sold", "The Mayor does not sell that token.") : null;
            boolean over = board.isOver(box);
            BoardPaint.box(graphics, box, no != null ? 0xFF1E1E1E : over ? ROW_SELECTED : 0xFF303030, no == null && over ? ACCENT : 0xFF3A3A3A);
            BoardPaint.item(graphics, token(one.job()), box.x() + 3, box.y() + (box.h() - 13) / 2F, 13);
            if (no != null) BoardPaint.above(graphics, () -> graphics.fill(box.x() + 1, box.y() + 1, box.x() + 18, box.bottom() - 1, 0xA01E1E1E));
            BoardPaint.text(graphics, name(one.job()), box.x() + 20, box.y() + (box.h() - 8) / 2, box.w() - 23, no != null ? DIM : TEXT);
            if (over && no != null) board.hover(board.font().getSplitter().splitLines(no, MayorLook.TIP_WRAP_W, net.minecraft.network.chat.Style.EMPTY)
                    .stream().<Component>map(line -> Component.literal(line.getString())).toList());
            if (no != null) continue;
            board.click(box, () -> {
                if (poster) board.ask(Deed.HANG, one.job());
                else pick(picked, one.job());
                list(Listing.NONE);
            });
        }
    }

    // --- the panel --------------------------------------------------------------------------------------------------

    private void drawSide(GuiGraphics graphics, @Nullable Guest one) {
        BoardLayout at = board.at();
        BoardPaint.box(graphics, at.side(), BoardTree.CARD, PANEL_BORDER);
        Box text = at.sideText();
        if (one == null) {
            BoardPaint.paragraph(graphics, Tr.s("screen.dynamicvillages.board.hire_how",
                            "Everybody who visits and wants work is shown here. Pick one, pick a job, and they move in."),
                    text.x(), text.y() + 10, text.w(), 10, MUTED, false);
            return;
        }
        List<Knows> rows = new ArrayList<>(BoardGuests.jobs(knows(one), board.state().wanted()));
        String as = job != null ? job : rows.isEmpty() ? null : rows.get(0).job();
        // A poster went up or down: another job stands on the button all of a sudden.
        if (job == null && one.id().equals(offeredTo) && !java.util.Objects.equals(as, offered)) board.settle();
        offeredTo = one.id();
        offered = as;
        boolean learns = as != null && rows.stream().noneMatch(each -> each.job().equals(as));
        boolean other = one.newcomer() < 0 && one.skills().size() < MOST_JOBS;
        if (learns) rows.add(new Knows(as, 0));
        int count = Math.max(1, rows.size());
        Box picture = at.hirePicture(count, other);
        int color = one.own() ? OWN : rows.isEmpty() ? NO_PATH : pathColor(rows.get(0).job());
        drawFace(graphics, one, picture, one.own() ? back(color) : GREY_BACK);
        graphics.fill(picture.x(), picture.bottom(), picture.right(), picture.bottom() + 2, color);
        int y = at.hireWords(count, other);
        BoardPaint.text(graphics, one.name(), text.x(), y, text.w(), 0xFFFFFFFF);
        BoardPaint.text(graphics, stay(one), text.x(), y + 11, text.w(), one.own() ? OWN_TEXT : one.leaves() == 0 ? GOLD : LATER);
        drawTraits(graphics, one, new Box(text.x(), y + 22, text.w(), 9));
        BoardPaint.text(graphics, Tr.s("screen.dynamicvillages.board.knows", "Knows"), text.x(), y + 35, text.w(), 0xFFFFFFFF);
        if (rows.isEmpty()) {
            Box row = at.jobRow(0, count, other);
            BoardPaint.text(graphics, Tr.s("screen.dynamicvillages.board.knows_nothing", "No job yet"), text.x(), row.y() + 4, text.w(), MUTED);
        }
        for (int i = 0; i < rows.size(); i++) drawRow(graphics, rows.get(i), at.jobRow(i, count, other), rows.get(i).job().equals(as));
        if (other) {
            Box box = at.otherJob(count, other);
            boolean can = board.state().mayUse(), over = board.isOver(box);
            BoardPaint.text(graphics, rows.isEmpty() ? Tr.s("screen.dynamicvillages.board.pick_job", "Pick a job...")
                    : Tr.s("screen.dynamicvillages.board.other_job", "Another job..."), text.x(), box.y() + 2, text.w(), !can ? DIM : over ? TEXT : MUTED);
            if (over) board.hover(List.of(linesOf(!can ? BoardTree.noRight() : Tr.s("screen.dynamicvillages.board.other_job.hint", "Teach them something new.\nMost begin at a low level."))));
            if (can) board.click(box, () -> list(Listing.OTHER));
        }
        drawHire(graphics, one, as);
    }

    /** As many as can be read in that room, then how many more there are; hovering tells all of them. */
    private String fitting(List<String> names, int room) {
        for (int shown = names.size(); ; shown--) {
            String line = String.join(", ", names.subList(0, shown)) + (shown < names.size() ? " +" + (names.size() - shown) : "");
            if (shown == 1 || board.font().width(line) * BoardPaint.LEAST_TEXT <= room) return line;
        }
    }

    private void drawTraits(GuiGraphics graphics, Guest one, Box box) {
        List<PersonalityTraits.Trait> traits = one.traits().stream().map(PersonalityTraits.Trait::fromNetworkId).filter(java.util.Objects::nonNull).toList();
        BoardPaint.text(graphics, traits.isEmpty() ? Tr.s("screen.dynamicvillages.board.no_traits", "Nothing special")
                : fitting(traits.stream().map(each -> each.title).toList(), box.w()), box.x(), box.y(), box.w(), MUTED);
        if (traits.isEmpty() || !board.isOver(box)) return;
        List<Component> lines = new ArrayList<>();
        for (PersonalityTraits.Trait each : traits) {
            lines.add(Component.literal(each.title));
            lines.add(Component.literal(each.line1).withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal(each.line2).withStyle(ChatFormatting.GRAY));
        }
        board.hover(lines);
    }

    /** Token, name, how good; level 0 is a job they would have to learn. */
    private void drawRow(GuiGraphics graphics, Knows one, Box row, boolean on) {
        if (on || board.isOver(row)) BoardPaint.fill(graphics, row, on ? 0xFF3C4F40 : 0xFF333333);
        if (on) graphics.fill(row.x(), row.y(), row.x() + 1, row.bottom(), ACCENT);
        BoardPaint.item(graphics, token(one.job()), row.x() + 3, row.y() + 1, 13);
        String level = one.level() > 0 ? "" + one.level() : Tr.s("screen.dynamicvillages.board.new_job", "New");
        int right = row.right() - 3, levelW = board.font().width(level);
        // A long job name takes room from the bar, down to half of it.
        int spare = row.w() - 20 - 3 - Math.max(levelW, 12) - 8 - board.font().width(name(one.job()));
        int barW = one.level() > 0 ? Math.clamp(spare, 14, 28) : 0;
        BoardPaint.right(graphics, level, right, row.y() + 4, levelW, one.level() > 0 ? 0xFFFFFFFF : GREEN);
        int bar = right - Math.max(levelW, 12) - 4 - barW;
        if (barW > 0) BoardPaint.bar(graphics, bar, row.y() + 5, barW, 6, one.level() / FULL_BAR, ACCENT);
        BoardPaint.text(graphics, name(one.job()), row.x() + 20, row.y() + 4, bar - 4 - row.x() - 20, on ? 0xFFFFFFFF : 0xFFC8C8C8);
        board.click(row, () -> {
            job = one.job();
            sure = null;
        });
    }

    /** The one button. Emeralds are only taken on the second click. */
    private void drawHire(GuiGraphics graphics, Guest one, @Nullable String as) {
        State state = board.state();
        Box box = board.at().hireButton();
        JobLine line = as == null ? null : line(as);
        boolean free = line != null && line.free();
        String no = as == null ? Tr.s("screen.dynamicvillages.board.hire.pick", "Pick a job for them first.")
                : !state.mayUse() ? Tr.s("screen.dynamicvillages.board.hire.no_right", "Only people the owner trusts may do that here.")
                : !free && line != null && !line.open() || line == null && !free
                        ? Tr.s("screen.dynamicvillages.board.not_open", "Nobody here knows that job yet. The People page says who does.")
                : !free && line.price() < 0 ? Tr.s("screen.dynamicvillages.board.not_sold", "The Mayor does not sell that token.")
                : !free && !state.mayPay() ? Tr.s("screen.dynamicvillages.board.pay.no_right", "Only people the owner trusts may buy here.")
                : line != null && !line.place() ? LetterTexts.noPlace(as)
                : !one.own() && !state.space().food() ? Tr.s("screen.dynamicvillages.board.space.food.hint", "Nomads only stay when there is food\nin the village's storage.")
                : !one.own() && state.space().more() < 1 ? Tr.s("screen.dynamicvillages.board.hire.no_room", "No room for another nomad.\nBuild more beds first.")
                : !free && state.emeralds() < line.price() ? Tr.s("screen.dynamicvillages.board.too_few",
                        "That costs %s of this village's emeralds. You have %s.", line.price(), state.emeralds()) : null;
        boolean over = board.isOver(box), can = no == null;
        String key = one.id() + "/" + as + "/" + (line == null ? 0 : line.price());
        boolean asking = can && !free && key.equals(sure);
        boolean priced = line != null && (free || line.price() >= 0);
        String label = asking ? Tr.s("screen.dynamicvillages.board.sure_short", "Sure?")
                : as == null ? Tr.s("screen.dynamicvillages.board.hire", "Hire")
                : one.own() ? Tr.s("screen.dynamicvillages.board.give_job", "Give the job")
                : Tr.s("screen.dynamicvillages.board.hire_as", "Hire as %s", name(as));
        String price = priced && !free ? "" + line.price() : "";
        int tail = !priced ? 0 : 16 + (free ? 0 : board.font().width(price) + 1), room = box.w() - 8 - tail;
        // A long job name: it is marked in the row above, so the button can leave it out.
        if (!asking && !one.own() && as != null && board.font().width(label) > room) label = Tr.s("screen.dynamicvillages.board.hire", "Hire");
        BoardPaint.box(graphics, box, !can ? 0xFF242824 : over ? 0xFF4E6F53 : ROW_SELECTED, !can ? PANEL_BORDER : asking ? GOLD : ACCENT);
        int color = can ? asking ? GOLD : 0xFFFFFFFF : 0xFF7A7A7A;
        int x = box.x() + (box.w() - Math.min(room, board.font().width(label)) - tail) / 2, y = box.y() + (box.h() - 8) / 2;
        x += BoardPaint.text(graphics, label, x, y, room, color) + 4;
        if (priced) {
            BoardPaint.item(graphics, free ? token(as) : new ItemStack(Items.EMERALD), x, y - 2, 12);
            if (!free) graphics.drawString(board.font(), price, x + 13, y, color, false);
        }
        if (over) board.hover(List.of(linesOf(no != null ? no : free
                ? Tr.s("screen.dynamicvillages.board.hire.free", "You have the token already.\nThis costs no emeralds.")
                : Tr.s("screen.dynamicvillages.board.hire.hint", "Buys the job token from the Mayor\nand gives it to them right away.\nYou carry %s emeralds.", state.emeralds()))));
        if (!can || board.ticks() < heldUntil) return;
        board.click(box, () -> {
            if (!free && !key.equals(sure)) {
                sure = key;
                sureUntil = board.ticks() + SURE_TICKS;
                return;
            }
            sure = null;
            board.hire(one.id(), as, free ? 0 : line.price());
        });
    }
}
