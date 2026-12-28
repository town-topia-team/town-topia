package com.alex.test.village.golem;

/** When a helper comes to a statue, and when in its move a hand or a hammer comes down (tools/sculptor/HelpClips). Free of Minecraft, for its test. */
final class GolemHelpTimes {

    static final int VISITS = 3;
    /** One round of a helper's move, ticks. */
    static final int ROUND = 100;
    static final int[] SMITH_HITS = {6, 10, 13, 17, 30, 34, 37, 48, 84, 90}, HUM_HITS = {5, 10, 20, 25, 30, 35, 40, 45, 50, 55};
    /** On an upgrade: the strap comes tight, the hammer lands on the board, a palm on the moss. */
    static final int[] STRAP_PULLS = {18, 40, 62}, PEG_HITS = {8, 11, 15, 32, 36, 39, 58, 78, 81, 85}, PLANT_PATS = {34, 40, 46, 80, 85, 90};
    /** The rune goes into the stone; the palms come to rest on it. */
    static final int RUNE_IN = 69, HANDS_ON = 40;

    private GolemHelpTimes() {}

    /** How far the statue has to be for the next visit: a quarter, half and three quarters of {@code whole}. */
    static boolean isTimeFor(int helps, int shaped, int whole) {
        return helps == 0 ? shaped >= whole / 4 : helps < VISITS && shaped < whole && shaped >= whole * (helps + 1) / (VISITS + 1);
    }

    static boolean isHit(int[] hits, int now) {
        return java.util.Arrays.binarySearch(hits, now) >= 0;
    }
}
