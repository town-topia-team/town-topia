package com.alex.test.animation;

/**
 * The lumberjack's moves: clip name (animations/lumberjack.animation.json), length, whether the axe's speed drives it
 * (else half of it), where the clip's first frame holds the axe (HeldItemGeoLayer turns the axe there while he eases
 * in), and what is seen and heard when. The part between the marks is written by tools/lumber/export.sh together with
 * the clips: never by hand. {@link LumberShow} puts the moves in order for a tree.
 */
public enum LumberMove {
    // <moves>
    SIZES("lumber_size", 56f, false,
            new float[] {0f, 0f, 0f}, new float[] {0f, -0.274f, 0.152f},
            new Cue('T', 26f, 1f, -2.9f, 18.8f, 16f),
            new Cue('T', 30f, 1f, -2.9f, 18.8f, 16f)),
    SIDE("lumber_side", 34f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 19f, 1.4f, 2.4f, 14.9f, 15.8f)),
    HIGH("lumber_high", 36f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 21f, 1.4f, 4.4f, 21f, 15.8f)),
    RISING("lumber_rising", 34f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 20f, 1.3f, 2f, 25.6f, 15.8f)),
    QUICK("lumber_quick", 36f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 10f, 0.8f, 2.6f, 17.4f, 15.8f),
            new Cue('H', 22f, 1.2f, 2.8f, 11f, 15.8f)),
    HACK("lumber_hack", 46f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 14f, 0.75f, 2.8f, 15.4f, 15.8f),
            new Cue('H', 21f, 0.5f, 3.2f, 15f, 15.8f),
            new Cue('C', 26.8f, 1f, 3.6f, 16.6f, 15.6f)),
    STUCK("lumber_stuck", 95f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 16f, 1.15f, 3.2f, 20.6f, 15.8f),
            new Cue('H', 68f, 0.35f, 3.2f, 20.6f, 15.8f)),
    BAT("lumber_bat", 36f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 20f, 1.4f, 3.6f, 17f, 15.8f)),
    NOTCH("lumber_notch", 58f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 17f, 1.1f, 3.4f, 17f, 15.8f),
            new Cue('H', 39f, 1.2f, 3.6f, 14.9f, 15.8f),
            new Cue('C', 46f, 1f, 3.8f, 16.6f, 15.6f)),
    SHORT("lumber_short", 34f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('H', 10f, 0.9f, 3.2f, 17.1f, 15.8f),
            new Cue('H', 22f, 1.1f, 3.4f, 16f, 15.8f)),
    SPIT("lumber_spit", 60f, false,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('A', 10f, 1f, -0.8f, 0.2f, -7.45f),
            new Cue('S', 20f, 1f, 1.4f, 19.5f, 3.3f)),
    BROW("lumber_brow", 60f, false,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f}),
    EDGE("lumber_edge", 63f, false,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('B', 39.2f, 1f, 9f, 13f, 0f)),
    LAST("lumber_last", 48f, true,
            new float[] {-8f, 12f, 0f}, new float[] {-0.11f, -0.216f, -0.516f},
            new Cue('K', 3f, 1f, 0f, 24f, 24f),
            new Cue('H', 28f, 1.3f, 3.4f, 14.9f, 15.8f),
            new Cue('F', 29.2f, 1f, 0f, 16f, 24f)),
    TIMBER("lumber_timber", 70f, false,
            new float[] {14f, 6f, 0f}, new float[] {0.012f, -0.296f, 0.116f}),
    PLANT("lumber_plant", 96f, false,
            new float[] {-7.776f, 44.477f, 32.532f}, new float[] {-1.178f, 0.232f, -0.372f},
            new Cue('P', 44f, 1f, 0f, 0f, 24f),
            new Cue('D', 44.8f, 1f, 0f, 0f, 24f),
            new Cue('D', 52f, 1f, -4.2f, 0f, 19.4f),
            new Cue('D', 62f, 1f, 3.8f, 0f, 18.8f)),
    REST("lumber_rest", 78f, false,
            new float[] {-7.776f, 44.477f, 32.532f}, new float[] {-1.178f, 0.232f, -0.372f}),
    BACK("lumber_back", 32f, false,
            new float[] {14f, 6f, 0f}, new float[] {0.012f, -0.296f, 0.116f}),
    PLANT_ON("lumber_plant_on", 88f, false,
            new float[] {6f, 8f, 0f}, new float[] {-0.017f, -0.296f, -0.12f},
            new Cue('P', 36f, 1f, 0f, 0f, 24f),
            new Cue('D', 36.8f, 1f, 0f, 0f, 24f),
            new Cue('D', 44f, 1f, -4.2f, 0f, 19.4f),
            new Cue('D', 54f, 1f, 3.8f, 0f, 18.8f)),
    AWAY("lumber_away", 30f, false,
            new float[] {6f, 8f, 0f}, new float[] {-0.017f, -0.296f, -0.12f});
    // </moves>

    /**
     * Something to see or hear in a clip. Kinds: H a blow, T a tap on the bark, K the trunk creaks, F the tree falls,
     * C a chip flicked out, S spits in his hands, B dust blown off the blade, A the axe set down, D a pat on the soil,
     * P the sapling stands. {@code right}, {@code up}, {@code ahead}: px from his feet, as he stands facing the trunk.
     */
    public record Cue(char kind, float tick, float strength, float right, float up, float ahead) {}

    /** The clip's name. */
    public final String clip;
    /** Its length in ticks at its own speed. */
    public final float ticks;
    /** A swing, played at the axe's speed. */
    public final boolean swing;
    /** The axe_hold bone's first keys, as written in the clip: rotation (deg), position (px). */
    private final float[] holdRotation, holdPosition;
    final Cue[] cues;

    LumberMove(String clip, float ticks, boolean swing, float[] holdRotation, float[] holdPosition, Cue... cues) {
        this.clip = clip;
        this.ticks = ticks;
        this.swing = swing;
        this.holdRotation = holdRotation;
        this.holdPosition = holdPosition;
        this.cues = cues;
    }

    /** The clip tick the tree falls at (the last blow); its end for a move that fells nothing. */
    float fellTick() {
        for (Cue c : cues) if (c.kind == 'F') return c.tick;
        return ticks;
    }

    /** The first frame's axe_hold rotation key (deg; axis 0 x, 1 y, 2 z, as keyed). */
    public float holdRotation(int axis) { return holdRotation[axis]; }

    /** The first frame's axe_hold position key (px; axis 0 x, 1 y, 2 z, as keyed). */
    public float holdPosition(int axis) { return holdPosition[axis]; }
}
