package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.letters.BoardPath;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every page of the Village Board fits every screen without scrolling, and nothing lies over something else. */
class BoardLayoutTest {

    private static void onEveryScreen(BiConsumer<BoardLayout, String> check) {
        for (int w = BoardLayout.LEAST_W; w <= 1000; w += 7) {
            for (int h = BoardLayout.LEAST_H; h <= 600; h += 7) check.accept(new BoardLayout(w, h), w + "x" + h);
        }
        for (int[] auto : new int[][] {{426, 240}, {427, 240}, {480, 270}, {640, 360}}) {
            check.accept(new BoardLayout(auto[0], auto[1]), auto[0] + "x" + auto[1]);
        }
    }

    private static void inside(Box in, Box box, String what) {
        assertTrue(box.w() > 0 && box.h() > 0, what + " has no room: " + box);
        assertTrue(box.x() >= in.x() && box.y() >= in.y() && box.right() <= in.right() && box.bottom() <= in.bottom(),
                what + " " + box + " sticks out of " + in);
    }

    private static void apart(List<Box> boxes, String what) {
        for (int i = 0; i < boxes.size(); i++) {
            for (int j = i + 1; j < boxes.size(); j++) {
                Box a = boxes.get(i), b = boxes.get(j);
                assertTrue(a.right() <= b.x() || b.right() <= a.x() || a.bottom() <= b.y() || b.bottom() <= a.y(),
                        what + ": " + a + " lies over " + b);
            }
        }
    }

    @Test
    void theWindowFitsTheScreen() {
        onEveryScreen((at, screen) -> {
            String[] size = screen.split("x");
            inside(new Box(2, 2, Integer.parseInt(size[0]) - 4, Integer.parseInt(size[1]) - 4), at.window, "window");
            inside(at.window, at.page, "page");
            // Two tabs in the longest language, and 60 pixels of the village's name.
            Box people = at.tab(0, 110, 110), hire = at.tab(1, 110, 110);
            apart(List.of(people, hire, at.page), screen + " tabs");
            assertTrue(people.x() >= at.page.x() + 21 + 60 + 78 && hire.right() == at.page.right(), screen + " tabs " + people);
        });
    }

