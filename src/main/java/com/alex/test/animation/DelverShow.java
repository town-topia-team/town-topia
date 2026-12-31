package com.alex.test.animation;

/**
 * The Delver at his workshop and with his finds (clips and things made by tools/delver): which version of a move comes next, how
 * long it is, and what is to be heard and seen in it when. Ticks are those of the clip at speed 1, its blend in
 * ({@link VillagerAnimationState#WORK_BLEND_TICKS}) counted in.
 * Plain numbers only, no Minecraft classes: unit tested.
 */
public final class DelverShow {

    public static final String FILE = "animations/relic_work.animation.json";
    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS;

    /** The kinds of move with more than one version, and how many. */
    public enum Kind {
        BRUSH(4), GRIND(3), POT(2), CRAFT(2), KILN_WAIT(3), FIND(3), FIND_RARE(2);

        final int versions;

        Kind(int versions) { this.versions = versions; }
    }

    /** Clip lengths, the blend not counted. */
    public static final int GRIND_TICKS = 160, GRIND_DONE_TICKS = 25, CRAFT_TICKS = 112, KILN_TICKS = 40, KILN_WAIT_TICKS = 60, FIND_TICKS = 40, FIND_RARE_TICKS = 100;
    /** From the start of the move that shows what was ground to its end; a batch shorter than the other does without it. */
    public static final int GRIND_DONE_WHOLE = BLEND + GRIND_DONE_TICKS, GRIND_SHORT = 100;

    /** What he does at the wheel, half a second each: P pushes the stone along, T turns it over, L looks at it, B blows the dust off, W wipes it. As in tools/delver/clips/Grind*. */
    private static final String[] GRIND = {"PPPTPPLLBPPPTPWW", "PPLLWWPPPTPLLBTP", "PTPPPWWPPLLBPPTP"};
    private static final int STEP = 10;

    private DelverShow() {}

    /** Whether a clip of this name is in {@link #FILE}; the brush's and the lift of a golem piece are not. */
    public static boolean isClip(String name) {
        return name.startsWith("relic_grind_") || name.startsWith("relic_pot_") || name.startsWith("relic_craft_") || name.startsWith("relic_kiln_")
                || name.startsWith("relic_find_");
    }

    /** The {@code count}-th move of a kind: all versions before any comes again, and never the same one twice running. */
    public static int variant(Kind kind, int count, int own) {
        int n = kind.versions;
        if (n == 2) return Math.floorMod(count + own, 2);
        int round = Math.floorDiv(count, n), place = Math.floorMod(count, n);
        int[] order = shuffled(n, round, own);
        // the last round ended on the one this round would begin with: those two change places
        if (place < 2 && shuffled(n, round - 1, own)[n - 1] == order[0]) place = 1 - place;
        return order[place];
    }

    private static int[] shuffled(int n, int round, int own) {
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        int h = round * 0x9E3779B1 + own * 0x85EBCA6B;
        for (int i = n - 1; i > 0; i--) {
            h ^= h >>> 15;
            h *= 0x2C1B3C6D;
            h ^= h >>> 13;
            int j = Math.floorMod(h >>> 3, i + 1), was = order[i];
            order[i] = order[j];
            order[j] = was;
        }
        return order;
    }

    public static VillagerAnimationState grind(int version) {
        return VillagerAnimationState.byId(VillagerAnimationState.RELIC_GRIND_A.getId() + version);
    }

    public static VillagerAnimationState pot(int version) {
        return VillagerAnimationState.byId(VillagerAnimationState.RELIC_POT_A.getId() + version);
    }

    public static VillagerAnimationState craft(int version) {
        return VillagerAnimationState.byId(VillagerAnimationState.RELIC_CRAFT_A.getId() + version);
    }

    /**
     * What is to be heard and seen in one tick of a move. At the wheel: the first four. At the table: something laid down, knocked,
     * or pressed home (a side onto the pot, or the whole thing together), and dust there too. At the
     * furnace: clay going in, a brick just out of the fire, and a puff of heat out of its mouth. A find: out of the ground, up into the light,
     * and away into the pack.
     */
    public enum Cue { NONE, SPARKS, SCRAPE, DUST, LAY, KNOCK, PRESS, CLAY, HOT, PUFF, PICK, SHINE, POCKET }

    /** The ticks of these at the table, by version; as in tools/delver/clips/Pot* and Craft*. */
    private static final int[][] POT_PRESS = {{20, 38, 56, 75}, {18, 37, 54, 74}}, POT_KNOCK = {{59}, {}},
            CRAFT_LAY = {{5, 10, 26}, {4, 15}}, CRAFT_KNOCK = {{34, 40, 46, 51}, {32, 36, 44}}, CRAFT_PRESS = {{59}, {65}}, CRAFT_DUST = {{68}, {75}};

    /** {@code ticks} into a move that makes a pot. */
    public static Cue potCue(int version, int ticks) {
        int at = ticks - BLEND;
        return in(POT_PRESS[version], at) ? Cue.PRESS : in(POT_KNOCK[version], at) ? Cue.KNOCK : Cue.NONE;
    }

    /** {@code ticks} into a move that makes a ladder, a flower pot or brick blocks. */
    public static Cue craftCue(int version, int ticks) {
        int at = ticks - BLEND;
        return in(CRAFT_PRESS[version], at) ? Cue.PRESS : in(CRAFT_KNOCK[version], at) ? Cue.KNOCK
                : in(CRAFT_LAY[version], at) ? Cue.LAY : in(CRAFT_DUST[version], at) ? Cue.DUST : Cue.NONE;
    }

