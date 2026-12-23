package com.alex.test.village.raid;

/**
 * The Raiding Thief's clips ({@code animations/entity/raiding_thief.animation.json}, made by tools/thief/ThiefBuild.java
 * from the user's model). The server picks the clip and every client plays it, so the knife's hits land on its slashes.
 *
 * <p>No Minecraft types: unit-tested on a plain JVM.
 */
public enum ThiefClip {
    IDLE("idle", 1.0, 5),
    /** Played twice as fast as made: its steps then fit the sneaking pace. */
    SNEAK("sneak", 2.0, 5),
    FOUND("found", 1.0, 2),
    KNIFE_RUN("knife_run", 2.0, 3),
    KNIFE_STAND("knife_stand", 1.0, 3),
    STUFF("stuff_bag", 1.0, 5),
    RUN("run", 2.0, 4);

    private final String id;
    private final double speed;
    private final int blendTicks;

    ThiefClip(String id, double speed, int blendTicks) {
        this.id = id;
        this.speed = speed;
        this.blendTicks = blendTicks;
    }

    /** Its name in the animation file. */
    public String id() { return id; }

    /** How fast it is played. */
    public double speed() { return speed; }

    /** Game ticks the pose on screen takes to flow into its first frame. */
    public int blendTicks() { return blendTicks; }

    /** Every clip but this one goes round and round; this one holds its last frame. */
    public boolean once() { return this == FOUND; }

    public static ThiefClip byIndex(int index) {
        ThiefClip[] all = values();
        return index >= 0 && index < all.length ? all[index] : IDLE;
    }

    /** Reads a clip's file name; null when unknown. */
    public static ThiefClip byId(String id) {
        for (ThiefClip clip : values()) {
            if (clip.id.equals(id)) return clip;
        }
        return null;
    }
}
