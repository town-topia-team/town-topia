package com.alex.test.village.villagers.archer;

import java.util.ArrayList;
import java.util.List;

/** What would help an Archery Range, for its window (12-28). No Minecraft types. */
public final class RangeTips {

    /** What helps most first. */
    public enum Kind {
        /** Archers make more arrows at a time at a fletching table. */
        TABLE,
        /** Practice arrows sometimes break; those that land in hay never do. */
        HAY,
        /** More archers than targets they can shoot at. */
        TARGET
    }

    private RangeTips() {}

    /**
     * @param usable  targets with a place to shoot from; without one more targets are no tip but a fault
     * @param tables  fletching tables inside
     * @param hay     hay bales inside
     * @param archers archers of the village
     */
    public static List<Kind> of(int usable, int tables, int hay, int archers) {
        List<Kind> tips = new ArrayList<>();
        if (tables == 0) tips.add(Kind.TABLE);
        if (usable > 0 && hay == 0) tips.add(Kind.HAY);
        if (usable > 0 && archers > usable) tips.add(Kind.TARGET);
        return List.copyOf(tips);
    }
}
