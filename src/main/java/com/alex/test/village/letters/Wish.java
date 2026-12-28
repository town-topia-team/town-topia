package com.alex.test.village.letters;

/**
 * One thing a newcomer asks of the village, never of the player's pockets: it is only ever looked up
 * ({@link VillageFacts}), nobody hands anything over.
 *
 * @param what  the building or job it means ({@code "FORGE"}, {@code "MINER"}), empty for the others
 * @param need  how many
 * @param ifOff the wish asked instead where raids or births are switched off, or null
 */
public record Wish(Kind kind, String what, int need, Wish ifOff) {

    public enum Kind { BUILDING, WORKERS, VILLAGERS, RAID_WON, ANIMALS, FLOWERS, CHILD, FREE_BED }

    static final Wish BED = new Wish(Kind.FREE_BED, "", 1, null);

    static Wish building(String type) { return new Wish(Kind.BUILDING, type, 1, null); }

    static Wish workers(String job, int need) { return new Wish(Kind.WORKERS, job, need, null); }

    static Wish villagers(int need) { return new Wish(Kind.VILLAGERS, "", need, null); }

    static Wish animals(int need) { return new Wish(Kind.ANIMALS, "", need, null); }

    static Wish flowers(int need) { return new Wish(Kind.FLOWERS, "", need, null); }

    /** Raids off: three Guards instead, or nobody there could ever have won one. */
    static Wish raidWon() { return new Wish(Kind.RAID_WON, "", 1, workers("GUARD", 3)); }

    /** Births off: eight villagers instead. */
    static Wish child() { return new Wish(Kind.CHILD, "", 1, villagers(8)); }

    /** This wish, or the other one where its setting is off. */
    public Wish in(VillageFacts facts) {
        boolean off = kind == Kind.RAID_WON && facts.raidsOff() || kind == Kind.CHILD && facts.birthsOff();
        return off && ifOff != null ? ifOff : this;
    }

    /** How many of it the village has, at most {@link #need}. */
    public int have(VillageFacts facts) {
        int have = switch (kind) {
            case BUILDING -> facts.buildings().contains(what) ? 1 : 0;
            case WORKERS -> facts.workers().getOrDefault(what, 0);
            case VILLAGERS -> facts.villagers();
            case RAID_WON -> facts.raidsWon();
            case ANIMALS -> facts.penAnimals();
            case FLOWERS -> facts.flowers();
            case CHILD -> facts.children();
            case FREE_BED -> facts.freeBed() ? 1 : 0;
        };
        return Math.max(0, Math.min(need, have));
    }

    public boolean metBy(VillageFacts facts) { return have(facts) >= need; }

    /** Once met it stays met until they come, so a sold cow or a fallen Guard takes nothing back. Not the bed. */
    public boolean staysMet() { return kind != Kind.FREE_BED; }
}
