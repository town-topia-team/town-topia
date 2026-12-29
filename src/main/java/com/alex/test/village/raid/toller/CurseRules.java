package com.alex.test.village.raid.toller;

/** The curse in numbers: how long, how many, who. No Minecraft in here, so it is tested. */
public final class CurseRules {

    /** So many walk in his next raid; the others wait for the one after. */
    public static final int MARCH_MOST = 10;
    /** With fewer grown villagers left at home he comes at step 1 and brings nobody but the taken. */
    public static final int FEW_LEFT = 6;
    /** From the golden apple to the villager being itself again: two minutes. */
    public static final int CURE_TICKS = 2_400;
    /** A cursed one struck down by the village's defenders lies so long. */
    public static final int DOWN_TICKS = 400;
    /** Struck down by a raider's deadly blow and left without help so long, one wakes up cursed. */
    public static final int UNHELPED_TICKS = 600;
    /** A player holds the button on one he struck down for so long: it is on its feet again. */
    public static final int HELP_TICKS = 60;
    /** A cursed defender strikes with half its strength. */
    public static final float STRENGTH = 0.5f;
    /** Voices the choir has at most. */
    public static final int VOICES = 8;

    private CurseRules() {}

    /** Children never, nor who lives by no job of the village; one cured is safe from the next raid. */
    public static boolean mayBeCursed(boolean child, boolean ofVillage, boolean already, int safeRaids) {
        return !child && ofVillage && !already && safeRaids <= 0;
    }

    /** The step he comes at when so many grown villagers are left at home. */
    public static int stepWith(int step, int grownAtHome, int held) {
        return held > 0 && grownAtHome < FEW_LEFT ? 1 : step;
    }

    public static int voices(int cursed) {
        return Math.max(0, Math.min(VOICES, cursed));
    }

    /** One villager's curse. It is kept on its body, so it goes wherever the body goes. */
    public static final class State {
        private boolean cursed;
        private int cureLeft, safeRaids;
        private boolean streak;

        public boolean isCursed() {
            return cursed;
        }

        public boolean isCuring() {
            return cureLeft > 0;
        }

        public int cureLeft() {
            return cureLeft;
        }

        /** Was cured once: a pale streak in the hair, for good. */
        public boolean hasStreak() {
            return streak;
        }

        public int safeRaids() {
            return safeRaids;
        }

        public boolean curse() {
            if (cursed || safeRaids > 0) return false;
            cursed = true;
            cureLeft = 0;
            return true;
        }

        /** A golden apple. It only takes on a cursed one that is weakened and not yet on its way back. */
        public boolean apple(boolean weakened) {
            if (!cursed || !weakened || cureLeft > 0) return false;
            cureLeft = CURE_TICKS;
            return true;
        }

        /** One tick; true in the one in which it is itself again. */
        public boolean tick() {
            if (cureLeft <= 0 || --cureLeft > 0) return false;
            cursed = false;
            streak = true;
            safeRaids = 1;
            return true;
        }

        /** A raid of his is over: being safe is used up by it. Cured in the middle of it does not count as that raid. */
        public void raidOver(boolean curedInIt) {
            if (safeRaids > 0 && !curedInIt) safeRaids--;
        }

        /** Nothing worth a line in the save. */
        public boolean isPlain() {
            return !cursed && !streak && safeRaids == 0;
        }

        public int[] save() {
            return new int[]{cursed ? 1 : 0, cureLeft, safeRaids, streak ? 1 : 0};
        }

        public static State load(int[] saved) {
            State state = new State();
            if (saved == null || saved.length < 4) return state;
            state.cursed = saved[0] == 1;
            state.cureLeft = state.cursed ? Math.max(0, Math.min(CURE_TICKS, saved[1])) : 0;
            state.safeRaids = Math.max(0, Math.min(1, saved[2]));
            state.streak = saved[3] == 1;
            return state;
        }
    }
}
