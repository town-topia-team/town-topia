package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What belongs on the bare plots of a field, read from what is known to belong on the others. Several ideas are tried
 * (rows either way, a chessboard, a border with a middle, one crop, the nearest plant); each is tested on the plants
 * themselves, one hidden at a time, and the one that names most of them right fills the rest. On a tie the simpler one.
 *
 * <p>Plants in a bed have the last word about that bed: only when the plan of the rest of the field foretells them is
 * that plan carried on there. A single seed between two of another crop is a slip of the hand.
 *
 * <p>The rules were tried out in {@code tools/field-sim} ({@code PlayerPlan}). Crops are numbers, given in the order of
 * their ids so that equal cases always fall the same way. Game-independent, for plain JUnit tests.
 */
final class FieldGuess {
    /** The answer for a plot that must stay bare: the fruit of the melon or pumpkin row beside it grows there. */
    static final int FRUIT = -1;

    /** Plants hidden at most, to test one idea. */
    private static final int TESTS = 32;
    /** Beds held against the plan of the rest of the field at most; more of them go by their own plants alone. */
    private static final int COMPARED_BEDS = 24;
    /** So long is a strip of soil between stem rows at least, or it is only a spot between two of them. */
    private static final int STRIP = 3;
    /** A stem row broken by a channel or a pond up to this wide is still one row. */
    private static final int WIDEST_BREAK = 2;
    /** Side by side up to here it is a field; a wider box around the plots is never looked at. */
    private static final int LARGEST_BOX = 1 << 20;

    /** The ground asked about. One spot per column: x and z are all that counts. */
    static final class Field {
        private int[] x = new int[64], z = new int[64], crop = new int[64];
        private byte[] kind = new byte[64];
        private int size;

        /**
         * @param crop   what is known to belong here, from 1; {@link #FRUIT} for the place of a grown fruit; 0: not known
         * @param later  hoed after the rest of the field was planted: a bed of its own
         * @param beside soil that is no plot (yet): it gets an answer, but says nothing about the shape of the field
         * @param stem   the crop needs a free place beside it for its fruit
         */
        void add(int x, int z, int crop, boolean later, boolean beside, boolean stem) {
            if (size == this.x.length) {
                this.x = Arrays.copyOf(this.x, 2 * size);
                this.z = Arrays.copyOf(this.z, 2 * size);
                this.crop = Arrays.copyOf(this.crop, 2 * size);
                kind = Arrays.copyOf(kind, 2 * size);
            }
            this.x[size] = x;
            this.z[size] = z;
            this.crop[size] = crop;
            kind[size++] = (byte) ((later ? LATER : 0) | (beside && crop == 0 ? BESIDE : 0) | (stem ? STEM : 0));
        }

        int size() {
            return size;
        }
    }

