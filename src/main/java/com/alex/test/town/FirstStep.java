package com.alex.test.town;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.LibraryBuilding;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.villagers.core.Profession;

import java.util.function.Predicate;

/**
 * The first steps of a village, in the order the Mayor's Book gives them (its Guide tab). Each is ticked by itself from
 * the village as it really is, and stays ticked for good, whatever happens later. Saved by name
 * ({@link MayorBookData}); a set of them travels as bits by position. The words are in ui/screen/FirstStepsPage.
 */
public enum FirstStep {
    STORAGE(village -> has(village, StorageBuilding.class)),
    BEDS(FirstStep::everyoneHasABed),
    BOARD(village -> village.getLevel() instanceof net.minecraft.server.level.ServerLevel level
            && com.alex.test.village.letters.VillageBoards.any(village, level)),
    FARMER(village -> works(village, Profession.FARMER)),
    COOK(village -> works(village, Profession.COOK)),
    GUARD(village -> works(village, Profession.GUARD) || works(village, Profession.CAPTAIN)),
    TRADESMAN(village -> works(village, Profession.TRADESMAN)),
    LEARNING(village -> has(village, LibraryBuilding.class) || has(village, SchoolBuilding.class)),
    TAVERN(village -> has(village, TavernBuilding.class)),
    RAID(village -> village.raids().raidsWon() > 0);

    /** Every step done, as bits. */
    public static final int ALL = (1 << values().length) - 1;

    private final Predicate<VillageManager> done;

    FirstStep(Predicate<VillageManager> done) {
        this.done = done;
    }

    public int bit() {
        return 1 << ordinal();
    }

    private static final int JOBS = FARMER.bit() | COOK.bit() | GUARD.bit() | TRADESMAN.bit();
    private static final int ROOMS = STORAGE.bit() | BEDS.bit() | LEARNING.bit() | TAVERN.bit();

    /**
     * The steps nobody can judge right now: a villager's job is only known while its body is loaded, and a village's
     * rooms come back one by one after a world load. A player who walks into an old village from the far side must not
     * be told later, as news, that its Farmer was hired or its storage set up.
     */
    static int unsureIn(VillageManager village) {
        int out = village.isAnyBuildingOutOfSight() ? ROOMS : 0;
        for (VillagerModel model : village.getVillagers()) {
            if (model.puppet() == null) return out | JOBS;
        }
        return out;
    }

    /** The steps that cannot be done here as things are set now: no raid comes with raids off or on Peaceful. */
    public static int offIn(VillageManager village) {
        boolean raids = com.alex.test.Config.raidsEnabled()
                && village.rules().raidFrequency() != com.alex.test.village.raid.RaidFrequency.OFF
                && (village.getLevel() == null
                        || village.getLevel().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL);
        return raids ? 0 : RAID.bit();
    }

    /** The steps this village has done right now, as bits; those in {@code known} are not looked at again. */
    static int doneIn(VillageManager village, int known) {
        int out = known;
        for (FirstStep step : values()) {
            if ((out & step.bit()) == 0 && step.done.test(village)) out |= step.bit();
        }
        return out;
    }

    /** Such a room with what makes it one inside (chests, bookshelves, a lectern, an instrument): an empty room counts as valid. */
    private static boolean has(VillageManager village, Class<? extends Building> type) {
        for (Building building : village.getBuildings()) {
            if (type.isInstance(building) && building.isValid() && !building.getFunctionalBlocks().isEmpty()) return true;
        }
        return false;
    }

    private static boolean works(VillageManager village, Profession job) {
        for (VillagerModel model : village.getVillagers()) {
            var npc = model.puppet();
            if (npc != null && npc.isAlive() && npc.getProfession() == job) return true;
        }
        return false;
    }

    /** Each villager has claimed one: stricter than "Needs attention", which lets newcomers be while a bed is free. */
    private static boolean everyoneHasABed(VillageManager village) {
        boolean anyone = false;
        for (VillagerModel model : village.getVillagers()) {
            anyone = true;
            if (village.getAssignedBed(model.npcId) == null && !village.isBedOutOfSight(model.npcId)) return false;
        }
        return anyone;
    }
}
