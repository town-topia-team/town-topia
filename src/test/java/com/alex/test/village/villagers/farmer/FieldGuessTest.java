package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fields drawn as text, a row of text per row of the field: a letter is a plant that counts as a clue, '.' a bare plot,
 * ',' a bare plot hoed after the rest was planted, '+' soil beside the field, ' ' no field. The answer has a letter on
 * every plot. 'S' is a melon stem and 'F' in an answer the place kept for its fruit.
 */
class FieldGuessTest {
    private static final String CROPS = " bcpwS";

    private static String[] guess(String... drawing) {
        List<int[]> spots = new ArrayList<>();
        int[] answer = FieldGuess.read(field(spots, drawing));
        char[][] out = new char[drawing.length][];
        for (int z = 0; z < out.length; z++) out[z] = " ".repeat(drawing[z].length()).toCharArray();
        for (int i = 0; i < answer.length; i++) {
            int crop = answer[i];
            out[spots.get(i)[1]][spots.get(i)[0]] = crop == FieldGuess.FRUIT ? 'F' : crop == 0 ? '?' : CROPS.charAt(crop);
        }
        String[] rows = new String[out.length];
        for (int z = 0; z < rows.length; z++) rows[z] = new String(out[z]);
        return rows;
    }

    /** How many bare plots of the drawing wait because the player seems not to be done. */
    private static int unfinished(String... drawing) {
        int count = 0;
        for (boolean waits : FieldGuess.unfinished(field(new ArrayList<>(), drawing))) if (waits) count++;
        return count;
    }

    private static FieldGuess.Field field(List<int[]> spots, String... drawing) {
        FieldGuess.Field field = new FieldGuess.Field();
        for (int z = 0; z < drawing.length; z++) {
            for (int x = 0; x < drawing[z].length(); x++) {
                char c = drawing[z].charAt(x);
                if (c == ' ') continue;
                int crop = Math.max(0, CROPS.indexOf(c));
                field.add(x, z, crop, c == ',', c == '+', c == 'S');
                spots.add(new int[] {x, z});
            }
        }
        return field;
    }

    @Test
    void everySecondRowPlantedLooksUnfinished() {
        assertEquals(10, unfinished("wwwww", ".....", "wwwww", ".....", "wwwww"));
        assertEquals(6, unfinished("w.w.w", "w.w.w", "w.w.w"));
    }

    @Test
    void onlyTheBorderPlantedLooksUnfinished() {
        assertEquals(6, unfinished("wwwww", "w...w", "w...w", "wwwww"));
    }

    @Test
    void anUnfinishedBedDoesNotHoldUpTheNextOne() {
        assertEquals(4, unfinished("ww w..", ".. ...", "ww ...", ".. ...", "ww ..."));
    }

    @Test
    void aFieldBegunAtOneSideIsNotHeldUp() {
        assertEquals(0, unfinished("wwwww", "ccccc", ".....", "....."));
        assertEquals(0, unfinished("w....", ".....", "..w..", "....."));
        assertEquals(0, unfinished("wwwww", ".....", "w.www", ".....", "wwwww"));
    }

    @Test
    void theFreeRowsOfAMelonFieldAreNoUnfinishedRows() {
        assertEquals(0, unfinished("SSSSS", ".....", "SSSSS", "....."));
    }

    @Test
    void nothingPlantedSaysNothing() {
        assertArrayEquals(new String[] {"???", "???"}, guess("...", "..."));
    }

    @Test
    void twoCarrotsMakeACarrotField() {
        assertArrayEquals(new String[] {"ccccc", "ccccc", "ccccc"}, guess(".....", ".cc..", "....."));
    }

    @Test
    void rowsTakingTurnsGoOn() {
        assertArrayEquals(new String[] {"wwwww", "ccccc", "wwwww", "ccccc", "wwwww", "ccccc"},
                guess("wwwww", "ccccc", "wwwww", ".....", ".....", "....."));
    }

    @Test
    void rowsTheOtherWayGoOnToo() {
        assertArrayEquals(new String[] {"wcwcwc", "wcwcwc", "wcwcwc"}, guess("wcw...", "wcw...", "wcw..."));
    }

