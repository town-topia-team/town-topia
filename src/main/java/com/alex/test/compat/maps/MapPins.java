package com.alex.test.compat.maps;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.RaidManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Pins for a village's own people: one on the village when a raid starts. */
final class MapPins {

    /** village -> raid stage seen last */
    private static final Map<UUID, RaidManager.Stage> raidStage = new HashMap<>();

    private MapPins() {}

    /** Every second: a raid that has just started pins its village. */
    static void raids(MinecraftServer server) {
        for (VillageManager village : MapSync.villages(server)) {
            RaidManager raid = village.raids();
            if (raid == null) continue;
            RaidManager.Stage now = raid.stage();
            RaidManager.Stage before = raidStage.put(village.getVillageId(), now);
            // the first look after a start has nothing to compare with: raids already running get no pin
            if (before == RaidManager.Stage.IDLE && now != RaidManager.Stage.IDLE) raidStarted(server, village);
        }
    }

    private static void raidStarted(MinecraftServer server, VillageManager village) {
        if (!Config.mapVillages() || !Config.mapRaidPins() || village.getLevel() == null) return;
        var pin = new MapPayloads.Pin(MapPayloads.PIN_RAID, Tr.s("map.dynamicvillages.pin.raid", "Raid: %s", MapSync.name(village)),
                village.getLevel().dimension().identifier().toString(), village.getBellPos());
        for (ServerPlayer p : MapSync.members(server, village)) MapPayloads.send(p, pin);
    }

    static void clear() {
        raidStage.clear();
    }
}
