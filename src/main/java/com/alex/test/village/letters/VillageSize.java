package com.alex.test.village.letters;

/** What a village is called for its size. Only a name, a feast and a line in the chat: it opens and locks nothing. */
public enum VillageSize {
    HAMLET(0, 0),
    TOWN(10, 4),
    CITY(20, 9);

    private final int villagers;
    private final int met;

    VillageSize(int villagers, int met) {
        this.villagers = villagers;
        this.met = met;
    }

    /** What the next size asks for. */
    public int villagers() { return villagers; }

    public int met() { return met; }

    public static VillageSize of(int villagers, int met) {
        VillageSize size = HAMLET;
        for (VillageSize each : values()) if (villagers >= each.villagers && met >= each.met) size = each;
        return size;
    }
}