    @Test
    void twoRowsOfOneAndOneOfAnotherGoOn() {
        assertArrayEquals(new String[] {"wwww", "wwww", "cccc", "wwww", "wwww", "cccc", "wwww", "wwww", "cccc"},
                guess("wwww", "wwww", "cccc", "wwww", "wwww", "cccc", "....", "....", "...."));
    }

    @Test
    void aChessboardGoesOn() {
        assertArrayEquals(new String[] {"wcwcw", "cwcwc", "wcwcw", "cwcwc", "wcwcw"},
                guess("wcwcw", "cwcwc", "wcwcw", ".....", "....."));
    }

    @Test
    void aBorderWithAMiddleFollowsTheOutline() {
        assertArrayEquals(new String[] {"wwwwwww", "wcccccw", "wcccccw", "wcccwww", "wwwww  "},
                guess("wwwwwww", "w.cc..w", "w.....w", "w...www", "wwwww  "));
    }

    @Test
    void halvesStayHalves() {
        assertArrayEquals(new String[] {"wwwwpppp", "wwwwpppp", "wwwwpppp"}, guess("ww....pp", "ww....pp", "........"));
    }

    @Test
    void oneWrongSeedIsASlipOfTheHand() {
        assertArrayEquals(new String[] {"cccpccc", "ccccccc", "ccccccc"}, guess("cccpccc", ".......", "......."));
    }

    @Test
    void aBedAcrossThePathWithAPlantOfItsOwnIsThatCrop() {
        assertArrayEquals(new String[] {"wwww bbb", "cccc bbb", "wwww bbb", "cccc bbb"},
                guess("wwww ...", "cccc .b.", "wwww ...", "cccc ..."));
    }

    @Test
    void aBedAcrossThePathWhosePlantsFitTheRowsGoesOnWithThem() {
        assertArrayEquals(new String[] {"wcwcwc wcwcwc", "wcwcwc wcwcwc", "wcwcwc wcwcwc"},
                guess("wcwcwc w.....", "wcwcwc ......", "wcwcwc ..w..."));
    }

    @Test
    void anEmptyBedAcrossThePathGoesOnWithTheRows() {
        assertArrayEquals(new String[] {"wwww www", "cccc ccc", "wwww www", "cccc ccc"},
                guess("wwww ...", "cccc ...", "wwww ...", "cccc ..."));
    }

    @Test
    void groundHoedLaterWithOtherPlantsIsABedOfItsOwn() {
        assertArrayEquals(new String[] {"ccccc", "ccccc", "ppppp", "ppppp"}, guess("ccccc", "ccccc", ",,p,,", ",,,,,"));
    }

    @Test
    void soilBesideTheFieldGoesOnWithTheRows() {
        assertArrayEquals(new String[] {"cccccc", "wwwwww", "cccccc", "wwwwww", "cccccc"},
                guess("++++++", "+wwww+", "+cccc+", "+wwww+", "++++++"));
    }

    @Test
    void soilOutsideABorderGrowsWhatTheBorderGrows() {
        assertArrayEquals(new String[] {"wwwwwww", "wwwwwww", "wwcccww", "wwcccww", "wwcccww", "wwwwwww"},
                guess("+++++++", "+wwwww+", "+wcccw+", "+wc..w+", "+w...w+", "+wwwww+"));
    }

    @Test
    void soilFartherOutGoesOnLikeTheSoilBeforeIt() {
        assertArrayEquals(new String[] {"wwwwwwcccccc", "wwwwwwcccccc", "ppppppbbbbbb", "ppppppbbbbbb"},
                guess("+++wwwccc+++", "+++wwwccc+++", "+++pppbbb+++", "+++pppbbb+++"));
        assertArrayEquals(new String[] {"SSSSSSS"}, guess("SSS++++"), "melons without a free row");
    }

