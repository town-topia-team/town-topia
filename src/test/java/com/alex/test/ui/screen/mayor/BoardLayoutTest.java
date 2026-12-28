package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.letters.Newcomer;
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
        for (int[] size : new int[][] {{426, 240}, {480, 270}, {1920, 1080}}) {
            BoardLayout at = new BoardLayout(size[0], size[1]);
            inside(new Box(0, 0, size[0], size[1]), at.frame(), "frame");
            inside(at.inner, at.cloth(), "cloth");
            inside(at.cloth(), at.page, "page");
        }
    }

    @Test
    void lettersPage() {
        onEveryScreen((at, screen) -> {
            List<Box> all = new ArrayList<>(List.of(at.mayorStrip()));
            for (int i = 0; i < 3; i++) {
                all.add(at.tab(i));
                all.add(at.letterCard(i));
                inside(at.letterCard(i), at.letterFace(i), screen + " face");
                assertTrue(at.letterFace(i).h() >= 34, screen + " face only " + at.letterFace(i).h() + " high");
                // Name, job and three lines end above the button.
                assertTrue(at.letterFace(i).bottom() + 6 + 25 + 28 <= at.cardButton(at.letterCard(i)).y(), screen + " text over the button");
            }
            for (Box box : all) inside(at.page, box, screen);
            apart(all, screen);
        });
    }

    @Test
    void oneLetter() {
        for (Newcomer who : Newcomer.values()) {
            int wishes = who.wishes().size();
            onEveryScreen((at, screen) -> {
                List<Box> all = List.of(at.portrait(), at.letterText(wishes), at.wishBox(wishes), at.outcome(),
                        at.letterButton(0, 3), at.letterButton(1, 3), at.letterButton(2, 3));
                for (Box box : all) inside(at.page, box, who + " " + screen);
                apart(all, who + " " + screen);
                assertTrue(at.letterText(wishes).h() >= 7 + 4 * 11 + 3, who + " " + screen + ": four lines do not fit " + at.letterText(wishes).h());
            });
        }
    }

    @Test
    void albumPage() {
        onEveryScreen((at, screen) -> {
            List<Box> all = new ArrayList<>(List.of(at.albumTitle(), at.albumSide()));
            for (int i = 0; i < BoardLayout.COLUMNS * BoardLayout.ROWS; i++) all.add(at.face(i));
            for (Box box : all) inside(at.under(), box, screen);
            apart(all, screen);
            for (int wishes = 1; wishes <= 4; wishes++) {
                Box portrait = at.albumPortrait(wishes);
                inside(at.albumSide(), portrait, screen + " portrait with " + wishes);
                assertTrue(portrait.h() >= 16, screen + " portrait only " + portrait.h() + " high with " + wishes);
                assertTrue(portrait.bottom() + 6 + 27 + 13 + wishes * BoardLayout.WISH_H <= at.albumButton(0, 2).y(), screen + " wishes over the buttons");
            }
        });
    }

    @Test
    void hirePage() {
        onEveryScreen((at, screen) -> {
            List<Box> all = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                all.add(at.pin(i));
                all.add(at.nameCard(i));
                inside(at.nameCard(i), at.nameFace(i), screen + " name");
            }
            for (Box box : all) inside(at.under(), box, screen);
            apart(all, screen);
            for (int i = 0; i < BoardLayout.MOST_CHOICES; i++) inside(at.choices(), at.choice(i), screen + " choice " + i);
        });
    }
}
