package com.alex.test.village.building;

import java.util.ArrayList;
import java.util.List;

/** What is wrong with a House, Barracks or Mage Tower and what would help, from plain numbers: no Minecraft types, so it has a unit test. */
public final class BedRoomTips {
    private BedRoomTips() {}

    public enum Room { HOUSE, BARRACKS, MAGE_TOWER }

    /** In the order they are shown: what is wrong first, then ideas. */
    public enum Kind {
        /** The room or its door is broken: nothing else about it can be told. */
        NOT_READY(true),
        /** Somebody's bed was broken or is no longer in the room. */
        BED_GONE(true),
        /** A house without a bed. */
        NO_BED(true),
        /** More live here than fit without feeling crowded. */
        CROWDED(true),
        /** Too many would live here once every bed is taken. */
        TOO_SMALL(false),
        /** Fewer beds than may be claimed here. */
        MORE_BEDS(false),
        /** Beds nobody can claim, as the token allows no more. */
        SPARE_BEDS(false),
        NO_CAPTAIN(false),
        /** A study spot no mage can stand at. */
        SPOT_BLOCKED(true),
        NO_SPOT(false),
        MORE_SHELVES(false),
        NO_CRYSTAL(false);

        private final boolean broken;

        Kind(boolean broken) { this.broken = broken; }

        /** Something that is wrong, not only something that would help. */
        public boolean broken() { return broken; }
    }

    /**
     * {@code loaded}: the room is there to be looked at, else what is not found may only be far away. {@code gone}: beds that are missing;
     * {@code living}: who has a bed here; {@code beds}: that stand here; {@code fits}: how many fit without feeling crowded, 0 when not known;
     * {@code spots}, {@code blockedSpots}, {@code shelves}, {@code crystals}: a Mage Tower's.
     */
    public record Facts(Room room, boolean ready, boolean loaded, int gone, int living, int beds, int capacity, int fits, boolean captainMissing,
                        int spots, int blockedSpots, int shelves, int mostShelves, int crystals) {}

    public static List<Kind> of(Facts facts) {
        if (!facts.ready()) return List.of(Kind.NOT_READY);
        List<Kind> tips = new ArrayList<>();
        boolean house = facts.room() == Room.HOUSE, tower = facts.room() == Room.MAGE_TOWER;
        if (facts.gone() > 0) tips.add(Kind.BED_GONE);
        if (facts.loaded() && tower && facts.blockedSpots() > 0) tips.add(Kind.SPOT_BLOCKED);
        if (facts.loaded() && house && facts.beds() == 0) tips.add(Kind.NO_BED);
        if (house && facts.fits() > 0) {
            // Defenders sleep in shifts, so only a house is ever full of sleepers.
            if (facts.living() > facts.fits()) tips.add(Kind.CROWDED);
            else if (Math.min(facts.capacity(), facts.beds()) > facts.fits()) tips.add(Kind.TOO_SMALL);
        }
        if (facts.loaded() && tower) {
            if (facts.spots() == 0) tips.add(Kind.NO_SPOT);
            if (facts.shelves() < facts.mostShelves()) tips.add(Kind.MORE_SHELVES);
            if (facts.crystals() == 0) tips.add(Kind.NO_CRYSTAL);
        }
        if (facts.room() == Room.BARRACKS && facts.captainMissing()) tips.add(Kind.NO_CAPTAIN);
        // Not into a room that is too small for the beds it has.
        boolean small = tips.contains(Kind.CROWDED) || tips.contains(Kind.TOO_SMALL) || house && facts.fits() > 0 && facts.beds() + 1 > facts.fits();
        if (facts.loaded() && !small && facts.beds() < facts.capacity() && !tips.contains(Kind.NO_BED)) tips.add(Kind.MORE_BEDS);
        if (facts.beds() > facts.capacity()) tips.add(Kind.SPARE_BEDS);
        return List.copyOf(tips);
    }
}