    @Test
    void paths() {
        onEveryScreen((at, screen) -> {
            List<Box> rows = new ArrayList<>(List.of(at.side(), at.foot()));
            for (BoardPath path : BoardPath.values()) {
                int row = path.ordinal(), count = path.people().size();
                String what = screen + " " + path;
                Box all = at.path(row);
                rows.add(all);
                Box ribbon = at.ribbon(row);
                inside(all, ribbon, what);
                List<Box> starters = new ArrayList<>();
                // Under the path's name, which ends 13 down.
                for (int i = 0; i < path.starts().size(); i++) {
                    starters.add(at.starter(row, i, path.starts().size()));
                    inside(new Box(ribbon.x() + 1, ribbon.y() + 14, ribbon.w() - 2, ribbon.h() - 15), starters.get(i), what + " starter");
                }
                apart(starters, what);
                List<Box> beside = new ArrayList<>(List.of(new Box(ribbon.x(), ribbon.y(), ribbon.w() + BoardLayout.POINT, ribbon.h()), at.banner(row)));
                List<Box> names = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    Box one = at.person(row, i, count);
                    assertTrue(one.w() == one.h() && one.w() >= 24, what + " face " + one);
                    Box framed = new Box(one.x() - 2, one.y() - 2, one.w() + 4, one.h() + 4);
                    inside(all, framed, what + " face");
                    beside.add(framed);
                    beside.add(at.linkToken(row, i, count));
                    Box link = at.link(row, i, count), token = at.linkToken(row, i, count);
                    assertTrue(token.x() > link.x() && token.right() < link.right(), what + " no line beside the token " + token + " on " + link);
                    names.add(at.personName(row, i, count));
                    inside(all, names.get(i), what + " name");
                    assertTrue(names.get(i).w() >= 45, what + " name only " + names.get(i).w() + " wide");
                }
                assertTrue(at.lastLink(row, count).w() >= 2, what + " no line to the banner");
                for (Box box : beside) inside(all, box, what);
                apart(beside, what);
                apart(names, what + " names");
            }
            for (Box box : rows) inside(at.page, box, screen);
            apart(rows, screen);
        });
    }

    @Test
    void panel() {
        onEveryScreen((at, screen) -> {
            for (int lines = 1; lines <= 2; lines++) for (int wishes = 1; wishes <= 4; wishes++) {
                String what = screen + " " + lines + " lines, " + wishes + " wishes";
                Box picture = at.sidePicture(lines, wishes);
                inside(at.side(), picture, what);
                assertTrue(picture.h() >= 26, what + ": picture only " + picture.h() + " high");
                assertTrue(picture.bottom() + BoardLayout.wordsHeight(lines, wishes) <= at.sideButton(0, 2).y(), what + ": words over the buttons");
            }
            Box left = at.sideButton(0, 2), right = at.sideButton(1, 2);
            for (Box box : List.of(left, right, at.next())) inside(at.side(), box, screen);
            apart(List.of(left, right, at.next()), screen);
            assertTrue(left.w() >= 50, screen + " button only " + left.w());
            Box invite = at.mainButton(), pay = at.payButton();
            for (Box box : List.of(invite, pay)) inside(at.side(), box, screen);
            apart(List.of(invite, pay, at.next()), screen);
            assertTrue(invite.w() >= 4 * pay.w(), screen + ": inviting is the big one");
            // "Sure?" grows out of the small button, so the second click needs no moving.
            assertTrue(right.x() <= pay.x() && right.right() == pay.right() && right.y() == pay.y() && right.h() == pay.h(), screen + ": sure is elsewhere");
        });
    }

    @Test
    void hirePage() {
        onEveryScreen((at, screen) -> {
            List<Box> all = new ArrayList<>(List.of(at.foot(), at.peopleTitle()));
            for (int i = 0; i < BoardLayout.POSTERS; i++) {
                all.add(at.poster(i));
                inside(at.poster(i), at.posterSign(i), screen + " poster");
                inside(at.poster(i), at.posterOff(i), screen + " poster");
                int words = at.posterOff(i).x() - at.posterSign(i).right() - BoardLayout.POSTER_POINT - 5;
                assertTrue(words >= 30, screen + " poster: only " + words + " for the job");
            }
            for (int i = 0; i < BoardLayout.CARDS; i++) {
                all.add(at.card(i));
                inside(at.cards(), at.card(i), screen + " card");
                inside(at.card(i), at.cardFace(i), screen + " face");
                assertTrue(at.cardFace(i).h() >= 36, screen + " face only " + at.cardFace(i).h() + " high");
                assertTrue(at.card(i).w() >= 48, screen + " card only " + at.card(i).w() + " wide");
            }
            for (Box box : all) inside(at.left(), box, screen);
            apart(all, screen);
            apart(List.of(at.pager(0), at.pager(1), at.card(0), at.card(4), at.poster(2)), screen + " arrows");
            inside(at.left(), at.pager(1), screen + " arrow");
        });
    }

    @Test
    void whichJob() {
        onEveryScreen((at, screen) -> {
            inside(at.left(), at.jobs(), screen);
            List<Box> all = new ArrayList<>(List.of(at.jobsBack()));
            for (int i = 0; i < BoardLayout.JOB_COLUMNS * BoardLayout.JOB_ROWS; i++) all.add(at.job(i));
            for (Box box : all) inside(at.jobs(), box, screen);
            apart(all, screen);
            assertTrue(at.job(0).h() >= 15, screen + " job only " + at.job(0).h() + " high");
            apart(List.of(at.jobs(), at.foot()), screen);
        });
    }

    @Test
    void hirePanel() {
        onEveryScreen((at, screen) -> {
            // Three jobs and one to learn, which can still be changed; or four they know.
            for (int rows = 1; rows <= 4; rows++) for (boolean other : new boolean[]{false, true}) {
                String what = screen + " " + rows + " rows" + (other ? " and another" : "");
                Box picture = at.hirePicture(rows, other);
                inside(at.side(), picture, what);
                assertTrue(picture.h() >= 30, what + ": picture only " + picture.h() + " high");
                List<Box> all = new ArrayList<>(List.of(picture, new Box(at.sideText().x(), at.hireWords(rows, other), at.sideText().w(), 43), at.hireButton()));
                for (int i = 0; i < rows; i++) all.add(at.jobRow(i, rows, other));
                if (other) all.add(at.otherJob(rows, other));
                for (Box box : all) inside(at.side(), box, what);
                apart(all, what);
            }
        });
    }
}
