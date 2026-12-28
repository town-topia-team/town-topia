package com.alex.test.animation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One loose piece of a farmer's work: a start, a swing, an ending, a little moment. {@link FarmShow} strings them together
 * anew for every tile; the list itself ({@link FarmMoves}) and the clips are written by tools/farm/export.sh.
 *
 * @param clip   its name in {@link #FILE}
 * @param role   B begins, W works, E ends, L does the last of it and stays down on his knee, M a little moment
 * @param master one of the skilled hand's own: only dealt where the job is short ({@link FarmShow#MASTER_TICKS})
 * @param group  the move, whatever spot it is done at
 * @param big    of the set with the wide swings
 * @param mood   the only mood it belongs to, or null
 */
public record FarmMove(String clip, Kind kind, char role, boolean master, String group, boolean big, @javax.annotation.Nullable Mood mood,
                       float ticks, List<Cue> cues) {

    /** The farmer's own animation file. */
    public static final String FILE = "animations/farmer.animation.json", PREFIX = "farm_";

    /** The jobs, each with pieces of its own. */
    public enum Kind { HOE, AXE, SOW, MEAL, GATHER, ROOT, SNIP_LOW, THORN, SNIP_MID, SNIP_HIGH, POD_LOW, POD, POD_HIGH, CANE,
        COMPOST, SCOOP, DIP, POUR, TIP;

        /** A long tool in his right fist, turned in it by the clip. */
        public boolean tool() { return this == HOE || this == AXE; }

        /** Down on one knee in front of the tile. */
        public boolean kneels() { return this == SOW || this == MEAL || this == GATHER || this == ROOT; }

        /** At the composter and the cauldron: always at the pace it is drawn at, one move per item or bucket, without start or ending. */
        public boolean steady() { return ordinal() >= COMPOST.ordinal(); }
    }

    /** How it is with him while he works; what the server knows and every screen should show. */
    public enum Mood { PLAIN, RAIN, NOON, EVENING, SAD, HAPPY, NEAR }

    /**
     * Something seen or heard, {@code tick} ticks into the clip, {@code x y z} px from his feet (front is -z, his right +x):
     * H a hit, D the job is done there, d soil dragged, w a wriggle, o it comes free, k a knock, and small ones besides.
     */
    public record Cue(char kind, float tick, float power, float x, float y, float z) {}

    /** "clip kind role group big mood ticks cue cue ...", a small role letter being a master's; a cue is "H3.8,1,3.6,0,-17.2". */
    static FarmMove read(String row) {
        String[] w = row.trim().split(" ");
        List<Cue> cues = new ArrayList<>();
        for (int i = 7; i < w.length; i++) {
            String[] n = w[i].substring(1).split(",");
            cues.add(new Cue(w[i].charAt(0), Float.parseFloat(n[0]), Float.parseFloat(n[1]), Float.parseFloat(n[2]),
                    Float.parseFloat(n[3]), Float.parseFloat(n[4])));
        }
        return new FarmMove(PREFIX + w[0], Kind.valueOf(w[1]), Character.toUpperCase(w[2].charAt(0)),
                Character.isLowerCase(w[2].charAt(0)), w[3], w[4].equals("1"),
                w[5].equals("-") ? null : Mood.valueOf(w[5].toUpperCase(Locale.ROOT)), Float.parseFloat(w[6]), List.copyOf(cues));
    }
}