    // Bricks: a batch takes as long as there is clay, so its moves are as many as fit best, and all of them a little quicker or slower.

    /** How many moves a batch of so many ticks is: the clay in, waiting (none, or more than once), a brick out; the shortest is only the first. */
    public static int kilnMoves(int ticks) {
        int best = 1;
        for (int moves = 2; moves <= 12; moves++) if (off(moves, ticks) < off(best, ticks)) best = moves;
        return best;
    }

    private static double off(int moves, int ticks) { return Math.abs(Math.log(kilnWhole(moves) / (double) ticks)); }

    /** Those moves' own length, each with its blend. */
    private static int kilnWhole(int moves) {
        return moves <= 1 ? BLEND + KILN_TICKS : 2 * (BLEND + KILN_TICKS) + (moves - 2) * (BLEND + KILN_WAIT_TICKS);
    }

    /** The speed they are played at, to end with the batch. */
    public static float kilnSpeed(int ticks) { return kilnWhole(kilnMoves(ticks)) / (float) ticks; }

    /** The tick of the batch its {@code move}-th move begins on, from 0. */
    public static int kilnStart(int ticks, int move) {
        int before = move <= 0 ? 0 : BLEND + KILN_TICKS + (move - 1) * (BLEND + KILN_WAIT_TICKS);
        return Math.round(before / kilnSpeed(ticks));
    }

    /** The move that is on {@code done} ticks into the batch. */
    public static int kilnMove(int ticks, int done) {
        int move = 0;
        while (move + 1 < kilnMoves(ticks) && kilnStart(ticks, move + 1) <= done) move++;
        return move;
    }

    public static VillagerAnimationState kilnWait(int version) {
        return VillagerAnimationState.byId(VillagerAnimationState.RELIC_KILN_WAIT_A.getId() + version);
    }

    /** What is to be heard and seen in a move at the furnace after {@code from} and up to {@code to} ticks into it (its own: a quick one skips some). */
    public static Cue kilnCue(VillagerAnimationState move, int from, int to) {
        for (int at = from + 1 - BLEND; at <= to - BLEND; at++) {
            Cue cue = switch (move) {
                case RELIC_KILN_IN, RELIC_KILN_IN_SIDE -> at == 12 || at == 26 ? Cue.CLAY : Cue.NONE;
                case RELIC_KILN_OUT, RELIC_KILN_OUT_SIDE -> at == 7 ? Cue.HOT : at == 24 || at == 27 ? Cue.KNOCK : Cue.NONE;
                case RELIC_KILN_WAIT_B -> at == 30 ? Cue.PUFF : Cue.NONE;
                default -> Cue.NONE;
            };
            if (cue != Cue.NONE) return cue;
        }
        return Cue.NONE;
    }

    // A find

    public static VillagerAnimationState find(boolean rare, int version) {
        return VillagerAnimationState.byId((rare ? VillagerAnimationState.RELIC_FIND_RARE_A : VillagerAnimationState.RELIC_FIND_SMALL_A).getId() + version);
    }

    /** What is to be heard and seen {@code tick} ticks into showing a find, its blend counted. */
    public static Cue findCue(VillagerAnimationState move, int tick) {
        int at = tick - BLEND;
        return switch (move) {
            case RELIC_FIND_SMALL_A, RELIC_FIND_SMALL_B, RELIC_FIND_SMALL_C -> at == 7 ? Cue.PICK : at == 33 ? Cue.POCKET
                    : at == 18 && move == VillagerAnimationState.RELIC_FIND_SMALL_B ? Cue.DUST : Cue.NONE;
            case RELIC_FIND_RARE_A -> at == 13 ? Cue.PICK : at == 29 || at == 34 || at == 39 || at == 47 ? Cue.DUST : at == 74 ? Cue.SHINE : at == 93 ? Cue.POCKET : Cue.NONE;
            case RELIC_FIND_RARE_B -> at == 7 ? Cue.PICK : at == 26 || at == 31 || at == 37 ? Cue.DUST : at == 47 ? Cue.SHINE : at == 93 ? Cue.POCKET : Cue.NONE;
            default -> Cue.NONE;
        };
    }

    private static boolean in(int[] ticks, int at) {
        for (int tick : ticks) if (tick == at) return true;
        return false;
    }

    /** {@code ticks} into a grinding move: sparks all the while the stone is pressed on, its scraping once a push, dust where he blows or wipes. */
    public static Cue grindCue(int version, int ticks) {
        int at = ticks - BLEND;
        if (at < 0 || at >= GRIND_TICKS) return Cue.NONE;
        char what = GRIND[version].charAt(at / STEP);
        int in = at % STEP;
        // coming from anything but a push or a turn the stone is only down after 4 ticks
        char before = at < STEP ? 'P' : GRIND[version].charAt(at / STEP - 1);
        int down = before == 'P' || before == 'T' ? 1 : 4;
        return switch (what) {
            case 'P' -> in < down ? Cue.NONE : in == down ? Cue.SCRAPE : in % 2 == 0 ? Cue.SPARKS : Cue.NONE;
            case 'B' -> in == 6 ? Cue.DUST : Cue.NONE;
            case 'W' -> in == 5 ? Cue.DUST : Cue.NONE;
            default -> Cue.NONE;
        };
    }
}