    @Test
    void soilBesideTwoHalvesIsNoNewStripe() {
        assertArrayEquals(new String[] {"wwwwwcccccc", "wwwwwcccccc", "wwwwwcccccc"},
                guess("++wwwcccc++", "++wwwcccc++", "++wwwcccc++"));
        assertArrayEquals(new String[] {"wwwwccccwwwwcccc", "wwwwccccwwwwcccc"},
                guess("++wwccccwwwwcc++", "++wwccccwwwwcc++"), "bands that come back do go on");
        assertArrayEquals(new String[] {"wwccwwcc", "wwccwwcc"}, guess("wwccww++", "wwccww++"));
        assertArrayEquals(new String[] {"wcwcwc", "wcwcwc"}, guess("++wc++", "++wc++"), "single rows take turns");
    }

    @Test
    void aRowOfStemsKeepsItsFreeRow() {
        assertArrayEquals(new String[] {"SSSSS", "FFFFF", "SSSSS", "FFFFF", "SSSSS", "FFFFF"},
                guess("SSSSS", ".....", "SSSSS", ".....", ".....", "....."));
    }

    @Test
    void stemsWithoutAPatternSayNothingAboutFreePlots() {
        for (String row : guess("S....", ".....", "...S.", ".....")) assertTrue(row.indexOf('F') < 0, row);
    }

    @Test
    void theSameFieldGivesTheSameAnswerInAnyOrder() {
        FieldGuess.Field there = new FieldGuess.Field(), back = new FieldGuess.Field();
        Random random = new Random(5);
        int[] crops = new int[144];
        for (int i = 0; i < crops.length; i++) crops[i] = random.nextInt(3) == 0 ? 1 + random.nextInt(4) : 0;
        for (int i = 0; i < crops.length; i++) there.add(i / 12, i % 12, crops[i], false, false, false);
        for (int i = crops.length - 1; i >= 0; i--) back.add(i / 12, i % 12, crops[i], false, false, false);
        int[] one = FieldGuess.read(there), other = FieldGuess.read(back);
        for (int i = 0; i < one.length; i++) assertEquals(one[i], other[one.length - 1 - i]);
    }

    /** The marks reached when the rules were tried out, less a little: a change that makes the guess worse is seen here. */
    @Test
    void mostPlotsOfAnUnfinishedFieldAreGuessedRight() {
        String[] layouts = {"w", "wc", "wwcc", "wwc", "halves", "chess", "border"};
        double[] least = {1, .95, .95, .95, .9, .95, .95};
        for (int l = 0; l < layouts.length; l++) {
            double right = 0;
            int fields = 200;
            for (int i = 0; i < fields; i++) {
                Random random = new Random(new SplittableRandom(l * 1000L + i).nextLong());
                int width = 7 + random.nextInt(6), depth = 7 + random.nextInt(6);
                boolean turned = random.nextBoolean();
                FieldGuess.Field field = new FieldGuess.Field();
                List<Integer> meant = new ArrayList<>(), asked = new ArrayList<>();
                for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
                    int crop = meant(layouts[l], turned ? x : z, turned ? z : x, turned ? width : depth, turned ? depth : width);
                    boolean seen = random.nextInt(3) == 0;
                    field.add(x, z, seen ? crop : 0, false, false, false);
                    meant.add(crop);
                    asked.add(seen ? 0 : 1);
                }
                int[] answer = FieldGuess.read(field);
                int all = 0, hit = 0;
                for (int s = 0; s < answer.length; s++) if (asked.get(s) == 1) {
                    all++;
                    if (answer[s] == meant.get(s)) hit++;
                }
                right += (double) hit / all;
            }
            assertTrue(right / fields >= least[l], layouts[l] + ": " + right / fields);
        }
    }

    private static int meant(String layout, int row, int along, int rows, int length) {
        return switch (layout) {
            case "halves" -> row < rows / 2 ? 4 : 2;
            case "chess" -> (row + along) % 2 == 0 ? 4 : 2;
            case "border" -> row == 0 || along == 0 || row == rows - 1 || along == length - 1 ? 4 : 2;
            default -> layout.charAt(row % layout.length()) == 'w' ? 4 : 2;
        };
    }
}
