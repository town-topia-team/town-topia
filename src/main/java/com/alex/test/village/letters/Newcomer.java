package com.alex.test.village.letters;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * The thirteen people who write to a village, one for each job that waits. Saved by name: the order may change, the
 * names may not. Cheapest first, which is also who writes first when a village is equally ready for several.
 */
public enum Newcomer {
    RANCHER("Nessa Thorne", 20, Wish.building("RANCH"), Wish.animals(2)),
    BUTCHER("Bruno Falk", 20, Wish.building("BUTCHERY"), Wish.workers("COOK", 1)),
    ARCHER("Wren Ashby", 20, Wish.building("ARCHERY_RANGE"), Wish.workers("GUARD", 1)),
    BARD("Tamsin Lark", 20, Wish.building("TAVERN"), Wish.villagers(6)),
    BLACKSMITH("Osric Harrow", 30, Wish.building("FORGE"), Wish.workers("MINER", 1)),
    CLERIC("Brother Aldous", 30, Wish.building("INFIRMARY")),
    TEACHER("Miss Edda Quill", 30, Wish.building("SCHOOL"), Wish.child()),
    RELIC_HUNTER("Pip Marlow", 30, Wish.building("DIG_SITE"), Wish.workers("MINER", 1)),
    CAPTAIN("Captain Rook", 30, Wish.building("BARRACKS"), Wish.raidWon()),
    DRUID("Old Fennel", 40, Wish.workers("FARMER", 2), Wish.flowers(12)),
    ENCHANTER("Isolde Vane", 40, Wish.building("LIBRARY"), Wish.villagers(10)),
    MAGE("Corvin Nightfall", 40, Wish.building("MAGE_TOWER"), Wish.villagers(10), Wish.raidWon()),
    SCULPTOR("Magda Stone", 40, Wish.building("GOLEM_WORKSHOP"), Wish.villagers(12), Wish.workers("MINER", 1));

    private final String fullName;
    private final int price;
    private final List<Wish> wishes;

    Newcomer(String fullName, int price, Wish... own) {
        this.fullName = fullName;
        this.price = price;
        List<Wish> all = new ArrayList<>(List.of(own));
        all.add(Wish.BED);
        this.wishes = List.copyOf(all);
    }

    public String fullName() { return fullName; }

    /** Emeralds the Mayor takes, once, to open the job without a letter. */
    public int price() { return price; }

    /** The wax on each letter, on the block and in the window. */
    public int seal() {
        return switch (this) {
            case BLACKSMITH -> 0xFFB03A32;
            case BARD -> 0xFF3F7CC4;
            case ARCHER -> 0xFFD9A441;
            case RANCHER -> 0xFF8A5A2B;
            case BUTCHER -> 0xFF8E2A3A;
            case CLERIC -> 0xFFE7E3D4;
            case TEACHER -> 0xFF2F8F7A;
            case RELIC_HUNTER -> 0xFFC27A3A;
            case CAPTAIN -> 0xFF3B4FA0;
            case DRUID -> 0xFF5E9A3C;
            case ENCHANTER -> 0xFFA04FC0;
            case MAGE -> 0xFF5A3F9E;
            case SCULPTOR -> 0xFF7E8890;
        };
    }

    /** At most four, the free bed last: what fits the letter window at the smallest screen. */
    public List<Wish> wishes() { return wishes; }

    /** What somebody this owner already met elsewhere asks of a second village: a workplace and a bed. */
    public boolean asksKnownOwner(Wish wish) {
        return wish.kind() == Wish.Kind.BUILDING || wish.kind() == Wish.Kind.FREE_BED;
    }

    /** By {@code Profession} name; null for a job that never waits. */
    @Nullable
    public static Newcomer forJob(String profession) {
        for (Newcomer one : values()) if (one.name().equals(profession)) return one;
        return null;
    }
}
