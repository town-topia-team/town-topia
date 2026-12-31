package com.alex.test.village.villagers.archer;

import java.util.ArrayList;
import java.util.List;

/** What would help a Watchtower, and what can be said of its height, for its window (12-28). No Minecraft types. */
public final class TowerTips {

    /** What helps most first. */
    public enum Kind {
        /** Floor with a side open to a drop: the lookout can be knocked off. */
        RAILING,
        /** Without a bell the lookout can't sound the alarm. */
        BELL
    }

    /** UNKNOWN: the ground around it is not loaded, so nothing is said against its height. */
    public enum Height { FINE, LOW, UNKNOWN }

    private TowerTips() {}

    /**
     * @param edges floor tiles with an open side
     * @param bell  whether there is a bell up there
     */
    public static List<Kind> of(int edges, boolean bell) {
        List<Kind> tips = new ArrayList<>();
        if (edges > 0) tips.add(Kind.RAILING);
        if (!bell) tips.add(Kind.BELL);
        return List.copyOf(tips);
    }

    /**
     * @param blocks   the height as it was measured
     * @param complete all the ground round it was loaded then
     * @param lowest   the lowest height that is allowed
     */
    public static Height height(int blocks, boolean complete, int lowest) {
        return blocks >= lowest ? Height.FINE : complete ? Height.LOW : Height.UNKNOWN;
    }
}
