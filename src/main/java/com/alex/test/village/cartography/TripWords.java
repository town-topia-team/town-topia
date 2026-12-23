package com.alex.test.village.cartography;

import com.alex.test.Tr;
import com.alex.test.village.raid.RaidMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** What the places of a trip are called, for the window, the chat and the village's log. */
public final class TripWords {

    private TripWords() {}

    /** On a button or in a list. */
    public static MutableComponent name(MapTrip.Goal goal) {
        return switch (goal) {
            case VILLAGE -> Tr.c("screen.dynamicvillages.village_map.trip.village", "Village");
            case OUTPOST -> Tr.c("screen.dynamicvillages.village_map.trip.outpost", "Pillager outpost");
            case PORTAL -> Tr.c("screen.dynamicvillages.village_map.trip.portal", "Ruined portal");
            case SHIPWRECK -> Tr.c("screen.dynamicvillages.village_map.trip.shipwreck", "Shipwreck");
            case DESERT_TEMPLE -> Tr.c("screen.dynamicvillages.village_map.trip.desert_temple", "Desert temple");
            case JUNGLE_TEMPLE -> Tr.c("screen.dynamicvillages.village_map.trip.jungle_temple", "Jungle temple");
            case TOWN_SPOT -> Tr.c("screen.dynamicvillages.village_map.trip.town_spot", "Second town");
        };
    }

    /** In a sentence: "left to look for a shipwreck". */
    public static MutableComponent one(MapTrip.Goal goal) {
        return switch (goal) {
            case VILLAGE -> Tr.c("screen.dynamicvillages.village_map.trip.a_village", "a village");
            case OUTPOST -> Tr.c("screen.dynamicvillages.village_map.trip.an_outpost", "a pillager outpost");
            case PORTAL -> Tr.c("screen.dynamicvillages.village_map.trip.a_portal", "a ruined portal");
            case SHIPWRECK -> Tr.c("screen.dynamicvillages.village_map.trip.a_shipwreck", "a shipwreck");
            case DESERT_TEMPLE -> Tr.c("screen.dynamicvillages.village_map.trip.a_desert_temple", "a desert temple");
            case JUNGLE_TEMPLE -> Tr.c("screen.dynamicvillages.village_map.trip.a_jungle_temple", "a jungle temple");
            case TOWN_SPOT -> Tr.c("screen.dynamicvillages.village_map.trip.a_town_spot", "flat land for a second town");
        };
    }

    /** "1200 blocks to the north east". */
    public static Component way(BlockPos from, int x, int z) {
        BlockPos to = new BlockPos(x, from.getY(), z);
        return Tr.c("screen.dynamicvillages.village_map.trip.way", "%1$s blocks %2$s", blocks(from, x, z), RaidMessages.toward(RaidMessages.compass(from, to)));
    }

    /** As the crow flies, in tens: he paced it, he did not measure it. */
    public static int blocks(BlockPos from, int x, int z) {
        return (int) Math.round(Math.hypot(x - from.getX(), z - from.getZ()) / 10) * 10;
    }
}
