package com.alex.test.town;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.RanchBuilding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What is wrong in a village that its people can put right: villagers with no bed and none to take, buildings that
 * stopped counting. The Overview's "Needs attention" and the mark on the Mayor's Book both ask here, so they never
 * disagree. Nothing about hunger is in it (left out on purpose, 12-21).
 *
 * <p>Each problem has a key ("bed:" + villager, "stop:" + building), which is how a player's book remembers the ones
 * already seen ({@link MayorBookData}).
 */
public final class VillageProblems {

    /** A problem must last this long (a minute) before the book marks it: a room being rebuilt does not blink. */
    private static final int LASTING_TICKS = 1200;

    /** Village -> problem -> game time it was first noticed. Not saved: after a restart the minute starts again. */
    private static final Map<UUID, Map<String, Long>> SINCE = new HashMap<>();

    private VillageProblems() {}

    /**
     * Villagers with no usable bed, only while no house has one free: beds are claimed on a villager's first night, so
     * a newcomer has none until then and will find one by itself. One whose bed is in land that is not loaded now is
     * left out, as nobody can tell. The same for everybody in the seconds after a world load when the houses are still
     * being put back.
     */
    public static List<VillagerModel> homeless(VillageManager village) {
        if (village.hasFreeBed() || village.isRestoringBuildings()) return List.of();
        List<VillagerModel> out = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            var npc = model.puppet();
            if (npc != null && (!npc.isAlive() || npc.isRemoved())) continue;
            if (village.getAssignedBed(model.npcId) == null && !village.isBedOutOfSight(model.npcId)) out.add(model);
        }
        return out;
    }

    /** Buildings whose room is gone, that villagers cannot reach, or a Ranch pen under the tiles a pen needs. */
    public static List<Building> stopped(VillageManager village) {
        List<Building> out = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            // The same questions as a building's status in the Mayor's list (TownStatsService).
            if (!building.isShapeValid() || !building.isAccessValid()
                    || building instanceof RanchBuilding ranch && ranch.isTooSmall()) out.add(building);
        }
        return out;
    }

    /** The keys of everything wrong right now. */
    public static Set<String> now(VillageManager village) {
        Set<String> out = new HashSet<>();
        for (VillagerModel model : homeless(village)) out.add("bed:" + model.npcId);
        for (Building building : stopped(village)) out.add("stop:" + building.getItemFrameId());
        return out;
    }

    /**
     * The keys of what has been wrong for a minute or more, asked every few seconds while somebody there can see the mark
     * (MayorBookMarks). The minute runs from the first time it is asked, so for someone who only just took the Book the
     * mark can come a minute later.
     */
    static Set<String> lasting(VillageManager village, long gameTime) {
        Set<String> now = now(village);
        Map<String, Long> since = SINCE.computeIfAbsent(village.getVillageId(), id -> new HashMap<>());
        since.keySet().retainAll(now);
        Set<String> out = new HashSet<>();
        for (String key : now) {
            long first = since.computeIfAbsent(key, k -> gameTime);
            if (gameTime - first >= LASTING_TICKS) out.add(key);
        }
        return out;
    }

    /** The server stopped: another world must not inherit this one's times. */
    static void clear() {
        SINCE.clear();
    }
}