    private static final int LATER = 1, BESIDE = 2, STEM = 4;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] ACROSS = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};

    private enum Idea {
        ROWS(.02), COLUMNS(.02), ROWS_OVER_GAPS(.022), COLUMNS_OVER_GAPS(.022), CHESS(.05), BORDER(.08), NEAR(.03), ONE(.035);

        /** What an idea has to be better by than one that costs nothing: the simpler one wins. */
        final double cost;

        Idea(double cost) {
            this.cost = cost;
        }
    }

    // Spots, sorted by x and z.
    private final int size, minX, minZ, width, depth;
    private final int[] x, z, given;
    private final byte[] kind;
    /** Spot + 1 on each column of the box. */
    private final int[] cells;
    /** Crop numbers run up to here; the last one stands for a fruit's place. */
    private final int crops;
    /** Which bed each spot lies in, or beside; -1 for none. */
    private final int[] bedOf;
    private int compared;

    private FieldGuess(Field field, int[] order, int minX, int minZ, int width, int depth) {
        size = field.size;
        this.minX = minX;
        this.minZ = minZ;
        this.width = width;
        this.depth = depth;
        x = new int[size];
        z = new int[size];
        given = new int[size];
        kind = new byte[size];
        cells = new int[width * depth];
        bedOf = new int[size];
        int most = 0;
        for (int crop : field.crop) most = Math.max(most, crop);
        crops = most + 2;
        for (int spot = 0; spot < size; spot++) {
            int from = order[spot];
            x[spot] = field.x[from];
            z[spot] = field.z[from];
            given[spot] = field.crop[from] == FRUIT ? crops - 1 : field.crop[from];
            kind[spot] = field.kind[from];
            cells[(x[spot] - minX) * depth + z[spot] - minZ] = spot + 1;
        }
    }

    /**
     * @return for each spot, in the order they were added, the crop that belongs there: the one it was given, else the
     *         guess; {@link #FRUIT} to keep it bare for a fruit; 0 when nothing says anything
     */
    static int[] read(Field field) {
        int[] order = new int[field.size], answer = new int[field.size];
        FieldGuess guess = of(field, order);
        if (guess == null) return answer;
        int[] found = null;
        if (guess.openStrips()) {
            found = guess.read(true);
            // Strips of grass count only in a field that is all one pattern with them.
            if (found == null) guess = of(field, order);
        }
        if (found == null) found = guess.stemRows();
        if (found == null) {
            found = guess.read(false);
            guess.keepStemsApart(found);
        }
        guess.keepRowsWhole(found);
        for (int i = 0; i < order.length; i++) answer[order[i]] = found[i];
        return answer;
    }

    /**
     * @return for each spot, in the order they were added, whether it is a bare plot the player seems to come back for:
     *         every second row of its bed is planted and the rest bare, or all of its border and nothing inside
     */
    static boolean[] unfinished(Field field) {
        int[] order = new int[field.size];
        boolean[] answer = new boolean[field.size];
        FieldGuess guess = of(field, order);
        if (guess == null) return answer;
        for (int[] bed : guess.beds()) {
            if (!guess.unfinished(bed)) continue;
            for (int spot : bed) answer[order[spot]] = guess.given[spot] == 0;
        }
        return answer;
    }

    /** Null for a field nothing is known of. {@code order} gets the place each spot was added at. */
    @Nullable
    private static FieldGuess of(Field field, int[] order) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean any = false;
        long[] sorted = new long[field.size];
        for (int i = 0; i < field.size; i++) {
            minX = Math.min(minX, field.x[i]);
            maxX = Math.max(maxX, field.x[i]);
            minZ = Math.min(minZ, field.z[i]);
            maxZ = Math.max(maxZ, field.z[i]);
            any |= field.crop[i] > 0;
        }
        if (!any || (maxX - minX + 1L) * (maxZ - minZ + 1L) > LARGEST_BOX) return null;
        int depth = maxZ - minZ + 1;
        for (int i = 0; i < field.size; i++) sorted[i] = ((field.x[i] - minX) * (long) depth + field.z[i] - minZ) << 32 | i;
        Arrays.sort(sorted);
        for (int i = 0; i < order.length; i++) order[i] = (int) sorted[i];
        return new FieldGuess(field, order, minX, minZ, maxX - minX + 1, depth);
    }

    private boolean unfinished(int[] bed) {
        Scope scope = new Scope(bed);
        boolean[] edge = scope.edge();
        int planted = 0, onEdge = 0;
        for (int spot : bed) {
            if (given[spot] == 0) continue;
            if ((kind[spot] & STEM) != 0 || given[spot] == crops - 1) return false; // the free rows are for the fruit
            planted++;
            if (edge[spot]) onEdge++;
        }
        if (planted == 0 || planted == bed.length) return false;
        return planted == onEdge && onEdge == scope.edgeSize && onEdge >= 8
                || everySecond(scope.rows, bed) || everySecond(scope.columns, bed);
    }

    /** Full and bare lines take turns, with two full ones at least. */
    private boolean everySecond(Scope.Lines lines, int[] bed) {
        if (lines.count < 3) return false;
        int[] all = new int[lines.count], planted = new int[lines.count];
        for (int spot : bed) {
            int line = lines.place[lines.of[spot] - lines.low];
            all[line]++;
            if (given[spot] != 0) planted[line]++;
        }
        int full = 0;
        for (int line = 0; line < all.length; line++) {
            if (planted[line] != 0 && planted[line] != all[line]) return false;
            if (line > 0 && planted[line] == 0 == (planted[line - 1] == 0)) return false;
            if (planted[line] != 0) full++;
        }
        return full >= 2;
    }

    /** @param whole null unless one pattern with free rows covers everything */
    @Nullable
    private int[] read(boolean whole) {
        List<int[]> beds = beds();
        int[] fruit = withFreeSides();
        boolean[] pattern = new boolean[size];
        int[] answer = null;
        if (fruit != null) {
            // Only a pattern that comes back can say "this row stays free"; else the stems look for their own places.
            answer = fill(fruit, beds, pattern);
            boolean all = true;
            for (int spot = 0; spot < size; spot++) all &= pattern[spot] || given[spot] != 0;
            if (all) return named(answer);
        }
        if (whole) return null;
        int[] plain = given.clone();
        for (int spot = 0; spot < size; spot++) if (plain[spot] == crops - 1) plain[spot] = 0;
        int[] without = fill(plain, beds, new boolean[size]);
        if (answer != null) for (int spot = 0; spot < size; spot++) if (pattern[spot]) without[spot] = answer[spot];
        for (int spot = 0; spot < size; spot++) if (given[spot] == crops - 1) without[spot] = given[spot];
        return named(without);
    }

    private int[] named(int[] answer) {
        for (int spot = 0; spot < size; spot++) if (answer[spot] == crops - 1) answer[spot] = FRUIT;
        return answer;
    }

    private int at(int atX, int atZ) {
        int column = atX - minX, row = atZ - minZ;
        return column < 0 || row < 0 || column >= width || row >= depth ? -1 : cells[column * depth + row] - 1;
    }

    /** Plots that touch, corners too; ground hoed later apart from the rest. */
    private List<int[]> beds() {
        List<int[]> beds = new ArrayList<>();
        Arrays.fill(bedOf, -1);
        int[] queue = new int[size];
        for (int first = 0; first < size; first++) {
            if (bedOf[first] >= 0 || (kind[first] & BESIDE) != 0) continue;
            int from = 0, to = 0;
            queue[to++] = first;
            bedOf[first] = beds.size();
            while (from < to) {
                int spot = queue[from++];
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    int next = at(x[spot] + dx, z[spot] + dz);
                    if (next < 0 || bedOf[next] >= 0 || ((kind[next] ^ kind[first]) & (LATER | BESIDE)) != 0) continue;
                    bedOf[next] = beds.size();
                    queue[to++] = next;
                }
            }
            int[] bed = Arrays.copyOf(queue, to);
            Arrays.sort(bed);
            beds.add(bed);
        }
        int to = 0;
        for (int spot = 0; spot < size; spot++) {
            if ((kind[spot] & BESIDE) == 0) continue;
            for (int[] side : SIDES) {
                int next = at(x[spot] + side[0], z[spot] + side[1]);
                if (next >= 0 && (kind[next] & BESIDE) == 0 && bedOf[spot] < 0) bedOf[spot] = bedOf[next];
            }
            if (bedOf[spot] >= 0) queue[to++] = spot;
        }
        // Soil farther out goes on like the soil before it.
        for (int from = 0; from < to; from++) {
            for (int[] side : SIDES) {
                int next = at(x[queue[from]] + side[0], z[queue[from]] + side[1]);
                if (next < 0 || bedOf[next] >= 0) continue;
                bedOf[next] = bedOf[queue[from]];
                queue[to++] = next;
            }
        }
        return beds;
    }

    /**
     * A strip of soil one wide with stems along it and plants across is kept free on purpose, hoed or not: it counts as
     * ground of the field from here on. So does the soil on the far side of two stem rows that share a strip, or melon
     * row, strip, pumpkin row would go on with a melon row right against the pumpkins. Fields without stems never change.
     *
     * @return whether there is such a strip
     */
    private boolean openStrips() {
        int stems = 0;
        for (int spot = 0; spot < size; spot++) if (isStem(spot)) stems++;
        if (stems < 2 * STRIP) return false;
        boolean[] best = null;
        int most = 0;
        boolean tie = false;
        for (int way = 0; way < SIDES.length; way += 2) {
            boolean[] strip = new boolean[size];
            int along = 0, length = 0;
            for (int spot = 0; spot < size; spot++) {
                if ((kind[spot] & BESIDE) == 0) continue;
                int one = next(spot, way), other = next(spot, way + 1);
                if (one < 0 || other < 0 || given[one] == 0 || given[other] == 0) continue;
                int touching = (isStem(one) ? 1 : 0) + (isStem(other) ? 1 : 0);
                if (touching == 0) continue;
                strip[spot] = true;
                along += touching;
                length++;
            }
            if (length < STRIP || along < .6 * stems) continue;
            boolean[] ground = strip.clone();
            for (int spot = 0; spot < size; spot++) {
                if (!isStem(spot)) continue;
                for (int side = way; side < way + 2; side++) {
                    int between = next(spot, side), outside = next(spot, side ^ 1);
                    if (between < 0 || !strip[between] || outside < 0 || (kind[outside] & BESIDE) == 0) continue;
                    if (isStem(next(between, side))) ground[outside] = true;
                }
            }
            tie = along == most;
            if (along > most) {
                most = along;
                best = ground;
            }
        }
        if (best == null || tie) return false;
        for (int spot = 0; spot < size; spot++) if (best[spot]) kind[spot] &= ~BESIDE;
        return true;
    }

    /**
     * Rows of stems and nothing else: the stems added beside a row stood against it, and it has to go on as free row, stem
     * row, free row. The farmers' own rows count as well once they are harvested.
     *
     * @return the answer for each spot, or null when the field is anything else
     */
    @Nullable
    private int[] stemRows() {
        for (int spot = 0; spot < size; spot++) if (given[spot] != 0 && given[spot] != crops - 1 && !isStem(spot)) return null;
        int[] answer = stemRows(z, x, freeLines(z, depth, minZ, 0), width, minZ, minX);
        return answer != null ? answer : stemRows(x, z, freeLines(x, width, minX, 2), depth, minX, minZ);
    }

    @Nullable
    private int[] stemRows(int[] row, int[] along, @Nullable boolean[] free, int length, int firstRow, int start) {
        if (free == null) return null;
        int[] crop = new int[length], answer = given.clone();
        for (int spot = 0; spot < size; spot++) {
            if (!isStem(spot)) continue;
            int place = along[spot] - start;
            if (crop[place] != 0 && crop[place] != given[spot]) return null;
            crop[place] = given[spot];
        }
        for (int spot = 0; spot < size; spot++) {
            if (answer[spot] == 0) answer[spot] = free[row[spot] - firstRow] ? crops - 1 : nearest(crop, along[spot] - start);
        }
        return named(answer);
    }

    /** With other crops in the field there is no one pattern to go on with, but no stem stands against a row of stems. */
    private void keepStemsApart(int[] answer) {
        int[] row = z;
        int firstRow = minZ, along = 0;
        boolean[] free = freeLines(z, depth, minZ, 0);
        if (free == null) {
            row = x;
            firstRow = minX;
            along = 2;
            free = freeLines(x, width, minX, 2);
        }
        if (free == null) return;
        boolean[] isStem = new boolean[crops], stands = new boolean[size];
        for (int spot = 0; spot < size; spot++) if (isStem(spot)) isStem[given[spot]] = true;
        for (int spot = 0; spot < size; spot++) stands[spot] = answer[spot] > 0 && isStem[answer[spot]];
        for (int spot = 0; spot < size; spot++) {
            if (given[spot] != 0 || !stands[spot] || !free[row[spot] - firstRow]) continue;
            for (int side = 2 - along; side < 4 - along; side++) {
                int beside = next(spot, side);
                if (beside >= 0 ? stands[beside] : besideStem(spot, along, side) || besideStem(spot, along + 1, side)) answer[spot] = FRUIT;
            }
        }
    }

    /**
     * Free row, stem row, free row, counted from the rows of stems there are; between two of them as many as fit with a free
     * row on both sides.
     *
     * @param side the side the next stem of a row stands on
     * @return null when the stems stand in no rows, or two of their rows touch: that is how the player wants them
     */
    @Nullable
    private boolean[] freeLines(int[] row, int rows, int firstRow, int side) {
        int[] stems = new int[rows], pairs = new int[rows];
        boolean isRow = false;
        for (int spot = 0; spot < size; spot++) {
            if (!isStem(spot)) continue;
            int line = row[spot] - firstRow, next = next(spot, side);
            stems[line]++;
            if (isStem(next)) pairs[line]++;
            isRow |= isStem(next) && isStem(next(next, side));
        }
        for (int line = 0; line < rows; line++) {
            isRow |= stems[line] > 2 && 2 * pairs[line] >= stems[line]; // broken by water
            if (line > 0 && stems[line] > 0 && stems[line - 1] > 0) return null;
        }
        if (!isRow) return null;
        boolean[] free = new boolean[rows];
        int before = -1;
        for (int line = 0; line < rows; line++) {
            if (stems[line] == 0) continue;
            for (int between = line - 1; between > before; between--) {
                free[between] = before < 0 ? (line - between) % 2 != 0 : (between - before) % 2 != 0 || line - between < 2;
            }
            before = line;
        }
        for (int line = before + 1; line < rows; line++) free[line] = (line - before) % 2 != 0;
        return free;
    }

    private static int nearest(int[] crop, int place) {
        for (int off = 0; ; off++) {
            if (place - off >= 0 && crop[place - off] != 0) return crop[place - off];
            if (place + off < crop.length && crop[place + off] != 0) return crop[place + off];
        }
    }

    /**
     * A free row is free from end to end: also where the stem row beside it is broken by water. A stem planted there had
     * its fruit on its neighbour's place, and that one took a plot of wheat.
     */
    private void keepRowsWhole(int[] answer) {
        boolean[] gap = new boolean[size];
        for (int side = 0; side < SIDES.length; side++) {
            int along = side < 2 ? 2 : 0;
            for (int spot = 0; spot < size; spot++) {
                if (given[spot] == 0 && next(spot, side) < 0 && besideStem(spot, along, side) && besideStem(spot, along + 1, side)) gap[spot] = true;
            }
        }
        for (int spot = 0; spot < size; spot++) if (gap[spot]) answer[spot] = FRUIT;
    }

    /** Whether the row goes on that way with a bare spot along a stem, over no more than one other bare spot at a break. */
    private boolean besideStem(int spot, int along, int side) {
        for (int step = 1; step <= WIDEST_BREAK; step++) {
            spot = next(spot, along);
            if (spot < 0 || given[spot] != 0 && given[spot] != crops - 1) return false;
            int beside = next(spot, side);
            if (beside >= 0) return isStem(beside);
        }
        return false;
    }

    private boolean isStem(int spot) {
        return spot >= 0 && (kind[spot] & STEM) != 0 && given[spot] != 0;
    }

    /** The spot beside this one, -1 for none. */
    private int next(int spot, int side) {
        return at(x[spot] + SIDES[side][0], z[spot] + SIDES[side][1]);
    }

    /** The side most stems keep free is a clue as well: stem row, free row, stem row goes on. Null without any. */
    @Nullable
    private int[] withFreeSides() {
        int[] free = new int[SIDES.length];
        int stems = 0, most = 0;
        boolean grown = false;
        for (int spot = 0; spot < size; spot++) {
            grown |= given[spot] == crops - 1;
            if ((kind[spot] & STEM) == 0 || given[spot] == 0) continue;
            stems++;
            for (int side = 0; side < free.length; side++) if (isFree(spot, side)) most = Math.max(most, ++free[side]);
        }
        if (stems == 0 || most == 0 && !grown) return null;
        int[] clues = given.clone();
        for (int side = 0; side < free.length; side++) {
            if (free[side] == 0 || free[side] != most && free[side] < .9 * stems) continue;
            for (int spot = 0; spot < size; spot++) {
                if ((kind[spot] & STEM) != 0 && given[spot] != 0 && isFree(spot, side)) {
                    clues[at(x[spot] + SIDES[side][0], z[spot] + SIDES[side][1])] = crops - 1;
                }
            }
        }
        return clues;
    }

    private boolean isFree(int stem, int side) {
        int next = at(x[stem] + SIDES[side][0], z[stem] + SIDES[side][1]);
        return next >= 0 && (kind[next] & BESIDE) == 0 && given[next] == 0;
    }

    /** @param pattern gets true for each spot whose answer comes from a pattern that comes back */
    private int[] fill(int[] clues, List<int[]> beds, boolean[] pattern) {
        int[] answer = clues.clone();
        int[] plots = new int[size];
        int count = 0;
        for (int spot = 0; spot < size; spot++) if ((kind[spot] & BESIDE) == 0) plots[count++] = spot;
        Scope field = new Scope(Arrays.copyOf(plots, count));
        Look seen = new Look(field, clues);
        if (seen.plants.length == 0) return answer;
        Choice whole = choose(seen);
        Choice[] plans = new Choice[beds.size()];
        for (int spot = 0; spot < size; spot++) {
            if (given[spot] != 0) continue;
            int bed = bedOf[spot];
            if (bed >= 0 && plans[bed] == null) plans[bed] = planFor(beds.get(bed), beds.size(), field, seen, whole);
            Choice plan = bed >= 0 ? plans[bed] : whole;
            pattern[spot] = plan.comesBack();
            if (answer[spot] != 0) continue;
            // Soil apart from every plot: only a pattern reaches that far.
            if (bedOf[spot] < 0 && (!plan.comesBack() || plan.idea == Idea.BORDER)) continue;
            int crop = plan.rule.at(spot);
            answer[spot] = crop > 0 ? crop : seen.near(spot);
        }
        return answer;
    }

    /** The plan for the bare plots of one bed, and for the soil beside it. */
    private Choice planFor(int[] bed, int beds, Scope field, Look seen, Choice whole) {
        int[] own = new int[size], rest = seen.crop.clone();
        int[] bare = new int[bed.length];
        int empty = 0, owns = 0;
        for (int spot : bed) {
            if (seen.crop[spot] == 0) bare[empty++] = spot;
            else {
                own[spot] = seen.crop[spot];
                rest[spot] = 0;
                owns++;
            }
        }
        if (owns == seen.plants.length) return whole;
        if (owns == 0) {
            if (beds == 1 || whole.idea != Idea.NEAR) return whole;
            // No pattern to carry over: one crop for this bed, never a mix.
            int[] counts = new int[crops];
            for (int i = 0; i < empty; i++) counts[whole.rule.at(bare[i])]++;
            int most = most(counts, 0);
            return new Choice(Idea.ONE, spot -> most, 1, false);
        }
        Look here = new Look(new Scope(bed), own);
        if (++compared > COMPARED_BEDS) return choose(here);
        Look others = new Look(field, rest);
        Choice fromOthers = choose(others);
        int foretold = 0;
        boolean fits = whole.comesBack() && others.plants.length >= 10 && others.kinds() > 1;
        for (int spot : here.plants) {
            if (fromOthers.rule.at(spot) == own[spot]) foretold++;
            fits &= whole.rule.at(spot) == own[spot];
        }
        if (foretold >= .8 * owns || fits) return whole; // the plants here fit the plan of the rest: carry it on
        Choice alone = choose(here);
        if (whole.idea == Idea.NEAR || whole.idea == Idea.ONE || owns < 2 || whole.score <= .8) return alone;
        return test(whole.idea, seen, here.plants) > test(alone.idea, here, here.plants) + .01 ? whole : alone;
    }

    /** What an idea says about a spot: a crop, or 0 for nothing. */
    private interface Rule {
        int at(int spot);
    }

    /** @param copies rows that only copy the nearest known row: nothing comes back in them */
    private record Choice(Idea idea, Rule rule, double score, boolean copies) {
        boolean comesBack() {
            return !copies && idea != Idea.NEAR && idea != Idea.ONE;
        }
    }

    private record Ruling(Rule rule, boolean copies) {}

    private Choice choose(Look all) {
        Look look = all.borderWithBareMiddle() ? all : all.withoutSlips();
        if (look.kinds() == 1) {
            int only = most(look.counts, 0);
            return new Choice(Idea.ONE, spot -> only, 1, false);
        }
        Choice best = null, near = null;
        double rows = -1, columns = -1;
        for (Idea idea : Idea.values()) {
            Ruling ruling = look.ruling(idea);
            if (ruling == null) continue;
            double cost = ruling.copies ? .025 : idea == Idea.BORDER && look.borderDone() ? .02 : idea.cost;
            Choice choice = new Choice(idea, ruling.rule, test(idea, look, look.plants) - cost, ruling.copies);
            if (ruling.copies && idea == Idea.ROWS) rows = choice.score;
            if (ruling.copies && idea == Idea.COLUMNS) columns = choice.score;
            if (idea == Idea.NEAR) near = choice;
            if (best == null || choice.score > best.score + 1e-9) best = choice;
        }
        // Rows this way and rows that way fit equally well and neither comes back: nothing says "rows".
        return best.copies && rows == columns ? near : best;
    }

    /** How many of these plants the idea names right when each is hidden in turn, spread so that no row is skipped. */
    private double test(Idea idea, Look look, int[] plants) {
        int[] some = plants;
        if (plants.length > TESTS) {
            long[] spread = new long[plants.length];
            for (int i = 0; i < spread.length; i++) {
                spread[i] = (long) Integer.reverse((x[plants[i]] * 7919 + z[plants[i]]) * 0x9E3779B1) << 32 | i;
            }
            Arrays.sort(spread);
            some = new int[TESTS];
            for (int i = 0; i < TESTS; i++) some[i] = plants[(int) spread[i]];
        }
        double right = 0;
        for (int spot : some) {
            int crop = look.crop[spot];
            look.change(spot, crop, -1);
            Ruling ruling = look.left == 0 ? null : look.ruling(idea);
            if (ruling == null) right += .5;
            else if (ruling.rule.at(spot) == crop) right++;
            look.change(spot, crop, 1);
        }
        return right / some.length;
    }

    /** Up to 15% of the seeds may be wrong ones, from seven plants on. */
    private static double slack(int plants) {
        return plants < 7 ? 0 : .15;
    }

    /** The place of the largest of the {@code crops} numbers from {@code start}, the first one on a tie. */
    private int most(int[] counts, int start) {
        int best = 0;
        for (int crop = 1; crop < crops; crop++) if (counts[start + crop] > counts[start + best]) best = crop;
        return best;
    }

    /** Some plots as one shape. */
    private final class Scope {
        final int[] spots;
        final boolean[] in = new boolean[size];
        final Lines rows, columns;
        @Nullable private boolean[] edge;
        private int edgeSize;

        Scope(int[] spots) {
            this.spots = spots;
            for (int spot : spots) in[spot] = true;
            rows = new Lines(z, minZ, depth);
            columns = new Lines(x, minX, width);
        }

        /** The lines of one direction that hold a plot. */
        final class Lines {
            final int[] of;
            final int low, count;
            int first = Integer.MAX_VALUE, last = -1;
            /** The how-manieth line with a plot in it, by its distance from the low end; -1 for one without. */
            final int[] place;

            Lines(int[] of, int low, int length) {
                this.of = of;
                this.low = low;
                place = new int[length];
                for (int spot : spots) place[of[spot] - low] = 1;
                int next = 0;
                for (int line = 0; line < length; line++) {
                    if (place[line] == 0) {
                        place[line] = -1;
                        continue;
                    }
                    first = Math.min(first, line);
                    last = line;
                    place[line] = next++;
                }
                count = next;
            }
        }

        private boolean has(int atX, int atZ) {
            int spot = at(atX, atZ);
            return spot >= 0 && in[spot];
        }

        /** Plots that touch the outside, corners too. A pond in the middle is not outside, nor a channel one block wide. */
        boolean[] edge() {
            if (edge != null) return edge;
            int wide = width + 2, deep = depth + 2;
            boolean[] outside = new boolean[wide * deep];
            ArrayDeque<Integer> next = new ArrayDeque<>();
            outside[0] = true;
            next.add(0);
            while (!next.isEmpty()) {
                int cell = next.poll();
                for (int[] side : SIDES) {
                    int column = cell / deep + side[0], row = cell % deep + side[1];
                    if (column < 0 || row < 0 || column >= wide || row >= deep || outside[column * deep + row]) continue;
                    int atX = minX - 1 + column, atZ = minZ - 1 + row;
                    if (has(atX, atZ) || has(atX - 1, atZ) && has(atX + 1, atZ) || has(atX, atZ - 1) && has(atX, atZ + 1)) continue;
                    outside[column * deep + row] = true;
                    next.add(column * deep + row);
                }
            }
            edge = new boolean[size];
            for (int spot : spots) {
                int column = x[spot] - minX + 1, row = z[spot] - minZ + 1;
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    if (outside[(column + dx) * deep + row + dz]) edge[spot] = true;
                }
                if (edge[spot]) edgeSize++;
            }
            return edge;
        }
    }

    /** A shape and the plants in it that count. */
    private final class Look {
        final Scope scope;
        /** The crop on each spot, 0 for none; one is taken out while it is the hidden one. */
        final int[] crop;
        final int[] plants;
        final int[] counts = new int[crops];
        private final int[] inRow = new int[depth * crops], inColumn = new int[width * crops];
        int left;

        Look(Scope scope, int[] clues) {
            this.scope = scope;
            crop = new int[size];
            int[] found = new int[scope.spots.length];
            int count = 0;
            for (int spot : scope.spots) if (clues[spot] != 0) {
                found[count++] = spot;
                change(spot, clues[spot], 1);
            }
            plants = Arrays.copyOf(found, count);
        }

        /** Puts a plant in (1) or takes it out (-1). */
        void change(int spot, int of, int by) {
            crop[spot] = by > 0 ? of : 0;
            counts[of] += by;
            inRow[(z[spot] - minZ) * crops + of] += by;
            inColumn[(x[spot] - minX) * crops + of] += by;
            left += by;
        }

        int kinds() {
            int kinds = 0;
            for (int count : counts) if (count > 0) kinds++;
            return kinds;
        }

        /** Without the single seeds (up to one in ten) that lie between two plants of the main crop. */
        Look withoutSlips() {
            if (left < 6 || kinds() == 1) return this;
            int main = counts[most(counts, 0)];
            int[] kept = null;
            for (int spot : plants) {
                int mine = counts[crop[spot]];
                if (mine > Math.max(1, left / 10) || main < 5 * mine) continue;
                for (int[] way : ACROSS) {
                    int one = first(spot, way[0], way[1]);
                    if (one == 0 || one == crop[spot] || counts[one] != main || one != first(spot, -way[0], -way[1])) continue;
                    if (kept == null) kept = crop.clone();
                    kept[spot] = 0;
                    break;
                }
            }
            return kept == null ? this : new Look(scope, kept);
        }

        private int first(int spot, int dx, int dz) {
            for (int step = 1; step <= 2; step++) {
                int next = at(x[spot] + dx * step, z[spot] + dz * step);
                if (next >= 0 && crop[next] != 0) return crop[next];
            }
            return 0;
        }

        /** The outer row is planted nearly all round: the edge is meant, and a plant or two inside is enough. */
        boolean borderDone() {
            boolean[] edge = scope.edge();
            int planted = 0;
            for (int spot : plants) if (edge[spot]) planted++;
            return scope.edgeSize >= 8 && planted >= .8 * scope.edgeSize;
        }

        /** A finished border round a mostly bare middle: the few plants inside are meant, they are no slips. */
        boolean borderWithBareMiddle() {
            if (!borderDone()) return false;
            int inside = 0;
            for (int spot : plants) if (!scope.edge()[spot]) inside++;
            return 2 * inside < scope.spots.length - scope.edgeSize;
        }

        @Nullable
        Ruling ruling(Idea idea) {
            return switch (idea) {
                case ROWS -> lines(scope.rows, inRow, false);
                case COLUMNS -> lines(scope.columns, inColumn, false);
                case ROWS_OVER_GAPS -> lines(scope.rows, inRow, true);
                case COLUMNS_OVER_GAPS -> lines(scope.columns, inColumn, true);
                case CHESS -> chess();
                case BORDER -> border();
                case ONE -> {
                    int main = most(counts, 0);
                    yield counts[main] < .75 * left ? null : new Ruling(spot -> main, false);
                }
                case NEAR -> new Ruling(this::near, false);
            };
        }

        @Nullable
        private Ruling chess() {
            int[] here = new int[crops], there = new int[crops];
            for (int spot : plants) if (crop[spot] != 0) (even(spot) ? here : there)[crop[spot]]++;
            int one = most(here, 0), other = most(there, 0);
            return !two(here[one], one, there[other], other) ? null : new Ruling(spot -> even(spot) ? one : other, false);
        }

        private boolean even(int spot) {
            return Math.floorMod(x[spot] + z[spot], 2) == 0;
        }

        @Nullable
        private Ruling border() {
            boolean[] edge = scope.edge();
            int[] outer = new int[crops], inner = new int[crops];
            for (int spot : plants) if (crop[spot] != 0) (edge[spot] ? outer : inner)[crop[spot]]++;
            int one = most(outer, 0), other = most(inner, 0);
            return !two(outer[one], one, inner[other], other) ? null
                    : new Ruling(spot -> !scope.in[spot] ? 0 : edge[spot] ? one : other, false);
        }

        /** Two crops, each on a side of its own, but for a few wrong seeds. */
        private boolean two(int ones, int one, int others, int other) {
            return ones > 0 && others > 0 && one != other && left >= 3 && left - ones - others <= slack(left) * left;
        }

        /** The nearest plant; of several nearly as near, the crop with most of them, the nearer the more. */
        int near(int spot) {
            double best = Double.MAX_VALUE;
            double[] weight = new double[crops];
            if (plants.length < 60) {
                for (int plant : plants) if (crop[plant] != 0) best = Math.min(best, distance(spot, plant));
                for (int plant : plants) if (crop[plant] != 0) weigh(weight, crop[plant], distance(spot, plant), best);
            } else {
                int far = Math.max(width, depth);
                List<Integer> hits = new ArrayList<>();
                for (int ring = 0; ring <= far && ring <= best + 1.01; ring++) {
                    for (int dx = -ring; dx <= ring; dx++) {
                        for (int dz = -ring; dz <= ring; dz += Math.abs(dx) == ring || ring == 0 ? 1 : 2 * ring) {
                            int plant = at(x[spot] + dx, z[spot] + dz);
                            if (plant < 0 || crop[plant] == 0) continue;
                            best = Math.min(best, distance(spot, plant));
                            hits.add(plant);
                        }
                    }
                }
                for (int plant : hits) weigh(weight, crop[plant], distance(spot, plant), best);
            }
            int heaviest = 0;
            for (int one = 1; one < crops; one++) if (weight[one] > weight[heaviest] + 1e-9) heaviest = one;
            return heaviest;
        }

        private void weigh(double[] weight, int of, double distance, double best) {
            if (distance <= best + 1.01) weight[of] += 1 / (.2 + distance * distance);
        }

        private double distance(int spot, int plant) {
            return Math.hypot(x[spot] - x[plant], z[spot] - z[plant]);
        }

        /** Every line of one direction holds one crop. {@code gaps}: lines without a plot, such as a channel, count as lines. */
        @Nullable
        private Ruling lines(Scope.Lines lines, int[] inLine, boolean gaps) {
            int span = lines.last - lines.first + 1, count = gaps ? span : lines.count, fitting = 0;
            if (gaps && span == lines.count) return null;
            int[] known = new int[count], weight = new int[count];
            boolean any = false;
            for (int line = lines.first; line <= lines.last; line++) {
                int place = gaps ? line - lines.first : lines.place[line];
                if (place < 0) continue;
                int top = most(inLine, line * crops), plants = inLine[line * crops + top];
                if (plants == 0) continue;
                fitting += plants;
                boolean alone = true;
                for (int other = top + 1; other < crops; other++) alone &= inLine[line * crops + other] < plants;
                if (!alone) continue;
                known[place] = top;
                weight[place] = plants;
                any = true;
            }
            if (!any || fitting < (1 - slack(left)) * left) return null;
            Bands bands = bands(known, weight);
            if (bands == null && gaps) return null;
            int[] copied = bands == null ? copies(known) : null;
            boolean goesOn = bands != null && bands.comeBack(count);
            return new Ruling(spot -> {
                int line = lines.of[spot] - lines.low, place;
                // Two halves are no stripes: the soil beside them goes on like the outer row.
                if (bands != null && !goesOn) line = Math.max(lines.first, Math.min(lines.last, line));
                if (line < lines.first) place = line - lines.first;
                else if (line > lines.last) place = count - 1 + line - lines.last;
                else if (gaps) place = line - lines.first;
                else if (lines.place[line] >= 0) place = lines.place[line];
                else return 0;
                return bands != null ? bands.at(place) : copied[Math.max(0, Math.min(count - 1, place))];
            }, bands == null);
        }
    }

    private static int[] copies(int[] known) {
        int[] all = known.clone();
        for (int i = 0; i < all.length; i++) {
            for (int away = 1; all[i] == 0 && away < all.length; away++) {
                if (i - away >= 0 && known[i - away] != 0) all[i] = known[i - away];
                else if (i + away < all.length && known[i + away] != 0) all[i] = known[i + away];
            }
        }
        return all;
    }

    /** Bands of {@code width} lines taking turns, the first one cut short by {@code shift}. */
    private record Bands(int[] crops, int width, int shift) {
        int at(int line) {
            return crops[Math.floorMod(Math.floorDiv(line + shift, width), crops.length)];
        }

        /** Whether a crop has a second band in a field of so many lines. Single rows of two crops always take turns. */
        boolean comeBack(int lines) {
            return width == 1 || (lines - 1 + shift) / width >= crops.length;
        }
    }

    /**
     * The bands that fit the known lines best. Their width counts only when one band is seen from side to side; two rows
     * of one crop and one of another (or any turn of up to six rows) only when all rows between the outer ones are known.
     */
    @Nullable
    private Bands bands(int[] known, int[] weight) {
        int count = known.length, total = 0, in = 0, first = -1, last = -1;
        for (int line = 0; line < count; line++) {
            total += weight[line];
            if (known[line] == 0) continue;
            in++;
            if (first < 0) first = line;
            last = line;
        }
        double allowed = slack(total) * total + 1e-9;
        int bestMiss = Integer.MAX_VALUE, bestPrice = Integer.MAX_VALUE;
        Bands best = null;
        for (int turn = 2; turn <= 6; turn++) {
            for (int width = 1; width <= (turn > 4 ? 1 : 6) && width * turn <= Math.max(count, 2) + width; width++) {
                for (int shift = 0; shift < width; shift++) {
                    int[] counts = new int[turn * crops];
                    for (int line = 0; line < count; line++) {
                        if (known[line] != 0) counts[(line + shift) / width % turn * crops + known[line]] += weight[line];
                    }
                    int[] colours = new int[turn];
                    int miss = total;
                    boolean fits = true, even = true, mixed = false;
                    for (int band = 0; band < turn && fits; band++) {
                        colours[band] = most(counts, band * crops);
                        miss -= counts[band * crops + colours[band]];
                        fits = colours[band] != 0;
                    }
                    if (!fits || miss > allowed) continue;
                    Bands bands = new Bands(colours, width, shift);
                    // A row with three plants of one crop is meant.
                    for (int line = 0; line < count && fits; line++) {
                        fits = known[line] == 0 || weight[line] <= 2 || known[line] == bands.at(line);
                    }
                    if (!fits) continue;
                    for (int band = 0; band < turn; band++) {
                        even &= colours[band] != colours[(band + 1) % turn];
                        mixed |= colours[band] != colours[0];
                    }
                    boolean plain = even && turn <= 4;
                    if (plain ? !bandSeen(known, width, shift)
                            : width > 1 || in < last - first + 1 || in < 2 * turn - 1 || !mixed) continue;
                    int price = turn * width + (plain ? 0 : 50);
                    if (miss < bestMiss || miss == bestMiss && price < bestPrice) {
                        bestMiss = miss;
                        bestPrice = price;
                        best = bands;
                    }
                }
            }
        }
        return best;
    }

    private static boolean bandSeen(int[] known, int width, int shift) {
        int count = known.length;
        for (int from = shift == 0 ? 0 : width - shift; from + width <= count; from += width) {
            int to = from + width - 1;
            if (known[from] == 0 || known[to] == 0) continue;
            boolean begins = from == 0 || known[from - 1] != 0 && known[from - 1] != known[from];
            boolean ends = to == count - 1 ? from > 0 : known[to + 1] != 0 && known[to + 1] != known[to];
            if (begins && ends) return true;
        }
        return false;
    }
}
