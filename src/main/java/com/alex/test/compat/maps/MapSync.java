package com.alex.test.compat.maps;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.claims.ClaimRank;
import com.alex.test.village.claims.VillageClaim;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Tells each player's map mod which villages to show, with their land, the player's rank there and hover text. */
public final class MapSync {

    /** player -> the list sent last, so it is only sent again when something changed */
    private static final Map<UUID, List<MapPayloads.Village>> sent = new HashMap<>();
    /**
     * villager -> the job seen while they were last loaded. Unloaded villagers have no body to ask, and the hover text
     * still counts them (children, defenders, who works where). Kept for the server's run only.
     */
    private static final Map<UUID, Profession> jobs = new HashMap<>();

    private MapSync() {}

    static Collection<VillageManager> villages(MinecraftServer server) {
        try {
            return VillageManagerRegistry.get(server).all();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** The village's name as players see it ("Oakvale", "Village of Evergreen"). */
    static String name(VillageManager village) {
        String name = VillageNames.plain(village, VillageNames.Form.TITLE);
        if (name != null && !name.isBlank()) return name;
        var bell = village.getBellPos();
        return Tr.s("map.dynamicvillages.village_at", "Village at %1$s, %2$s", bell.getX(), bell.getZ());
    }

    /** The player's rank in the village; Visitor for anyone not listed. */
    static ClaimRank rank(VillageManager village, UUID player) {
        VillageClaim claim = village.claim();
        if (claim == null || !claim.hasOwner()) return ClaimRank.VISITOR;
        ClaimRank rank = claim.rankOf(player);
        return rank == null ? ClaimRank.VISITOR : rank;
    }

    /** Owner, officers and friends: the village's own people. */
    static boolean belongs(ClaimRank rank) {
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER || rank == ClaimRank.FRIEND;
    }

    /** The village's own people who are online. */
    static List<ServerPlayer> members(MinecraftServer server, VillageManager village) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (belongs(rank(village, p.getUUID()))) out.add(p);
        return out;
    }

    /** The village's land (its whole border) in chunks {minX, minZ, maxX, maxZ}; just the bell's chunk before the land is known. */
    private static int[] land(VillageManager village) {
        try {
            int[] c = village.landChunks();
            if (c != null && c.length == 4) return c;
        } catch (RuntimeException ignored) {
            // the bell's chunk below
        }
        var b = village.getBellPos();
        return new int[] {b.getX() >> 4, b.getZ() >> 4, b.getX() >> 4, b.getZ() >> 4};
    }

    /** Every second: notes which villages each player has walked into. */
    static void trackVisits(MinecraftServer server) {
        if (!Config.mapVillages()) return;
        VillageManagerRegistry registry;
        try {
            registry = VillageManagerRegistry.get(server);
        } catch (RuntimeException e) {
            return;
        }
        MapVisits visits = MapVisits.get(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            VillageManager village = registry.findVillageAt(p.serverLevel(), p.blockPosition());
            if (village == null || !visits.add(p.getUUID(), village.getVillageId())) continue;
            if (Config.mapTellNewVillages() && MapPayloads.canReceive(p) && !belongs(rank(village, p.getUUID()))) {
                p.displayClientMessage(Tr.c("chat.dynamicvillages.map.added", "%s added to your map", name(village))
                        .withStyle(ChatFormatting.GOLD), true);
            }
        }
    }

    /** Every 2 seconds: sends each player the villages their map shows, when that changed. */
    static void tick(MinecraftServer server) {
        if (!Config.mapVillages()) return;
        Collection<VillageManager> villages = villages(server);
        rememberJobs(villages);
        MapVisits visits = MapVisits.get(server);
        boolean all = Config.mapShowAllVillages();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!MapPayloads.canReceive(p)) continue;
            Set<UUID> seen = visits.of(p.getUUID());
            List<MapPayloads.Village> list = new ArrayList<>();
            for (VillageManager village : villages) {
                if (village.getLevel() == null || village.getBellPos() == null) continue;
                ClaimRank rank = rank(village, p.getUUID());
                if (!all && !belongs(rank) && !seen.contains(village.getVillageId())) continue;
                int[] land = land(village);
                list.add(new MapPayloads.Village(village.getVillageId(), name(village), village.getLevel().dimension().location().toString(),
                        village.getBellPos(), land[0], land[1], land[2], land[3], rankByte(rank), info(village, rank), buildings(village, rank)));
            }
            if (list.equals(sent.get(p.getUUID()))) continue;
            sent.put(p.getUUID(), list);
            MapPayloads.sendVillages(p, list);
        }
    }

    private static void rememberJobs(Collection<VillageManager> villages) {
        for (VillageManager village : villages) {
            for (VillagerModel model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || !npc.isAlive()) continue;
                Profession job = npc.getProfession();
                if (job != null) jobs.put(model.npcId, job);
            }
        }
    }

    /** What hovering the village on a map shows: the owner and, for its own people, how the village is doing. */
    private static List<String> info(VillageManager village, ClaimRank rank) {
        List<String> out = new ArrayList<>();
        VillageClaim claim = village.claim();
        out.add(claim != null && claim.hasOwner()
                ? Tr.s("map.dynamicvillages.info.owner", "Owner: %s", claim.ownerName())
                : Tr.s("map.dynamicvillages.info.unclaimed", "Unclaimed"));
        if (village.hasWorkedRing()) {
            out.add(Tr.s("map.dynamicvillages.info.lock_reach", "Claim protects %s chunks each way", village.lockReachChunks()));
        }
        out.add(Tr.s("map.dynamicvillages.info.you", "You: %s", rankName(rank)));
        try {
            int villagers = 0, children = 0, defenders = 0, homeless = 0, hungry = 0;
            float mood = 0, food = 0;
            for (VillagerModel model : village.getVillagers()) {
                villagers++;
                Profession job = jobs.get(model.npcId);
                if (job == Profession.CHILD) children++;
                if (isDefender(job)) defenders++;
                if (job != Profession.CHILD && village.getAssignedBedBuilding(model.npcId) == null) homeless++;
                if (model.brain() == null) continue; // not loaded yet: counted, but not in mood and food
                var needs = model.brain().needs();
                mood += needs.wellbeing;
                food += needs.hunger;
                if (needs.hungerRules().isLow(needs) || needs.hungerRules().isCritical(needs)) hungry++;
            }
            out.add(children > 0
                    ? Tr.s("map.dynamicvillages.info.villagers_children", "%1$s villagers (%2$s children)", villagers, children)
                    : Tr.s("map.dynamicvillages.info.villagers", "%s villagers", villagers));
            if (!belongs(rank)) return out;
            out.add(Tr.s("map.dynamicvillages.info.defenders", "%s defenders (guards, archers, captains, mages, clerics)", defenders));
            if (villagers > 0) {
                int moodPct = Math.round(mood / villagers), foodPct = Math.round(food / villagers);
                out.add(hungry > 0
                        ? Tr.s("map.dynamicvillages.info.mood_food_hungry", "Mood %1$s%%, food %2$s%%, %3$s hungry", moodPct, foodPct, hungry)
                        : Tr.s("map.dynamicvillages.info.mood_food", "Mood %1$s%%, food %2$s%%", moodPct, foodPct));
            }
            if (homeless > 0) out.add(Tr.s("map.dynamicvillages.info.no_bed", "%s without a bed", homeless));
            int built = 0;
            for (Building b : village.getBuildings()) if (b.isValid()) built++;
            out.add(Tr.s("map.dynamicvillages.info.buildings", "%s buildings", built));
            var raids = village.raids();
            if (raids != null) {
                int won = raids.raidsWon();
                if (won > 0) out.add(Tr.s("map.dynamicvillages.info.raids_won", "%s raids won", won));
                if (raids.isActive() || com.alex.test.village.raid.TollerRaid.isOn(village)) out.add(Tr.s("map.dynamicvillages.info.under_attack", "Under attack!"));
            }
        } catch (RuntimeException ignored) {
            // a village that is still loading: the lines so far
        }
        return out;
    }

    private static boolean isDefender(Profession job) {
        return job == Profession.GUARD || job == Profession.ARCHER || job == Profession.CAPTAIN
                || job == Profession.MAGE || job == Profession.CLERIC;
    }

    /** Where each job works, by building class name. */
    private static final Map<Profession, String> WORKPLACE = Map.ofEntries(
            Map.entry(Profession.COOK, "KitchenBuilding"), Map.entry(Profession.BLACKSMITH, "ForgeBuilding"),
            Map.entry(Profession.BARD, "TavernBuilding"), Map.entry(Profession.ENCHANTER, "LibraryBuilding"),
            Map.entry(Profession.TEACHER, "SchoolBuilding"), Map.entry(Profession.MINER, "MineBuilding"),
            Map.entry(Profession.RANCHER, "RanchBuilding"), Map.entry(Profession.BUTCHER, "ButcheryBuilding"),
            Map.entry(Profession.TRADESMAN, "MerchantStallBuilding"), Map.entry(Profession.ARCHER, "ArcheryRangeBuilding"),
            Map.entry(Profession.MAGE, "MageTowerBuilding"), Map.entry(Profession.CAPTAIN, "BarracksBuilding"),
            Map.entry(Profession.CLERIC, "TownHallBuilding"), Map.entry(Profession.RELIC_HUNTER, "DigSiteBuilding"),
            Map.entry(Profession.CARTOGRAPHER, "MapRoomBuilding"),
            Map.entry(Profession.SCULPTOR, "GolemWorkshopBuilding"));

    /** A cleric is at the Town Hall until the village has an Infirmary. */
    @javax.annotation.Nullable
    private static String workplace(VillageManager village, @javax.annotation.Nullable Profession job) {
        if (job == Profession.CLERIC) {
            for (Building b : village.getBuildings()) {
                if (b.isValid() && b instanceof com.alex.test.village.building.InfirmaryBuilding) return "InfirmaryBuilding";
            }
        }
        return job == null ? null : WORKPLACE.get(job);
    }

    /** The village's finished buildings (at their token frame) with who lives and works there, for its own people. */
    private static List<MapPayloads.Building> buildings(VillageManager village, ClaimRank rank) {
        if (!Config.mapBuildingPins() || !belongs(rank)) return List.of();
        List<MapPayloads.Building> out = new ArrayList<>();
        try {
            Map<Building, List<String>> residents = new IdentityHashMap<>();
            Map<String, List<String>> workers = new HashMap<>();
            for (VillagerModel model : village.getVillagers()) {
                String name = model.name() == null || model.name().isBlank() ? Tr.s("map.dynamicvillages.villager", "Villager") : model.name();
                Building home = village.getAssignedBedBuilding(model.npcId);
                if (home != null) residents.computeIfAbsent(home, k -> new ArrayList<>()).add(name);
                Profession job = jobs.get(model.npcId);
                String place = workplace(village, job);
                if (place != null) workers.computeIfAbsent(place, k -> new ArrayList<>()).add(name + " (" + job.shownName() + ")");
            }
            for (Building b : village.getBuildings()) {
                if (!b.isValid() || b.getItemFramePos() == null) continue;
                String name = b.getDisplayName();
                String kind = b.getClass().getSimpleName();
                List<String> people = new ArrayList<>();
                List<String> lives = residents.get(b);
                if (lives != null && !lives.isEmpty()) people.add(Tr.s("map.dynamicvillages.building.lives", "Lives here: %s", join(lives)));
                List<String> works = workers.get(kind);
                if (works != null && !works.isEmpty()) people.add(Tr.s("map.dynamicvillages.building.works", "Works here: %s", join(works)));
                out.add(new MapPayloads.Building(name == null || name.isBlank() ? Tr.s("map.dynamicvillages.building", "Building") : name,
                        kind, b.getItemFramePos(), people));
            }
        } catch (RuntimeException ignored) {
            // a village that is still loading: the buildings so far
        }
        out.sort(Comparator.comparing(MapPayloads.Building::name).thenComparing(b -> b.pos().asLong()));
        return out;
    }

    private static String join(List<String> names) {
        if (names.size() <= 6) return String.join(", ", names);
        return Tr.s("map.dynamicvillages.and_more", "%1$s and %2$s more", String.join(", ", names.subList(0, 6)), names.size() - 6);
    }

    private static String rankName(ClaimRank rank) {
        return switch (rank) {
            case OWNER -> Tr.s("map.dynamicvillages.rank.owner", "Owner");
            case OFFICER -> Tr.s("map.dynamicvillages.rank.officer", "Officer");
            case FRIEND -> Tr.s("map.dynamicvillages.rank.friend", "Friend");
            case HOSTILE -> Tr.s("map.dynamicvillages.rank.hostile", "Hostile");
            default -> Tr.s("map.dynamicvillages.rank.visitor", "Visitor");
        };
    }

    static byte rankByte(ClaimRank rank) {
        return switch (rank) {
            case OWNER -> 0;
            case OFFICER -> 1;
            case FRIEND -> 2;
            case HOSTILE -> 4;
            default -> 3;
        };
    }

    /** After "Locate villager": a pin on the villager on the player's map. */
    public static void locate(ServerPlayer player, NpcEntity villager, String name) {
        if (!Config.mapVillages() || !Config.mapLocatePins()) return;
        String shown = name == null || name.isBlank() ? Tr.s("map.dynamicvillages.villager", "Villager") : name;
        MapPayloads.send(player, new MapPayloads.Pin(MapPayloads.PIN_LOCATE, shown,
                villager.level().dimension().location().toString(), villager.blockPosition()));
    }

    static void forget(ServerPlayer player) {
        sent.remove(player.getUUID());
    }

    static void clear() {
        sent.clear();
        jobs.clear();
    }
}
