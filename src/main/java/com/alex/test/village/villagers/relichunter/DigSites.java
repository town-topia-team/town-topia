package com.alex.test.village.villagers.relichunter;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which Dig Site each Relic Hunter works and which strip of its pit
 * ({@link ZoneSplit}): one Relic Hunter per {@link RelicHunterBalance#PIT_TILES_PER_HUNTER}
 * pit tiles. Memory only: a hunter not seen working for a minute frees its
 * place (death, job change, unloaded), and a restart starts afresh.
 * Server thread only.
 */
public final class DigSites {

    private DigSites() {}

    /** How long a place is held without the hunter being seen at work. */
    private static final long HOLD_TICKS = 1200L;

    /** Per site object: hunter npc id -> game time last seen working. */
    private static final Map<DigSiteBuilding, Map<UUID, Long>> HUNTERS = new java.util.WeakHashMap<>();

    /** Per site object: the druid filling it, and until when (see {@link #druidHolds}). */
    private static final Map<DigSiteBuilding, Long> DRUID_UNTIL = new java.util.WeakHashMap<>();

    /**
     * The site this hunter works: the one it already holds, else the first
     * valid site with a free place. {@code mark}: hold the place (the hunter
     * is working); false only looks, as the brain's "any work?" check does.
     */
    @Nullable
    public static DigSiteBuilding siteFor(VillageManager village, UUID hunter, long now, boolean mark) {
        DigSiteBuilding free = null;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof DigSiteBuilding site) || !site.isValid()) continue;
            Map<UUID, Long> held = held(site, now);
            if (held.containsKey(hunter)) {
                if (mark) held.put(hunter, now);
                return site;
            }
            if (free == null && held.size() < site.hunterSlots()) free = site;
        }
        if (free != null && mark) held(free, now).put(hunter, now);
        return free;
    }

    /**
     * The lowest y a Relic Hunter brushes at this site: the depth set in its Dig Site
     * screen ({@link DigSiteBook#depth}). Refills, mines and the ladder keep
     * {@link DigSiteBuilding#digLimitY} (the full limit), so a shallower setting only
     * stops the brushing.
     */
    public static int brushLimitY(VillageManager village, DigSiteBuilding site) {
        return site.rimY() - 1 - village.digSiteBook().depth(site.getItemFrameId());
    }

    /** The village day number now, as the Dig Site book counts days. */
    public static long today(net.minecraft.server.level.ServerLevel level) {
        return com.alex.test.village.VillageDays.dayIndex(level.getOverworldClockTime());
    }

    /** Whether any valid site exists at all (for "Needs a Dig Site"). */
    public static boolean anySite(VillageManager village) {
        for (Building building : village.getBuildings()) {
            if (building instanceof DigSiteBuilding site && site.isValid()) return true;
        }
        return false;
    }

    /** This hunter's strip of the pit: the whole pit for a lone hunter. */
    public static Set<Long> zoneOf(DigSiteBuilding site, UUID hunter, long now) {
        Map<UUID, Long> held = held(site, now);
        List<UUID> order = new ArrayList<>(held.keySet());
        order.sort(null);
        int index = order.indexOf(hunter);
        if (order.size() <= 1 || index < 0) return site.pitCells();
        List<Set<Long>> zones = ZoneSplit.split(site.pitCells(), order.size());
        return index < zones.size() ? zones.get(index) : site.pitCells();
    }

    /** How many Relic Hunters work this site now. */
    public static int huntersAt(DigSiteBuilding site, long now) {
        return held(site, now).size();
    }

    /** Frees this hunter's place (job changed, stopped for good). */
    public static void release(VillageManager village, UUID hunter) {
        for (Building building : village.getBuildings()) {
            if (building instanceof DigSiteBuilding site) {
                Map<UUID, Long> held = HUNTERS.get(site);
                if (held != null) held.remove(hunter);
                Map<UUID, Long> cutters = CUTTERS.get(site);
                if (cutters != null) cutters.remove(hunter);
            }
        }
    }

    /** Frees this hunter's place at every site (it changed job: {@code NpcEntity.setProfession}). */
    public static void release(UUID hunter) {
        for (Map<UUID, Long> held : HUNTERS.values()) held.remove(hunter);
        for (Map<UUID, Long> cutters : CUTTERS.values()) cutters.remove(hunter);
    }

    // ---- cutting stone (2026-12-21) ----------------------------------------

    /**
     * How long a site counts as one whose stone is cut after its hunter last had a pickaxe, or
     * could get one: a day and a half. So a pickaxe that broke in the evening does not make the pit
     * "dug out" and full of the druid's earth by morning.
     */
    private static final long CUTTER_TICKS = 36_000L;

    /** Per site object: hunter npc id -> game time it last could cut stone there. */
    private static final Map<DigSiteBuilding, Map<UUID, Long>> CUTTERS = new java.util.WeakHashMap<>();

    /** This hunter has a pickaxe for the site's stone, or can get one now. */
    public static void cutsStone(DigSiteBuilding site, UUID hunter, long now) {
        CUTTERS.computeIfAbsent(site, s -> new HashMap<>()).put(hunter, now);
    }

    /** This hunter was told to leave stone alone. */
    public static void leavesStone(DigSiteBuilding site, UUID hunter) {
        Map<UUID, Long> cutters = CUTTERS.get(site);
        if (cutters != null) cutters.remove(hunter);
    }

    /**
     * Whether the site's stone is there to be cut, so that a pit with only stone left is not dug out
     * yet: a Relic Hunter that works here (or would next) has its pickaxe with it, or one of this site had lately.
     */
    public static boolean stoneIsCut(VillageManager village, DigSiteBuilding site, long now) {
        Map<UUID, Long> cutters = CUTTERS.get(site);
        if (cutters != null) {
            cutters.values().removeIf(seen -> now - seen > CUTTER_TICKS);
            if (!cutters.isEmpty()) return true;
        }
        for (com.alex.test.village.VillagerModel model : village.getVillagers()) {
            com.alex.test.entity.NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive()
                    || npc.getProfession() != com.alex.test.village.villagers.core.Profession.RELIC_HUNTER) continue;
            if (com.alex.test.village.villagers.settings.ProfessionSettings.of(npc, RelicHunterSettingsSchema.SCHEMA)
                    .getBool(RelicHunterSettingsSchema.WORK_ENABLED) && PickaxeSupply.slot(npc) >= 0
                    && siteFor(village, npc.getNpcId(), now, false) == site) return true;
        }
        return false;
    }

    /** Whether a working Relic Hunter of the village is let to cut stone, with a pickaxe or without. */
    public static boolean mayCutStone(VillageManager village) {
        for (com.alex.test.village.VillagerModel model : village.getVillagers()) {
            com.alex.test.entity.NpcEntity npc = model.puppet();
            if (npc != null && npc.isAlive()
                    && npc.getProfession() == com.alex.test.village.villagers.core.Profession.RELIC_HUNTER
                    && com.alex.test.village.villagers.settings.ProfessionSettings.of(npc, RelicHunterSettingsSchema.SCHEMA)
                    .getBool(RelicHunterSettingsSchema.WORK_ENABLED) && PickaxeSupply.cutsStone(npc)) return true;
        }
        return false;
    }

    private static Map<UUID, Long> held(DigSiteBuilding site, long now) {
        Map<UUID, Long> held = HUNTERS.computeIfAbsent(site, s -> new HashMap<>());
        held.values().removeIf(seen -> now - seen > HOLD_TICKS);
        return held;
    }

    // ---- the druid's refill (task 11) -------------------------------------

    /** A druid is filling the site until {@code until}: Relic Hunters stay out. */
    public static void druidHolds(DigSiteBuilding site, long until) {
        DRUID_UNTIL.put(site, until);
    }

    public static void druidLeaves(DigSiteBuilding site) {
        DRUID_UNTIL.remove(site);
    }

    public static boolean druidHere(DigSiteBuilding site, long now) {
        Long until = DRUID_UNTIL.get(site);
        return until != null && until > now;
    }

    /** A Relic Hunter wants in: the druid finishes up soon (as at the mines). */
    private static final Map<DigSiteBuilding, Long> WANTED = new java.util.WeakHashMap<>();

    public static void hunterWants(DigSiteBuilding site, long now) {
        WANTED.put(site, now);
    }

    /** Whether a Relic Hunter asked for the site within the last half minute. */
    public static boolean wantedBack(DigSiteBuilding site, long now) {
        Long asked = WANTED.get(site);
        return asked != null && now - asked < 600L;
    }

    /** After handing a site back, druids keep away from it until then (as from a yielded mine). */
    private static final Map<DigSiteBuilding, Long> YIELDED = new java.util.WeakHashMap<>();

    public static void druidYields(DigSiteBuilding site, long until) {
        YIELDED.put(site, until);
        WANTED.remove(site);
    }

    public static boolean yielded(DigSiteBuilding site, long now) {
        Long until = YIELDED.get(site);
        return until != null && until > now;
    }
}
